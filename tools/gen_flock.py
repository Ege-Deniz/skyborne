#!/usr/bin/env python3
"""
The nine dragons again, light enough to draw a hundred of at once.

    python3 tools/gen_flock.py

Reads the finished models and their flying animations, and writes assets/skyborne/flock/<species>.bin: every side of every box
worth seeing, the ones that make up its outline first, and where it is at twelve moments of a wingbeat and once more while gliding. The game draws as many
of them as a dragon's distance deserves (client/CrossingRenderer), with the same skins the real ones wear.

The file, big-endian: sides (short), moments (short), then for each side: u0 v0 u1 v1 (float), flags (byte: 1 glows, 2 is thin
enough for light to come through), and for each moment a corner and the two edges that leave it (9 shorts, 1/256 of a pixel).
x is to its right, y up, z ahead, measured from the middle of its body.
"""
import heapq
import os
import struct
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import preview_dragons as P  # noqa: E402

SPECIES = "nightglide cinderhorn tidewyrm rimeback twinstorm thornquill duneskate mirehood lumenmoth".split()
MOMENTS, SIDES, UNIT = 12, 480, 256
HIDE = ("lids", "saddle", "ropes", "bags")
THIN = ("web", "finger", "wing", "forearm", "fin", "ear", "hood", "sail")


def shot(geo, anim, t):
    """Every side of every box at one moment: corner, edge, edge."""
    mats, out = P.bone_matrices(geo, anim, t), []
    for b in geo["bones"]:
        if b["name"] in HIDE:
            continue
        for c in b.get("cubes", []):
            C = np.eye(4)
            if c.get("rotation"):
                pv = np.array([-c["pivot"][0], c["pivot"][1], c["pivot"][2]])
                C = P.affine(t=pv) @ P.affine(P.mc_rot(c["rotation"])) @ P.affine(t=-pv)
            M = mats[b["name"]] @ C
            A = M[:3, :3] @ P.MIRROR
            for f, (o, du, dv) in P.face_frames(c).items():
                if f in c["uv"]:
                    out.append((A @ o + M[:3, 3], A @ du, A @ dv))
    return np.array(out) * (1, 1, -1)


def looks(geo, glow):
    """What each side is painted with, whether any of that glows, and whether it's skin stretched over nothing."""
    tw, th = geo["description"]["texture_width"], geo["description"]["texture_height"]
    uv, flags = [], []
    for b in geo["bones"]:
        if b["name"] in HIDE:
            continue
        thin = any(k in b["name"] for k in THIN)
        for c in b.get("cubes", []):
            for f in P.face_frames(c):
                if f not in c["uv"]:
                    continue
                (u, v), (w, h) = c["uv"][f]["uv"], c["uv"][f]["uv_size"]
                e = 0.02
                uv.append(((u + e) / tw, (v + e) / th, (u + w - e) / tw, (v + h - e) / th))
                x0, x1, y0, y1 = int(min(u, u + w)), int(max(u, u + w)), int(min(v, v + h)), int(max(v, v + h))
                lit = glow[y0:max(y1, y0 + 1), x0:max(x1, x0 + 1), 3].any()
                flags.append((1 if lit else 0) | (2 if thin and min(c["size"]) <= 1.01 else 0))
    return np.array(uv), np.array(flags)


# which way to look (the axis it goes along, from which end), at which moment, and how much that view counts
VIEWS = [(1, 1, 12, 2.0), (1, 1, 3, 2.0), (1, -1, 12, 1.0), (0, 1, 12, 1.2), (0, -1, 12, 1.2), (0, 1, 3, 1.0), (0, -1, 8, 1.0), (2, 1, 12, 0.6), (2, -1, 12, 0.6)]


def seen_first(S, uv, tex, most):
    """
    Holds the model up to the light from below, above, both sides and both ends. Whoever fills the most of the outline that
    nobody has filled yet goes next, with something extra for being what you'd really see there. So however short the list is cut,
    what is left has a whole neck and a whole tail. Sides nobody ever sees don't make it at all.
    """
    th, tw = tex.shape[:2]
    n, cover, shown = S.shape[1], [[] for _ in range(S.shape[1])], np.zeros(S.shape[1])
    value, base = [], 0
    for axis, way, moment, counts in VIEWS:
        a, b = [k for k in range(3) if k != axis]
        who, cell, deep = [], [], []
        for i in range(n):
            o, e, f = S[moment, i]
            nu, nv = (max(2, int(np.linalg.norm(v) / 0.6) + 1) for v in (e, f))
            u, v = (g.ravel() for g in np.meshgrid((np.arange(nu) + 0.5) / nu, (np.arange(nv) + 0.5) / nv))
            x = ((uv[i, 0] + (uv[i, 2] - uv[i, 0]) * u) * tw).astype(int) % tw
            y = ((uv[i, 1] + (uv[i, 3] - uv[i, 1]) * v) * th).astype(int) % th
            on = tex[y, x, 3] > 25
            p = (o + e * u[:, None] + f * v[:, None])[on]
            who.append(np.full(len(p), i))
            cell.append((np.floor(p[:, a]).astype(int) + 128) * 256 + np.floor(p[:, b]).astype(int) + 128)
            deep.append(p[:, axis] * way)
        who, cell, deep = np.concatenate(who), np.concatenate(cell), np.concatenate(deep)
        near = np.lexsort((deep, cell))                  # from below: the lowest is the one you see
        first = near[np.unique(cell[near], return_index=True)[1]]
        shown += np.bincount(who[first], minlength=n) * counts
        for i in range(n):
            cover[i].append(np.unique(cell[who == i]) + base)
        base += 256 * 256
        value.append(np.full(256 * 256, counts))
    cover, value = [np.concatenate(c) for c in cover], np.concatenate(value)
    extra = shown * 0.5
    heap = [(-(value[c].sum() + extra[i]), i) for i, c in enumerate(cover) if shown[i] > 0]
    heapq.heapify(heap)
    order = []
    while heap and len(order) < most:                    # what somebody adds can only go down, so only the front has to be asked again
        _, i = heapq.heappop(heap)
        now = -(value[cover[i]].sum() + extra[i])
        if heap and now > heap[0][0]:
            heapq.heappush(heap, (now, i))
            continue
        value[cover[i]] = 0
        order.append(i)
    return np.array(order)


def baked(sid, most=None, files=None):
    """
    (sides at every moment, their paint, their flags) of one kind. The moments are first, the glide is last. Up
    to so many sides, the ones that matter most first; or, for the studio, every last one.
    """
    geo, anims, tex, glow = files or P.load(sid)
    fly, glide = anims["animation.dragon.fly"], anims["animation.dragon.glide"]
    ln = fly["animation_length"]
    S = np.stack([shot(geo, fly, ln * i / MOMENTS) for i in range(MOMENTS)] + [shot(geo, glide, 0.0)])  # moment, side, 3, 3
    uv, flags = looks(geo, glow)
    S[:, :, 0] -= (0, middle(geo, anims), 0)
    if most is None:
        return S, uv, flags
    order = seen_first(S, uv, tex, most)
    return S[:, order], uv[order], flags[order]


def main():
    out = os.path.join(P.ROOT, "flock")
    os.makedirs(out, exist_ok=True)
    for sid in SPECIES:
        S, uv, flags = baked(sid, SIDES)
        assert nose_first(sid), sid
        with open(os.path.join(out, sid + ".bin"), "wb") as f:
            f.write(struct.pack(">hh", len(uv), MOMENTS + 1))
            for i in range(len(uv)):
                f.write(struct.pack(">4fb", *uv[i], int(flags[i])))
                f.write(np.clip(np.round(S[:, i].reshape(-1) * UNIT), -32768, 32767).astype(">i2").tobytes())
        c = np.concatenate([S[-1, :, 0], S[-1, :, 0] + S[-1, :, 1] + S[-1, :, 2]])
        print(f"{sid:11s} {len(uv)} sides, half a span {np.abs(c[:, 0]).max():.0f} px, long {np.ptp(c[:, 2]):.0f} px")


def nose_first(sid):
    """x to its right, z ahead: if the head isn't in front of the tail, a whole sky of them goes over backwards."""
    geo, anims, _, _ = P.load(sid)
    mats = P.bone_matrices(geo, anims["animation.dragon.glide"], 0)
    at = lambda b: -(mats[b["name"]] @ np.array([-b["pivot"][0], b["pivot"][1], b["pivot"][2], 1.0]))[2]
    heads, tails = [at(b) for b in geo["bones"] if b["name"].startswith("head")], [at(b) for b in geo["bones"] if b["name"].startswith("tail")]
    return min(heads) > 8 > 0 > min(tails)


def middle(geo, anims):
    """How high the middle of its body is while it glides."""
    b = next(b for b in geo["bones"] if b["name"] == "body")
    ys = [c["origin"][1] + c["size"][1] / 2 for c in b["cubes"]]
    return float(np.median(ys))


if __name__ == "__main__":
    main()

"""
Markings: what a dragon gets from its parents on top of a coat. Socks, a blaze, stripes and so on, one mask for each kind of body.

A mask only says how much of the marking there is at each pixel. The colour is worked out in the game from the coat underneath
(dev.skyborne.client.Hide), so a pale blaze suits whoever is wearing it. Three markings share a picture, one in each of red, green and
blue: dragon_<species>_marks0.png, _marks1.png and _marks2.png. The order is the one in dev.skyborne.entity.Coat.

Run on its own it only paints the masks: python3 tools/marks.py
"""
import math
import os

from coats import _hash, cell, cube_pos, noise3
from dragonkit import FLIP_V, write_png

WINGS = ("web", "skate", "moth", "feather")
SKIN = ("hide", "fuzz", "ruff", "fur", "rock", "plate", "ear", "wingbone", "webfoot", "hood", "fin", "fin_flat", "horn_fin", "lids", "lid", "dark", "streamer") + WINGS


class Body:
    """Where things are on this one: how long its tail is, how far out its wings go."""

    def __init__(self, m):
        def reach(pick, axis, far):
            v = [far(c.origin[axis], c.origin[axis] + c.size[axis]) for b in m.bones for c in b.cubes if pick(b, c)]
            return far(v) if v else 0
        self.sid = m.sid
        self.seed = sum(map(ord, m.sid))
        self.span = reach(lambda b, c: c.style in WINGS + ("wingbone",), 0, max)
        self.tail = reach(lambda b, c: b.name.startswith("tail"), 2, max)
        self.rump = reach(lambda b, c: b.name == "tail1", 2, min)
        self.nose = reach(lambda b, c: b.name.startswith("head") and c.style in SKIN, 2, min)
        self.crown = reach(lambda b, c: b.name.startswith("head") and c.style in SKIN, 1, max)
        self.back = reach(lambda b, c: b.name == "body" and c.style in SKIN, 1, max)
        self.head = {}
        for b in m.bones:
            if b.name in ("head", "head2"):
                xs = [c.origin[0] + c.size[0] / 2 for c in b.cubes if c.style in SKIN]
                self.head[b.name] = (sum(xs) / len(xs), reach(lambda q, c: q is b and c.style in SKIN, 2, max))


def rough(p, k, seed, size):
    return (noise3(p[0] * k, p[1] * k, p[2] * k, seed) - 0.5) * size


def kind(bone):
    if "wing" in bone or "forearm" in bone or "finger" in bone or "web" in bone:
        return "wing"
    if bone.startswith("tail"):
        return "tail"
    if bone.startswith("head") or bone in ("jaw", "jaw2", "lids", "lids2", "brows") or "ear" in bone:
        return "head"
    if bone.startswith("neck"):
        return "neck"
    if bone.endswith(("_leg", "_shin", "_foot")):
        return "leg"
    return "body"


def socks(b, bone, where, c, f, p):
    s = b.seed
    if where == "leg":
        return p[1] + rough(p, 0.5, s, 3.0) < (5.2 if "shin" in bone or "foot" in bone else 0)
    if where == "tail":
        return p[2] + rough(p, 0.35, s, 5) > b.rump + (b.tail - b.rump) * 0.74
    if where == "wing":
        return abs(p[0]) + rough(p, 0.18, s, 7) > b.span * 0.84
    return False


def blaze(b, bone, where, c, f, p):
    s = b.seed + 1
    if where == "head":
        mid, back = b.head.get("head2" if bone.endswith("2") else "head", (0, 0))
        t = (p[2] - b.nose) / max(1.0, back - b.nose)                       # 0 at the nose, 1 at the back of the head
        return f != "down" and abs(p[0] - mid) + rough(p, 0.6, s, 0.9) < 0.75 + 1.7 * max(0, 0.42 - t) * 1.6 + 0.5 * math.sin(t * 9)
    if where == "neck":
        return f in ("down",) or f == "north" and abs(p[0]) < 2.2 + rough(p, 0.5, s, 2)
    if where == "body":
        return f in ("down", "north", "east", "west") and p[1] + p[2] * 0.55 + rough(p, 0.4, s, 3) < b.back - 11.5
    return False


def stripes(b, bone, where, c, f, p):
    s = b.seed + 2
    if where == "wing":
        a = math.atan2(p[2] + 2, abs(p[0]) + 6)
        return math.sin(a * 17 + rough(p, 0.12, s, 4.5)) > 0.45 and abs(p[0]) < b.span * (0.95 + rough(p, 0.3, s, 0.3))
    if where == "leg":
        return math.sin(p[1] * 1.6 + rough(p, 0.5, s, 3)) > 0.5 and p[1] > 2
    if f == "down" or where == "body" and p[1] < b.back - 8 + rough(p, 0.5, s, 5):
        return False
    return math.sin(p[2] * 1.05 + abs(p[0]) * 0.4 + rough(p, 0.25, s, 5)) > 0.42


def patches(b, bone, where, c, f, p):
    s = b.seed + 3
    k = 0.085 if where == "wing" else 0.15
    return noise3(p[0] * k + 3, p[1] * k, p[2] * k, s) * 0.8 + noise3(p[0] * k * 3, p[1] * k * 3, p[2] * k * 3, s + 50) * 0.2 > 0.565


def spots(b, bone, where, c, f, p):
    s = b.seed + 4
    if where == "wing":
        return cell(p[0] * 0.17, 0, p[2] * 0.17, s) < 0.30
    if f == "down" or where == "head" and p[2] < b.nose + 4:
        return False
    return cell(p[0] * 0.34, p[1] * 0.34, p[2] * 0.34, s) < 0.31


def cape(b, bone, where, c, f, p):
    """A mask over the eyes, and a cape across its shoulders and down its back."""
    s = b.seed + 5
    if where == "head":
        back = b.head.get("head2" if bone.endswith("2") else "head", (0, 0))[1]
        t = (p[2] - b.nose) / max(1.0, back - b.nose)
        return f != "down" and 0.34 + rough(p, 0.7, s, 0.2) < t < 1.1 and p[1] > b.crown - 7
    if where == "wing":
        return abs(p[0]) + rough(p, 0.2, s, 9) < b.span * 0.36
    if where in ("neck", "body", "tail"):
        fall = max(0.0, (p[2] - b.rump) / max(1.0, b.tail - b.rump))
        return f != "down" and (f == "up" or p[1] + rough(p, 0.45, s, 3.4) > b.back - 3.4 - 2 * fall) and fall < 0.8 + rough(p, 0.5, s, 0.4)
    return False


def bands(b, bone, where, c, f, p):
    s = b.seed + 6
    if where == "wing":
        t = (abs(p[0]) + abs(p[2]) * 0.18 + rough(p, 0.16, s, 4.5)) / b.span
        return 0.44 < t < 0.56 or 0.68 < t < 0.75
    if where == "tail":
        t = (p[2] - b.rump) / max(1.0, b.tail - b.rump)
        return 0.34 < t < 0.48 or 0.62 < t < 0.72 or 0.84 < t < 0.92
    if where == "neck":
        return math.sin(p[2] * 0.9) > 0.55
    return False


def speckles(b, bone, where, c, f, p):
    s = b.seed + 7
    many = 0.07 if where != "wing" else 0.045 + 0.09 * min(1.0, abs(p[0]) / b.span)
    if where in ("head", "leg") or f == "down" and where != "wing":
        many *= 0.45
    x, y, z = math.floor(p[0] * 1.02), math.floor(p[1] * 1.02), math.floor(p[2] * 1.02)
    return _hash(x, y, z, s) < many


def lace(b, bone, where, c, f, p):
    """Paler and paler toward the edge of the wing, and a line all the way down its back."""
    s = b.seed + 8
    if where == "wing":
        t = (abs(p[0]) / b.span) * 0.62 + max(0.0, p[2] + 6) / 40 + rough(p, 0.22, s, 0.16)
        return max(0.0, min(1.0, (t - 0.52) * 2.6))
    if where in ("body", "neck", "tail") and f == "up":
        return abs(p[0]) < 0.8 + rough(p, 0.7, s, 0.8)
    if "ear" in bone:
        return 0.7
    return False


# the order in dev.skyborne.entity.Coat.MARKS
MARKS = [socks, blaze, stripes, patches, spots, cape, bands, speckles, lace]


def write(m, folder):
    """The three masks for one kind of dragon. Its layout has to have been worked out already."""
    n, body = m.tex, Body(m)
    px = [[[[0, 0, 0] for _ in range(n)] for _ in range(n)] for _ in range(3)]
    for b in m.bones:
        where = kind(b.name)
        for c in b.cubes:
            if c.style not in SKIN:
                continue
            for f, (u, v, w, h) in c.uv.items():
                for j in range(h):
                    row = v + (h - 1 - j if f in FLIP_V else j)
                    for i in range(w):
                        p = cube_pos(c, f, (i + 0.5) / w, (j + 0.5) / h)
                        for k, fn in enumerate(MARKS):
                            t = float(fn(body, b.name, where, c, f, p))
                            px[k // 3][row][u + i][k % 3] = int(255 * max(0.0, min(1.0, t)))
    for k in range(3):
        write_png(os.path.join(folder, f"dragon_{m.sid}_marks{k}.png"), [[(*q, 255) for q in line] for line in px[k]], n, n)


def one(fn):
    import gen_dragons
    m = fn()[0]
    m.layout()
    write(m, os.path.join(gen_dragons.ROOT, "textures", "entity"))
    return m.sid


if __name__ == "__main__":
    import sys
    from concurrent.futures import ProcessPoolExecutor
    import gen_dragons
    todo = [fn for fn in gen_dragons.SPECIES if len(sys.argv) < 2 or fn.__name__ in sys.argv[1:]]
    with ProcessPoolExecutor(max_workers=5) as pool:
        for sid in pool.map(one, todo):
            print("marks", sid)

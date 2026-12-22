"""
Renders the generated dragons to PNG contact sheets so their shape and poses can be checked without the game.

    python3 tools/preview_dragons.py [species ...] --out <folder>

It reads the same geo, texture, glowmask and animation files the mod loads, and applies GeckoLib's rules:
Bedrock x is mirrored, bone and cube rotations negate x and y, rotations apply in Z, Y, X order about the
pivot, and an animation's translation negates x. Needs Pillow and NumPy.
"""
import argparse, json, math, os, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets", "skyborne")


def rot_zyx(rx, ry, rz):
    """GeckoLib: poseStack.rotate Z, then Y, then X (radians, already converted to MC signs)."""
    cx, sx, cy, sy, cz, sz = math.cos(rx), math.sin(rx), math.cos(ry), math.sin(ry), math.cos(rz), math.sin(rz)
    Rx = np.array([[1, 0, 0], [0, cx, -sx], [0, sx, cx]])
    Ry = np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]])
    Rz = np.array([[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]])
    return Rz @ Ry @ Rx


def affine(R=None, t=None):
    M = np.eye(4)
    if R is not None:
        M[:3, :3] = R
    if t is not None:
        M[:3, 3] = t
    return M


def mc_rot(r):
    r = r or [0, 0, 0]
    return rot_zyx(math.radians(-r[0]), math.radians(-r[1]), math.radians(r[2]))


def sample(channel, t, length):
    """Linear interpolation of a keyframe dict at time t (good enough for previews)."""
    if channel is None:
        return None
    if isinstance(channel, list):
        return channel
    keys = sorted((float(k), v["vector"] if isinstance(v, dict) else v) for k, v in channel.items())
    if len(keys) == 1 or t <= keys[0][0]:
        return keys[0][1]
    for (t0, v0), (t1, v1) in zip(keys, keys[1:]):
        if t0 <= t <= t1:
            a = 0 if t1 == t0 else (t - t0) / (t1 - t0)
            return [v0[i] + (v1[i] - v0[i]) * a for i in range(3)]
    return keys[-1][1]


def bone_matrices(geo, anim, t):
    bones = {b["name"]: b for b in geo["bones"]}
    length = anim.get("animation_length", 1) if anim else 1
    mats = {}

    def get(name):
        if name in mats:
            return mats[name]
        b = bones[name]
        parent = get(b["parent"]) if b.get("parent") else np.eye(4)
        piv = np.array([-b["pivot"][0], b["pivot"][1], b["pivot"][2]])
        rest = b.get("rotation", [0, 0, 0])
        ch = (anim or {}).get("bones", {}).get(name, {})
        ar = sample(ch.get("rotation"), t, length) or [0, 0, 0]
        ap = sample(ch.get("position"), t, length) or [0, 0, 0]
        sc = sample(ch.get("scale"), t, length) or [1, 1, 1]
        R = mc_rot([rest[0] + ar[0], rest[1] + ar[1], rest[2] + ar[2]])
        M = (affine(t=np.array([-ap[0], ap[1], ap[2]])) @ affine(t=piv) @ affine(R) @ affine(np.diag(sc)) @ affine(t=-piv))
        mats[name] = parent @ M
        return mats[name]

    for n in bones:
        get(n)
    return mats


def layered(base, extra, t):
    """One still frame of `extra` added on top of `base`, the way the game adds roars and landings to walking or flying."""
    out = {}
    for name in set(base["bones"]) | set(extra["bones"]):
        ch = {}
        for key, neutral, op in (("rotation", 0.0, np.add), ("position", 0.0, np.add), ("scale", 1.0, np.multiply)):
            v = np.full(3, neutral)
            for a, at in ((base, 0.0), (extra, t)):
                c = a["bones"].get(name, {}).get(key)
                if c:
                    v = op(v, sample(c, at, a.get("animation_length", 1)))
            ch[key] = {"0": {"vector": [float(x) for x in v]}}
        out[name] = ch
    return {"loop": True, "animation_length": 1, "bones": out}


def face_frames(c):
    g = c.get("inflate", 0)
    x0, y0, z0 = (v - g for v in c["origin"])
    w, h, d = (v + 2 * g for v in c["size"])
    x1, y1, z1 = x0 + w, y0 + h, z0 + d
    P = lambda x, y, z: np.array([x, y, z], float)
    # corner, then the full width and height vectors of the face
    return {
        "north": (P(x0, y1, z0), P(w, 0, 0), P(0, -h, 0)),
        "south": (P(x1, y1, z1), P(-w, 0, 0), P(0, -h, 0)),
        # GeckoLib's actual mapping (see dragonkit.JSON_FACE): "west" sits on +x, "east" on -x, "up" runs back to front
        "west": (P(x1, y1, z0), P(0, 0, d), P(0, -h, 0)),
        "east": (P(x0, y1, z1), P(0, 0, -d), P(0, -h, 0)),
        "up": (P(x0, y1, z1), P(w, 0, 0), P(0, 0, -d)),
        "down": (P(x0, y0, z0), P(w, 0, 0), P(0, 0, d)),
    }


MIRROR = np.diag([-1.0, 1.0, 1.0])


def texels(geo, tex, glow, anim, t, hide=(), overlays=()):
    """Every visible texel as (corner, u vector, v vector, colour, glows?) in game space."""
    mats = bone_matrices(geo, anim, t)
    C0, DU, DV, COL, GL = [], [], [], [], []
    for b in geo["bones"]:
        if b["name"] in hide:
            continue
        M = mats[b["name"]]
        for c in b.get("cubes", []):
            C = np.eye(4)
            if c.get("rotation"):
                pv = np.array([-c["pivot"][0], c["pivot"][1], c["pivot"][2]])
                C = affine(t=pv) @ affine(mc_rot(c["rotation"])) @ affine(t=-pv)
            T = M @ C
            A = T[:3, :3] @ MIRROR
            for f, (o, du, dv) in face_frames(c).items():
                if f not in c["uv"]:
                    continue
                u, v = c["uv"][f]["uv"]
                fw, fh = c["uv"][f]["uv_size"]
                o2, du2, dv2 = A @ o + T[:3, 3], A @ du / fw, A @ dv / fh
                for layer, lit in [(tex, glow)] + [(x, None) for x in overlays]:
                    block = layer[v:v + fh, u:u + fw]
                    jj, ii = np.nonzero(block[..., 3] >= 128)
                    if len(ii) == 0:
                        continue
                    col = block[jj, ii, :3].astype(float)
                    g = np.zeros(len(ii), bool)
                    if lit is not None:
                        gb = lit[v:v + fh, u:u + fw]
                        g = gb[jj, ii, 3] > 128
                        col[g] = gb[jj, ii, :3][g]
                    C0.append(o2 + ii[:, None] * du2 + jj[:, None] * dv2)
                    DU.append(np.repeat(du2[None], len(ii), 0))
                    DV.append(np.repeat(dv2[None], len(ii), 0))
                    COL.append(col)
                    GL.append(g)
    return tuple(np.concatenate(x) for x in (C0, DU, DV, COL, GL))


def render(geo, tex, glow, anim, t, yaw, pitch, size=420, scale=None, night=False, hide=(), overlays=(), bg=None):
    """Draws the model with a depth buffer by scattering points over every texel."""
    c0, du, dv, col, gl = texels(geo, tex, glow, anim, t, hide, overlays)
    pitch = -pitch                                 # positive looks down on it
    cy, sy, cp, sp = math.cos(math.radians(yaw)), math.sin(math.radians(yaw)), math.cos(math.radians(pitch)), math.sin(math.radians(pitch))
    V = np.array([[1, 0, 0], [0, cp, -sp], [0, sp, cp]]) @ np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]])
    n = np.cross(du, dv)
    n /= np.maximum(np.linalg.norm(n, axis=1, keepdims=True), 1e-9)
    light = np.array([0.4, 0.85, -0.35])
    light /= np.linalg.norm(light)
    k = 0.55 + 0.45 * np.abs(n @ light)
    k = np.where(gl, 1.0, k * (0.45 if night else 1.0))[:, None]
    col = col * k
    c0, du, dv = c0 @ V.T, du @ V.T, dv @ V.T
    ends = np.concatenate([c0, c0 + du + dv])
    lo, hi = ends.min(0), ends.max(0)
    ss = 2
    W = size * ss
    sc = scale * ss if scale else W * 0.86 / max(hi[0] - lo[0], hi[1] - lo[1])
    mx, my = (lo[0] + hi[0]) / 2, (lo[1] + hi[1]) / 2
    img = np.empty((W * W, 3))
    img[:] = bg or ((14, 18, 28) if night else (196, 210, 222))
    depth = np.full(W * W, np.inf)
    m = max(2, int(math.ceil(sc * 1.25)))
    s = (np.arange(m) + 0.5) / m
    for a in s:
        for b in s:
            p = c0 + du * a + dv * b
            x = np.floor(W / 2 + (p[:, 0] - mx) * sc).astype(int)
            y = np.floor(W / 2 - (p[:, 1] - my) * sc).astype(int)
            ok = (x >= 0) & (x < W) & (y >= 0) & (y < W)
            idx, z, cc = (y * W + x)[ok], p[ok, 2], col[ok]
            order = np.argsort(-z)                 # nearest written last
            idx, z, cc = idx[order], z[order], cc[order]
            win = z < depth[idx]
            idx, z, cc = idx[win], z[win], cc[win]
            depth[idx] = z
            img[idx] = cc
    return Image.fromarray(img.reshape(W, W, 3).clip(0, 255).astype("uint8")).resize((size, size), Image.LANCZOS)


def load(sid):
    geo = json.load(open(os.path.join(ROOT, "geckolib", "models", "entity", f"dragon_{sid}.geo.json")))["minecraft:geometry"][0]
    anims = json.load(open(os.path.join(ROOT, "geckolib", "animations", "entity", f"dragon_{sid}.animation.json")))["animations"]
    tex = np.array(Image.open(os.path.join(ROOT, "textures", "entity", f"dragon_{sid}.png")).convert("RGBA"))
    glow = np.array(Image.open(os.path.join(ROOT, "textures", "entity", f"dragon_{sid}_glowmask.png")).convert("RGBA"))
    return geo, anims, tex, glow


VIEWS = [
    ("idle", 0.6, 35, 20, False, "idle 3/4"),
    ("idle", 1.0, 90, 5, False, "idle side"),
    ("glide", 0.0, 20, 50, False, "glide"),
    ("fly", 0.25, -35, 15, False, "fly downstroke"),
    ("sit", 1.0, 140, 20, False, "sit (back)"),
    ("idle", 0.6, 35, 20, True, "night glow"),
]


def sheet(sid, out, views=VIEWS, size=360):
    geo, anims, tex, glow = load(sid)
    tiles = []
    for name, t, yaw, pitch, night, label in views:
        img = render(geo, tex, glow, anims["animation.dragon." + name], t, yaw, pitch, size, night=night)
        ImageDraw.Draw(img).text((8, 6), f"{sid} · {label}", fill=(255, 255, 255) if night else (20, 24, 32))
        tiles.append(img)
    cols = 3
    rows = math.ceil(len(tiles) / cols)
    canvas = Image.new("RGB", (cols * size, rows * size), (0, 0, 0))
    for i, im in enumerate(tiles):
        canvas.paste(im, ((i % cols) * size, (i // cols) * size))
    os.makedirs(out, exist_ok=True)
    path = os.path.join(out, f"preview_{sid}.png")
    canvas.save(path)
    return path


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("species", nargs="*")
    ap.add_argument("--out", required=True)
    a = ap.parse_args()
    sids = a.species or list(__import__("coats").COATS)
    for s in sids:
        print(sheet(s, a.out))

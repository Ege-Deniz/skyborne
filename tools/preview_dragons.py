"""
Renders the generated dragons to PNG contact sheets so their shape and poses can be checked without the game.

    python3 tools/preview_dragons.py [species ...] --out <folder>          # the whole dragon, a sheet for each
    python3 tools/preview_dragons.py --faces --out <folder>                # everyone's face, from where you'd be standing
    python3 tools/preview_dragons.py --act eat bow --out <folder>          # one-off movements, frame by frame, on top of idle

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


def seen(geo, tex, glow, anim, t, eye, at, size=300, screen=1080, fov=70, hide=("saddle",), ss=2, night=False):
    """What somebody standing at `eye` and looking at `at` (both in model pixels, game space) sees on a screen this many pixels high."""
    c0, du, dv, col, gl = texels(geo, tex, glow, anim, t, hide)
    eye, at = np.array(eye, float), np.array(at, float)
    fwd = (at - eye) / np.linalg.norm(at - eye)
    right = np.cross([0.0, 1.0, 0.0], fwd)
    right /= np.linalg.norm(right)
    V = np.array([right, np.cross(fwd, right), fwd])
    n = np.cross(du, dv)
    n /= np.maximum(np.linalg.norm(n, axis=1, keepdims=True), 1e-9)
    light = np.array([0.4, 0.85, -0.35]) / np.linalg.norm([0.4, 0.85, -0.35])
    col = col * np.where(gl, 1.0, (0.55 + 0.45 * np.abs(n @ light)) * (0.45 if night else 1.0))[:, None]
    c0, du, dv = (c0 - eye) @ V.T, du @ V.T, dv @ V.T
    W, f = size * ss, screen / 2 / math.tan(math.radians(fov / 2)) * ss
    mid = c0 + (du + dv) / 2
    near = mid[:, 2] > 4
    px = np.abs(mid[:, :2] / np.maximum(mid[:, 2:], 1) * f).max(1) < W * 0.5 + 40 * ss
    c0, du, dv, col = (a[near & px] for a in (c0, du, dv, col))
    img = np.empty((W * W, 3))
    img[:] = (14, 18, 28) if night else (196, 210, 222)
    if not len(c0):
        return Image.fromarray(img.reshape(W, W, 3).astype("uint8")).resize((size, size))
    depth = np.full(W * W, np.inf)
    m = max(2, int(math.ceil(f / c0[:, 2].min() * 1.25)))
    s = (np.arange(m) + 0.5) / m
    for a in s:
        for b in s:
            p = c0 + du * a + dv * b
            x, y = np.floor(W / 2 + p[:, 0] / p[:, 2] * f).astype(int), np.floor(W / 2 - p[:, 1] / p[:, 2] * f).astype(int)
            ok = (x >= 0) & (x < W) & (y >= 0) & (y < W)
            idx, z, cc = (y * W + x)[ok], p[ok, 2], col[ok]
            order = np.argsort(-z)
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


# DragonSpecies.scale, and how many neck bones share the turn of the head (DragonRenderer.NECK_BONES)
SCALE = dict(nightglide=1.0, cinderhorn=1.25, tidewyrm=1.1, rimeback=1.05, twinstorm=1.0, thornquill=0.9, duneskate=1.1, mirehood=1.15, lumenmoth=0.95)
NECK_BONES = dict(nightglide=2, cinderhorn=1, tidewyrm=3, rimeback=3, twinstorm=1, thornquill=1, duneskate=1, mirehood=3, lumenmoth=1)


def lids(anims, sid, how):
    """The eyes are a layer of their own in the game: open, half or shut, whatever the rest is doing."""
    return {b: {"scale": [1, how, 1]} for b in anims["animation.dragon.eyes_shut"]["bones"]}


def eye_point(geo, anim, t):
    mats = bone_matrices(geo, anim, t)
    pts = [(mats[b["name"]] @ np.array([-c["origin"][0] - c["size"][0] / 2, c["origin"][1] + c["size"][1] / 2, c["origin"][2] + c["size"][2] / 2, 1]))[:3]
           for b in geo["bones"] if b["name"].startswith("lids") for c in b["cubes"]]
    return np.mean(pts, 0)


def facing(sid, geo, base, t, blocks, open_, anims):
    """Idle, with its head turned up or down to look at a player's eyes this many blocks away, as DragonRenderer does it."""
    still = layered(base, {"bones": {}, "animation_length": 1}, t)
    at = eye_point(geo, still, 0)
    pitch = max(-35, min(35, -math.degrees(math.atan2(1.62 * 16 / SCALE[sid] - at[1], blocks * 16 / SCALE[sid]))))
    n = NECK_BONES[sid]
    turn = ["neck", "neck2", "neck3"][:2 if sid == "twinstorm" else n] + ["head", "head2"]
    for b in turn:
        if b in still["bones"] or any(x["name"] == b for x in geo["bones"]):
            ch = still["bones"].setdefault(b, {})
            r = sample(ch.get("rotation"), 0, 1) or [0, 0, 0]
            ch["rotation"] = [r[0] + pitch / (n + 1), r[1], r[2]]
    still["bones"].update(lids(anims, sid, open_))
    return still


def faces(sids, out, night=False, name="faces"):
    """Straight ahead at 3 and 6 blocks (that one twice as large), three-quarter, half shut and shut."""
    size, rows = 300, []
    for sid in sids:
        geo, anims, tex, glow = load(sid)
        k, idle, tiles = SCALE[sid], anims["animation.dragon.idle"], []
        for blocks, yaw, open_, zoom, label in ((3, 0, 0.01, 1, "3 blocks"), (6, 0, 0.01, 2, "6 blocks, x2"), (3, 38, 0.01, 1, "from the side"), (3, 0, 0.45, 1, "half shut"), (3, 0, 1, 1, "shut")):
            pose = facing(sid, geo, idle, 0, blocks, open_, anims) if yaw == 0 else dict(idle, bones=dict(idle["bones"], **lids(anims, sid, open_)))
            at = eye_point(geo, pose, 0)
            d, a = blocks * 16 / k, math.radians(yaw)
            eye = at + np.array([math.sin(a) * d, 0, -math.cos(a) * d])
            eye[1] = 1.62 * 16 / k
            im = seen(geo, tex, glow, pose, 0, eye, at, size // zoom, night=night)
            im = im.resize((size, size), Image.NEAREST)
            ImageDraw.Draw(im).text((6, 5), f"{sid} · {label}", fill=(255, 255, 255) if night else (20, 24, 32))
            tiles.append(im)
        rows.append(tiles)
    os.makedirs(out, exist_ok=True)
    paths = []
    for i in range(0, len(rows), 3):
        part = rows[i:i + 3]
        sheet_ = Image.new("RGB", (size * len(part[0]), size * len(part)))
        for r, tiles in enumerate(part):
            for q, im in enumerate(tiles):
                sheet_.paste(im, (q * size, r * size))
        paths.append(os.path.join(out, f"{name}_{i // 3 + 1}.png"))
        sheet_.save(paths[-1])
    return paths


def strip(sid, act, out, base="idle", frames=8, size=300, yaw=60, pitch=8, scale=None):
    """One of the one-off movements, evenly sampled, added on top of idle the way the game does it. The line is the ground."""
    geo, anims, tex, glow = load(sid)
    one, under = anims["animation.dragon." + act], anims["animation.dragon." + base]
    eyes_ = anims.get("animation.dragon.eyes_" + act)
    L, tiles = one["animation_length"], []
    for k in range(frames):
        t = L * k / (frames - 1)
        pose = layered(under, one, t)
        open_ = [sample(ch["scale"], t, L) for ch in eyes_["bones"].values()][0][1] if eyes_ else 0.01
        pose["bones"].update(lids(anims, sid, open_))
        im = framed(geo, tex, glow, pose, yaw, pitch, size, scale or 4.4)
        ImageDraw.Draw(im).text((6, 5), f"{sid} · {act} {t:.2f}s", fill=(20, 24, 32))
        tiles.append(im)
    return tiles


def framed(geo, tex, glow, pose, yaw, pitch, size, scale, hide=("saddle",)):
    """The model on a fixed frame with its feet on the ground, so the frames of a strip can be compared."""
    ss, W = 2, size * 2
    c0, du, dv, col, gl = texels(geo, tex, glow, pose, 0, hide)
    a, b = math.radians(yaw), math.radians(-pitch)
    V = np.array([[1, 0, 0], [0, math.cos(b), -math.sin(b)], [0, math.sin(b), math.cos(b)]]) @ np.array([[math.cos(a), 0, math.sin(a)], [0, 1, 0], [-math.sin(a), 0, math.cos(a)]])
    n = np.cross(du, dv)
    n /= np.maximum(np.linalg.norm(n, axis=1, keepdims=True), 1e-9)
    light = np.array([0.4, 0.85, -0.35]) / np.linalg.norm([0.4, 0.85, -0.35])
    col = col * np.where(gl, 1.0, 0.55 + 0.45 * np.abs(n @ light))[:, None]
    under = c0[:, 1] + np.minimum(0, du[:, 1]) + np.minimum(0, dv[:, 1]) < -0.35      # below the ground: red, so it shows
    col[under] = (230, 40, 40)
    mid = V @ np.array([0, 9.0, -4.0])
    c0, du, dv = c0 @ V.T, du @ V.T, dv @ V.T
    img = np.empty((W * W, 3))
    img[:] = (196, 210, 222)
    depth = np.full(W * W, np.inf)
    sc = scale * ss * size / 300
    m = max(2, int(math.ceil(sc * 1.25)))
    s = (np.arange(m) + 0.5) / m
    for p_ in s:
        for q_ in s:
            p = c0 + du * p_ + dv * q_
            x, y = np.floor(W / 2 + (p[:, 0] - mid[0]) * sc).astype(int), np.floor(W * 0.6 - (p[:, 1] - mid[1]) * sc).astype(int)
            ok = (x >= 0) & (x < W) & (y >= 0) & (y < W)
            idx, z, cc = (y * W + x)[ok], p[ok, 2], col[ok]
            order = np.argsort(-z)
            idx, z, cc = idx[order], z[order], cc[order]
            win = z < depth[idx]
            idx, z, cc = idx[win], z[win], cc[win]
            depth[idx] = z
            img[idx] = cc
    im = Image.fromarray(img.reshape(W, W, 3).clip(0, 255).astype("uint8"))
    ImageDraw.Draw(im).line([(0, W * 0.6 + mid[1] * sc), (W, W * 0.6 + mid[1] * sc)], fill=(120, 130, 120))
    return im.resize((size, size), Image.LANCZOS)


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("species", nargs="*")
    ap.add_argument("--out", required=True)
    ap.add_argument("--faces", action="store_true", help="faces only, from where a player stands")
    ap.add_argument("--night", action="store_true")
    ap.add_argument("--act", nargs="+", default=[], help="one-off movements to draw frame by frame")
    ap.add_argument("--frames", type=int, default=8)
    ap.add_argument("--yaw", type=float, default=60)
    a = ap.parse_args()
    sids = a.species or list(__import__("coats").COATS)
    if a.faces:
        print(*faces(sids, a.out, a.night, "faces_night" if a.night else "faces"), sep="\n")
    for act in a.act:
        rows = [strip(s, act, a.out, frames=a.frames, yaw=a.yaw) for s in sids]
        canvas = Image.new("RGB", (300 * a.frames, 300 * len(rows)))
        for r, tiles in enumerate(rows):
            for q, im in enumerate(tiles):
                canvas.paste(im, (300 * q, 300 * r))
        os.makedirs(a.out, exist_ok=True)
        canvas.save(os.path.join(a.out, f"act_{act}.png"))
        print(os.path.join(a.out, f"act_{act}.png"))
    if not a.faces and not a.act:
        for s in sids:
            print(sheet(s, a.out))

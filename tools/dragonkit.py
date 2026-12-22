"""
dragonkit: the shared machinery behind tools/gen_dragons.py.

A Model is a GeckoLib (Bedrock-format) skeleton of bones and cubes. Every cube face gets its own rectangle in
the texture (per-face UV), so a painter always knows which face it is drawing and which way is up. Each cube
has a style; the species' Painter turns a style into pixels, and can also mark pixels as glowing (they go in
the _glowmask texture, which GeckoLib draws at full brightness).

Coordinates are Bedrock pixels: 16 = one block, y up, the dragon faces -z, "right" is +x.
"""
import json, math, os, random, struct, zlib

FACES = ("north", "south", "east", "west", "up", "down")

# How GeckoLib 5 really maps per-face UVs (read back from a baked model in game):
#   - the JSON face named "west" is drawn on the +x side and "east" on the -x side, each with u running toward the
#     back on +x and toward the front on -x;
#   - "up" has v running from the back (+z) to the front, the opposite of "down".
# Painters work in plain terms instead (east = +x side, u toward the back; up and down both with v toward the back),
# and the two lines below translate: face names are swapped on output and "up" faces are painted upside down.
JSON_FACE = {"east": "west", "west": "east"}
FLIP_V = {"up"}


# ------------------------------------------------------------------ model
class Cube:
    def __init__(self, origin, size, style, pivot=None, rot=None, inflate=0.0, data=None):
        self.origin = [float(v) for v in origin]
        self.size = [round(float(v), 3) for v in size]
        self.px = [max(1, int(round(v))) if v > 0 else 0 for v in size]      # how many texture pixels each side gets
        self.style = style
        self.pivot = pivot
        self.rot = rot
        self.inflate = inflate
        self.data = data or {}
        self.uv = {}


class Bone:
    def __init__(self, name, parent, pivot, rot=None):
        self.name, self.parent, self.pivot, self.rot = name, parent, [float(v) for v in pivot], rot
        self.cubes = []


class Model:
    def __init__(self, sid, tex=128):
        self.sid, self.tex = sid, tex
        self.bones = []
        self.by_name = {}

    def bone(self, name, parent, pivot, rot=None):
        b = Bone(name, parent, pivot, rot)
        self.bones.append(b)
        self.by_name[name] = b
        return name

    def cube(self, bone, origin, size, style, pivot=None, rot=None, inflate=0.0, **data):
        c = Cube(origin, size, style, pivot, rot, inflate, data)
        self.by_name[bone].cubes.append(c)
        return c

    def pair(self, bone, origin, size, style, pivot=None, rot=None, **data):
        """A cube on the right (+x) and its mirror image on the left. Both go in the same bone."""
        self.cube(bone, origin, size, style, pivot, rot, **data)
        o, sz, pv, rt = mirror_cube(origin, size, pivot, rot)
        self.cube(bone, o, sz, style, pv, rt, **dict(data, mirrored=True))

    def mirror_bone(self, src, dst, parent):
        """Copy bone src (and its cubes) to dst, mirrored across x = 0."""
        b = self.by_name[src]
        p = [-b.pivot[0], b.pivot[1], b.pivot[2]]
        r = None if b.rot is None else [b.rot[0], -b.rot[1], -b.rot[2]]
        self.bone(dst, parent, p, r)
        for c in b.cubes:
            o, s, pv, rt = mirror_cube(c.origin, c.size, c.pivot, c.rot)
            self.cube(dst, o, s, c.style, pv, rt, c.inflate, **dict(c.data, mirrored=not c.data.get("mirrored", False)))

    # ---------------------------------------------------------- texture layout
    def layout(self):
        rects = []
        for b in self.bones:
            for c in b.cubes:
                w, h, d = c.px
                skip = c.data.get("skip", ())
                dims = {"north": (w, h), "south": (w, h), "east": (d, h), "west": (d, h), "up": (w, d), "down": (w, d)}
                for f in FACES:
                    fw, fh = dims[f]
                    if f in skip:
                        continue
                    if fw > 0 and fh > 0:
                        rects.append((fh, fw, c, f))
        rects.sort(key=lambda r: (-r[0], -r[1]))
        x = y = shelf = 0
        for fh, fw, c, f in rects:
            if x + fw > self.tex:
                x, y, shelf = 0, y + shelf, 0
            if y + fh > self.tex:
                raise SystemExit(f"{self.sid}: texture {self.tex} too small")
            c.uv[f] = (x, y, fw, fh)
            x += fw
            shelf = max(shelf, fh)
        return y + shelf

    def geo_json(self):
        bones = []
        for b in self.bones:
            e = {"name": b.name, "pivot": b.pivot}
            if b.parent:
                e["parent"] = b.parent
            if b.rot:
                e["rotation"] = b.rot
            cubes = []
            for c in b.cubes:
                ce = {"origin": c.origin, "size": c.size,
                      "uv": {JSON_FACE.get(f, f): {"uv": [u, v], "uv_size": [w, h]} for f, (u, v, w, h) in c.uv.items()}}
                if c.inflate:
                    ce["inflate"] = c.inflate
                if c.rot:
                    ce["pivot"] = c.pivot
                    ce["rotation"] = c.rot
                cubes.append(ce)
            if cubes:
                e["cubes"] = cubes
            bones.append(e)
        return {"format_version": "1.12.0", "minecraft:geometry": [{
            "description": {"identifier": f"geometry.skyborne.dragon_{self.sid}",
                            "texture_width": self.tex, "texture_height": self.tex,
                            "visible_bounds_width": 14, "visible_bounds_height": 8, "visible_bounds_offset": [0, 1.5, 0]},
            "bones": bones}]}


def loft(m, bone, stations, style="hide", step=3.0, cut=0.24, cx=0.0, **data):
    """
    A smooth, tapering tube along z. stations: [(z, y centre, width, height), ...] from front to back. Each slice is
    two crossed boxes, which gives it bevelled corners instead of a square section.
    """
    n_all = 0
    for (z0, y0, w0, h0), (z1, y1, w1, h1) in zip(stations, stations[1:]):
        n = max(1, round(abs(z1 - z0) / step))
        for k in range(n):
            t = (k + 0.5) / n
            z, d = z0 + (z1 - z0) * k / n, (z1 - z0) / n
            w, h, y = w0 + (w1 - w0) * t, h0 + (h1 - h0) * t, y0 + (y1 - y0) * t
            info = dict(data, yr=(y - h / 2, y + h / 2), slice=n_all)
            if min(w, h) < 3.0:
                m.cube(bone, [cx - w / 2, y - h / 2, z], [w, h, d], style, core=True, **info)
            else:
                r = min(1.6, cut * min(w, h))
                m.cube(bone, [cx - w / 2, y - h / 2 + r, z], [w, h - 2 * r, d], style, **info)
                m.cube(bone, [cx - w / 2 + r, y - h / 2, z], [w - 2 * r, h, d], style, core=True, **info)
            n_all += 1


def limb(m, bone, a, b, start, end, style="hide", pieces=2, **data):
    """A tapering limb from joint a to joint b ((x, y, z) each). start/end = (width, depth) at either end."""
    dy, dz = b[1] - a[1], b[2] - a[2]
    length = math.hypot(dy, dz)
    ang = math.degrees(math.atan2(dz, -dy))
    lo, hi = min(a[1], b[1]), max(a[1], b[1])
    for k in range(pieces):
        t = (k + 0.5) / pieces
        w, d = start[0] + (end[0] - start[0]) * t, start[1] + (end[1] - start[1]) * t
        x = a[0] + (b[0] - a[0]) * t
        top = a[1] - length * k / pieces
        m.cube(bone, [x - w / 2, top - length / pieces - 0.3, a[2] - d / 2], [w, length / pieces + 0.6, d], style,
               pivot=[x, a[1], a[2]], rot=[round(ang, 2), 0, 0], limb=True, **data)


def euler(R):
    """Bedrock rotation (degrees, applied Z then Y then X) for a rotation matrix given in model space (right = +x)."""
    M = [[(-1 if i == 0 else 1) * (-1 if j == 0 else 1) * R[i][j] for j in range(3)] for i in range(3)]
    ry = math.asin(max(-1.0, min(1.0, -M[2][0])))
    rx = math.atan2(M[2][1], M[2][2])
    rz = math.atan2(M[1][0], M[0][0])
    return [-math.degrees(rx), -math.degrees(ry), math.degrees(rz)]


def inside(poly, x, y):
    """Is the point inside the polygon?"""
    hit = False
    j = len(poly) - 1
    for i in range(len(poly)):
        (xi, yi), (xj, yj) = poly[i], poly[j]
        if (yi > y) != (yj > y) and x < (xj - xi) * (y - yi) / (yj - yi) + xi:
            hit = not hit
        j = i
    return hit


def edge_distance(line, x, y):
    """Distance from a point to a polyline."""
    best = 1e9
    for (x0, y0), (x1, y1) in zip(line, line[1:]):
        dx, dy = x1 - x0, y1 - y0
        t = 0 if dx == dy == 0 else max(0, min(1, ((x - x0) * dx + (y - y0) * dy) / (dx * dx + dy * dy)))
        best = min(best, math.hypot(x - x0 - dx * t, y - y0 - dy * t))
    return best


def mirror_cube(origin, size, pivot, rot):
    o = [-(origin[0] + size[0]), origin[1], origin[2]]
    pv = None if pivot is None else [-pivot[0], pivot[1], pivot[2]]
    rt = None if rot is None else [rot[0], -rot[1], -rot[2]]
    return o, list(size), pv, rt


# ------------------------------------------------------------------ painting
def clamp(v):
    return max(0, min(255, int(v)))


def shade(c, k):
    return tuple(clamp(v * k) for v in c[:3])


def mix(a, b, t):
    t = max(0.0, min(1.0, t))
    return tuple(clamp(a[i] + (b[i] - a[i]) * t) for i in range(3))


class Painter:
    """Turns cube styles into pixels. Species subclass it and override style_* methods."""

    def __init__(self, model, seed):
        self.m = model
        self.rng = random.Random(seed)
        n = model.tex
        self.px = [[(0, 0, 0, 0)] * n for _ in range(n)]
        self.glow = [[(0, 0, 0, 0)] * n for _ in range(n)]

    def paint(self):
        for b in self.m.bones:
            for c in b.cubes:
                fn = getattr(self, "style_" + c.style)
                for f, (u, v, w, h) in c.uv.items():
                    flip = f in FLIP_V
                    for j in range(h):
                        for i in range(w):
                            out = fn(c, f, (i + 0.5) / w, (j + 0.5) / h, i, j, w, h)
                            if out is None:
                                continue
                            col, gl = out if isinstance(out, tuple) and len(out) == 2 and isinstance(out[0], tuple) else (out, None)
                            row = v + (h - 1 - j if flip else j)
                            if col is not None:
                                a = col[3] if len(col) > 3 else 255
                                self.px[row][u + i] = (*col[:3], a)
                            if gl is not None:
                                self.glow[row][u + i] = (*gl[:3], 255)

    def overlay(self, root, name, styles):
        """A second texture for the same model that only holds cubes of the given styles (saddle, bags, ropes)."""
        n = self.m.tex
        saved, self.px = self.px, [[(0, 0, 0, 0)] * n for _ in range(n)]
        for b in self.m.bones:
            for c in b.cubes:
                if c.style not in styles:
                    continue
                fn = getattr(self, "over_" + c.style)
                for f, (u, v, w, h) in c.uv.items():
                    for j in range(h):
                        for i in range(w):
                            col = fn(c, f, (i + 0.5) / w, (j + 0.5) / h, i, j, w, h)
                            if col is not None:
                                row = v + (h - 1 - j if f in FLIP_V else j)
                                self.px[row][u + i] = (*col[:3], col[3] if len(col) > 3 else 255)
        write_png(os.path.join(root, f"{name}.png"), self.px, n, n)
        self.px = saved

    def noise(self, amt=0.08):
        return 1 + self.rng.uniform(-amt, amt)

    @staticmethod
    def scales(i, j, k=0.84):
        """A staggered scale pattern: returns a brightness factor."""
        return k if (i + (j // 2) * 2) % 4 == 0 and j % 2 == 0 else 1.0

    def write(self, root, name):
        n = self.m.tex
        write_png(os.path.join(root, f"{name}.png"), self.px, n, n)
        write_png(os.path.join(root, f"{name}_glowmask.png"), self.glow, n, n)


# ------------------------------------------------------------------ animation helpers
def kf(*frames, easing="easeInOutSine"):
    return {f"{t:g}": {"vector": [round(x, 3) for x in v], "easing": easing} for t, v in frames}


def const(v):
    return kf((0, v))


def wave(length, amp, axis=1, phase=0.0, base=None, steps=8):
    """A smooth loop: base + amp*sin(2pi(t/length - phase)) on one axis."""
    base = base or [0, 0, 0]
    pts = []
    for i in range(steps + 1):
        t = length * i / steps
        v = list(base)
        v[axis] += amp * math.sin(2 * math.pi * (i / steps - phase))
        pts.append((t, v))
    return kf(*pts, easing="linear")


def loop(length, bones):
    return {"loop": True, "animation_length": length, "bones": bones}


def merge(*dicts):
    out = {}
    for d in dicts:
        for bone, ch in d.items():
            out.setdefault(bone, {}).update(ch)
    return out


def mirrored(d):
    """Adds the left side to a set of right-side channels: y and z turns flip, x and scale stay."""
    out = dict(d)
    for bone, ch in d.items():
        if not bone.startswith("right_"):
            continue
        flip = {}
        for kind, frames in ch.items():
            if kind == "scale":
                flip[kind] = frames
                continue
            sign = (1, -1, -1) if kind == "rotation" else (-1, 1, 1)
            flip[kind] = {t: {**f, "vector": [round(v * k, 3) for v, k in zip(f["vector"], sign)]} for t, f in frames.items()}
        out["left_" + bone[6:]] = flip
    return out


# ------------------------------------------------------------------ files
def write_png(path, rows, w, h):
    raw = b"".join(b"\x00" + bytes(c for px in row for c in px) for row in rows)

    def chunk(t, d):
        return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xFFFFFFFF)

    png = (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
           + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(png)


def write_json(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(data, f, indent=1)

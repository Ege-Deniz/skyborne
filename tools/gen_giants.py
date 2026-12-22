"""
The things too big for gen_dragons.py: the Elder, the Tyrant, and the gate between the sky and the Hollow.

    python3 -I tools/gen_giants.py [elder tyrant sky_gate]
    python3 -I tools/preview_giants.py --out <folder>

The Elder     drawn four times this size, about sixty blocks. Long and whale-like, four wings that beat one pair after the
              other, trailing whiskers, a pale grooved throat, and a wood on its back with a ruined lookout standing in it.
The Tyrant    drawn 3.4 times this size. Built like a landslide: shoulders higher than its hips, a crown of horns with one
              of them snapped off, and an iron collar that was put on it when it was small. The armour plates are bones of
              their own so the game can take them away, and three more skins hold the light that shows through the cracks.
The gate      a ring of crystal splinters, a smaller one turning the other way inside it, and light going round in the middle.
"""
import math, os, random, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import numpy as np
from dragonkit import Model, const, kf, loop, merge, mirrored, mix, shade, wave, write_json, write_png
from coats import cube_pos, noise3
from rig import Anim, Base, Wing, chain, leg

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets", "skyborne")
ENTITY = os.path.join(ROOT, "textures", "entity")


# ======================================================================== building big things
def hull(m, bone, stations, style="hide", step=6.0, **data):
    """loft for giants: every slice is three crossed boxes, so something thirty pixels wide still looks round."""
    n_all = 0
    for (z0, y0, w0, h0), (z1, y1, w1, h1) in zip(stations, stations[1:]):
        n = max(1, round(abs(z1 - z0) / step))
        for k in range(n):
            t = (k + 0.5) / n
            z, d = z0 + (z1 - z0) * k / n, (z1 - z0) / n
            w, h, y = w0 + (w1 - w0) * t, h0 + (h1 - h0) * t, y0 + (y1 - y0) * t
            info = dict(data, yr=(y - h / 2, y + h / 2), slice=n_all)
            for a, b, core in ((1.0, 0.52, False), (0.84, 0.8, False), (0.54, 1.0, True)):
                m.cube(bone, [-w * a / 2, y - h * b / 2, z], [w * a, h * b, d], style, core=core, **info)
            n_all += 1


def necklace(m, names, parent, joints, sizes, y, bend, step=6.0, lap=2.0, **data):
    """A chain of bones along z, each wrapped in a hull; the pieces overlap so nothing opens when they bend."""
    prev = parent
    for k, name in enumerate(names):
        z0, z1 = joints[k], joints[k + 1]
        m.bone(name, prev, [0, y, z0], bend[k] if bend else None)
        a, b = (z0 + (lap if z1 < z0 else -lap), *([y] if True else []), *sizes[k]), (z1, y, *sizes[k + 1])
        hull(m, name, sorted((a, b)), "hide", step, seg=k, **data)
        prev = name
    return prev


def curve(m, bone, points, widths, style="horn", both=True, **data):
    """A horn, or anything else that tapers along a bent line through the given points."""
    add = m.pair if both else m.cube
    n = len(points) - 1
    for k, (p, q) in enumerate(zip(points, points[1:])):
        d = [b - a for a, b in zip(p, q)]
        L = math.sqrt(sum(v * v for v in d))
        w = widths[k]
        add(bone, [p[0] - w / 2, p[1] - w / 2, p[2] - 0.4], [w, w, L + 0.8], style, pivot=list(p),
            rot=[round(math.degrees(math.asin(d[1] / L)), 2), round(math.degrees(math.atan2(d[0], d[2])), 2), 0], t=(k / n, (k + 1) / n), along="z", **data)


# ======================================================================== the Elder
L = 12.0  # seconds in one slow wingbeat


def elder():
    m = Model("elder", tex=512)
    m.bone("root", None, [0, 0, 0])
    m.bone("body", "root", [0, 14, 0])
    hull(m, "body", [(-38, 14.5, 17, 17), (-28, 14, 23, 21), (-10, 13, 28, 25), (8, 13, 26, 23), (24, 13.5, 20, 18), (37, 14, 15, 14)], grooves=True)
    # moss lies along the back in drifts
    for o, s in (([-8, 23.4, -34], [16, 2, 14]), ([-10, 24.4, -22], [20, 2, 16]), ([-11, 25, -9], [22, 2, 20]), ([-8, 26.2, -6], [15, 2, 15]),
                 ([-9, 23.8, 9], [18, 2, 13]), ([-7, 22.2, 20], [14, 2, 13]), ([-13.4, 21, -14], [4, 3, 18]), ([9.6, 21.4, -8], [4, 3, 15])):
        m.cube("body", o, s, "moss")
    rng = random.Random(41)
    # the wood on it: old trees in the middle, young ones at the edge
    for x, z, h, s, base in ((-5, -28, 7, 7, 25), (5, -24, 9, 8, 26), (-7, -14, 11, 9, 26), (1, -8, 16, 12, 27), (7, -3, 12, 9, 27), (-5, 0, 14, 10, 27),
                             (3, 8, 13, 10, 26), (-5, 13, 9, 8, 25), (5, 17, 8, 7, 25), (-2, 24, 7, 7, 24), (4, 28, 5, 5, 24), (-8, 6, 6, 6, 25)):
        lean = rng.uniform(-6, 6)
        pv = [x, base, z]
        m.cube("body", [x - 1, base, z - 1], [2, h, 2], "bark", pivot=pv, rot=[7, 0, lean])
        for q, (up, k) in enumerate(((0, 1.0), (0.46, 0.74), (0.86, 0.42))):
            w = s * k
            m.cube("body", [x - w / 2 + rng.uniform(-0.6, 0.6), base + h - 3 + s * up * 0.62, z - w / 2], [w, s * 0.42, w], "leaf", pivot=pv, rot=[7, 0, lean], tint=rng.random())
        if s > 8:  # vines hang from the big ones
            m.cube("body", [x + s / 2 - 0.4, base + h - 8, z - 1], [0.6, 6, 2], "vine", pivot=pv, rot=[7, 0, lean])
    # what is left of a lookout somebody built up here once
    for o, s in (([-10, 26, -24], [3, 11, 3]), ([-10, 26, -17], [3, 6, 3]), ([-4, 26, -24], [3, 8, 3]), ([-10, 36, -24], [3, 2, 7]), ([-10, 26, -22], [2, 3, 6]), ([-8.4, 25.6, -21], [6, 1, 5])):
        m.cube("body", o, s, "stone")
    m.cube("body", [-9.2, 31.4, -20.6], [1.4, 2, 1.4], "lantern")
    # barnacles and old plates where nothing grows
    for k, z in enumerate((-37, -32, 30, 34)):
        m.cube("body", [-1, 22.4 - (k > 1) * 2.4, z], [2, 5, 4], "plate", pivot=[0, 22, z], rot=[-18, 0, 0])
    for _ in range(18):
        z, a = rng.uniform(-30, 28), rng.uniform(-0.7, 0.5)
        r = 13.4 - abs(z) * 0.13
        m.pair("body", [r * math.cos(a) - 0.8, 13 + r * 0.86 * math.sin(a) - 1, z], [1.8, 2, 2], "barnacle")

    necks = ["neck", "neck2", "neck3"]
    necklace(m, necks, "body", [-36, -48, -59, -69], [(17.4, 17), (15.4, 15), (13.4, 13.4), (12, 12)], 14.5, [[5, 0, 0], [4, 0, 0], [-3, 0, 0]], grooves=True)
    for b, z in (("neck", -41), ("neck", -47), ("neck2", -53), ("neck3", -61)):
        m.cube(b, [-1, 21, z], [2, 4.4, 4.4], "plate", pivot=[0, 21, z], rot=[-18, 0, 0])
    m.bone("head", "neck3", [0, 14.5, -68], [-5, 0, 0])
    hull(m, "head", [(-104, 13, 9, 6), (-98, 13.4, 13, 8), (-88, 14.4, 15, 10), (-80, 16, 18, 14), (-72, 15.6, 16, 14), (-66, 14.8, 12, 12)], step=5)
    m.pair("head", [5.4, 20, -86], [4, 2.4, 12], "plate", pivot=[7, 20, -80], rot=[-6, 0, -16])                              # a heavy brow
    m.bone("lids", "head", [0, 19.4, -80])
    m.pair("head", [8.1, 14.6, -84], [0.9, 4.2, 5.4], "eye")
    m.pair("lids", [8.2, 14.2, -84.4], [1.0, 5.0, 6.2], "lid")
    curve(m, "head", [(5, 21, -74), (8, 26, -66), (12, 32, -56), (15, 35, -44), (17, 34, -34)], [5, 4.4, 3.4, 2.4])           # antlers, more than horns
    curve(m, "head", [(12, 32, -56), (13, 39, -52), (12, 45, -50)], [2.4, 1.6])
    curve(m, "head", [(8, 26, -66), (12, 30, -70), (15, 35, -71)], [2.6, 1.8])
    curve(m, "head", [(15, 35, -44), (19, 40, -42)], [1.8])
    curve(m, "head", [(8, 13, -72), (14, 12, -62), (18, 13, -52)], [3.4, 2.2])
    m.pair("head", [12, 33.4, -54], [4, 1.2, 8], "moss", pivot=[13, 33, -52], rot=[12, 14, 0])
    m.pair("head", [2.2, 16.4, -104], [1.6, 1, 2], "dark")
    m.bone("jaw", "head", [0, 10.4, -76], [5, 0, 0])
    hull(m, "jaw", [(-102, 8.8, 9, 3.4), (-92, 8.4, 13, 4.6), (-80, 9, 15, 6), (-72, 10.4, 12, 6)], step=5, grooves=True)
    m.cube("jaw", [-5, 10.4, -100], [10, 0.8, 24], "baleen")
    for q in range(3):  # a beard of trailing weed
        curve(m, "jaw", [(1.6 + q * 1.8, 7, -96 + q * 7), (2 + q * 2, 3, -92 + q * 7), (2.6 + q * 2.4, -2, -86 + q * 7)], [1.2, 0.8], "weed")
    for side, sx in (("right", 1), ("left", -1)):
        prev = "head"
        for i in range(5):
            name, z, w = f"{side}_whisker{i + 1}", -99 + i * 14, (2, 1.8, 1.4, 1, 1)[i]
            m.bone(name, prev, [sx * 6, 12, z], [0, sx * (20 if i == 0 else -4), 0])
            m.cube(name, [sx * 6 - w / 2, 12 - w / 2, z], [w, w, 14.6], "whisker", last=i == 4)
            prev = name

    tails = [f"tail{i}" for i in range(1, 8)]
    joints = [35, 51, 67, 83, 98, 112, 125, 137]
    sizes = [(15.4, 14.4), (13, 12.4), (10.8, 10.4), (8.6, 8.4), (6.8, 6.8), (5.2, 5.2), (4, 4), (2.6, 2.6)]
    necklace(m, tails, "body", joints, sizes, 14, None)
    for k, z in enumerate((38, 45, 54, 62, 71, 80, 90, 101)):
        b = tails[min(6, sum(z >= j for j in joints[1:]))]
        m.cube(b, [-1, 20 - k * 0.75, z], [2, 5 - k * 0.35, 5], "plate", pivot=[0, 19, z], rot=[-20, 0, 0])
    m.pair("tail7", [0.4, 13.5, 121], [44, 1, 40], "fluke", inflate=-0.3)

    fore = Wing(m, (11, 19.5, -20), (28, 10), (36, -14), [(66, 6), (62, 27), (52, 48), (42, 72)], (10, 7), bone=3.8, dip=0.17, claw=False)
    hind = Wing(m, (9, 17.5, 14), (18, 16), (24, -4), [(42, 14), (39, 36), (32, 60)], (7, 32), bone=2.8, dip=0.17, claw=False, prefix="right_hindwing")
    return m, [fore, hind], necks, tails


class ElderPaint(Base):
    p = dict(hide=(72, 88, 120), dark=(34, 42, 70), under=(108, 124, 150), belly=(212, 214, 208), membrane=(52, 62, 108), membrane_edge=(132, 142, 190),
             wingbone=(42, 50, 82), fin=(92, 104, 150), fin_edge=(176, 190, 220), eye=(255, 226, 150), glow=(170, 205, 255),
             horn=(104, 94, 86), horn_tip=(226, 218, 200), plate=(54, 62, 92), pupil=True)

    def pattern(self, c, f, fx, fy, i, j, w, h, col):
        r, t = self.rng, self.level(c, f, fx, fy)
        x, y, z = cube_pos(c, f, fx, fy)
        if c.data.get("grooves") and t > 0.62 and f != "up":  # long pleats down the throat and chest, like a whale's
            lane = x if f == "down" else (y * 1.0 + 0.5)
            return shade(mix(col, self.p["belly"], 0.75), 0.76 if round(lane) % 3 == 0 else 1.0), None
        if noise3(x * 0.11, y * 0.11, z * 0.11, 5) > 0.72:
            col = mix(col, self.p["under"], 0.45)  # old pale patches
        if f in ("east", "west"):
            band = 0.34 + 0.09 * math.sin(z * 0.11)  # a river of stars down each flank
            d = abs(t - band)
            if d < 0.17:
                col = mix(col, (104, 126, 182), 0.42 * (1 - d / 0.17))
                if r.random() < 0.13 - d * 0.6:
                    g = (255, 250, 230) if r.random() < 0.3 else self.p["glow"]
                    return g, g
        return col, None

    def style_moss(self, c, f, fx, fy, i, j, w, h):
        if f not in ("up", "down") and j == h - 1 and self.rng.random() < 0.45:
            return (0, 0, 0, 0)
        t = 0.5 + 0.5 * math.sin(i * 0.7 + math.sin(j * 0.5) * 2)
        col = mix((58, 98, 56), (116, 150, 74), t * 0.7 + self.rng.random() * 0.3)
        if f == "up" and self.rng.random() < 0.04:
            return self.rng.choice([(236, 214, 120), (232, 236, 240), (214, 150, 190)])
        return shade(col, self.noise(0.06))

    def style_bark(self, c, f, fx, fy, i, j, w, h):
        return shade((86, 66, 52), (0.85 if i % 2 else 1.0) * self.noise(0.08))

    def style_leaf(self, c, f, fx, fy, i, j, w, h):
        base = mix((48, 92, 62), (122, 152, 72), c.data["tint"])
        if self.rng.random() < 0.08 and f != "up":
            return (0, 0, 0, 0)
        return shade(base, (1.14 if f == "up" else 0.74 if f == "down" else 1.0 - fy * 0.24) * self.noise(0.14))

    def style_vine(self, c, f, fx, fy, i, j, w, h):
        return None if self.rng.random() < 0.3 + fy * 0.3 else shade((74, 116, 66), self.noise(0.12))

    def style_weed(self, c, f, fx, fy, i, j, w, h):
        return shade((86, 120, 92), self.noise(0.14))

    def style_stone(self, c, f, fx, fy, i, j, w, h):
        k = 0.78 if j % 3 == 2 or (i + (j // 3) * 2) % 4 == 3 else 1.0
        return shade((152, 160, 172) if self.rng.random() > 0.2 else (96, 124, 88), k * self.noise(0.08))

    def style_lantern(self, c, f, fx, fy, i, j, w, h):
        return (255, 220, 150), (255, 210, 130)  # somebody left the light on

    def style_barnacle(self, c, f, fx, fy, i, j, w, h):
        return shade((196, 200, 196) if (i + j) % 2 else (150, 156, 158), self.noise(0.08))

    def style_baleen(self, c, f, fx, fy, i, j, w, h):
        return shade((120, 104, 96), (0.75 if i % 2 else 1.0) * self.noise(0.05))

    def style_whisker(self, c, f, fx, fy, i, j, w, h):
        if c.data.get("last"):
            return shade(self.p["glow"], 0.95), self.p["glow"]
        return shade(self.p["horn_tip"], 0.85 * self.noise(0.05))

    def style_eye(self, c, f, fx, fy, i, j, w, h):
        if f not in ("east", "west"):
            return shade(self.p["dark"], 0.8)
        d = math.hypot((fx - 0.5) * 1.15, fy - 0.5)
        if d < 0.17:
            return (24, 22, 34), (40, 36, 50)
        if d < 0.24 and fx < 0.5 and fy < 0.5:
            return (255, 255, 255), (255, 255, 255)
        return shade(self.p["eye"], 1.15 - d * 0.6), shade(self.p["eye"], 1.0 - d * 0.3)

    def web_pattern(self, c, f, x, z, t, ed, i, j, col):
        if self.rng.random() < 0.006 + 0.012 * t:  # the night sky, seen through skin
            g = (255, 250, 230) if self.rng.random() < 0.3 else self.p["glow"]
            return shade(g, 0.95), g
        if noise3(x * 0.09, 3, z * 0.09, 8) > 0.66:
            col = mix(col, self.p["membrane_edge"], 0.3)
        return mix(col, self.p["belly"], 0.35) if ed < 1.6 else col

    def style_fluke(self, c, f, fx, fy, i, j, w, h):
        """Half of a whale's tail."""
        if f not in ("up", "down"):
            return None
        x = 1 - fx if c.data.get("mirrored") else fx
        front = 0.10 + 0.62 * x ** 1.5
        back = 0.52 + 0.46 * math.sin(math.pi * min(1, x * 0.92 + 0.10)) ** 0.6 * (1 - 0.18 * x) - 0.12 * (1 - x) ** 6
        if not front < fy < min(back, 0.985):
            return None
        t = (fy - front) / max(0.05, back - front)
        col = mix(self.p["fin"], self.p["fin_edge"], t * 0.8)
        if abs(math.sin((x * 9 + t * 1.2) * math.pi)) < 0.2:
            col = shade(col, 0.88)
        if self.rng.random() < 0.012:
            return self.p["glow"], self.p["glow"]
        return shade(col, self.noise(0.04))


def elder_moves(m, wings, necks, tails):
    fore, hind = wings
    late = {}
    for b, ch in hind.flap(L, 17, -13, close=0.25, whip=0.8, lift=4).items():  # the back pair follows the front pair
        fr = sorted((float(t), v["vector"]) for t, v in ch["rotation"].items())
        n, off = len(fr) - 1, 3
        late[b] = {"rotation": kf(*[(L * i / n, fr[(i - off) % n][1]) for i in range(n + 1)], easing="linear")}
    bones = merge(
        {"body": {"position": wave(L, 1.8, 1, 0.3, steps=16), "rotation": wave(L, 1.6, 0, 0.1, steps=16)}},
        {n: {"rotation": wave(L, 2.4, 0, 0.1 + i * 0.12, steps=16)} for i, n in enumerate(necks)},
        {"head": {"rotation": wave(L, 4, 1, 0.5, steps=16)},
         "jaw": {"rotation": kf((0, [0, 0, 0]), (L * 0.4, [3, 0, 0]), (L * 0.6, [8, 0, 0]), (L, [0, 0, 0]))},
         "lids": {"scale": kf((0, [1, 0.3, 1]), (L * 0.55, [1, 0.3, 1]), (L * 0.6, [1, 1, 1]), (L * 0.65, [1, 0.3, 1]), (L, [1, 0.3, 1]))}},
        {n: {"rotation": wave(L, 2.4 + i * 1.0, 0, 0.15 + i * 0.09, steps=16)} for i, n in enumerate(tails)},
        mirrored(fore.flap(L, 21, -16, close=0.25, whip=0.9, lift=5)), mirrored(late))
    for s in ("right", "left"):
        for i in range(1, 6):
            pts, amp, axis, ph = [], 3 + i * 1.4, 0 if i % 2 else 1, 0.12 * i + (0.3 if s == "left" else 0)
            for k in range(17):
                v = [0, 0, 0]
                v[axis] = amp * math.sin(4 * math.pi * k / 16 - 2 * math.pi * ph)
                pts.append((L * k / 16, v))
            bones[f"{s}_whisker{i}"] = {"rotation": kf(*pts)}
    return {"format_version": "1.8.0", "animations": {"animation.dragon.drift": loop(L, bones)}}


# ======================================================================== the Tyrant
def tyrant():
    m = Model("tyrant", tex=512)
    m.bone("root", None, [0, 0, 0])
    m.bone("body", "root", [0, 26, 0])
    hull(m, "body", [(-32, 30, 18, 19), (-24, 29, 28, 29), (-12, 27.5, 33, 33), (2, 26, 27, 27), (14, 26, 22, 22), (25, 26.5, 17, 17)], scutes=True)
    m.pair("body", [9, 27, -26], [10, 15, 17], "hide", pivot=[12, 30, -18], rot=[0, 0, 12], yr=(10, 44))                      # shoulders like a hill
    m.pair("body", [7, 21, 7], [7, 14, 16], "hide", yr=(12, 38))                                                             # haunches
    for k, (z, w) in enumerate(((-31, 13), (-23, 17), (-14, 18), (-5, 15), (4, 12))):                                        # a breastplate that grew there
        m.cube("body", [-w / 2, 12.4 + abs(k - 1.6) * 1.4, z], [w, 3, 8.6], "basalt", pivot=[0, 13, z], rot=[7, 0, 0])

    def slab(bone, x, y, z, w, h, d, rx=0, ry=0, rz=0):
        m.cube(bone, [x - w / 2, y - h / 2, z - d / 2], [w, h, d], "basalt", pivot=[x, y, z], rot=[rx, ry, rz])

    # the plates that come off, in the order they come off
    m.bone("plate_a", "body", [0, 42, -14])
    slab("plate_a", 0, 43.4, -22, 19, 4, 12, 9)
    slab("plate_a", 0, 44, -12, 21, 4.4, 13, 3)
    slab("plate_a", 0, 41.6, -2, 17, 4, 11, -7)
    for side, name, s in (("right", "plate_b", 1), ("left", "plate_c", -1)):
        m.bone(name, "body", [s * 15, 30, -10])
        slab(name, s * 17.4, 33, -20, 4, 15, 13, 0, 0, -s * 12)
        slab(name, s * 16.6, 26, -8, 4, 16, 13, 0, 0, s * 4)
        slab(name, s * 13.4, 28, 5, 4, 13, 12, 0, s * 6, s * 6)
    m.bone("plate_d", "body", [0, 36, 16])
    slab("plate_d", 0, 38.4, 9, 15, 4, 11, -8)
    slab("plate_d", 0, 36, 19, 12, 4, 11, -9)
    slab("plate_d", 10.6, 31, 14, 4, 11, 12, 0, 0, 12)
    slab("plate_d", -10.6, 31, 14, 4, 11, 12, 0, 0, -12)

    necks = ["neck", "neck2", "neck3", "neck4"]
    necklace(m, necks, "body", [-29, -40, -51, -61, -71], [(18, 19), (15, 16.4), (13.4, 14.6), (12.4, 13.4), (11.6, 12.4)], 30, [[-22, 0, 0], [-12, 0, 0], [4, 0, 0], [12, 0, 0]], step=5.5, scutes=True)
    m.bone("plate_e", "neck", [0, 38, -36])
    slab("plate_e", 0, 39.4, -34.6, 13, 3.6, 10, 5)
    slab("plate_e", 8.4, 33, -35, 3.4, 12, 9, 0, 0, -10)
    slab("plate_e", -8.4, 33, -35, 3.4, 12, 9, 0, 0, 10)

    # shards down the spine, leaning left and right by turns, tall over the shoulders
    def shard(bone, z, y, h, k):
        s = 1 if k % 2 else -1
        for q, (a, b) in enumerate(((0, 1.0), (0.42, 0.62), (0.74, 0.3))):
            d = 7.4 * b * (0.6 + h / 34)
            m.cube(bone, [s * 1.6 - 1.1 + 0.2 * q, y + h * a, z - d / 2 + q * h * 0.10], [2.2 - 0.4 * q, h * (0.46 if q < 2 else 0.3), d], "shard", pivot=[0, y, z], rot=[-26, 0, -s * 13], up=(a, a + 0.45))
    for k, (b, z, y, h) in enumerate((("neck4", -66, 35, 5), ("neck3", -58, 36, 6), ("neck3", -53, 36.4, 7.5), ("neck2", -47, 37, 9), ("neck2", -42, 37.4, 10.5), ("body", -27, 43, 15), ("body", -20, 44.4, 18),
                                      ("body", -12, 44.6, 19), ("body", -4, 43, 17), ("body", 4, 40, 15), ("body", 12, 38.4, 13), ("body", 20, 36, 11))):
        shard(b, z, y, h, k)

    m.bone("head", "neck4", [0, 30, -70], [18, 0, 0])
    hull(m, "head", [(-101, 27.6, 9, 6.6), (-95, 28, 12, 8), (-87, 29, 14.4, 10), (-80, 31, 19, 14), (-73, 31.6, 18, 14.6), (-67, 30.6, 13, 13)], step=5)
    m.cube("head", [-4.6, 32, -100], [9.2, 2.6, 16], "basalt", pivot=[0, 32, -92], rot=[-8, 0, 0])                           # the bridge of the nose
    m.cube("head", [-6.4, 37, -86], [12.8, 3, 11], "basalt", pivot=[0, 37, -80], rot=[-7, 0, 0])
    m.pair("head", [4.8, 34.4, -90], [5.4, 3, 12], "basalt", pivot=[7, 35, -84], rot=[-10, -8, -20])                          # brows that only know one expression
    m.pair("head", [8.6, 25, -82], [3.4, 8, 10], "basalt", pivot=[9, 29, -78], rot=[0, 10, -8])
    m.pair("head", [2, 30, -101.6], [2, 1.6, 1.6], "ember")
    curve(m, "head", [(0, 33, -99), (0, 38, -100), (0, 42, -98)], [3.4, 2.2], both=False)
    m.bone("lids", "head", [0, 33.6, -86])
    m.pair("head", [7.0, 30.4, -88.6], [1.2, 2.6, 4.4], "eye", pivot=[7.4, 31.6, -86], rot=[12, 0, 0])
    m.pair("lids", [7.1, 30.0, -89], [1.3, 3.4, 5.2], "lid", pivot=[7.4, 31.6, -86], rot=[12, 0, 0])
    whole = [(6, 36, -76), (10, 41, -68), (15.5, 45, -58), (20, 51, -49), (22, 60, -43), (20.4, 70, -41), (16, 78, -43)]
    curve(m, "head", whole, [7, 6.2, 5.2, 4.2, 3, 1.8], both=False)
    broken = [(-x, y, z) for x, y, z in whole[:4]]
    curve(m, "head", broken, [7, 6.2, 5.2], both=False)                                                                       # ...and the one that isn't there any more
    for dx, dy, h in ((-1.8, -1.4, 3.2), (0.4, 0.6, 5), (1.6, -1.2, 2.4)):
        m.cube("head", [-20 + dx - 0.9, 51 + dy - 0.9, -49.6], [1.8, 1.8, h], "core", pivot=[-20, 51, -49], rot=[34, -26, 0])
    curve(m, "head", [(8, 34, -73), (14, 36, -65), (19, 35, -55), (21, 37, -46)], [4.4, 3.4, 2])
    curve(m, "head", [(9, 28, -73), (15, 26, -67), (19, 21, -62)], [3.6, 2.2])
    curve(m, "head", [(3, 39, -73), (4.4, 45, -67), (5, 52, -63)], [3.4, 2.0])
    curve(m, "head", [(10, 24, -78), (13, 20, -75), (14, 15, -75)], [2.6, 1.5])
    m.bone("jaw", "head", [0, 25.6, -75])
    hull(m, "jaw", [(-99, 22.4, 8, 3.8), (-92, 22, 11, 5), (-82, 22.6, 14.4, 6), (-73, 25, 14, 7)], step=5.5)
    m.cube("jaw", [-3.6, 24.4, -97], [7.2, 1, 20], "ember")
    m.cube("head", [-3.8, 25, -96], [7.6, 0.8, 18], "ember")
    for x, z, h in ((3.6, -99.6, 4.4), (4.6, -96, 2.6), (5.2, -92.6, 3.2), (5.8, -89, 2.4), (6.4, -85.4, 2.8)):
        m.pair("head", [x - 0.8, 25.4 - h, z], [1.5, h, 1.6], "tooth")
    for x, z, h in ((3.2, -97.4, 3.6), (4.6, -93.6, 5.4), (5.4, -90, 2.4), (6, -86.6, 3)):
        m.pair("jaw", [x - 0.6, 24, z], [1.4, h, 1.5], "tooth")
    for z, h in ((-95, 5), (-89, 7), (-82, 6)):                                                                               # a beard of spines
        curve(m, "jaw", [(2.6, 20.4, z), (3.4, 20.4 - h * 0.6, z + 2.4), (3.6, 20.4 - h, z + 5.6)], [1.8, 1])

    # it was put on when the neck was a tenth of this
    m.bone("collar", "neck2", [0, 30, -45])
    for y, h in ((21.4, 3.4), (35.4, 3.4)):
        m.cube("collar", [-8.6, y, -48], [17.2, h, 6], "iron")
    m.pair("collar", [7.2, 21.4, -48], [2.6, 17.4, 6], "iron")
    m.pair("collar", [9.4, 24.4, -46.4], [1.6, 2.4, 2.8], "iron", bolt=True)
    m.pair("collar", [9.4, 32.6, -46.4], [1.6, 2.4, 2.8], "iron", bolt=True)
    m.cube("collar", [-2, 38.4, -46.6], [4, 1.8, 3.2], "iron", bolt=True)
    for n, (x, y) in enumerate(((0, 21), (9.8, 27), (-9.8, 27))):
        name = f"chain{n + 1}"
        m.bone(name, "collar", [x, y, -45], [0, 0, (0, 14, -14)[n]])
        for q in range(8):
            a, b = ((3.4, 1.2) if q % 2 else (1.2, 3.4))
            m.cube(name, [x - a / 2, y - 3.6 * (q + 1), -45 - b / 2], [a, 4.4, b], "iron", link=True)
        m.cube(name, [x - 1.6, y - 32.4, -46], [3.2, 2.6, 2], "iron")                                                          # what it tore out of the ground

    tails = ["tail1", "tail2", "tail3", "tail4", "tail5", "tail_end"]
    joints = [23, 36, 49, 62, 74, 86, 98]
    necklace(m, tails, "body", joints, [(17, 17), (13.6, 13.6), (10.8, 10.8), (8.6, 8.6), (6.6, 6.6), (5, 5), (3.4, 3.4)], 26.5, None, step=6.5, scutes=True)
    for k, z in enumerate((28, 35, 42, 49, 57, 65, 73)):
        b = tails[min(5, sum(z >= j for j in joints[1:]))]
        shard(b, z, 33.4 - k * 0.95, 10 - k * 0.9, k + 1)
    for k, z in enumerate((26, 38, 51)):
        m.cube(tails[k], [-6 + k, 32.6 - k * 1.5, z], [12 - k * 2, 3, 9], "basalt", pivot=[0, 32, z], rot=[-5, 0, 0])
    curve(m, "tail_end", [(0, 27.4, 88), (0, 32, 97), (0, 39, 106), (0, 48, 111)], [5, 3.8, 2.2], both=False)                  # a blade, a barb each side
    curve(m, "tail_end", [(1, 26.5, 90), (6, 26, 99), (9, 27, 109)], [3.6, 2.2])
    curve(m, "tail_end", [(0, 25.6, 88), (0, 22, 97), (0, 21, 107)], [3.6, 2.2], both=False)

    leg(m, "front", (12.4, 27, -19), (15.4, 15, -12), (15, 6, -19.6), 0, ((11, 14), (8.6, 10), (7, 7.6)), (9.6, 9.6), toe=(3, 5.4), claw=4.6, spread=17, big=2.6)
    leg(m, "back", (9.4, 25.6, 14), (12.4, 16, 6.6), (12, 8, 19), 0, ((9, 16), (7.6, 9), (5.4, 6)), (8, 8), toe=(2.7, 4.6), claw=4, spread=17, big=2.4)
    for q in ("right", "left"):  # spurs on the elbows
        s = 1 if q == "right" else -1
        curve(m, f"front_{q}_leg", [(s * 15.6, 18, -9), (s * 17, 20, -2), (s * 17.4, 24, 3)], [3.6, 2], both=False)
    w = Wing(m, (13, 38, -17), (32, 14), (37, -18), [(80, 2), (75, 23), (65, 45), (50, 70)], (11, 22), bone=4.6, dip=0.2, claw=False, fold=dict(flare=9, lean=14))
    for q in ("right", "left"):
        s, name = (1 if q == "right" else -1), f"{q}_finger1"
        x, y, z = w.joints[2], w.joints[3], w.joints[4]
        curve(m, name, [(s * x, y + 1, z), (s * (x + 2), y + 6, z - 6), (s * (x + 1), y + 7, z - 13)], [4, 2.4], "claw", both=False)
    return m, [w], necks, tails


class Cracks:
    """A cracked surface in space: how far each point is from the edge between two broken pieces of a giant."""

    def __init__(self, seed=5, n=250):
        r = np.random.default_rng(seed)
        self.pts = np.stack([r.uniform(-24, 24, n), r.uniform(2, 62, n), r.uniform(-104, 100, n)], 1)

    def gap(self, p):
        d = np.sqrt(((self.pts - np.asarray(p)) ** 2).sum(1))
        a, b = np.partition(d, 1)[:2]
        return b - a


class TyrantPaint(Base):
    p = dict(hide=(66, 60, 68), dark=(30, 28, 35), under=(84, 70, 70), belly=(122, 92, 78), plate=(44, 42, 49), horn=(52, 46, 46), horn_tip=(196, 178, 152),
             membrane=(64, 30, 36), membrane_edge=(142, 62, 44), wingbone=(40, 36, 42), eye=(255, 176, 44), glow=(255, 130, 40), claw=(26, 24, 26), mouth=(120, 36, 26))
    field = Cracks()

    def style_basalt(self, c, f, fx, fy, i, j, w, h):
        """Columns, chipped along the edges."""
        edge = min(i, j, w - 1 - i, h - 1 - j)
        x, y, z = cube_pos(c, f, fx, fy)
        col = mix((40, 38, 45), (66, 63, 72), noise3(x * 0.3, y * 0.3, z * 0.3, 3))
        if (i + int(noise3(x * 0.2, y * 0.2, z * 0.2, 9) * 5)) % 5 == 0:
            col = shade(col, 0.72)
        if edge == 0:
            col = shade(col, 1.5 if self.rng.random() < 0.62 else 0.9)
        return shade(col, (1.16 if f == "up" else 0.8 if f == "down" else 1.0) * self.noise(0.09))

    def style_shard(self, c, f, fx, fy, i, j, w, h):
        a, b = c.data["up"]
        t = a + (b - a) * (1 - fy if f not in ("up", "down") else 1.0)
        col = mix((36, 34, 42), (112, 104, 112), t ** 1.6)
        if f in ("east", "west") and (i + j) % 5 == 0:
            col = shade(col, 0.8)
        return shade(col, self.noise(0.08))

    def style_iron(self, c, f, fx, fy, i, j, w, h):
        x, y, z = cube_pos(c, f, fx, fy)
        rust = noise3(x * 0.35, y * 0.35, z * 0.35, 21)
        col = mix((98, 96, 102), (136, 78, 48), max(0.0, rust * 1.9 - 0.62))
        if c.data.get("bolt"):
            col = shade(col, 1.3 if i == 0 or j == 0 else 0.95)
        elif not c.data.get("link") and (j in (0, h - 1) or i in (0, w - 1)):
            col = shade(col, 1.28 if j == 0 or i == 0 else 0.7)
        return shade(col, self.noise(0.1))

    def style_ember(self, c, f, fx, fy, i, j, w, h):
        g = mix((255, 96, 26), (255, 210, 110), self.rng.random() * 0.8)
        return g, g

    def style_core(self, c, f, fx, fy, i, j, w, h):
        return shade((206, 186, 158), (0.8 if (i + j) % 2 else 1.05) * self.noise(0.08))

    def pattern(self, c, f, fx, fy, i, j, w, h, col):
        x, y, z = cube_pos(c, f, fx, fy)
        if c.data.get("scutes") and f == "down" and c.data.get("core"):
            return shade(self.p["belly"], (0.66 if j % 5 == 0 else 1.0) * self.noise(0.05)), None
        n = noise3(x * 0.16, y * 0.16, z * 0.16, 31)
        col = shade(col, 0.82 + 0.36 * n)
        if f in ("east", "west", "up"):  # old wounds, all going the same way
            for k, (cz, cy, ln) in enumerate(((-20, 31, 9), (-16, 27, 10), (9, 30, 7), (-46, 33, 6), (44, 28, 7))):
                u, v = (z - cz) * 0.86 + (y - cy) * 0.5, (y - cy) * 0.86 - (z - cz) * 0.5
                if abs(v) < 0.6 and abs(u) < ln:
                    return mix(col, (176, 138, 128), 0.75), None
        return col, None

    def web_pattern(self, c, f, x, z, t, ed, i, j, col):
        rag = noise3(x * 0.21, 0, z * 0.21, 41)
        if ed < 7.5 * max(0, rag - 0.46) * 2.2 or (noise3(x * 0.13, 7, z * 0.13, 42) > 0.85 and ed < 30):
            return None  # torn, a long time ago
        near = 7.5 * max(0, rag - 0.46) * 2.2
        if ed < near + 1.3:
            return shade(mix(col, (30, 18, 22), 0.6), self.noise(0.05))
        return shade(col, 0.84 + 0.34 * noise3(x * 0.1, 2, z * 0.1, 43))

    def lit(self, amount, width, hot, warm):
        """A skin with nothing on it but the light in the cracks. amount: how much of the body has gone."""
        n = self.m.tex
        px = [[(0, 0, 0, 0)] * n for _ in range(n)]
        for b in self.m.bones:
            if b.name.startswith(("plate_", "chain", "collar", "jaw")):
                continue
            for c in b.cubes:
                if c.style not in ("hide", "basalt", "shard"):
                    continue
                for f, (u, v, w, h) in c.uv.items():
                    for j in range(h):
                        for i in range(w):
                            x, y, z = p = cube_pos(c, f, (i + 0.5) / w, (j + 0.5) / h)
                            heart = math.sqrt(x * x + (y - 30) ** 2 + ((z + 14) * 0.62) ** 2) / 60  # it starts at the chest
                            here = noise3(x * 0.07, y * 0.07, z * 0.07, 51) * 0.7 + heart * 0.75
                            if here > amount:
                                continue
                            g = self.field.gap(p)
                            wide = width * (1.25 - here / amount * 0.6)
                            if g < wide:
                                row = v + (h - 1 - j if f == "up" else j)
                                px[row][u + i] = (*(hot if g < wide * 0.5 else warm), 255)
        return px


def tyrant_moves(m, wings, necks, tails):
    w = wings[0]
    n = len(tails)

    def pose(bones):
        return {b: {"rotation": const(v)} for b, v in bones.items()}

    def chains(a, amp, length):
        return {f"chain{k + 1}": {"rotation": wave(length, amp, 0, 0.2 * k, base=[a, 0, 0])} for k in range(3)}

    def wings_at(length, ripple=1.0, **k):
        return mirrored(w.static(ripple=ripple, length=length, **k))

    tuck = lambda a: a.legs_pose((30, -56, 44), (56, 30, 30))

    def inhale(a):
        T = 2.4
        return T, merge(
            a.legs_pose((10, -30, 30), (16, 20, 20)), a.neck(T, 1, axis=0, base=[[-10, 0, 0], [-12, 0, 0], [-6, 0, 0], [0, 0, 0]]),
            {"head": {"rotation": kf((0, [-4, 0, 0]), (T * 0.8, [-20, 0, 0]), (T, [-4, 0, 0]))}, "jaw": {"rotation": kf((0, [16, 0, 0]), (T * 0.8, [32, 0, 0]), (T, [16, 0, 0]))}},
            {"body": {"rotation": const([-24, 0, 0]), "scale": kf((0, [1, 1, 1]), (T * 0.8, [1.13, 1.1, 1.02]), (T, [1, 1, 1]))}},
            wings_at(T, up=30, bend=14, close=0.35, sweep=10, curl=10, ripple=2), a.tail(T, 3, axis=0, base=[[14, 0, 0]] * n), chains(24, 5, T))

    def breathe(a):
        T = 0.5
        return T, merge(
            a.legs_pose((14, -40, 34), (34, 26, 26)), a.neck(T, 0.8, axis=0, base=[[16, 0, 0], [12, 0, 0], [0, 0, 0], [-4, 0, 0]]),
            {"head": {"rotation": wave(T, 1.6, 1, base=[-16, 0, 0])}, "jaw": {"rotation": wave(T, 2, 0, base=[40, 0, 0])}, "body": {"rotation": const([-8, 0, 0])}},
            wings_at(T, up=16, bend=4, close=0.1, sweep=-6, curl=8, ripple=2.4), a.tail(T, 1, axis=0, base=[[8, 0, 0]] * n), chains(-18, 6, T))

    def stagger(a):
        T = 1.6
        bones = merge(
            a.legs_pose((-10, -20, 30), (-20, 40, 10)), a.neck(T, 9, axis=1, lag=0.12, base=[[20, 0, 0], [14, 0, 0], [6, 0, 0], [0, 0, 0]]),
            {"head": {"rotation": wave(T, 16, 2, 0.3, base=[10, 0, 0])}, "jaw": {"rotation": const([18, 0, 0])}, "body": {"rotation": wave(T, 11, 2, base=[10, 0, 0])}},
            mirrored(w.flap(T, 52, -30, close=0.9, whip=1.5)), a.tail(T, 9, axis=1), chains(10, 22, T))
        return T, bones

    def down(a):
        T = 5.0
        return T, merge(
            {"body": {"position": const([0, -15, 0]), "rotation": const([0, 0, 5]), "scale": kf((0, [1, 1, 1]), (T * 0.4, [1.05, 1.07, 1]), (T, [1, 1, 1]))}},
            a.legs_pose((-72, -14, 84), (-50, 96, -46)), a.neck(T, 0.6, axis=0, base=[[34, 0, 0], [14, 0, 0], [-14, 5, 0], [-24, 7, 0]]),
            {"head": {"rotation": kf((0, [-6, 0, -9]), (T * 0.4, [-8, 0, -9]), (T, [-6, 0, -9]))}, "jaw": {"rotation": kf((0, [3, 0, 0]), (T * 0.4, [8, 0, 0]), (T, [3, 0, 0]))}},
            wings_at(T, up=-13, bend=8, close=0.45, sweep=16, curl=5, ripple=0.7), a.tail(T, 0.8, base=[[4, 7, 0], [2, 9, 0], [-1, 11, 0], [-2, 12, 0], [-2, 12, 0], [0, 10, 0]]),
            {"chain1": {"rotation": const([70, 0, 0])}, "chain2": {"rotation": const([12, 0, 44])}, "chain3": {"rotation": const([12, 0, -44])}})

    P = dict(idle_len=7.0, breath=0.025, neck_amp=1.6, look=9, yawn=0, tail_amp=2.6, tail_growth=1.12, tail_lag=0.1, blink=7.0, gape=40, roar_len=2.8,
             walk_len=2.6, stride=14, lift=20, bob=1.0, run_len=1.8, flap_len=2.1, flap_up=42, flap_down=-30, whip=1.0, hover_len=1.7, glide_dihedral=8, glide_bend=-5, glide_tip=8,
             neck_fly=[[17, 0, 0], [10, 0, 0], [-2, 0, 0], [-6, 0, 0]], neck_hover=None, sit_drop=15,
             tuck_front=(30, -56, 44), tuck_back=(56, 30, 30), lie_front=(-72, -14, 84), lie_back=(-50, 96, -46),
             sleep_neck=[[36, 0, 0], [16, 6, 0], [-14, 9, 0], [-24, 10, 0]], sleep_head=[-14, 6, 0], sleep_roll=0, sleep_tail=[[4, 9, 0], [2, 14, 0], [-1, 18, 0], [-2, 20, 0], [-2, 20, 0], [0, 18, 0]],
             dive_up=16, dive_close=1.0, flare_up=40, reach=10,
             idle_extra=lambda a, T: chains(0, 3, T), fly_extra=lambda a, T: chains(46, 7, T), glide_extra=lambda a, T: chains(52, 4, T),
             more=dict(inhale=inhale, breathe=breathe, stagger=stagger, down=down))
    a = Anim(m, wings, necks, tails, P)
    out = a.build()
    s = out["animations"]
    s["animation.dragon.sleep"]["bones"].update({"chain1": {"rotation": const([70, 0, 0])}, "chain2": {"rotation": const([12, 0, 44])}, "chain3": {"rotation": const([12, 0, -44])}})
    s["animation.dragon.dive"]["bones"].update(chains(66, 6, 0.5))
    s["animation.dragon.hover"]["bones"].update(chains(10, 9, 1.7))
    keep = ("idle", "sleep", "fly", "glide", "dive", "hover", "roar", "roar_air", "inhale", "breathe", "stagger", "down", "blink", "eyes_shut", "eyes_half")
    out["animations"] = {k: v for k, v in s.items() if k.split(".")[-1] in keep}
    return out


# ======================================================================== the gate
def gate():
    m = Model("sky_gate", tex=256)
    r = random.Random(12)
    m.bone("root", None, [0, 0, 0])
    m.bone("ring", "root", [0, 0, 0])
    n = 15
    for k in range(n):  # splinters laid end to end, none of them quite straight
        a = 360 * k / n
        m.cube("ring", [44.6 + r.uniform(-0.8, 0.8), -10.4, -2.4], [r.uniform(5, 7.4), 20.8, r.uniform(4.4, 6)], "glass", pivot=[0, 0, 0], rot=[0, 0, a + r.uniform(-1.6, 1.6)], hue=k / n)
        for q in range(2):
            ln = r.uniform(7, 21) if q == 0 else r.uniform(4, 10)
            m.cube("ring", [49, -1.6, -1.4], [ln, r.uniform(2.6, 4), 2.8], "glass", pivot=[0, 0, 0], rot=[0, 0, a + r.uniform(-10, 10)], hue=k / n, tip=True)
    m.bone("inner", "root", [0, 0, 0])
    for k in range(9):
        a = 40 * k
        m.cube("inner", [37.4, -5.6, -1], [2.4, 11.2, 2], "glass", pivot=[0, 0, 0], rot=[0, 0, a], hue=(k / 9 + 0.5) % 1)
        m.cube("inner", [33.4, -0.8, -0.8], [4.4, 1.6, 1.6], "glass", pivot=[0, 0, 0], rot=[0, 0, a + 4], hue=(k / 9 + 0.5) % 1, tip=True)
    for name, z, face in (("swirl", -0.7, "south"), ("swirl2", 0.7, "north")):
        m.bone(name, "root", [0, 0, 0])
        m.cube(name, [-45, -45, z], [90, 90, 0], "swirl", skip=(face, "east", "west", "up", "down"), way=1 if name == "swirl" else -1)
    return m


class GatePaint(Base):
    p = dict(glow=(150, 240, 236))

    def style_glass(self, c, f, fx, fy, i, j, w, h):
        hue = 0.5 + 0.5 * math.sin(c.data["hue"] * math.pi * 4)
        base = mix((84, 206, 214), (156, 132, 244), hue)
        facet = 1.25 if (i * 2 + j) % 7 < 2 else 0.86 if (i + j) % 5 == 0 else 1.0
        if i == 0 or j == 0 or i == w - 1 or j == h - 1:
            facet *= 1.22
        col = mix(shade(base, facet), (240, 255, 255), 0.55 * fx if c.data.get("tip") and f in ("north", "south") else 0.08)
        return (*col, 236), col

    def style_swirl(self, c, f, fx, fy, i, j, w, h):
        x, y = (fx - 0.5) * 2, (fy - 0.5) * 2
        r = math.hypot(x, y)
        if r > 0.97:
            return None
        a = math.atan2(y, x) * c.data["way"]
        arm = 0.5 + 0.5 * math.sin(a * 3 + math.log(r + 0.06) * 6.4)
        fine = 0.5 + 0.5 * math.sin(a * 7 - math.log(r + 0.05) * 9 + 1.3)
        v = arm * 0.7 + fine * 0.3
        col = mix((40, 84, 128), (196, 250, 246), v ** 1.6)
        col = mix(col, (250, 255, 255), max(0, 0.75 - r * 2.4))
        alpha = int(64 + 128 * v ** 1.4 * (0.45 + 0.55 * r) + 90 * max(0, 0.6 - r))
        if self.rng.random() < 0.012:
            return (255, 255, 255, 240), (255, 255, 255)
        return (*col, min(235, alpha)), None


def gate_moves():
    spin = lambda T, turns: kf((0, [0, 0, 0]), (T, [0, 0, 360 * turns]), easing="linear")
    T, O, C = 24.0, 1.3, 1.4
    tiny, one = [0.01, 0.01, 0.01], [1, 1, 1]
    return {"format_version": "1.8.0", "animations": {
        "animation.gate.turn": loop(T, {
            "ring": {"rotation": spin(T, 1)}, "inner": {"rotation": spin(T, -2)}, "swirl": {"rotation": spin(T, -3)}, "swirl2": {"rotation": spin(T, 2)},
            "root": {"scale": kf(*[(T * k / 8, [1.02, 1.02, 1] if k % 2 else one) for k in range(9)])}}),
        "animation.gate.open": {"animation_length": O, "bones": {
            "root": {"scale": kf((0, tiny), (O * 0.7, [1.12, 1.12, 1]), (O, one))},
            "ring": {"rotation": kf((0, [0, 0, -200]), (O, [0, 0, 0]), easing="easeOutCubic")},
            "inner": {"rotation": kf((0, [0, 0, 300]), (O, [0, 0, 0]), easing="easeOutCubic"), "scale": kf((0, [2, 2, 2]), (O, one))},
            "swirl": {"scale": kf((0, tiny), (O * 0.4, tiny), (O, one))}, "swirl2": {"scale": kf((0, tiny), (O * 0.5, tiny), (O, one))}}},
        "animation.gate.close": {"animation_length": C, "bones": {
            "root": {"scale": kf((0, one), (C * 0.3, [1.1, 1.1, 1]), (C, tiny))},
            "ring": {"rotation": kf((0, [0, 0, 0]), (C, [0, 0, 260]), easing="easeInCubic")},
            "inner": {"rotation": kf((0, [0, 0, 0]), (C, [0, 0, -300]), easing="easeInCubic")}}}}}


# ======================================================================== all together
def save(m, name, anim, bounds):
    geo = m.geo_json()
    geo["minecraft:geometry"][0]["description"].update(identifier=f"geometry.skyborne.{name}", visible_bounds_width=bounds[0], visible_bounds_height=bounds[1])
    write_json(os.path.join(ROOT, "geckolib", "models", "entity", f"{name}.geo.json"), geo)
    write_json(os.path.join(ROOT, "geckolib", "animations", "entity", f"{name}.animation.json"), anim)


def make(which):
    if which == "elder":
        m, wings, necks, tails = elder()
        used = m.layout()
        save(m, "dragon_elder", elder_moves(m, wings, necks, tails), (60, 30))
        p = ElderPaint(m, seed=99)
        p.paint()
        p.write(ENTITY, "dragon_elder")
    elif which == "tyrant":
        m, wings, necks, tails = tyrant()
        used = m.layout()
        save(m, "tyrant", tyrant_moves(m, wings, necks, tails), (60, 30))
        p = TyrantPaint(m, seed=66)
        p.paint()
        p.write(ENTITY, "tyrant")
        fire = ((255, 214, 120), (255, 104, 28))
        for n, (amount, width, light) in enumerate(((0.46, 0.7, fire), (0.68, 0.85, fire), (1.3, 1.0, fire))):
            write_png(os.path.join(ENTITY, f"tyrant_cracks{n + 1}.png"), p.lit(amount, width, *light), m.tex, m.tex)
        # and once nobody is holding the other end of the chain, it isn't that colour any more
        write_png(os.path.join(ENTITY, "tyrant_cracks4.png"), p.lit(1.3, 1.0, (214, 255, 250), (70, 196, 210)), m.tex, m.tex)
    else:
        m = gate()
        used = m.layout()
        save(m, "sky_gate", gate_moves(), (10, 10))
        p = GatePaint(m, seed=7)
        p.paint()
        p.write(ENTITY, "sky_gate")
    return f"{which}: {len(m.bones)} bones, {sum(len(b.cubes) for b in m.bones)} cubes, texture rows {used}/{m.tex}"


if __name__ == "__main__":
    from concurrent.futures import ProcessPoolExecutor
    with ProcessPoolExecutor(max_workers=3) as pool:
        for line in pool.map(make, sys.argv[1:] or ["elder", "tyrant", "sky_gate"]):
            print(line)

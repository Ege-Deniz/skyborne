"""
Generates every dragon species: a GeckoLib model, skins, glow, saddle textures and the animation set for each.

    python3 tools/gen_dragons.py [species ...]
    python3 tools/preview_dragons.py --out <folder>     # look at them

The anatomy (jointed legs, folding wings) and the movement live in rig.py; this file is what makes each one itself:

    Nightglide   sleek, curious night hunter: big bat wings, tall tufted ears, moon-coloured eyes, a row of stars down its back and a crescent moon on the end of its tail
    Cinderhorn   grumpy walking boulder: rock plates with lava cracks, huge horns, tusks, a club tail, stubby wings
    Tidewyrm     graceful sea serpent: long neck and tail, sail fins, glowing spots, a paddle tail
    Rimeback     calm old glider: the widest feathered wings, antlers, a fur ruff and an ice-crystal mane
    Twinstorm    two heads that never agree: jagged crests, tattered wings, lightning stripes, a bolt tail
    Thornquill   small, bouncy and prickly: a big head, big eyes, a back of quills, a quill-mace tail
    Duneskate    a desert ray: flat as a blade, wings that start at its cheeks, horn fins, a whip of a tail
    Mirehood     a swamp ambusher: cobra hood, crocodile back with a garden on it, a throat that glows
    Lumenmoth    shy and soft: four painted moth wings, a fur collar, feather antennae, a lantern tail
"""
import json, math, os, random, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from dragonkit import (Model, kf, const, wave, limb, loft, mix, shade, write_json, write_png)
from coats import COATS, cube_pos, mark
import marks
from rig import Anim, Base, Wing, chain, ear, eyes, feather_fan, jaw_teeth, leg, merge, mirrored, same_px, tack, tube

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets", "skyborne")


def start(sid, y, tex=256):
    m = Model(sid, tex)
    m.bone("root", None, [0, 0, 0])
    m.bone("body", "root", [0, y, 0])
    return m


# ======================================================================== 1. NIGHTGLIDE
def nightglide():
    m = start("nightglide", 12)
    loft(m, "body", [(-11, 12.6, 5.4, 6), (-8, 12, 8.6, 8), (-4, 11.8, 9.2, 8.6), (2, 12.2, 7.4, 7), (7, 12.6, 6.4, 6.2), (10, 12.8, 5, 5)], stripe=True)
    m.pair("body", [3.0, 9.5, -8.5], [2.0, 5, 5], "hide", yr=(8, 16))                                     # shoulder
    m.pair("body", [2.6, 9.6, 3.6], [1.6, 5, 5.4], "hide", yr=(8, 16))                                    # haunch
    for k, z in enumerate((-7.5, -4.5, -1.5, 1.5, 4.5, 7.5)):
        m.cube("body", [-0.5, 15.2 - k * 0.1, z], [1, 1.9 - 0.15 * k, 2.4], "spine", pivot=[0, 15, z], rot=[-14, 0, 0])
    tube(m, ["neck", "neck2"], "body", [-9, -13.5, -18], [(5.6, 6), (4.8, 5.2), (4.4, 4.6)], 13.2, [[-16, 0, 0], [-8, 0, 0]], stripe=True)
    m.cube("neck", [-0.5, 15.6, -13], [1, 1.6, 2.4], "spine", pivot=[0, 15.6, -13], rot=[-12, 0, 0])
    m.cube("neck2", [-0.5, 15.2, -17], [1, 1.4, 2.4], "spine", pivot=[0, 15.2, -17], rot=[-12, 0, 0])
    m.bone("head", "neck2", [0, 13.2, -17.4], [22, 0, 0])
    loft(m, "head", [(-29, 12.3, 3.8, 2.2), (-26.5, 12.5, 5.2, 3.2), (-23.5, 13.1, 8.0, 4.8), (-19.5, 13.4, 8.2, 5.4), (-16.5, 13.3, 5, 4.6)], step=2.4)
    m.pair("head", [1.5, 15.5, -23.0], [2.2, 1.0, 4.6], "plate", pivot=[2.6, 15.9, -21], rot=[-8, 0, -14])   # brow
    m.pair("head", [2.9, 11.2, -20.6], [1.4, 2.4, 3.4], "hide", yr=(10, 17))                               # cheek
    eyes(m, "head", (3.35, 13.6, -24.9), (1.8, 2.8, 2.9), ("dii|iiid", "ip*|*pii", "ipp|ppio", "oio|oioo"), yaw=26)
    ear(m, "head", [2.8, 15.2, -18.6], [([1.6, 14.8, -19.2], [2.4, 3.4, 1.3], "ear", [-16, 0, 20]), ([1.9, 18.1, -19.1], [1.7, 2.6, 1.0], "ear", [-16, 0, 20]),
                                        ([2.4, 20.5, -18.9], [0.8, 2.6, 0.6], "tuft", [-16, 0, 20])])        # tall ears with a tuft of light, like an owl's
    m.pair("head", [3.4, 11.4, -17.6], [0.7, 3.4, 3.6], "fin", pivot=[3.7, 11.4, -17.6], rot=[-20, 0, 82], waves=1, taper="back")
    m.pair("head", [0.9, 13.2, -29.3], [0.8, 0.7, 0.9], "nostril")
    m.bone("jaw", "head", [0, 11.4, -20])
    loft(m, "jaw", [(-28.4, 10.7, 3.4, 1.2), (-24, 10.6, 5.6, 1.6), (-19.6, 11, 5.4, 2.2)], step=3, yr_=1)
    m.cube("jaw", [-1.6, 11.2, -27.4], [3.2, 0.5, 6], "tongue")
    jaw_teeth(m, "head", (1.3, 2.0), 11.4, (-28.2, -26), 0.8, up=False)
    names = ["tail1", "tail2", "tail3", "tail4", "tail_end"]
    tube(m, names, "body", [9, 16, 23, 30, 36, 41], [(5, 5), (3.9, 4), (3, 3.1), (2.3, 2.4), (1.7, 1.8), (1.1, 1.2)], 12.6, stripe=True)
    # a crescent moon, lying flat so that you see it from below and from the saddle: thick in the middle, thin at the horns
    for k in range(-4, 5):
        a, thick = math.radians(k * 25), 5.0 - 0.95 * abs(k)
        x, z = (6.4 - 0.1 * thick) * math.sin(a), 46.4 - (6.4 - 0.1 * thick) * math.cos(a)
        m.cube("tail_end", [x - 1.6, 12.0, z - thick / 2], [3.2, 1.2, thick], "moon", pivot=[x, 12.6, z], rot=[0, -k * 25, 0])
    for b, z in (("tail1", 11), ("tail1", 13.6), ("tail2", 18), ("tail3", 25)):
        m.cube(b, [-0.5, 14.4 - (z - 11) * 0.05, z], [1, 1.3, 2.2], "spine", pivot=[0, 14.4, z], rot=[-14, 0, 0])
    leg(m, "front", (4.1, 11.2, -6.4), (4.5, 6.8, -4.4), (4.4, 1.7, -6.2), 0, ((3.2, 4.2), (2.3, 2.8), (1.8, 2)), (2.8, 2.8))
    leg(m, "back", (3.7, 11.6, 6), (4.6, 7.2, 2.6), (4.4, 4.0, 8.2), 0, ((3.4, 6), (2.6, 3.2), (1.7, 1.9)), (2.7, 2.8))
    w = Wing(m, (3.7, 15.3, -6.5), (9, 14), (12, -16), [(27, 3), (26, 27), (22, 51), (16, 76)], (3.4, 8.5), dip=0.2)
    tack(m, 16.2, 4.5, -1.2, 7, 7.6, neck=("neck", 13.2, -13, 5.2, 5.8), muzzle=("head", 12, -27.6, 5.4, 4.2))
    P = dict(manner=dict(tempo=0.95, weight=0.8, crouch=0.35, bite=13, sway=5, tilt=20, digs=6, wag=5, lean=9, peer=7), ear=(-46, 0, 18),
             idle_len=3.2, breath=0.02, neck_amp=2, tail_amp=5, blink=3.8, gape=40,
             tail_rest=[[0, 0, 0], [0, 0, 0], [-4, 0, 0], [-7, 0, 0], [-8, 0, 0]], sit_drop=7.2,
             bob=0.5, flap_len=0.72, flap_up=56, flap_down=-38, glide_dihedral=6, neck_fly=[[10, 0, 0], [8, 0, 0]],
             tail_curl=[[0, 14, 0], [0, 20, 0], [0, 26, 0], [0, 28, 0], [0, 20, 0]],
             # a curious cat: it has to look at everything, and the tip of its tail gives it away
             glances=((0.06, 2, 15, 9), (0.25, -4, 13, 0), (0.42, 0, -5, 0), (0.57, 3, -17, -13), (0.88, 0, 0, 0)), quick=0.28, flicks=((0.27, 26), (0.68, -22)))

    class Paint(Base):
        p = dict(hide=(38, 45, 78), dark=(17, 21, 42), under=(50, 60, 102), belly=(70, 80, 124), plate=(24, 29, 54),
                 horn=(70, 80, 120), horn_tip=(180, 196, 255), spine=(40, 60, 120), spine_tip=(150, 180, 255),
                 spine_glow=(120, 170, 255), membrane=(36, 42, 82), membrane_edge=(78, 90, 166), wingbone=(19, 23, 46),
                 eye=(250, 226, 146), fin=(30, 38, 70), fin_edge=(90, 120, 200), fin_glow=(110, 160, 255), claw=(170, 176, 200),
                 glow=(120, 170, 255), mouth=(70, 30, 60))

        def pattern(self, c, f, fx, fy, i, j, w, h, col):
            if f == "up" and c.data.get("stripe") and c.data.get("core") and i == w // 2:
                if j % 4 == 0: return mix(self.p["glow"], (255, 255, 255), 0.5), self.p["glow"]   # stars, all the way down its back
                return shade(self.p["dark"], 1.1 * self.noise(0.05)), None
            if f != "down" and self.rng.random() < 0.02:
                return mix(col, self.p["glow"], 0.45), None                   # star speckles
            return col, None

        def style_ear(self, c, f, fx, fy, i, j, w, h):
            if f == "north" and 0 < i < w - 1:
                return shade(mix(self.p["under"], self.p["mouth"], 0.45), self.noise(0.05))
            return shade(self.p["dark"], 1.25 * self.noise(0.06))

        def style_tuft(self, c, f, fx, fy, i, j, w, h):
            return shade(self.p["glow"], 0.85), shade(self.p["glow"], 0.4 + 0.6 * (1 - fy))

        def style_moon(self, c, f, fx, fy, i, j, w, h):
            pale = mix(self.p["glow"], (255, 252, 240), 0.72)
            if self.rng.random() < 0.12: pale = shade(pale, 0.86)                 # seas
            return shade(pale, self.noise(0.03)), shade(pale, 0.85)

        def web_pattern(self, c, f, x, z, t, ed, i, j, col):
            return mix(col, self.p["glow"], 0.35) if self.rng.random() < 0.012 else col

    return m, Paint, P, [w], ["neck", "neck2"], names


# ======================================================================== 2. CINDERHORN
def cinderhorn():
    m = start("cinderhorn", 12)
    loft(m, "body", [(-12.5, 12.4, 9, 9), (-9, 12.4, 13.4, 12), (-3, 12.4, 14.4, 12.8), (4, 12, 12.6, 11.6), (9, 12, 11, 10), (11.5, 12, 8, 8)], cut=0.2)
    # overlapping slabs down the back, like a badly laid roof
    for o, sz, r in (([-5, 18, -11], [10, 2.4, 6], [10, 0, 2]), ([-5.6, 18.4, -6], [11.2, 2.6, 6], [8, 0, -2]), ([-4.6, 18, -1], [9.2, 2.6, 5.6], [8, 0, 3]),
                     ([-4.8, 17.2, 3.6], [9.6, 2.4, 5.6], [2, 0, -2]), ([-3, 20.4, -9], [6, 2, 3.4], [16, 0, 0]), ([-3.4, 20.8, -4], [6.8, 2.2, 3.6], [14, 0, 0]),
                     ([-2.6, 20, 1], [5.2, 2, 3.4], [12, 0, 0]), ([-2.6, 19, 5.4], [5.2, 1.8, 3], [6, 0, 0])):
        m.cube("body", o, sz, "rock", pivot=[o[0] + sz[0] / 2, o[1], o[2] + sz[2] / 2], rot=r)
    for o, sz, rz in (([5.4, 14.4, -10], [3.4, 4, 6], 24), ([5.8, 13.6, -4], [2.8, 3.6, 5], 18), ([5, 13, 2], [2.8, 3.4, 5.6], 16)):
        m.pair("body", o, sz, "rock", pivot=[o[0], o[1], o[2]], rot=[0, 0, -rz])                             # flank boulders
    tube(m, ["neck"], "body", [-10.5, -16], [(9.6, 9.6), (8.4, 8.4)], 12.4, [[8, 0, 0]])
    m.cube("neck", [-3.8, 16.2, -16], [7.6, 2.2, 5.4], "rock", pivot=[0, 16.2, -13], rot=[6, 0, 0])
    m.bone("head", "neck", [0, 12.4, -15.4], [4, 0, 0])
    loft(m, "head", [(-27, 10.2, 6.4, 4.2), (-23.5, 10.9, 8.2, 6), (-20.5, 11.9, 11, 8), (-14.5, 12.4, 10, 8)], step=3)     # a skull like an anvil
    m.cube("head", [-5.8, 15, -22], [11.6, 2.4, 5], "rock", pivot=[0, 15, -20], rot=[-6, 0, 0], cold=True)   # nothing up here to outshine its eyes
    m.cube("head", [-3.4, 16.4, -17.6], [6.8, 1.8, 4], "rock")
    m.cube("head", [-1.3, 12.4, -26.6], [2.6, 2, 2.6], "horn", t=(0, 0.4))
    m.cube("head", [-0.8, 14, -27.2], [1.6, 2.6, 1.6], "horn", pivot=[0, 14, -26.4], rot=[-14, 0, 0], t=(0.4, 1))
    m.pair("head", [1.6, 10.4, -27.4], [1.1, 1, 0.8], "ember")                                            # smouldering nostrils
    eyes(m, "head", (4.5, 12.4, -24.3), (2.0, 2.0, 2.6), ("de*|*dde", "oip|pioi", "oip|pioi"), yaw=24, brow=(16, 1.3, 0.35))
    for o, sz, r, t in (([4.8, 13, -19.4], [4.2, 3.4, 3.6], [0, 0, 8], (0, 0.25)), ([8.4, 13.6, -19.6], [3.2, 4.2, 3.2], [0, 0, -16], (0.2, 0.5)),
                        ([9.8, 17, -20.4], [2.4, 4, 2.6], [-26, 0, 4], (0.45, 0.8)), ([9.6, 20.2, -23], [1.6, 3.4, 1.8], [-52, 0, 14], (0.75, 1))):
        m.pair("head", o, sz, "horn", pivot=[o[0], o[1], o[2] + sz[2] / 2], rot=r, t=t)                     # great bull horns: out, up, forward
    m.bone("jaw", "head", [0, 9, -17.6])
    loft(m, "jaw", [(-27.6, 7.8, 7.6, 2), (-22, 7.8, 9, 2.6), (-16.4, 8.6, 7.6, 3)], step=3.6)
    m.pair("jaw", [2.9, 8.4, -27.2], [1.3, 3.6, 1.3], "tooth")                                            # underbite tusks
    m.pair("jaw", [3.6, 8.4, -24.6], [0.9, 1.8, 0.9], "tooth")
    m.cube("jaw", [-2.4, 8.8, -26], [4.8, 0.6, 7], "tongue")
    names = ["tail1", "tail2", "tail3", "tail_end"]
    tube(m, names, "body", [10.5, 16.5, 22.5, 28, 32], [(8.6, 8.4), (7.2, 6.8), (5.8, 5.4), (4.6, 4.4), (4, 4)], 11.6)
    for b, z, w0 in (("tail1", 11.4, 6), ("tail2", 17.4, 5), ("tail3", 23.4, 4)):
        m.cube(b, [-w0 / 2, 14.6 - (z - 11) * 0.12, z], [w0, 2.2, 4.6], "rock", pivot=[0, 14, z], rot=[-6, 0, 0])
    m.cube("tail_end", [-4.6, 7.4, 30], [9.2, 8.6, 8], "rock")                                            # the club
    m.cube("tail_end", [-3.6, 6.4, 31], [7.2, 10.6, 6], "rock")
    m.pair("tail_end", [4.4, 10, 32.4], [3, 2.2, 2.2], "horn", pivot=[4.4, 11, 33], rot=[0, 0, 10], t=(0.3, 1))
    m.cube("tail_end", [-1.1, 16.6, 32.6], [2.2, 2.6, 2.2], "horn", t=(0.3, 1))
    m.cube("tail_end", [-1.1, 10.4, 37.6], [2.2, 2.2, 2.6], "horn", t=(0.3, 1), along="z")
    leg(m, "front", (5.8, 11.4, -6.6), (6.6, 6.4, -5.2), (6.6, 2, -6.2), 0, ((5.6, 6.8), (4.8, 5.2), (4.4, 4.6)), (5.4, 4.6), toe=(1.6, 1.6), claw=1.2, spread=12)
    leg(m, "back", (5.2, 11, 6), (6, 6.4, 3.8), (6, 2.2, 6.2), 0, ((6, 8.2), (5, 5.6), (4.4, 4.6)), (5.4, 4.6), toe=(1.6, 1.6), claw=1.2, spread=12)
    w = Wing(m, (6.4, 17.4, -6), (7, 10), (8, -16), [(18, 4), (17, 34), (13, 68)], (5.6, 7.5), bone=2.8, dip=0.13, squash=0.5)   # stubby: it flies on spite
    tack(m, 21.4, 6.4, -1, 7, 5.8, seat=(6, 6), neck=("neck", 12.4, -15, 9, 9), muzzle=("head", 9.6, -25.4, 8.6, 6.4),
         garland=[("neck", 12.6, -14.6, 11.8, 11.6, 0)])
    P = dict(manner=dict(tempo=1.35, weight=1.25, nod=16, bow_nod=6, bite=11, snap=0.55, grind=5, sway=2, toss=7, gulp=0.1, digs=4, rock=4, tail_up=4, wag=1.5, sneeze=1.1, tilt=8, peer=6, doubt=0.22),
             idle_len=5.0, breath=0.04, neck_amp=1.5, tail_amp=2.5, tail_growth=1.1, blink=6.2, gape=34,
             bob=0.8, waddle=4, gallop=3, flap_len=0.44, flap_up=64, flap_down=-42, glide_dihedral=4,
             sit_drop=5.6, lie_front=(-70, -8, 76), lie_back=(-64, 74, -12), reach=14, whip=0.8,
             # as little as possible, and now and then a snort and a shake of the head
             glances=((0.12, 3, 7, 0), (0.62, 1, -8, 0), (0.9, 0, 0, 0)), quick=0.9,
             habit=lambda L: dict(tilt=[(0, 0), (7.0, 0), (7.2, 8), (7.45, -9), (7.7, 7), (7.95, -3), (8.2, 0), (L, 0)], nod=[(0, 0), (6.4, 0), (6.9, -6), (7.3, 3), (8.2, 0), (L, 0)],
                                  jaw=[(0, 0), (6.9, 0), (7.1, 7), (7.5, 0), (L, 0)], brow=[(0, 0), (6.8, 0), (7.1, -0.4), (9, -0.4), (10, 0), (L, 0)]))

    class Paint(Base):
        p = dict(hide=(82, 66, 58), dark=(44, 35, 31), under=(104, 76, 62), belly=(150, 86, 52), plate=(66, 59, 56),
                 horn=(214, 200, 174), horn_tip=(66, 54, 46), claw=(40, 36, 34), membrane=(92, 54, 42),
                 membrane_edge=(164, 76, 42), wingbone=(56, 42, 36), eye=(255, 150, 30), glow=(255, 120, 30),
                 lava=(255, 116, 24), mouth=(255, 110, 40))
        cracks = {}

        def crack_set(self, c, f, w, h):
            key = (id(c), f)
            if key not in self.cracks:
                pts = set()
                for _ in range(max(1, (w * h) // 34)):
                    x, y = self.rng.randrange(w), self.rng.randrange(h)
                    for _ in range(max(w, h)):
                        pts.add((x, y))
                        x = max(0, min(w - 1, x + self.rng.choice((-1, 0, 1, 1))))
                        y = max(0, min(h - 1, y + self.rng.choice((-1, 0, 1))))
                self.cracks[key] = pts
            return self.cracks[key]

        def style_ember(self, c, f, fx, fy, i, j, w, h):
            return shade(self.p["glow"], 0.55), shade(self.p["glow"], 0.55)

        def style_rock(self, c, f, fx, fy, i, j, w, h):
            base = shade(self.p["plate"], (1.28 if f == "up" else 1.0) * self.noise(0.12))
            base = mark(base, self.p.get("marks"), c, f, fx, fy, lambda a, b, t: mix(a, shade(b, 0.92 * self.noise(0.1)), t * 0.85))
            if f != "down" and not c.data.get("cold") and (i, j) in self.crack_set(c, f, w, h):
                return shade(self.p["lava"], 0.9), self.p["lava"]
            return base

        def pattern(self, c, f, fx, fy, i, j, w, h, col):
            if f in ("east", "west") and w * h >= 20 and not c.data.get("limb") and (i, j) in self.crack_set(c, f, w, h) and self.rng.random() < 0.3:
                return shade(self.p["lava"], 0.7), shade(self.p["lava"], 0.75)
            if f == "down" and c.data.get("core") and j == 0:
                return shade(self.p["lava"], 0.6), shade(self.p["lava"], 0.5)     # heat between the belly scutes
            return col, None

        def web_pattern(self, c, f, x, z, t, ed, i, j, col):
            if ed < 1.7:
                return col, shade(self.p["lava"], 0.8)                              # the trailing edge smoulders
            return col

    return m, Paint, P, [w], ["neck"], names


# ======================================================================== 3. TIDEWYRM
def tidewyrm():
    m = start("tidewyrm", 12)
    loft(m, "body", [(-10, 12.2, 5.2, 5.6), (-6, 11.8, 7.6, 7.4), (2, 11.8, 7.2, 7), (9, 12.2, 5.6, 5.6)])
    for z, hgt, L in ((-8, 6, 6), (-2.4, 7.6, 6), (3.2, 6.4, 6)):
        m.cube("body", [-0.35, 14.6, z], [0.7, hgt, L], "fin", waves=2, pivot=[0, 14.6, z], rot=[-6, 0, 0])      # the sail
    necks = ["neck", "neck2", "neck3"]
    tube(m, necks, "body", [-8.6, -14.6, -20.4, -26], [(5.6, 5.8), (4.7, 5), (4.1, 4.4), (3.7, 4)], 12.2, [[-32, 0, 0], [-16, 0, 0], [14, 0, 0]])
    for b, z, hgt in (("neck", -14, 4.4), ("neck2", -20, 3.6), ("neck3", -25.4, 2.8)):
        m.cube(b, [-0.35, 14.0, z], [0.7, hgt, 5.4], "fin", waves=2)
    m.bone("head", "neck3", [0, 12.2, -25.4], [32, 0, 0])
    loft(m, "head", [(-39.5, 11.3, 2.2, 1.6), (-35, 11.5, 2.9, 2.3), (-31.5, 12.2, 5, 4), (-27, 12.5, 5.4, 4.8), (-24.6, 12.4, 4, 4)], step=2.6)
    m.cube("head", [-0.35, 14.4, -32], [0.7, 6, 9], "fin", waves=3, pivot=[0, 14.4, -32], rot=[-10, 0, 0])
    ear(m, "head", [2.5, 12.4, -27.6], [([2.4, 13, -28], [0.6, 5.6, 5.6], "fin", [-30, 0, 30]), ([2.5, 11.8, -27.6], [0.6, 5, 5], "fin", [-24, 0, 72]),
                                        ([2.2, 10.8, -27], [0.6, 3.8, 4], "fin", [-20, 0, 112])])              # gill frills
    m.pair("head", [1.2, 14.4, -29.4], [0.9, 0.9, 5], "horn", pivot=[1.6, 14.6, -29.4], rot=[26, 14, 0], along="z")
    eyes(m, "head", (2.1, 12.2, -32.4), (1.4, 1.9, 2.7), ("i*|*iid", "ip|pioi", "op|pooi"), yaw=30)
    m.pair("head", [0.4, 12, -39.8], [0.6, 0.6, 0.8], "nostril")
    m.bone("jaw", "head", [0, 10.8, -29])
    loft(m, "jaw", [(-39, 10.1, 1.9, 0.9), (-33, 10.1, 3, 1.3), (-28.4, 10.5, 3.8, 1.8)], step=3.4)
    jaw_teeth(m, "head", (0.7, 0.9, 1.1), 10.6, (-39, -36.8, -34.6), 0.8, up=False)
    m.pair("jaw", [0.9, 9.4, -34], [0.4, 0.4, 5], "fin", pivot=[1.1, 9.4, -34], rot=[30, 20, 0])
    names = ["tail1", "tail2", "tail3", "tail4", "tail5", "tail_end"]
    tube(m, names, "body", [8.4, 15, 22, 29, 36, 42, 47], [(5.6, 5.6), (4.8, 4.9), (4, 4.1), (3.2, 3.4), (2.4, 2.6), (1.7, 1.8), (1.1, 1.2)], 12.2)
    for b, z, hgt in (("tail1", 8.8, 5), ("tail2", 15.4, 4.2), ("tail3", 22.4, 3.4), ("tail4", 29.4, 2.6)):
        m.cube(b, [-0.35, 14.2 - (z - 8) * 0.04, z], [0.7, hgt, 6.4], "fin", waves=2)
    m.pair("tail_end", [0.2, 11.7, 41], [9.4, 1, 11], "fin_flat", inflate=-0.3)                              # whale-tail paddle
    leg(m, "front", (3.4, 10.4, -5.6), (4.6, 6.4, -4), (4.6, 1.7, -5.8), 0, ((2.8, 3.6), (2, 2.4), (1.6, 1.8)), (3.2, 2.6), toe=(1.1, 3), claw=0.9, spread=32)
    leg(m, "back", (3.2, 10.6, 5.6), (4.6, 6.6, 3), (4.4, 3.6, 7.6), 0, ((3, 4.8), (2.2, 2.8), (1.6, 1.7)), (3.2, 2.6), toe=(1.1, 3), claw=0.9, spread=32)
    for b, z in (("front_right_foot", -9.8), ("front_left_foot", -9.8), ("back_right_foot", 2.4), ("back_left_foot", 2.4)):
        s = 1 if "right" in b else -1
        m.cube(b, [s * 4.6 - 2.5, 0.1, z - 0.6], [5, 0.7, 3.6], "webfoot")
    w = Wing(m, (3.6, 14.4, -5), (6, 6), (8, -8), [(26, 4), (25.5, 20), (24, 36), (21, 52), (17, 70)], (3.2, 7), bone=1.5, dip=0.07, claw=False, squash=0.34)
    tack(m, 15.8, 3.7, -1.2, 6.4, 8, seat=(4.4, 5.4), neck=("neck", 12.2, -13.4, 5.2, 5.4), muzzle=("head", 11, -35.6, 3.6, 3.4))
    P = dict(manner=dict(tempo=1.15, weight=0.7, chews=2, bite=9, lift=0.2, toss=30, gulp=0.2, sway=4, digs=4, wag=5, tilt=12, peer=4, lean=6), ear=(0, -30, 0),
             idle_len=5.0, breath=0.02, neck_amp=4, neck_axis=1, neck_lag=0.18, blink=5.4, gape=30,
             tail_amp=5, tail_growth=1.12, tail_lag=0.16, bob=0.3, waddle=0, neck_fly=[[24, 0, 0], [12, 0, 0], [-8, 0, 0]],
             flap_len=1.0, flap_up=52, flap_down=-38, glide_dihedral=8, sit_drop=7.6, tail_curl=[[0, 25, 0]] * 6, whip=1.5,
             sleep_neck=[[30, 40, 0], [16, 40, 0], [-12, 36, 0]], sleep_head=[-22, 10, 4], sleep_tail=[[0, 34, 0]] * 6,
             walk_yaw=5,                                                                 # slithers as it walks
             glances=((0.1, -3, 13, 6), (0.45, 0, -12, -5), (0.72, 3, 3, 0), (0.92, 0, 0, 0)), quick=0.7)

    class Paint(Base):
        p = dict(hide=(28, 104, 124), dark=(13, 58, 80), under=(44, 138, 146), belly=(200, 230, 216),
                 membrane=(34, 132, 150), membrane_edge=(136, 226, 214), wingbone=(16, 70, 90), fin=(40, 150, 160),
                 fin_edge=(150, 235, 220), fin_glow=(100, 255, 230), eye=(255, 214, 90), glow=(90, 255, 225),
                 horn=(200, 230, 220), claw=(30, 60, 70), mouth=(60, 30, 50))

        def style_webfoot(self, c, f, fx, fy, i, j, w, h):
            return shade(mix(self.p["fin"], self.p["fin_edge"], 1 - fy), self.noise(0.05))

        def pattern(self, c, f, fx, fy, i, j, w, h, col):
            # a row of bioluminescent spots along each flank, and darker wave bands above it
            t = self.level(c, f, fx, fy)
            if f in ("east", "west") and not c.data.get("limb") and c.data.get("yr"):
                if h >= 2 and 0.42 < t < 0.58 and i == w // 2:
                    return shade(self.p["glow"], 0.85), self.p["glow"]
                if t < 0.42 and (i + j) % 5 == 0:
                    return shade(col, 0.75), None
            return col, None

        def web_pattern(self, c, f, x, z, t, ed, i, j, col):
            if 1.2 < ed < 2.4 and (i + j) % 3 == 0:
                return col, self.p["glow"]                                          # lights along the rim, like a jellyfish
            return col

    return m, Paint, P, [w], necks, names


# ======================================================================== 4. RIMEBACK
def rimeback():
    m = start("rimeback", 15.5)
    loft(m, "body", [(-12, 16.2, 6, 7.6), (-8, 15.8, 9.4, 10), (-2, 15.6, 9.2, 9.2), (5, 15.8, 7.8, 8), (10.4, 16.2, 5.6, 6)])
    for k in range(5):                                                                                        # chest ruff
        a = (k - 2) * 24
        m.cube("body", [-2, 10.4, -13.2 + abs(k - 2) * 0.7], [4, 7.4, 3], "fur", pivot=[0, 17.5, -11], rot=[-10, 0, a])
        m.cube("body", [-1.7, 11.6, -14.8 + abs(k - 2) * 0.7], [3.4, 5.6, 2.4], "fur", pivot=[0, 17.5, -11], rot=[-16, 0, a * 0.8])
    for z, r, hgt in ((-9, 28, 5.4), (-5.6, 24, 4.4), (-2.4, 24, 3.6), (4.2, 20, 3), (7.4, 18, 2.4)):
        m.cube("body", [-0.6, 19.6, z], [1.2, hgt, 2], "crystal", pivot=[0, 19.6, z + 1], rot=[r, 0, 0])
    for z, hgt in ((-9.4, 4.4), (-5.4, 3.4)):
        m.pair("body", [2, 19, z], [1.1, hgt, 1.6], "crystal", pivot=[2.5, 19, z + 1], rot=[18, 0, -28])
    necks = ["neck", "neck2", "neck3"]
    tube(m, necks, "body", [-9.8, -15.6, -21, -25.6], [(6.2, 7.2), (5, 5.8), (4.4, 4.9), (4, 4.4)], 17, [[-46, 0, 0], [-16, 0, 0], [14, 0, 0]])
    for b, z, hgt in (("neck", -13, 4), ("neck", -15.6, 3.6), ("neck2", -18.4, 3.2), ("neck2", -21, 2.8), ("neck3", -23.8, 2.4)):
        m.cube(b, [-0.5, 19.2, z], [1, hgt, 1.7], "crystal", pivot=[0, 19.2, z + 1], rot=[26, 0, 0])
    m.cube("neck", [-2.4, 11.6, -15], [4.8, 3.4, 5], "fur")
    m.bone("head", "neck3", [0, 17, -25], [48, 0, 0])
    loft(m, "head", [(-37.4, 15.8, 2.8, 2.2), (-33.4, 16, 3.6, 3), (-30, 16.8, 5.6, 4.6), (-26, 17.2, 5.6, 5), (-24, 17.1, 4, 4)], step=2.6)
    m.pair("head", [1.3, 18.6, -30.4], [1.9, 0.9, 4], "plate", pivot=[2, 18.6, -29], rot=[-6, 0, -10])
    eyes(m, "head", (2.35, 16.7, -30.9), (1.5, 2.0, 2.5), ("d*|*dd", "ip|pii", "op|poi"), yaw=30, brow=(-14, 0.8, 0.3))
    ear(m, "head", [2.6, 18.6, -25.6], [([2.4, 18, -25.6], [0.8, 1.6, 4], "fur", [14, 34, 0])])                 # soft ears
    for o, sz, r, t in (([1.6, 19, -27.2], [1.2, 5.4, 1.2], [-34, 0, 20], (0, 0.35)), ([3.4, 23, -24.6], [1.1, 5.6, 1.1], [-14, 0, 26], (0.35, 0.65)),
                        ([5.8, 27.8, -23.4], [0.9, 5, 0.9], [18, 0, 8], (0.65, 1)), ([3.2, 22.6, -25.4], [0.8, 4, 0.8], [46, 0, 10], (0.5, 1)),
                        ([5.4, 27, -23.8], [0.8, 3.6, 0.8], [58, 0, 30], (0.6, 1)), ([5.2, 26.4, -23.6], [0.7, 3.2, 0.7], [-60, 0, 30], (0.6, 1))):
        m.pair("head", o, sz, "horn", pivot=[o[0] + sz[0] / 2, o[1], o[2] + 0.5], rot=r, t=t)                  # branching antlers
    m.pair("head", [0.8, 16.4, -37.7], [0.6, 0.6, 0.7], "nostril")
    m.bone("jaw", "head", [0, 15.4, -28])
    loft(m, "jaw", [(-36.8, 14.5, 2.4, 1), (-32, 14.6, 3.2, 1.4), (-27.4, 15, 4, 1.8)], step=3.2)
    m.cube("jaw", [-1.2, 10.8, -33.4], [2.4, 3.8, 2.4], "fur")                                             # an old one's beard
    m.cube("jaw", [-0.9, 11.6, -31], [1.8, 3, 2], "fur")
    names = ["tail1", "tail2", "tail3", "tail4", "tail_end"]
    tube(m, names, "body", [9.6, 16, 23, 30, 36, 40], [(5.6, 6), (4.7, 4.9), (3.7, 3.9), (2.9, 3), (2.2, 2.3), (1.6, 1.6)], 16)
    for b, z, hgt in (("tail1", 11, 2.8), ("tail1", 14, 2.4), ("tail2", 18, 2.2), ("tail3", 25, 1.8)):
        m.cube(b, [-0.5, 18.4 - (z - 11) * 0.08, z], [1, hgt, 1.6], "crystal", pivot=[0, 18, z + 1], rot=[24, 0, 0])
    for k, (L, a, wd) in enumerate(((11, 0, 3.4), (12, 16, 3.4), (11, 32, 3.2), (9, 48, 3))):                  # a feather fan for a rudder
        for s in ((1,) if a == 0 else (1, -1)):
            m.cube("tail_end", [0, 15.5 + 0.05 * k * s, 37 - wd / 2], [L, 1, wd], "feather", pivot=[0, 16, 37], rot=[0, -90 + a * s, 0], inflate=-0.4,
                   skip=("north", "south", "east", "west"), i=k)
    m.cube("tail_end", [-0.6, 16.6, 37], [1.2, 3.6, 1.6], "crystal", pivot=[0, 16.6, 38], rot=[34, 0, 0])
    leg(m, "front", (4, 14.2, -7), (4.5, 8.6, -5), (4.4, 2, -7), 0, ((3.4, 4.8), (2.4, 2.8), (1.8, 2)), (2.9, 2.8))
    leg(m, "back", (3.9, 15, 6.6), (4.8, 9.6, 2.6), (4.5, 5.4, 9), 0, ((3.8, 6.6), (2.7, 3.4), (1.7, 1.9)), (2.8, 2.8))
    for b, x, y, z in (("front_right_shin", 4.4, 2.6, -8.4), ("front_left_shin", -4.4, 2.6, -8.4), ("back_right_shin", 4.6, 5, 6.4), ("back_left_shin", -4.6, 5, 6.4)):
        m.cube(b, [x - 1.5, y, z], [3, 3.2, 3.2], "fur")                                                      # feathered heels
    w = Wing(m, (4.1, 19.4, -7.4), (11, 10), (14, -14), [(26, -2), (20, 22), (15, 46)], (3.8, 8), bone=2.0, web=False, claw=False, squash=0.4,
             drape=0.62, fold=dict(first=6, spread=7),
             feathers=feather_fan([("f1", 4, (27, 27), (2, 22), 5, 0), ("f2", 3, (25, 23), (30, 46), 5, 0), ("f3", 3, (21, 19), (54, 68), 5, 0),
                                   ("fore", 6, (18, 16), (74, 86), 4.4, 0), ("arm", 4, (15, 13), (88, 96), 4.6, 0),
                                   ("f1", 3, (13, 13), (8, 30), 4, 1), ("fore", 5, (9, 8), (72, 84), 4.4, 1), ("arm", 4, (8, 7), (84, 92), 4.4, 1)]))
    tack(m, 20, 4.6, -1, 7, 11, neck=("neck2", 17, -20, 5, 5.4), muzzle=("head", 15.6, -34.4, 4.2, 4))
    P = dict(manner=dict(tempo=1.4, weight=0.75, bite=7, snap=0.5, toss=12, sway=2, digs=4, rock=1.5, tail_up=4, wag=1.5, sneeze=0.85, tilt=9, bow_nod=12), ear=(6, -30, 0),
             idle_len=6.5, breath=0.015, neck_amp=1.5, tail_amp=2.5, tail_growth=1.2, blink=7.0, gape=28,
             bob=0.4, waddle=1, flap_len=1.2, flap_up=52, flap_down=-40, whip=1.3,
             glide_dihedral=8, glide_tip=11, glide_bend=-3, sit_drop=10.4, hover_len=0.75, neck_fly=[[34, 0, 0], [10, 0, 0], [-6, 0, 0]],
             sleep_neck=[[40, 36, 0], [16, 38, 0], [-12, 36, 0]], sleep_head=[-34, 8, 4], neck_sit=[[6, 0, 0], [4, 0, 0], [0, 0, 0]],
             # lifts its head and surveys the horizon, slowly
             breaths=2, glances=((0.08, -2, -13, 0), (0.4, -2, 12, 3), (0.78, 0, 0, 0)), quick=1.8,
             habit=lambda L: dict(neck=[(0, 0), (0.06 * L, 0), (0.2 * L, -9), (0.7 * L, -9), (0.88 * L, 0), (L, 0)]))

    class Paint(Base):
        p = dict(hide=(204, 220, 234), dark=(136, 164, 194), under=(182, 204, 226), belly=(240, 245, 251),
                 membrane=(206, 224, 240), membrane_edge=(250, 253, 255), wingbone=(140, 168, 196), feather_tip=(120, 156, 196),
                 horn=(214, 200, 172), horn_tip=(170, 222, 252), crystal=(170, 226, 255), crystal_glow=(150, 225, 255),
                 fur=(248, 250, 254), fur_tip=(196, 214, 232), plate=(150, 178, 206),
                 eye=(110, 215, 255), claw=(90, 110, 140), glow=(150, 225, 255), mouth=(110, 70, 100))

        def hide_color(self, c, f, fx, fy, i, j):
            col = super().hide_color(c, f, fx, fy, i, j)                              # pale hide: soften the scale pattern
            return mix(col, self.p["hide"] if f != "down" else self.p["belly"], 0.45)

        def pattern(self, c, f, fx, fy, i, j, w, h, col):
            if f != "down" and self.rng.random() < 0.03:
                return mix(col, (255, 255, 255), 0.7), None                           # frost sparkle
            return col, None

        def feather_pattern(self, c, f, ax, fy, i, j, w, h, col):
            if self.rng.random() < 0.01:
                return col, self.p["crystal_glow"]
            return col

    return m, Paint, P, [w], necks, names


# ======================================================================== 5. TWINSTORM
def twinstorm():
    m = start("twinstorm", 12)
    loft(m, "body", [(-10.4, 12.8, 9, 6.6), (-6, 12.2, 10, 8.4), (0, 12, 8.6, 7.8), (8, 12.4, 5.8, 5.8)])
    for k, z in enumerate((-8, -4.8, -1.6, 1.6, 4.8)):
        m.cube("body", [-0.5, 15.4 - 0.2 * k, z], [1, 3.8 - 0.3 * k, 1.8], "spine", pivot=[0, 15.4, z + 1], rot=[30 if k % 2 else -12, 0, 0])
        if k < 3:
            m.pair("body", [2.6, 14.6, z + 0.6], [0.8, 2.6, 1.4], "spine", pivot=[3, 14.6, z + 1], rot=[24, 0, -34])
    m.bone("neck", "body", [2.4, 13.4, -8.6], [-24, -26, 0])
    loft(m, "neck", [(-19.4, 13.4, 3.8, 4.2), (-14, 13.4, 4.4, 4.8), (-7.6, 13.4, 5.2, 5.6)], cx=2.4)
    for z in (-18, -15, -12):
        m.cube("neck", [1.9, 15.4, z], [1, 2.4, 1.5], "spine", pivot=[2.4, 15.4, z + 1], rot=[26, 0, 0])
    m.bone("head", "neck", [2.4, 13.4, -18.8], [27.9, 21, 9.9])                                                 # the necks part ways, but both of them look at you
    loft(m, "head", [(-30, 12.2, 2.8, 2.2), (-26.4, 12.5, 3.8, 3.2), (-23.4, 13.4, 5.6, 5), (-18.6, 13.6, 5.2, 5)], step=2.6, cx=2.4, quiet=True)
    m.cube("head", [1.9, 15.6, -24], [1, 3.6, 1.6], "spine", pivot=[2.4, 15.6, -23], rot=[-22, 0, 0])
    m.cube("head", [1.9, 15.6, -21.8], [1, 4.4, 1.6], "spine", pivot=[2.4, 15.6, -21], rot=[14, 0, 0])
    m.cube("head", [1.9, 15.4, -19.6], [1, 3, 1.6], "spine", pivot=[2.4, 15.4, -19], rot=[38, 0, 0])
    for x, s in ((4.4, 1), (0.4, -1)):
        m.cube("head", [x - 0.6, 14.6, -21], [1.2, 1.2, 4], "horn", pivot=[x, 15, -21], rot=[22, 18 * s, 0], along="z", t=(0, 0.5))
        m.cube("head", [x - 0.4 + 1.2 * s, 16.2, -17.6], [0.9, 0.9, 4], "horn", pivot=[x + 1.2 * s, 16.6, -17.6], rot=[46, 6 * s, 0], along="z", t=(0.5, 1))
    eyes(m, "head", (2.4, 13.5, -24.3), (1.6, 2.2, 2.5), ("i*|*id", "ip|pio", "op|pio"), yaw=28, brow=(16, 0.9, 0.25), cx=2.4)
    m.bone("jaw", "head", [2.4, 11.6, -21])
    loft(m, "jaw", [(-29.4, 10.7, 2.4, 1), (-25, 10.8, 3.4, 1.4), (-20.6, 11.2, 4, 1.8)], step=3, cx=2.4)
    for x in (1.2, 3):
        m.cube("head", [x, 10.4, -29.6], [0.6, 1.1, 0.6], "tooth")
        m.cube("jaw", [x + 0.1, 11.2, -27.6], [0.6, 1.1, 0.6], "tooth")
    for a, b, par in (("neck", "neck2", "body"), ("head", "head2", "neck2"), ("lids", "lids2", "head2"), ("brows", "brows2", "head2"), ("jaw", "jaw2", "head2")):
        m.mirror_bone(a, b, par)
        same_px(m, a, b)
    for c in m.by_name["head2"].cubes + m.by_name["brows2"].cubes:
        c.data["alt"] = True
        if c.style == "gaze":
            c.data["art"] = ("ii|iid", "o*|poi", "oo|ooi")                                                  # the other one is easily surprised
        elif c.style == "brow":
            c.rot = [c.rot[0], c.rot[1], -c.rot[2] * 0.7]
    names = ["tail1", "tail2", "tail3", "tail4", "tail_end"]
    tube(m, names, "body", [7.4, 13.4, 19.4, 25.4, 30.4, 33], [(5.8, 5.8), (4.6, 4.7), (3.5, 3.7), (2.6, 2.8), (2, 2.1), (1.6, 1.6)], 12.2)
    for b, z in (("tail1", 8.6), ("tail1", 11.4), ("tail2", 15), ("tail3", 21)):
        m.cube(b, [-0.5, 14.2 - (z - 8) * 0.08, z], [1, 2.6 - (z - 8) * 0.08, 1.6], "spine", pivot=[0, 14, z + 1], rot=[28, 0, 0])
    for o, sz, r in (([-0.6, 9.8, 31], [1.2, 6, 3], [38, 0, 0]), ([-0.6, 10.4, 34], [1.2, 5.4, 2.8], [-40, 0, 0]), ([-0.5, 10.4, 37], [1, 5, 2.4], [38, 0, 0]),
                     ([-0.4, 11.4, 40], [0.8, 3.4, 1.8], [-34, 0, 0])):
        m.cube("tail_end", o, sz, "crystal", pivot=[0, o[1] + sz[1] / 2, o[2] + 1], rot=r)                        # a lightning-bolt tail
    leg(m, "front", (4.2, 11.2, -6), (4.6, 6.8, -4), (4.5, 1.7, -6), 0, ((3, 4.2), (2.2, 2.6), (1.7, 1.9)), (2.7, 2.6), claw=2)
    leg(m, "back", (3.8, 11.6, 5), (4.9, 7.2, 1.8), (4.6, 4.2, 7.4), 0, ((4, 6.8), (2.9, 3.6), (1.8, 2)), (2.9, 2.9), claw=2)
    w = Wing(m, (4, 15.6, -6), (8.5, 16), (11, -22), [(24, -4), (25, 20), (20, 46), (15, 72)], (3.5, 7.2), dip=0.27)
    tack(m, 16, 4.6, -0.6, 6.4, 8, neck=("tail1", 12.2, 9, 5.6, 5.6), muzzle=None,
         garland=[("neck", 13.4, -13, 4.7, 5.1, 2.4), ("neck2", 13.4, -13, 4.7, 5.1, -2.4)])
    for b, x in (("head", 2.4), ("head2", -2.4)):
        m.cube(b, [x - 2.3, 9.6, -27.4], [4.6, 5, 1.1], "rope")

    P = dict(manner=dict(tempo=0.9, bite=17, snap=0.3, toss=10, sway=6, digs=6, wag=5, tilt=14, lean=4),
             idle_len=3.2, breath=0.025, neck_amp=4, neck_lag=0.37, tail_amp=6, tail_growth=1.25, two_heads=True, blink=3.4, gape=40,
             bob=0.6, waddle=3, flap_len=0.6, flap_up=60, flap_down=-42, glide_dihedral=6, sit_drop=7.4,
             neck_fly=[[14, 8, 0], [14, -8, 0]], sleep_neck=[[34, 16, 0], [38, 26, 0]], sleep_head=[-10, 6, 0], tail_curl=[[0, 22, 0]] * 5,
             # the heads never agree: one looks around while the other dozes, then they snap at each other, and both pretend it never happened
             glances=((0.05, -5, 16, 8), (0.3, 0, 3, 0), (0.52, 4, -23, 0), (0.6, 3, -9, 0), (0.74, 0, 6, 0), (0.92, 0, 0, 0)),
             glances2=((0.04, 8, -6, -9), (0.51, 1, 24, 0), (0.6, 4, 12, 0), (0.78, -8, -18, 6), (0.94, 0, 0, 0)), quick=0.22,
             habit=lambda L: dict(jaw=[(0, 0), (0.525 * L, 0), (0.545 * L, 28), (0.565 * L, 0), (L, 0)], roll=[(0, 0), (0.54 * L, 0), (0.56 * L, 2.5), (0.585 * L, -1.5), (0.62 * L, 0), (L, 0)],
                                  second=dict(jaw=[(0, 0), (0.54 * L, 0), (0.56 * L, 26), (0.585 * L, 0), (L, 0)])),
             fly_extra=lambda a, L: {"head2": {"rotation": wave(L, 6, 1)}, "head": {"rotation": wave(L, -5, 1, phase=0.3)}})

    class Paint(Base):
        p = dict(hide=(82, 74, 110), dark=(40, 36, 62), under=(104, 96, 136), belly=(172, 162, 194),
                 membrane=(68, 60, 98), membrane_edge=(140, 126, 190), wingbone=(38, 34, 56),
                 spine=(220, 200, 100), spine_tip=(255, 250, 200), spine_glow=(255, 230, 90),
                 horn=(60, 56, 80), horn_tip=(230, 220, 120), crystal=(255, 240, 120), crystal_glow=(255, 235, 90),
                 eye=(255, 230, 80), eye2=(120, 230, 255), glow=(255, 235, 90), claw=(200, 190, 120), mouth=(90, 40, 70))

        def style_gaze(self, c, f, fx, fy, i, j, w, h):
            saved = self.p
            if c.data.get("alt"):
                self.p = dict(self.p, eye=self.p["eye2"])
            out = super().style_gaze(c, f, fx, fy, i, j, w, h)
            self.p = saved
            return out

        def pattern(self, c, f, fx, fy, i, j, w, h, col):
            # one jagged seam of lightning runs the length of each flank, across every slice, and stops short of the eyes
            if f in ("east", "west") and c.data.get("yr") and not c.data.get("limb") and not c.data.get("quiet"):
                x, y, z = cube_pos(c, f, fx, fy)
                t = self.level(c, f, fx, fy)
                zig = 0.46 + 0.2 * (abs(((z * 0.16) % 1.0) * 2 - 1) * 2 - 1)
                if abs(t - zig) < 0.09:
                    return shade(self.p["glow"], 0.85), self.p["glow"]
            return col, None

        def web_pattern(self, c, f, x, z, t, ed, i, j, col):
            # tattered: torn holes and a ragged trailing edge
            n = (i // 2 * 73856093 ^ j // 2 * 19349663) % 97
            if (t > 0.45 and n < 4) or (ed < 2.2 and n % 3 == 0):
                return None
            return col

    return m, Paint, P, [w], ["neck", "neck2"], names


# ======================================================================== 6. THORNQUILL
def thornquill():
    m = start("thornquill", 10)
    loft(m, "body", [(-7.8, 10.4, 7, 7), (-4.6, 9.9, 10.6, 9.6), (1.6, 9.9, 11.4, 10.2), (6.4, 10, 8, 8)], cut=0.28)
    rng = random.Random(7)
    for r, z in enumerate((-6, -3.8, -1.6, 0.6, 2.8, 5)):
        n = 6 if r % 2 else 5
        for k in range(n):
            a = (k - (n - 1) / 2) * (27 if n == 6 else 30)
            ln = rng.choice((5, 6, 7)) + (1.4 if abs(a) < 30 else 0)
            x, y = 5.0 * math.sin(math.radians(a)), 10 + 4.7 * math.cos(math.radians(a))
            m.cube("body", [x - 0.5, y - 0.5, z], [0.9, 0.9, ln], "quill", pivot=[x, y, z], rot=[34 + rng.uniform(-7, 7), 0, a * 0.95])
    tube(m, ["neck"], "body", [-6.8, -9.8], [(6.4, 6.6), (6, 6.4)], 11)
    m.bone("head", "neck", [0, 11.2, -9.2])
    loft(m, "head", [(-21.6, 10, 3.6, 3), (-19.4, 10.4, 5.6, 4.6), (-17.6, 11.8, 9.6, 8), (-12, 12.2, 10.2, 9.2), (-8.8, 11.8, 6.6, 7)], step=2.6, cut=0.28)
    m.cube("head", [-1.1, 11.4, -22.1], [2.2, 1.2, 1], "dark")                                              # button nose
    eyes(m, "head", (4.35, 11.4, -18.5), (2.6, 3.3, 3.4), ("diii|iiidd", "ipp*|*ppid", "ippp|pppid", "opip|ppioo", "ooio|oiooo"), yaw=30)
    ear(m, "head", [3.6, 15.8, -12.8], [([2.6, 15.8, -13.4], [2.4, 3.4, 1.4], "ear", [-14, 0, 24])])
    for x, L, r in ((-0.45, 6, 36), (1.4, 5.4, 34), (-2.3, 5.4, 34)):
        m.cube("head", [x, 16.2, -14.6], [0.9, 0.9, L], "quill", pivot=[x + 0.45, 16.6, -14.6], rot=[r, 0, x * 8])
        m.cube("head", [x, 16, -11.6], [0.9, 0.9, L], "quill", pivot=[x + 0.45, 16.4, -11.6], rot=[r - 6, 0, x * 9])
    m.bone("jaw", "head", [0, 9, -16.4])
    loft(m, "jaw", [(-20.8, 8.4, 3.4, 1.3), (-15.8, 8.6, 5.6, 1.8)], step=2.6)
    m.cube("jaw", [-1.1, 9, -20], [2.2, 0.5, 4], "tongue")
    m.pair("head", [1.2, 7.9, -20.6], [0.7, 1.1, 0.7], "tooth")                                            # two tiny fangs
    names = ["tail1", "tail2", "tail_end"]
    tube(m, names, "body", [5.6, 10, 14.6, 17], [(6, 6), (4.4, 4.6), (3.2, 3.4), (3, 3)], 10)
    m.cube("tail1", [-0.45, 12.4, 6.6], [0.9, 0.9, 5], "quill", pivot=[0, 12.8, 6.6], rot=[32, 0, 0])
    m.pair("tail1", [1.2, 12, 6.8], [0.9, 0.9, 4.4], "quill", pivot=[1.6, 12.4, 6.8], rot=[30, 0, -30])
    m.cube("tail2", [-0.45, 11.6, 11], [0.9, 0.9, 4.4], "quill", pivot=[0, 12, 11], rot=[32, 0, 0])
    m.cube("tail_end", [-2.6, 7.4, 15.4], [5.2, 5.2, 5.2], "plate")
    for r in ([0, 0, 0], [42, 0, 0], [-42, 0, 0], [0, 52, 0], [0, -52, 0], [38, 46, 0], [38, -46, 0], [-38, 46, 0], [-38, -46, 0], [84, 0, 0], [-84, 0, 0], [0, 88, 0], [0, -88, 0]):
        m.cube("tail_end", [-0.45, 9.55, 19], [0.9, 0.9, 5.6], "quill", pivot=[0, 10, 18], rot=r)                # the quill-mace
    leg(m, "front", (4, 8.2, -4), (4.6, 5, -2.8), (4.5, 1.6, -4), 0, ((3, 3.8), (2.6, 2.8), (2.4, 2.4)), (3, 2.6), toe=(1.1, 1.2), claw=1)
    leg(m, "back", (4, 8.2, 3.6), (4.8, 5, 1.8), (4.6, 1.8, 3.8), 0, ((3.6, 5), (2.8, 3.2), (2.4, 2.4)), (3.2, 3), toe=(1.1, 1.2), claw=1)
    w = Wing(m, (4.6, 13.6, -3.4), (4, 8), (5, -14), [(12, 2), (12, 34), (9, 70)], (4.2, 4.6), bone=1.3, dip=0.12, claw=False, squash=0.5)
    tack(m, 15.2, 5.6, -0.4, 6, 4.8, seat=(4.6, 5), neck=("neck", 11, -9, 6.4, 6.8), muzzle=("head", 9.6, -20.4, 5.6, 5))
    P = dict(manner=dict(tempo=0.62, weight=0.8, crouch=0.4, nod=24, chews=4, bite=24, snap=0.3, toss=9, sway=7, gulp=0.12, digs=10, rock=4, tail_up=12, wag=10, sneeze=1.25, tilt=24, peer=3), ear=(-50, 0, 24),
             idle_len=1.8, breath=0.05, neck_amp=4, tail_amp=12, tail_growth=1.3, blink=2.9, gape=36,
             bob=1.3, waddle=4, flap_len=0.28, flap_up=66, flap_down=-46, glide_dihedral=10,
             sit_drop=4.4, hover_len=0.3, whip=0.6, lie_front=(-66, -10, 76), lie_back=(-60, 70, -12), reach=16,
             sleep_neck=[[16, 20, 0]], sleep_head=[12, 16, 10], roar_len=1.4,
             # can't keep still: looks at this, no, at that, and then wriggles all over
             breaths=5, glances=((0.03, 0, 18, 16), (0.13, 0, 18, -10), (0.24, -6, -15, 0), (0.36, 6, -4, 0), (0.62, 2, 17, -20), (0.76, 0, -8, 12), (0.92, 0, 0, 0)), quick=0.14, tail_beats=4,
             flicks=((0.4, 24), (0.8, -20)),
             habit=lambda L: dict(yaw=[(0, 0), (0.42 * L, 0), (0.45 * L, 3.5), (0.48 * L, -3.5), (0.51 * L, 3), (0.54 * L, -2), (0.57 * L, 0), (L, 0)],
                                  drop=[(0, 0), (0.38 * L, 0), (0.42 * L, 1.1), (0.54 * L, 1.1), (0.57 * L, -0.9), (0.61 * L, 0), (L, 0)]))

    class Paint(Base):
        p = dict(hide=(104, 158, 68), dark=(60, 98, 42), under=(128, 178, 84), belly=(232, 212, 156),
                 plate=(86, 120, 56), membrane=(130, 170, 80), membrane_edge=(210, 228, 128), wingbone=(60, 90, 40),
                 horn=(230, 214, 170), horn_tip=(120, 80, 50), claw=(80, 60, 40), eye=(255, 190, 60),
                 quill=(240, 228, 196), quill_band=(70, 56, 44), quill_tip=(180, 64, 52), glow=(255, 200, 80), mouth=(190, 80, 90))

        def style_ear(self, c, f, fx, fy, i, j, w, h):
            if f == "north" and 0 < i < w - 1 and j > 0:
                return shade(mix(self.p["mouth"], self.p["belly"], 0.6), self.noise(0.04))
            return shade(self.p["hide"], 0.9 * self.noise(0.05))

        def pattern(self, c, f, fx, fy, i, j, w, h, col):
            if f != "down" and self.rng.random() < 0.05:
                return mix(col, self.p["belly"], 0.5), None                          # freckles
            return col, None

    return m, Paint, P, [w], ["neck"], names


# ======================================================================== 7. DUNESKATE
def duneskate():
    m = start("duneskate", 7)
    loft(m, "body", [(-13, 6.9, 9, 3.6), (-9.5, 7, 15, 5.2), (-3, 7.2, 18, 6.6), (4, 7, 14, 5.6), (10, 6.9, 7, 4)], cut=0.34, step=2.8)
    for k, z in enumerate((-10, -6.6, -3.2, 0.2, 3.6, 7)):                                                    # a keel of wind-worn plates
        wd = (3, 4, 4.4, 4, 3.2, 2.4)[k]
        m.cube("body", [-wd / 2, 9.4 - abs(k - 2) * 0.35, z], [wd, 1.6, 4], "plate", pivot=[0, 9.4, z], rot=[-9, 0, 0])
    m.pair("body", [4.4, 9.2, -7], [2.6, 0.9, 8], "plate", pivot=[5, 9.4, -4], rot=[0, -10, -10])
    tube(m, ["neck"], "body", [-11.5, -14.5], [(10, 4.2), (10.6, 4)], 7)
    m.bone("head", "neck", [0, 7, -14])
    loft(m, "head", [(-21, 6.9, 7, 2.2), (-18.6, 7, 10.4, 3.2), (-15.6, 7.1, 11.6, 4), (-13, 7.1, 9.6, 4)], step=2, cut=0.3)
    m.bone("right_ear", "head", [4.7, 6.9, -18.2])                                                            # the two scoops either side of the mouth
    for o, sz, r in (([3.6, 5.8, -23.4], [2.2, 2.4, 5.6], [0, 10, 0]), ([3.8, 5.4, -26.4], [1.8, 1.9, 4], [22, 18, 0])):
        m.cube("right_ear", o, sz, "horn_fin", pivot=[o[0] + 1, o[1] + 1, o[2] + sz[2]], rot=r)
    m.mirror_bone("right_ear", "left_ear", "head")
    eyes(m, "head", (4.5, 8.0, -19.6), (1.9, 1.8, 2.7), ("d*|*idd", "ip|pioi", "oo|oiio"), yaw=30, brow=(8, 0.8, 0.35))
    m.pair("head", [1.2, 8.1, -20], [0.7, 0.6, 1.2], "nostril")
    m.bone("jaw", "head", [0, 5.8, -15])
    loft(m, "jaw", [(-20.6, 5.3, 6.4, 1), (-15, 5.4, 9, 1.4)], step=3)
    names = ["tail1", "tail2", "tail3", "tail4", "tail5", "tail6", "tail_end"]
    tube(m, names, "body", [9.4, 15, 21.6, 28.2, 34.8, 41.4, 48, 53], [(5.6, 3.6), (3.6, 3), (2.6, 2.4), (2, 1.9), (1.5, 1.5), (1.2, 1.2), (0.9, 0.9), (0.7, 0.7)], 7)
    m.cube("tail1", [-0.35, 8.4, 10.6], [0.7, 4.2, 5], "fin", waves=1, taper="back")
    m.cube("tail2", [-0.35, 8.2, 16.4], [0.7, 3, 4], "fin", waves=1, taper="back")
    m.cube("tail_end", [-0.5, 6.5, 51], [1, 1, 5], "horn", along="z")
    m.pair("tail_end", [0.2, 6.6, 50.6], [0.8, 0.8, 3.4], "horn", pivot=[0.4, 7, 50.6], rot=[0, -34, 0], along="z")
    leg(m, "front", (6.2, 6.2, -6), (8, 4.4, -5), (8.6, 1.6, -6.2), 0, ((3, 3.4), (2.3, 2.5), (1.9, 1.9)), (2.8, 2.4), claw=1.8, spread=26)
    leg(m, "back", (5, 6.2, 5.4), (6.8, 4.4, 4), (7.2, 1.6, 5.6), 0, ((3, 3.8), (2.3, 2.6), (1.9, 1.9)), (2.8, 2.4), claw=1.8, spread=26)
    w = Wing(m, (7.6, 8.2, -7), (11, -6), (12, 6), [(12, 20), (17, 52), (17, 82)], (5.4, 9), bone=1.8, dip=0.04, claw=False, squash=0.4, drape=0.8, drape2=0.6,
             fold=dict(arm=-14, fore=16, first=24, spread=11, flare=50, droop=9), membrane="skate")
    tack(m, 10.8, 6.6, -1, 6.4, 3.8, seat=(4.8, 5.4), neck=("neck", 7, -13.6, 11, 4.6), muzzle=("head", 6.6, -18.6, 10.8, 4.4))
    P = dict(manner=dict(tempo=0.9, weight=0.35, wing_up=42, wing_whole=True, crouch=0.3, nod=9, bow_nod=3, bite=8, toss=4, sway=3, gulp=0.08, ear_chew=1.0, digs=8, rock=1.2, tail_up=5, wag=5, sneeze=0.7, tilt=9, peer=2), ear=(0, 15, 0),
             idle_len=4.2, breath=0.03, neck_amp=1.5, neck_axis=1, tail_amp=7, tail_growth=1.12, tail_lag=0.1, blink=5, gape=24,
             bob=0.25, waddle=3, flap_len=1.05, flap_up=34, flap_down=-30, whip=2.2, glide_dihedral=2, glide_bend=2, glide_tip=5,
             sit_drop=3.6, lie_wings=9, lie_front=(-40, 10, 30), lie_back=(-30, 30, 0), dive_close=0.7, reach=10, flare_up=20,
             tail_curl=[[0, 20, 0]] * 7, sleep_neck=[[4, 6, 0]], sleep_head=[4, 0, 0], sleep_tail=[[0, 26, 0]] * 7, tuck_front=(50, 10, 40), tuck_back=(64, 10, 30),
             walk_yaw=6, unhurried=1.9,                                                   # nobody sees its feet under those wings
             glances=((0.14, 0, 11, 0), (0.42, -2, -10, 4), (0.8, 0, 0, 0)), quick=0.4,
             # flat out just under the sand: nothing to see but its eyes and the ridge of its back, breathing
             own_poses=lambda a: {"buried": (5.0, merge(
                 {"body": {"position": kf((0, [0, -11.3, 0]), (2.5, [0, -10.9, 0]), (5, [0, -11.3, 0])), "rotation": const([-12, 0, 0])}},
                 a.legs_pose((-40, 10, 30), (-30, 30, 0)), a.nod((0, [4, 0, 0]), (3.4, [4, 0, 0]), (3.8, [4, 14, 0]), (4.5, [4, -10, 0]), (5, [4, 0, 0])),
                 a.tail(5.0, 1.5, base=[[-1, 6, 0]] * 7), mirrored(merge(*[w.static(up=-6, bend=-2, curl=-3) for w in a.wings]))))})

    class Paint(Base):
        p = dict(hide=(206, 168, 108), dark=(150, 108, 66), under=(222, 192, 138), belly=(248, 236, 206), plate=(176, 128, 78),
                 horn=(96, 66, 48), horn_tip=(238, 220, 180), membrane=(196, 152, 94), membrane_edge=(238, 208, 150), wingbone=(150, 106, 64),
                 fin=(180, 128, 78), fin_edge=(240, 200, 130), eye=(90, 220, 220), claw=(92, 66, 48), glow=(90, 230, 225), mouth=(170, 80, 70))

        def style_horn_fin(self, c, f, fx, fy, i, j, w, h):
            t = fy if f in ("up", "down") else 0.5
            return shade(mix(self.p["dark"], self.p["hide"], t), self.noise(0.05))

        def dunes(self, x, z):
            """Wind ripples that run on across body and wings."""
            return math.sin(z * 0.9 + math.sin(x * 0.32) * 2.2 + abs(x) * 0.3)

        def pattern(self, c, f, fx, fy, i, j, w, h, col):
            if f == "up" and c.data.get("yr") and not c.data.get("limb"):
                x, y, z = cube_pos(c, f, fx, fy)
                if self.dunes(x, z) > 0.55:
                    col = mix(col, self.p["dark"], 0.35)
            return col, None

        def style_skate(self, c, f, fx, fy, i, j, w, h):
            out = self.style_web(c, f, fx, fy, i, j, w, h)
            if out is None:
                return None
            x, _, z = cube_pos(c, f, fx, fy)
            col = out
            if f == "down":
                return mix(self.p["belly"], col, 0.25)
            if self.dunes(x, z) > 0.45:
                col = mix(col, self.p["dark"], 0.3)
            # a ring of oasis blue on each wing: two false eyes for anything looking down from above
            if c.data.get("k") == 4:
                hx, hz = c.data["hub"]
                r = math.hypot(abs(x) - hx - 5, z - hz - 8)
                if r < 1.3:
                    return (24, 40, 48)
                if r < 2.9:
                    return self.p["glow"], shade(self.p["glow"], 0.8)
                if r < 3.8:
                    return shade(self.p["dark"], 0.8)
            return col

    return m, Paint, P, [w], ["neck"], names


# ======================================================================== 8. MIREHOOD
def mirehood():
    m = start("mirehood", 9)
    loft(m, "body", [(-10.6, 9.6, 8, 7), (-6, 9, 11.4, 8.4), (2, 8.8, 11, 8), (9.6, 9.2, 7.6, 6.2)], cut=0.26)
    for k, z in enumerate((-8, -4.6, -1.2, 2.2, 5.6)):                                                        # crocodile keels
        m.pair("body", [1.5, 12.4 - 0.2 * k, z], [1.5, 1.8, 2.6], "plate", pivot=[2.2, 12.4, z], rot=[-10, 0, -10])
        m.pair("body", [4.0, 11.4 - 0.2 * k, z + 0.8], [1.3, 1.4, 2.4], "plate", pivot=[4.6, 11.4, z], rot=[-10, 0, -30])
    # the garden that grew while it was waiting
    for x, z, wd, dp in ((-3.6, -6.4, 4, 5), (0.6, -1.6, 4.4, 5.4), (-4.4, 3, 4.6, 4.4)):
        m.cube("body", [x, 12.6, z], [wd, 1, dp], "moss")
    for x, z, hgt, cap in ((-2.6, -4.8, 2.4, 2.6), (-1, -5.6, 1.4, 1.8), (2.8, 0.4, 3, 3), (1.2, 2.2, 1.6, 2), (-3.2, 4.6, 2.2, 2.4)):
        m.cube("body", [x - 0.4, 13.4, z - 0.4], [0.8, hgt, 0.8], "stalk")
        m.cube("body", [x - cap / 2, 13.4 + hgt, z - cap / 2], [cap, 1.1, cap], "cap")
    for x, z, a in ((3.6, -3, 12), (4.2, -2, -8), (-4, 0.4, -10)):
        m.cube("body", [x, 12.8, z], [0.5, 6, 0.5], "reed", pivot=[x, 12.8, z], rot=[a, 0, -a])
    necks = ["neck", "neck2", "neck3"]
    tube(m, necks, "body", [-9.4, -15, -20.6, -25.6], [(6.8, 6.4), (5.2, 5), (4.6, 4.4), (4.6, 4.2)], 10, [[-54, 0, 0], [-22, 0, 0], [26, 0, 0]])
    for h, b, z in (("hood1", "neck", -12), ("hood2", "neck2", -17), ("hood3", "neck3", -22)):                     # the hood, which it can fold away
        m.bone(h, b, [0, 10, z])
    for b, z0, wd, sq in (("hood2", -20.4, 7.6, 0), ("hood3", -25.4, 6.6, 1)):
        m.pair(b, [1.6, 9.6, z0 - 0.4], [wd, 1, 6.4], "hood", inflate=-0.28, end=sq, skip=("north", "south", "east", "west"))
    m.pair("hood1", [2, 9.6, -15.2], [4.6, 1, 5.6], "hood", inflate=-0.28, end=2, skip=("north", "south", "east", "west"))
    m.bone("head", "neck3", [0, 10, -25], [52, 0, 0])
    loft(m, "head", [(-37.6, 9.5, 5.2, 2.2), (-33.4, 9.6, 5.8, 2.8), (-30, 10.3, 7.6, 4.2), (-26, 10.6, 7.6, 4.6), (-23.8, 10.4, 5.6, 4.2)], step=2.6)
    m.pair("head", [1.7, 11.8, -30.4], [2.6, 1.9, 3.4], "hide", yr=(8, 13.6))                                     # eyes on turrets, to see over the water
    eyes(m, "head", (3.95, 11.8, -31.1), (1.8, 1.9, 2.9), ("dd*|*ddd", "oip|pioi", "iip|piid"), yaw=30, brow=(6, 0.9, 0.5))
    m.pair("head", [1.2, 10.5, -37.4], [1, 1, 1.4], "hide")
    m.pair("head", [3.4, 8.8, -31], [0.6, 0.6, 7], "reed", pivot=[3.6, 9, -31], rot=[34, -30, 0])                  # barbels
    m.pair("head", [2.6, 8.6, -36], [0.5, 0.5, 5], "reed", pivot=[2.8, 8.8, -36], rot=[44, -22, 0])
    jaw_teeth(m, "head", (2.2, 2.4, 2.5, 2.7), 8.5, (-37.2, -35.4, -33.6, -31.8), 1.0, up=False)
    m.bone("jaw", "head", [0, 9, -27])
    loft(m, "jaw", [(-37, 7.8, 4.6, 1.2), (-31, 7.8, 5.6, 1.6), (-26.4, 8.4, 6, 2.2)], step=3.2)
    m.cube("jaw", [-2.3, 5.6, -33], [4.6, 2.6, 6], "lamp")                                                   # the glowing throat
    m.cube("jaw", [-1.7, 4.8, -32], [3.4, 1.4, 4], "lamp")
    m.cube("jaw", [-0.7, 8.6, -36], [1.4, 0.4, 7], "tongue")
    jaw_teeth(m, "jaw", (2, 2.2), 8.4, (-36.4, -34.4), 1.0)
    names = ["tail1", "tail2", "tail3", "tail4", "tail5", "tail_end"]
    tube(m, names, "body", [8.8, 15.4, 22, 28.6, 35, 41, 46], [(7.4, 6), (6.2, 5.4), (5, 4.7), (3.9, 4), (2.9, 3.2), (1.9, 2.4), (1, 1.6)], 9.2)
    for k, (b, z) in enumerate((("tail1", 9.6), ("tail1", 12.8), ("tail2", 16.2), ("tail2", 19.4), ("tail3", 23), ("tail3", 26), ("tail4", 30), ("tail5", 36))):
        m.pair(b, [0.8, 11.8 - k * 0.2, z], [1.1, 2 - 0.1 * k, 2.4], "plate", pivot=[1.3, 11.6, z], rot=[-14, 0, -14])
    m.cube("tail_end", [-0.35, 7, 38], [0.7, 5.6, 10], "fin", waves=2, taper="both")
    leg(m, "front", (5.4, 8.4, -6), (7.6, 5.6, -4.4), (8, 1.7, -6.2), 0, ((3.4, 4.4), (2.8, 3), (2.3, 2.4)), (3.4, 2.8), toe=(1.1, 2.8), claw=1.4, spread=30)
    leg(m, "back", (5, 8.4, 5.4), (7.6, 5.6, 3.2), (7.8, 2, 6), 0, ((3.6, 5.6), (3, 3.4), (2.3, 2.4)), (3.4, 3), toe=(1.1, 2.8), claw=1.4, spread=30)
    w = Wing(m, (5, 12.4, -5.4), (7, 12), (9, -14), [(20, 2), (21, 26), (18, 50), (13, 74)], (4.6, 7.6), bone=1.9, dip=0.12, squash=0.4)
    tack(m, 13.2, 5.8, -0.6, 6.6, 4.8, neck=("neck", 10, -14.4, 6, 5.8), muzzle=("head", 9.2, -34.6, 6.6, 4.4))
    P = dict(manner=dict(tempo=1.15, weight=1.0, chews=2, bite=26, snap=0.25, toss=24, gulp=0.2, sway=5, digs=4, rock=3, tilt=10, wag=4, doubt=0.1),
             idle_len=5.6, breath=0.025, neck_amp=4, neck_axis=1, neck_lag=0.14, tail_amp=6, tail_growth=1.12, tail_lag=0.14,
             blink=6.6, gape=36, bob=0.3, waddle=5, flap_len=0.85, flap_up=54, flap_down=-40, glide_dihedral=5, sit_drop=4.6,
             lie_front=(-50, -4, 54), lie_back=(-42, 50, -8), tail_curl=[[0, 24, 0]] * 6, neck_fly=[[44, 0, 0], [18, 0, 0], [-18, 0, 0]],
             neck_sit=[[10, 0, 0], [6, 0, 0], [-4, 0, 0]], sleep_neck=[[50, 20, 0], [20, 30, 0], [-22, 30, 0]], sleep_head=[-48, 6, 0], sleep_tail=[[0, 30, 0]] * 6,
             # sly: nothing for a long time, then its head comes round
             walk_yaw=6, unhurried=1.5, glances=((0.2, 3, 14, 8), (0.58, 4, -11, -6), (0.86, 0, 0, 0)), quick=1.5,
             own_poses=lambda a: {"hood_up": (2.4, {h: {"scale": kf((0, [1, 1, 1]), (1.2, [1.07, 1, 1]), (2.4, [1, 1, 1]))} for h in ("hood1", "hood2", "hood3")}),
                             "hood_down": (2.4, {h: {"scale": const([s, 1, 0.94])} for h, s in (("hood1", 0.5), ("hood2", 0.36), ("hood3", 0.4))})})

    class Paint(Base):
        p = dict(hide=(86, 98, 58), dark=(46, 56, 36), under=(112, 118, 72), belly=(196, 184, 128), plate=(66, 72, 44),
                 horn=(150, 140, 100), horn_tip=(220, 210, 160), membrane=(92, 92, 50), membrane_edge=(170, 146, 78), wingbone=(56, 58, 36),
                 fin=(92, 96, 54), fin_edge=(190, 160, 80), eye=(255, 196, 60), claw=(60, 54, 40), glow=(190, 255, 110), mouth=(120, 60, 80),
                 hood=(120, 66, 84), hood_edge=(226, 150, 90), moss=(98, 140, 54), cap=(196, 90, 70), reed=(150, 150, 80))

        def style_moss(self, c, f, fx, fy, i, j, w, h):
            return shade(self.p["moss"], (0.85 if (i * 3 + j * 5) % 4 == 0 else 1.05) * self.noise(0.1))

        def style_stalk(self, c, f, fx, fy, i, j, w, h):
            return shade((226, 214, 186), self.noise(0.05))

        def style_cap(self, c, f, fx, fy, i, j, w, h):
            if f == "down":
                return shade(self.p["glow"], 0.8), self.p["glow"]                        # light spills from under the caps
            if (i * 5 + j * 3) % 7 == 0:
                return (250, 240, 220)
            return shade(self.p["cap"], self.noise(0.07))

        def style_reed(self, c, f, fx, fy, i, j, w, h):
            return shade(self.p["reed"], self.noise(0.08))

        def style_lamp(self, c, f, fx, fy, i, j, w, h):
            g = self.p["glow"]
            k = 0.95 if (i + j) % 3 else 0.7
            return shade(g, k), shade(g, k)

        def style_hood(self, c, f, fx, fy, i, j, w, h):
            """Spread skin with ribs, and on the throat side a pattern that looks like a much larger face."""
            if f not in ("up", "down"):
                return None
            ax = 1 - fx if c.data.get("mirrored") else fx
            end = c.data["end"]
            reach = {0: 1.0, 1: 0.35 + 0.65 * fy ** 0.6, 2: 1.0 - 0.85 * fy}[end]
            if ax > reach:
                return None
            col = mix(self.p["hood"], self.p["hood_edge"], (ax / max(0.2, reach)) ** 2)
            if j % 3 == 0:
                col = shade(col, 0.72)
            if ax > reach - 0.16:
                col = self.p["hood_edge"]
            if f == "down" and end == 0:
                r = math.hypot((ax - 0.52) * 7, (fy - 0.45) * 6)
                if r < 1.0:
                    return (20, 18, 16)
                if r < 2.1:
                    return self.p["glow"], self.p["glow"]
            return shade(col, self.noise(0.05))

        def pattern(self, c, f, fx, fy, i, j, w, h, col):
            if self.rng.random() < 0.05 and f != "down":
                return mix(col, self.p["moss"], 0.6), None
            return col, None

        def web_pattern(self, c, f, x, z, t, ed, i, j, col):
            # like a leaf that has been in the water a while
            n = (i * 73856093 ^ j * 19349663) % 101
            if ed < 1.4 and n % 4 == 0:
                return None
            if n < 5:
                return mix(col, self.p["dark"], 0.5)
            return col

    return m, Paint, P, [w], necks, names


# ======================================================================== 9. LUMENMOTH
def lumenmoth():
    m = start("lumenmoth", 12)
    loft(m, "body", [(-7, 12.4, 6, 6), (-3.6, 12.2, 8.4, 8.4), (1.6, 12.2, 8, 8), (5.4, 12.2, 5.8, 6)], "fuzz", cut=0.28)
    for ring, (z, n, L, wd) in enumerate(((-7.6, 9, 5.4, 3), (-5.8, 8, 4.6, 3.2))):                                # a collar any baron would envy
        for k in range(n):
            a = 360 * k / n + ring * 20
            m.cube("body", [-wd / 2, 12.2 + 1.4, z], [wd, L, 2.2], "ruff", pivot=[0, 12.2, z], rot=[-22 + ring * 10, 0, a])
    tube(m, ["neck"], "body", [-6, -9.4], [(5, 5), (4.6, 4.6)], 13, [[-14, 0, 0]], style="fuzz")
    m.bone("head", "neck", [0, 13.4, -9], [14, 0, 0])
    loft(m, "head", [(-17.6, 12.8, 2.6, 2.4), (-15.4, 13.2, 4.6, 3.8), (-13.4, 14, 6.4, 5.4), (-9.6, 14.2, 5.8, 5.6)], "fuzz", step=2, cut=0.3)
    eyes(m, "head", (2.45, 13.0, -15.9), (2.0, 3.0, 3.1), ("epp|pppe", "ip*|*ppi", "ipp|pppi", "oip|ppio", "ooi|iioo"), yaw=32, brow=(-13, 0.8, 0.1))
    ear(m, "head", [1.6, 16.4, -10.6], [([1.2, 16.4, -12], [0.8, 10, 4], "antenna", [-26, 0, -26])])
    m.cube("head", [-1, 12.4, -17.9], [2, 0.9, 0.8], "dark")
    m.pair("head", [2, 15.8, -10.6], [1.6, 2.2, 1.4], "ruff", pivot=[2.6, 16, -10], rot=[10, 0, -30])
    m.bone("jaw", "head", [0, 12, -13])
    loft(m, "jaw", [(-17, 11.4, 2.2, 0.9), (-12.6, 11.6, 4, 1.4)], "fuzz", step=2.4)
    names = ["tail1", "tail2", "tail3", "tail4", "tail_end"]
    tube(m, names, "body", [4.6, 9, 13.4, 17.8, 22, 25], [(5.8, 6), (6.8, 6.8), (6.2, 6.2), (5, 5), (3.6, 3.6), (2.2, 2.2)], 12, [[4, 0, 0]] * 5, style="lantern", step=2.2, cut=0.28)
    m.pair("tail_end", [0.6, 11.6, 23], [2.4, 0.9, 12], "streamer", pivot=[1.6, 12, 23], rot=[0, -16, 0], inflate=-0.25, skip=("north", "south", "east", "west"))
    leg(m, "front", (3.4, 10.4, -4), (4.6, 6.8, -2.8), (4.4, 1.6, -4.6), 0, ((2.4, 2.8), (1.7, 1.9), (1.3, 1.4)), (2.2, 2), toe=(0.9, 1.6), claw=0.8, style="fuzz")
    leg(m, "back", (3.2, 10.4, 3), (4.8, 7.2, 1), (4.4, 3.8, 5), 0, ((2.6, 3.8), (1.9, 2.3), (1.3, 1.4)), (2.2, 2), toe=(0.9, 1.6), claw=0.8, style="fuzz")
    for b, x, y, z in (("front_right_shin", 4.5, 2.6, -5.4), ("front_left_shin", -4.5, 2.6, -5.4), ("back_right_shin", 4.6, 3.8, 3), ("back_left_shin", -4.6, 3.8, 3)):
        m.cube(b, [x - 1.4, y, z], [2.8, 3, 2.8], "ruff")
    kw = dict(bone=0.9, dip=0.05, claw=False, membrane="moth", squash=0.85, drape=1.0, drape2=1.0)
    fore = Wing(m, (3.2, 15.4, -3), (5, -16), (6, -18), [(21, -14), (22, 8), (18, 34)], (2.8, 1), fold=dict(arm=0, fore=0, first=-8, spread=15, lean=52, flare=16), **kw)
    hind = Wing(m, (3.2, 14.6, 0.6), (4, 28), (5, 34), [(15, 30), (20, 56), (14, 82)], (2.8, 5), prefix="right_hindwing",
                fold=dict(arm=6, fore=6, first=0, spread=15, lean=40, flare=10), **kw)
    tack(m, 16.2, 4.4, 0.2, 5.4, 8, seat=(4, 4.6), neck=("neck", 13, -9, 5, 5), muzzle=("head", 12.6, -16.4, 4.4, 3.8))
    P = dict(manner=dict(tempo=0.85, weight=0.45, crouch=0.5, chews=5, bite=6, snap=0.45, toss=4, sway=3, gulp=0.1, digs=6, rock=1.5, sneeze=0.75, tilt=22, peer=5, lean=8, doubt=0.12), ear=(-30, 0, 10),
             idle_len=3.6, breath=0.04, neck_amp=3, tail_amp=3, tail_growth=1.1, blink=3.2, gape=26,
             bob=0.6, waddle=2, flap_len=0.46, flap_up=64, flap_down=-34, whip=0.7, glide_dihedral=14, glide_bend=0, glide_tip=4,
             sit_drop=6.6, hover_len=0.34, reach=20, dive_close=0.5, tail_curl=[[6, 10, 0]] * 5, sleep_neck=[[24, 10, 0]], sleep_head=[14, 8, 6],
             sleep_tail=[[2, 18, 0]] * 5, flare_up=40,
             # shy: a look, and away again. Its feelers never stop
             glances=((0.08, 5, -12, 9), (0.24, 0, 4, 0), (0.48, 7, 13, 13), (0.7, -4, 0, 0), (0.9, 0, 0, 0)), quick=0.3,
             habit=lambda L: dict(ears=lambda t: 0.16 * math.sin(2 * math.pi * 5 * t / L), ear_flick=lambda t: 0.2 * math.sin(2 * math.pi * 7 * t / L)))

    class Paint(Base):
        p = dict(hide=(250, 230, 188), dark=(206, 160, 126), under=(255, 240, 210), belly=(255, 248, 230), plate=(200, 170, 146),
                 horn=(210, 190, 160), horn_tip=(255, 240, 210), membrane=(150, 196, 170), membrane_edge=(222, 244, 206), wingbone=(104, 92, 104),
                 fur=(255, 250, 238), fur_tip=(222, 200, 176), fin=(180, 220, 190), fin_edge=(250, 250, 220), eye=(255, 170, 90), claw=(120, 96, 90),
                 glow=(255, 226, 130), mouth=(200, 120, 130), band=(188, 108, 120), spot=(255, 206, 110), spot2=(76, 52, 92))

        def style_fuzz(self, c, f, fx, fy, i, j, w, h):
            t = self.level(c, f, fx, fy)
            col = mix(self.p["dark"], self.p["hide"], min(1, 0.45 + t * 1.6)) if not c.data.get("limb") else self.p["hide"]
            if f == "down":
                col = self.p["belly"]
            col = shade(col, (0.93 if (i + j) % 2 else 1.03) * self.noise(0.07))                  # short plush, no scales
            return mark(col, self.p.get("marks"), c, f, fx, fy, mix)

        def style_ruff(self, c, f, fx, fy, i, j, w, h):
            if f not in ("up", "down") and fy < 0.24 and (i + int(fx * 7)) % 2 == 0:
                return None
            return shade(mix(self.p["fur"], self.p["fur_tip"], min(1, fy * 1.2)), (0.92 if i % 2 else 1.04) * self.noise(0.04))

        def style_antenna(self, c, f, fx, fy, i, j, w, h):
            """A feather standing up: a bright stem with a comb of soft barbs."""
            if f not in ("east", "west"):
                return None
            mid = abs(fx - 0.5) * 2
            wid = math.sin(math.pi * min(1, 0.12 + fy * 0.8)) ** 0.7
            if mid > wid or (mid > 0.3 and j % 2 == 0):
                return None
            if fy < 0.12:
                return self.p["glow"], self.p["glow"]
            return shade(mix(self.p["fur_tip"], self.p["band"], 1 - fy), self.noise(0.05))

        def style_lantern(self, c, f, fx, fy, i, j, w, h):
            """The abdomen: plush rings, and between them the light comes through."""
            k = c.data.get("slice", 0) + c.data.get("seg", 0)
            t = self.level(c, f, fx, fy)
            if c.data.get("core") and (c.data["slice"] % 2 == 1 or t > 0.72):
                g = self.p["glow"]
                a = 0.75 + 0.25 * t
                return shade(g, a), shade(g, a)
            return self.style_fuzz(c, f, fx, fy, i, j, w, h)

        def style_streamer(self, c, f, fx, fy, i, j, w, h):
            if fy > 0.7 and abs(fx - 0.5) * 2 > 1.7 * (1.6 - fy) - 0.4:
                return None
            col = mix(self.p["membrane"], self.p["glow"], fy)
            return (col, self.p["glow"]) if fy > 0.86 else shade(col, self.noise(0.05))

        def style_moth(self, c, f, fx, fy, i, j, w, h):
            """Powdered scales in bands, a dark margin, and an eye that watches whatever is watching it."""
            if f not in ("up", "down"):
                return None
            x, _, z = cube_pos(c, f, fx, fy)
            x = -x if c.data.get("mirrored") else x
            if not inside(c.data["poly"], x, z):
                return None
            (hx, hz), R = c.data["hub"], c.data["reach"]
            r, ed = math.hypot(x - hx, z - hz), edge_distance(c.data["edge"], x, z)
            t = min(1, r / R)
            p = self.p
            col = mix(p["membrane"], p["membrane_edge"], t)
            wob = math.sin(math.atan2(z - hz, x - hx) * 14) * 0.02
            if ed < 1.2:
                col = p["spot2"]
            elif ed < 2.4:
                col = p["band"]
            elif 0.42 < t + wob < 0.48:
                col = mix(p["band"], col, 0.3)
            if c.data.get("k") == 0:
                poly = c.data["edge"]
                mx, mz = poly[len(poly) // 2]
                d = math.hypot(x - (hx + (mx - hx) * 0.66), z - (hz + (mz - hz) * 0.66))
                s = R / 24
                if d < 1.0 * s:
                    return (255, 255, 255), (255, 255, 255)
                if d < 2.0 * s:
                    return p["spot2"]
                if d < 3.1 * s:
                    return p["spot"], shade(p["spot"], 0.9)
                if d < 3.9 * s:
                    return p["spot2"]
            return shade(col, self.noise(0.06) * (0.96 if f == "down" else 1.0))

    return m, Paint, P, [fore, hind], ["neck"], names


from dragonkit import edge_distance, inside  # noqa: E402  (used by the moth's wings)

SPECIES = [nightglide, cinderhorn, tidewyrm, rimeback, twinstorm, thornquill, duneskate, mirehood, lumenmoth]


def build(fn):
    m, PaintCls, P, wings, necks, tails = fn()
    used = m.layout()
    write_json(os.path.join(ROOT, "geckolib", "models", "entity", f"dragon_{m.sid}.geo.json"), m.geo_json())
    with open(os.path.join(ROOT, "geckolib", "animations", "entity", f"dragon_{m.sid}.animation.json"), "w") as out:
        json.dump(Anim(m, wings, necks, tails, P).build(), out, separators=(",", ":"))                          # half a megabyte each: no room for spaces
    folder = os.path.join(ROOT, "textures", "entity")
    # coat 0 keeps the plain name; the others are dragon_<species>_<coat>.png
    skin = None
    for n, (coat, changes) in enumerate(COATS[m.sid]):
        painter = PaintCls(m, seed=sum(map(ord, m.sid)))
        painter.p = dict(PaintCls.p, **changes)
        if hasattr(PaintCls, "cracks"):
            painter.cracks = {}
        painter.paint()
        skin = skin or painter.px
        painter.write(folder, f"dragon_{m.sid}" + (f"_{coat}" if n else ""))
        if n == 0:
            for name, styles in (("tack", ("leather",)), ("cloth", ("cloth",)), ("bags", ("bag",)), ("ropes", ("rope",)), ("garland", ("flower",))):
                painter.overlay(folder, f"dragon_{m.sid}_{name}", styles)
    starlight(m, skin)
    marks.write(m, folder)
    cubes = sum(len(b.cubes) for b in m.bones)
    return f"{m.sid}: {len(m.bones)} bones, {cubes} cubes, {len(COATS[m.sid])} coats, texture rows {used}/{m.tex}"


def starlight(m, skin):
    """dragon_<species>_stars.png: the constellations that light up on a dragon that has eaten a fallen star."""
    n = m.tex
    px = [[(0, 0, 0, 0)] * n for _ in range(n)]
    rng = random.Random(m.sid + "stars")
    wings = ("web", "skate", "moth", "feather")
    for b in m.bones:
        for c in b.cubes:
            if c.style not in wings + ("hide", "fuzz", "rock", "plate", "lantern"):
                continue
            for f, (u, v, w, h) in c.uv.items():
                if f == "down" or w * h < 9:
                    continue
                # a few stars per face, each joined to the next by a faint thread
                k = max(1, w * h // 34)
                pts = [(rng.randrange(w), rng.randrange(h)) for _ in range(k)]
                for (x0, y0), (x1, y1) in zip(pts, pts[1:]):
                    steps = max(abs(x1 - x0), abs(y1 - y0))
                    if 2 < steps < 9:
                        for q in range(1, steps):
                            px[v + round(y0 + (y1 - y0) * q / steps)][u + round(x0 + (x1 - x0) * q / steps)] = (150, 176, 240, 70)
                for x, y in pts:
                    big = rng.random() < 0.3
                    px[v + y][u + x] = (255, 250, 226, 255) if big else (206, 222, 255, 220)
    # wings are cut out of the skin: don't put stars where there is no wing
    for y in range(n):
        for x in range(n):
            if skin[y][x][3] == 0:
                px[y][x] = (0, 0, 0, 0)
    write_png(os.path.join(ROOT, "textures", "entity", f"dragon_{m.sid}_stars.png"), px, n, n)


if __name__ == "__main__":
    from concurrent.futures import ProcessPoolExecutor
    todo = [fn for fn in SPECIES if len(sys.argv) < 2 or fn.__name__ in sys.argv[1:]]
    with ProcessPoolExecutor(max_workers=5) as pool:
        for line in pool.map(build, todo):
            print(line)

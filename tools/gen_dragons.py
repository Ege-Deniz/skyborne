"""
Generates the six dragon species: a GeckoLib model, skin, glowmask and animation set for each.

    python3 -I tools/gen_dragons.py
    python3 tools/preview_dragons.py --out <folder>     # look at them

Every species has its own body plan and its own way of moving, to match its personality:

    Nightglide   sleek, curious night hunter: big bat wings, ear fins, twin tail fins, a glowing plasma line
    Cinderhorn   grumpy walking boulder: rock plates with lava cracks, huge horns, tusks, a club tail, stubby wings
    Tidewyrm     graceful sea serpent: long neck and tail, sail fins, glowing spots, a paddle tail
    Rimeback     calm old glider: the widest feathered wings, antlers, an ice-crystal mane
    Twinstorm    two heads that never agree: jagged crests, tattered wings, lightning stripes, a bolt tail
    Thornquill   small, bouncy and prickly: a big head, big eyes, a back of quills, a quill-mace tail

Bone names the animations rely on: root, body, neck*, head, jaw, tail1..tailN, tail_end, *_leg, *_wing, *_wing_tip.
"""
import math, os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from dragonkit import (Model, Painter, kf, const, wave, loop, merge, mix, shade, clamp, write_json, write_png)
from coats import COATS, mark

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets", "skyborne")


# ======================================================================== shared body parts
def leg(m, name, side, hip, parts):
    """parts: list of (origin, size, style) for the right side; mirrored if side == 'left'."""
    s = 1 if side == "right" else -1
    m.bone(name, "body", [hip[0] * s, hip[1], hip[2]])
    for o, sz, st in parts:
        if s == 1:
            m.cube(name, o, sz, st)
        else:
            m.cube(name, [-(o[0] + sz[0]), o[1], o[2]], sz, st, mirrored=True)


def legs(m, front_hip, front_parts, back_hip, back_parts):
    for side in ("right", "left"):
        leg(m, f"front_{side}_leg", side, front_hip, front_parts)
        leg(m, f"back_{side}_leg", side, back_hip, back_parts)


def wings(m, shoulder, L1, D1, L2, D2, tip_sweep=-12, claw=True, extra=None):
    """Spread-at-rest wings (the animations fold them). shoulder = (x, y, z) of the right shoulder."""
    sx, sy, sz = shoulder
    m.bone("right_wing", "body", [sx, sy, sz])
    m.cube("right_wing", [sx, sy - 1, sz - 1], [L1, 2, 2], "wingbone")
    m.cube("right_wing", [sx, sy - 0.5, sz], [L1, 1, D1], "membrane", part="inner")
    m.bone("right_wing_tip", "right_wing", [sx + L1, sy, sz], [0, tip_sweep, 0])
    m.cube("right_wing_tip", [sx + L1, sy - 1, sz - 1], [L2, 2, 2], "wingbone")
    m.cube("right_wing_tip", [sx + L1, sy - 0.5, sz], [L2, 1, D2], "membrane", part="outer")
    if claw:
        m.cube("right_wing_tip", [sx + L1 - 1, sy + 1, sz - 2], [1, 2, 1], "claw")
    if extra:
        extra(m)
    m.mirror_bone("right_wing", "left_wing", "body")
    m.mirror_bone("right_wing_tip", "left_wing_tip", "left_wing")


def chain(m, names, parent, segs):
    """segs: list of (pivot, [(origin, size, style, kwargs)][, rest_rotation]). Each bone is the child of the previous."""
    prev = parent
    for name, seg in zip(names, segs):
        pivot, cubes = seg[0], seg[1]
        m.bone(name, prev, pivot, seg[2] if len(seg) > 2 else None)
        for c in cubes:
            o, sz, st = c[:3]
            kw = c[3] if len(c) > 3 else {}
            m.cube(name, o, sz, st, **kw)
        prev = name
    return prev


# ======================================================================== painting
class Base(Painter):
    """Shared styles. A species sets self.p (palette) and can override pattern()/any style."""
    p = {}

    def hide_color(self, c, f, fx, fy, i, j):
        p = self.p
        if f == "up":
            col = p["dark"]
        elif f == "down":
            col = p["belly"]
        else:
            col = mix(p["dark"], p["hide"], min(1.0, fy * 2.2))       # darker along the top of each side
            col = mix(col, p.get("under", p["hide"]), max(0.0, (fy - 0.65) * 2.0))
        return shade(col, self.scales(i, j) * self.noise(0.07))

    def pattern(self, c, f, fx, fy, i, j, w, h, col):
        return col, None

    def style_hide(self, c, f, fx, fy, i, j, w, h):
        col = mark(self.hide_color(c, f, fx, fy, i, j), self.p.get("marks"), c, f, fx, fy, mix)
        return self.pattern(c, f, fx, fy, i, j, w, h, col)

    def style_belly(self, c, f, fx, fy, i, j, w, h):
        k = 0.86 if (j % 3 == 0 and f not in ("up", "down")) or (f in ("up", "down") and j % 3 == 0) else 1.0
        return shade(self.p["belly"], k * self.noise(0.05))

    def style_plate(self, c, f, fx, fy, i, j, w, h):
        edge = i == 0 or j == 0 or i == w - 1 or j == h - 1
        col = shade(self.p.get("plate", self.p["dark"]), (1.18 if edge else 1.0) * self.noise(0.06))
        col = mark(col, self.p.get("marks"), c, f, fx, fy, lambda a, b, t: mix(a, shade(b, 0.9), t * 0.8))
        return self.pattern(c, f, fx, fy, i, j, w, h, col)

    def style_horn(self, c, f, fx, fy, i, j, w, h):
        t = fx if c.data.get("along") == "x" else (1 - fy if f not in ("up", "down") else fy)
        return shade(mix(self.p["horn"], self.p.get("horn_tip", (240, 236, 220)), t * 0.9), self.noise(0.05))

    def style_spine(self, c, f, fx, fy, i, j, w, h):
        col = mix(self.p.get("spine", self.p["horn"]), self.p.get("spine_tip", self.p.get("horn_tip", (240, 236, 220))),
                  1 - fy if f not in ("up", "down") else 1.0)
        g = self.p.get("spine_glow")
        if g and (f == "up" or fy < 0.4):
            return col, g
        return shade(col, self.noise(0.05))

    def style_claw(self, c, f, fx, fy, i, j, w, h):
        return shade(self.p.get("claw", (60, 56, 52)), self.noise(0.08))

    def style_tooth(self, c, f, fx, fy, i, j, w, h):
        return shade((232, 226, 208), self.noise(0.04))

    def style_mouth(self, c, f, fx, fy, i, j, w, h):
        return shade(self.p.get("mouth", (120, 40, 50)), self.noise(0.05))

    def style_wingbone(self, c, f, fx, fy, i, j, w, h):
        return shade(self.p.get("wingbone", self.p["dark"]), (1.1 if f == "up" else 0.95) * self.noise(0.06))

    def style_eye(self, c, f, fx, fy, i, j, w, h):
        """Side-facing eye: iris with a slit pupil on the east/west faces. Glows."""
        if f in ("east", "west", c.data.get("face", "east")):
            iris = self.p["eye"]
            if abs(fx - 0.5) < 0.2 and self.p.get("pupil", True):
                return (16, 14, 18), (30, 26, 30)
            return shade(iris, 1.15 - 0.3 * fy), iris
        return shade(self.p["dark"], 0.8)

    def style_dark(self, c, f, fx, fy, i, j, w, h):
        return shade(self.p["dark"], 0.7 * self.noise(0.05))

    def style_glowline(self, c, f, fx, fy, i, j, w, h):
        g = self.p["glow"]
        return shade(g, 0.9), g

    def membrane_edge(self, c, fx):
        """How far back (0..1 of the cube's depth) the membrane reaches at fx (0 = shoulder side, 1 = wing end)."""
        fingers = c.data.get("fingers", 3)
        scallop = abs(math.sin(math.pi * fx * fingers)) ** 0.7
        if c.data.get("part") == "outer":
            return max(0.0, (1 - fx) ** 0.9) * (1 - 0.18 * scallop) + 0.02
        return 1 - 0.16 * scallop

    def style_membrane(self, c, f, fx, fy, i, j, w, h):
        if f not in ("up", "down"):
            return (0, 0, 0, 0)
        ax = 1 - fx if c.data.get("mirrored") else fx
        if fy > self.membrane_edge(c, ax):
            return (0, 0, 0, 0)
        p = self.p
        col = mix(p["membrane"], p.get("membrane_edge", p["membrane"]), fy)
        # bones running through the membrane like fingers
        fingers = c.data.get("fingers", 3)
        rib = abs(((ax * fingers) % 1.0) - 0.0) < 0.06 or abs(((ax * fingers) % 1.0) - 1.0) < 0.06
        if rib and fy > 0.08:
            col = shade(p.get("wingbone", p["dark"]), 1.0)
        if f == "down":
            col = shade(col, 1.12)
        return self.membrane_pattern(c, f, ax, fy, i, j, w, h, shade(col, self.noise(0.04)))

    def membrane_pattern(self, c, f, fx, fy, i, j, w, h, col):
        return col

    def style_fin(self, c, f, fx, fy, i, j, w, h):
        """Upright fin (crest, sail): solid on the side faces, cut into a wave along the top."""
        if f in ("east", "west"):
            top = 0.15 + 0.25 * abs(math.sin(math.pi * fx * c.data.get("waves", 2)))
            if fy < top:
                return (0, 0, 0, 0)
            col = mix(self.p.get("fin", self.p["membrane"]), self.p.get("fin_edge", self.p["belly"]), 1 - fy)
            g = self.p.get("fin_glow")
            if g and abs(((fx * 6) % 1) - 0.5) < 0.12 and fy > 0.4:
                return col, g
            return shade(col, self.noise(0.05))
        if f == "north":
            return (0, 0, 0, 0)
        return (0, 0, 0, 0) if f in ("up", "south") else shade(self.p.get("fin", self.p["membrane"]), 0.9)


    def style_fin_flat(self, c, f, fx, fy, i, j, w, h):
        """A flat tail fin seen from above: a swept triangle that glows at its trailing tip."""
        if f not in ("up", "down"):
            return (0, 0, 0, 0)
        ax = 1 - fx if c.data.get("mirrored") else fx
        if fy > 1 - 0.8 * ax ** 1.5 or (ax > 0.7 and fy < 0.2):
            return (0, 0, 0, 0)
        col = mix(self.p.get("fin", self.p["membrane"]), self.p.get("fin_edge", self.p["belly"]), ax)
        if ax > 0.85 and self.p.get("fin_glow"):
            return col, self.p["fin_glow"]
        return col

    def style_crystal(self, c, f, fx, fy, i, j, w, h):
        """Ice, quartz or lightning: pale and see-through-looking, glowing along its edges and tip."""
        base = self.p.get("crystal", (180, 230, 255))
        col = mix(base, (255, 255, 255), (1 - fy) * 0.6 if f not in ("up", "down") else 0.5)
        edge = i == 0 or i == w - 1 or j == 0
        g = self.p.get("crystal_glow")
        if g and (edge or (i + j) % 3 == 0):
            return shade(col, 1.05), g
        return shade(col, self.noise(0.05))

    def style_quill(self, c, f, fx, fy, i, j, w, h):
        """A quill: cream shaft, dark banded middle, red-brown point (the point is the cube's back end, +z)."""
        t = (j + 0.5) / h if f in ("up", "down") else ((i + 0.5) / w if f == "east" else 1 - (i + 0.5) / w)
        if f in ("north", "south"):
            t = 0.0 if f == "north" else 1.0
        p = self.p
        col = p["quill"] if t < 0.55 else (p["quill_band"] if t < 0.72 else p["quill_tip"])
        return shade(col, self.noise(0.05))


# ======================================================================== animations
class Anim:
    """Builds the seven animations for one species from its bone lists and personality numbers."""

    def __init__(self, m, necks, tails, P):
        self.m, self.necks, self.tails, self.P = m, necks, tails, P
        self.legs = [b.name for b in m.bones if b.name.endswith("_leg")]

    def has(self, b):
        return b in self.m.by_name

    # ---- pieces
    def folded_wings(self, breathe_len=None):
        """Wing swung back along the flank, membrane squashed, tip flipped back over it (found with preview_dragons)."""
        P = self.P
        fx, fy, fz, tipz = P.get("fold", (-80, 60, 0, 160))
        sq = [1, 1, P.get("fold_squash", 0.55)]
        d = {"right_wing": {"rotation": const([fx, -fy, -fz]), "scale": const(sq)},
             "left_wing": {"rotation": const([fx, fy, fz]), "scale": const(sq)},
             "right_wing_tip": {"rotation": const([0, 0, tipz])},
             "left_wing_tip": {"rotation": const([0, 0, -tipz])}}
        if breathe_len:
            d["right_wing"]["rotation"] = wave(breathe_len, 2, 2, base=[fx, -fy, -fz])
            d["left_wing"]["rotation"] = wave(breathe_len, -2, 2, base=[fx, fy, fz])
        return d

    def tail(self, length, amp, axis=1, growth=None, lag=None, base=None):
        growth = self.P.get("tail_growth", 1.25) if growth is None else growth
        lag = self.P.get("tail_lag", 0.12) if lag is None else lag
        d = {}
        for k, t in enumerate(self.tails):
            b = list(base[k]) if base else [0, 0, 0]
            d[t] = {"rotation": wave(length, amp * growth ** k, axis, phase=lag * (k + 1), base=b)}
        return d

    def neck(self, length, amp, axis=None, lag=None, base=None):
        axis = self.P.get("neck_axis", 0) if axis is None else axis
        lag = self.P.get("neck_lag", 0.1) if lag is None else lag
        d = {}
        for k, n in enumerate(self.necks):
            b = list(base[k]) if base else [0, 0, 0]
            d[n] = {"rotation": wave(length, amp, axis, phase=lag * k, base=b)}
        return d

    def leg_pose(self, rot):
        return {l: {"rotation": const(rot)} for l in self.legs}

    def wing_flap(self, length, up, down, tip_lag=0.1, dihedral=0, sweep=0):
        """Right wing z = -angle (up), left wing z = +angle. 'up'/'down' are degrees above/below level."""
        pts_r, pts_l, tip_r, tip_l = [], [], [], []
        n = 10
        for i in range(n + 1):
            t = length * i / n
            ph = i / n
            # fast downstroke (first 40%), slower recovery
            s = math.cos(math.pi * ph / 0.4) if ph < 0.4 else -math.cos(math.pi * (ph - 0.4) / 0.6)
            ang = dihedral + (down + (up - down) * (s + 1) / 2)
            pts_r.append((t, [0, -sweep, -ang]))
            pts_l.append((t, [0, sweep, ang]))
            ph2 = (ph - tip_lag) % 1
            s2 = math.cos(math.pi * ph2 / 0.4) if ph2 < 0.4 else -math.cos(math.pi * (ph2 - 0.4) / 0.6)
            tip = 0.45 * (up - down) * (s2 - s) * 0.5 + (8 if s < 0 else -4)
            tip_r.append((t, [0, 0, -tip]))
            tip_l.append((t, [0, 0, tip]))
        return {"right_wing": {"rotation": kf(*pts_r, easing="linear")},
                "left_wing": {"rotation": kf(*pts_l, easing="linear")},
                "right_wing_tip": {"rotation": kf(*tip_r, easing="linear")},
                "left_wing_tip": {"rotation": kf(*tip_l, easing="linear")}}

    def wings_static(self, up, tip_up=0, sweep=0, tip_sweep=0, ripple=0, length=1.0):
        r = wave(length, ripple, 2, base=[0, -sweep, -up]) if ripple else const([0, -sweep, -up])
        l = wave(length, -ripple, 2, base=[0, sweep, up]) if ripple else const([0, sweep, up])
        return {"right_wing": {"rotation": r}, "left_wing": {"rotation": l},
                "right_wing_tip": {"rotation": const([0, -tip_sweep, -tip_up])},
                "left_wing_tip": {"rotation": const([0, tip_sweep, tip_up])}}

    # ---- the seven animations
    def build(self):
        P = self.P
        il = P.get("idle_len", 4.0)
        idle = merge(
            {"body": {"scale": kf((0, [1, 1, 1]), (il / 2, [1 + P.get("breath", 0.02), 1 + P.get("breath", 0.02) * 1.4, 1]), (il, [1, 1, 1]))}},
            self.neck(il, P.get("neck_amp", 3), base=P.get("neck_rest")),
            {"head": {"rotation": kf((0, [0, 0, 0]), (il * 0.25, [0, P.get("look", 8), P.get("tilt", 0)]),
                                     (il * 0.5, [-3, 0, 0]), (il * 0.75, [0, -P.get("look", 8), -P.get("tilt", 0)]), (il, [0, 0, 0]))},
             "jaw": {"rotation": kf((0, [0, 0, 0]), (il * 0.82, [0, 0, 0]), (il * 0.88, [P.get("yawn", -10), 0, 0]), (il * 0.95, [0, 0, 0]), (il, [0, 0, 0]))}},
            self.tail(il, P.get("tail_amp", 4), base=P.get("tail_rest")),
            self.folded_wings(il),
            P.get("idle_extra", lambda a, L: {})(self, il),
        )
        wl = P.get("walk_len", 1.0)
        sw = P.get("stride", 25)
        walk = merge(
            {"body": {"position": kf((0, [0, 0, 0]), (wl / 4, [0, P.get("bob", 0.6), 0]), (wl / 2, [0, 0, 0]), (wl * 3 / 4, [0, P.get("bob", 0.6), 0]), (wl, [0, 0, 0])),
                      "rotation": wave(wl, P.get("waddle", 2), 2)}},
            self.neck(wl / 2, 2, base=P.get("neck_rest")),
            self.tail(wl, P.get("tail_amp", 4) * 1.6, base=P.get("tail_rest")),
            self.folded_wings(),
            {l: {"rotation": wave(wl, sw, 0, phase=0.5 if ("front_left" in l or "back_right" in l) else 0.0)} for l in self.legs},
            P.get("walk_extra", lambda a, L: {})(self, wl),
        )
        lie = [-80, 0, 0]           # forelegs stretched out in front, sphinx-style
        sit = merge(
            {"body": {"position": const([0, -P.get("sit_drop", 7), 0]),
                      "scale": kf((0, [1, 1, 1]), (2, [1.02, 1.03, 1]), (4, [1, 1, 1]))}},
            {l: {"rotation": const(lie if "front" in l else [80, 0, 0])} for l in self.legs},
            self.neck(4.0, 1.5, base=P.get("neck_sit", P.get("neck_rest"))),
            self.tail(4.0, 2, axis=1, base=P.get("tail_curl", [[0, 18, 0]] * len(self.tails))),
            self.folded_wings(4.0),
            {"head": {"rotation": kf((0, [6, 0, 0]), (2, [4, 6, 0]), (4, [6, 0, 0]))}},
            P.get("sit_extra", lambda a, L: {})(self, 4.0),
        )
        tuck = {l: {"rotation": const([45, 0, 0] if "front" in l else [70, 0, 0])} for l in self.legs}  # trailing back
        fl = P.get("flap_len", 0.7)
        fly = merge(
            tuck,
            self.neck(fl, 1.5, base=P.get("neck_fly")),
            self.tail(fl, P.get("tail_amp", 4) * 0.6, base=P.get("tail_fly")),
            self.wing_flap(fl, P.get("flap_up", 50), P.get("flap_down", -40)),
            {"body": {"position": kf((0, [0, 0.8, 0]), (fl * 0.4, [0, -0.8, 0]), (fl, [0, 0.8, 0]))}},
            P.get("fly_extra", lambda a, L: {})(self, fl),
        )
        gl = 3.0
        glide = merge(
            tuck,
            self.neck(gl, 1.0, base=P.get("neck_fly")),
            self.tail(gl, P.get("tail_amp", 4) * 0.5, base=P.get("tail_fly")),
            self.wings_static(P.get("glide_dihedral", 6), tip_up=P.get("glide_tip", 4), ripple=1.5, length=gl),
            P.get("glide_extra", lambda a, L: {})(self, gl),
        )
        dl = 0.5
        dive = merge(
            tuck,
            self.neck(dl, 0.5, base=[[-8, 0, 0]] + [[0, 0, 0]] * (len(self.necks) - 1)),
            self.tail(dl, 1.5),
            self.wings_static(12, tip_up=-10, sweep=48, tip_sweep=30, ripple=2, length=dl),
        )
        hl = P.get("hover_len", 0.55)
        hover = merge(
            self.leg_pose([-20, 0, 0]),
            self.neck(hl, 2, base=P.get("neck_fly")),
            self.tail(hl, P.get("tail_amp", 4)),
            self.wing_flap(hl, 70, -30, sweep=-10),
            {"body": {"position": kf((0, [0, 1, 0]), (hl * 0.4, [0, -1, 0]), (hl, [0, 1, 0]))}},
        )
        anims = {"idle": loop(il, idle), "walk": loop(wl, walk), "sit": loop(4.0, sit), "fly": loop(fl, fly),
                 "glide": loop(gl, glide), "dive": loop(dl, dive), "hover": loop(hl, hover)}
        # drop channels for bones this species doesn't have
        for a in anims.values():
            a["bones"] = {b: ch for b, ch in a["bones"].items() if self.has(b)}
        return {"format_version": "1.8.0", "animations": {f"animation.dragon.{k}": v for k, v in anims.items()}}


# ======================================================================== 1. NIGHTGLIDE
def nightglide():
    m = Model("nightglide")
    m.bone("root", None, [0, 0, 0])
    m.bone("body", "root", [0, 12, 0])
    m.cube("body", [-4, 8, -8], [8, 7, 17], "hide", stripe=True)
    m.cube("body", [-3.5, 7.5, -7], [7, 1, 14], "belly")
    m.cube("body", [-4.5, 9, -9], [9, 6, 5], "hide")                    # chest
    for z in (-6, -2, 2, 6):                                            # plasma-lit dorsal plates
        m.cube("body", [-0.5, 15, z], [1, 1, 3], "spine")
    chain(m, ["neck"], "body", [([0, 13, -8], [([-2.5, 10.5, -14], [5, 5, 7], "hide", {"stripe": True}), ([-0.5, 15.5, -13], [1, 1, 3], "spine")])])
    m.bone("head", "neck", [0, 13.5, -13])
    m.cube("head", [-3.5, 11.5, -20], [7, 5, 7], "hide")                # broad, flat skull
    m.cube("head", [-2.5, 11.5, -24], [5, 3, 4], "hide")                # short rounded snout
    m.cube("head", [-3, 16.5, -19], [6, 1, 5], "hide")                  # brow
    m.pair("head", [3.5, 14, -19], [1, 2, 3], "eye")                    # big eyes
    m.pair("head", [2, 16, -15], [1, 4, 4], "fin", pivot=[2.5, 16, -15], rot=[-25, 0, 20], waves=1)   # ear fins
    m.pair("head", [3, 13, -14], [1, 3, 3], "fin", pivot=[3.5, 13, -14], rot=[-10, 0, 40], waves=1)   # lower ear fins
    m.pair("head", [1.5, 12.5, -24.5], [1, 1, 1], "dark")               # nostrils
    m.bone("jaw", "head", [0, 11.5, -19])
    m.cube("jaw", [-2.5, 10, -24], [5, 1.5, 6], "belly")
    m.pair("jaw", [1.5, 11.5, -24], [1, 1, 1], "tooth")
    chain(m, ["tail1", "tail2", "tail3", "tail4", "tail_end"], "body", [
        ([0, 12, 9], [([-3, 9.5, 8], [6, 5, 8], "hide", {"stripe": True}), ([-0.5, 14.5, 10], [1, 1, 3], "spine")]),
        ([0, 12, 16], [([-2, 10, 16], [4, 4, 8], "hide", {"stripe": True}), ([-0.5, 14, 18], [1, 1, 3], "spine")]),
        ([0, 12, 24], [([-1.5, 10.5, 24], [3, 3, 8], "hide", {"stripe": True})]),
        ([0, 12, 32], [([-1, 11, 32], [2, 2, 7], "hide")]),
        ([0, 12, 38], [([-0.5, 11.5, 38], [1, 1, 3], "hide"),
                       ([0.5, 11.5, 37], [6, 1, 5], "fin_flat", {"side": 1}),
                       ([-6.5, 11.5, 37], [6, 1, 5], "fin_flat", {"side": -1, "mirrored": True})]),
    ])
    legs(m, [3.5, 10, -5], [([2.5, 4, -6.5], [3, 7, 3], "hide"), ([2.5, 0, -7.5], [3, 4, 3], "hide"),
                            ([2.5, 0, -9], [3, 1, 2], "claw")],
            [3.5, 11, 5], [([2.5, 5, 3], [4, 8, 5], "hide"), ([2.8, 1, 5], [3, 4, 3], "hide"), ([2.5, 0, 3], [3, 1, 3], "claw")])
    wings(m, (4, 15, -6), 18, 15, 22, 13)
    P = dict(idle_len=3.2, breath=0.02, neck_amp=2, look=14, tilt=10, yawn=-14, tail_amp=5,
             tail_rest=[[0, 0, 0], [0, 0, 0], [0, 0, 0], [-6, 0, 0], [-10, 0, 0]],
             stride=28, bob=0.5, flap_len=0.7, flap_up=58, flap_down=-42, glide_dihedral=4,
             idle_extra=lambda a, L: {
                 # ear fins twitch and the tail tip flicks: a curious cat
                 "tail_end": {"rotation": kf((0, [-10, 0, 0]), (L * 0.6, [-10, 0, 0]), (L * 0.65, [-10, 25, 0]), (L * 0.72, [-10, -20, 0]), (L * 0.8, [-10, 0, 0]), (L, [-10, 0, 0]))}})

    class Paint(Base):
        p = dict(hide=(28, 34, 58), dark=(12, 15, 30), under=(40, 48, 82), belly=(56, 64, 100), plate=(18, 22, 42),
                 horn=(70, 80, 120), horn_tip=(180, 196, 255), spine=(40, 60, 120), spine_tip=(150, 180, 255),
                 spine_glow=(120, 170, 255), membrane=(22, 26, 48), membrane_edge=(46, 56, 98), wingbone=(14, 17, 34),
                 eye=(140, 225, 80), fin=(30, 38, 70), fin_edge=(90, 120, 200), fin_glow=(110, 160, 255), claw=(170, 176, 200),
                 glow=(120, 170, 255), mouth=(70, 30, 60))

        def pattern(self, c, f, fx, fy, i, j, w, h, col):
            # a plasma line down the spine, faint star speckles across the hide
            if f == "up" and c.data.get("stripe") and i == w // 2:
                return shade(self.p["glow"], 0.8), self.p["glow"]
            if f != "down" and self.rng.random() < 0.025:
                return shade((150, 170, 230), 0.8), None
            return col, None

    return m, Paint, P, ["neck"], ["tail1", "tail2", "tail3", "tail4", "tail_end"]


# ======================================================================== 2. CINDERHORN
def cinderhorn():
    m = Model("cinderhorn")
    m.bone("root", None, [0, 0, 0])
    m.bone("body", "root", [0, 11, 0])
    m.cube("body", [-6, 6, -9], [12, 9, 18], "hide")
    m.cube("body", [-5, 5, -8], [10, 1, 16], "belly")
    m.cube("body", [-6.5, 7, -10], [13, 8, 5], "hide")                 # deep chest
    for o, sz, r in (([-4, 15, -8], [8, 2, 6], [6, 0, 0]), ([-3, 15, -2], [6, 3, 5], [-4, 0, 0]),
                     ([-4.5, 15, 3], [9, 2, 6], [5, 0, 0]), ([-2, 16.5, -6], [4, 2, 3], [0, 0, 0]),
                     ([-2, 16.5, 4], [4, 2, 4], [0, 0, 0])):
        m.cube("body", o, sz, "rock", pivot=[o[0] + sz[0] / 2, o[1], o[2] + sz[2] / 2], rot=r)
    m.pair("body", [4.5, 13, -9], [3, 3, 6], "rock", pivot=[5, 13, -6], rot=[0, 0, 20])   # shoulder boulders
    chain(m, ["neck"], "body", [([0, 12, -9], [([-4, 8.5, -15], [8, 7, 7], "hide"), ([-3, 15, -14], [6, 2, 5], "rock")], [6, 0, 0])])
    m.bone("head", "neck", [0, 12, -14], [4, 0, 0])
    m.cube("head", [-5, 7, -22], [10, 7, 8], "hide")                    # a skull like an anvil
    m.cube("head", [-5.5, 13, -21], [11, 2, 5], "rock")                 # heavy brow
    m.cube("head", [-3.5, 7, -25], [7, 5, 3], "hide")
    m.cube("head", [-1, 12, -25], [2, 2, 2], "horn")                    # nose horn
    m.pair("head", [2, 10.5, -25.5], [1, 1, 1], "glowline")             # smouldering nostrils
    m.pair("head", [5, 11, -20], [1, 1, 2], "eye")                      # small, angry, under the brow
    for o, sz in (([5, 11.5, -19], [4, 3, 3]), ([8, 13, -19], [3, 4, 3]), ([8.5, 16.5, -20], [2, 3, 2]), ([8.5, 18.5, -23], [1, 2, 3])):
        m.pair("head", o, sz, "horn")                                   # great bull horns, out, up, forward
    m.bone("jaw", "head", [0, 8, -21])
    m.cube("jaw", [-4.5, 5.5, -25], [9, 2, 7], "hide")
    m.pair("jaw", [3, 7.5, -25], [1, 3, 1], "tooth")                    # underbite tusks
    chain(m, ["tail1", "tail2", "tail3", "tail_end"], "body", [
        ([0, 11, 9], [([-4.5, 7, 8], [9, 7, 7], "hide"), ([-3, 14, 9], [6, 2, 5], "rock")]),
        ([0, 11, 15], [([-3.5, 7.5, 15], [7, 6, 7], "hide"), ([-2, 13.5, 16], [4, 2, 4], "rock")]),
        ([0, 11, 22], [([-2.5, 8, 22], [5, 5, 6], "hide")]),
        ([0, 11, 28], [([-4, 6.5, 28], [8, 8, 7], "rock"), ([4, 9, 30], [2, 2, 2], "horn"), ([-6, 9, 30], [2, 2, 2], "horn"),
                       ([-1, 14.5, 30], [2, 2, 3], "horn")]),                    # the club
    ])
    legs(m, [5, 9, -6], [([3.5, 4, -8.5], [5, 7, 5], "hide"), ([3, 0, -9.5], [6, 4, 6], "hide"), ([3, 0, -10.5], [6, 1, 1], "claw")],
            [5, 9, 5], [([3.5, 4, 2], [5, 8, 7], "hide"), ([3, 0, 2], [6, 4, 6], "hide"), ([3, 0, 1], [6, 1, 1], "claw")])
    wings(m, (6, 15, -6), 10, 9, 10, 8)                                 # stubby: it flies on spite
    P = dict(idle_len=5.0, breath=0.045, neck_amp=1.5, look=6, yawn=-22, tail_amp=2.5, tail_growth=1.1,
             stride=16, bob=1.0, waddle=5, walk_len=1.3, flap_len=0.42, flap_up=66, flap_down=-46, glide_dihedral=2,
             sit_drop=5, fold_squash=0.7,
             idle_extra=lambda a, L: {
                 # a grumpy snort-and-headshake halfway through every idle loop
                 "head": {"rotation": kf((0, [0, 0, 0]), (L * 0.45, [0, 0, 0]), (L * 0.5, [-4, 0, 9]), (L * 0.55, [-4, 0, -9]),
                                         (L * 0.6, [-2, 0, 6]), (L * 0.67, [0, 0, 0]), (L, [0, 0, 0]))}})

    class Paint(Base):
        p = dict(hide=(78, 64, 58), dark=(42, 34, 31), under=(98, 72, 60), belly=(150, 86, 52), plate=(60, 54, 52),
                 horn=(214, 200, 174), horn_tip=(66, 54, 46), claw=(40, 36, 34), membrane=(90, 54, 42),
                 membrane_edge=(150, 70, 40), wingbone=(52, 40, 36), eye=(255, 150, 30), glow=(255, 120, 30),
                 lava=(255, 116, 24), mouth=(255, 110, 40))
        cracks = {}

        def crack_set(self, c, f, w, h):
            key = (id(c), f)
            if key not in self.cracks:
                pts = set()
                for _ in range(max(1, (w * h) // 30)):
                    x, y = self.rng.randrange(w), self.rng.randrange(h)
                    for _ in range(max(w, h)):
                        pts.add((x, y))
                        x = max(0, min(w - 1, x + self.rng.choice((-1, 0, 1, 1))))
                        y = max(0, min(h - 1, y + self.rng.choice((-1, 0, 1))))
                self.cracks[key] = pts
            return self.cracks[key]

        def style_rock(self, c, f, fx, fy, i, j, w, h):
            base = shade(self.p["plate"], (1.25 if f == "up" else 1.0) * self.noise(0.12))
            base = mark(base, self.p.get("marks"), c, f, fx, fy, lambda a, b, t: mix(a, shade(b, 0.92 * self.noise(0.1)), t * 0.85))
            if f != "down" and (i, j) in self.crack_set(c, f, w, h):
                return shade(self.p["lava"], 0.9), self.p["lava"]
            return base

        def pattern(self, c, f, fx, fy, i, j, w, h, col):
            # hairline lava seams on the flanks, darker where they cool
            if f in ("east", "west") and w * h >= 30 and (i, j) in self.crack_set(c, f, w, h) and self.rng.random() < 0.3:
                return shade(self.p["lava"], 0.7), shade(self.p["lava"], 0.75)
            return col, None

        def style_belly(self, c, f, fx, fy, i, j, w, h):
            col = super().style_belly(c, f, fx, fy, i, j, w, h)
            return (col, shade(self.p["lava"], 0.45)) if f == "down" and (i + j) % 5 == 0 else col

        def membrane_pattern(self, c, f, fx, fy, i, j, w, h, col):
            # the trailing edge smoulders like a cooling ember
            if fy > self.membrane_edge(c, fx) - 0.14:
                return col, shade(self.p["lava"], 0.8)
            return col

    return m, Paint, P, ["neck"], ["tail1", "tail2", "tail3", "tail_end"]


# ======================================================================== 3. TIDEWYRM
def tidewyrm():
    m = Model("tidewyrm")
    m.bone("root", None, [0, 0, 0])
    m.bone("body", "root", [0, 12, 0])
    m.cube("body", [-3.5, 8, -8], [7, 6, 17], "hide")
    m.cube("body", [-3, 7.5, -7], [6, 1, 15], "belly")
    m.cube("body", [-0.5, 14, -7], [1, 6, 16], "fin", waves=3)          # the sail
    chain(m, ["neck", "neck2", "neck3"], "body", [
        ([0, 12, -8], [([-2.5, 9.5, -14], [5, 5, 7], "hide"), ([-0.5, 14.5, -13], [1, 3, 6], "fin", {"waves": 1})], [-28, 0, 0]),
        ([0, 12, -14], [([-2, 10, -20], [4, 4, 7], "hide"), ([-0.5, 14, -19], [1, 3, 6], "fin", {"waves": 1})], [-12, 0, 0]),
        ([0, 12, -20], [([-2, 10, -25], [4, 4, 6], "hide")], [10, 0, 0]),
    ])
    m.bone("head", "neck3", [0, 12, -25], [28, 0, 0])
    m.cube("head", [-3, 10, -31], [6, 5, 6], "hide")
    m.cube("head", [-2, 10, -36], [4, 3, 5], "hide")                    # long fine snout
    m.cube("head", [-0.5, 15, -31], [1, 5, 8], "fin", waves=2)          # head crest
    m.pair("head", [3, 10, -30], [1, 5, 5], "fin", pivot=[3, 12, -28], rot=[-20, 0, 35], waves=1)   # gill frills
    m.pair("head", [3, 12.5, -31], [1, 1, 2], "eye")
    m.bone("jaw", "head", [0, 10, -31])
    m.cube("jaw", [-2, 8.5, -36], [4, 1.5, 6], "belly")
    m.pair("jaw", [1, 10, -36], [1, 1, 1], "tooth")
    names = ["tail1", "tail2", "tail3", "tail4", "tail5", "tail_end"]
    chain(m, names, "body", [
        ([0, 12, 9], [([-3, 8.5, 9], [6, 5, 7], "hide"), ([-0.5, 13.5, 9], [1, 4, 7], "fin", {"waves": 1})]),
        ([0, 12, 16], [([-2.5, 9, 16], [5, 4, 7], "hide"), ([-0.5, 13, 16], [1, 3, 7], "fin", {"waves": 1})]),
        ([0, 12, 23], [([-2, 9.5, 23], [4, 4, 7], "hide")]),
        ([0, 12, 30], [([-1.5, 10, 30], [3, 3, 7], "hide")]),
        ([0, 12, 37], [([-1, 10.5, 37], [2, 2, 6], "hide")]),
        ([0, 12, 43], [([-0.5, 11, 43], [1, 1, 2], "hide"), ([0.5, 11, 42], [7, 1, 7], "fin_flat"),
                       ([-7.5, 11, 42], [7, 1, 7], "fin_flat", {"mirrored": True})]),      # whale-tail paddle
    ])
    legs(m, [3, 10, -5], [([2, 4, -6.5], [3, 7, 3], "hide"), ([1.5, 0, -8], [4, 4, 4], "hide"), ([1.5, 0, -9.5], [4, 1, 2], "dark")],
            [3, 11, 6], [([2, 5, 4], [4, 7, 5], "hide"), ([2, 0, 5], [4, 5, 3], "hide"), ([1.5, 0, 3.5], [5, 1, 2], "dark")])
    wings(m, (3.5, 14, -5), 15, 13, 17, 11)
    for b in ("right_wing", "right_wing_tip", "left_wing", "left_wing_tip"):
        for c in m.by_name[b].cubes:
            c.data["fingers"] = 4
    P = dict(idle_len=5.0, breath=0.02, neck_amp=5, neck_axis=1, neck_lag=0.18, look=10, tilt=6, yawn=-12,
             tail_amp=5, tail_growth=1.12, tail_lag=0.16, stride=14, bob=0.3, waddle=0, walk_len=1.2,
             flap_len=0.95, flap_up=55, flap_down=-40, glide_dihedral=6, sit_drop=6,
             tail_curl=[[0, 25, 0]] * 6,
             walk_extra=lambda a, L: {"body": {"rotation": wave(L, 5, 1)}})   # slithers as it walks

    class Paint(Base):
        p = dict(hide=(26, 98, 118), dark=(12, 56, 78), under=(40, 130, 140), belly=(196, 226, 214),
                 membrane=(34, 132, 150), membrane_edge=(120, 214, 206), wingbone=(14, 64, 84), fin=(40, 150, 160),
                 fin_edge=(150, 235, 220), fin_glow=(100, 255, 230), eye=(255, 214, 90), glow=(90, 255, 225),
                 horn=(200, 230, 220), claw=(30, 60, 70), mouth=(60, 30, 50))

        def pattern(self, c, f, fx, fy, i, j, w, h, col):
            # a row of bioluminescent spots along each flank, and darker wave bands above it
            if f in ("east", "west") and h >= 3 and j == h // 2 and i % 3 == 1:
                return shade(self.p["glow"], 0.85), self.p["glow"]
            if f in ("east", "west") and j < h // 2 and (i + j) % 6 == 0:
                return shade(col, 0.75), None
            return col, None

        def membrane_pattern(self, c, f, fx, fy, i, j, w, h, col):
            if (i * 7 + j * 13) % 29 == 0 and fy > 0.2:
                return col, self.p["glow"]
            return col

    return m, Paint, P, ["neck", "neck2", "neck3"], names


# ======================================================================== 4. RIMEBACK
def rimeback():
    m = Model("rimeback")
    m.bone("root", None, [0, 0, 0])
    m.bone("body", "root", [0, 13, 0])
    m.cube("body", [-4.5, 9, -9], [9, 8, 18], "hide")
    m.cube("body", [-5, 9, -11], [10, 7, 6], "hide")
    m.cube("body", [-4, 8.5, -9], [8, 1, 16], "belly")
    for z, r, hgt in ((-9, 25, 4), (-4, 20, 3), (2, 20, 3), (7, 15, 2)):   # ice mane down the spine
        m.cube("body", [-0.5, 17, z], [1, hgt, 2], "crystal", pivot=[0, 17, z + 1], rot=[r, 0, 0])
    for z in (-8, -3):
        m.pair("body", [2, 16, z], [1, 3, 2], "crystal", pivot=[2.5, 16, z + 1], rot=[15, 0, 30])
    chain(m, ["neck", "neck2"], "body", [
        ([0, 15, -10], [([-2.5, 12, -17], [5, 6, 8], "hide"), ([-0.5, 18, -16], [1, 3, 2], "crystal", {"pivot": [0, 18, -15], "rot": [25, 0, 0]}),
                        ([-0.5, 18, -12], [1, 3, 2], "crystal", {"pivot": [0, 18, -11], "rot": [25, 0, 0]})], [-35, 0, 0]),
        ([0, 15, -17], [([-2, 12.5, -23], [4, 5, 7], "hide"), ([-0.5, 17.5, -22], [1, 3, 2], "crystal", {"pivot": [0, 17.5, -21], "rot": [25, 0, 0]})], [-10, 0, 0]),
    ])
    m.bone("head", "neck2", [0, 15, -23], [40, 0, 0])
    m.cube("head", [-3, 12, -30], [6, 5, 7], "hide")
    m.cube("head", [-2, 12, -35], [4, 3, 5], "hide")
    m.cube("head", [-3.5, 16, -29], [7, 1, 4], "hide")
    m.pair("head", [3, 13.5, -29], [1, 1, 2], "eye")
    for o, sz in (([2, 17, -26], [1, 7, 1]), ([2, 19, -29], [1, 1, 3]), ([2, 22, -26], [1, 1, 3]), ([2, 23, -27], [1, 3, 1])):
        m.pair("head", o, sz, "horn", pivot=[2.5, 17, -25.5], rot=[-30, 0, 22])   # branching antlers
    m.bone("jaw", "head", [0, 12, -30])
    m.cube("jaw", [-2, 10.5, -35], [4, 1.5, 6], "belly")
    names = ["tail1", "tail2", "tail3", "tail4", "tail_end"]
    chain(m, names, "body", [
        ([0, 13, 9], [([-3.5, 10, 9], [7, 6, 7], "hide"), ([-0.5, 16, 10], [1, 3, 2], "crystal", {"pivot": [0, 16, 11], "rot": [20, 0, 0]})]),
        ([0, 13, 16], [([-2.5, 10.5, 16], [5, 5, 7], "hide"), ([-0.5, 15.5, 17], [1, 2, 2], "crystal")]),
        ([0, 13, 23], [([-2, 11, 23], [4, 4, 7], "hide")]),
        ([0, 13, 30], [([-1.5, 11.5, 30], [3, 3, 6], "hide")]),
        ([0, 13, 36], [([-1, 11.5, 36], [2, 2, 5], "crystal"), ([-0.5, 12, 40], [1, 1, 3], "crystal"),
                       ([1, 12, 36], [2, 1, 3], "crystal", {"pivot": [1, 12, 37], "rot": [0, -35, 0]}),
                       ([-3, 12, 36], [2, 1, 3], "crystal", {"pivot": [-1, 12, 37], "rot": [0, 35, 0]})]),   # ice-shard tail
    ])
    legs(m, [4, 11, -6], [([3, 5, -7.5], [3, 8, 3], "hide"), ([3, 0, -8.5], [3, 5, 3], "hide"), ([3, 0, -10], [3, 1, 2], "claw")],
            [4, 12, 6], [([3, 6, 4], [4, 9, 5], "hide"), ([3.2, 0, 6], [3, 6, 3], "hide"), ([3, 0, 4.5], [3, 1, 2], "claw")])
    wings(m, (4.5, 16, -7), 22, 17, 27, 15)                             # the widest wings of any dragon
    for b in ("right_wing", "right_wing_tip", "left_wing", "left_wing_tip"):
        for c in m.by_name[b].cubes:
            c.data["fingers"] = 6
    P = dict(idle_len=6.5, breath=0.015, neck_amp=1.5, look=6, tilt=4, yawn=-6, tail_amp=2.5, tail_growth=1.2,
             stride=22, bob=0.4, waddle=1, walk_len=1.4, flap_len=1.15, flap_up=55, flap_down=-45,
             glide_dihedral=10, glide_tip=6, sit_drop=6, hover_len=0.7,
             idle_extra=lambda a, L: {
                 # lifts its head and surveys the horizon, slowly
                 "neck2": {"rotation": kf((0, [0, 0, 0]), (L * 0.3, [-6, 0, 0]), (L * 0.7, [-6, 0, 0]), (L, [0, 0, 0]))}})

    class Paint(Base):
        p = dict(hide=(200, 218, 232), dark=(130, 160, 190), under=(176, 200, 222), belly=(238, 243, 250),
                 membrane=(214, 230, 244), membrane_edge=(252, 254, 255), wingbone=(150, 178, 204),
                 horn=(232, 226, 208), horn_tip=(160, 214, 250), crystal=(170, 226, 255), crystal_glow=(150, 225, 255),
                 eye=(130, 235, 255), pupil=False, claw=(90, 110, 140), glow=(150, 225, 255), mouth=(110, 70, 100))

        def hide_color(self, c, f, fx, fy, i, j):
            col = super().hide_color(c, f, fx, fy, i, j)            # pale hide: soften the scale pattern
            return mix(col, self.p["hide"] if f != "down" else self.p["belly"], 0.55)

        def pattern(self, c, f, fx, fy, i, j, w, h, col):
            if f != "down" and self.rng.random() < 0.03:
                return (246, 250, 255), None                        # frost sparkle
            return col, None

        def membrane_edge(self, c, fx):
            # a feathered trailing edge: each feather tip is its own little point
            base = super().membrane_edge(c, fx)
            return base - 0.12 * abs(math.sin(math.pi * fx * 14))

        def membrane_pattern(self, c, f, fx, fy, i, j, w, h, col):
            if fy > 0.55 and i % 3 == 0:
                col = shade(col, 0.9)                               # feather vanes
            if self.rng.random() < 0.015:
                return col, self.p["crystal_glow"]
            return col

    return m, Paint, P, ["neck", "neck2"], names


# ======================================================================== 5. TWINSTORM
def twinstorm():
    m = Model("twinstorm")
    m.bone("root", None, [0, 0, 0])
    m.bone("body", "root", [0, 12, 0])
    m.cube("body", [-4, 8, -8], [8, 7, 16], "hide")
    m.cube("body", [-4.5, 8.5, -10], [9, 6, 4], "hide")
    m.cube("body", [-3.5, 7.5, -7], [7, 1, 14], "belly")
    for k, z in enumerate((-7, -3, 1, 5)):
        m.cube("body", [-0.5, 15, z], [1, 3, 2], "spine", pivot=[0, 15, z + 1], rot=[25 if k % 2 else -15, 0, 0])
    m.bone("neck", "body", [2, 13, -9], [-20, -32, 0])
    m.cube("neck", [0, 10.5, -17], [4, 4, 8], "hide")
    m.cube("neck", [1.5, 14.5, -15], [1, 2, 2], "spine")
    m.bone("head", "neck", [2, 13, -16], [20, 0, 0])
    m.cube("head", [-0.5, 10.5, -22], [5, 5, 6], "hide")
    m.cube("head", [0.5, 10.5, -26], [3, 3, 4], "hide")
    m.cube("head", [1.5, 15, -21], [1, 3, 2], "spine", pivot=[2, 15, -20], rot=[-20, 0, 0])
    m.cube("head", [1.5, 15, -19], [1, 2, 2], "spine", pivot=[2, 15, -18], rot=[20, 0, 0])
    m.cube("head", [3.5, 14, -18], [1, 1, 5], "horn")
    m.cube("head", [-0.5, 14, -18], [1, 1, 5], "horn")
    m.cube("head", [4.5, 12.5, -21], [1, 1, 2], "eye")
    m.cube("head", [-1.5, 12.5, -21], [1, 1, 2], "eye")
    m.bone("jaw", "head", [2, 10.5, -22])
    m.cube("jaw", [0.5, 9, -26], [3, 1.5, 5], "belly")
    m.cube("jaw", [0.5, 10.5, -26], [1, 1, 1], "tooth")
    m.mirror_bone("neck", "neck2", "body")
    m.mirror_bone("head", "head2", "neck2")
    m.mirror_bone("jaw", "jaw2", "head2")
    for c in m.by_name["head2"].cubes:
        c.data["alt"] = True
    names = ["tail1", "tail2", "tail3", "tail_end"]
    chain(m, names, "body", [
        ([0, 12, 8], [([-3, 8.5, 8], [6, 5, 7], "hide"), ([-0.5, 13.5, 9], [1, 2, 2], "spine")]),
        ([0, 12, 15], [([-2, 9, 15], [4, 4, 7], "hide")]),
        ([0, 12, 22], [([-1.5, 9.5, 22], [3, 3, 7], "hide")]),
        ([0, 12, 29], [([-0.5, 9.5, 29], [1, 4, 3], "crystal", {"pivot": [0, 11, 29], "rot": [35, 0, 0]}),
                       ([-0.5, 10, 31], [1, 4, 3], "crystal", {"pivot": [0, 12, 32], "rot": [-35, 0, 0]}),
                       ([-0.5, 10, 34], [1, 3, 4], "crystal", {"pivot": [0, 11.5, 34], "rot": [35, 0, 0]})]),   # a lightning-bolt tail
    ])
    legs(m, [3.5, 10, -5], [([2.5, 4, -6.5], [3, 7, 3], "hide"), ([2.5, 0, -7.5], [3, 4, 3], "hide"), ([2.5, 0, -9], [3, 1, 2], "claw")],
            [3.5, 11, 5], [([2.5, 5, 3], [4, 8, 5], "hide"), ([2.8, 1, 5], [3, 4, 3], "hide"), ([2.5, 0, 3], [3, 1, 3], "claw")])
    wings(m, (4, 15, -6), 16, 14, 19, 12)
    for b in ("right_wing", "right_wing_tip", "left_wing", "left_wing_tip"):
        for c in m.by_name[b].cubes:
            c.data["fingers"] = 5

    def bicker(a, L):
        # the heads never agree: one looks around while the other dozes, then they snap at each other
        return {
            "head": {"rotation": kf((0, [0, 10, 0]), (L * 0.2, [-6, 25, 8]), (L * 0.45, [0, 5, 0]), (L * 0.55, [4, -25, 0]),
                                    (L * 0.62, [4, -12, 0]), (L, [0, 10, 0]))},
            "head2": {"rotation": kf((0, [6, 0, 0]), (L * 0.3, [10, -6, -10]), (L * 0.5, [6, 0, 0]), (L * 0.55, [2, 28, 0]),
                                     (L * 0.65, [4, 14, 0]), (L * 0.8, [-8, -18, 6]), (L, [6, 0, 0]))},
            "jaw": {"rotation": kf((0, [0, 0, 0]), (L * 0.52, [0, 0, 0]), (L * 0.56, [-30, 0, 0]), (L * 0.6, [0, 0, 0]), (L, [0, 0, 0]))},
            "jaw2": {"rotation": kf((0, [0, 0, 0]), (L * 0.54, [0, 0, 0]), (L * 0.58, [-28, 0, 0]), (L * 0.63, [0, 0, 0]),
                                    (L * 0.85, [0, 0, 0]), (L * 0.9, [-12, 0, 0]), (L, [0, 0, 0]))},
            "body": {"rotation": kf((0, [0, 0, 0]), (L * 0.55, [0, 0, 0]), (L * 0.58, [0, 0, 3]), (L * 0.62, [0, 0, -2]), (L * 0.7, [0, 0, 0]), (L, [0, 0, 0]))}}

    P = dict(idle_len=3.2, breath=0.025, neck_amp=4, neck_lag=0.37, look=0, yawn=0, tail_amp=6, tail_growth=1.3,
             stride=26, bob=0.6, waddle=3, walk_len=0.9, flap_len=0.6, flap_up=60, flap_down=-45, glide_dihedral=5,
             idle_extra=bicker,
             fly_extra=lambda a, L: {"head2": {"rotation": wave(L * 3, 10, 1)}, "head": {"rotation": wave(L * 3, -8, 1, phase=0.3)}})

    class Paint(Base):
        p = dict(hide=(78, 70, 104), dark=(38, 34, 58), under=(100, 92, 130), belly=(168, 158, 190),
                 membrane=(70, 62, 100), membrane_edge=(130, 120, 180), wingbone=(36, 32, 54),
                 spine=(220, 200, 100), spine_tip=(255, 250, 200), spine_glow=(255, 230, 90),
                 horn=(60, 56, 80), horn_tip=(230, 220, 120), crystal=(255, 240, 120), crystal_glow=(255, 235, 90),
                 eye=(255, 230, 80), eye2=(120, 230, 255), glow=(255, 235, 90), claw=(200, 190, 120), mouth=(90, 40, 70))

        def style_eye(self, c, f, fx, fy, i, j, w, h):
            if c.data.get("alt"):
                saved = self.p["eye"]
                self.p = dict(self.p, eye=self.p["eye2"])
                out = super().style_eye(c, f, fx, fy, i, j, w, h)
                self.p = dict(self.p, eye=saved)
                return out
            return super().style_eye(c, f, fx, fy, i, j, w, h)

        def pattern(self, c, f, fx, fy, i, j, w, h, col):
            # zig-zag lightning seams along the flanks
            if f in ("east", "west") and w >= 6 and h >= 4:
                zig = 0.5 + 0.28 * (abs(((fx * 3) % 1.0) * 2 - 1) * 2 - 1)
                if abs(fy - zig) < 0.6 / h:
                    return shade(self.p["glow"], 0.85), self.p["glow"]
            return col, None

        def membrane_pattern(self, c, f, fx, fy, i, j, w, h, col):
            # tattered: torn holes and a ragged trailing edge
            n = (i * 73856093 ^ j * 19349663) % 97
            if fy > 0.35 and n < 4:
                return (0, 0, 0, 0)
            if fy > self.membrane_edge(c, fx) - 0.1 and n % 3 == 0:
                return (0, 0, 0, 0)
            return col

    return m, Paint, P, ["neck", "neck2"], names


# ======================================================================== 6. THORNQUILL
def thornquill():
    m = Model("thornquill")
    m.bone("root", None, [0, 0, 0])
    m.bone("body", "root", [0, 10, 0])
    m.cube("body", [-4.5, 6, -6], [9, 8, 12], "hide")
    m.cube("body", [-5, 7, -4], [10, 6, 8], "hide")                     # round and stocky
    m.cube("body", [-4, 5.5, -5], [8, 1, 10], "belly")
    rng = __import__("random").Random(7)
    for z in (-5, -2, 1, 4):
        for x in (-3.5, -1.5, 0.5, 2.5):
            ln = rng.choice((5, 6, 7))
            splay = (x + 0.5) * 9
            m.cube("body", [x, 13, z], [1, 1, ln], "quill", pivot=[x + 0.5, 13.5, z], rot=[38 + rng.uniform(-6, 6), 0, splay])
    for z in (-3, 1):
        m.pair("body", [4.5, 11, z], [1, 1, 5], "quill", pivot=[5, 11.5, z], rot=[30, 0, 50])
    chain(m, ["neck"], "body", [([0, 11, -6], [([-2.5, 8.5, -9], [5, 5, 4], "hide")])])
    m.bone("head", "neck", [0, 11, -8])
    m.cube("head", [-4.5, 8, -16], [9, 8, 8], "hide")                   # a big head, for a little dragon
    m.cube("head", [-3, 8, -19], [6, 4, 3], "hide")
    m.cube("head", [-1, 11, -19.5], [2, 1, 1], "dark")
    m.pair("head", [4.5, 11, -15], [1, 3, 3], "eye")                    # big round eyes
    m.pair("head", [2.5, 16, -12], [2, 2, 2], "horn", pivot=[3.5, 16, -11], rot=[-20, 0, 15])
    m.cube("head", [-0.5, 15.5, -13], [1, 1, 5], "quill", pivot=[0, 16, -13], rot=[35, 0, 0])
    m.pair("head", [1.5, 15.5, -12], [1, 1, 4], "quill", pivot=[2, 16, -12], rot=[35, 0, 20])
    m.bone("jaw", "head", [0, 8.5, -15])
    m.cube("jaw", [-2.5, 7, -19], [5, 1.5, 5], "belly")
    m.pair("jaw", [1.5, 8.5, -19], [1, 1, 1], "tooth")                  # two tiny fangs
    names = ["tail1", "tail2", "tail_end"]
    chain(m, names, "body", [
        ([0, 10, 6], [([-2.5, 7, 6], [5, 5, 5], "hide"), ([-0.5, 12, 6], [1, 1, 4], "quill", {"pivot": [0, 12.5, 6], "rot": [30, 0, 0]})]),
        ([0, 10, 11], [([-1.5, 7.5, 11], [3, 4, 5], "hide")]),
        ([0, 10, 16], [([-2.5, 7, 16], [5, 5, 5], "plate")] +
         [([-0.5, 9, 18.5], [1, 1, 6], "quill", {"pivot": [0, 9.5, 18.5], "rot": r})
          for r in ([0, 0, 0], [45, 0, 0], [-45, 0, 0], [0, 60, 0], [0, -60, 0], [40, 50, 0], [40, -50, 0], [-40, 55, 0], [-40, -55, 0])]),
    ])                                                                  # the quill-mace
    legs(m, [3.5, 8, -3.5], [([2.5, 3, -5], [3, 6, 3], "hide"), ([2.5, 0, -5.5], [3, 3, 3], "hide"), ([2.5, 0, -6.5], [3, 1, 1], "claw")],
            [3.5, 8, 3.5], [([2.5, 3, 2], [3, 6, 4], "hide"), ([2.5, 0, 2.5], [3, 3, 3], "hide"), ([2.5, 0, 1.5], [3, 1, 1], "claw")])
    wings(m, (4.5, 13, -3), 8, 7, 9, 6)
    P = dict(idle_len=1.8, breath=0.05, neck_amp=4, look=18, tilt=20, yawn=-20, tail_amp=12, tail_growth=1.3,
             stride=32, bob=1.6, waddle=4, walk_len=0.55, flap_len=0.28, flap_up=70, flap_down=-50, glide_dihedral=8,
             sit_drop=4, fold_squash=0.75, hover_len=0.3,
             idle_extra=lambda a, L: {
                 # can't keep still: little hops and a wagging tail
                 "body": {"position": kf((0, [0, 0, 0]), (L * 0.2, [0, 1.4, 0]), (L * 0.4, [0, 0, 0]), (L * 0.55, [0, 0.7, 0]),
                                         (L * 0.7, [0, 0, 0]), (L, [0, 0, 0]))}})

    class Paint(Base):
        p = dict(hide=(98, 150, 64), dark=(56, 90, 38), under=(120, 170, 80), belly=(226, 206, 150),
                 plate=(86, 120, 56), membrane=(130, 170, 80), membrane_edge=(200, 220, 120), wingbone=(60, 90, 40),
                 horn=(230, 214, 170), horn_tip=(120, 80, 50), claw=(80, 60, 40), eye=(255, 190, 60),
                 quill=(236, 224, 190), quill_band=(60, 50, 40), quill_tip=(170, 60, 50), glow=(255, 200, 80),
                 mouth=(160, 60, 70))

        def style_eye(self, c, f, fx, fy, i, j, w, h):
            # big, round, shiny: an amber ring, a huge dark pupil and a sparkle
            if f not in ("east", "west"):
                return shade(self.p["dark"], 0.8)
            if i == 0 and j == 0 or (i == w - 1 and j == 0):
                return shade(self.p["hide"], 0.9)
            if (i, j) == (w // 2, 0):
                return (255, 255, 255), (255, 255, 255)
            if j == h - 1 or i in (0, w - 1):
                return self.p["eye"], self.p["eye"]
            return (22, 18, 16)

        def pattern(self, c, f, fx, fy, i, j, w, h, col):
            if f != "down" and self.rng.random() < 0.06:
                return mix(col, self.p["belly"], 0.5), None          # freckles
            return col, None

    return m, Paint, P, ["neck"], names


SPECIES = [nightglide, cinderhorn, tidewyrm, rimeback, twinstorm, thornquill]


def build(fn):
    m, PaintCls, P, necks, tails = fn()
    used = m.layout()
    write_json(os.path.join(ROOT, "geckolib", "models", "entity", f"dragon_{m.sid}.geo.json"), m.geo_json())
    write_json(os.path.join(ROOT, "geckolib", "animations", "entity", f"dragon_{m.sid}.animation.json"), Anim(m, necks, tails, P).build())
    # coat 0 keeps the plain name; the others are dragon_<species>_<coat>.png
    for n, (coat, changes) in enumerate(COATS[m.sid]):
        painter = PaintCls(m, seed=sum(map(ord, m.sid)))
        painter.p = dict(PaintCls.p, **changes)
        if hasattr(PaintCls, "cracks"):
            painter.cracks = {}
        painter.paint()
        PAINTED.setdefault(m.sid, painter.px)
        painter.write(os.path.join(ROOT, "textures", "entity"), f"dragon_{m.sid}" + (f"_{coat}" if n else ""))
    starlight(m)
    cubes = sum(len(b.cubes) for b in m.bones)
    print(f"{m.sid}: {len(m.bones)} bones, {cubes} cubes, {len(COATS[m.sid])} coats, texture rows {used}/{m.tex}")


def starlight(m):
    """dragon_<species>_stars.png: the constellations that light up on a dragon that has eaten a fallen star."""
    import random
    n = m.tex
    px = [[(0, 0, 0, 0)] * n for _ in range(n)]
    rng = random.Random(m.sid + "stars")
    for b in m.bones:
        for c in b.cubes:
            if c.style in ("eye", "claw", "tooth", "mouth", "membrane", "horn", "quill", "crystal", "fin", "fin_flat", "dark"):
                if c.style != "membrane":
                    continue
            for f, (u, v, w, h) in c.uv.items():
                if f == "down" or w * h < 9 or (c.style == "membrane" and f != "up"):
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
    # membranes are cut out of the skin: don't put stars where there is no wing
    skin = PAINTED[m.sid]
    for y in range(n):
        for x in range(n):
            if skin[y][x][3] == 0:
                px[y][x] = (0, 0, 0, 0)
    write_png(os.path.join(ROOT, "textures", "entity", f"dragon_{m.sid}_stars.png"), px, n, n)


PAINTED = {}


if __name__ == "__main__":
    only = sys.argv[1:]
    for fn in SPECIES:
        if not only or fn.__name__ in only:
            build(fn)

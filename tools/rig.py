"""
rig: the anatomy and the movement every Skyborne dragon shares.

Wings have an upper arm, a forearm and fingers with skin stretched between them (or feathers), and they fold the way
a bat's do: elbow back, wrist forward, fingers together along the flank. Legs have knees, hocks and toes. A species
file (gen_dragons.py) only says how long, how thick and where.

Bones the game relies on: root, body, neck*, head*, jaw*, lids*, tail1..N, tail_end, {front,back}_{right,left}_leg /
_shin / _foot, {right,left}_wing / _forearm / _finger1..N / _arm_web / _fore_web, saddle.
"""
import math, os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from dragonkit import (Painter, edge_distance, euler, inside, kf, const, limb, loft, loop, merge, mirrored, mix, shade, wave)
from coats import cube_pos, mark


# ======================================================================== skeleton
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


def tube(m, names, parent, joints, sizes, y, bend=None, step=3.0, style="hide", **data):
    """
    A chain of bones along z (a tail when joints run backwards, a neck when they run forwards).
    joints: z of every joint including the far end; sizes: (w, h) at every joint; bend: rest rotation per bone.
    """
    prev = parent
    for k, name in enumerate(names):
        z0, z1 = joints[k], joints[k + 1]
        m.bone(name, prev, [0, y, z0], bend[k] if bend else None)
        a, b = (z0, sizes[k]), (z1, sizes[k + 1])
        lap = 0.8 if z1 < z0 else -0.8                       # overlap the joint so no gap opens when it bends
        a = (a[0] + lap, a[1])
        if a[0] > b[0]:
            a, b = b, a
        loft(m, name, [(a[0], y, *a[1]), (b[0], y, *b[1])], style, step, seg=k, **data)
        prev = name
    return prev


def leg(m, which, hip, knee, ankle, ground, widths, foot=(3.0, 3.0), toes=3, toe=(1.2, 2.6), claw=1.5, style="hide", spread=20, big=1.0):
    """
    One jointed leg, built on the right and mirrored. which = 'front' or 'back'. hip/knee/ankle: (x, y, z);
    widths: (width, depth) at hip, knee, ankle. big scales the parts of the foot that have a fixed size.
    """
    r = f"{which}_right"
    m.bone(f"{r}_leg", "body", hip)
    limb(m, f"{r}_leg", hip, knee, widths[0], widths[1], style)
    m.bone(f"{r}_shin", f"{r}_leg", knee)
    limb(m, f"{r}_shin", knee, ankle, widths[1], widths[2], style)
    m.bone(f"{r}_foot", f"{r}_shin", ankle)
    fx, fz = ankle[0], ankle[2]
    if ankle[1] - ground > 2.4:                              # a long foot: hock well off the ground
        ball = (fx, ground + 1.0 * big, fz - 1.6 * big)
        limb(m, f"{r}_foot", ankle, ball, widths[2], (foot[0] * 0.8, 1.8 * big), style, pieces=1)
        fz -= 1.4 * big
    m.cube(f"{r}_foot", [fx - foot[0] / 2, ground, fz - foot[1] + 0.8], [foot[0], 1.7 * big, foot[1]], style, yr=(ground, ground + 6 * big))
    for k in range(toes):
        yaw = 0 if toes == 1 else -spread + 2 * spread * k / (toes - 1)
        tx = fx + (k - (toes - 1) / 2) * foot[0] / max(toes, 2) * 0.9
        tz = fz - foot[1] + 1.2
        pv = [tx, ground, tz]
        m.cube(f"{r}_foot", [tx - toe[0] / 2, ground, tz - toe[1]], [toe[0], 1.2 * big, toe[1]], style, pivot=pv, rot=[0, yaw, 0], yr=(ground, ground + 6 * big))
        if claw:
            m.cube(f"{r}_foot", [tx - 0.4 * big, ground, tz - toe[1] - claw], [0.8 * big, 0.9 * big, claw + 0.3], "claw", pivot=pv, rot=[0, yaw, 0])
    left = f"{which}_left"
    m.mirror_bone(f"{r}_leg", f"{left}_leg", "body")
    m.mirror_bone(f"{r}_shin", f"{left}_shin", f"{left}_leg")
    m.mirror_bone(f"{r}_foot", f"{left}_foot", f"{left}_shin")


def eyes(m, head, x, y, z, h=2.0, d=2.6, lids="lids", side_only=None, tilt=0):
    """A pair of eyes set into the skull, and lids that come down over them to blink."""
    if lids not in m.by_name:
        m.bone(lids, head, [0, y + h + 0.3, z])
    add = m.pair if side_only is None else (lambda b, o, s, st, pivot=None, rot=None, **k: m.cube(b, o, s, st, pivot, rot, **k))
    rot = [tilt, 0, 0] if tilt else None
    pv = [x, y + h / 2, z + d / 2] if tilt else None
    add(head, [x - 0.5, y, z], [0.8, h, d], "eye", pivot=pv, rot=rot)
    add(lids, [x - 0.45, y - 0.2, z - 0.2], [0.95, h + 0.5, d + 0.4], "lid", pivot=pv, rot=rot)


def jaw_teeth(m, bone, xs, y, zs, h=1.0, up=True):
    for x, z in zip(xs, zs):
        m.pair(bone, [x, y if up else y - h, z], [0.6, h, 0.7], "tooth")


def rad(d):
    return math.radians(d)


def spot(o, length, yaw):
    """The point `length` out from o at `yaw` degrees (0 = straight out from the body, 90 = straight back)."""
    return (o[0] + length * math.cos(rad(yaw)), o[1] + length * math.sin(rad(yaw)))


def to_local(o, yaw, p):
    dx, dz = p[0] - o[0], p[1] - o[1]
    c, s = math.cos(rad(yaw)), math.sin(rad(yaw))
    return (o[0] + dx * c + dz * s, o[1] - dx * s + dz * c)


def arc(a, b, hub, dip, n=7):
    """From a to b, sagging towards hub in the middle: the scalloped edge of a bat's wing."""
    out = []
    for i in range(n + 1):
        t = i / n
        x, z = a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t
        k = dip * math.sin(math.pi * t)
        out.append((x + (hub[0] - x) * k, z + (hub[1] - z) * k))
    return out


class Wing:
    """
    shoulder (x, y, z); arm and fore: (length, yaw); fingers: [(length, yaw), ...] from the leading one back;
    hip: (x, z) where the skin meets the flank. All yaw angles are for the open wing.
    """

    def __init__(self, m, shoulder, arm, fore, fingers, hip, bone=1.8, dip=0.17, claw=True, feathers=None, web=True, prefix="right_wing",
                 fold=None, squash=0.42, drape=0.6, drape2=0.06, membrane="web"):
        self.m, self.arm, self.fore, self.fingers = m, arm, fore, fingers
        self.fold = dict(dict(arm=-24, fore=-170, first=9, spread=6, lean=10, flare=5), **(fold or {}))
        self.squash, self.drape, self.drape2 = squash, drape, drape2
        P = prefix
        self.names = dict(arm=P, fore=P.replace("wing", "forearm"), web1=P.replace("wing", "arm_web"), web2=P.replace("wing", "fore_web"),
                          fingers=[P.replace("wing", "finger") + str(k + 1) for k in range(len(fingers))])
        N = self.names
        sx, sy, sz = shoulder
        S = (sx, sz)
        E = spot(S, *arm)
        W = spot(E, *fore)
        tips = [spot(W, *f) for f in fingers]
        B = hip
        n = len(fingers)

        def bone_cubes(name, x, length, th0, th1, pieces):
            for k in range(pieces):
                t = (k + 0.5) / pieces
                th = th0 + (th1 - th0) * t
                m.cube(name, [x + length * k / pieces - 0.2, sy - th / 2, sz - th / 2], [length / pieces + 0.4, th, th], "wingbone")

        # Every segment is modelled pointing straight out along +x and turned into place by its bone, so the joints
        # sit one after the other on that line: elbow at ex, wrist at wx.
        ex, wx = sx + arm[0], sx + arm[0] + fore[0]
        self.joints = (sx, ex, wx, sy, sz)
        m.bone(N["arm"], "body", [sx, sy, sz], [0, -arm[1], 0])
        bone_cubes(N["arm"], sx, arm[0], bone * 1.35, bone * 1.1, 2)
        m.bone(N["fore"], N["arm"], [ex, sy, sz], [0, -(fore[1] - arm[1]), 0])
        bone_cubes(N["fore"], ex, fore[0], bone * 1.05, bone * 0.85, 2)
        for k, (L, yaw) in enumerate(fingers):
            name = N["fingers"][k]
            m.bone(name, N["fore"], [wx, sy, sz], [0, -(yaw - fore[1]), 0])
            bone_cubes(name, wx, L, bone * (0.8 if k else 0.95), bone * 0.4, 3)
        if claw:
            m.cube(N["fingers"][0], [wx - 0.5, sy, sz - 1.6 - bone * 0.4], [1.0, 1.0, 2.0], "claw", pivot=[wx, sy, sz], rot=[-20, 0, 0])

        def panel(name, o, yaw, x, poly, edge, hub, **data):
            loc = lambda p: (lambda q: (q[0] - o[0] + x, q[1] - o[1] + sz))(to_local(o, yaw, p))
            pl, el, hl = [loc(p) for p in poly], [loc(p) for p in edge], loc(hub)
            # a hair larger than it should be, so neighbouring panels overlap instead of showing sky between them
            cx, cz = sum(p[0] for p in pl) / len(pl), sum(p[1] for p in pl) / len(pl)
            pl = [(px + (px - cx) * 0.7 / max(1, math.dist((px, pz), (cx, cz))), pz + (pz - cz) * 0.7 / max(1, math.dist((px, pz), (cx, cz)))) for px, pz in pl]
            x0, x1 = min(p[0] for p in pl), max(p[0] for p in pl)
            z0, z1 = min(p[1] for p in pl), max(p[1] for p in pl)
            m.cube(name, [x0, sy - 0.5, z0], [x1 - x0, 1, z1 - z0], membrane, inflate=-0.38, skip=("north", "south", "east", "west"),
                   poly=pl, edge=el, hub=hl, reach=max(math.dist(hl, p) for p in el), **data)

        if web:
            last = tips[-1]
            M = (last[0] * 0.5 + B[0] * 0.5, last[1] * 0.5 + B[1] * 0.5)
            M = (M[0] + (E[0] - M[0]) * 0.12, M[1] + (E[1] - M[1]) * 0.12)
            for k in range(n - 1):
                e = arc(tips[k], tips[k + 1], W, dip)
                panel(N["fingers"][k], W, fingers[k][1], wx, [W] + e, e, W, k=k)
            m.bone(N["web2"], N["fore"], [ex, sy, sz])
            e = arc(tips[-1], M, E, dip * 0.6)
            panel(N["web2"], E, fore[1], ex, [E, W] + e, e, E, k=n)
            m.bone(N["web1"], N["arm"], [sx, sy, sz])
            e = arc(M, B, E, dip * 0.4)
            panel(N["web1"], S, arm[1], sx, [S, E] + e, e, S, k=n + 1)
        if feathers:
            m.bone(N["web2"], N["fore"], [ex, sy, sz])
            m.bone(N["web1"], N["arm"], [sx, sy, sz])
            feathers(self, m)
        left = lambda s: "left_" + s[6:]
        m.mirror_bone(N["arm"], left(N["arm"]), "body")
        m.mirror_bone(N["fore"], left(N["fore"]), left(N["arm"]))
        for f in N["fingers"]:
            m.mirror_bone(f, left(f), left(N["fore"]))
        if N["web1"] in m.by_name:
            m.mirror_bone(N["web1"], left(N["web1"]), left(N["arm"]))
            m.mirror_bone(N["web2"], left(N["web2"]), left(N["fore"]))

    # ---- poses (right side only; `mirrored` adds the left)
    def folded(self, breathe=0.0, length=4.0):
        f, N = self.fold, self.names
        ln, fl = rad(f["lean"]), rad(f["flare"])
        e1 = (math.sin(fl), 0.0, math.cos(fl))                 # along the arm: backwards, a touch outwards
        e3 = (math.sin(ln), -math.cos(ln), 0.0)                # trailing edge: down, a touch outwards
        dot = sum(a * b for a, b in zip(e1, e3))
        e3 = tuple(b - a * dot for a, b in zip(e1, e3))
        k = math.sqrt(sum(v * v for v in e3))
        e3 = tuple(v / k for v in e3)
        e2 = (e3[1] * e1[2] - e3[2] * e1[1], e3[2] * e1[0] - e3[0] * e1[2], e3[0] * e1[1] - e3[1] * e1[0])
        F = [[e1[i], e2[i], e3[i]] for i in range(3)]
        a = rad(f["arm"])
        R = [[math.cos(a), 0, -math.sin(a)], [0, 1, 0], [math.sin(a), 0, math.cos(a)]]
        FR = [[sum(F[i][q] * R[q][j] for q in range(3)) for j in range(3)] for i in range(3)]
        ex = euler(FR)
        rest = self.arm[1]
        arm = [ex[0], ex[1] + rest, ex[2]]
        d = {N["arm"]: {"rotation": wave(length, breathe, 2, base=arm) if breathe else const(arm)},
             N["fore"]: {"rotation": const([0, -(f["fore"] - f["arm"]) + (self.fore[1] - self.arm[1]), 0])}}
        for k, name in enumerate(N["fingers"]):
            to = f["first"] + f["spread"] * k
            d[name] = {"rotation": const([0, -(to - f["fore"]) + (self.fingers[k][1] - self.fore[1]), 0]), "scale": const([1, 1, self.squash])}
        if N["web1"] in self.m.by_name:
            d[N["web1"]] = {"scale": const([1, 1, self.drape])}
            d[N["web2"]] = {"scale": const([1, 1, self.drape2])}
        return d

    def pose(self, up, bend=0.0, close=0.0, sweep=0.0, curl=0.0):
        """One moment of flight: up/bend in degrees above level, close 0..1 pulls the wing in, curl lifts the finger tips."""
        N = self.names
        d = {N["arm"]: [0, -(24 * close + sweep), -up], N["fore"]: [0, 40 * close, -bend]}
        n = len(N["fingers"])
        for k, name in enumerate(N["fingers"]):
            tight = 38 * close * (1 - 0.55 * k / max(1, n - 1))
            d[name] = [0, -tight, -curl * (1 - 0.25 * k)]
        return d

    def static(self, up, bend=0, close=0, sweep=0, curl=0, ripple=0, length=1.0):
        d = {}
        for k, (b, v) in enumerate(self.pose(up, bend, close, sweep, curl).items()):
            d[b] = {"rotation": wave(length, ripple * (0.5 + 0.35 * k), 2, phase=0.1 * k, base=v) if ripple else const(v)}
        return d

    def flap(self, length, up, down, sweep=0, close=0.75, whip=1.0, lift=6):
        """A full beat: the arm leads, the hand follows, and the wing half closes on the way back up."""
        frames, n = {}, 14

        def stroke(ph):
            ph %= 1.0
            return math.cos(math.pi * ph / 0.44) if ph < 0.44 else -math.cos(math.pi * (ph - 0.44) / 0.56)

        for i in range(n + 1):
            ph = i / n
            s, s2, s3 = stroke(ph), stroke(ph - 0.09), stroke(ph - 0.19)
            ang = down + (up - down) * (s + 1) / 2
            bend = (up - down) * 0.42 * (s2 - s) * whip
            curl = (up - down) * 0.34 * (s3 - s2) * whip + lift * (0.4 + 0.6 * max(0, -s))
            rise = max(0.0, math.sin(math.pi * (ph - 0.44) / 0.56)) if ph > 0.44 else 0.0
            for b, v in self.pose(ang, bend, close * rise, sweep - 8 * max(0, s) + 6 * rise, curl).items():
                frames.setdefault(b, []).append((length * ph, v))
        return {b: {"rotation": kf(*f, easing="linear")} for b, f in frames.items()}


def feather_fan(rows):
    """
    Feathers instead of skin. rows: list of (bone key, count, (length first, last), (yaw first, last), width, layer).
    bone key: 'f1'.. for a finger, 'fore', 'arm'. Yaw is measured in the open wing, like everything else.
    """
    def build(wing, m):
        sx, ex, wx, y, z = wing.joints
        for key, count, (l0, l1), (y0, y1), width, layer in rows:
            if key == "arm":
                name, x, base, length = wing.names["web1"], sx, wing.arm[1], wing.arm[0]
            elif key == "fore":
                name, x, base, length = wing.names["web2"], ex, wing.fore[1], wing.fore[0]
            else:
                k = int(key[1:]) - 1
                name, x, base, length = wing.names["fingers"][k], wx, wing.fingers[k][1], wing.fingers[k][0] * 0.55
            for i in range(count):
                t = (i + 0.5) / count
                at = x + length * ((1 - t) * 0.95)
                L = l0 + (l1 - l0) * t
                yaw = y0 + (y1 - y0) * t - base
                pv = [at, y, z]
                m.cube(name, [at, y - 0.5 - layer * 0.45 + 0.03 * i, z - width / 2], [L, 1, width], "feather", pivot=pv, rot=[0, -yaw, 0],
                       inflate=-0.4, skip=("north", "south", "east", "west"), layer=layer, i=i)
    return build


def tack(m, y, half, z, length, belly, seat=(5.0, 6.0), neck=None, muzzle=None, garland=None):
    """
    The saddle, saddlebags and (for a dragon in trouble) ropes. They are part of every model but painted into textures
    of their own, so they only show when the game draws those. y = top of the back, half = half width there.
    """
    m.bone("saddle", "body", [0, y, z])
    w = half * 2 + 0.9
    m.cube("saddle", [-w / 2, y - 0.5, z - length / 2], [w, 1.0, length], "cloth", drape=False)
    m.pair("saddle", [half + 0.05, y - (y - belly) * 0.52, z - length / 2 + 0.5], [0.7, (y - belly) * 0.52, length - 1], "cloth", drape=True)
    s = seat[0]
    m.cube("saddle", [-s / 2, y + 0.4, z - seat[1] / 2], [s, 1.2, seat[1]], "leather")
    m.cube("saddle", [-s / 2 + 0.6, y + 1.2, z - seat[1] / 2 - 0.4], [s - 1.2, 1.6, 1.4], "leather", trim=True)
    m.cube("saddle", [-s / 2 - 0.2, y + 1.2, z + seat[1] / 2 - 1.0], [s + 0.4, 2.4, 1.4], "leather", trim=True)
    for dz in (-length * 0.28, length * 0.3):
        m.cube("saddle", [-w / 2 - 0.35, belly - 0.45, z + dz - 0.6], [w + 0.7, y - belly + 1.0, 1.2], "leather", strap=True, skip=("up",))
    m.pair("saddle", [half + 0.7, y - (y - belly) * 0.95, z - 0.4], [0.5, (y - belly) * 0.6, 0.9], "leather", strap=True)
    m.pair("saddle", [half + 0.5, y - (y - belly) * 1.05, z - 1.1], [1.1, 0.8, 2.2], "leather", trim=True)
    m.pair("saddle", [half + 0.7, y - 4.6, z + length / 2 + 0.2], [2.6, 4.2, 4.6], "bag")
    m.pair("saddle", [half + 0.5, y - 2.0, z + length / 2], [3.1, 1.6, 5.0], "bag", flap=True)
    m.cube("saddle", [-w / 2, y - 0.2, z + length / 2 + 1.4], [w, 0.8, 1.4], "bag", flap=True)
    m.cube("saddle", [-3.4, y + 0.5, z + length / 2 + 0.4], [6.8, 2.4, 2.4], "bag", roll=True)
    # ropes
    for dz in (-length * 0.42, length * 0.05, length * 0.5):
        m.cube("saddle", [-w / 2 - 0.6, belly - 0.8, z + dz], [w + 1.2, y - belly + 1.8, 1.0], "rope", pivot=[0, y, z + dz], rot=[7 if dz > 0 else -7, 0, 0])
    for spec in (neck, muzzle):
        if spec:
            bone, yy, zz, ww, hh = spec
            m.cube(bone, [-ww / 2 - 0.4, yy - hh / 2 - 0.4, zz], [ww + 0.8, hh + 0.8, 1.1], "rope")
            m.cube(bone, [-ww / 2 - 0.3, yy - hh / 2 - 0.3, zz + 2.0], [ww + 0.6, hh + 0.6, 1.0], "rope")
    # flowers: a ring of leaves, and blossoms all the way round it. (bone, y, z, w, h, x)
    for bone, yy, zz, ww, hh, xx in garland or [(*neck, 0)]:
        zz += 0.6
        m.cube(bone, [xx - ww / 2 - 0.55, yy - hh / 2 - 0.75, zz], [ww + 1.1, hh + 1.3, 1.5], "flower", leaf=True)
        n = max(9, round((ww + hh) * 0.95))
        for k in range(n):
            a, big = 2 * math.pi * (k + 0.5) / n, 1.9 if k % 3 else 2.3
            x, y_ = xx + math.sin(a) * (ww / 2 + 0.55), yy - 0.1 + math.cos(a) * (hh / 2 + 0.6)
            m.cube(bone, [x - big / 2, y_ - big / 2, zz + 0.75 - big / 2 + (0.35 if k % 2 else -0.35)], [big, big, big], "flower", blossom=k,
                   pivot=[x, y_, zz + 0.75], rot=[0, 0, -math.degrees(a) + (12 if k % 2 else -10)])


# ======================================================================== painting
class Base(Painter):
    """Shared styles. A species sets self.p (palette) and can override pattern()/any style."""
    p = {}
    OVERLAY = ("cloth", "leather", "bag", "rope", "flower")

    # ---- hide
    def level(self, c, f, fx, fy):
        """0 at the top of the body part, 1 at the bottom, however many slices it is made of."""
        yr = c.data.get("yr")
        if not yr:
            return fy
        y = cube_pos(c, f, fx, fy)[1]
        return max(0.0, min(1.0, (yr[1] - y) / max(0.1, yr[1] - yr[0])))

    def hide_color(self, c, f, fx, fy, i, j):
        p = self.p
        t = self.level(c, f, fx, fy)
        if c.data.get("limb"):
            col = mix(p["dark"], p["hide"], 0.35 + fy * 0.9)
            if f == "south":
                col = shade(col, 0.88)
        elif f == "up":
            col = p["dark"] if t < 0.3 else mix(p["dark"], p["hide"], t * 1.4)
        elif f == "down":
            col = p["belly"] if t > 0.6 else p["hide"]
        else:
            col = mix(p["dark"], p["hide"], min(1.0, t * 2.4))
            col = mix(col, p.get("under", p["hide"]), max(0.0, (t - 0.6) * 2.2))
            if t > 0.86:
                col = mix(col, p["belly"], 0.75)
        return shade(col, self.scales(i, j, 0.88) * self.noise(0.05))

    def pattern(self, c, f, fx, fy, i, j, w, h, col):
        return col, None

    def style_hide(self, c, f, fx, fy, i, j, w, h):
        col = mark(self.hide_color(c, f, fx, fy, i, j), self.p.get("marks"), c, f, fx, fy, mix)
        if f == "down" and c.data.get("core") and c.data.get("slice") is not None and j == 0:
            col = shade(self.p["belly"], 0.8)                              # belly scutes
        return self.pattern(c, f, fx, fy, i, j, w, h, col)

    def style_lid(self, c, f, fx, fy, i, j, w, h):
        return shade(mix(self.p["dark"], self.p["hide"], 0.4), (0.8 if j == h - 1 else 1.0) * self.noise(0.04))

    def style_belly(self, c, f, fx, fy, i, j, w, h):
        k = 0.86 if j % 3 == 0 else 1.0
        return shade(self.p["belly"], k * self.noise(0.05))

    def style_plate(self, c, f, fx, fy, i, j, w, h):
        edge = i == 0 or j == 0 or i == w - 1 or j == h - 1
        col = shade(self.p.get("plate", self.p["dark"]), (1.18 if edge else 1.0) * self.noise(0.06))
        col = mark(col, self.p.get("marks"), c, f, fx, fy, lambda a, b, t: mix(a, shade(b, 0.9), t * 0.8))
        return self.pattern(c, f, fx, fy, i, j, w, h, col)

    def style_horn(self, c, f, fx, fy, i, j, w, h):
        lo, hi = c.data.get("t", (0.0, 1.0))                                # where along the whole horn this piece sits
        t = lo + (hi - lo) * ((fx if f in ("east", "west") else fy) if c.data.get("along") == "z" else (1 - fy if f not in ("up", "down") else 0.5))
        ring = 0.86 if (j if c.data.get("along") != "z" else i) % 3 == 0 else 1.0
        return shade(mix(self.p["horn"], self.p.get("horn_tip", (240, 236, 220)), t), ring * self.noise(0.04))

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
        return shade((236, 230, 212), self.noise(0.04))

    def style_mouth(self, c, f, fx, fy, i, j, w, h):
        return shade(self.p.get("mouth", (120, 40, 50)), self.noise(0.05))

    def style_tongue(self, c, f, fx, fy, i, j, w, h):
        return shade(mix(self.p.get("mouth", (120, 40, 50)), (230, 110, 120), 0.6), self.noise(0.05))

    def style_wingbone(self, c, f, fx, fy, i, j, w, h):
        return shade(self.p.get("wingbone", self.p["dark"]), (1.12 if f == "up" else 0.95) * self.noise(0.06))

    def style_eye(self, c, f, fx, fy, i, j, w, h):
        """Side-facing eye: iris with a slit pupil and a spark of light. Glows."""
        if f in ("east", "west"):
            iris = self.p["eye"]
            if self.p.get("pupil", True) and i == w // 2 and h > 1:
                return (16, 14, 18), (30, 26, 30)
            if j == 0 and i == 0 and h > 2:
                return (255, 255, 255), (255, 255, 255)
            return shade(iris, 1.15 - 0.3 * fy), iris
        return shade(self.p["eye"], 0.8), shade(self.p["eye"], 0.7)

    def style_dark(self, c, f, fx, fy, i, j, w, h):
        return shade(self.p["dark"], 0.6 * self.noise(0.05))

    def style_glowline(self, c, f, fx, fy, i, j, w, h):
        g = self.p["glow"]
        return shade(g, 0.9), g

    # ---- wings
    def style_web(self, c, f, fx, fy, i, j, w, h):
        """A panel of wing skin, cut to its polygon, thinner and lighter toward the trailing edge, with veins from the joint."""
        if f not in ("up", "down"):
            return None
        x, _, z = cube_pos(c, f, fx, fy)
        if c.data.get("mirrored"):
            x = -x
        if not inside(c.data["poly"], x, z):
            return None
        hx, hz = c.data["hub"]
        r, a = math.hypot(x - hx, z - hz), math.atan2(z - hz, x - hx)
        t = min(1.0, r / c.data["reach"])
        ed = edge_distance(c.data["edge"], x, z)
        p = self.p
        col = mix(p["membrane"], p.get("membrane_edge", p["membrane"]), t ** 1.5)
        vein = abs(math.sin(a * 9 + math.sin(r * 0.35) * 0.5)) < 0.13 + 0.05 / (0.3 + t) and t > 0.15
        if vein:
            col = mix(col, p.get("wingbone", p["dark"]), 0.35)
        if ed < 0.9:
            col = mix(col, p.get("wingbone", p["dark"]), 0.45)
        if f == "down":
            col = shade(col, 1.12)
        return self.web_pattern(c, f, x, z, t, ed, i, j, shade(col, self.noise(0.035)))

    def web_pattern(self, c, f, x, z, t, ed, i, j, col):
        return col

    def style_feather(self, c, f, fx, fy, i, j, w, h):
        """One long feather, quill at the shoulder end, rounded tip."""
        if f not in ("up", "down"):
            return None
        ax = 1 - fx if c.data.get("mirrored") else fx
        side = abs(fy - 0.5) * 2
        if ax > 0.82 and side > 1 - (ax - 0.82) / 0.18 * 0.95:
            return None
        if ax < 0.1 and side > 0.6:
            return None
        p = self.p
        col = mix(p["membrane"], p.get("membrane_edge", p["membrane"]), ax ** 1.3)
        if c.data.get("layer"):
            col = mix(col, p.get("under", p["hide"]), 0.35)
        if h > 2 and j == h // 2:
            col = mix(col, p.get("wingbone", p["dark"]), 0.4)
        elif (i + (j if fy < 0.5 else h - j)) % 3 == 0:
            col = shade(col, 0.93)
        if c.data.get("i", 0) % 2:
            col = shade(col, 0.95)
        if ax > 0.8 and p.get("feather_tip"):
            col = mix(col, p["feather_tip"], 0.8)
        return self.feather_pattern(c, f, ax, fy, i, j, w, h, shade(col, self.noise(0.03)))

    def feather_pattern(self, c, f, ax, fy, i, j, w, h, col):
        return col

    # ---- fins
    def style_fin(self, c, f, fx, fy, i, j, w, h):
        """Upright fin (crest, sail, ear): solid on the side faces, cut into points along the top."""
        if f not in ("east", "west"):
            return None
        waves = c.data.get("waves", 2)
        top = 0.12 + 0.3 * abs(math.sin(math.pi * fx * waves))
        lean = c.data.get("taper")
        if lean == "back":
            top = max(top * 0.6, 0.9 * (1 - fx) ** 1.4)
        elif lean == "front":
            top = max(top * 0.6, 0.9 * fx ** 1.4)
        elif lean == "both":
            top = max(top * 0.6, 1 - math.sin(math.pi * min(1, max(0, fx))) ** 0.7)
        if fy < top:
            return None
        col = mix(self.p.get("fin", self.p["membrane"]), self.p.get("fin_edge", self.p["belly"]), 1 - fy)
        ray = (i + (h - j) // 3) % 3 == 0
        if ray:
            col = mix(col, self.p["dark"], 0.35)
        g = self.p.get("fin_glow")
        if g and ray and fy < top + 0.3:
            return col, g
        return shade(col, self.noise(0.05))

    def style_fin_flat(self, c, f, fx, fy, i, j, w, h):
        """A flat tail fin seen from above: a swept triangle that glows at its trailing tip."""
        if f not in ("up", "down"):
            return None
        ax = 1 - fx if c.data.get("mirrored") else fx
        lead, trail = 0.62 * ax ** 1.3, 0.55 + 0.45 * ax ** 0.7
        if fy < lead or fy > trail:
            return None
        col = mix(self.p.get("fin", self.p["membrane"]), self.p.get("fin_edge", self.p["belly"]), ax)
        if (i + j) % 4 == 0:
            col = mix(col, self.p["dark"], 0.25)
        if fy > trail - 0.14 and self.p.get("fin_glow"):
            return col, self.p["fin_glow"]
        return col

    def style_crystal(self, c, f, fx, fy, i, j, w, h):
        """Ice, quartz or lightning: pale, glowing along its edges and tip."""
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

    def style_fur(self, c, f, fx, fy, i, j, w, h):
        """A tuft: combed strands with a ragged lower edge."""
        if f in ("north", "south", "east", "west") and fy > 0.7 and (i * 7 + int(fy * h) * 3) % 3 == 0:
            return None
        col = mix(self.p.get("fur", self.p["belly"]), self.p.get("fur_tip", self.p["hide"]), fy * 0.8)
        return shade(col, (0.9 if i % 2 else 1.04) * self.noise(0.05))

    # ---- things people put on dragons: not in the skin, each in its own texture (see Painter.overlay)
    def style_cloth(self, *a):
        return None
    style_leather = style_bag = style_rope = style_flower = style_cloth

    def over_cloth(self, c, f, fx, fy, i, j, w, h):
        """The blanket is painted in greys; the game dyes it."""
        k = 0.9 + 0.08 * ((i + j) % 2)
        if c.data.get("drape"):
            if f not in ("east", "west"):
                return shade((200, 200, 200), 0.8)
            if fy > 0.86 and (i % 2 == 0):
                return None                                                  # fringe
            if 0.62 < fy < 0.74 or i in (0, w - 1):
                k = 1.18
            elif abs(fx - 0.5) + abs(fy - 0.36) < 0.2:
                k = 1.2
        elif i in (0, w - 1) or j in (0, h - 1):
            k = 1.18
        return shade((205, 205, 205), k)

    def over_leather(self, c, f, fx, fy, i, j, w, h):
        base = (104, 62, 38)
        if c.data.get("strap"):
            if f in ("north", "south"):
                edge = i in (0, w - 1) or j in (0, h - 1)
                return shade((78, 46, 30), self.rng.uniform(0.94, 1.06)) if edge else None
            return shade((78, 46, 30), 1.1 if (i + j) % 4 else 0.85)
        if c.data.get("trim"):
            return (214, 176, 92) if j == 0 and f != "down" else shade(base, 0.85 * self.rng.uniform(0.95, 1.05))
        stitch = f == "up" and (i in (0, w - 1)) and j % 2 == 0
        return (196, 160, 110) if stitch else shade(base, self.rng.uniform(0.94, 1.08))

    def over_bag(self, c, f, fx, fy, i, j, w, h):
        if c.data.get("roll"):
            return shade((150, 128, 96), 0.8 if i % 4 == 0 else self.rng.uniform(0.95, 1.05))
        base = (122, 78, 46) if not c.data.get("flap") else (92, 56, 34)
        if c.data.get("flap") and f in ("east", "west") and i == w // 2:
            return (224, 188, 104)
        return shade(base, self.rng.uniform(0.92, 1.08))

    def over_rope(self, c, f, fx, fy, i, j, w, h):
        if f in ("north", "south") and w > 2 and h > 2 and 0 < i < w - 1 and 0 < j < h - 1:
            return None
        return shade((186, 158, 108), 0.78 if (i + j) % 3 == 0 else 1.0)

    def over_flower(self, c, f, fx, fy, i, j, w, h):
        if c.data.get("leaf"):
            if f in ("north", "south") and 0 < i < w - 1 and 0 < j < h - 1 or self.rng.random() < 0.12:
                return None
            return shade(((74, 122, 58), (98, 146, 70), (58, 100, 52))[(i * 2 + j) % 3], self.rng.uniform(0.92, 1.08))
        petal, eye = (((236, 92, 80), (250, 214, 110)), ((250, 250, 244), (246, 200, 72)), ((246, 196, 64), (150, 92, 40)),
                      ((112, 142, 226), (250, 244, 214)), ((240, 150, 190), (255, 236, 180)))[c.data["blossom"] % 5]
        if w > 1 and h > 1 and (i in (0, w - 1)) and (j in (0, h - 1)) and w > 2 and h > 2:
            return None                                                      # round corners
        if f in ("up", "north") and i == w // 2 and j == h // 2:
            return eye
        return shade(petal, 0.86 if (i + j) % 2 else 1.06)


# ======================================================================== movement
class Anim:
    """Builds every animation for one species from its bones, its wings and a handful of personality numbers."""

    def __init__(self, m, wings, necks, tails, P):
        self.m, self.wings, self.necks, self.tails, self.P = m, wings, necks, tails, P
        self.legs = [b.name[:-4] for b in m.bones if b.name.endswith("_leg")]
        self.lids = [b.name for b in m.bones if b.name.startswith("lids")]
        self.heads = [b.name for b in m.bones if b.name in ("head", "head2")]
        self.jaws = [b.name for b in m.bones if b.name in ("jaw", "jaw2")]

    # ---- pieces
    def tail(self, length, amp, axis=1, growth=None, lag=None, base=None):
        growth = self.P.get("tail_growth", 1.25) if growth is None else growth
        lag = self.P.get("tail_lag", 0.12) if lag is None else lag
        return {t: {"rotation": wave(length, amp * growth ** k, axis, phase=lag * (k + 1), base=list(base[k]) if base else None)}
                for k, t in enumerate(self.tails)}

    def neck(self, length, amp, axis=None, lag=None, base=None):
        axis = self.P.get("neck_axis", 0) if axis is None else axis
        lag = self.P.get("neck_lag", 0.1) if lag is None else lag
        return {n: {"rotation": wave(length, amp, axis, phase=lag * k, base=list(base[k]) if base else None)} for k, n in enumerate(self.necks)}

    def bend(self, *rows):
        """Pose the neck: one (x, y, z) shared out over however many bones it has, per keyframe (t, vector)."""
        k = len(self.necks) or 1
        if self.P.get("two_heads"):
            k = 1
        return {n: {"rotation": kf(*[(t, [v / k for v in vec]) for t, vec in rows])} for n in self.necks}

    def folded(self, breathe=0.0, length=4.0):
        return mirrored(merge(*[w.folded(breathe, length) for w in self.wings]))

    def legs_pose(self, front, back):
        """front/back: ((leg), (shin), (foot)) x-turns."""
        d = {}
        for l in self.legs:
            for part, v in zip(("_leg", "_shin", "_foot"), front if l.startswith("front") else back):
                d[l + part] = {"rotation": const(v if isinstance(v, (list, tuple)) else [v, 0, 0])}
        return self.fix_sides(d)

    @staticmethod
    def fix_sides(d):
        for b, ch in d.items():
            if "_left_" in b and "rotation" in ch:
                for f in ch["rotation"].values():
                    f["vector"] = [f["vector"][0], -f["vector"][1], -f["vector"][2]]
        return d

    def gait(self, length, swing, lift, pairs, foot=0.6):
        """Each leg swings, folds at the knee as it comes forward, and keeps its foot level."""
        d, n = {}, 12
        for l in self.legs:
            ph0 = pairs[l]
            A, B, C = [], [], []
            for i in range(n + 1):
                t = i / n
                a = 2 * math.pi * (t - ph0)
                s = swing * math.sin(a)                           # + = back
                up = max(0.0, -math.cos(a)) * lift                # folds while it travels forward
                A.append((length * t, [s - up * 0.25, 0, 0]))
                B.append((length * t, [up, 0, 0]))
                C.append((length * t, [-(s + up * 0.75) * foot, 0, 0]))
            d[l + "_leg"] = {"rotation": kf(*A, easing="linear")}
            d[l + "_shin"] = {"rotation": kf(*B, easing="linear")}
            d[l + "_foot"] = {"rotation": kf(*C, easing="linear")}
        return d

    def shut(self, bones, *times):
        return {b: {"scale": kf(*times)} for b in bones}

    def jaw(self, *rows):
        return {j: {"rotation": kf(*[(t, [a, 0, 0]) for t, a in rows])} for j in self.jaws}

    def nod(self, *rows):
        return {h: {"rotation": kf(*rows)} for h in self.heads}

    # ---- the whole set
    def build(self):
        P = self.P
        ex = lambda key, L: P.get(key, lambda a, L: {})(self, L)
        out = {}

        def put(name, L, bones, once=False):
            bones = {b: ch for b, ch in bones.items() if b in self.m.by_name}
            out["animation.dragon." + name] = {"loop": True, "animation_length": L, "bones": bones} if not once \
                else {"animation_length": L, "bones": bones}

        rest, fly_neck = P.get("neck_rest"), P.get("neck_fly")
        # a neck that stretches forward to fly takes the head down with it, so the head has to look back up
        level = {h: {"rotation": const([-0.9 * (fly_neck[0][0] if P.get("two_heads") else sum(v[0] for v in fly_neck)) if fly_neck else 0, 0, 0])} for h in self.heads}
        il, br = P.get("idle_len", 4.0), P.get("breath", 0.02)
        look, tilt = P.get("look", 8), P.get("tilt", 0)
        put("idle", il, merge(
            {"body": {"scale": kf((0, [1, 1, 1]), (il / 2, [1 + br, 1 + br * 1.4, 1]), (il, [1, 1, 1]))}},
            self.neck(il, P.get("neck_amp", 3), base=rest),
            {"head": {"rotation": kf((0, [0, 0, 0]), (il * 0.25, [0, look, tilt]), (il * 0.5, [-3, 0, 0]), (il * 0.75, [0, -look, -tilt]), (il, [0, 0, 0]))}},
            self.jaw((0, 0), (il * 0.82, 0), (il * 0.88, P.get("yawn", 10)), (il * 0.95, 0), (il, 0)),
            self.tail(il, P.get("tail_amp", 4), base=P.get("tail_rest")),
            self.folded(1.2, il), ex("idle_extra", il)))

        wl, sw = P.get("walk_len", 1.0), P.get("stride", 22)
        fr, fl, br_, bl = "front_right", "front_left", "back_right", "back_left"
        walk = {fr: 0.0, bl: 0.12, fl: 0.5, br_: 0.62}
        put("walk", wl, merge(
            {"body": {"position": wave(wl / 2, P.get("bob", 0.5), 1), "rotation": wave(wl, P.get("waddle", 2), 2)}},
            self.neck(wl / 2, 2, base=rest), self.tail(wl, P.get("tail_amp", 4) * 1.5, base=P.get("tail_rest")),
            self.folded(), self.gait(wl, sw, P.get("lift", 34), walk), ex("walk_extra", wl)))
        rl = P.get("run_len", wl * 0.62)
        run = {fr: 0.0, fl: 0.12, br_: 0.5, bl: 0.62}
        put("run", rl, merge(
            {"body": {"position": wave(rl, P.get("bob", 0.5) * 2.6, 1), "rotation": wave(rl, P.get("gallop", 6), 0, phase=0.2)}},
            self.neck(rl, 6, axis=0, base=fly_neck or rest), self.tail(rl, 5, axis=0, base=P.get("tail_fly")), level,
            self.folded(), self.gait(rl, sw * 1.7, P.get("lift", 34) * 1.6, run), ex("walk_extra", rl)))

        drop = P.get("sit_drop", 7)
        lie_f, lie_b = P.get("lie_front", (-62, -28, 88)), P.get("lie_back", (-46, 92, -48))
        put("sit", 4.0, merge(
            {"body": {"position": const([0, -drop, 0]), "scale": kf((0, [1, 1, 1]), (2, [1.02, 1.03, 1]), (4, [1, 1, 1]))}},
            self.legs_pose(lie_f, lie_b), self.neck(4.0, 1.5, base=P.get("neck_sit", rest)),
            self.tail(4.0, 2, base=P.get("tail_curl", [[0, 18, 0]] * len(self.tails))), self.folded(1.0, 4.0),
            self.nod((0, [6, 0, 0]), (2, [4, 6, 0]), (4, [6, 0, 0])), ex("sit_extra", 4.0)))
        nk = len(self.necks)
        curl = P.get("sleep_neck", [[14, 34, 0]] + [[8, 30, 0]] * (nk - 1))
        put("sleep", 6.0, merge(
            {"body": {"position": const([0, -drop, 0]), "rotation": const([0, 0, P.get("sleep_roll", 3)]),
                      "scale": kf((0, [1, 1, 1]), (3, [1.03, 1.05, 1]), (6, [1, 1, 1]))}},
            self.legs_pose(P.get("sleep_front", lie_f), lie_b), self.neck(6.0, 0.8, axis=0, base=curl),
            self.tail(6.0, 1, base=P.get("sleep_tail", [[0, 30, 0]] * len(self.tails))), self.folded(0.8, 6.0),
            self.nod((0, P.get("sleep_head", [10, 12, 6])), (6, P.get("sleep_head", [10, 12, 6]))),
            self.shut(self.lids, (0, [1, 1, 1]))))

        tuck = self.legs_pose(P.get("tuck_front", (34, -72, 50)), P.get("tuck_back", (62, 26, 34)))
        fl = P.get("flap_len", 0.7)
        up, dn = P.get("flap_up", 50), P.get("flap_down", -38)
        flap = lambda L, u, d, **k: mirrored(merge(*[w.flap(L, u, d, **k) for w in self.wings]))
        still = lambda **k: mirrored(merge(*[w.static(**k) for w in self.wings]))
        put("fly", fl, merge(
            tuck, level, self.neck(fl, 1.8, axis=0, base=fly_neck), self.tail(fl, P.get("tail_amp", 4) * 0.7, axis=0, base=P.get("tail_fly")),
            flap(fl, up, dn, whip=P.get("whip", 1.0)),
            {"body": {"position": kf((0, [0, 0.9, 0]), (fl * 0.44, [0, -0.9, 0]), (fl, [0, 0.9, 0])),
                      "rotation": kf((0, [1.5, 0, 0]), (fl * 0.44, [-2.5, 0, 0]), (fl, [1.5, 0, 0]))}}, ex("fly_extra", fl)))
        gl = 3.0
        put("glide", gl, merge(
            tuck, level, self.neck(gl, 1.0, base=fly_neck), self.tail(gl, P.get("tail_amp", 4) * 0.5, base=P.get("tail_fly")),
            still(up=P.get("glide_dihedral", 7), bend=P.get("glide_bend", -6), curl=P.get("glide_tip", 7), ripple=1.2, length=gl), ex("glide_extra", gl)))
        dl = 0.5
        put("dive", dl, merge(
            tuck, self.neck(dl, 0.5, base=[[-6, 0, 0]] + [[0, 0, 0]] * (nk - 1)), self.tail(dl, 1.5),
            still(up=P.get("dive_up", 14), bend=-8, close=P.get("dive_close", 1.25), sweep=26, curl=-4, ripple=1.6, length=dl)))
        hl = P.get("hover_len", 0.55)
        put("hover", hl, merge(
            self.legs_pose((14, -20, 20), (-6, 26, 10)), level, self.neck(hl, 2, axis=0, base=fly_neck), self.tail(hl, P.get("tail_amp", 4), axis=0, base=P.get("tail_hover")),
            flap(hl, 62, -26, sweep=-12, whip=P.get("whip", 1.0)),
            {"body": {"position": kf((0, [0, 1.1, 0]), (hl * 0.44, [0, -1.1, 0]), (hl, [0, 1.1, 0])), "rotation": const([-14, 0, 0])}}))

        # ---- once: these are added on top of whatever else it is doing, so they all start and end at "no change"
        RL = P.get("roar_len", 1.8)
        opening = lambda k: kf((0, [1, 1, 1]), (RL * 0.28, [1, 1, 1 / k]), (RL * 0.72, [1, 1, 1 / k]), (RL, [1, 1, 1]))
        flare = {}
        for w in self.wings:
            fold = {b: ch["rotation"]["0"]["vector"] for b, ch in w.folded().items() if "rotation" in ch}
            wide = w.pose(P.get("flare_up", 34), 6, 0.35, 10, 8)
            for b in fold:
                o = [y - x for x, y in zip(fold[b], wide.get(b, fold[b]))]  # how far to open from folded
                flare[b] = {"rotation": kf((0, [0, 0, 0]), (RL * 0.28, o), (RL * 0.72, [v + (3 if i == 2 else 0) for i, v in enumerate(o)]), (RL, [0, 0, 0]))}
                if b in w.names["fingers"]:
                    flare[b]["scale"] = opening(w.squash)
            if w.names["web1"] in self.m.by_name:
                flare[w.names["web1"]] = {"scale": opening(w.drape)}
                flare[w.names["web2"]] = {"scale": opening(w.drape2)}
        shout = lambda back, out_, chin: merge(
            self.bend((0, [0, 0, 0]), (RL * 0.2, [back, 0, 0]), (RL * 0.36, [out_, 0, 0]), (RL * 0.7, [out_ * 0.8, 0, 0]), (RL, [0, 0, 0])),
            self.nod((0, [0, 0, 0]), (RL * 0.2, [-8, 0, 0]), (RL * 0.36, [chin, 0, 0]), (RL * 0.45, [chin, 7, 3]), (RL * 0.55, [chin, -7, -3]), (RL * 0.7, [chin * 0.85, 0, 0]), (RL, [0, 0, 0])),
            self.jaw((0, 0), (RL * 0.24, 6), (RL * 0.36, P.get("gape", 38)), (RL * 0.7, P.get("gape", 38) * 0.85), (RL * 0.86, 0), (RL, 0)))
        put("roar", RL, merge(shout(-34, 12, -26), mirrored(flare)), once=True)
        put("roar_air", RL, shout(-20, 3, -22), once=True)
        put("blast", 0.5, merge(
            self.nod((0, [0, 0, 0]), (0.08, [2, 0, 0]), (0.18, [-15, 0, 0]), (0.5, [0, 0, 0])),
            self.jaw((0, 0), (0.08, P.get("gape", 38) * 0.7), (0.26, P.get("gape", 38) * 0.5), (0.5, 0))), once=True)
        put("land", 0.7, merge(
            {"root": {"position": kf((0, [0, 0, 0]), (0.14, [0, -min(3.2, drop * 0.5), 0]), (0.4, [0, 0.5, 0]), (0.7, [0, 0, 0]))}},
            self.bend((0, [0, 0, 0]), (0.16, [16, 0, 0]), (0.42, [-6, 0, 0]), (0.7, [0, 0, 0]))), once=True)
        sh = {"body": {"rotation": kf(*[(1.2 * i / 12, [0, 0, 0 if i in (0, 12) else (11 if i % 2 else -11) * math.sin(math.pi * i / 12)]) for i in range(13)], easing="linear")}}
        for k, t in enumerate(self.tails):
            sh[t] = {"rotation": kf(*[(1.2 * i / 12, [0, 0 if i in (0, 12) else (13 if (i + k) % 2 else -13), 0]) for i in range(13)], easing="linear")}
        put("shake", 1.2, merge(sh, self.nod(*[(1.2 * i / 12, [0, 0, 0 if i in (0, 12) else (24 if i % 2 else -24) * math.sin(math.pi * i / 12)]) for i in range(13)])), once=True)
        # claws: the legs come down out of the way they are carried in the air, open, close, and go back up
        reach = {}
        for l in self.legs:
            tuck = P.get("tuck_front", (34, -72, 50)) if l.startswith("front") else P.get("tuck_back", (62, 26, 34))
            k = 0.7 if l.startswith("front") else 1.0
            for part, deg, back in (("_leg", -tuck[0] * 0.95 * k, 0.75), ("_shin", -tuck[1] * k, 0.6), ("_foot", -tuck[2] * k, 1.35)):
                shut_ = deg + (34 if part == "_foot" else 0)
                reach[l + part] = {"rotation": kf((0, [0, 0, 0]), (0.16, [deg, 0, 0]), (0.26, [deg, 0, 0]), (0.36, [shut_ * back, 0, 0]), (0.7, [0, 0, 0]))}
        put("grab", 0.7, merge(reach, {"body": {"rotation": kf((0, [0, 0, 0]), (0.18, [-9, 0, 0]), (0.36, [5, 0, 0]), (0.7, [0, 0, 0]))}}), once=True)
        put("nuzzle", 3.2, merge(
            self.bend((0, [0, 0, 0]), (0.9, [P.get("reach", 26), 0, 0]), (2.4, [P.get("reach", 26), 0, 0]), (3.2, [0, 0, 0])),
            self.nod((0, [0, 0, 0]), (0.9, [-10, 0, 0]), (1.3, [-14, 0, 8]), (1.8, [-6, 0, -8]), (2.4, [-10, 0, 0]), (3.2, [0, 0, 0]))), once=True)
        put("stretch", 2.6, merge(
            {"body": {"rotation": kf((0, [0, 0, 0]), (0.8, [13, 0, 0]), (1.6, [13, 0, 0]), (2.6, [0, 0, 0]))}},
            self.bend((0, [0, 0, 0]), (0.8, [-34, 0, 0]), (1.6, [-38, 0, 0]), (2.6, [0, 0, 0])),
            self.jaw((0, 0), (0.8, 4), (1.2, P.get("gape", 38) * 0.8), (1.7, P.get("gape", 38) * 0.8), (2.1, 0), (2.6, 0))), once=True)

        # ---- one wing held out like a roof, for somebody sitting beside it. Only that wing: the rest goes on with what it was doing
        # (up, bend, curl) for each of them, measured lying down so that somebody 1.8 blocks tall fits under it with room to spare
        up, fall, tips = {"nightglide": (78, -60, -40), "cinderhorn": (34, -30, -28), "tidewyrm": (84, -60, -16), "rimeback": (70, -70, -16), "twinstorm": (66, -40, -52),
                          "thornquill": (78, -30, -28), "duneskate": (70, -60, -52), "mirehood": (84, -60, -40), "lumenmoth": (66, -20, -40)}.get(self.m.sid, (70, -60, -30))
        roof = dict(up=up, bend=fall, close=0.1, sweep=-12, curl=tips)
        out_wing = mirrored(merge(*[w.static(ripple=0.8, length=4.0, **roof) for w in self.wings[:1]]))
        open_ = {b: {"scale": const([1, 1, 1])} for w in self.wings[:1] for b in list(w.names["fingers"]) + [w.names["web1"], w.names["web2"]]}
        out_wing = merge(out_wing, mirrored(open_))
        shut_wing = mirrored(merge(*[w.folded(1.0, 4.0) for w in self.wings[:1]]))
        for side in ("right", "left"):
            put(f"roof_{side}", 4.0, {b: ch for b, ch in out_wing.items() if side in b})
            put(f"furl_{side}", 4.0, {b: ch for b, ch in shut_wing.items() if side in b})

        # ---- eyes, on a layer of their own
        bl_ = P.get("blink", 4.6)
        shut, open_ = [1, 1, 1], [1, 0.01, 1]
        put("blink", bl_, self.shut(self.lids, (0, open_), (bl_ * 0.6, open_), (bl_ * 0.6 + 0.09, shut), (bl_ * 0.6 + 0.2, open_),
                                    (bl_ * 0.93, open_), (bl_ * 0.93 + 0.08, shut), (bl_ * 0.93 + 0.18, open_), (bl_, open_)))
        put("eyes_shut", 1.0, self.shut(self.lids, (0, shut)))
        put("eyes_half", 1.0, self.shut(self.lids, (0, [1, 0.45, 1])))
        for name, (L, bones) in P.get("own_poses", lambda a: {})(self).items():  # whatever only this one does
            put(name, L, bones)
        for k, v in P.get("more", {}).items():
            put(k, *v(self))
        return {"format_version": "1.8.0", "animations": out}

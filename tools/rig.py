"""
rig: the anatomy and the movement every Skyborne dragon shares.

Wings have an upper arm, a forearm and fingers with skin stretched between them (or feathers), and they fold the way
a bat's do: elbow back, wrist forward, fingers together along the flank. Legs have knees, hocks and toes. A species
file (gen_dragons.py) only says how long, how thick and where.

Bones the game relies on: root, body, neck*, head*, jaw*, lids*, tail1..N, tail_end, {front,back}_{right,left}_leg /
_shin / _foot, {right,left}_wing / _forearm / _finger1..N / _arm_web / _fore_web, saddle.
"""
import cmath, math, os, sys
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


def eyes(m, head, corner, size, art, yaw=28, tilt=0, lids="lids", brow=None, cx=0.0):
    """
    A pair of eyes that look at you. Each one is a box set into the skull with its outer front edge towards you, and is
    painted round that edge, with the pupil on it: so there is one pupil, and it can be seen from the front, from the side and
    from everywhere in between. The lids are the same box a little larger, and come down from its top edge.

    corner: (x, y, z) of the lower end of that edge, on the right. size: (across the front, height, back along the side).
    art: one string per row, the front from the nose out, a "|" where the edge is, then the side towards the back (see style_gaze).
    brow: (roll, thickness, how far it hangs over the eye): the ridge above it, which is most of its expression. Roll > 0 frowns.
    cx: the middle of the head, for one that is not in the middle of the body; the corner counts from there.
    """
    (x, y, z), (w, h, d) = corner, size
    if lids not in m.by_name:
        m.bone(lids, head, [cx, y + h + 0.15, z])
    front, back = art[0].split("|")

    def add(bone, lo, dims, style, roll=0.0, px=None, **data):
        """lo: from the edge: how far in towards the nose, up, and back."""
        for s in (1, -1):
            ox = cx + s * (x - lo[0]) - (0 if s > 0 else dims[0])
            c = m.cube(bone, [ox, y + lo[1], z + lo[2]], dims, style, pivot=[cx + s * x, y + lo[1] + (dims[1] / 2 if roll else 0), z],
                       rot=[tilt, s * yaw, -s * roll], mirrored=s < 0, **data)
            if px:
                c.px = list(px)

    add(head, (w, 0, 0), [w, h, d], "gaze", px=(len(front), len(art), len(back)), art=art)
    add(head, (w - 0.1, -0.35, 0.18), [w - 0.25, h + 0.6, d - 0.3], "rim", px=(1, 1, 1))
    add(lids, (w + 0.1, -0.2, -0.2), [w + 0.3, h + 0.35, d + 0.35], "lid", px=(len(front), len(art), len(back)), lash=True)
    if brow:
        roll, thick, over = brow
        brows = lids.replace("lids", "brows")
        m.bone(brows, head, [cx, y + h, z])
        add(brows, (w + 0.4, h + 0.05 - over, -0.55), [w + 0.95, thick, d + 1.1], "brow", roll=roll)


def ear(m, head, pivot, cubes, name="right_ear"):
    """Whatever a head has that can prick up or droop: ears, a frill, feelers. cubes: (origin, size, style[, rotation]), on the right."""
    m.bone(name, head, pivot)
    for o, sz, st, *rot in cubes:
        kw = dict(waves=1, taper="back") if st == "fin" else {}
        m.cube(name, o, sz, st, pivot=[o[0] + sz[0] / 2, o[1], o[2]] if st == "fin" else pivot, rot=rot[0] if rot else None, **kw)
    m.mirror_bone(name, name.replace("right_", "left_"), head)


def same_px(m, a, b):
    """mirror_bone works out the pixels of a copy from its size; eyes have more than their size says."""
    for c, q in zip(m.by_name[a].cubes, m.by_name[b].cubes):
        q.px = list(c.px)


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
        if "droop" in f:                                       # laid out flat like a cloak instead: swept back with its top side up, tips to the ground
            dp = rad(f["droop"])
            e1 = (math.sin(fl) * math.cos(dp), -math.sin(dp), math.cos(fl) * math.cos(dp))
            e3 = (-math.cos(fl), 0.0, math.sin(fl))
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
        if c.data.get("lash") and j == h - 1 and f in ("north", "east", "west"):
            return self.style_rim(c, f, fx, fy, i, j, w, h)                    # where it meets the lower one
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

    # what the letters in a species' eye art stand for: how bright the iris is, None for no light of its own
    IRIS = {"o": 1.12, "i": 0.96, "d": 0.7, "e": 0.46}

    def style_gaze(self, c, f, fx, fy, i, j, w, h):
        """
        An eye painted round the edge of its box, as drawn in `art`: * a spark of light, p pupil, o i d e iris from bright to
        dark, r rim, . skin. Glows, all but the rim and the skin.
        """
        left = c.data.get("mirrored")
        if f not in ("north", "west" if left else "east"):
            return self.style_rim(c, f, fx, fy, i, j, w, h)
        ch = c.data["art"][j].split("|")[0 if f == "north" else 1][w - 1 - i if left else i]
        if ch == "*":
            return (255, 255, 255), (255, 255, 255)
        if ch == "p":
            col = self.p.get("pupil", (14, 12, 18))
            return col, col
        if ch == "r":
            return self.style_rim(c, f, fx, fy, i, j, w, h)
        if ch == ".":
            return shade(self.p["hide"], 0.9)
        col = shade(self.p["eye"], self.IRIS[ch])
        return col, col

    def style_rim(self, c, f, fx, fy, i, j, w, h):
        """The dark line round an eye."""
        return shade(self.p.get("rim", self.p["dark"]), 0.55)

    def style_nostril(self, c, f, fx, fy, i, j, w, h):
        """Darker than the skin round it, but not by much: two black dots on a snout are taken for eyes."""
        return shade(mix(self.p["dark"], self.p["hide"], 0.45), 0.72)

    def style_brow(self, c, f, fx, fy, i, j, w, h):
        return shade(self.p.get("brow", self.p.get("plate", self.p["dark"])), (1.12 if f == "up" else 0.95) * self.noise(0.05))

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
def turned(r):
    """The 3x3 matrix of a Bedrock rotation, in game space (x mirrored, Z then Y then X)."""
    x, y, z = rad(-r[0]), rad(-r[1]), rad(r[2])
    cx, sx, cy, sy, cz, sz = math.cos(x), math.sin(x), math.cos(y), math.sin(y), math.cos(z), math.sin(z)
    return [[cz * cy, cz * sy * sx - sz * cx, cz * sy * cx + sz * sx], [sz * cy, sz * sy * sx + cz * cx, sz * sy * cx - cz * sx], [-sy, cy * sx, cy * cx]]


def angles(R):
    """The other way round."""
    return [-math.degrees(math.atan2(R[2][1], R[2][2])), -math.degrees(math.asin(max(-1.0, min(1.0, -R[2][0])))), math.degrees(math.atan2(R[1][0], R[0][0]))]


def times(A, B):
    return [[sum(A[i][k] * B[k][j] for k in range(3)) for j in range(3)] for i in range(3)]


def apply(A, v):
    return [sum(A[i][k] * v[k] for k in range(3)) for i in range(3)]


def back(A):
    return [[A[j][i] for j in range(3)] for i in range(3)]


def curve(rows):
    """A smooth line through (time, value) points that never swings past them: two equal values in a row are a pause."""
    ts, vs = [float(t) for t, _ in rows], [float(v) for _, v in rows]
    n = len(ts)
    if n == 1:
        return lambda t: vs[0]
    d = [(vs[i + 1] - vs[i]) / max(1e-6, ts[i + 1] - ts[i]) for i in range(n - 1)]
    k = [0.0] + [0.0 if d[i - 1] * d[i] <= 0 else 2 * d[i - 1] * d[i] / (d[i - 1] + d[i]) for i in range(1, n - 1)] + [0.0]

    def at(t):
        if t <= ts[0]:
            return vs[0]
        for i in range(n - 1):
            if t <= ts[i + 1]:
                h = max(1e-6, ts[i + 1] - ts[i])
                u = (t - ts[i]) / h
                return (vs[i] * (1 + 2 * u) * (1 - u) ** 2 + k[i] * h * u * (1 - u) ** 2 + vs[i + 1] * u * u * (3 - 2 * u) + k[i + 1] * h * u * u * (u - 1))
        return vs[-1]
    return at


def thin(frames, slack):
    """Leaves out every frame a straight line between its neighbours would have drawn anyway."""
    if len(frames) < 3:
        return frames
    (t0, a), (t1, b) = frames[0], frames[-1]
    worst, at = 0.0, 0
    for i in range(1, len(frames) - 1):
        t, v = frames[i]
        u = (t - t0) / (t1 - t0)
        off = max(abs(v[q] - a[q] - (b[q] - a[q]) * u) for q in range(3))
        if off > worst:
            worst, at = off, i
    if worst <= slack:
        return [frames[0], frames[-1]]
    return thin(frames[:at + 1], slack)[:-1] + thin(frames[at:], slack)


def track(frames, kind="rotation"):
    """Sampled frames as a channel, or None if nothing moves."""
    rest = 1.0 if kind == "scale" else 0.0
    if all(abs(x - rest) < 0.004 for _, v in frames for x in v):
        return None
    return {kind: kf(*thin(frames, {"rotation": 0.2, "position": 0.03, "scale": 0.004}[kind]), easing="linear")}


def times_by(rows, k):
    return [(t, v * k) for t, v in rows]


# What a movement looks like on somebody without any habits of its own. A species' P["manner"] says where it differs.
MANNER = dict(tempo=1.0,        # how long it takes over things
              weight=1.0,       # how hard it lands
              wing_up=34, wing_whole=False,                                            # how high the wings go when it does, and whether they unfold
              crouch=0.0,       # how readily it bends its front legs to get its head down, 0..1
              nod=34, bow_nod=8, lift=0.35,                                            # nose down to eat, to bow; how far down it stays to chew
              chews=3, bite=14, snap=0.4, grind=0, sway=3, gulp=0.16, toss=8, ear_chew=0.3,  # snap: how early in a chew the jaw is widest
              digs=6, rock=2.5, tail_up=7, wag=2.5, sneeze=1.0,
              tilt=15, peer=5, doubt=0.0, lean=0)


class Anim:
    """Builds every animation for one species from its bones, its wings and a handful of personality numbers."""

    def __init__(self, m, wings, necks, tails, P):
        self.m, self.wings, self.necks, self.tails, self.P = m, wings, necks, tails, P
        # every head with the neck that carries it
        two = P.get("two_heads")
        self.chains = [([necks[0]], "head", "jaw"), ([necks[1]], "head2", "jaw2")] if two else [(necks, "head", "jaw")]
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

    def shut(self, bones, *times):
        return {b: {"scale": kf(*times)} for b in bones}

    def jaw(self, *rows):
        return {j: {"rotation": kf(*[(t, [a, 0, 0]) for t, a in rows])} for j in self.jaws}

    def nod(self, *rows):
        return {h: {"rotation": kf(*rows)} for h in self.heads}

    # ---- where a bone ends up, so that feet stay on the ground and noses reach it
    def frame(self, bone, pose):
        """(matrix, offset) that takes a point of the model to where this bone carries it. pose: {bone: (rotation, position)}."""
        b = self.m.by_name[bone]
        R, T = self.frame(b.parent, pose) if b.parent else ([[1, 0, 0], [0, 1, 0], [0, 0, 1]], [0, 0, 0])
        rot, pos = pose.get(bone, ((0, 0, 0), (0, 0, 0)))
        L = turned([a + c for a, c in zip(b.rot or (0, 0, 0), rot)])
        pv = [-b.pivot[0], b.pivot[1], b.pivot[2]]
        off = [p + q - r for p, q, r in zip(pv, (-pos[0], pos[1], pos[2]), apply(L, pv))]
        return times(R, L), [a + c for a, c in zip(apply(R, off), T)]

    def standing(self, sitting=False):
        P, pose = self.P, {}
        rest = P.get("neck_sit", P.get("neck_rest")) if sitting else P.get("neck_rest")
        for k, n in enumerate(self.necks):
            pose[n] = (list(rest[k]) if rest else [0, 0, 0], [0, 0, 0])
        if sitting:
            pose["body"] = ([0, 0, 0], [0, -P.get("sit_drop", 7), 0])
            for h in self.heads:
                pose[h] = ([5, 0, 0], [0, 0, 0])
        return pose

    def lowest(self, bones, pose):
        """How far above the ground the lowest hard part of these bones is."""
        low = 1e9
        for b in bones:
            R, T = self.frame(b, pose)
            for c in self.m.by_name[b].cubes:
                if c.style in ("reed", "fin", "ruff", "rope", "flower", "antenna"):
                    continue
                give = 1.8 if c.style == "fur" else 0.0                              # a beard may lie down a little
                for q in range(8):
                    p = [-(c.origin[0] + c.size[0] * (q & 1)), c.origin[1] + c.size[1] * (q >> 1 & 1), c.origin[2] + c.size[2] * (q >> 2)]
                    if c.rot:
                        pv = [-c.pivot[0], c.pivot[1], c.pivot[2]]
                        p = [a + b_ for a, b_ in zip(pv, apply(turned(c.rot), [a - b_ for a, b_ in zip(p, pv)]))]
                    low = min(low, apply(R, p)[1] + T[1] + give)
        return low

    def share(self, chain):
        return {1: (1.0,), 2: (0.55, 0.45), 3: (0.5, 0.3, 0.2)}.get(len(chain), (1 / max(1, len(chain)),) * len(chain))

    def gaze(self, chain, head, pose, base, nod, turn, tilt):
        """The turn the head needs so that, whatever its neck and body are doing, it faces this far from where it faces at rest."""
        rest = self.frame(head, base)[0]
        want = times(turned([nod, turn, tilt]), rest)
        got = angles(times(back(self.frame(chain[-1], pose)[0]), want))
        own, extra = self.m.by_name[head].rot or (0, 0, 0), base.get(head, ((0, 0, 0),))[0]
        return [(g - o - e + 180) % 360 - 180 for g, o, e in zip(got, own, extra)]

    def down(self, nod, gap=0.4, crouch=0.0, sitting=False, mouth=0.0):
        """
        How to get its nose to the ground: as much of the neck as that takes, and only as much of the front legs as the neck
        can't manage. nod: how far the head points down when it is there, mouth: how far open that is. Returns pitch, drop (of the body) and neck, in full.
        """
        base = self.standing(sitting)
        hip = self.m.by_name[self.legs[0] + "_leg"].pivot[1]
        most = self.P.get("neck_most", {1: 66, 2: 92, 3: 118}.get(len(self.chains[0][0]), 118))
        while True:
            pitch, drop = 11 * crouch, 0.27 * hip * crouch
            bends = []
            for chain, head, jaw in self.chains:
                def low(n):
                    pose = dict(base)
                    r, p = pose.get("body", ([0, 0, 0], [0, 0, 0]))
                    pose["body"] = ([pitch, 0, 0], [0, p[1] - drop, 0])
                    for b, w in zip(chain, self.share(chain)):
                        pose[b] = ([base[b][0][0] + n * w, base[b][0][1], base[b][0][2]], [0, 0, 0])
                    d = self.gaze(chain, head, pose, base, nod, 0, 0)
                    e = base.get(head, ((0, 0, 0),))[0]
                    pose[head] = ([a + c for a, c in zip(d, e)], [0, 0, 0])
                    pose[jaw] = ([mouth, 0, 0], [0, 0, 0])
                    return self.lowest([head, jaw] + ["right_ear"] * ("right_ear" in self.m.by_name), pose)
                a, b = -58.0 if sitting else -30.0, float(most)
                if low(b) > gap and crouch < 1 and not sitting:
                    bends = None
                    break
                for _ in range(16):
                    mid = (a + b) / 2
                    a, b = (mid, b) if low(mid) > gap else (a, mid)
                bends.append(b)
            if bends is not None:
                return dict(pitch=pitch, drop=drop, neck=sum(bends) / len(bends))
            crouch = min(1.0, crouch + 0.1)

    def settle(self, bones, gap=0.2):
        """Lying down: lifts whatever would lie under the ground, a leg from its hip and a head by its neck, as little as that takes."""
        first = lambda b, kind: list(next(iter(bones.get(b, {}).get(kind, const([0, 0, 0])).values()))["vector"])
        pose = {b: (first(b, "rotation"), first(b, "position")) for b in bones if b in self.m.by_name}
        add = {}

        def low(parts, turns):
            q = dict(pose)
            for b, d in turns.items():
                r, p = q.get(b, ([0, 0, 0], [0, 0, 0]))
                q[b] = ([r[0] + d, r[1], r[2]], p)
            return self.lowest(parts, q)
        for l in self.legs:
            parts = [l + "_leg", l + "_shin", l + "_foot"]
            tries = [(low(parts, {parts[0]: d, parts[2]: -d}), d) for q in range(28) for d in ((q * 1.5, -q * 1.5) if q else (0.0,))]
            d, e = next((d for h, d in tries if h >= -0.1), None), 0
            if d is None:                                                              # not from the hip alone: the knee as well
                more = [(low(parts, {parts[0]: x, parts[1]: y, parts[2]: -x - y}), -abs(x) - abs(y), x, y) for x in range(-40, 41, 5) for y in range(-60, 61, 6)]
                d, e = max((m for m in more if m[0] >= -0.1), key=lambda m: m[1], default=max(more))[2:]
            add[parts[0]], add[parts[1]], add[parts[2]] = d, e, -d - e
        for chain, head, jaw in self.chains:
            d, parts = 0.0, [b for b in (head, jaw, "right_ear", "left_ear") if b in self.m.by_name]
            while d > -60 and low(parts, {chain[0]: d, head: -max(d, -20)}) < gap:     # up to a point it keeps its chin where it was
                d -= 1.5
            add[chain[0]], add[head] = d, -max(d, -20)
        turns = {b: [d, 0, 0] for b, d in add.items()} if "manner" in self.P else {}
        for w in self.wings if self.P.get("lie_wings") else ():
            turns[w.names["arm"]] = [0, 0, -self.P["lie_wings"]]
            turns[w.names["arm"].replace("right", "left")] = [0, 0, self.P["lie_wings"]]
        for b, d in turns.items():
            if any(d):
                ch = bones.setdefault(b, {})
                ch["rotation"] = {t: {**f, "vector": [round(x + y, 3) for x, y in zip(f["vector"], d)]} for t, f in ch.get("rotation", const([0, 0, 0])).items()}
        return bones

    def room(self, neck, nod, mouth=0.0, pitch=0.0, drop=0.0, gap=0.3):
        """How much of this downward throw of the head fits above the ground, 0..1."""
        base, k = self.standing(), 1.0
        while k > 0.1:
            least = 1e9
            for chain, head, jaw in self.chains:
                pose = dict(base)
                pose["body"] = ([pitch * k, 0, 0], [0, -drop * k, 0])
                for b, w in zip(chain, self.share(chain)):
                    pose[b] = ([base[b][0][0] + neck * k * w, base[b][0][1], base[b][0][2]], [0, 0, 0])
                e = base.get(head, ((0, 0, 0),))[0]
                pose[head] = ([a + c for a, c in zip(self.gaze(chain, head, pose, base, nod * k, 0, 0), e)], [0, 0, 0])
                pose[jaw] = ([mouth, 0, 0], [0, 0, 0])
                least = min(least, self.lowest([head, jaw], pose))
            if least >= gap:
                return k
            k -= 0.05
        return k

    def plant(self, l, pitch, roll, yaw, pos, foot=(0.0, 0.0, 0.0)):
        """Turns of thigh, shin and foot that keep this foot where it stood (or foot = up, back, curl away from there)."""
        hip, knee, ankle = (self.m.by_name[l + part].pivot for part in ("_leg", "_shin", "_foot"))
        R, T = self.frame("body", {"body": ([pitch, yaw, roll], pos)})
        want = [-ankle[0], ankle[1] + foot[0], ankle[2] + foot[1]]
        local = apply(back(R), [a - b for a, b in zip(want, T)])
        v = apply(back(turned([0, 0, -roll])), [local[0] + hip[0], local[1] - hip[1], local[2] - hip[2]])
        U, V, W = complex(hip[2] - knee[2], hip[1] - knee[1]), complex(knee[2] - ankle[2], knee[1] - ankle[1]), complex(-v[2], -v[1])
        rest = cmath.phase(U.conjugate() * V)
        c = (abs(W) ** 2 - abs(U) ** 2 - abs(V) ** 2) / (2 * abs(U) * abs(V))
        shin = math.copysign(math.acos(max(-1.0, min(1.0, c))), rest) - rest
        thigh = cmath.phase(W / (U + V * cmath.exp(1j * shin)))
        thigh, shin = math.degrees(thigh), math.degrees(shin)
        return [thigh, 0, -roll], [shin, 0, 0], [-(pitch + thigh + shin) + foot[2], -yaw, 0]

    def play(self, L, second=None, feet=None, gulps=(), sitting=False, drift=None, chest=None, fps=20, **rows):
        """
        A one-off movement, worked out frame by frame and added to whatever else it is doing. Everything is a list of (time, value)
        and starts and ends at 0:
          pitch, drop, shift, roll, yaw   the body: nose down, down, back, sideways. The feet stay where they are
          neck, sway                      the neck: down and sideways, shared out over its bones
          nod, turn, tilt                 the head, against the world: it keeps level by itself while neck and body move
          jaw, ears (1 = laid back), brow (pixels up), tail (up, per bone), wag (sideways, per bone, running down its length)
        second: what the other head of a Twinstorm does differently. gulps: (time, seconds, size) of something swallowed.
        feet: f(leg, time) -> (up, back, curl) for a foot that doesn't stay put. drift: f(which neck bone, time) -> [x, y, z] on top.
        chest: f(time) -> how much taller the body is with a breath in it (it rises off its feet, not into the ground).
        """
        n = max(2, round(L * fps))
        ts = [L * i / n for i in range(n + 1)]
        line = lambda v: v if callable(v) else curve(v)
        C = {k: line(v) for k, v in rows.items()}
        S = dict(C, **{k: line(v) for k, v in (second or {}).items()})
        zero = lambda t: 0.0
        g = lambda cs, k, t: cs.get(k, zero)(t)
        base, out = self.standing(sitting), {}

        def put(bone, kind, t, v):
            if bone in self.m.by_name:
                out.setdefault((bone, kind), []).append((t, v))

        body_moves = any(k in rows for k in ("pitch", "drop", "shift", "roll", "yaw")) or feet
        for t in ts:
            pitch, roll, yaw = g(C, "pitch", t), g(C, "roll", t), g(C, "yaw", t)
            pos = [0, -g(C, "drop", t), g(C, "shift", t)]
            pose = dict(base)
            was = base.get("body", ((0, 0, 0), (0, 0, 0)))[1]
            pose["body"] = ([pitch, yaw, roll], [0, was[1] + pos[1], pos[2]])
            if body_moves:
                put("body", "rotation", t, [pitch, yaw, roll])
                put("body", "position", t, [pos[0], pos[1] + (self.m.by_name["body"].pivot[1] * chest(t) if chest else 0), pos[2]])
                for l in self.legs if not sitting else ():
                    for part, v in zip(("_leg", "_shin", "_foot"), self.plant(l, pitch, roll, yaw, pos, feet(l, t) if feet else (0, 0, 0))):
                        put(l + part, "rotation", t, v)
            for (chain, head, jaw), cs in zip(self.chains, (C, S)):
                swell = 1.0
                for k, (b, w) in enumerate(zip(chain, self.share(chain))):
                    d = [g(cs, "neck", t) * w, g(cs, "sway", t) * w, 0]
                    if drift:
                        d = [a + c for a, c in zip(d, drift(self.necks.index(b), t))]
                    pose[b] = ([a + c for a, c in zip(base[b][0], d)], [0, 0, 0])
                    put(b, "rotation", t, d)
                    size = 1.0
                    for t0, secs, big in gulps:                              # it goes down from the head end
                        u = (t - t0) / secs - (len(chain) - 1 - k) * 0.7 / len(chain)
                        size += big * math.sin(math.pi * u / 0.55) ** 2 if 0 < u < 0.55 else 0.0
                    put(b, "scale", t, [size / swell] * 3)
                    swell = size
                put(head, "scale", t, [1 / swell] * 3)
                put(head, "rotation", t, self.gaze(chain, head, pose, base, g(cs, "nod", t), g(cs, "turn", t), g(cs, "tilt", t)))
                put(jaw, "rotation", t, [g(cs, "jaw", t), 0, g(cs, "grind", t)])
                put(head.replace("head", "brows"), "position", t, [0, g(cs, "brow", t), 0])
            fold = self.P.get("ear", (-34, 0, 14))
            for side, s in (("right_ear", 1), ("left_ear", -1)):
                e = g(C, "ears", t) + s * g(C, "ear_flick", t)
                put(side, "rotation", t, [fold[0] * e, s * fold[1] * e, s * fold[2] * e])
            for k, b in enumerate(self.tails):
                late = t - 0.05 * k
                put(b, "rotation", t, [g(C, "tail", late if t < L else L), g(C, "wag", late if t < L else L), 0])
        bones = {}
        for (bone, kind), frames in out.items():
            ch = track(frames, kind)
            if ch:
                bones.setdefault(bone, {}).update(ch)
        return bones

    def spread(self, L, right, left=None, up=34, whole=False, fps=20):
        """
        How far the folded wings open, 0..1, right and left on their own. The hand opens after the arm and closes before it.
        whole: they only lift, as they are, for somebody whose wings lie on the ground.
        """
        n, out = max(2, round(L * fps)), {}
        for w in self.wings:
            if whole:
                for side, rows in (("right", right), ("left", left or right)):
                    f, s = curve(rows), 1 if side == "right" else -1
                    out[w.names["arm"].replace("right", side)] = track([(L * i / n, [0, 0, -s * up * f(L * i / n)]) for i in range(n + 1)]) or {}
                continue
            fold = {b: ch["rotation"]["0"]["vector"] for b, ch in w.folded().items() if "rotation" in ch}
            wide = w.pose(up, 6, 0.35, 10, 8)
            hand, webs = w.names["fingers"], {w.names["web1"]: w.drape, w.names["web2"]: w.drape2}
            for b in list(fold) + [x for x in webs if x in self.m.by_name]:
                for side, rows in (("right", right), ("left", left or right)):
                    f, turn, size = curve(rows), [], []
                    for i in range(n + 1):
                        t = L * i / n
                        k = f(t) if b not in hand else min(f(t), f(max(0.0, t - 0.06)))
                        if b in fold:
                            o = [(y - x) * k for x, y in zip(fold[b], wide.get(b, fold[b]))]
                            turn.append((t, o if side == "right" else [o[0], -o[1], -o[2]]))
                        if b in hand or b in webs:
                            size.append((t, [1, 1, (1 / (w.squash if b in hand else webs[b])) ** k]))
                    ch = dict(track(turn) or {}) if turn else {}
                    ch.update(track(size, "scale") or {} if size else {})
                    if ch:
                        out[b.replace("right", side)] = ch
        return out

    # ---- standing, sitting and walking about: loops with nothing in them that ticks like a clock
    def alive(self, breaths, sitting=False):
        """
        A few breaths long, so that nothing it does comes round with every one of them. In between it looks at things: the head goes
        there quickly, stays, and stays level while the body breathes and shifts its weight. P["glances"]: (when, nod, turn, tilt),
        when = 0..1 of the loop; "glances2" for a second head; "quick": seconds a look takes; "habit": f(L) -> more rows for play.
        """
        P, T = self.P, dict(MANNER, **self.P.get("manner", {}))["tempo"]
        il, br = P.get("idle_len", 4.0), P.get("breath", 0.02) * (0.8 if sitting else 1)
        L = il * breaths
        deep = [(1.0, 0.8, 1.2, 0.9, 1.1)[i % 5] for i in range(breaths)]
        air = curve([(0, 0)] + [x for i, d in enumerate(deep) for x in ((il * (i + 0.44), d), (il * (i + 0.94), 0), (il * (i + 1), 0))][:-1] + [(L, 0)])
        looks = P.get("glances", ((0.1, 0, 10, 4), (0.38, -2, 0, 0), (0.55, 2, -10, -4), (0.86, 0, 0, 0)))
        quick = P.get("quick", 0.35 * T)

        def path(marks, k):
            rows, was = [(0, 0)], 0
            for m in marks:
                rows += [(max(m[0] * L, rows[-1][0] + 0.01), was), (m[0] * L + quick, m[k])]
                was = m[k]
            return curve(rows + [(L, 0)])
        habit = P.get("habit", lambda L: {})(L) if not sitting else {}
        habit2 = habit.pop("second", {})
        plus = lambda f, extra: (lambda t: f(t) + extra(t)) if extra else f
        line = lambda h, k: curve(h[k]) if k in h else None
        calm = 0.7 if sitting else 1.0
        face = lambda marks, h: dict({n: plus((lambda f: lambda t: calm * f(t))(path(marks, k)), line(h, n)) for k, n in ((1, "nod"), (2, "turn"), (3, "tilt"))},
                                     jaw=plus(lambda t: 1.6 * air(t), line(h, "jaw")), brow=plus(lambda t: 0.35 * abs(path(marks, 2)(t)) / 12, line(h, "brow")))
        rows = dict(face(looks, habit), ears=habit.get("ears", [(0, 0), (L, 0)]), ear_flick=habit.get("ear_flick", [(0, 0), (0.33 * L, 0), (0.33 * L + 0.08, 0.35), (0.33 * L + 0.22, -0.05), (0.33 * L + 0.32, 0), (0.71 * L, 0), (0.71 * L + 0.08, -0.4),
                    (0.71 * L + 0.2, 0.05), (0.71 * L + 0.26, -0.3), (0.71 * L + 0.42, 0), (L, 0)]), neck=plus(lambda t: -1.2 * air(t), line(habit, "neck")))
        if not sitting:
            a = P.get("settle", 1.1)                                                   # its weight goes from one side to the other
            rows["roll"] = plus(curve([(0, 0), (0.1 * L, 0), (0.1 * L + 0.9 * T, a), (0.47 * L, a), (0.47 * L + 1.0 * T, -a), (0.86 * L, -a), (L, 0)]), line(habit, "roll"))
            for k in ("drop", "pitch", "yaw", "shift"):
                if k in habit:
                    rows[k] = habit[k]
        amp, axis, lag = P.get("neck_amp", 3) * (0.5 if sitting else 1), P.get("neck_axis", 0), P.get("neck_lag", 0.1)

        def drift(k, t):
            v = [0.0, 0.0, 0.0]
            v[axis] = amp * (0.75 * math.sin(2 * math.pi * (t / L * 2 - lag * k)) + 0.35 * math.sin(2 * math.pi * (t / L * 3 - lag * k)))
            return v
        bones = self.play(L, second=face(P["glances2"], habit2) if "glances2" in P else None, sitting=sitting, drift=drift, chest=lambda t: br * 1.4 * air(t), fps=16, **rows)
        for b, (rest, _) in self.standing(sitting).items():
            if b != "body" and any(rest):
                ch = bones.setdefault(b, {})
                ch["rotation"] = {t: {**f, "vector": [round(a + c, 3) for a, c in zip(f["vector"], rest)]} for t, f in ch.get("rotation", const([0, 0, 0])).items()}
        ts = [L * i / (breaths * 10) for i in range(breaths * 10 + 1)]
        bones.setdefault("body", {}).update(track([(t, [1 + br * air(t), 1 + br * 1.4 * air(t), 1]) for t in ts], "scale"))

        amp, grow, late = P.get("tail_amp", 4) * (0.5 if sitting else 1), P.get("tail_growth", 1.25), P.get("tail_lag", 0.12)
        base = P.get("tail_curl", [[0, 18, 0]] * len(self.tails)) if sitting else P.get("tail_rest") or [[0, 0, 0]] * len(self.tails)
        flicks = () if sitting else P.get("flicks", ())
        for k, b in enumerate(self.tails):
            rows = []
            for i in range(int(L * 12) + 1):
                t = L * i / int(L * 12)
                y = amp * grow ** k * (0.7 * math.sin(2 * math.pi * (t / L * P.get("tail_beats", 2) - late * (k + 1))) + 0.4 * math.sin(2 * math.pi * (t / L * (P.get("tail_beats", 2) + 1) - late * (k + 1))))
                for at, size in flicks:                                                # the tip has a mind of its own
                    u = t - at * L - 0.05 * k
                    if k >= len(self.tails) - 2 and 0 < u < 0.7:
                        y += size * (1 if k == len(self.tails) - 1 else 0.4) * math.sin(2 * math.pi * u / 0.42) * (1 - u / 0.7)
                rows.append((t, [base[k][0], base[k][1] + y, base[k][2]]))
            bones[b] = track(rows) or {}
        return L, bones

    def tread(self, L, beat, reach, lift, duty, bob=0.5, bobs=2, waddle=0.0, yaw=0.0, gallop=0.0, nose=0.0, neck=None, amp=2.0, tail=(4, 1, None)):
        """
        Walking and running. A foot on the ground stays level and goes straight back at one speed, as the ground does; then it is
        picked up, toes last, and put down further on. reach: half a step, in hips' heights; lift: how high, likewise.
        """
        n, out, wave_ = 24, {}, lambda t, k=1, ph=0.0: math.sin(2 * math.pi * (k * t - ph))
        hip = {l: self.m.by_name[l + "_leg"].pivot for l in self.legs}
        size = min(p[1] for p in hip.values())
        base = self.standing()
        neck = neck or [base[b][0] for b in self.necks]
        for i in range(n + 1):
            t = i / n
            pitch, roll, turn = nose + gallop * wave_(t, 1, 0.2), waddle * wave_(t), yaw * wave_(t)
            pos = [0, -0.05 * size + bob * wave_(t, bobs, 0.1), 0]
            pose = dict(base)
            pose["body"] = ([pitch, turn, roll], pos)
            out.setdefault(("body", "rotation"), []).append((L * t, [pitch, turn, roll]))
            out.setdefault(("body", "position"), []).append((L * t, pos))
            for l in self.legs:
                ph = (t - beat[l] + duty / 2) % 1.0
                mid = 0.6 * (hip[l][2] - self.m.by_name[l + "_foot"].pivot[2])          # it steps about its hip, not about where it stands
                far = reach * size
                if ph < duty:
                    u = ph / duty
                    foot = (0.0, mid + far * (2 * u - 1), 9 * max(0.0, u - 0.75) / 0.25)
                else:
                    u = (ph - duty) / (1 - duty)
                    e = u * u * (3 - 2 * u)
                    foot = (lift * size * math.sin(math.pi * u ** 0.85), mid + far * (1 - 2 * e), 9 * (1 - u) + 42 * math.sin(math.pi * min(1, u * 1.25)) - 14 * math.sin(math.pi * max(0.0, u - 0.5)))
                foot = (foot[0] + 0.075 * max(0.0, foot[2]), foot[1], foot[2])         # the toes stay above the ground too
                for part, v in zip(("_leg", "_shin", "_foot"), self.plant(l, pitch, roll, turn, pos, foot)):
                    out.setdefault((l + part, "rotation"), []).append((L * t, v))
            for k, b in enumerate(self.tails):
                v = list(tail[2][k]) if tail[2] else [0.0, 0.0, 0.0]
                v[tail[1]] += tail[0] * self.P.get("tail_growth", 1.25) ** k * wave_(t, 1, self.P.get("tail_lag", 0.12) * (k + 1))
                if k == 0:                                                             # and it doesn't drag its tail when its back end goes down
                    v = [v[0] - 0.85 * pitch, v[1] - 0.7 * turn, v[2]]
                out.setdefault((b, "rotation"), []).append((L * t, v))
            for chain, head, _ in self.chains:
                for b in chain:
                    k = self.necks.index(b)
                    v = [neck[k][0] + amp * wave_(t, bobs, 0.2 + 0.1 * k) - pitch * 0.5 / len(chain), neck[k][1] - turn * 0.6 * math.cos(2 * math.pi * 0.12 * k) / len(chain), neck[k][2]]
                    pose[b] = (v, [0, 0, 0])
                    out.setdefault((b, "rotation"), []).append((L * t, v))
                out.setdefault((head, "rotation"), []).append((L * t, self.gaze(chain, head, pose, base, 1.6 * wave_(t, bobs, 0.45), 0, -roll * 0.4)))
        bones = {}
        for (b, kind), frames in out.items():
            bones.setdefault(b, {}).update(track(frames, kind) or {})
        return bones

    # ---- one-off movements, each in this one's own manner (P["manner"], see MANNER)
    def moments(self):
        """{name: (seconds, bones)}, and for the ones that need it the eyes to go with them, as eyes_<name>."""
        M, P = dict(MANNER, **self.P.get("manner", {})), self.P
        T, out, gape = M["tempo"], {}, P.get("gape", 38)
        two = bool(P.get("two_heads"))
        shut_ = lambda *rows: self.shut(self.lids, *[(t, [1, max(0.01, v), 1]) for t, v in rows])

        def reach(rows, d):
            """rows: how far down it is, 0..1; d: what all the way down takes (see down)."""
            return {k: times_by(rows, v) for k, v in d.items()}

        # -------- eat: down to it, a bite, up a little to chew, and a swallow you can follow down its neck
        for name, sitting in (("eat", False), ("eat_sit", True)):
            d = self.down(M["nod"], 2.2 if sitting else 0.3, 0 if sitting else M["crouch"], sitting, M["bite"] * 1.5)
            bite, c, n = 0.52 * T, 0.32 * T, M["chews"]
            t0 = bite + 0.42 * T
            t1 = t0 + n * c
            L = t1 + 1.15 * T
            up = M["lift"]
            low = [(0, 0), (bite * 0.82, 1), (bite * 1.1, 1), (t0, up), (t1, up), (t1 + 0.3 * T, -0.12), (t1 + 0.62 * T, -0.08), (L, 0)]
            jaw = [(0, 0), (bite * 0.35, 0), (bite * 0.82, M["bite"] * 1.7), (bite, 0), (t0 - 0.06 * T, 0)]
            grind, bob, side = [(0, 0), (t0 - 0.06 * T, 0)], [(0, 0), (t0, 0)], [(0, 0), (t0 * 0.8, 0)]
            for k in range(n):
                a, s = t0 + k * c, 1 if k % 2 else -1
                big = 1 - 0.18 * k
                jaw += [(a + c * M["snap"], M["bite"] * big), (a + c * 0.86, 0.6)]
                grind += [(a + c * 0.3, M["grind"] * s), (a + c * 0.8, -M["grind"] * s * 0.5)]
                bob += [(a + c * 0.4, -2.5 * big), (a + c * 0.85, 2.0 * big)]
                side += [(a + c * 0.5, M["sway"] * s)]
            jaw += [(t1 + 0.12 * T, 0), (L, 0)]
            nod = [(0, 0), (bite * 0.82, M["nod"]), (bite * 1.1, M["nod"]), (t0, M["nod"] * up)] + [(t, v + M["nod"] * up * (1 - 0.6 * (t - t0) / (t1 - t0))) for t, v in bob[2:]] \
                + [(t1 + 0.32 * T, -M["toss"]), (t1 + 0.66 * T, -M["toss"] * 0.7), (L, 0)]
            ears = [(0, 0), (bite, -0.3), (t0, 0.1)] + [(t0 + (k + 0.4) * c, M["ear_chew"] * (1 if k % 2 else 0.3)) for k in range(n)] + [(t1 + 0.4 * T, 0.5), (L, 0)]
            wait = 0.26 * T
            late = lambda rows: [(0, 0)] + [(min(L, t + wait), v) for t, v in rows[1:-1] if t + wait < L] + [(L, 0)]
            r = reach(low, d)
            second = dict(neck=late(r["neck"]), nod=late(nod), jaw=late(jaw), sway=[(0, 0), (bite, -9), (t0, 0), (L, 0)], turn=late(times_by(side + [(L, 0)], -1))) if two else None
            out[name] = (L, self.play(L, second=second, sitting=sitting, gulps=[(t1 + 0.16 * T, 0.75 * T, M["gulp"])], nod=nod, jaw=jaw, grind=grind + [(L, 0)],
                                      sway=[(0, 0), (bite, 7), (t0, 0), (L, 0)] if two else [(0, 0), (L, 0)], tilt=[(t, v * 0.9) for t, v in side] + [(L, 0)], ears=ears,
                                      wag=[(0, 0), (t0, M["wag"]), (t0 + c, -M["wag"]), (t0 + 2 * c, M["wag"]), (t1 + 0.3 * T, -M["wag"] * 0.5), (L, 0)], **r))
            # it shuts its eyes to swallow
            out["eyes_" + name] = (L, shut_((0, 0), (t1 + 0.18 * T, 0), (t1 + 0.34 * T, 1), (t1 + 0.6 * T, 1), (t1 + 0.8 * T, 0), (L, 0)))

        # -------- dig: nose to the ground, tail up, one front paw after the other. 1.6 s for everyone; how many strokes is up to them
        L, n = 1.6, M["digs"]
        d = self.down(M["nod"] * 0.8, 1.2, max(0.45, M["crouch"]), mouth=3)
        low, turns = [(0, 0), (0.26, 1), (1.3, 1), (L, 0)], n / 2
        env = curve([(0, 0), (0.18, 0), (0.34, 1), (1.26, 1), (1.45, 0), (L, 0)])
        beat = lambda t: 2 * math.pi * turns * (t - 0.2) / 1.2
        size = 0.3 * self.m.by_name["front_right_leg"].pivot[1]

        def paws(l, t):
            if not l.startswith("front"):
                return 0, 0, 0
            a, k = beat(t) + (math.pi if "left" in l else 0), env(t)
            return k * (size * max(0.0, math.sin(a)) + 0.9 * max(0.0, -math.sin(a))), k * (size * 1.15 * math.cos(a) - size * 0.55), k * (10 - 26 * math.sin(a))
        rock = [(0.05 * i, env(0.05 * i) * math.sin(beat(0.05 * i))) for i in range(33)]
        out["dig"] = (L, self.play(L, feet=paws, nod=times_by(low, M["nod"] * 0.8), roll=times_by(rock, M["rock"]), turn=times_by(rock, 7), tilt=times_by(rock, 5),
                                   tail=times_by(low, M["tail_up"]), wag=[(0, 0), (0.3, 4), (0.55, -5), (0.8, 5), (1.05, -5), (1.3, 3), (L, 0)], ears=[(0, 0), (0.3, 0.6), (1.2, 0.5), (1.4, -0.4), (L, 0)],
                                   jaw=[(0, 0), (0.3, 3), (1.2, 3), (L, 0)], **reach(low, d)))
        out["eyes_dig"] = (L, shut_((0, 0), (0.28, 0.4), (1.25, 0.4), (1.4, 0), (L, 0)))           # there's earth flying about

        # -------- sneeze: a long breath in that catches twice, and out. It always goes off at 1.0 s. Then nobody is more surprised than it is
        k, L = M["sneeze"], 1.0 + 1.15 * max(0.8, T)
        end = L - 0.35 * T
        s = k * self.room(15 * k, 27 * k, gape * 0.6, 5 * k, 2 * k)                    # a short neck has less far to go
        nod = [(0, 0), (0.42, -9 * k), (0.52, -7 * k), (0.72, -15 * k), (0.8, -13 * k), (0.96, -23 * k), (1.03, 27 * s), (1.16, 20 * s), (1.36, -8), (end, -8), (L, 0)]
        neck = [(0, 0), (0.42, -8 * k), (0.52, -6 * k), (0.96, -17 * k), (1.03, 15 * s), (1.18, 11 * s), (1.38, -5), (end, -5), (L, 0)]
        jaw = [(0, 0), (0.42, 4), (0.52, 2.5), (0.72, 8), (0.8, 6), (0.96, 15), (1.02, gape * 0.6), (1.12, 2), (1.2, 0), (1.42, 5), (end, 4), (L, 0)]
        second = dict(neck=[(0, 0), (0.7, -4), (1.0, -4), (1.12, -18), (1.6, -12), (L, 0)], nod=[(0, 0), (0.7, -3), (1.0, -3), (1.12, -12), (1.6, -6), (L, 0)], jaw=[(0, 0), (1.05, 0), (1.15, 12), (1.6, 2), (L, 0)],
                      turn=[(0, 0), (0.6, -16), (1.0, -16), (1.14, 6), (1.35, -26), (end, -26), (L, 0)], tilt=[(0, 0), (1.35, 9), (end, 9), (L, 0)], brow=[(0, 0), (1.1, 1.0), (end, 0.9), (L, 0)]) if two else None
        out["sneeze"] = (L, self.play(L, second=second, nod=nod, neck=neck, jaw=jaw, pitch=[(0, 0), (0.94, -3 * k), (1.03, 5 * s), (1.2, 2), (1.4, 0), (L, 0)],
                                      drop=[(0, 0), (0.94, -0.7), (1.04, 2.0 * s), (1.22, 0.8), (1.42, 0), (L, 0)], shift=[(0, 0), (0.94, 0.6), (1.05, 1.9 * k), (1.35, 0.6), (end, 0.4), (L, 0)],
                                      ears=[(0, 0), (0.9, 0.7), (1.03, 1), (1.18, 0.2), (1.38, -0.6), (end, -0.6), (L, 0)], brow=[(0, 0), (0.9, 0.5), (1.03, -0.4), (1.36, 0.9), (end, 0.9), (L, 0)],
                                      tail=[(0, 0), (0.95, -2), (1.05, 6 * k), (1.35, 1), (L, 0)], wag=[(0, 0), (1.0, 0), (1.08, 6), (1.2, -5), (1.36, 0), (L, 0)]))
        out["eyes_sneeze"] = (L, shut_((0, 0), (0.7, 0.35), (0.92, 0.7), (1.0, 1), (1.22, 1), (1.32, 0), (end, 0), (end + 0.08, 1), (end + 0.18, 0), (L, 0)))

        # -------- snatch: draws back, strikes (at 0.3 s), and tips it down its throat
        d, L = self.down(M["nod"] * 0.8, 0.0, M["crouch"], mouth=gape * 0.3), 0.75 + 0.55 * max(0.8, T)
        t = 0.62 + 0.1 * T
        low = [(0, 0), (0.15, -0.16), (0.3, 1), (0.37, 1), (t, -0.2), (t + 0.18, -0.15), (L, 0)]
        nod = [(0, 0), (0.15, -10), (0.3, M["nod"] * 0.8), (0.37, M["nod"] * 0.8), (t, -14 - M["toss"]), (t + 0.18, -8 - M["toss"]), (L, 0)]
        jaw = [(0, 0), (0.12, 4), (0.26, gape * 0.75), (0.32, 0), (t - 0.08, 0), (t + 0.02, gape * 0.45), (t + 0.14, 0), (L, 0)]
        second = dict(neck=[(0, 0), (0.3, -6), (t, -10), (L, 0)], nod=[(0, 0), (0.3, 4), (t, -8), (L, 0)], turn=[(0, 0), (0.25, -12), (t, -24), (t + 0.2, -20), (L, 0)], jaw=[(0, 0), (t, 0), (t + 0.12, 14), (L, 0)]) if two else None
        out["snatch"] = (L, self.play(L, second=second, nod=nod, jaw=jaw, gulps=[(t + 0.1, 0.55, M["gulp"])], ears=[(0, 0), (0.28, 0.9), (0.4, 0.5), (t, 0.2), (L, 0)],
                                      tilt=[(0, 0), (0.37, 0), (0.48, 12), (0.58, -10), (t + 0.05, 4), (L, 0)], tail=[(0, 0), (0.15, -3), (0.32, 5), (L, 0)],
                                      wag=[(0, 0), (0.3, 3), (t, -5), (t + 0.25, 3), (L, 0)], shift=[(0, 0), (0.15, 0.9), (0.31, -1.2), (t, 0), (L, 0)], **reach(low, d)))

        # -------- bow: the day it truly trusts you. All the way down, slowly, eyes shut, and it stays there
        for name, sitting in (("bow", False), ("bow_sit", True)):
            d = self.down(M["bow_nod"], 0.8 if sitting else 0.25, 0 if sitting else max(0.55, M["crouch"]), sitting)
            t1 = 1.5 + 0.7 * T
            t2, L = t1 + 2.5, t1 + 2.5 + 1.0 + 0.7 * T
            h = M["doubt"]                                                             # how long it thinks about it halfway
            low = [(0, 0), (t1 * 0.42, 0.42), (t1 * (0.42 + h), 0.42 - 0.2 * h), (t1, 1), (t1 + 0.9, 0.965), (t1 + 1.9, 1), (t2, 1), (t2 + (L - t2) * 0.7, 0.02), (L, 0)]
            lean = M["lean"]
            nod = [(0, 0), (t1 * 0.4, M["bow_nod"] * 1.5 + 3), (t1, M["bow_nod"]), (t2, M["bow_nod"]), (t2 + (L - t2) * 0.55, -5), (L, 0)]
            r = reach(low, d)
            second = None
            if two:                                                                    # one of them has to be shown
                lag = 0.55
                second = dict(neck=[(0, 0), (0.5, -4)] + [(t + lag * (1 - t / t2) if t < t2 else t + 0.1 * (L - t) / (L - t2), v) for t, v in r["neck"][1:-1]] + [(L, 0)],
                              nod=[(0, 0), (0.5, 0)] + [(t + lag * (1 - t / t2) if t < t2 else t, v) for t, v in nod[1:-1]] + [(L, 0)], turn=[(0, 0), (0.5, -22), (1.0, -20), (1.6, -5), (t1, -6), (t2, -6), (L, 0)],
                              tilt=[(0, 0), (t1, -lean), (t2, -lean), (L, 0)])
            out[name] = (L, self.play(L, second=second, sitting=sitting, nod=nod, tilt=[(0, 0), (t1 * 0.8, 0), (t1 + 0.3, lean), (t2, lean), (L, 0)], turn=[(0, 0), (t1, -6 if two else 0), (t2, -6 if two else 0), (L, 0)],
                                      ears=[(0, 0), (t1 * 0.4, 0.2), (t1, 0.85), (t2, 0.8), (L - 0.3, -0.2), (L, 0)], brow=[(0, 0), (t1, 0.35), (t2, 0.35), (L, 0)],
                                      tail=[(0, 0), (t1, -M["tail_up"] * 0.25), (t2, -M["tail_up"] * 0.25), (L, 0)], wag=[(0, 0), (t1, 3), (t1 + 1.2, -2.5), (t2, 2), (L, 0)], **r))
            shut_at = 0.12 if two else 0.0
            out["eyes_" + name] = (L, shut_((0, 0), (t1 * 0.45, 0.3), (t1 * (0.5 + h), 0.3), (t1 * 0.98 + shut_at, 1), (t2 + 0.25, 1), (t2 + 0.8, 0.45), (L - 0.15, 0), (L, 0)))

        # -------- look: what's that, then? One ear up, and the other
        a, L = M["tilt"], 0.5 + 2.1 * T
        q = L / 2.6
        tilt = [(0, 0), (0.34 * q, a), (0.52 * q, a * 0.9), (1.05 * q, a), (1.4 * q, -a * 0.85), (1.6 * q, -a * 0.8), (2.1 * q, -a * 0.85), (L, 0)]
        second = dict(tilt=times_by(tilt, -1), nod=[(0, 0), (0.4 * q, 4), (2.0 * q, 3), (L, 0)], neck=[(0, 0), (0.4 * q, 4), (1.4 * q, -4), (L, 0)], brow=[(0, 0), (0.4 * q, 1.0), (2.1 * q, 0.8), (L, 0)]) if two else None
        out["look"] = (L, self.play(L, second=second, tilt=tilt, turn=times_by(tilt, 0.22), sway=times_by(tilt, 0.3), nod=[(0, 0), (0.34 * q, 3), (1.05 * q, 2), (1.22 * q, -3), (1.4 * q, 4), (2.1 * q, 3), (L, 0)],
                                    neck=[(0, 0), (0.34 * q, M["peer"]), (1.05 * q, M["peer"]), (1.4 * q, M["peer"] * 1.3), (2.1 * q, M["peer"] * 1.2), (L, 0)], ears=[(0, 0), (0.25 * q, -0.55), (2.1 * q, -0.5), (L, 0)],
                                    ear_flick=times_by(tilt, 0.4 / a), brow=[(0, 0), (0.3 * q, 0.7), (1.1 * q, 0.6), (1.4 * q, 0.8), (2.1 * q, 0.7), (L, 0)], wag=[(0, 0), (0.5 * q, 3), (1.4 * q, -4), (2.0 * q, 3), (L, 0)]))

        # -------- yawn: slowly, all of it, and a little shake to finish
        L, b = 1.6 + 2.0 * T, 0.55 + 0.75 * T
        c = b + 0.35 + 0.35 * T
        e = c + 0.45 * T
        nod = [(0, 0), (b * 0.35, 3), (b, -15), (c, -19), (e, 2), (L, 0)]
        wide = [(0, 0), (b * 0.3, 1.5), (b * 0.75, gape * 0.62), (b, gape * 0.88), (c, gape), (e - 0.1, 3), (e, 0), (e + 0.16, 4), (e + 0.3, 0), (L, 0)]
        shake_ = [(0, 0), (e + 0.1, 0), (e + 0.2, 9), (e + 0.32, -9), (e + 0.44, 6), (e + 0.56, -4), (min(L - 0.05, e + 0.7), 0), (L, 0)]
        second = dict(jaw=[(0, 0), (c - 0.35, 0), (c + 0.2, gape * 0.7), (c + 0.55, gape * 0.8), (min(L - 0.1, c + 1.05), 0), (L, 0)], nod=[(0, 0), (b, 3), (c + 0.4, -14), (min(L - 0.1, c + 1.1), 2), (L, 0)],  # it's catching
                      neck=[(0, 0), (b, 3), (c + 0.4, -8), (L, 0)], turn=[(0, 0), (b * 0.6, -14), (b, -14), (c + 0.1, 0), (L, 0)], tilt=[(0, 0), (L, 0)]) if two else None
        out["yawn"] = (L, self.play(L, second=second, nod=nod, jaw=wide, neck=[(0, 0), (b * 0.35, 4), (b, -12), (c, -16), (e, 3), (L, 0)], tilt=shake_, ears=[(0, 0), (b, 0.9), (c, 1), (e, 0.3), (e + 0.2, -0.3), (L, 0)],
                                    brow=[(0, 0), (b, 0.6), (c, 0.7), (e, 0), (L, 0)], pitch=[(0, 0), (b, 1.5), (c, 2), (e, 0), (L, 0)], drop=[(0, 0), (b, 0.6), (c, 0.9), (e, 0), (L, 0)],
                                    tail=[(0, 0), (b, 3), (c, 4), (e, 0), (L, 0)], wag=[(0, 0), (c, 0), (e + 0.2, 5), (e + 0.4, -4), (L, 0)]))
        out["eyes_yawn"] = (L, shut_((0, 0), (b * 0.7, 0.45), (b, 0.6), (c, 0.75), (e - 0.05, 0.55), (e + 0.12, 1), (e + 0.5, 1), (min(L - 0.1, e + 0.75), 0), (L, 0)))

        # -------- spring: down on its knees and off. Nothing here touches its wings or feet, which are already busy flying
        out["spring"] = (0.5, merge({"root": {"position": kf((0, [0, 0, 0]), (0.12, [0, -min(3.2, P.get("sit_drop", 7) * 0.5), 0]), (0.3, [0, 0.5, 0]), (0.5, [0, 0, 0]))}},
                                    self.bend((0, [0, 0, 0]), (0.12, [12, 0, 0]), (0.3, [-6, 0, 0]), (0.5, [0, 0, 0]))))

        # -------- land (it comes in with its wings still open, and they are folding by themselves as this starts): the wings catch the last of the air, the legs give, the feet stay where they came down, and the wings go away one at a time
        w, L = M["weight"], 0.75 + 0.35 * T
        dip = 0.3 * w * min(self.m.by_name[l + "_leg"].pivot[1] for l in self.legs)
        t = 0.16 + 0.06 * w
        early = 1.0 if M["wing_whole"] else 0.2                                        # wings that nearly touch the ground have to be up at once
        nose, tip, lean = 13 * w, 7 * w, 4.5 * w
        while nose > -40 and self.room(nose, tip, 3, lean, dip) < 1:                   # a low head has to come up to stay off the ground
            nose, tip, lean, dip = nose - 3, max(-4, tip - 1), max(2, lean - 0.2), dip * 0.98
        out["land"] = (L, merge(
            self.play(L, drop=[(0, 0), (t, dip), (t * 1.35, dip), (0.55 * L, -0.06 * dip), (0.72 * L, 0.12 * dip), (L, 0)], pitch=[(0, 0), (t * 0.6, -4 * w), (t * 1.4, lean), (0.6 * L, -1), (L, 0)],
                      neck=[(0, 0), (t * 0.7, -5), (t * 1.4, nose), (0.6 * L, -5), (L, 0)], nod=[(0, 0), (t * 1.4, tip), (0.6 * L, -4), (L, 0)], jaw=[(0, 0), (t * 1.4, 3), (0.55 * L, 0), (L, 0)],
                      ears=[(0, 0), (t, 0.8), (0.55 * L, -0.2), (L, 0)], tail=[(0, 0), (t, 4), (t * 1.8, -4), (0.7 * L, 1), (L, 0)]),
            self.spread(L, up=M["wing_up"], whole=M["wing_whole"], right=[(0, 0), (0.08, early), (0.22, 0.6), (0.3, 0.5), (0.54, 0.05), (0.62, 0.09), (0.72, 0), (L, 0)],
                        left=[(0, 0), (0.08, early), (0.22, 0.6), (0.38, 0.52), (0.68, 0.05), (0.76, 0.1), (0.86, 0), (L, 0)])))

        # -------- stretch: like a cat. Front paws stay, chest goes down between them
        L = 1.5 + 1.1 * T
        a, b, c = 0.8 * T ** 0.5, 1.3 * T ** 0.5, 1.75 * T ** 0.5
        chest, lean, wide = 0.24 * self.m.by_name["front_right_leg"].pivot[1], 12, gape * 0.75
        while chest > 0.5 and self.room(-24, -18, wide, lean, chest * 1.1) < 1:
            chest, lean, wide = chest * 0.92, lean * 0.95, wide * 0.97
        out["stretch"] = (L, self.play(L, pitch=[(0, 0), (a, lean * 0.92), (c, lean), (L - 0.2, 0), (L, 0)], drop=[(0, 0), (a, chest), (c, chest * 1.1), (L - 0.2, 0), (L, 0)], shift=[(0, 0), (a, 2.6), (c, 3.0), (L - 0.2, 0), (L, 0)],
                                       neck=[(0, 0), (a, -20), (c, -24), (L, 0)], nod=[(0, 0), (a, -10), (b, -20), (c, -18), (L, 0)], jaw=[(0, 0), (a, 4), (b, wide), (c, wide), (c + 0.35, 0), (L, 0)],
                                       ears=[(0, 0), (b, 0.9), (c, 0.9), (L, 0)], tail=[(0, 0), (a, 5), (c, 7), (L, 0)], wag=[(0, 0), (c, 0), (c + 0.25, 4), (c + 0.5, -3), (L, 0)]))
        out["eyes_stretch"] = (L, shut_((0, 0), (a, 0.5), (b, 1), (c, 1), (c + 0.4, 0.2), (L, 0)))
        return out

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
        if "manner" in P:
            il, idle = self.alive(P.get("breaths", 3))
        else:                                                                          # the giants: one slow breath and a look either way
            il, br, look, tilt = P.get("idle_len", 4.0), P.get("breath", 0.02), P.get("look", 8), P.get("tilt", 0)
            idle = merge({"body": {"scale": kf((0, [1, 1, 1]), (il / 2, [1 + br, 1 + br * 1.4, 1]), (il, [1, 1, 1]))}}, self.neck(il, P.get("neck_amp", 3), base=rest),
                         {"head": {"rotation": kf((0, [0, 0, 0]), (il * 0.25, [0, look, tilt]), (il * 0.5, [-3, 0, 0]), (il * 0.75, [0, -look, -tilt]), (il, [0, 0, 0]))}},
                         self.tail(il, P.get("tail_amp", 4), base=P.get("tail_rest")))
        put("idle", il, merge(self.folded(1.2, il), idle, ex("idle_extra", il)))

        fr, fl, br_, bl = "front_right", "front_left", "back_right", "back_left"
        # (length: as long as it takes the ground to pass under a step at the speed DragonEntity plays it for, or nearly)
        reach_, hip = P.get("step", 0.58), min(self.m.by_name[l + "_leg"].pivot[1] for l in self.legs)
        wl = round(P.get("unhurried", 1.15) * 2 * reach_ * hip / (0.6 * 0.13 * 320), 2)
        put("walk", wl, merge(
            self.tread(wl, {fr: 0.0, bl: 0.12, fl: 0.5, br_: 0.62}, reach_, P.get("step_lift", 0.24), 0.6, bob=P.get("bob", 0.5) * 0.7, waddle=P.get("waddle", 2), yaw=P.get("walk_yaw", 0),
                       tail=(P.get("tail_amp", 4) * 1.5, 1, P.get("tail_rest"))), self.folded()))
        rl = round(P.get("unhurried", 1.15) * 2 * reach_ * 1.2 * hip / (0.4 * 0.3 * 320), 2)
        put("run", rl, merge(
            self.tread(rl, {fr: 0.0, fl: 0.12, br_: 0.5, bl: 0.62}, reach_ * 1.2, P.get("step_lift", 0.24) * 1.4, 0.4, bob=P.get("bob", 0.5) * 2, bobs=1, yaw=P.get("walk_yaw", 0) * 0.6,
                       gallop=P.get("gallop", 6), neck=fly_neck, amp=4, tail=(3.5, 0, P.get("tail_fly"))), self.folded()))

        drop = P.get("sit_drop", 7)
        lie_f, lie_b = P.get("lie_front", (-62, -28, 88)), P.get("lie_back", (-46, 92, -48))
        il, idle = self.alive(P.get("breaths", 3), sitting=True)
        put("sit", il, self.settle(merge(self.folded(1.0, il), idle, {"body": {"position": const([0, -drop, 0])}}, self.legs_pose(lie_f, lie_b), ex("sit_extra", il)), 1.2))
        nk = len(self.necks)
        curl = P.get("sleep_neck", [[14, 34, 0]] + [[8, 30, 0]] * (nk - 1))
        put("sleep", 6.0, self.settle(merge(
            {"body": {"position": const([0, -drop, 0]), "rotation": const([0, 0, P.get("sleep_roll", 3)]),
                      "scale": kf((0, [1, 1, 1]), (3, [1.03, 1.05, 1]), (6, [1, 1, 1]))}},
            self.legs_pose(P.get("sleep_front", lie_f), lie_b), self.neck(6.0, 0.8, axis=0, base=curl),
            self.tail(6.0, 1, base=P.get("sleep_tail", [[0, 30, 0]] * len(self.tails))), self.folded(0.8, 6.0),
            self.nod((0, P.get("sleep_head", [10, 12, 6])), (6, P.get("sleep_head", [10, 12, 6]))),
            self.shut(self.lids, (0, [1, 1, 1])))))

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

        if "manner" in P:
            for name, (L, bones) in self.moments().items():                            # these replace the plain ones above
                put(name, L, bones, once=True)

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

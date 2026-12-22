"""The old dragon itself: how it lies, the hill that has grown over it, and what still shows."""
from canvas import *

CURVE = 46.0                            # how far from the middle its back lies
HALL = 44                               # the great hall is under the ribs from here round to there (degrees either side of north)
OPEN = 63                               # and out to here they stand bare
FLOOR = 6                               # what you stand on in the hall
# its back: degrees round from north (west is minus), how high the hill is there, how far it reaches out and in
BACK = np.array([(-152, 7, 7, 7), (-138, 9, 8, 7), (-122, 11, 10, 8), (-106, 13, 15, 8), (-94, 16, 17, 9), (-84, 21, 18, 11), (-74, 26, 19, 13), (-67, 24, 19, 13), (-63, 20, 19, 8), (-44, 31, 23, 14), (-18, 33, 25, 14), (6, 33, 23, 14), (44, 31, 21, 14),
                 (63, 20, 18, 8), (67, 24, 18, 13), (74, 27, 18, 13), (84, 21, 16, 11), (96, 16, 13, 9), (112, 11, 9, 7), (130, 8, 7, 5), (148, 5, 5, 4), (166, 3, 3.5, 3)], float)


def ring(deg, far=CURVE):
    a = np.radians(deg)
    return far * np.sin(a), -far * np.cos(a)


def around(x, z):
    """Degrees round from north, and how far outside the line of its back."""
    return np.degrees(np.arctan2(x, -np.asarray(z, float))), np.hypot(x, z) - CURVE


def crest(deg):
    return np.interp(deg, BACK[:, 0], BACK[:, 1])


def shell(deg, d, y):
    """How far outside the skin of its chest a place is (blocks, less than nothing is inside)."""
    k = 1 - 0.13 * (np.minimum(np.abs(deg), 60) / HALL) ** 2
    A, B, p = 14.0 * k, 27.0 * k, 2.3
    dx, dy = np.abs(d) / A, np.maximum(0, np.asarray(y, float) - FLOOR + 1) / B
    n = (dx ** p + dy ** p) ** (1 / p) + 1e-6
    g = n ** (1 - p) * np.hypot(dx ** (p - 1) / A, dy ** (p - 1) / B) + 1e-6
    return (n - 1) / g


def lagoon(x, z):
    """Less than nothing is water; how far from the shore, about."""
    a = (np.hypot((x - 7) / 23.0, (z - 25) / 16.0) - 1) * 16
    b = np.maximum(np.abs(x - 4 - (z - 40) * 0.06) - 10.5, 36 - z)          # out to sea between its nose and its tail
    return np.minimum(a, b) + (noise(x, z, 5, 5) - 0.5) * 3.2


def bone(x, y, z, d=(0, 1, 0), t=0):
    k = int(np.argmax(np.abs(d)))
    r = h3(x, y, z)
    if r > 0.93:
        return "calcite"
    return f"bone_block[axis={'xyz'[k]}]"


def old_bone(x, y, z, d=(0, 1, 0), t=0):
    r = h3(x, y, z)
    return "mossy_cobblestone" if r > 0.975 else "moss_block" if r > 0.955 else bone(x, y, z, d, t)


def rock(x, y, z):
    """Layers, tilted a little, so that a cliff looks like one."""
    s = noise(x, z, 9, 11) * 5 + y + h3(x, y, z) * 1.3
    k = int(s // 3) % 5
    r = h3(z, y, x)
    if noise((x + z) * 1.0, y * 1.5 + (x - z) * 0.3, 5, 77) + r * 0.12 > 0.84:
        return "moss_block"
    if r < 0.05:
        return "cobblestone"
    if r > 0.95:
        return "mossy_cobblestone"
    return ("stone", "andesite", "stone", "tuff", "stone")[k]


def land(c):
    """The hill and the hollow it lies round. Leaves c.h (first free height) and c.deg, c.d behind for everything else."""
    x, z = np.meshgrid(np.arange(-R, R + 1), np.arange(-R, R + 1), indexing="ij")
    deg, d = around(x, z)
    wob = (noise(x, z, 7, 1) - 0.5) * 4 + (noise(x, z, 3, 2) - 0.5) * 1.6
    hi, out, inn = (np.interp(deg, BACK[:, 0], BACK[:, k]) for k in (1, 2, 3))
    ends = np.where((deg > 166) | (deg < -152), 0, 1)
    a = np.abs(deg)
    under = a <= HALL
    bare = (a > HALL) & (a < OPEN)
    # outside: green on top, then it falls away
    out = out + (noise(x, z, 17, 6) - 0.45) * 9 * smooth((np.abs(deg) - 6) / 20) * np.where(np.abs(deg) > 125, 0.3, 1)
    o = np.clip((d + wob * 0.5) / out, 0, 2)
    outside = hi * (1 - o ** 2.1)
    e = outside / 7.0 + noise(x, z, 13, 7) * 1.5                   # ledges, with cliffs between them
    f = e - np.floor(e)
    outside = np.where((o > 0.2) & (hi > 9), (np.floor(e) + smooth((f - 0.42) / 0.36) - noise(x, z, 13, 7) * 1.5) * 7.0, outside)
    # inside: steep, in steps
    i = np.clip((-d + wob * 0.35) / inn, 0, 3)
    inside = hi * (1 - i ** 3.2)
    h = np.where(d >= 0, outside, inside)
    # the bowl: from the quay up to the doors of the hall
    bowl = 1.6 + (FLOOR - 1.6) * smooth((-z - 1) / 27.0) + (noise(x, z, 11, 3) - 0.5) * 1.1
    bowl = np.where(-z > 24, FLOOR, bowl)
    # shelves on either side, for houses
    e = smooth((deg - 74) / 6) * smooth((122 - deg) / 8)
    w = smooth((-deg - 78) / 6) * smooth((118 + deg) / 8)
    shelf = np.where((d > -19 + wob * 0.4) & (d < 0), 7, 0) * (e > 0.5) + np.where((d > -18 + wob * 0.4) & (d < 0), 6, 0) * (w > 0.5)
    inner = (np.hypot(x, z) < CURVE + 4) & (d < 0)
    h = np.where(inner, np.maximum(np.maximum(h, bowl), shelf), h)
    h = np.where(ends == 0, np.where(d < -4, bowl, -9), h)
    # under the bare ribs you walk straight through, with the hill standing behind
    gone = bare & (d < 7 + wob * 0.4)
    h = np.where(gone, np.where(d > -17 + wob * 0.5, FLOOR, bowl), h)
    h = np.where(bare & ~gone, np.maximum(np.minimum(h, 15 + wob + 4 * (a - HALL) / (OPEN - HALL)), 0), h)
    # over the hall it is the shape of its chest
    n = np.arange(FLOOR, 40)
    roof = np.zeros_like(h)
    for y in n:
        roof = np.where(shell(deg, d, y) < -0.2, y + 1, roof)
    h = np.where(under & (d < 0), np.maximum(roof, np.where(d > -17 + wob * 0.5, FLOOR, bowl)), h)
    h = np.where(under & (d >= 0), np.maximum(roof, h), h)
    # water
    s = lagoon(x, z)
    wet = (s < 0) & (np.hypot(x, z) < 78) & (d < 14)
    h = np.where(s < 3.5, np.minimum(h, np.maximum(1, 1 + np.floor(s * 0.6))), h)
    h = np.where(wet, np.maximum(-7, np.round(-1.5 + s * 0.75)), h)
    c.h = np.round(h).astype(int)
    c.deg, c.d, c.wet, c.shore = deg, d, wet, s
    foot = out + 2.5 + (noise(x, z, 6, 9) - 0.5) * 3
    c.ours = ((d < foot) & (ends == 1)) | (d < -3) | (wet & (z < 60)) | ((s < 4) & (z < 50) & (z > 30) & (d < foot + 2))
    grown = noise(x, z, 6, 21)
    for ix, iz in np.argwhere(c.ours):
        X, Z, H = ix - R, iz - R, int(c.h[ix, iz])
        H = max(H, LOW + 4)
        water = bool(wet[ix, iz])
        near = [c.h[min(2 * R, max(0, ix + p)), min(2 * R, max(0, iz + q))] for p, q in ((1, 0), (-1, 0), (0, 1), (0, -1))]
        steep = H - min(near) > 1
        bottom = min(-4, H - 5, min(near) - 1)
        for y in range(max(LOW, bottom), H):
            deep = H - 1 - y
            if water:
                n = "sand" if deep < 2 and h3(X, 0, Z) > 0.35 else "gravel" if deep < 2 else "stone"
            elif H <= 1 and s[ix, iz] < 3.2:
                n = "sand" if h3(X, 1, Z) > 0.3 else "gravel"
            elif steep:
                n = rock(X, y, Z) if deep or grown[ix, iz] < 0.45 and H - min(near) > 2 else "grass_block" if grown[ix, iz] < 0.7 else "moss_block"
            else:
                n = "grass_block" if deep == 0 else "dirt" if deep < 3 else rock(X, y, Z)
            c.set(X, y, Z, n)
        for y in range(H, 0):
            c.set(X, y, Z, "water")
        for y in range(max(H, 0), HIGH + 1):
            c.g[ix, y - LOW, iz] = AIR


def hall_shell(c):
    """Turf over boards over ribs: the way the Thule built with a whale's."""
    x, z = np.meshgrid(np.arange(-R, R + 1), np.arange(-R, R + 1), indexing="ij")
    for ix, iz in np.argwhere((np.abs(c.deg) <= HALL + 0.6) & (np.abs(c.d) < 24)):
        X, Z, deg, d = ix - R, iz - R, float(c.deg[ix, iz]), float(c.d[ix, iz])
        for y in range(FLOOR - 1, 40):
            s = float(shell(deg, d, y))
            if s < -3.1:
                c.set(X, y, Z, "air" if y >= FLOOR else "spruce_planks" if (X + Z) % 7 else "dark_oak_planks")
            elif s < -2.0 and y >= FLOOR:
                c.set(X, y, Z, "spruce_planks" if y > FLOOR else "cobblestone")
            elif s < -0.2 and d < 0 and y >= FLOOR:
                c.set(X, y, Z, "dirt" if s < -1.1 else "grass_block" if noise(X * 1.7 + y, Z + y, 4, 31) > 0.38 else "moss_block")


def ribs(c):
    """Ten pairs over the hall, and three more each side with nothing on them but weather."""
    turns = [-60, -54.5, -49] + [s * a for s in (-1, 1) for a in np.linspace(6.6, 42.4, 5)] + [49, 54.5, 60]
    for deg in turns:
        bare = abs(deg) > HALL
        k = 1 - 0.13 * (min(abs(deg), HALL) / HALL) ** 2 - (max(0, abs(deg) - HALL) / 100 if bare else 0)
        A, B = 14.0 * k, 27.0 * k
        for side in (-1, 1):
            t = np.linspace(0, 1, 90) * np.pi / 2
            d, y = side * (A + 0.2) * np.cos(t) ** (2 / 2.3), FLOOR - 1 + (B + 0.2) * np.sin(t) ** (2 / 2.3)
            if bare and side < 0:                                   # broken off, so that a dragon can get in
                keep = y > {49: 22, 54.5: 24, 60: 21}[abs(deg)] - (3 if deg > 0 else 0)
                stub = y < {49: 9.5, 54.5: 7.6, 60: 11}[abs(deg)]
                parts = [keep, stub]
            else:
                parts = [np.ones_like(y, bool) if side < 0 or bare else y > 15 + 5 * h3(deg, 3)]   # the far side is deep in the hill
            for part in parts:
                rx, rz = ring(deg, CURVE + d[part])
                if len(rx) > 1:
                    c.tube(np.stack([rx, y[part], rz], 1), [1.2, 1.05, 1.3], old_bone if bare or side > 0 else bone)


def spine(c):
    """Every bone of its back, from behind the skull to the end of its tail, and the plates that stand up from them."""
    deg, c.tips = np.linspace(-146, 162, 420), []
    roof = np.interp(np.abs(deg), (0, HALL, OPEN, 74), (FLOOR - 1 + 27, FLOOR - 1 + 27 * 0.87, 25, 26))
    y = np.where(np.abs(deg) < 68, roof, crest(deg) - 0.2)
    size = np.interp(deg, (-146, -90, -60, 0, 60, 100, 162), (1.3, 1.3, 1.9, 1.9, 1.8, 1.2, 0.6))
    x, z = ring(deg)
    hole = np.abs(deg) > 4.2                                        # where the smoke goes out, and sometimes a dragon
    for part in (deg < -4.2, deg > 4.2):
        c.tube(np.stack([x, y, z], 1)[part], size[part], old_bone)
    for a in np.concatenate([np.arange(-142, -5, 5.4), np.arange(6, 160, 5.4)]):
        tall = np.interp(a, (-146, -120, -80, -58, 0, 58, 90, 130, 160), (1.5, 2.6, 5.5, 7.5, 6.5, 6.5, 4.2, 2.4, 1))
        i = int(np.argmin(np.abs(deg - a)))
        px, pz = x[i], z[i]
        back = np.radians(a)
        lean = np.array([np.cos(back), 0, np.sin(back)]) * 0.45     # leaning towards the tail
        pts = [np.array([px, y[i], pz]) + lean * k + np.array([0, k, 0]) for k in np.linspace(0, tall + size[i], 14)]
        c.tips.append(pts[-1])
        c.tube(pts, [1.15 if tall > 4 else 0.75, 0.55], old_bone)


# ------------------------------------------------------------------ its head

HEAD, FACING = np.array([-31.0, 1.0, 35.0]), 14.0                   # the back of its skull, and which way its nose points (degrees south of east)


def headwards(X, Y, Z):
    a = np.radians(FACING)
    dx, dz = X - HEAD[0], Z - HEAD[2]
    return dx * np.cos(a) + dz * np.sin(a), Y - HEAD[1], -dx * np.sin(a) + dz * np.cos(a)


def head_at(u, v, w):
    a = np.radians(FACING)
    return HEAD[0] + u * np.cos(a) - w * np.sin(a), HEAD[1] + v, HEAD[2] + u * np.sin(a) + w * np.cos(a)


def skull(c):
    X, Y, Z = np.meshgrid(np.arange(-48, 6), np.arange(0, 34), np.arange(12, 62), indexing="ij")
    u, v, w = headwards(X, Y, Z)
    aw = np.abs(w)

    def ell(cu, cv, cw, a, b, e):
        return np.sqrt(((u - cu) / a) ** 2 + ((v - cv) / b) ** 2 + ((aw - cw) / e) ** 2) - 1

    t = np.clip((u - 6) / 22, 0, 1)
    wide, high, low = 6.4 - 2.9 * t ** 0.8, 11.5 - 4.6 * t ** 0.75, 4.2 + 0.8 * t
    snout = (u >= 5) & (u <= 28.4 - 0.05 * (w ** 2)) & (v >= low) & (v <= high - 0.10 * aw ** 1.7) & (aw <= wide)
    cranium = ell(4.5, 8.6, 0, 8.6, 7.2, 7.6) < 0
    cheek = ell(3.5, 5.2, 5.4, 6.2, 4.4, 2.8) < 0
    brow = ell(11.5, 12.2, 4.6, 4.6, 1.6, 2.2) < 0
    crestline = (u > 6) & (u < 24) & (aw < 1.1) & (v <= high + 1.2) & (v > high - 1.5)
    jaw = (u >= 2) & (u <= 26.2 - 0.05 * w ** 2) & (v >= 0) & (v <= 1.9) & (aw <= 6.2 - 2.9 * np.clip((u - 6) / 22, 0, 1)) & (aw >= np.where(u < 25, 2.6 - 1.2 * t, 0))
    hinge = ell(2.5, 3.4, 5.6, 3.4, 4.0, 1.7) < 0
    solid = snout | cranium | cheek | brow | crestline | jaw | hinge
    # inside, where the forge is
    hollow = (ell(4.2, 7.4, 0, 6.6, 6.2, 5.6) < 0) & (v >= 1) | ((u > 4) & (u < 20) & (v >= 1) & (v < low + 1.6) & (aw < wide - 1.7))
    eye = np.sqrt(((u - 11) / 2.9) ** 2 + ((v - 9.0) / 2.3) ** 2 + ((aw - 6.0) / 3.4) ** 2) < 1
    nose = np.sqrt(((u - 25.6) / 1.5) ** 2 + ((v - 7.0) / 1.9) ** 2 + ((aw - 1.7) / 1.05) ** 2) < 1
    temple = np.sqrt(((u - 1.5) / 2.4) ** 2 + ((v - 8.8) / 2.0) ** 2 + ((aw - 7.4) / 2.2) ** 2) < 1
    out = solid & ~hollow & ~eye & ~nose & ~temple
    dirs = head_at(1, 0, 0) - np.array(head_at(0, 0, 0))
    for i, j, k in np.argwhere(solid | hollow):
        x, y, z = int(X[i, j, k]), int(Y[i, j, k]), int(Z[i, j, k])
        if out[i, j, k]:
            c.set(x, y, z, old_bone(x, y, z, dirs if v[i, j, k] > 3 or u[i, j, k] > 6 else (0, 1, 0)))
        elif v[i, j, k] >= 0.5:
            c.set(x, y, z, "air")
    # what looks out of the sockets
    for i, j, k in np.argwhere(eye & (aw < 4.1) & (aw > 2.9)):
        c.set(X[i, j, k], Y[i, j, k], Z[i, j, k], "shroomlight" if abs(u[i, j, k] - 11) < 1.4 and abs(v[i, j, k] - 9.0) < 1.5 else "polished_blackstone")
    # teeth, both rows
    for side in (-1, 1):
        for n, q in enumerate(np.arange(8, 27.5, 2.1)):
            s = np.clip((q - 6) / 22, 0, 1)
            at = side * (6.4 - 2.9 * s ** 0.8 - 0.5)
            long = 3 if n % 3 == 1 or q > 24 else 2
            for k in range(long):
                c.set(*head_at(q, 4.0 + 0.8 * s - k, at), "calcite" if k < long - 1 else "diorite_wall")
            if n % 2 == 0:
                c.set(*head_at(q + 1, 2.4, side * (6.2 - 2.9 * s - 0.6)), "calcite")
        # horns: back over the neck, then up
        a = [head_at(1, 13.5, side * 4.8), head_at(-5, 18, side * 7), head_at(-13, 20.5, side * 9.5), head_at(-18, 27, side * 9)]
        c.tube(bezier(*a, n=70), [2.1, 1.7, 1.2, 0.5], lambda x, y, z, d, t: bone(x, y, z, d) if t < 0.72 else "smooth_basalt" if t < 0.86 else "polished_blackstone")
        b = [head_at(-1, 6.5, side * 7), head_at(-5, 7.5, side * 10), head_at(-9, 10.5, side * 10.5)]
        c.tube(bezier(*b, n=30), [1.3, 0.5], old_bone)


# ------------------------------------------------------------------ the wing it put over them

SHOULDER, ELBOW, WRIST = (-43, 25, -13), (-41, 43, -3), (-22, 38, -3)
TIPS = [((-6, 5, -15), 9), ((-6, 2, 3), 10), ((-10, 1, 17), 10), ((-24, 2, 21), 9), ((-41, 13, 12), 6)]
CLOTH = ["white_wool", "white_wool", "light_gray_wool", "brown_wool"]


def fingers():
    out = []
    for tip, lift in TIPS:
        w, q = np.array(WRIST, float), np.array(tip, float)
        mid = w * 0.40 + q * 0.60
        mid[1] = w[1] * 0.78 + q[1] * 0.22 + lift
        p = bezier(w, mid, q, n=400)
        far = np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(p, axis=0), axis=1))])
        out.append(np.stack([np.interp(np.linspace(0, far[-1], 100), far, p[:, k]) for k in range(3)], 1))
    return out


def wing(c):
    c.tube(bezier(SHOULDER, (-48, 36, -9), ELBOW, n=40), [2.5, 1.8, 2.1], old_bone)
    c.tube(bezier(ELBOW, (-33, 47, -5), WRIST, n=40), [2.0, 1.5, 2.1], old_bone)
    c.tube(bezier(WRIST, (-19, 44, -7), (-15, 45, -11), n=16), [1.4, 0.5], bone)          # its thumb
    f = fingers()
    # sailcloth between them, a quilt of nine colours and whatever else there was, and what the winters have left of it
    for n, (a, b) in enumerate(zip(f, f[1:])):
        for i in np.linspace(0.04, 0.88, 200):
            p, q = a[int(i * 99)], b[int(i * 99)]
            span = np.linalg.norm(p - q)
            for j in np.linspace(0, 1, int(span * 2.4) + 2):
                sag = np.sin(j * np.pi)
                edge = 0.88 - 0.24 * sag                            # cut in between the fingers, the way a wing is
                if i > edge:
                    continue
                m = p * (1 - j) + q * j - np.array([0, 2.0 * sag * i, 0])
                x, y, z = np.round(m).astype(int)
                if noise(x * 1.0, z + y, 4.6, 41 + n) > 0.83 and 0.15 < j < 0.85 and i > 0.25 or i > edge - 0.07 and h3(x, y, z) > 0.6:
                    continue
                row, col = int(i * 8.5), int(j * max(1.99, span / 6.0))
                k = h3(row * 3 + n, col, n * 7)
                c.set(x, y, z, f"@D{int(k * 97) % 9}" if (row + col + n) % 2 and k > 0.12 else CLOTH[int(k * 53) % 4], "air")
    for p in f:
        c.tube(p, [1.6, 1.0, 0.85], old_bone)


def tail(c):
    """The blade on the end of it, standing up out of the water, where the light is kept."""
    x, z = ring(160)
    a = np.radians(160)
    along = np.array([np.cos(a), 0, np.sin(a)])
    root = np.array([x, 1.0, z])
    c.tube([root, root + along * 5 + (0, 1, 0), root + along * 8 + (0, 5, 0)], [1.6, 1.3, 1.1], old_bone)
    base = root + along * 8 + (0, 4, 0)
    # an outline and a midrib, like the frame of a leaf, so you can see the sea through it
    for side in (-1, 1):
        c.tube(bezier(base, base + along * 6.8 * side + (0, 2.5, 0), base + along * 4.6 * side + (0, 8, 0), base + (0, 13, 0), n=50), [1.0, 0.8, 0.6], old_bone)
    c.tube([base, base + (0, 4, 0)], [0.9, 0.6], old_bone)
    return base


def dragon(c):
    land(c)
    hall_shell(c)
    ribs(c)
    spine(c)
    skull(c)
    wing(c)
    c.light = tail(c)

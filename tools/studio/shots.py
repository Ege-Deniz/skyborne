"""
The pictures. Each one is a function; run them by name.

    blender -b -P tools/studio/shots.py -- --out <folder> [--draft] hero nine haven ...
"""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import numpy as np                                       # noqa: E402
from props import *                                      # noqa: E402,F403
from stage import HERE                                   # noqa: E402

FLOCK = os.path.join(HERE, "flock.csv")

SHOTS = {}


def shot(w=2560, h=1440, samples=128):
    def wrap(f):
        SHOTS[f.__name__] = (f, w, h, samples)
        return f
    return wrap


DAWN = [(-1, "#5a4a78"), (-0.05, "#ff9a76"), (0.06, "#ffb98a"), (0.22, "#c98fb4"), (0.5, "#5f79c4"), (1, "#26428f")]
DUSK = [(-1, "#2a2350"), (-0.04, "#ff8f5a"), (0.05, "#ff9f73"), (0.18, "#b06aa0"), (0.45, "#4a4a9c"), (1, "#1b2360")]
NOON = [(-1, "#8fb8d8"), (-0.02, "#d6eefa"), (0.10, "#9fd4f4"), (0.35, "#4f9fe4"), (1, "#1a5fc0")]
NIGHT = [(-1, "#0a1030"), (-0.03, "#4a5fae"), (0.10, "#2c3f8f"), (0.4, "#141f5c"), (1, "#070b2c")]


@shot()
def key(o):
    """First light over a sea of cloud. The two of you, going that way, and everybody else already up."""
    sky(DAWN, sun=(9, 6.5), sun_color="#ffc27a", glow="#ff9050", power=7.5, fill=1.0)
    cloud_sea(110, 110, 13, 2.8, 11, cover=0.5, at=(10, 128, -30), mat=cloud_mat(0.5, "#fff4ee", forward=0.4), near=lambda x, y: -0.25 * np.exp(-((x - 52) ** 2 + y ** 2) / 700))
    d = dragon("nightglide", [("glide", 0.3, 1.0)], at=(-1.2, 0, 0), turn=(-24, 9, 20), tweak={"head": (4, 20, 0), "neck": (0, 8, 0)}, through=0.85)
    rider(d, "folk_isla", {"head": (0, 22, 0)}, lean=24)
    flock(FLOCK, at=(16, 138, 15), heading=-66, through=0.8, keep=lambda b: b["side"] < 45)
    panel((-9, -16, 9), (0, 0, 0), "#a9b8ff", 1500, 10)
    camera((1.0, -11.5, 3.7), (1.6, 0, 2.2), lens=25, focus=(-1, 0, 1), fstop=11)
    return dict(bloom=0.5, exposure=0.15)


@shot()
def nine(o):
    """The whole family, on a hill, in the evening. Nobody would stand still."""
    sky(DUSK, sun=(-20, 10), sun_color="#ffb060", glow="#ff7a40", power=8, fill=1.0)
    n = fbm((120, 90), (16, 16), 5)
    hill = lambda x, y: np.clip((y + 9) / 3.4, 0, 5.2) - np.clip(np.abs(x + 1) - 15, 0, 99) * 0.28 - np.clip(y - 14, 0, 99) * 0.5
    h = terrain(120, 90, lambda x, y: hill(x, y) + (n - 0.5) * 2.2, lambda x, y, h: np.where(n > 0.56, "#70824a", np.where(n < 0.42, "#55733f", "#637b45")), at=(0, 0, -6), grain=0.07)
    g = lambda x, y: h[int(round(x + 60)), int(round(y + 45))] - 6
    cast = [("cinderhorn", -7.4, 0.4, None, (202, 0, 0), [("idle", 0.8, 1)], {"head": (-6, -14, 0)}), ("nightglide", -4.0, -5.0, None, (214, 0, 0), [("idle", 1.0, 1)], {"neck": (-10, 0, 0), "head": (4, 10, 6)}),
            ("rimeback", 0.6, 4.4, None, (184, 0, 0), [("idle", 0.5, 1)], {}), ("thornquill", 1.5, -6.4, None, (160, 0, 0), [("idle", 0.3, 1)], {"head": (-14, 4, -8)}),
            ("mirehood", 4.7, -2.4, None, (166, 0, 0), [("idle", 0.9, 1)], {"head": (0, 6, 0)}), ("tidewyrm", 8.9, 2.6, None, (150, 0, 0), [("idle", 1.2, 1)], {"head": (0, 14, 0)}),
            ("lumenmoth", -8.6, 1.5, 6.4, (206, 8, 14), [("fly", 0.05, 1)], {}), ("twinstorm", -3.6, 9.0, 8.2, (192, 12, -10), [("fly", 0.1, 1)], {}), ("duneskate", 8.4, 6.5, 8.4, (150, 24, -20), [("glide", 0.6, 1)], {})]
    for sid, x, y, z, turn, layers, tw in cast:
        dragon(sid, layers, at=(x, y, g(x, y) if z is None else z), turn=turn, wear=(), through=0.85, tweak=tw, shine=2.6)
    person("folk_pip", {"arm_r": (-165, 0, 14), "arm_l": (-165, 0, -14), "head": (-8, 0, 0)}, at=(-1.2, -7.4, g(-1.2, -7.4)), heading=182, size=0.74)
    cloud_sea(90, 60, 10, 4, 3, cover=0.55, at=(0, 170, -34), mat=cloud_mat(0.4, "#ffe9e0"))
    panel((2, -27, 7), (0, 0, 0), "#ffd8c4", 11000, 12)
    camera((0.4, -26.5, -3.2), (0.4, 0, 1.15), lens=28, focus=(0, -5, -3), fstop=13)
    return dict(bloom=0.4, exposure=0.25)


@shot()
def village(o):
    """Haven, just as the lamps are lit."""
    sky(DUSK, sun=(-38, 5), sun_color="#ffa050", glow="#ff7a40", power=4.2, fill=1.0)
    haven()
    r = np.random.default_rng(8)
    n = fbm((170, 170), (22, 22), 9)
    far = lambda x, y: np.maximum(np.abs(x + 0.5), np.abs(y + 0.5)) - 34.5
    def height(x, y):
        f = far(x, y)
        return np.where(f <= 0, -9, np.where(f < 40, (n - 0.5) * np.clip(f, 0, 20) * 0.75 - np.clip(f - 14, 0, 99) * 0.55, -30))
    h = terrain(170, 170, height, lambda x, y, h: np.where(n > 0.55, "#5f8d40", "#6d9a44"), at=(0, 0, 0))
    t = Blocks()
    for _ in range(420):
        x, y = r.integers(-62, 62, 2)
        f = max(abs(x + 0.5), abs(y + 0.5)) - 34.5
        if 3 < f < 27 and not (abs(x) < 5 and f < 12) and h[x + 85, y + 85] > -14:
            spruce(t, x, y, h[x + 85, y + 85], int(r.integers(7, 14)), r)
    t.build()
    for x, y, z in ((0, 0, 3), (0, 16, 5), (-13, 2, 3), (13, 2, 3), (-13, 12, 3), (13, 12, 3), (-13, -12, 3), (13, -12, 3), (12, 22, 4), (-14, -28, 13), (0, -22, 4)):
        lamp((x, y, z), "#ffb055", 260, 0.6)
    for sid, at, turn, a, t0 in (("rimeback", (-15, -18, 17), (60, 4, -18), "glide", 0.5), ("twinstorm", (22, 6, 22), (110, 0, 20), "fly", 0.2), ("lumenmoth", (3, -26, 12), (75, 6, -10), "fly", 0.1), ("nightglide", (-31, 12, 24), (-70, 8, 16), "glide", 1)):
        dragon(sid, [(a, t0, 1)], at=at, turn=turn, size=1.15)
    cloud_sea(100, 100, 9, 5, 21, cover=0.5, at=(0, 90, -52), mat=cloud_mat(0.3, "#ffe4d8"))
    camera((44, -66, 36), (0, 3, 2), lens=34)
    return dict(bloom=0.7, exposure=0.35)


@shot()
def goats(o):
    """The goat run: yours, for now."""
    sky(NOON, sun=(-30, 24), sun_color="#fff0cf", glow="#fff2d8", power=6.5, fill=1.0, disc=False)
    haven(lit=0.25)
    r = np.random.default_rng(8)
    n = fbm((170, 170), (22, 22), 9)
    far = lambda x, y: np.maximum(np.abs(x + 0.5), np.abs(y + 0.5)) - 34.5
    h = terrain(170, 170, lambda x, y: np.where(far(x, y) <= 0, -9, (n - 0.45) * np.clip(far(x, y), 0, 30) * 0.9), lambda x, y, h: np.where(n > 0.55, "#6fa045", "#80b04c"))
    t = Blocks()
    for _ in range(260):
        x, y = r.integers(-80, 80, 2)
        if 6 < max(abs(x), abs(y)) - 34.5 < 44:
            spruce(t, x, y, h[x + 85, y + 85], int(r.integers(7, 13)), r)
    t.build()
    for team, x, z in (("gold", 0, 22), ("blue", -9, 29), ("orange", 9, 29), ("pink", 9, 17)):
        basket(team, (x + 0.5, -z - 0.5, 6 if team == "gold" else 7))
    d = dragon("rimeback", [("glide", 0.30, 1)], at=(-2.6, -21.4, 11.2), turn=(-118, -5, 24), wear=("tack", "cloth"), cloth="#f2c230", tweak={"head": (10, 14, 0)}, through=0.85)
    rider(d, "folk_maren", {"head": (24, -10, 0), "arm_r": (-20, 0, 20)}, lean=26)
    goat(at=(0, 0.3, -1.45), parent=d, heading=20, legs=1.5, tilt=-10)
    e = dragon("thornquill", [("fly", 0.1, 1)], at=(-9.8, -13.6, 14.2), turn=(-140, -4, -14), cloth="#e77fb0", tweak={"head": (0, -10, 0)})
    rider(e, "folk_pip", {"arm_r": (-165, 0, 10), "arm_l": (-165, 0, -10), "head": (-10, 0, 0)}, size=0.74, lean=4)
    f = dragon("tidewyrm", [("fly", 0.55, 1)], at=(8.5, -9, 16.0), turn=(150, -8, -22), cloth="#3c6fd0")
    rider(f, "folk_isla")
    for i, (x, y) in enumerate(((0.1, -22.2), (0.8, -23.0))):
        goat(at=(x, y, 6.25), heading=40 + i * 150, coat=("#f0e8da", "#cbb79a")[i])
    puffs = cloud_mat(0.6)
    for i, (x, y, z) in enumerate(((-70, 120, 52), (50, 150, 62), (110, 90, 44), (-10, 190, 74))):
        puff(30 + i, (20, 11, 6), 3.0, (x, y, z), puffs)
    camera((3.9, -34.8, 9.3), (-0.9, -20, 11.0), lens=23, focus=(-2, -23, 8), fstop=11)
    return dict(bloom=0.25, exposure=0.1)


@shot()
def crossing(o):
    """The morning they all go over."""
    sky(DAWN, sun=(4, 7), sun_color="#ffcf90", glow="#ff9a60", power=6, fill=1.0)
    n = fbm((120, 90), (16, 16), 2)
    r = np.random.default_rng(3)
    h = terrain(120, 90, lambda x, y: 6 * np.exp(-((x + 9) ** 2 / 260 + (y + 30) ** 2 / 160)) + (n - 0.5) * 7 - np.clip(y + 10, 0, 99) * 0.10, lambda x, y, h: np.where(n > 0.5, "#6f9a48", "#5f8a46"), at=(0, 40, -8))
    g = lambda x, y: h[int(x + 60), int(y - 40 + 45)] - 8
    t = Blocks()
    for x, y in ((14, 14), (20, 24), (-24, 20), (-30, 34), (26, 40), (9, 44), (-14, 46), (34, 22), (-38, 24), (30, 56), (-22, 60)):
        spruce(t, x, y, g(x, y), int(r.integers(8, 14)), r)
    t.build()
    d = dragon("tidewyrm", [("idle", 1.0, 1)], at=(-3.7, 9.6, g(-3.7, 9.6)), turn=(-62, 0, 0), tweak={"neck": (-16, 0, 0), "neck2": (-12, 0, 0), "head": (-8, 0, 0)})
    person("folk_maren", {"head": (-34, 0, 0), "arm_r": (-128, 0, 10)}, at=(-10.2, 9.4, g(-10.2, 9.4)), heading=-10)
    person("folk_pip", {"head": (-30, 0, 0), "arm_r": (-150, 0, 14)}, at=(-11.6, 9.0, g(-11.6, 9)), heading=-6, size=0.72)
    flock(FLOCK, at=(50, 64, 31), heading=-101, through=0.8, keep=lambda b: b["side"] < 40)
    panel((-6, -8, 8), (-7, 9, 0), "#b8c0ff", 900, 8)
    cloud_sea(90, 50, 8, 5, 17, cover=0.42, at=(0, 230, -20), mat=cloud_mat(0.3, "#ffeee6"))
    camera((-8.6, -7.0, 0.6), (-3.8, 12, 7.9), lens=20)
    return dict(bloom=0.5, exposure=0.15)


@shot()
def elder(o):
    """About sixty blocks long, with a small wood growing on its back."""
    sky(NIGHT, sun=(20, 24), sun_color="#cfdcff", glow="#6f8cff", power=2.6, fill=0.9, disc=False, stars=5.0, halo=0.5)
    giant("dragon_elder", [("drift", 3.0, 1)], 4.0, at=(0, 30, 4), turn=(118, 4, -10), shine=7, through=0.8)
    d = dragon("lumenmoth", [("fly", 0.1, 1)], at=(-9.5, 9, -3.4), turn=(112, 8, 14), shine=8, wear=("tack", "cloth"), cloth="#3c6fd0")
    rider(d, "folk_oren", {"head": (-16, -40, 0)}, lean=8)
    cloud_sea(110, 110, 12, 3.4, 41, cover=0.45, at=(0, 110, -44), mat=cloud_mat(0.45, "#dfe6ff"))
    lamp((-9.5, 7.4, -1.6), "#ffd98a", 200, 0.6)
    panel((-40, -30, 26), (0, 30, 6), "#8fa8ff", 26000, 40)
    camera((2, -26, -0.5), (1.5, 26, 9.0), lens=24)
    return dict(bloom=0.7, exposure=0.7)


@shot()
def hollow(o):
    """What's asleep on the shore."""
    sky([(-1, "#02090c"), (0.0, "#06222a"), (0.6, "#04161c"), (1, "#9fe0e0")], sun=(0, 80), sun_color="#c8fff4", glow="#58d8d0", power=0.6, fill=0.35, disc=False, halo=0.2)
    n = fbm((150, 150), (18, 18), 6)
    h = terrain(150, 150, lambda x, y: np.where(np.hypot(x * 0.8, y + 22) < 50, -5, (np.hypot(x * 0.8, y + 22) - 50) * 0.9) + (n - 0.5) * 8, lambda x, y, h: np.where(n > 0.52, "#2c4a4e", "#22383f"), at=(0, 40, 0))
    quads("lake", np.array([[(-80, -40, -0.4), (80, -40, -0.4), (80, 120, -0.4), (-80, 120, -0.4)]]), mat=water_mat("#04262c", 0.03))
    r = np.random.default_rng(7)
    c = Blocks()
    for bx, by, hh, w, lean in ((0, 0, 40, 6, 0.10), (7, 3, 24, 4, 0.28), (-8, 2, 27, 4, -0.25), (3, -7, 16, 3, 0.2), (-4, 8, 19, 3, -0.3), (12, -4, 11, 2, 0.45), (-13, -3, 12, 2, -0.4)):
        for z in range(-3, hh):
            k = w * (1 if z < hh * 0.72 else (hh - z) / (hh * 0.28))
            for dx in range(-w, w + 1):
                for dy in range(-w, w + 1):
                    if abs(dx) + abs(dy) * 0.9 <= k:
                        c.put(bx + dx + z * lean, by + dy, z, ("#5ff0e0", "#8ffaf0", "#3fd0cc")[r.integers(3)], 0.16 if r.random() < 0.5 else 0.05)
    c.build(at=(8, 56, 0), name="crystal")
    m = Blocks()
    for x, y, s in ((-34, 34, 9), (-27, 44, 6), (38, 38, 8), (32, 22, 5), (-40, 20, 5)):
        z0 = h[x + 75, y - 40 + 75]
        for z in range(s):
            m.put(x, y, z0 + z, "#bfe8dc")
        for dx in range(-s // 2, s // 2 + 1):
            for dy in range(-s // 2, s // 2 + 1):
                if dx * dx + dy * dy <= s * s / 4 + 0.5:
                    m.put(x + dx, y + dy, z0 + s, "#1fa890", 0.12)
    m.build()
    giant("tyrant", [("idle", 1.0, 1)], 3.4, at=(-12, 24, 0.2), turn=(214, 0, 0), shine=9, cracks=1, tweak={"neck": (8, 0, 0)})
    d = dragon("nightglide", [("hover", 0.2, 1)], at=(9.5, -7, 5), turn=(36, 0, 0), shine=6)
    rider(d, "folk_isla", lean=10)
    fog = cloud_mat(0.0062, "#8fe8e0", name="fog", forward=0.5)
    cloud(np.ones((1, 1, 1), bool), 150, (-75, -34, -4), fog, "fog")
    lamp((8, 44, 26), "#6ffff0", 21000, 5)
    lamp((-4, 6, 5), "#ff7a4a", 900, 2)
    panel((22, -16, 16), (-10, 22, 8), "#8fd8ff", 9000, 12)
    camera((14, -20, 5.5), (-2.5, 22, 9.5), lens=23)
    return dict(bloom=0.8, exposure=0.35, steps=1)


@shot()
def hand(o):
    """Look at something else, and wait."""
    sky([(-1, "#3a3a60"), (-0.03, "#ffc8a0"), (0.08, "#f0b0b8"), (0.3, "#8a90cc"), (1, "#3a4c94")], sun=(24, 9), sun_color="#ffbf86", glow="#ff9a6a", power=5, fill=1.0)
    n = fbm((110, 110), (14, 14), 12)
    r = np.random.default_rng(5)
    h = terrain(110, 110, lambda x, y: (n - 0.5) * 5 * np.clip(np.hypot(x, y + 32) / 14 - 0.5, 0, 2) + np.clip(y - 6, 0, 99) * 0.16, lambda x, y, h: np.where(n > 0.55, "#e8eefa", "#f6f8ff"), at=(0, 32, 0), grain=0.03)
    g = lambda x, y: h[int(x + 55), int(y - 32 + 55)]
    t = Blocks()
    for _ in range(80):
        x, y = int(r.integers(-50, 50)), int(r.integers(9, 80))
        if abs(x + (y - 9) * 0.05) > 7:
            spruce(t, x, y, g(x, y), int(r.integers(8, 17)), r, leaf=("#3f6a5c", "#dfe9f6", "#35594f", "#4a7566", "#eef3fc"))
    t.build()
    d = dragon("rimeback", [("idle", 0.6, 1)], at=(2.9, 0.6, g(3, 0.6)), turn=(96, 0, 0), wear=(), tweak={"neck": (22, 0, 0), "neck2": (16, 0, 0), "head": (10, 0, 0)}, through=0.8)
    person("folk_isla", {"arm_r": (-72, 4, 0), "arm_l": (-8, 0, 0), "head": (6, 34, 0), "leg_l": (-24, 0, 0), "leg_r": (16, 0, 0)}, at=(-3.3, 0.9, g(-3.3, 0.9) + 0.62), heading=-90, lean=14, hips=True)
    panel((-3, -9, 5), (0, 0, 1.5), "#cfd6ff", 260, 5)
    camera((-0.4, -9.9, 2.3), (0.35, 0.5, 1.12), lens=30, focus=(-1.8, 0.6, 1.5), fstop=2.2)
    return dict(bloom=0.4, exposure=0.1)


@shot()
def pip(o):
    """What Pip came up for."""
    sky(NOON, sun=(26, 20), sun_color="#fff0cf", glow="#fff0d0", power=6.5, fill=1.05, disc=False)
    r = np.random.default_rng(9)
    n = fbm((160, 160), (9, 5), 3, 3)
    sea = lambda x, y, h: np.where(n > 0.62, "#8fd8ee", np.where(n > 0.5, "#2f93d0", "#1f78bc"))
    terrain(160, 160, lambda x, y: (n - 0.5) * 3.4, sea, at=(0, 60, -5.2), grain=0.05)
    d = dragon("tidewyrm", [("fly", 0.42, 1)], at=(0, 0, 0), turn=(128, 3, 16), tweak={"head": (0, -16, 0)}, through=0.85, cloth="#e77fb0")
    rider(d, "folk_isla", {"head": (6, -24, 0)}, lean=30)
    rider(d, "folk_pip", {"arm_r": (-168, 0, 14), "arm_l": (-168, 0, -14), "head": (-16, -20, 0)}, seat=1, lean=-4, size=0.74)
    s = Blocks()
    for _ in range(420):                                 # spray, where a wingtip went in
        u = r.random()
        s.put(int(-r.normal(0, 3) + 8 + u * 60), int(r.normal(0, 3 + u * 5) + 12 + u * 46), int(abs(r.normal(0, 5 * (1 - u * 0.6)))), ("#ffffff", "#dff4ff", "#a9e0f4")[r.integers(3)])
    s.build(at=(1.2, -1.4, -4.6), cell=0.16, name="spray")
    puffs = cloud_mat(0.6)
    for i, (x, y, z) in enumerate(((-70, 150, 34), (30, 190, 40), (100, 150, 30), (-130, 200, 50))):
        puff(60 + i, (24, 12, 7), 3.4, (x, y, z), puffs)
    panel((-4, -14, 4), (0, 0, 0), "#cfe8ff", 700, 8)
    camera((1.2, -8.6, 1.7), (0.35, 0, 1.0), lens=27, focus=(0, -0.5, 1), fstop=8)
    return dict(bloom=0.3, exposure=0.05)


@shot()
def shelter(o):
    """It rained all night. You wouldn't have known."""
    sky([(-1, "#05070f"), (-0.03, "#3a4a78"), (0.12, "#26335c"), (0.45, "#121a3a"), (1, "#080c20")], sun=(-28, 16), sun_color="#8fa8e8", glow="#4a64b0", power=0.7, fill=0.55, disc=False)
    r = np.random.default_rng(4)
    n = fbm((110, 110), (12, 12), 31)
    h = terrain(110, 110, lambda x, y: (n - 0.5) * 3 * np.clip(np.hypot(x, y + 38) / 12 - 0.9, 0, 2.2), lambda x, y, h: np.where(n > 0.55, "#3f5f38", np.where(n < 0.42, "#35522f", "#48693d")), at=(0, 38, 0), grain=0.08)
    g = lambda x, y: h[int(round(x + 55)), int(round(y - 38 + 55))]
    t = Blocks()
    for _ in range(90):
        x, y = int(r.integers(-50, 50)), int(r.integers(9, 84))
        if abs(x) > 4 + (y - 9) * 0.10:
            spruce(t, x, y, g(x, y), int(r.integers(9, 17)), r, leaf=("#24443a", "#1f3b33", "#2b5044"))
    t.build()
    D, a = np.array([-1.5, 0.9]), math.radians(158)
    fwd, left = np.array([-math.sin(a), math.cos(a)]), np.array([-math.cos(a), -math.sin(a)])
    d = dragon("nightglide", [("sit", 0.4, 1), ("=roof_right", 0, 1)], at=(*D, 0), turn=(158, 0, 0), wear=(), tweak={"neck": (-4, 14, 0), "neck2": (0, 8, 0), "head": (14, 34, 4)}, through=1.0, shine=3.0)
    me = D + left * 2.35 - fwd * 0.1
    person("folk_isla", {"leg_r": (-84, 14, 0), "leg_l": (-84, -14, 0), "arm_r": (-62, -26, 0), "arm_l": (-62, 26, 0), "head": (6, 26, 0)}, at=(*me, 0.16), heading=176, lean=-6, hips=True)
    dragon("lumenmoth", [("sit", 0.8, 1)], at=(*(me + fwd * 0.55 + left * 0.75), 0), turn=(150, 0, 0), wear=(), young=0.05, tweak={"head": (6, 24, 0)}, shine=2.2)
    L = me + fwd * 1.0 - left * 0.85
    b = Blocks()                                         # a lantern, stood on the grass
    for x in range(-3, 3):
        for y in range(-3, 3):
            for zz in range(0, 8):
                edge = (x in (-3, 2)) + (y in (-3, 2)) + (zz in (0, 7))
                b.put(x, y, zz, "#3a4250" if edge >= 2 or zz in (0, 7) else "#ffd070", 0 if edge >= 2 or zz in (0, 7) else 1.5)
    for x in range(-2, 2):
        for y in range(-2, 2):
            b.put(x, y, 8, "#3a4250")
    b.build(at=(*L, 0), cell=1 / 16)
    lamp((*L, 0.62), "#ffa04a", 210, 0.2)
    lamp((*(me + fwd * 0.9 + left * 0.4), 1.15), "#ffb060", 110, 0.4)
    def dry(x, y, zz):
        q = np.array([x, y]) - D
        f, l = q @ fwd, q @ left
        return zz < 3.1 and -2.2 < f < 1.7 and -1.2 < l < 4.6
    rain(3400, ((-13, -5.4, 0), (13, 14, 9)), lambda *q: not dry(*q), bright=0.7, width=0.010, fall=0.55)
    rain(120, ((-5, -7.6, -0.4), (6, -6.0, 5)), lambda x, y, zz: abs(x - 0.6) > 2.0, seed=5, fall=0.7, width=0.008, bright=0.5)
    s = Blocks()
    for _ in range(170):                                 # where it lands
        x, y = r.uniform(-9, 9), r.uniform(-5, 7)
        if not dry(x, y, 0):
            for dx, dz in ((0, 1), (-1, 0), (1, 0)):
                s.put(x / 0.028 + dx, y / 0.028, max(g(x, y), 0) / 0.028 + dz, "#a9c0ee", 0.05)
    s.build(cell=0.028, grain=0, name="splash")
    panel((-7, -5, 6), (-1.5, 0, 1.5), "#8fa8f4", 420, 4)
    panel((6, 10, 8), (0, 0, 1), "#7f9cf0", 1300, 5)
    camera((0.75, -8.7, 1.25), (0.62, 0, 1.42), lens=31, focus=(*(me + fwd * 0.3), 1.0), fstop=3.4)
    return dict(bloom=0.5, exposure=0.55, haze=("#1d2950", 12, 70, 0.75))


@shot()
def lights(o):
    """Full moon, over Haven. They move over to let you through."""
    sky(NIGHT, sun=(18, 13), sun_color="#c4d2ff", glow="#5a70c8", power=0.9, fill=0.8, stars=1.0)
    haven(at=(0, 0, 0), lit=1.0)
    r = np.random.default_rng(8)
    n = fbm((170, 170), (22, 22), 9)
    far = lambda x, y: np.maximum(np.abs(x + 0.5), np.abs(y + 0.5)) - 34.5
    h = terrain(170, 170, lambda x, y: np.where(far(x, y) <= 0, -9, (n - 0.5) * np.clip(far(x, y), 0, 20) * 0.75 - np.clip(far(x, y) - 14, 0, 99) * 0.3), lambda x, y, h: np.where(n > 0.55, "#4d7a3a", "#5a873f"))
    t = Blocks()
    for _ in range(480):
        x, y = r.integers(-76, 76, 2)
        f = far(x, y)
        if 3 < f < 42 and h[x + 85, y + 85] > -14:
            spruce(t, x, y, h[x + 85, y + 85], int(r.integers(7, 14)), r)
    t.build()
    for x, y, z in ((0, 0, 3), (0, 16, 5), (-13, 2, 3), (13, 2, 3), (-13, 12, 3), (13, 12, 3), (-13, -12, 3), (13, -12, 3), (12, 22, 4), (-14, -28, 13), (0, -22, 4)):
        lamp((x, y, z), "#ffb055", 240, 0.6)
    eye, d0 = np.array([14.0, -50.0, 32.0]), np.array([6.4, -31.0, 25.6])
    d = dragon("nightglide", [("glide", 0.3, 1)], at=tuple(d0), turn=(20, 4, -26), through=1.0, tweak={"head": (0, -14, 0)}, shine=4)
    rider(d, "folk_isla", {"head": (-14, -20, 0), "arm_r": (-150, 0, 26)}, lean=16)
    dragon("lumenmoth", [("fly", 0.1, 1)], at=(-17, -4, 31), turn=(-40, 6, 14), wear=(), through=1.0)
    dragon("rimeback", [("glide", 0.4, 1)], at=(26, 14, 36), turn=(70, 4, -16), wear=(), through=1.0)
    w = []
    for _ in range(230):
        y = r.uniform(-34, 40)
        p = np.array([r.normal(2, 15), y, r.uniform(7, 24) + (y + 34) * 0.30 + r.exponential(4)])
        off = p - d0
        gap = np.linalg.norm(off / np.array([1.25, 1, 0.8]))
        if gap < 6:                                      # pushed aside
            p = d0 + off / max(gap, 0.1) * r.uniform(6, 7.4)
        lean, way = (24 * max(0, 1 - gap / 12), math.degrees(math.atan2(off[0], -off[1]))) if gap < 12 else (r.uniform(0, 7), r.uniform(0, 360))
        if np.linalg.norm(p - eye) > 7:
            w.append((*p, lean, way, int(r.integers(0, 8))))
    for x, y, z, k in ((9.0, -43.0, 27.2, 0), (19.0, -42.0, 31.6, 3), (17.2, -38.0, 25.4, 2), (1.0, -38.5, 31.8, 6), (12.6, -37.0, 34.4, 7)):
        w.append((x, y, z, r.uniform(3, 12), r.uniform(0, 360), k))
    lanterns(w, size=1.15, bright=5.5)
    for x, y, z, *_ in w[::9]:
        lamp((x, y, z + 0.3), "#ffab4a", 34, 0.4)
    for x, y, z in ((3.5, -33, 24), (11, -33.5, 23.5), (8, -25, 28)):
        lamp((x, y, z), "#ffab4a", 120, 0.6)
    panel((24, -52, 38), tuple(d0), "#8fa6ff", 1500, 8)
    camera(tuple(eye), (1.5, -10, 24.0), lens=27, focus=tuple(d0), fstop=9)
    return dict(bloom=0.75, exposure=0.5)


@shot()
def hatchling(o):
    """Don't move. It's comfortable."""
    sky([(-1, "#8fb8d8"), (-0.02, "#ffe6c4"), (0.10, "#bfe0ee"), (0.4, "#5fa8e4"), (1, "#2a6fc4")], sun=(-34, 22), sun_color="#ffe2a8", glow="#fff0cc", power=6.5, fill=1.0, disc=False)
    r = np.random.default_rng(6)
    n = fbm((110, 110), (13, 13), 17)
    h = terrain(110, 110, lambda x, y: (n - 0.5) * 5 * np.clip(np.hypot(x, y + 38) / 12 - 0.6, 0, 2), lambda x, y, h: np.where(n > 0.56, "#7fae4a", np.where(n < 0.42, "#6a9a40", "#74a445")), at=(0, 38, 0), grain=0.07)
    g = lambda x, y: h[int(round(x + 55)), int(round(y - 38 + 55))]
    t = Blocks()
    for _ in range(46):
        x, y = int(r.integers(-44, 44)), int(r.integers(12, 80))
        if abs(x - 3) > 3 + (y - 12) * 0.09:
            (blossom if r.random() < 0.55 else spruce)(t, x, y, g(x, y), int(r.integers(6, 11)), r)
    t.build()
    f = Blocks()
    for _ in range(150):                                 # flowers, out of focus mostly
        x, y = r.uniform(-9, 9), r.uniform(-3.5, 9)
        c = ("#f6e36a", "#ffffff", "#f29ab8", "#e8604c")[r.integers(4)]
        z0 = max(g(x, y), 0) / 0.0625
        for k in range(6):
            f.put(x / 0.0625, y / 0.0625, z0 + k, "#4f8a3a")
        for dx, dy in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1)):
            f.put(x / 0.0625 + dx, y / 0.0625 + dy, z0 + 6, c)
    f.build(cell=0.0625, grain=0.03)
    z = 0.0
    person("folk_isla", {"arm_r": (-152, -8, 30), "arm_l": (-6, 0, 6), "head": (4, -6, 0)}, at=(0, 0, z), heading=196)
    dragon("thornquill", [("sit", 0.6, 1)], at=(0.02, 0.26, z + 1.87), turn=(190, 0, 0), wear=(), young=0.0, tweak={"head": (-6, 6, 12)}, through=0.9)
    d = dragon("thornquill", [("idle", 0.5, 1)], at=(4.0, 5.4, g(4, 5)), turn=(136, 0, 0), wear=(), tweak={"head": (0, 22, 6)}, through=0.9)
    panel((3.5, -6, 4), (0, 0, 1.8), "#dfeaff", 260, 4)
    camera((-0.75, -5.0, 1.35), (0.72, 0, 1.55), lens=35, focus=(0, -0.3, 1.9), fstop=2.0)
    return dict(bloom=0.3, exposure=0.1)


@shot()
def fetch(o):
    """Again. Again. Again."""
    sky([(-1, "#6a5a60"), (-0.03, "#ffd9a0"), (0.08, "#ffc890"), (0.25, "#e8b8b0"), (0.6, "#7fa4d8"), (1, "#3f6fb4")], sun=(26, 11), sun_color="#ffc878", glow="#ffb060", power=7.5, fill=1.0)
    r = np.random.default_rng(16)
    n = fbm((120, 110), (15, 15), 23)
    h = terrain(120, 110, lambda x, y: (n - 0.5) * 4 * np.clip(np.hypot(x, y + 38) / 14 - 0.7, 0, 2) - np.clip(y - 20, 0, 99) * 0.12, lambda x, y, h: np.where(n > 0.56, "#8aa648", np.where(n < 0.42, "#738f3c", "#7f9c42")), at=(0, 38, 0), grain=0.07)
    g = lambda x, y: h[int(round(x + 60)), int(round(y - 38 + 55))]
    t = Blocks()
    for _ in range(40):
        x, y = int(r.integers(-54, 54)), int(r.integers(16, 84))
        if abs(x) > 8 + (y - 16) * 0.12:
            spruce(t, x, y, g(x, y), int(r.integers(8, 14)), r)
    t.build()
    d = dragon("nightglide", [("walk", 0.35, 1.5)], at=(0.4, 1.4, 1.0), turn=(200, -4, 5), wear=(), tweak={"head": (-6, -8, 7), "neck": (6, 0, 0), "jaw": (14, 0, 0)}, through=0.95, shine=2.6)
    c = spot(d, "jaw")
    import mathutils
    k = d["k"]
    fwd = np.array(d.matrix_world.to_3x3() @ mathutils.Vector((0, 1, 0)))
    ball(spot(d, "jaw", (0, 1.9, -6.6)), size=0.46)
    s = Blocks()
    for _ in range(110):                                 # bits of field
        s.put(r.normal(6, 26), r.normal(20, 26), abs(r.normal(4, 9)) + 8, ("#6f8f3a", "#8a6a44", "#a4bf5a")[r.integers(3)])
    s.build(cell=0.055)
    person("folk_pip", {"arm_r": (-160, 0, 16), "arm_l": (-160, 0, -16), "head": (0, 6, 0)}, at=(6.0, 8.0, g(6.0, 8.0)), heading=140, size=0.74)
    panel((-3, -8, 4), (0, 0, 1.4), "#cfdcff", 520, 5)
    camera((-0.9, -5.6, 1.15), (0.55, 0.6, 1.62), lens=27, focus=tuple(c + fwd * 0.6), fstop=3.0)
    return dict(bloom=0.45, exposure=0.1)


@shot(1024, 1024, 160)
def icon(o):
    """One face, one sun."""
    sky([(-1, "#c8413c"), (-0.35, "#f0603c"), (0.0, "#ff8a50"), (0.35, "#ec6a78"), (1, "#7c3a92")], power=0, fill=1.0, disc=False, halo=0)
    m = bpy.data.materials.new("disc")
    m.use_nodes = True
    b = m.node_tree.nodes["Principled BSDF"]
    b.inputs["Emission Color"].default_value, b.inputs["Emission Strength"].default_value = (*rgb("#fff0c0"), 1), 1.6
    s = Blocks()
    R = 11
    for x in range(-R, R + 1):
        for z in range(-R, R + 1):
            if x * x + z * z <= R * R + 4:
                s.put(x, 0, z, "#fff0c0")
    ob = s.build(at=(0.2, 9, 3.4), cell=0.42)
    ob.data.materials.clear()
    ob.data.materials.append(m)
    d = dragon("nightglide", [("fly", 0.02, 1)], turn=(232, 20, 0), wear=(), shine=5, through=1.0, tweak={"neck": (-10, 0, 0), "head": (0, -8, 0)})
    c = spot(d, "head")
    ob.location = (c[0] - 1.0, c[1] + 12, c[2] + 0.5)
    panel(c + np.array([-4, -6, 3]), c, "#a9bcff", 620, 4)
    panel(c + np.array([4, 5, 2]), c, "#ffb070", 700, 3)
    panel(c + np.array([-3, 6, 5]), c + np.array([-1.5, 0, 1.5]), "#ffd9a0", 2600, 5)
    camera(c + np.array([-1.35, -8.9, -0.3]), c + np.array([-1.35, 0, 0.45]), lens=48)
    return dict(bloom=0.35, exposure=0.1)


if __name__ == "__main__":
    import argparse, time
    ap = argparse.ArgumentParser()
    ap.add_argument("shots", nargs="*")
    ap.add_argument("--out", required=True)
    ap.add_argument("--draft", action="store_true")
    a = ap.parse_args(sys.argv[sys.argv.index("--") + 1:])
    os.makedirs(a.out, exist_ok=True)
    for name in a.shots or SHOTS:
        f, w, h, n = SHOTS[name]
        t0 = time.time()
        reset()
        kw = f(a) or {}
        if a.draft:
            w, h, n = w * 3 // 8, h * 3 // 8, 24
        shoot(os.path.join(a.out, name + ".png"), w, h, n, **kw)
        print(f"SHOT {name} {time.time() - t0:.1f}s")

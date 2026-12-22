"""
Coats: every species comes in five, and they differ in their markings as well as their colours.

A coat is a set of palette changes on top of the species' own palette, plus up to two markings (tiger bands,
patches, a saddle, rosettes, dark points, a head-to-tail fade). Markings are worked out in the dragon's own 3D
space, so a band or a patch runs on from one body part to the next the way it would on a real animal.

Coat 0 is the classic one, 1 to 3 are natural variants and 4 is the rare one. The order matters: it is also the
order of dominance in dev.skyborne.entity.Coat, so keep the two in step.
"""
import math


def _hash(x, y, z, s):
    n = (x * 374761393 + y * 668265263 + z * 2147483647 + s * 974634777) & 0xFFFFFFFF
    n = ((n ^ (n >> 13)) * 1274126177) & 0xFFFFFFFF
    return ((n ^ (n >> 16)) & 0xFFFF) / 65535.0


def noise3(x, y, z, seed=0):
    """Smooth value noise, 0..1."""
    xi, yi, zi = math.floor(x), math.floor(y), math.floor(z)
    fx, fy, fz = x - xi, y - yi, z - zi
    sx, sy, sz = (t * t * (3 - 2 * t) for t in (fx, fy, fz))
    v = 0.0
    for dx, wx in ((0, 1 - sx), (1, sx)):
        for dy, wy in ((0, 1 - sy), (1, sy)):
            for dz, wz in ((0, 1 - sz), (1, sz)):
                v += wx * wy * wz * _hash(xi + dx, yi + dy, zi + dz, seed)
    return v


def cell(x, y, z, seed=0):
    """Distance to the nearest scattered point (for rosettes)."""
    xi, yi, zi = math.floor(x), math.floor(y), math.floor(z)
    best = 9.0
    for dx in (-1, 0, 1):
        for dy in (-1, 0, 1):
            for dz in (-1, 0, 1):
                a, b, c = xi + dx, yi + dy, zi + dz
                px, py, pz = a + _hash(a, b, c, seed), b + _hash(a, b, c, seed + 1), c + _hash(a, b, c, seed + 2)
                best = min(best, math.dist((x, y, z), (px, py, pz)))
    return best


def cube_pos(c, f, fx, fy):
    """Where a pixel sits on the dragon, in model pixels (x sideways, y up, z toward the tail)."""
    x0, y0, z0 = c.origin
    w, h, d = c.size
    if f in ("east", "west"):
        return (x0 + w if f == "east" else x0, y0 + h * (1 - fy), z0 + d * fx)
    if f in ("up", "down"):
        return (x0 + w * fx, y0 + h if f == "up" else y0, z0 + d * fy)
    return (x0 + w * fx, y0 + h * (1 - fy), z0 if f == "north" else z0 + d)


# Each marking returns 0..1: how much of the marking colour shows at this point.
def tiger(p, f, k=1.0):
    x, y, z = p
    wob = noise3(x * 0.22, y * 0.22, z * 0.22, 3) * 3.4
    band = math.sin((z + wob + abs(x) * 0.35) * 0.95)
    reach = 1.0 if f == "up" else max(0.0, 1.0 - max(0.0, 9.0 - y) * 0.16)
    return 1.0 if band > 1.12 - 0.78 * reach * k else 0.0


def pied(p, f, k=1.0):
    n = noise3(p[0] * 0.17 + 7, p[1] * 0.17, p[2] * 0.17, 11) * 0.75 + noise3(p[0] * 0.45, p[1] * 0.45, p[2] * 0.45, 12) * 0.25
    return 1.0 if n > 1.02 - 0.5 * k else 0.0


def saddle(p, f, k=1.0):
    x, y, z = p
    edge = noise3(x * 0.4, y * 0.4, z * 0.4, 5) * 3
    return 1.0 if (f == "up" or y + edge > 12.5) and f != "down" else 0.0


def rosette(p, f, k=1.0):
    if f == "down":
        return 0.0
    d = cell(p[0] * 0.3, p[1] * 0.3, p[2] * 0.3, 21)
    return 1.0 if 0.24 < d < 0.44 * k + 0.02 else 0.35 if d <= 0.24 else 0.0


def points(p, f, k=1.0):
    """Darker (or paler) toward the nose, the tail and the feet, like a Siamese cat."""
    x, y, z = p
    t = max((-z - 9) / 7.0, (z - 11) / 9.0, (4.5 - y) / 3.5)
    return max(0.0, min(1.0, t + noise3(x * 0.5, y * 0.5, z * 0.5, 31) * 0.5 - 0.25)) * k


def fade(p, f, k=1.0):
    """The colour turns from head to tail."""
    t = (p[2] + 16) / 40.0 + noise3(p[0] * 0.3, p[1] * 0.3, p[2] * 0.3, 41) * 0.25 - 0.12
    return max(0.0, min(1.0, t)) * k


def dapple(p, f, k=1.0):
    n = noise3(p[0] * 0.55, p[1] * 0.55, p[2] * 0.55, 51)
    return max(0.0, min(1.0, (n - 0.5) * 5)) * k


# coat id -> palette changes; "marks" is a list of (marking, colour, strength[, glow colour])
COATS = {
    "nightglide": [
        ("midnight", {}),
        ("ashwing", dict(hide=(92, 82, 76), dark=(48, 42, 40), under=(120, 106, 94), belly=(176, 158, 136), plate=(66, 58, 54),
                         horn=(56, 48, 44), horn_tip=(150, 130, 108), spine=(130, 66, 30), spine_tip=(255, 170, 90),
                         spine_glow=(255, 150, 60), membrane=(70, 56, 50), membrane_edge=(150, 104, 70), wingbone=(44, 38, 36),
                         eye=(255, 180, 60), fin=(92, 70, 58), fin_edge=(200, 130, 80), fin_glow=(255, 150, 60),
                         glow=(255, 150, 60), marks=[(tiger, (40, 34, 32), 1.0)])),
        ("duskrose", dict(hide=(96, 48, 78), dark=(48, 22, 46), under=(140, 74, 98), belly=(226, 172, 164), plate=(64, 30, 58),
                          horn=(120, 80, 100), horn_tip=(255, 214, 206), spine=(150, 60, 110), spine_tip=(255, 170, 210),
                          spine_glow=(255, 120, 190), membrane=(82, 34, 70), membrane_edge=(214, 110, 130), wingbone=(44, 20, 42),
                          eye=(255, 214, 120), fin=(120, 52, 94), fin_edge=(250, 150, 170), fin_glow=(255, 130, 190),
                          glow=(255, 120, 190), marks=[(points, (40, 18, 40), 0.9)])),
        ("mosslight", dict(hide=(40, 62, 46), dark=(18, 32, 26), under=(64, 90, 60), belly=(150, 164, 112), plate=(28, 46, 36),
                           horn=(96, 84, 60), horn_tip=(210, 200, 150), spine=(70, 120, 50), spine_tip=(200, 255, 120),
                           spine_glow=(170, 255, 90), membrane=(34, 56, 44), membrane_edge=(110, 150, 70), wingbone=(20, 34, 26),
                           eye=(240, 230, 110), fin=(48, 84, 52), fin_edge=(150, 200, 90), fin_glow=(170, 255, 90),
                           glow=(170, 255, 90), marks=[(rosette, (20, 32, 24), 1.0)])),
        ("moonpale", dict(hide=(222, 226, 236), dark=(168, 176, 200), under=(236, 238, 246), belly=(250, 248, 244), plate=(196, 202, 220),
                          horn=(110, 116, 142), horn_tip=(60, 62, 86), spine=(150, 180, 230), spine_tip=(255, 255, 255),
                          spine_glow=(200, 226, 255), membrane=(196, 204, 226), membrane_edge=(240, 240, 252), wingbone=(150, 158, 186),
                          eye=(120, 170, 255), fin=(210, 218, 240), fin_edge=(255, 255, 255), fin_glow=(200, 226, 255), claw=(70, 74, 96),
                          glow=(200, 226, 255), mouth=(200, 130, 150), marks=[(points, (120, 130, 168), 0.7)])),
    ],
    "cinderhorn": [
        ("basalt", {}),
        ("ochre", dict(hide=(176, 124, 70), dark=(112, 72, 42), under=(200, 150, 92), belly=(230, 190, 130), plate=(150, 100, 58),
                       horn=(70, 52, 42), horn_tip=(30, 24, 22), membrane=(150, 92, 52), membrane_edge=(226, 150, 74),
                       wingbone=(104, 66, 40), eye=(255, 230, 120), lava=(255, 170, 50), glow=(255, 170, 50),
                       marks=[(tiger, (106, 60, 38), 1.0)])),
        ("rust", dict(hide=(146, 60, 42), dark=(86, 32, 26), under=(172, 84, 58), belly=(224, 160, 120), plate=(112, 46, 36),
                      horn=(236, 222, 196), horn_tip=(120, 60, 44), membrane=(120, 44, 34), membrane_edge=(214, 100, 60),
                      wingbone=(80, 30, 26), eye=(255, 220, 90), lava=(255, 200, 70), glow=(255, 200, 70),
                      marks=[(pied, (226, 206, 180), 1.0)])),
        ("slate", dict(hide=(86, 104, 112), dark=(48, 62, 72), under=(110, 128, 132), belly=(178, 186, 176), plate=(66, 82, 92),
                       horn=(196, 184, 150), horn_tip=(80, 74, 62), membrane=(70, 88, 98), membrane_edge=(150, 160, 140),
                       wingbone=(44, 56, 66), eye=(200, 255, 120), lava=(190, 240, 80), glow=(190, 240, 80),
                       marks=[(saddle, (58, 86, 62), 1.0)])),
        ("soulfire", dict(hide=(50, 48, 58), dark=(24, 23, 30), under=(66, 66, 78), belly=(104, 116, 128), plate=(36, 35, 44),
                          horn=(206, 214, 214), horn_tip=(90, 200, 210), membrane=(38, 48, 60), membrane_edge=(60, 170, 190),
                          wingbone=(26, 26, 34), eye=(120, 250, 255), lava=(70, 230, 245), glow=(70, 230, 245), mouth=(60, 200, 220),
                          marks=[(points, (214, 208, 196), 0.85)])),
    ],
    "tidewyrm": [
        ("lagoon", {}),
        ("coral", dict(hide=(232, 120, 100), dark=(178, 70, 74), under=(246, 160, 128), belly=(255, 236, 214), membrane=(240, 140, 116),
                       membrane_edge=(255, 214, 180), wingbone=(170, 72, 74), fin=(255, 170, 120), fin_edge=(255, 236, 190),
                       fin_glow=(255, 236, 150), eye=(90, 220, 220), glow=(255, 240, 160), horn=(255, 240, 220), claw=(120, 50, 60),
                       marks=[(tiger, (255, 240, 224), 0.95)])),
        ("kelp", dict(hide=(96, 104, 46), dark=(54, 62, 28), under=(130, 136, 62), belly=(222, 206, 140), membrane=(120, 118, 48),
                      membrane_edge=(206, 180, 84), wingbone=(58, 62, 28), fin=(150, 130, 50), fin_edge=(232, 200, 100),
                      fin_glow=(255, 220, 90), eye=(255, 150, 70), glow=(255, 226, 100), horn=(216, 200, 150), claw=(56, 50, 30),
                      marks=[(rosette, (52, 46, 24), 1.05)])),
        ("abyss", dict(hide=(30, 28, 60), dark=(13, 12, 32), under=(46, 40, 86), belly=(92, 74, 140), membrane=(36, 30, 74),
                       membrane_edge=(110, 70, 170), wingbone=(16, 14, 38), fin=(60, 40, 110), fin_edge=(190, 110, 240),
                       fin_glow=(220, 120, 255), eye=(255, 110, 180), glow=(214, 120, 255), horn=(150, 130, 200), claw=(120, 110, 160),
                       marks=[(fade, (10, 34, 60), 0.9)])),
        ("pearl", dict(hide=(236, 230, 232), dark=(196, 184, 204), under=(246, 238, 236), belly=(255, 250, 244), membrane=(232, 214, 226),
                       membrane_edge=(190, 226, 236), wingbone=(200, 180, 200), fin=(214, 226, 240), fin_edge=(255, 214, 220),
                       fin_glow=(255, 206, 160), eye=(236, 120, 130), glow=(255, 206, 160), horn=(255, 224, 180), claw=(190, 160, 150),
                       marks=[(dapple, (200, 214, 240), 0.55), (saddle, (244, 214, 222), 0.6)])),
    ],
    "rimeback": [
        ("snowfall", {}),
        ("stormcloud", dict(hide=(96, 108, 128), dark=(52, 60, 78), under=(126, 138, 156), belly=(206, 212, 222), membrane=(82, 94, 116),
                            membrane_edge=(214, 222, 234), wingbone=(50, 58, 76), horn=(60, 56, 58), horn_tip=(170, 190, 210),
                            claw=(40, 44, 56), marks=[(tiger, (56, 64, 84), 0.9)])),
        ("fawn", dict(hide=(178, 140, 100), dark=(118, 86, 60), under=(206, 172, 130), belly=(246, 234, 210), membrane=(166, 126, 90),
                      membrane_edge=(248, 236, 214), wingbone=(110, 80, 58), horn=(92, 66, 48), horn_tip=(220, 200, 170),
                      eye=(255, 210, 110), claw=(70, 52, 42), marks=[(rosette, (250, 240, 220), 0.95)])),
        ("glacier", dict(hide=(74, 132, 190), dark=(36, 76, 134), under=(116, 172, 216), belly=(222, 240, 250), membrane=(66, 124, 188),
                         membrane_edge=(206, 236, 252), wingbone=(38, 78, 134), horn=(226, 236, 244), horn_tip=(120, 190, 240),
                         claw=(30, 50, 84), marks=[(pied, (232, 244, 252), 0.95)])),
        ("aurora", dict(hide=(38, 44, 78), dark=(20, 22, 46), under=(52, 66, 104), belly=(120, 150, 176), membrane=(28, 70, 92),
                        membrane_edge=(120, 255, 190), wingbone=(22, 26, 52), horn=(200, 214, 230), horn_tip=(150, 255, 210),
                        crystal=(130, 255, 200), crystal_glow=(110, 255, 190), eye=(190, 150, 255), glow=(110, 255, 190), claw=(150, 160, 190),
                        marks=[(fade, (92, 50, 138), 0.95)])),
    ],
    "twinstorm": [
        ("thunderhead", {}),
        ("verdigris", dict(hide=(82, 142, 126), dark=(44, 86, 80), under=(110, 170, 150), belly=(226, 190, 150), membrane=(150, 92, 62),
                           membrane_edge=(226, 150, 100), wingbone=(110, 64, 46), horn=(150, 90, 60), horn_tip=(255, 200, 140),
                           spine=(196, 116, 70), spine_tip=(255, 214, 150), marks=[(pied, (178, 106, 72), 1.0)])),
        ("dustdevil", dict(hide=(200, 164, 112), dark=(136, 100, 66), under=(220, 190, 140), belly=(246, 230, 196), membrane=(170, 126, 82),
                           membrane_edge=(236, 200, 140), wingbone=(116, 84, 58), horn=(80, 58, 46), horn_tip=(210, 170, 120),
                           spine=(170, 80, 44), spine_tip=(255, 170, 90), spine_glow=(255, 150, 60), crystal=(255, 180, 100),
                           crystal_glow=(255, 150, 60), eye=(255, 140, 60), glow=(255, 150, 60), marks=[(tiger, (126, 82, 54), 0.95)])),
        ("nightstorm", dict(hide=(34, 30, 44), dark=(16, 14, 24), under=(52, 44, 70), belly=(96, 78, 120), membrane=(30, 26, 44),
                            membrane_edge=(110, 60, 170), wingbone=(16, 14, 24), horn=(150, 140, 170), horn_tip=(230, 190, 255),
                            spine=(120, 60, 200), spine_tip=(230, 190, 255), spine_glow=(190, 110, 255), crystal=(200, 140, 255),
                            crystal_glow=(190, 110, 255), eye=(210, 130, 255), eye2=(120, 230, 255), glow=(190, 110, 255),
                            marks=[(dapple, (62, 50, 88), 0.8)])),
        ("sunstorm", dict(hide=(246, 236, 214), dark=(214, 186, 134), under=(250, 244, 228), belly=(255, 252, 244), membrane=(238, 206, 140),
                          membrane_edge=(255, 244, 206), wingbone=(200, 156, 90), horn=(200, 150, 70), horn_tip=(255, 236, 170),
                          spine=(240, 180, 70), spine_tip=(255, 250, 220), spine_glow=(255, 226, 120), crystal=(255, 236, 160),
                          crystal_glow=(255, 226, 120), eye=(90, 190, 255), eye2=(255, 170, 60), glow=(255, 214, 90), claw=(170, 120, 60),
                          marks=[(saddle, (228, 178, 92), 0.9)])),
    ],
    "thornquill": [
        ("meadow", {}),
        ("autumn", dict(hide=(204, 112, 48), dark=(136, 64, 30), under=(224, 146, 72), belly=(250, 226, 180), plate=(170, 86, 40),
                        membrane=(214, 130, 54), membrane_edge=(250, 200, 100), wingbone=(120, 58, 30), eye=(120, 220, 130),
                        quill=(250, 236, 206), quill_band=(110, 50, 30), quill_tip=(60, 34, 28), marks=[(tiger, (112, 48, 28), 0.85)])),
        ("berry", dict(hide=(132, 74, 156), dark=(80, 40, 104), under=(168, 104, 186), belly=(248, 214, 232), plate=(108, 58, 134),
                       membrane=(160, 88, 176), membrane_edge=(246, 170, 210), wingbone=(76, 38, 100), eye=(255, 220, 90),
                       quill=(250, 226, 240), quill_band=(96, 44, 116), quill_tip=(236, 80, 130), marks=[(dapple, (240, 150, 200), 0.75)])),
        ("cactus", dict(hide=(214, 188, 130), dark=(160, 130, 84), under=(230, 208, 156), belly=(252, 242, 212), plate=(186, 158, 104),
                        membrane=(112, 160, 100), membrane_edge=(180, 214, 140), wingbone=(86, 122, 78), eye=(255, 120, 90),
                        quill=(120, 168, 104), quill_band=(80, 120, 74), quill_tip=(250, 240, 200), marks=[(pied, (118, 164, 104), 1.0)])),
        ("blossom", dict(hide=(252, 236, 238), dark=(236, 186, 200), under=(255, 246, 246), belly=(255, 252, 246), plate=(246, 206, 216),
                         membrane=(255, 200, 214), membrane_edge=(255, 240, 244), wingbone=(214, 150, 170), eye=(255, 130, 160),
                         quill=(255, 244, 236), quill_band=(244, 160, 186), quill_tip=(222, 84, 128), glow=(255, 170, 200), mouth=(220, 110, 140),
                         marks=[(rosette, (246, 164, 190), 0.95)])),
    ],
    "duneskate": [
        ("dune", {}),
        ("redrock", dict(hide=(190, 96, 62), dark=(128, 54, 40), under=(212, 126, 84), belly=(246, 216, 180), plate=(150, 68, 48),
                         membrane=(184, 90, 58), membrane_edge=(240, 170, 110), wingbone=(120, 54, 40), fin=(160, 70, 46), fin_edge=(244, 160, 96),
                         eye=(255, 220, 110), glow=(255, 214, 90), marks=[(tiger, (104, 44, 36), 0.9)])),
        ("saltpan", dict(hide=(226, 224, 214), dark=(170, 170, 164), under=(236, 236, 228), belly=(252, 252, 246), plate=(190, 190, 184),
                         membrane=(210, 210, 202), membrane_edge=(246, 246, 240), wingbone=(150, 150, 148), fin=(180, 190, 196), fin_edge=(230, 240, 246),
                         horn=(90, 96, 104), eye=(236, 90, 90), glow=(120, 200, 255), marks=[(dapple, (140, 146, 150), 0.6)])),
        ("oasis", dict(hide=(74, 130, 112), dark=(40, 84, 78), under=(104, 158, 134), belly=(232, 222, 180), plate=(54, 102, 92),
                       membrane=(70, 128, 112), membrane_edge=(170, 214, 160), wingbone=(40, 80, 74), fin=(60, 120, 104), fin_edge=(190, 230, 160),
                       eye=(255, 190, 80), glow=(255, 206, 90), marks=[(pied, (222, 196, 140), 0.95)])),
        ("mirage", dict(hide=(112, 84, 150), dark=(66, 46, 104), under=(150, 108, 172), belly=(252, 212, 190), plate=(84, 60, 126),
                        membrane=(130, 80, 150), membrane_edge=(255, 168, 120), wingbone=(66, 46, 104), fin=(190, 90, 140), fin_edge=(255, 190, 130),
                        horn=(250, 220, 200), horn_tip=(255, 150, 120), eye=(120, 255, 240), glow=(120, 255, 240), marks=[(fade, (240, 130, 110), 0.8)])),
    ],
    "mirehood": [
        ("bog", {}),
        ("peat", dict(hide=(84, 62, 48), dark=(46, 34, 28), under=(108, 82, 62), belly=(196, 168, 130), plate=(62, 46, 38), membrane=(88, 62, 46),
                      membrane_edge=(176, 128, 84), wingbone=(48, 36, 30), fin=(90, 66, 48), fin_edge=(190, 140, 90), hood=(60, 74, 60), hood_edge=(180, 200, 120),
                      moss=(120, 130, 60), cap=(230, 170, 90), eye=(160, 230, 110), glow=(255, 190, 90), marks=[(tiger, (40, 30, 26), 0.85)])),
        ("lily", dict(hide=(92, 146, 108), dark=(46, 92, 72), under=(124, 172, 126), belly=(244, 226, 214), plate=(64, 116, 88), membrane=(86, 146, 104),
                      membrane_edge=(180, 216, 140), wingbone=(46, 90, 68), fin=(96, 156, 110), fin_edge=(244, 180, 196), hood=(226, 130, 160), hood_edge=(255, 226, 226),
                      moss=(140, 190, 90), cap=(244, 160, 186), eye=(255, 170, 190), glow=(255, 190, 220), marks=[(rosette, (54, 100, 80), 0.95)])),
        ("blackwater", dict(hide=(46, 56, 66), dark=(22, 28, 36), under=(62, 76, 86), belly=(130, 146, 146), plate=(32, 40, 50), membrane=(40, 50, 62),
                            membrane_edge=(90, 130, 136), wingbone=(24, 30, 40), fin=(44, 60, 72), fin_edge=(100, 170, 170), hood=(28, 60, 80), hood_edge=(110, 220, 210),
                            moss=(60, 100, 80), cap=(90, 200, 200), reed=(80, 100, 90), eye=(110, 240, 230), glow=(100, 240, 230), marks=[(dapple, (70, 90, 100), 0.7)])),
        ("wisp", dict(hide=(196, 206, 190), dark=(138, 152, 146), under=(214, 220, 202), belly=(246, 246, 232), plate=(160, 172, 164), membrane=(180, 196, 184),
                      membrane_edge=(236, 244, 216), wingbone=(130, 146, 140), fin=(170, 190, 180), fin_edge=(230, 250, 220), hood=(96, 90, 150), hood_edge=(200, 190, 255),
                      moss=(170, 200, 140), cap=(160, 130, 220), reed=(190, 196, 160), eye=(190, 150, 255), glow=(190, 160, 255), marks=[(points, (92, 100, 116), 0.8)])),
    ],
    "lumenmoth": [
        ("luna", {}),
        ("rosy", dict(hide=(255, 226, 170), dark=(214, 160, 110), under=(255, 236, 190), belly=(255, 246, 220), membrane=(246, 160, 180), membrane_edge=(255, 226, 150),
                      wingbone=(190, 90, 120), fur=(255, 240, 190), fur_tip=(250, 200, 130), band=(236, 100, 140), spot=(255, 236, 140), spot2=(150, 50, 100),
                      eye=(255, 120, 150), glow=(255, 214, 120))),
        ("bark", dict(hide=(150, 124, 100), dark=(92, 72, 60), under=(176, 150, 122), belly=(222, 204, 176), membrane=(140, 108, 80), membrane_edge=(206, 172, 128),
                      wingbone=(74, 58, 48), fur=(206, 184, 154), fur_tip=(130, 104, 82), band=(84, 58, 46), spot=(240, 150, 70), spot2=(44, 32, 34),
                      eye=(255, 190, 90), glow=(255, 180, 90), marks=[(tiger, (104, 82, 66), 0.6)])),
        ("bluebell", dict(hide=(214, 220, 244), dark=(130, 140, 190), under=(228, 232, 250), belly=(246, 248, 255), membrane=(104, 124, 214), membrane_edge=(186, 214, 255),
                          wingbone=(66, 72, 140), fur=(244, 246, 255), fur_tip=(180, 190, 236), band=(70, 70, 160), spot=(190, 255, 240), spot2=(36, 34, 90),
                          eye=(130, 220, 255), glow=(170, 230, 255))),
        ("midnight_sun", dict(hide=(44, 38, 58), dark=(22, 18, 32), under=(60, 52, 78), belly=(96, 84, 116), membrane=(38, 32, 56), membrane_edge=(110, 60, 90),
                              wingbone=(20, 16, 30), fur=(255, 206, 120), fur_tip=(214, 110, 70), band=(255, 150, 70), spot=(255, 214, 90), spot2=(14, 10, 22),
                              eye=(255, 190, 80), glow=(255, 180, 70))),
    ],
}


def mark(col, marks, c, f, fx, fy, mixer):
    """Lay a coat's markings over a hide colour."""
    if not marks:
        return col
    p = cube_pos(c, f, fx, fy)
    for fn, colour, strength in marks:
        t = fn(p, f, strength if fn not in (points, fade, dapple, saddle) else 1.0)
        if t > 0:
            col = mixer(col, colour, t * (strength if fn in (points, fade, dapple, saddle) else 0.92))
    return col

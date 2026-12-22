"""
Paints everybody: the five people of Haven, three trappers and their captain. 64x64 player skins, inner and outer layer.

    python3 tools/gen_people.py [sheet.png]        (with a path it also saves a sheet of everyone, front, side and back)

Each part of the body is painted as one strip that wraps around it: right side, front, left side, back. So a belt, a collar or
a head of hair is one stroke, and always joins up.
"""
import os, sys
import numpy as np
from PIL import Image

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets", "skyborne", "textures", "entity", "person")
# part: (u, v) of the inner layer, (u, v) of the outer one, width, height, depth
PARTS = {
    "head": ((0, 0), (32, 0), 8, 8, 8), "body": ((16, 16), (16, 32), 8, 12, 4),
    "arm_r": ((40, 16), (40, 32), 4, 12, 4), "arm_l": ((32, 48), (48, 48), 4, 12, 4),
    "leg_r": ((0, 16), (0, 32), 4, 12, 4), "leg_l": ((16, 48), (0, 48), 4, 12, 4),
}
ARMS, LEGS = ("arm_r", "arm_l"), ("leg_r", "leg_l")


class Skin:
    def __init__(self, seed):
        self.px = np.zeros((64, 64, 4), np.float32)
        self.rng = np.random.default_rng(seed)

    def dot(self, part, x, y, c, k=1.0, outer=False):
        """x runs around the part, 0 at the start of the right side; y runs down it. y = -1 is the top face as a whole."""
        (iu, iv), (ou, ov), w, h, d = PARTS[part]
        u, v = (ou, ov) if outer else (iu, iv)
        round_ = 2 * (w + d)
        if 0 <= y < h:
            self.px[v + d + y, u + x % round_] = (*[min(255, max(0, a * k)) for a in c], 255)

    def fill(self, parts, c, rows=(0, 99), cols=None, outer=False, noise=0.06, folds=0.0, fade=0.12):
        """Cloth, skin or leather: a little noise, a little darker toward the bottom and at the sides, folds if it hangs."""
        for part in [parts] if isinstance(parts, str) else parts:
            _, _, w, h, d = PARTS[part]
            round_ = 2 * (w + d)
            for y in range(max(0, rows[0]), min(h, rows[1])):
                for x in range(round_) if cols is None else cols:
                    k = 1 + self.rng.uniform(-noise, noise) - fade * (y / h)
                    if x % round_ < d or w + d <= x % round_ < w + 2 * d:
                        k -= 0.07
                    if folds:
                        k += folds * np.sin(x * 1.9 + part.__len__())
                    self.dot(part, x, y, c, k, outer)

    def cap(self, parts, c, bottom=False, outer=False, noise=0.06):
        for part in [parts] if isinstance(parts, str) else parts:
            (iu, iv), (ou, ov), w, h, d = PARTS[part]
            u, v = (ou, ov) if outer else (iu, iv)
            for y in range(d):
                for x in range(w):
                    k = 1.05 + self.rng.uniform(-noise, noise)
                    self.px[v + y, u + d + (w if bottom else 0) + x] = (*[min(255, a * k) for a in c], 255)

    def erase(self, part, xs, ys, outer=True):
        (iu, iv), (ou, ov), w, h, d = PARTS[part]
        u, v = (ou, ov) if outer else (iu, iv)
        for y in ys:
            for x in xs:
                self.px[v + d + y, u + x % (2 * (w + d))] = 0

    # ------------------------------------------------------------ people
    def skin(self, c):
        self.tone_ = c
        self.fill("head", c, noise=0.02, fade=0.05)
        self.cap("head", c)
        self.cap("head", c, bottom=True)
        self.fill(ARMS, c, noise=0.03)
        for a in ARMS:
            self.cap(a, c)
            self.cap(a, c, bottom=True)

    def face(self, iris, brow, mouth=0.78, y=4, white=(238, 236, 228), blush=0, wide=False):
        """Eyes on row y. The front of the head is columns 8 to 15."""
        c = self.tone_
        for x in (9, 14):
            self.dot("head", x, y, white)
        for x in (10, 13):
            self.dot("head", x, y, iris)
        for x in ((9, 10, 13, 14) if not wide else (9, 14)):
            self.dot("head", x, y - 1, brow)
        for x in (11, 12):
            self.dot("head", x, y + 1, c, 0.88)
        for x in (11, 12) if not wide else (10, 11, 12, 13):
            self.dot("head", x, y + 2, c, mouth)
        if blush:
            for x in (9, 14):
                self.dot("head", x, y + 1, (c[0] * (1 + blush), c[1] * (1 - blush * 0.6), c[2] * (1 - blush * 0.5)))

    def hair(self, c, fringe, back=8, sides=5, outer=False, noise=0.1):
        """fringe: how far down the front it comes, one number for each of the eight columns."""
        self.cap("head", c, outer=outer, noise=noise)
        for x in range(32):
            down = fringe[x - 8] if 8 <= x < 16 else sides if (x < 8 or 16 <= x < 24) else back
            if x in (7, 16) and not outer:
                down = max(1, down - 2)
            for y in range(min(8, down)):
                self.dot("head", x, y, c, 1 + self.rng.uniform(-noise, noise) - 0.04 * y + 0.06 * np.sin(x * 2.3), outer)

    def beard(self, c, top, outer=True, noise=0.12, long=0):
        """top: the row where it starts, for each of the eight front columns (8 = none there)."""
        for x in range(4, 20):
            t = top[x - 8] if 8 <= x < 16 else 5
            for y in range(t, 8):
                self.dot("head", x, y, c, 1 + self.rng.uniform(-noise, noise), outer)
        for y in range(long):  # and over the collar
            for x in range(5 + y // 2, 11 - y // 2):
                self.dot("body", x, y, c, 1 + self.rng.uniform(-noise, noise) - 0.04 * y, True)

    def boots(self, c, top=8, cuff=None):
        self.fill(LEGS, c, (top, 12))
        self.cap(LEGS, tuple(v * 0.7 for v in c), bottom=True)
        self.fill(LEGS, tuple(v * 0.6 for v in c), (11, 12), noise=0.03)
        if cuff:
            self.fill(LEGS, cuff, (top, top + 1), outer=True)

    def belt(self, c, y=9, buckle=None):
        self.fill("body", c, (y, y + 1), noise=0.05, fade=0)
        if buckle:
            for x in (7, 8):
                self.dot("body", x, y, buckle)

    def fur(self, c, rows=(0, 2), part="body", ragged=True):
        self.fill(part, c, rows, outer=True, noise=0.16, fade=0)
        w, d = PARTS[part][2], PARTS[part][4]
        if ragged:
            for x in range(2 * (w + d)):
                if self.rng.random() < 0.55:
                    self.dot(part, x, rows[1], c, 0.88 + self.rng.uniform(-0.1, 0.1), True)

    def strap(self, c, width=2, coil=None):
        """Over the right shoulder, down to the left hip, and up again behind."""
        for y in range(10):
            for w in range(width):
                self.dot("body", 4 + int(y * 0.8) + w, y, c, 0.95 + self.rng.uniform(-0.08, 0.08))
                self.dot("body", 23 - int(y * 0.8) - w, y, c, 0.95 + self.rng.uniform(-0.08, 0.08))
        if coil:  # a coil of rope on the left hip
            for y in range(5, 10):
                for x in range(9, 15):
                    if (y in (5, 9)) and x in (9, 14):
                        continue
                    hole = y == 7 and x in (11, 12)
                    ring = y in (5, 9) or x in (9, 14)
                    self.dot("body", x, y, (52, 42, 36) if hole else coil, 1.0 if hole or not ring else 0.78, True)

    def save(self, name):
        a = np.clip(self.px, 0, 255).astype(np.uint8)
        Image.fromarray(a).save(os.path.join(OUT, name + ".png"), optimize=True)
        return a


def both(colour, k):
    return tuple(v * k for v in colour)


# ==================================================================== Haven
def maren():
    s = Skin(11)
    s.skin((214, 168, 138))
    s.face((70, 110, 120), (150, 148, 150), mouth=0.72)
    for x in (9, 14):
        s.dot("head", x, 5, s.tone_, 0.88)  # she has laughed a lot
    silver, teal, dark, gold = (190, 190, 196), (38, 92, 98), (26, 58, 66), (226, 178, 78)
    s.hair(silver, [2, 1, 1, 0, 0, 1, 2, 3], back=8, sides=6)
    s.fill("body", teal, folds=0.04)
    s.cap("body", teal)
    s.fill(ARMS, teal, (0, 10), folds=0.03)
    s.cap(ARMS, teal)
    s.fill(ARMS, gold, (9, 10), noise=0.05)
    s.fill(LEGS, (74, 58, 52))
    s.cap(LEGS, (74, 58, 52))
    s.fill("body", dark, (10, 12))
    for y in range(12):  # a line of gold down the front of the coat
        s.dot("body", 8, y, gold if y % 3 else both(gold, 0.75))
    s.belt((92, 58, 40), 8, gold)
    s.fill(LEGS, teal, (0, 7), outer=True, folds=0.05)  # and the coat goes on below the belt
    s.erase("leg_r", (7,), range(0, 7))
    s.erase("leg_l", (4,), range(0, 7))
    s.fill(LEGS, gold, (6, 7), cols=[*range(0, 4), *range(8, 16)], outer=True, noise=0.05)
    s.fur((222, 212, 196), (0, 2))
    for y in range(0, 9):  # a long braid down her back, wound with copper
        for x in (19, 20):
            s.dot("body", x, y, (196, 112, 70) if y in (3, 7) else silver, 0.9 + 0.12 * ((x + y) % 2), True)
    s.boots((66, 44, 34), 8)
    return s.save("folk_maren")


def tobb():
    s = Skin(12)
    s.skin((206, 150, 116))
    s.face((86, 62, 40), (120, 62, 34), mouth=0.8)
    ginger, shirt, hide, hide_d = (168, 84, 42), (196, 186, 164), (132, 84, 50), (92, 56, 34)
    s.hair(ginger, [1, 0, 0, 0, 0, 0, 0, 1], back=5, sides=4)
    s.beard(ginger, [5, 6, 5, 6, 6, 5, 6, 5], long=4)
    s.fill("head", (156, 44, 40), (0, 2), outer=True)  # a cloth tied round his head
    s.cap("head", (156, 44, 40), outer=True)
    for y in (2, 3):
        s.dot("head", 27 + y % 2, y, (138, 36, 34), outer=True)
    s.fill("body", shirt, folds=0.03)
    s.cap("body", shirt)
    s.fill(ARMS, shirt, (0, 5), folds=0.04)  # sleeves rolled up
    s.cap(ARMS, shirt)
    s.fill(ARMS, both(shirt, 1.06), (4, 6), outer=True)
    for a in ARMS:
        for x in range(16):
            if s.rng.random() < 0.4:
                s.dot(a, x, 10 + s.rng.integers(0, 2), s.tone_, 0.62)  # and he has been at the forge
    s.fill(LEGS, (74, 72, 70), folds=0.03)
    s.cap(LEGS, (74, 72, 70))
    s.fill("body", hide, (2, 12), cols=range(4, 12), outer=True)  # the apron
    s.fill(LEGS, hide, (0, 7), cols=range(4, 8), outer=True)
    for x in (4, 11):
        for y in range(0, 3):
            s.dot("body", x, y, hide_d, outer=True)
    for x in range(5, 11):
        s.dot("body", x, 8, hide_d, outer=True)
    for x, y, c in [(6, 7, (190, 190, 196)), (6, 6, (190, 190, 196)), (9, 7, (150, 104, 60)), (9, 6, (210, 170, 90))]:
        s.dot("body", x, y, c, outer=True)  # tools in the pocket
    s.fill("body", hide_d, (9, 10), cols=[*range(0, 4), *range(12, 24)])
    s.boots((56, 40, 32), 8, (92, 62, 42))
    return s.save("folk_tobb")


def isla():
    s = Skin(13)
    s.skin((152, 102, 72))
    s.face((60, 40, 26), (40, 28, 26), mouth=0.75, blush=0.06)
    hair, coat, cream, blue, brass = (42, 30, 30), (112, 120, 88), (226, 214, 186), (62, 120, 176), (206, 160, 74)
    s.hair(hair, [4, 2, 1, 1, 2, 1, 2, 4], back=7, sides=6)
    for x in range(8, 16):  # goggles pushed up, and the strap goes all the way round
        s.dot("head", x, 1, brass if x in (9, 10, 13, 14) else (70, 46, 32), outer=True)
        if x in (9, 10, 13, 14):
            s.dot("head", x, 2, (140, 206, 226) if x in (9, 13) else (90, 150, 180), outer=True)
            s.dot("head", x, 0, both(brass, 0.8), outer=True)
    for x in [*range(0, 8), *range(16, 32)]:
        s.dot("head", x, 1, (70, 46, 32), outer=True)
    s.fill("body", coat, folds=0.03)
    s.cap("body", coat)
    s.fill("body", cream, (0, 9), cols=range(7, 9))
    s.fill(ARMS, coat, (0, 10), folds=0.03)
    s.cap(ARMS, coat)
    s.fill(ARMS, (96, 66, 44), (9, 12))  # gloves
    s.cap(ARMS, (96, 66, 44), bottom=True)
    s.fill(LEGS, (92, 80, 66))
    s.cap(LEGS, (92, 80, 66))
    s.strap((86, 54, 36), 1)
    for y in range(7, 12):  # the spyglass at her side
        s.dot("body", 13, y, brass if y in (7, 9, 11) else (104, 66, 40), outer=True)
        s.dot("body", 14, y, both(brass, 0.75) if y in (7, 9, 11) else (80, 50, 32), outer=True)
    s.belt((70, 46, 32), 9, brass)
    s.fill("body", blue, (0, 2), outer=True, folds=0.08, fade=0)  # a long blue scarf, blowing about behind her
    for y in range(2, 10):
        for x in (20, 21):
            s.dot("body", x + (y // 4) % 2, y, blue, 0.92 + 0.1 * (y % 2), True)
    s.boots((76, 50, 36), 6, cream)
    return s.save("folk_isla")


def oren():
    s = Skin(14)
    s.skin((196, 142, 110))
    s.face((72, 112, 150), (212, 208, 200), mouth=0.8)
    wool, oil, navy, white = (206, 200, 190), (222, 168, 48), (46, 62, 92), (222, 218, 206)
    s.hair(wool, [0] * 8, back=6, sides=5)
    s.beard(wool, [5, 5, 6, 7, 7, 6, 5, 5], outer=False)
    s.fill("head", navy, (0, 3), outer=True, noise=0.1)  # a knitted cap with a turned-up edge
    s.cap("head", navy, outer=True, noise=0.12)
    s.fill("head", both(navy, 1.35), (2, 3), outer=True, noise=0.12)
    for y in range(12):  # striped jersey
        s.fill("body", white if y % 3 else navy, (y, y + 1), noise=0.05)
        s.fill(ARMS, white if y % 3 else navy, (y, min(10, y + 1)), noise=0.05)
    s.cap("body", white)
    s.cap(ARMS, white)
    s.fill(LEGS, oil, folds=0.03)
    s.cap(LEGS, oil)
    s.fill("body", oil, (4, 12), outer=False, folds=0.02)  # oilskin dungarees
    for y in range(0, 4):
        for x in (5, 10, 17, 22):
            s.dot("body", x, y, both(oil, 0.85))
    for x in (5, 10):
        s.dot("body", x, 4, (120, 124, 130))
    s.dot("body", 8, 7, both(oil, 0.7))
    s.dot("body", 7, 7, both(oil, 0.7))
    s.boots((52, 60, 58), 6, (78, 88, 84))
    return s.save("folk_oren")


def pip():
    s = Skin(15)
    s.skin((236, 190, 158))
    s.face((66, 130, 80), (168, 84, 40), mouth=0.6, blush=0.09, wide=True)
    for x in (10, 13):
        s.dot("head", x, 5, s.tone_, 0.88)  # freckles
    red, green, green_d, belly, bone = (190, 96, 44), (86, 148, 82), (56, 104, 62), (206, 214, 150), (240, 230, 200)
    s.hair(red, [2, 3, 2, 1, 2, 1, 3, 2], back=6, sides=5)
    # a dragon hood somebody sewed for them. It has eyes, and horns, and a row of spikes down the back
    s.cap("head", green, outer=True, noise=0.1)
    s.fill("head", green, (0, 8), cols=[*range(0, 7), *range(17, 32)], outer=True, noise=0.09)
    s.fill("head", green, (0, 2), cols=range(7, 17), outer=True, noise=0.09)
    for x in (8, 15):
        s.dot("head", x, 2, green_d, outer=True)
    for x in (9, 14):
        s.dot("head", x, 0, (250, 240, 200), outer=True)
        s.dot("head", x, 1, (30, 30, 30), outer=True)
    for x in range(10, 14):
        if x % 2:
            s.dot("head", x, 2, bone, outer=True)  # little felt teeth
    for x in (4, 19):
        s.dot("head", x, 0, bone, outer=True)
        s.dot("head", x, 1, both(bone, 0.85), outer=True)
    for y in range(0, 8, 2):
        for x in (27, 28):
            s.dot("head", x, y, (232, 150, 70), outer=True)
    s.fill("body", green, folds=0.03)
    s.cap("body", green)
    s.fill("body", belly, (0, 9), cols=range(6, 10))
    for y in range(1, 9, 2):
        s.fill("body", both(belly, 0.86), (y, y + 1), cols=range(6, 10))
    for y in range(0, 11, 2):
        for x in (19, 20):
            s.dot("body", x, y, (232, 150, 70), outer=True)
    s.fill(ARMS, green, (0, 9), folds=0.03)
    s.cap(ARMS, green)
    s.fill(ARMS, green_d, (8, 9))
    s.belt((120, 80, 48), 9)
    s.fill(LEGS, (112, 88, 66))
    s.cap(LEGS, (112, 88, 66))
    for x, y in [(4, 4), (5, 4), (4, 5), (5, 5)]:
        s.dot("leg_r", x, y, (176, 74, 60))  # a patch on one knee
    s.boots((96, 66, 46), 9)
    return s.save("folk_pip")


# ==================================================================== trappers
ROPE = (186, 154, 98)


def trapper(n, seed, tone, eye):
    s = Skin(seed)
    s.skin(tone)
    hide, hide_d, fur, red = [(88, 70, 54), (72, 66, 62), (96, 62, 48)][n], (48, 38, 32), [(94, 78, 62), (128, 118, 106), (66, 54, 48)][n], (146, 40, 34)
    s.fill("body", hide, folds=0.02)
    s.cap("body", hide)
    s.fill(ARMS, hide, (0, 9), folds=0.02)
    s.cap(ARMS, hide)
    s.fill(ARMS, hide_d, (6, 10))  # bracers, laced
    for a in ARMS:
        for y in (7, 9):
            for x in range(4, 8):
                s.dot(a, x, y, ROPE, 0.8)
    s.fill(LEGS, (60, 54, 52), folds=0.03)
    s.cap(LEGS, (60, 54, 52))
    s.fur(fur, (0, 3))
    s.fill(ARMS, fur, (0, 2), outer=True, noise=0.15)
    s.cap(ARMS, fur, outer=True, noise=0.15)
    s.strap(ROPE, 2, ROPE)
    s.belt(hide_d, 9, (150, 146, 140))
    s.fill("body", red, (10, 12), noise=0.08, folds=0.04)  # everyone who flies with the captain wears the red
    for y in range(0, 5):
        for x in (4, 5):
            s.dot("leg_l", x, y, red, 0.95 - 0.06 * y, True)
    s.boots((52, 40, 34), 7, fur)
    return s, fur, red


def trappers():
    out = []
    # one keeps the hood up and a scarf over the nose
    s, fur, red = trapper(0, 21, (204, 156, 126), None)
    s.face((60, 60, 66), (60, 44, 34), mouth=0.8)
    hood = (70, 58, 48)
    s.cap("head", hood, outer=True)
    s.fill("head", hood, cols=[*range(0, 8), *range(16, 32)], outer=True, folds=0.03)
    s.fill("head", hood, (0, 2), cols=range(8, 16), outer=True)
    s.fill("head", red, (5, 8), cols=range(8, 16), outer=True, folds=0.06)
    for y in range(2, 8):
        for x in (8, 15):
            s.dot("head", x, y, hood, 0.85, True)
    out.append(s.save("trapper_0"))
    # one has a beard and an iron cap
    s, fur, red = trapper(1, 22, (188, 138, 108), None)
    s.face((84, 92, 70), (54, 36, 26), mouth=0.8)
    s.hair((58, 40, 30), [1] * 8, back=7, sides=5)
    s.beard((58, 40, 30), [5, 5, 6, 5, 5, 6, 5, 5], long=3)
    iron = (134, 138, 144)
    s.cap("head", iron, outer=True)
    s.fill("head", iron, (0, 3), outer=True, noise=0.05)
    s.fill("head", both(iron, 0.66), (2, 3), outer=True, noise=0.05)
    for y in (3, 4):
        for x in (11, 12):
            s.dot("head", x, y, both(iron, 0.85), outer=True)
    out.append(s.save("trapper_1"))
    # one has red paint across the eyes, and braids
    s, fur, red = trapper(2, 23, (150, 104, 78), None)
    for x in range(8, 16):
        s.dot("head", x, 4, red, 1.05)
        if x in (9, 10, 13, 14):
            s.dot("head", x, 5, red, 0.9)
    s.face((214, 180, 90), (36, 26, 24), mouth=0.74)
    for x in (9, 14):
        s.dot("head", x, 5, red, 0.9)
    black = (40, 32, 34)
    s.hair(black, [3, 2, 1, 0, 0, 1, 2, 3], back=8, sides=8)
    for x0 in (4, 10):  # braids, tied off with rope
        for y in range(0, 7):
            for x in (x0, x0 + 1):
                s.dot("body", x, y, ROPE if y == 5 else black, 0.95 + 0.25 * ((x + y) % 2), True)
    out.append(s.save("trapper_2"))
    return out


def captain():
    s = Skin(31)
    s.skin((198, 148, 122))
    s.face((150, 160, 168), (70, 68, 70), mouth=0.68)
    grey, red, red_d, iron, black, bone = (92, 90, 94), (142, 32, 34), (96, 20, 26), (138, 140, 148), (36, 32, 36), (226, 214, 186)
    s.hair(grey, [2, 1, 0, 0, 0, 0, 1, 2], back=8, sides=7)
    s.beard(grey, [5, 5, 6, 6, 6, 6, 5, 5], long=2)
    for y in range(1, 7):  # an old scar straight down through one eye; the eye didn't make it
        s.dot("head", 13, y, (232, 178, 160))
    s.dot("head", 13, 4, (226, 226, 230))
    s.dot("head", 14, 4, (206, 206, 214))
    s.fill("body", black, folds=0.02)
    s.cap("body", red)
    s.fill("body", red, cols=[*range(0, 6), *range(10, 24)], folds=0.05)
    s.fill(ARMS, red, (0, 9), folds=0.04)
    s.cap(ARMS, red)
    s.fill(ARMS, black, (8, 12))
    s.cap(ARMS, black, bottom=True)
    s.fill(LEGS, black)
    s.cap(LEGS, black)
    for y in range(2, 12, 2):  # iron clasps
        s.dot("body", 6, y, iron)
        s.dot("body", 9, y, iron)
    s.belt((60, 42, 34), 8, (200, 160, 80))
    s.fill(LEGS, red, (0, 9), cols=[*range(0, 5), *range(7, 16)], outer=True, folds=0.07)  # the coat is long
    s.fill(LEGS, red_d, (8, 9), cols=[*range(0, 5), *range(7, 16)], outer=True)
    s.fill("arm_r", iron, (0, 4), outer=True, noise=0.05)  # one shoulder is iron, and there are teeth on it
    s.cap("arm_r", iron, outer=True)
    s.fill("arm_r", both(iron, 0.6), (3, 4), outer=True, noise=0.05)
    for x in range(0, 16, 3):
        s.dot("arm_r", x, 4, bone, outer=True)
        s.dot("arm_r", x, 5, bone, 0.85, True)
    s.fur((58, 50, 50), (0, 3))
    for x in range(5, 11):  # and more teeth, on a cord round the neck
        s.dot("body", x, 3 + (x in (7, 8)), bone if x % 2 else (90, 60, 40), outer=True)
    s.boots((44, 34, 32), 7, (80, 70, 66))
    return s.save("trapper_captain")


# ==================================================================== a sheet to look at
def over(a, b):
    k = b[..., 3:] / 255.0
    out = a.copy()
    out[..., :3] = a[..., :3] * (1 - k) + b[..., :3] * k
    out[..., 3] = np.maximum(a[..., 3], b[..., 3])
    return out


def view(skin, side):
    skin = skin.astype(np.float32)
    im = np.zeros((34, 18, 4), np.float32)

    def face(part, x, y):
        (iu, iv), (ou, ov), w, h, d = PARTS[part]
        off, wide = {"front": (d, w), "side": (0, d), "back": (2 * d + w, w)}[side]
        a = over(skin[iv + d:iv + d + h, iu + off:iu + off + wide], skin[ov + d:ov + d + h, ou + off:ou + off + wide])
        im[y:y + h, x:x + wide] = over(im[y:y + h, x:x + wide], a)
    if side == "side":
        for part, x, y in [("head", 5, 1), ("body", 7, 9), ("leg_r", 7, 21), ("arm_r", 7, 9)]:
            face(part, x, y)
    else:
        r, l = ("arm_r", "arm_l") if side == "front" else ("arm_l", "arm_r")
        lr, ll = ("leg_r", "leg_l") if side == "front" else ("leg_l", "leg_r")
        for part, x, y in [("head", 5, 1), ("body", 5, 9), (r, 1, 9), (l, 13, 9), (lr, 5, 21), (ll, 9, 21)]:
            face(part, x, y)
    return im


os.makedirs(OUT, exist_ok=True)
everyone = [maren(), tobb(), isla(), oren(), pip(), *trappers(), captain()]
if len(sys.argv) > 1:
    rows = [np.concatenate([view(p, v) for p in everyone], 1) for v in ("front", "side", "back")]
    sheet = np.concatenate(rows, 0)
    bg = np.full_like(sheet, 255)
    bg[..., :3] = (120, 150, 170)
    k = 9
    Image.fromarray(over(bg, sheet)[..., :3].astype(np.uint8)).resize((sheet.shape[1] * k, sheet.shape[0] * k), Image.NEAREST).save(sys.argv[1])
print("people painted:", len(everyone))

"""
What's in Pip's head: every bit of every drawing he does, in wax crayon, nine years old, tongue out.

    python3 tools/gen_pip.py                      # writes data/skyborne/pip/crayons.bin
    python3 tools/gen_pip.py --sheet out.png      # and a sheet of all of it, to look at

A part is a small picture in the colours a map can show. Most of its crayons are always the same; seven of them are "whatever
colour this dragon is" and "whatever that person has on" and "whatever is nearest", and dev.skyborne.haven.PipDraws picks those, chooses the scene and puts
the parts on one sheet. Everything is drawn here with a few wobbly lines, pressed on paper with a grain to it. Needs Pillow and NumPy.
"""
import argparse, gzip, io, math, os, random, struct
import numpy as np

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "data", "skyborne", "pip", "crayons.bin")

# ---- the box of crayons: the game's own map colours, by their number, and what they look like
MAP = {1: 0x7FB238, 2: 0xF7E9A3, 4: 0xFF0000, 5: 0xA0A0FF, 6: 0xA7A7A7, 7: 0x007C00, 8: 0xFFFFFF, 10: 0x976D4D, 12: 0x4040FF, 13: 0x8F7748, 14: 0xFFFCF5,
       15: 0xD87F33, 16: 0xB24CD8, 17: 0x6699D8, 18: 0xE5E533, 19: 0x7FCC19, 20: 0xF27FA5, 21: 0x4C4C4C, 22: 0x999999, 23: 0x4C7F99, 24: 0x7F3FB2, 25: 0x334CB2,
       26: 0x664C33, 27: 0x667F33, 28: 0x993333, 29: 0x191919, 30: 0xFAEE4D, 31: 0x5CDBD5, 32: 0x4A80FF, 33: 0x00D93A, 36: 0xD1B1A1, 40: 0xBA8524, 50: 0x8E3C2E,
       56: 0x3A8E8C, 58: 0x14B485, 60: 0xD8AF93}
BLACK, GREY, SILVER, RED, ORANGE, YELLOW, GOLD, GREEN, LIME, GRASS, BLUE, SKY, NAVY, TEAL, PURPLE, PINK, BROWN, TAN, SKIN, SAND, WHITE, AQUA, MUD, BRICK = \
    29, 21, 22, 4, 15, 18, 30, 7, 19, 1, 12, 17, 25, 56, 24, 20, 26, 40, 60, 2, 8, 31, 10, 28
# whatever colour it is: its body, its wings, its bright bits, its underneath; somebody's jumper, their hair, and what he's writing with
MAIN, WING, SHINE, BELLY, JUMPER, HAIR, INK = 52, 53, 54, 55, 57, 59, 61
STAND_IN = {MAIN: 0x334CB2, WING: 0x4A80FF, SHINE: 0x5CDBD5, BELLY: 0xA0A0FF, JUMPER: 0xD03030, HAIR: 0x664C33, INK: 0x4040FF}
SHADE = (180, 220, 255, 135)


def rgb(byte, dyn=STAND_IN):
    slot, k = byte >> 2, SHADE[byte & 3]
    c = dyn.get(slot, MAP.get(slot, 0xFF00FF))
    return tuple((c >> s & 255) * k // 255 for s in (16, 8, 0))


class Page:
    """A piece of paper, and a hand that isn't very steady."""

    def __init__(self, w, h, seed, size=1.0):
        self.w, self.h, self.r, self.size = w, h, random.Random(seed), size
        g = np.random.default_rng(seed)
        n = g.random((h, w))
        soft = (n + np.roll(n, 1, 0) + np.roll(n, 1, 1) + np.roll(np.roll(n, 1, 0), 1, 1)) / 4
        self.grain = 0.55 * n + 0.45 * soft
        self.px = np.zeros((h, w), np.uint8)
        self.yy, self.xx = np.mgrid[0:h, 0:w] + 0.5

    def wobble(self, pts, amount):
        """A shaky version of the same line."""
        ph = [self.r.random() * 6.28 for _ in range(4)]
        out, along = [], 0
        for i, (x, y) in enumerate(pts):
            if i:
                along += math.dist(pts[i - 1], pts[i])
            out.append((x + amount * (math.sin(along * 0.42 + ph[0]) * 0.6 + math.sin(along * 0.9 + ph[1]) * 0.4),
                        y + amount * (math.sin(along * 0.37 + ph[2]) * 0.6 + math.sin(along * 1.0 + ph[3]) * 0.4)))
        return out

    @staticmethod
    def curve(pts, closed=False):
        """Through all of the points, and round the corners."""
        if len(pts) < 3:
            a, b = pts[0], pts[-1]
            n = max(2, int(math.dist(a, b)))
            return [(a[0] + (b[0] - a[0]) * i / n, a[1] + (b[1] - a[1]) * i / n) for i in range(n + 1)]
        p = [pts[-1]] + list(pts) + [pts[0], pts[1]] if closed else [pts[0]] + list(pts) + [pts[-1]]
        out = []
        for i in range(1, len(p) - 2):
            p0, p1, p2, p3 = p[i - 1], p[i], p[i + 1], p[i + 2]
            n = max(2, int(math.dist(p1, p2)))
            for k in range(n):
                t = k / n
                out.append(tuple(0.5 * (2 * p1[c] + (p2[c] - p0[c]) * t + (2 * p0[c] - 5 * p1[c] + 4 * p2[c] - p3[c]) * t * t + (3 * p1[c] - p0[c] - 3 * p2[c] + p3[c]) * t ** 3) for c in (0, 1)))
        out.append(p[-2])
        return out

    @staticmethod
    def straight(pts, closed=False):
        p = list(pts) + ([pts[0]] if closed else [])
        out = []
        for a, b in zip(p, p[1:]):
            n = max(1, int(math.dist(a, b)))
            out += [(a[0] + (b[0] - a[0]) * i / n, a[1] + (b[1] - a[1]) * i / n) for i in range(n)]
        return out + [p[-1]]

    def dist(self, pts):
        d = np.full((self.h, self.w), 1e9)
        for (x0, y0), (x1, y1) in zip(pts, pts[1:]):
            dx, dy = x1 - x0, y1 - y0
            q = dx * dx + dy * dy
            t = np.clip(((self.xx - x0) * dx + (self.yy - y0) * dy) / q, 0, 1) if q > 1e-9 else 0
            d = np.minimum(d, (self.xx - x0 - t * dx) ** 2 + (self.yy - y0 - t * dy) ** 2)
        return np.sqrt(d)

    def press(self, cover, colour, hard):
        """Wax goes on the high bits of the paper first. Twice over the same place is darker."""
        got = cover * hard
        on = got > 0.16 + 0.6 * self.grain
        same = on & (self.px >> 2 == colour)
        level = np.where(got > 0.45 + 0.6 * self.grain, 1, 2)  # NORMAL where it's thick, HIGH where it's thin
        level = np.where(same, 0, level) if colour not in (WHITE, YELLOW, GOLD) else np.full_like(level, 2)
        self.px = np.where(on, (colour << 2 | level).astype(np.uint8), self.px)

    def line(self, pts, colour=BLACK, w=1.5, hard=1.08, shake=0.45, closed=False, straight=False):
        pts, w = [(x * self.size, y * self.size) for x, y in pts], max(1.0, w * (0.45 + 0.55 * self.size))
        p = (self.straight if straight else self.curve)(pts, closed)
        d = self.dist(self.wobble(p, shake) if shake else p)
        self.press(np.clip(w / 2 + 0.5 - d, 0, 1), colour, hard)

    def inside(self, pts):
        m = np.zeros((self.h, self.w), bool)
        n = len(pts)
        for i in range(n):
            (x0, y0), (x1, y1) = pts[i], pts[(i + 1) % n]
            if y0 == y1:
                continue
            c = (self.yy >= min(y0, y1)) & (self.yy < max(y0, y1)) & (self.xx < x0 + (self.yy - y0) * (x1 - x0) / (y1 - y0))
            m ^= c
        return m

    def fill(self, pts, colour, angle=62, gap=2.4, hard=0.86, over=1.8, straight=False):
        """Colouring in: back and forth, mostly between the lines."""
        pts = [(x * self.size, y * self.size) for x, y in pts]
        p = (self.straight if straight else self.curve)(pts, True)
        m = self.inside(p)
        a = math.radians(angle + self.r.uniform(-5, 5))
        ux, uy, vx, vy = math.cos(a), -math.sin(a), math.sin(a), math.cos(a)
        us = [x * ux + y * uy for x, y in p]
        vs = [x * vx + y * vy for x, y in p]
        v, zig, flip = min(vs) - 0.5, [], False
        while v < max(vs) + 0.5:
            runs, start = [], None
            u = min(us) - 1
            while u <= max(us) + 1:
                x, y = u * ux + v * vx, u * uy + v * vy
                hit = 0 <= x < self.w and 0 <= y < self.h and m[int(y), int(x)]
                if hit and start is None:
                    start = u
                if not hit and start is not None:
                    runs.append((start, u))
                    start = None
                u += 0.5
            for s, e in runs if not flip else [(e, s) for s, e in reversed(runs)]:
                k = 1 if e > s else -1
                s2, e2 = s - k * self.r.uniform(-0.8, over), e + k * self.r.uniform(-0.8, over)
                a0, b0 = (s2 * ux + v * vx, s2 * uy + v * vy), (e2 * ux + (v + gap * 0.4) * vx, e2 * uy + (v + gap * 0.4) * vy)
                zig.append([a0, b0])
            flip = not flip
            v += gap * self.r.uniform(0.75, 1.2)
        cover = np.zeros((self.h, self.w))
        for s in zig:
            d = self.dist(self.wobble(self.curve(s), 0.35))
            cover = np.maximum(cover, np.clip(1.25 + 0.5 - d, 0, 1) * self.r.uniform(0.8, 1.05))
        self.press(cover, colour, hard)

    def both(self, pts, colour, edge=BLACK, w=1.5, straight=False, **how):
        """Coloured in, with a line round it."""
        self.fill(pts, colour, straight=straight, **how)
        self.line(pts, edge, w, closed=True, straight=straight)

    def blob(self, cx, cy, rx, ry, turn=0, lump=0.06):
        n, a = 12, math.radians(turn)
        out = []
        for i in range(n):
            t = i / n * 2 * math.pi
            k = 1 + self.r.uniform(-lump, lump)
            x, y = math.cos(t) * rx * k, math.sin(t) * ry * k
            out.append((cx + x * math.cos(a) - y * math.sin(a), cy + x * math.sin(a) + y * math.cos(a)))
        return out

    def dot(self, x, y, r, colour=BLACK):
        x, y, r = x * self.size, y * self.size, max(0.75, r * self.size)
        self.press(np.clip(r + 0.5 - np.hypot(self.xx - x, self.yy - y), 0, 1), colour, 1.6)

    def eye(self, x, y, r=3.4, look=(-0.8, 0.3), pupil=1.2):
        """Big and round and not looking where the other one is."""
        self.dot(x, y, r, WHITE)
        self.line(self.blob(x, y, r, r, lump=0.03), BLACK, 1.2, shake=0.2, closed=True)
        self.dot(x + look[0] * (r - pupil), y + look[1] * (r - pupil), pupil)

    def teeth(self, a, b, n, long=3.0, down=True):
        """All of them. It has a lot."""
        dx, dy = (b[0] - a[0]) / n, (b[1] - a[1]) / n
        q = math.hypot(dx, dy)
        nx, ny = -dy / q, dx / q
        if (ny > 0) != down:
            nx, ny = -nx, -ny
        for i in range(n):
            p, e = (a[0] + dx * i, a[1] + dy * i), (a[0] + dx * (i + 1), a[1] + dy * (i + 1))
            k = long * self.r.uniform(0.75, 1.2)
            tip = ((p[0] + e[0]) / 2 + nx * k, (p[1] + e[1]) / 2 + ny * k)
            self.fill([p, tip, e], WHITE, straight=True, hard=1.8, over=0.2, gap=1.2)
            self.line([p, tip, e], BLACK, 1.0, shake=0.15, straight=True)

    def leg(self, x, y0, y1, colour, w=5, lean=0, claws=True):
        self.both([(x - w / 2, y0), (x - w / 2 + lean, y1), (x + w / 2 + 1.5 + lean, y1), (x + w / 2, y0)], colour, straight=True, over=0.8)
        if claws:
            for i in range(3):
                cx = x - w / 2 + lean + i * w / 2.2
                self.line([(cx, y1), (cx - 1.4, y1 + 1.6)], BLACK, 1.0, shake=0)

    def wing(self, root, tips, scoops=2.6, colour=WING, bones=True):
        """A bat's, more or less. {@code tips} go round from the front."""
        edge = [root]
        for i, t in enumerate(tips):
            if i:
                p = tips[i - 1]
                mx, my = (p[0] + t[0]) / 2, (p[1] + t[1]) / 2
                k = math.dist((mx, my), root)
                edge.append((mx + (root[0] - mx) / k * scoops, my + (root[1] - my) / k * scoops))
            edge.append(t)
        self.both(edge, colour, straight=True, angle=self.r.uniform(20, 160))
        if bones:
            for t in tips[1:-1]:
                self.line([root, t], BLACK, 1.1)


# ---- which crayon he picks up for each coat: body, wings, bright bits, underneath. In the order of dev.skyborne.entity.Coat
# (you never see underneath a nightglide, so there it's the moon)
DRAGONS = ("nightglide", "cinderhorn", "tidewyrm", "rimeback", "twinstorm", "thornquill", "duneskate", "mirehood", "lumenmoth")
COATS = {
    "nightglide": ((NAVY, BLUE, AQUA, WHITE), (GREY, BROWN, ORANGE, SAND), (PURPLE, 16, PINK, PINK), (GREEN, 27, LIME, LIME), (SILVER, 5, SKY, SAND)),
    "cinderhorn": ((GREY, BROWN, ORANGE, BROWN), (TAN, BROWN, YELLOW, SAND), (BRICK, MUD, ORANGE, SAND), (GREEN, GREY, LIME, 27), (SILVER, GREY, AQUA, WHITE)),
    "tidewyrm": ((TEAL, 23, AQUA, SKIN), (PINK, RED, SAND, WHITE), (27, TAN, YELLOW, SAND), (NAVY, PURPLE, 16, 16), (36, PINK, SAND, WHITE)),
    "rimeback": ((SILVER, SKY, AQUA, WHITE), (GREY, 23, SKY, WHITE), (MUD, SILVER, SKY, SAND), (SKY, NAVY, AQUA, WHITE), (PURPLE, NAVY, 33, 58)),
    "twinstorm": ((PURPLE, NAVY, YELLOW, SILVER), (MUD, TEAL, YELLOW, SAND), (TAN, BROWN, ORANGE, SAND), (GREY, PURPLE, 16, SILVER), (SAND, TAN, ORANGE, WHITE)),
    "thornquill": ((GRASS, GREEN, RED, SAND), (ORANGE, BROWN, BRICK, SAND), (PURPLE, 16, PINK, SAND), (GRASS, TAN, GREEN, SAND), (PINK, WHITE, RED, WHITE)),
    "duneskate": ((TAN, SAND, AQUA, SAND), (BRICK, ORANGE, AQUA, SAND), (SILVER, WHITE, AQUA, WHITE), (GREEN, SAND, AQUA, SAND), (PURPLE, PINK, AQUA, SAND)),
    "mirehood": ((27, GREEN, BRICK, LIME), (BROWN, MUD, ORANGE, SAND), (GREEN, TEAL, PINK, LIME), (GREY, TEAL, AQUA, LIME), (SILVER, GRASS, PURPLE, WHITE)),
    "lumenmoth": ((SAND, 58, PURPLE, WHITE), (SAND, PINK, BRICK, WHITE), (MUD, SKIN, BROWN, SAND), (5, BLUE, NAVY, WHITE), (GREY, ORANGE, BLACK, ORANGE)),
}


PARTS = {}


def part(name, w, h, at=None):
    """{@code at}: the bit of it that goes where it's put. The middle of the bottom, if nothing else is said."""
    def reg(f):
        PARTS[name] = (w, h, at or (w // 2, h - 1), f)
        return f
    return reg


# ================================================================ nine dragons, all looking to the left, all standing on y = 74

@part("nightglide", 98, 78, (50, 75))
def nightglide(p):
    # a tail with the moon on the end of it
    p.both([(62, 47), (71, 46), (78, 39), (82, 42), (75, 51), (64, 57)], MAIN)
    p.both([(97, 22), (86, 21), (78, 29), (78, 40), (86, 48), (97, 46), (89, 41), (86, 34), (89, 27)], BELLY)
    p.wing((52, 44), [(36, 10), (52, 4), (68, 9), (78, 20), (64, 42)])
    for x in (40, 48, 60, 67):
        p.leg(x, 56, 73, MAIN)
    p.both(p.blob(52, 50, 19, 11), MAIN)
    p.both(p.blob(24, 42, 18, 14), MAIN)
    # ears, with the ends lit up
    for a, b, c in (((20, 30), (15, 10), (27, 28)), ((30, 29), (32, 9), (37, 32))):
        p.both([a, b, c], MAIN, straight=True)
        p.line([b, ((a[0] + b[0]) / 2, (a[1] + b[1]) / 2 - 2)], SHINE, 3)
    p.eye(17, 38, 4.4)
    p.eye(29, 37, 3.6, (0.6, -0.5))
    p.line([(8, 47), (18, 52), (34, 47)], BLACK, 1.5)
    p.teeth((9, 48), (32, 48), 8)
    # stars, all the way down its back. He counted them, and then he did some more
    for x, y in ((41, 46), (49, 43), (57, 46), (65, 46), (73, 47)):
        p.line([(x - 2.4, y), (x + 2.4, y)], SHINE, 1.5, hard=1.5, shake=0)
        p.line([(x, y - 2.4), (x, y + 2.4)], SHINE, 1.5, hard=1.5, shake=0)


@part("cinderhorn", 104, 78, (50, 75))
def cinderhorn(p):
    p.both([(66, 50), (80, 46), (86, 40), (89, 46), (80, 55), (66, 60)], MAIN)
    p.both([(80, 26), (95, 24), (97, 41), (82, 43)], MAIN, straight=True)
    for x, y in ((81, 26), (88, 25), (95, 25), (97, 34)):
        p.both([(x - 2.5, y + 1), (x + (x - 88) * 0.25, y - 6 + (y > 30) * 6), (x + 2.5, y + 1)], GREY, straight=True)
    p.wing((56, 40), [(46, 18), (58, 11), (70, 16), (74, 26), (66, 40)], colour=SHINE)
    for x in (38, 48, 62, 71):
        p.leg(x, 58, 73, MAIN, 7)
    p.both(p.blob(54, 50, 23, 15), MAIN)
    p.both(p.blob(23, 48, 19, 15), MAIN)
    # the cracks, with the fire showing
    for l in (((40, 42), (46, 47), (44, 53), (51, 58)), ((56, 38), (59, 46), (66, 48), (65, 56)), ((83, 30), (89, 35), (93, 32)), ((70, 44), (74, 50))):
        p.line(l, SHINE, 2.4, straight=True)
        p.line(l, YELLOW, 0.9, straight=True)
    # horns, two that go round, and a bit of one on the nose
    p.both([(6, 41), (6, 32), (13, 36)], SILVER, straight=True)
    p.both([(24, 34), (20, 18), (29, 13), (28, 22), (32, 34)], SILVER)
    p.both([(34, 37), (39, 21), (47, 21), (42, 28), (41, 40)], SILVER)
    p.eye(16, 44, 3.8)
    p.eye(27, 43, 3.2, (0.2, 0.9))
    p.line([(5, 54), (16, 59), (34, 54)], BLACK, 1.5)
    p.teeth((8, 56), (31, 56), 5, 4.2, down=False)


@part("tidewyrm", 104, 78, (52, 75))
def tidewyrm(p):
    # it goes on for longer than the paper wanted it to
    p.both([(56, 48), (70, 50), (80, 44), (87, 36), (91, 38), (85, 49), (74, 58), (58, 59)], MAIN)
    p.both([(88, 38), (83, 26), (90, 24), (93, 32), (99, 25), (103, 31), (96, 40)], SHINE)
    p.wing((50, 46), [(38, 16), (52, 7), (68, 12), (76, 26), (62, 46)])
    for x in (40, 48, 60, 67):
        p.leg(x, 56, 73, MAIN)
    p.both([(26, 40), (34, 36), (44, 42), (62, 44), (68, 52), (56, 60), (40, 58), (30, 52)], MAIN)
    p.both(p.blob(20, 36, 16, 11), MAIN)
    # a frill
    for a in ((34, 14), (40, 21), (43, 30)):
        p.line([(28, 32), a], SHINE, 2.2)
        p.dot(a[0], a[1], 1.8, SHINE)
    for x, y in ((40, 38), (48, 40), (57, 42), (67, 46), (76, 45)):
        p.both([(x - 3, y + 2), (x + 1, y - 5), (x + 4, y + 2)], SHINE, straight=True, w=1.1)
    for x, y in ((36, 47), (43, 50), (50, 51), (57, 52), (64, 53), (72, 53), (79, 49)):
        p.dot(x, y, 1.4, SHINE)
    p.eye(14, 32, 4.0)
    p.eye(24, 31, 3.4, (0.8, 0.2))
    p.line([(5, 40), (14, 44), (29, 40)], BLACK, 1.5)
    p.teeth((6, 41), (27, 41), 8, 2.6)


@part("rimeback", 100, 92, (50, 89))
def rimeback(p):
    # feathers for a tail
    p.both([(62, 60), (74, 56), (82, 52), (84, 58), (76, 64), (64, 70)], MAIN)
    for a in ((92, 42), (97, 49), (97, 57), (93, 64)):
        p.line([(82, 55), a], SHINE, 2.6)
    p.wing((52, 56), [(38, 26), (50, 18), (62, 18), (74, 22), (84, 32), (66, 56)], 4)
    for a in ((44, 32), (52, 28), (61, 27), (70, 29)):
        p.line([a, ((a[0] + 53) / 2, (a[1] + 52) / 2)], SHINE, 1.2)
    for x in (38, 47, 60, 68):
        p.leg(x, 68, 87, MAIN)
    p.both(p.blob(52, 63, 20, 11), MAIN)
    p.both([(22, 52), (36, 48), (42, 62), (36, 74), (30, 66), (26, 72), (24, 62)], BELLY)
    p.both(p.blob(22, 50, 16, 12), MAIN)
    # antlers. He started on them and couldn't stop
    for l in (((18, 39), (13, 26), (16, 12), (12, 3)), ((13, 26), (4, 20), (3, 12)), ((15, 16), (22, 9)), ((14, 21), (22, 18)),
              ((29, 39), (34, 27), (31, 14), (36, 4)), ((34, 27), (43, 22), (45, 13)), ((32, 17), (25, 13)), ((38, 24), (39, 16))):
        p.line(l, BROWN, 2.2)
    p.eye(16, 47, 4.0)
    p.eye(27, 46, 3.3, (-0.2, -0.9))
    p.dot(7, 51, 1.6)
    p.line([(8, 56), (17, 59), (29, 56)], BLACK, 1.5)
    p.teeth((10, 57), (28, 57), 5, 2.4)


@part("twinstorm", 104, 82, (54, 79))
def twinstorm(p):
    p.both([(66, 54), (76, 50), (82, 44), (86, 48), (79, 58), (66, 63)], MAIN)
    p.both([(83, 47), (91, 36), (90, 44), (98, 33), (96, 42), (103, 36), (99, 50), (94, 46), (90, 53), (88, 48), (84, 52)], SHINE, straight=True, w=1.1)
    p.wing((58, 48), [(46, 16), (60, 8), (74, 12), (82, 24), (70, 48)])
    for x in (44, 52, 64, 72):
        p.leg(x, 60, 77, MAIN)
    p.both(p.blob(57, 55, 20, 11), MAIN)
    # one neck each
    p.both([(40, 46), (32, 34), (24, 28), (30, 22), (40, 28), (50, 46)], MAIN)
    p.both([(40, 54), (30, 56), (24, 54), (25, 62), (40, 63)], MAIN)
    for x, y, look, grin in ((20, 23, (-0.7, 0.4), 1), (17, 55, (0.8, -0.4), 0)):
        for h in ((x - 1, -1), (x + 8, 1)):
            p.both([(h[0] - 2.5, y - 8), (h[0] + h[1] * 3, y - 19), (h[0] + 3, y - 8)], YELLOW, straight=True, w=1.1)
        p.both(p.blob(x, y, 15, 10), MAIN)
        p.eye(x - 5, y - 3, 3.7, look)
        p.eye(x + 5, y - 4, 3.1, (look[1], look[0]))
        if grin:
            p.teeth((x - 12, y + 4), (x + 9, y + 4), 7, 2.8)
            p.line([(x - 12, y + 4), (x + 9, y + 4)], BLACK, 1.3)
        else:  # this one isn't having a good day
            p.line([(x - 10, y + 6), (x - 2, y + 2), (x + 8, y + 6)], BLACK, 1.5)
            p.teeth((x - 8, y + 5), (x + 6, y + 4), 4, 2.4, down=False)
    for x, y in ((50, 51), (58, 57), (66, 53), (57, 49), (38, 34), (74, 55)):
        p.dot(x, y, 1.4, SHINE)


@part("thornquill", 101, 78, (48, 75))
def thornquill(p):
    # prickles first, and all the way round
    for i in range(23):
        a = math.radians(-172 + i * 8.6)
        k = p.r.uniform(0.9, 1.12)
        x0, y0, x1, y1 = 56 + math.cos(a) * 20, 48 + math.sin(a) * 14, 56 + math.cos(a) * 37 * k, 46 + math.sin(a) * 35 * k
        m = (x0 * 0.45 + x1 * 0.55, y0 * 0.45 + y1 * 0.55)
        p.line([(x0, y0), m], WHITE if i % 2 else SAND, 2.4)
        p.line([m, (x1, y1)], SHINE, 2.8)
        p.line([(x1, y1), (x1 + math.cos(a) * 1.6, y1 + math.sin(a) * 1.6)], BLACK, 1.0, shake=0)
    p.both([(78, 52), (88, 50), (92, 55), (86, 60), (76, 60)], MAIN)
    for a in ((97, 47), (97, 56), (95, 63)):
        p.line([(90, 55), a], SHINE, 2.6)
    for x in (38, 48, 62, 72):
        p.leg(x, 60, 73, MAIN, 7)
    p.both(p.blob(54, 52, 25, 14), MAIN)
    p.both(p.blob(24, 47, 20, 16), MAIN)
    p.both([(16, 33), (13, 24), (22, 26), (25, 32)], MAIN)
    p.both([(32, 32), (36, 23), (43, 29), (39, 37)], MAIN)
    # quite small wings, for the size of it
    p.wing((52, 50), [(48, 36), (58, 32), (66, 38), (66, 48)], 1.6)
    p.eye(17, 42, 4.4, (0.5, 0.4))
    p.eye(30, 41, 4.4, (-0.5, 0.4))
    p.both(p.blob(21, 50, 4, 2.6), BROWN, w=1.1)
    p.line([(9, 55), (22, 60), (36, 54)], BLACK, 1.5)
    p.teeth((18, 58.5), (28, 58.5), 2, 3.4)


@part("duneskate", 112, 78, (54, 75))
def duneskate(p):
    # flat. It's mostly wing, and it looks at you from there as well
    p.line([(66, 48), (82, 45), (94, 38), (103, 42), (110, 34)], BLACK, 4.6)
    p.line([(66, 48), (82, 45), (94, 38), (103, 42), (110, 34)], MAIN, 3.0)
    p.both([(34, 46), (30, 26), (40, 6), (56, 2), (62, 12), (72, 16), (78, 30), (70, 46)], WING)
    p.both([(36, 54), (30, 62), (44, 73), (60, 73), (66, 66), (76, 62), (70, 52)], WING)
    for x, y, r in ((54, 23, 8.5), (55, 62, 6)):
        p.both(p.blob(x, y, r, r * 0.85), SHINE)
        p.both(p.blob(x, y, r * 0.5, r * 0.45), BLACK)
        p.dot(x - 1, y - 1, 1.0, WHITE)
    p.line([(37, 42), (44, 12)], BLACK, 1.1)
    p.line([(66, 42), (70, 20)], BLACK, 1.1)
    p.both(p.blob(52, 48, 21, 7), MAIN)
    p.both([(6, 47), (16, 39), (32, 40), (38, 48), (30, 56), (14, 55)], MAIN)
    p.eye(18, 41, 3.8)
    p.eye(28, 40, 3.4, (0.8, 0.5))
    p.line([(7, 48), (18, 52), (32, 49)], BLACK, 1.5)
    p.teeth((9, 49), (30, 50), 9, 2.2)
    for x in (44, 52, 60):
        p.line([(x, 46), (x + 3, 50)], BROWN, 1.2)


@part("mirehood", 101, 80, (54, 77))
def mirehood(p):
    p.both([(66, 54), (80, 58), (90, 54), (96, 46), (97, 56), (88, 66), (66, 65)], MAIN)
    # a hood, open, because somebody walked up behind it
    p.both([(34, 34), (20, 8), (32, 2), (46, 6), (54, 20), (52, 38), (44, 52)], SHINE)
    p.both([(37, 30), (30, 14), (38, 9), (46, 16), (46, 30)], YELLOW, w=1.1)
    p.both(p.blob(39, 20, 3.4, 5), BLACK)
    p.wing((62, 50), [(56, 28), (66, 22), (78, 26), (84, 38), (72, 52)])
    for x in (44, 52, 64, 71):
        p.leg(x, 60, 75, MAIN)
    p.both(p.blob(58, 56, 20, 10), MAIN)
    p.both([(26, 38), (38, 36), (46, 46), (46, 60), (36, 58), (32, 48)], MAIN)
    p.both(p.blob(20, 35, 17, 11), MAIN)
    # mushrooms. They're real, he's touched them
    for x, y, r in ((50, 44, 4.5), (59, 41, 5.5), (69, 45, 4)):
        p.line([(x, y + 5), (x, y)], WHITE, 2.6, shake=0)
        p.both([(x - r, y), (x - r * 0.6, y - r), (x + r * 0.6, y - r), (x + r, y)], RED, w=1.1)
        p.dot(x - 1, y - r * 0.5, 0.9, WHITE)
        p.dot(x + 2, y - r * 0.6, 0.7, WHITE)
    p.eye(14, 29, 4.2)
    p.eye(25, 28, 3.5, (0.3, 0.8))
    p.line([(4, 39), (15, 43), (30, 40)], BLACK, 1.5)
    p.teeth((5, 40), (28, 41), 6, 3)
    p.line([(8, 44), (7, 50), (9, 54)], LIME, 1.8)  # it dribbles


@part("lumenmoth", 104, 84, (46, 81))
def lumenmoth(p):
    # the end of it lights up
    p.both([(56, 56), (68, 56), (77, 53), (82, 51), (85, 57), (79, 62), (68, 66), (56, 66)], BELLY)
    for a, b in (((92, 36), (94, 31)), ((97, 41), (100, 38)), ((94, 50), (99, 49)), ((97, 60), (100, 63)), ((88, 65), (89, 70))):
        p.line([a, b], YELLOW, 1.4, shake=0)
    p.both([(79, 53), (89, 39), (95, 43), (88, 52), (95, 57), (91, 64), (81, 60)], GOLD, straight=True)
    # four of them, and nobody told him which way up
    p.both([(46, 48), (36, 24), (42, 6), (58, 3), (70, 14), (68, 32), (56, 50)], WING)
    p.both([(54, 50), (70, 34), (84, 30), (88, 38), (76, 52), (60, 56)], WING)
    p.line([(37, 22), (43, 7), (58, 4), (69, 14)], SHINE, 3)
    p.line([(74, 33), (85, 31), (87, 38)], SHINE, 3)
    for x, y, r in ((54, 20, 6), (74, 42, 3.8)):
        p.both(p.blob(x, y, r, r), YELLOW, w=1.1)
        p.both(p.blob(x, y, r * 0.45, r * 0.45), BLACK)
    for x in (34, 42, 52, 60):
        p.leg(x, 64, 79, MAIN, 5, claws=False)
    p.both(p.blob(46, 59, 18, 10), MAIN)
    # fluff
    for i in range(13):
        a = math.radians(i * 27.7)
        p.line([(35 + math.cos(a) * 6, 53 + math.sin(a) * 7), (35 + math.cos(a) * 12, 53 + math.sin(a) * 12)], BELLY, 2.2)
    p.both(p.blob(21, 46, 15, 13), MAIN)
    for d in (-1, 1):
        x = 19 + d * 5
        tip = (x + d * 5, 12)
        p.line([(x, 34), (x + d * 1.5, 22), tip], BROWN, 1.4)
        for k in range(6):
            y = 31 - k * 3.4
            cx = x + d * (31 - y) * 0.2
            p.line([(cx - 4.5, y - 3), (cx, y)], SHINE, 1.2, shake=0)
            p.line([(cx + 4.5, y - 3), (cx, y)], SHINE, 1.2, shake=0)
    p.eye(15, 43, 4.8, (-0.2, 0.2), 2.6)
    p.eye(27, 42, 4.2, (0.2, 0.2), 2.3)
    p.line([(12, 52), (19, 56), (28, 52)], BLACK, 1.5)
    p.teeth((17, 55), (23, 55), 2, 2.4)


# ================================================================ you, more or less

def head(p, x, y, r=8, mouth="grin", up=1, hair=True):
    """{@code up} is -1 if it's the wrong way up."""
    p.both(p.blob(x, y, r, r * 0.95), SKIN, w=1.4, gap=2.1)
    if hair:
        for i in range(9):
            a = math.radians(-168 + i * 19.5)
            p.line([(x + math.cos(a) * r * 0.86, y + up * math.sin(a) * r * 0.86), (x + math.cos(a + 0.18) * r * 1.38, y + up * math.sin(a + 0.18) * r * 1.38)], HAIR, 2.0)
    p.dot(x - r * 0.36, y - up * r * 0.22, 1.15)
    p.dot(x + r * 0.36, y - up * r * 0.26, 1.15)
    if mouth == "grin":  # bigger than the face, if anything
        p.line([(x - r * 0.95, y + up * r * 0.12), (x - r * 0.45, y + up * r * 0.62), (x + r * 0.45, y + up * r * 0.62), (x + r * 1.0, y + up * r * 0.06)], RED, 1.9, hard=1.5, shake=0.15)
    elif mouth == "open":
        p.dot(x, y + up * r * 0.42, r * 0.34, BLACK)
        p.dot(x, y + up * r * 0.52, r * 0.16, RED)
    else:
        p.line([(x - r * 0.5, y + up * r * 0.3), (x, y + up * r * 0.55), (x + r * 0.5, y + up * r * 0.3)], BLACK, 1.3, shake=0.2)


def hand(p, x, y, a, n=4):
    """Fingers. As many as there was room for."""
    for i in range(n):
        b = math.radians(a - 50 + i * 100 / (n - 1))
        p.line([(x, y), (x + math.cos(b) * 3.2, y + math.sin(b) * 3.2)], BLACK, 1.0, shake=0)


@part("me_stand", 34, 44, (17, 42))
def me_stand(p):
    p.line([(15, 30), (13, 41), (9, 41.5)], BLACK, 1.5, straight=True)
    p.line([(19, 30), (21, 41), (25, 41.5)], BLACK, 1.5, straight=True)
    p.both([(17, 18), (10, 32), (24, 32)], JUMPER, straight=True, w=1.4, gap=2)
    p.line([(14, 23), (5, 26)], BLACK, 1.5)
    hand(p, 5, 26, 165)
    p.line([(20, 23), (29, 17)], BLACK, 1.5)
    hand(p, 29, 17, -40)
    head(p, 17, 12)


@part("me_cheer", 34, 44, (17, 42))
def me_cheer(p):
    p.line([(15, 30), (12, 36), (13, 41), (9, 41.5)], BLACK, 1.5, straight=True)
    p.line([(19, 30), (22, 36), (21, 41), (25, 41.5)], BLACK, 1.5, straight=True)
    p.both([(17, 18), (10, 32), (24, 32)], JUMPER, straight=True, w=1.4, gap=2)
    p.line([(14, 23), (4, 13)], BLACK, 1.5)
    hand(p, 4, 13, 225)
    p.line([(20, 23), (30, 12)], BLACK, 1.5)
    hand(p, 30, 12, -45)
    head(p, 17, 12, mouth="open")


@part("me_fall", 40, 46, (20, 23))
def me_fall(p):
    # upside down. The feet are at the top because that's where they were
    p.line([(17, 16), (12, 9), (15, 3), (10, 2)], BLACK, 1.5, straight=True)
    p.line([(22, 16), (28, 11), (26, 4), (31, 2)], BLACK, 1.5, straight=True)
    p.both([(20, 28), (13, 14), (27, 14)], JUMPER, straight=True, w=1.4, gap=2)
    p.line([(17, 23), (6, 17)], BLACK, 1.5)
    hand(p, 6, 17, 200, 5)
    p.line([(23, 23), (34, 19)], BLACK, 1.5)
    hand(p, 34, 19, -15, 5)
    head(p, 20, 33, mouth="open", up=-1)
    for l in (((3, 28), (3, 40)), ((37, 27), (37, 39)), ((8, 36), (8, 44)), ((33, 37), (33, 45))):  # going down, fast
        p.line(l, SILVER, 1.1)


@part("me_ride", 28, 32, (14, 30))
def me_ride(p):
    p.line([(12, 24), (8, 30)], BLACK, 1.5)
    p.line([(17, 24), (20, 30)], BLACK, 1.5)
    p.both([(14, 15), (9, 26), (20, 26)], JUMPER, straight=True, w=1.4, gap=2)
    p.line([(12, 19), (3, 13)], BLACK, 1.5)
    hand(p, 3, 13, 215)
    p.line([(17, 19), (25, 14)], BLACK, 1.5)
    hand(p, 25, 14, -35)
    head(p, 14, 9.5, 7)


@part("me_sit", 34, 36, (17, 34))
def me_sit(p):
    p.line([(17, 30), (26, 29), (31, 33), (33, 30)], BLACK, 1.5, straight=True)
    p.line([(15, 31), (24, 32), (28, 34), (30, 31)], BLACK, 1.5, straight=True)
    p.both([(17, 17), (11, 32), (23, 32)], JUMPER, straight=True, w=1.4, gap=2)
    p.line([(20, 22), (27, 27)], BLACK, 1.5)
    p.line([(14, 22), (6, 29)], BLACK, 1.5)
    hand(p, 6, 29, 130)
    head(p, 17, 12, mouth="smile")


@part("pip", 24, 30, (12, 28))
def pip(p):
    p.line([(10, 21), (9, 27), (6, 27.5)], BLACK, 1.4, straight=True)
    p.line([(14, 21), (15, 27), (18, 27.5)], BLACK, 1.4, straight=True)
    p.both([(12, 13), (7, 22), (17, 22)], YELLOW, straight=True, w=1.3, gap=2)
    p.line([(10, 16), (2, 12)], BLACK, 1.4)
    p.line([(14, 16), (21, 10)], BLACK, 1.4)
    p.both(p.blob(12, 9, 6, 5.6), SKIN, w=1.3, gap=2)
    for a in (-120, -95, -70, -45):
        b = math.radians(a)
        p.line([(12 + math.cos(b) * 5, 9 + math.sin(b) * 5), (12 + math.cos(b + 0.3) * 9, 9 + math.sin(b + 0.3) * 8.6)], ORANGE, 1.8)
    p.dot(10, 8, 1.0)
    p.dot(14.4, 8, 1.0)
    p.line([(8, 10.5), (12, 13.4), (16, 10)], BLACK, 1.2, shake=0.1)


# ---- what you've got on your head. It goes on where the hair starts

@part("hat0", 20, 14)
def crown(p):
    p.both([(3, 13), (2, 4), (6, 8), (10, 2), (14, 8), (18, 3), (17, 13)], YELLOW, straight=True, w=1.3)
    for x, c in ((6, RED), (10, BLUE), (14, RED)):
        p.dot(x, 11, 1.0, c)


@part("hat1", 22, 18)
def bobble(p):
    p.both([(3, 16), (5, 8), (11, 5), (17, 8), (19, 16)], RED, w=1.3)
    p.line([(3, 15), (19, 15)], WHITE, 2.6)
    p.line([(3, 16.6), (19, 16.6)], BLACK, 1.0)
    p.both(p.blob(11, 4, 3, 3), WHITE, w=1.1)


@part("hat2", 24, 20)
def tall(p):
    p.both([(6, 17), (5, 3), (18, 2), (17, 17)], GREY, straight=True, w=1.3)
    p.line([(1, 18), (22, 17.5)], BLACK, 2.2)
    p.line([(6, 13), (17, 13)], RED, 2)


@part("hat3", 22, 22)
def pointed(p):
    p.both([(3, 20), (13, 1), (18, 20)], PURPLE, straight=True, w=1.3)
    for x, y in ((9, 15), (13, 11), (13, 17), (12, 6)):
        p.dot(x, y, 0.9, YELLOW)


@part("hat4", 24, 14)
def bucket(p):
    p.both([(5, 12), (7, 2), (16, 2), (18, 12)], SILVER, straight=True, w=1.3)
    p.line([(5, 11), (10, 15), (18, 11)], GREY, 1.1)


# ================================================================ the weather

@part("sun0", 34, 32, (0, 0))
def sun0(p):
    # in the corner, where it lives
    p.both([(0, 0), (17, 0), (15, 10), (9, 15), (0, 17)], YELLOW)
    for a in (8, 30, 52, 74, 90):
        b = math.radians(a)
        p.line([(math.cos(b) * 20, math.sin(b) * 20), (math.cos(b) * 29, math.sin(b) * 28)], YELLOW, 2.2)


@part("sun1", 36, 36, (18, 18))
def sun1(p):
    for i in range(11):
        b = i * 0.571
        p.line([(18 + math.cos(b) * 11, 18 + math.sin(b) * 11), (18 + math.cos(b) * 16, 18 + math.sin(b) * 16)], ORANGE, 1.8)
    p.both(p.blob(18, 18, 9, 9), YELLOW)
    p.dot(15, 16, 1.0)
    p.dot(21, 16, 1.0)
    p.line([(13, 20), (18, 24), (23, 20)], BLACK, 1.2, shake=0.1)


@part("sun2", 36, 36, (18, 18))
def sun2(p):
    # it's bright, so it's got its glasses on
    for i in range(10):
        b = i * 0.628
        p.line([(18 + math.cos(b) * 11, 18 + math.sin(b) * 11), (18 + math.cos(b) * 16, 18 + math.sin(b) * 16)], YELLOW, 2.0)
    p.both(p.blob(18, 18, 9, 9), YELLOW)
    p.dot(14, 16, 2.6)
    p.dot(22, 16, 2.6)
    p.line([(9, 15), (27, 15)], BLACK, 1.2, shake=0)
    p.line([(14, 22), (18, 23), (22, 21)], BLACK, 1.2, shake=0.1)


@part("sun3", 36, 36, (18, 18))
def sun3(p):
    for i in range(12):
        b = i * 0.5236
        p.line([(18 + math.cos(b) * 11, 18 + math.sin(b) * 11), (18 + math.cos(b) * 16, 18 + math.sin(b) * 16)], RED if i % 2 else ORANGE, 1.8)
    p.both(p.blob(18, 18, 9, 9), ORANGE)
    p.dot(15, 15, 1.0)
    p.dot(21, 15, 1.0)
    p.line([(11, 20), (14, 18.5), (18, 20), (22, 18.5), (25, 20)], BROWN, 2.6, shake=0.1)  # Tobb's moustache


@part("moon", 26, 28, (13, 14))
def moon(p):
    p.both([(17, 2), (7, 4), (2, 14), (8, 24), (18, 26), (12, 20), (10, 14), (12, 7)], YELLOW)
    p.dot(7, 11, 0.9)
    p.line([(8, 17), (11, 18)], BLACK, 1.1, shake=0)


@part("cloud0", 32, 18, (16, 9))
def cloud0(p):
    p.both([(4, 13), (3, 8), (8, 8), (10, 3), (17, 3), (20, 7), (27, 6), (29, 12), (24, 15), (10, 15)], SKY, over=0.6, hard=0.6)


@part("cloud1", 32, 20, (16, 10))
def cloud1(p):
    p.both([(4, 14), (3, 8), (9, 9), (11, 3), (18, 3), (21, 8), (28, 7), (29, 13), (24, 17), (10, 16)], SILVER, over=0.6, hard=0.7)
    p.dot(13, 10, 0.9)
    p.dot(19, 10, 0.9)
    p.line([(13, 14), (16, 12.6), (19, 14)], BLACK, 1.1, shake=0)


@part("bird", 14, 8, (7, 4))
def bird(p):
    p.line([(1, 3), (4, 1.5), (7, 5), (10, 1.5), (13, 3)], BLACK, 1.3)


@part("sky", 128, 13, (0, 0))
def sky(p):
    p.fill([(-2, -3), (130, -3), (130, 8), (90, 9), (40, 7), (-2, 9)], SKY, angle=80, gap=2.6, hard=0.8, over=3, straight=True)


@part("dark", 128, 26, (0, 0))
def dark(p):
    p.fill([(-2, -3), (130, -3), (130, 18), (90, 21), (40, 17), (-2, 20)], NAVY, angle=78, gap=2.6, hard=0.88, over=4, straight=True)


@part("grass", 128, 16, (0, 6))
def grass(p):
    p.fill([(-2, 6), (30, 5), (70, 7), (130, 5), (130, 13), (-2, 13)], GRASS, angle=8, gap=2.8, hard=0.8, over=1, straight=True)
    x = 0.0
    while x < 128:
        p.line([(x, 9), (x + p.r.uniform(-1.5, 2.5), p.r.uniform(1, 5))], GREEN, 1.4, shake=0)
        x += p.r.uniform(2.5, 6.5)


@part("wet", 128, 16, (0, 6))
def wet(p):
    p.fill([(-2, 7), (130, 6), (130, 14), (-2, 14)], GREEN, angle=8, gap=2.8, hard=0.8, over=1, straight=True)
    for x in (14, 58, 101):
        p.both(p.blob(x, 10, 9, 2.6), BLUE, w=1.0)


# ================================================================ everything else

@part("lantern0", 18, 24, (9, 12))
def lantern0(p):
    p.both([(3, 4), (15, 3), (13, 17), (5, 17)], ORANGE, straight=True, w=1.3)
    p.line([(9, 13), (9, 8)], YELLOW, 4)
    p.line([(9, 18), (8, 23)], BROWN, 1.0)


@part("lantern1", 18, 24, (9, 12))
def lantern1(p):
    p.both([(3, 4), (15, 3), (13, 17), (5, 17)], YELLOW, straight=True, w=1.3)
    p.dot(7, 9, 0.9)
    p.dot(11, 9, 0.9)
    p.line([(6, 12), (9, 14), (12, 12)], BLACK, 1.0, shake=0)


@part("lantern2", 18, 24, (9, 12))
def lantern2(p):
    p.both([(3, 4), (15, 3), (13, 17), (5, 17)], PINK, straight=True, w=1.3)
    p.line([(9, 13), (9, 8)], YELLOW, 4)
    p.line([(9, 18), (10, 23)], BROWN, 1.0)


@part("goat", 40, 34, (20, 32))
def goat(p):
    # she knows
    for x in (17, 22, 29, 34):
        p.line([(x, 22), (x, 31)], BLACK, 1.6)
        p.line([(x - 1, 31), (x + 1.5, 31)], BLACK, 2.0, shake=0)
    p.both(p.blob(26, 19, 12, 7), WHITE)
    p.line([(37, 15), (39, 10)], BLACK, 1.6)
    p.both(p.blob(11, 13, 9, 7.5), WHITE)
    for l in (((7, 7), (4, 2), (9, 1)), ((14, 6), (15, 1), (20, 2))):
        p.line(l, BROWN, 2.2)
    for x in (8, 14.5):  # eyes half shut
        p.line([(x - 2.4, 11), (x + 2.2, 11)], BLACK, 1.4, shake=0)
        p.dot(x - 0.6, 12.6, 0.9)
    p.line([(5, 16), (10, 18), (16, 15), (17.4, 13.4)], BLACK, 1.3, shake=0.1)
    p.line([(10, 20), (9, 25)], SILVER, 2.4)


@part("foot", 96, 118, (0, 0))
def foot(p):
    # it wouldn't go on the paper. This is one of its feet
    p.both([(16, -4), (20, 40), (14, 74), (22, 96), (78, 96), (80, 70), (74, 38), (84, -4)], SILVER)
    for x in (18, 38, 58):
        p.both([(x - 3, 84), (x - 12, 104), (x - 14, 114), (x + 10, 113), (x + 18, 90)], SILVER)
        p.both([(x - 14, 106), (x - 19, 115), (x - 6, 114)], WHITE, straight=True)
    for x, y in ((28, 20), (50, 34), (36, 56), (60, 62), (46, 80), (66, 14), (30, 74)):
        p.fill(p.blob(x, y, 7, 4), GREEN, gap=2.0)
    p.line([(24, 46), (32, 50), (44, 46), (54, 50), (68, 46)], GREY, 1.4)
    for x, y in ((40, 8), (62, 44)):  # there are trees on it
        p.line([(x, y + 12), (x, y + 4)], BROWN, 2.2)
        p.both(p.blob(x, y, 6, 5.5), GREEN, w=1.1)


@part("star", 18, 18, (9, 9))
def star(p):
    pts = []
    for i in range(10):
        a, k = math.radians(-90 + i * 36), 7.6 if i % 2 == 0 else 3.3
        pts.append((9 + math.cos(a) * k, 9 + math.sin(a) * k))
    p.both(pts, YELLOW, straight=True, w=1.2)


@part("spark", 9, 9, (4, 4))
def spark(p):
    p.line([(4.5, 1), (4.5, 8)], YELLOW, 1.5, shake=0)
    p.line([(1, 4.5), (8, 4.5)], YELLOW, 1.5, shake=0)


@part("gold", 34, 20, (17, 18))
def gold(p):
    p.both([(1, 18), (8, 8), (16, 3), (25, 8), (33, 18)], GOLD, w=1.3)
    for x, y in ((9, 14), (16, 8), (22, 13), (27, 16), (15, 16)):
        p.line(p.blob(x, y, 2.6, 2.4), TAN, 1.1, closed=True)
    p.dot(20, 6, 1.6, RED)


@part("egg", 20, 24, (10, 22))
def egg(p):
    p.both([(10, 2), (4, 9), (3, 16), (10, 22), (17, 16), (16, 9)], SAND)
    for x, y in ((8, 9), (13, 13), (7, 16)):
        p.dot(x, y, 1.6, SHINE)


@part("ball", 16, 16, (8, 14))
def ball(p):
    p.both(p.blob(8, 8, 6, 6), RED)
    p.line([(3, 6), (8, 9), (13, 6)], WHITE, 1.4)


@part("flat", 44, 18, (22, 16))
def flat(p):
    # whatever it was, it's stopped
    p.both([(14, 14), (15, 8), (30, 8), (31, 14)], BLUE, straight=True, w=1.3)
    p.line([(31, 10), (41, 9), (42, 5)], BLACK, 1.5, straight=True)
    p.line([(31, 13), (41, 14), (42, 10)], BLACK, 1.5, straight=True)
    p.line([(20, 8), (19, 2)], BLACK, 1.5)
    p.line([(25, 8), (27, 2)], BLACK, 1.5)
    p.both(p.blob(8, 11, 7, 6), 27)
    for x in (5, 10.5):
        p.line([(x - 1.6, 7.6), (x + 1.6, 10.8)], BLACK, 1.1, shake=0)
        p.line([(x + 1.6, 7.6), (x - 1.6, 10.8)], BLACK, 1.1, shake=0)
    p.line([(4, 14), (8, 13), (12, 14)], BLACK, 1.1, shake=0)


@part("house", 36, 40, (18, 38))
def house(p):
    p.line([(26, 12), (26, 5)], BRICK, 3.4, shake=0)
    p.line([(26, 4), (29, 1), (27, 0), (33, -1)], SILVER, 1.4)
    p.both([(6, 20), (30, 20), (29, 38), (7, 38)], SAND, straight=True)
    p.both([(2, 21), (18, 6), (34, 21)], RED, straight=True)
    p.both([(15, 38), (15, 28), (21, 28), (21, 38)], BROWN, straight=True, w=1.2)
    p.both([(9, 24), (13, 24), (13, 28), (9, 28)], SKY, straight=True, w=1.0)
    p.both([(23, 24), (27, 24), (27, 28), (23, 28)], SKY, straight=True, w=1.0)


@part("flower0", 14, 22, (7, 20))
def flower0(p):
    p.line([(7, 20), (7, 9)], GREEN, 1.5)
    p.line([(7, 16), (11, 13)], GREEN, 1.5)
    for i in range(6):
        a = i * 1.047
        p.dot(7 + math.cos(a) * 3.6, 6 + math.sin(a) * 3.6, 1.7, PINK)
    p.dot(7, 6, 1.7, YELLOW)


@part("flower1", 14, 22, (7, 20))
def flower1(p):
    p.line([(7, 20), (6, 8)], GREEN, 1.5)
    p.line([(6, 15), (2, 12)], GREEN, 1.5)
    p.both([(2, 8), (2, 1), (5, 4), (7, 1), (9, 4), (12, 1), (11, 8), (7, 10)], RED, straight=True, w=1.1)


@part("sandwich", 16, 12, (8, 6))
def sandwich(p):
    p.both([(1, 10), (8, 1), (15, 10)], WHITE, straight=True, w=1.2)
    p.line([(2, 9), (14, 9)], LIME, 1.8)
    p.line([(4, 7), (12, 7)], PINK, 1.4)


@part("canopy", 58, 44, (56, 42))
def canopy(p):
    # a wing, held out over somebody
    p.both([(56, 40), (52, 16), (34, 3), (14, 8), (2, 24), (10, 21), (16, 27), (24, 21), (31, 28), (39, 22), (46, 31)], WING, straight=True)
    for t in ((14, 9), (16, 26), (31, 27), (34, 4)):
        p.line([(54, 30), t], BLACK, 1.1)


@part("rain", 128, 90, (0, 0))
def rain(p):
    for y in range(0, 90, 11):
        x = p.r.uniform(-4, 6) + (y % 2) * 5
        while x < 130:
            p.line([(x, y + p.r.uniform(0, 4)), (x - 2, y + p.r.uniform(6, 9))], BLUE if p.r.random() < 0.7 else SKY, 1.2, shake=0)
            x += p.r.uniform(8, 13)


@part("zap", 18, 34, (9, 0))
def zap(p):
    p.both([(9, 0), (3, 16), (9, 15), (5, 32), (16, 11), (10, 12), (15, 0)], YELLOW, straight=True, w=1.2)


@part("shine", 96, 80, (48, 40))
def shine(p):
    # lines coming off it, because it's glowing
    for i in range(16):
        a = i * 0.3927 + 0.1
        p.line([(48 + math.cos(a) * 36, 40 + math.sin(a) * 29), (48 + math.cos(a) * 46, 40 + math.sin(a) * 38)], YELLOW, 1.9)


@part("puff", 60, 22, (30, 11))
def puff(p):
    p.line([(3, 16), (6, 8), (15, 9), (20, 3), (30, 4), (34, 9), (44, 5), (52, 9), (56, 16), (44, 19), (30, 17), (16, 20), (4, 17)], SKY, 2.0)
    p.line([(18, 13), (26, 11), (34, 14)], SKY, 1.6)


@part("isle", 50, 40, (25, 14))
def isle(p):
    p.both([(3, 13), (47, 12), (38, 24), (30, 27), (25, 38), (18, 26), (9, 22)], MUD, straight=True)
    p.both([(2, 13), (10, 9), (25, 8), (40, 9), (48, 13), (36, 15), (14, 15)], GRASS)
    p.line([(36, 10), (36, 5)], BROWN, 2)
    p.both(p.blob(36, 4, 5, 4), GREEN, w=1.1)


@part("bed", 44, 20, (22, 18))
def bed(p):
    # a nest. It's a bed, really
    for i in range(7):
        y = 7 + i * 1.7
        p.line([(3 + i * 0.8, y), (12, y + 2.5), (30, y + 2), (41 - i * 0.8, y - 0.5)], TAN if i % 2 else BROWN, 1.6, shake=0.8)


@part("squiggle", 10, 11, (0, 0))
def squiggle(p):
    p.line([(1, 6), (3, 3), (4, 8), (6, 3), (7, 8), (9, 5)], INK, 1.35, hard=1.5, shake=0.2)


# ================================================================ and names, in his best writing

LETTERS = {
    "A": [[(1, 9), (3.5, 1), (6, 9)], [(2, 6), (5.3, 6)]], "B": [[(1, 1), (1, 9)], [(1, 1), (5, 2.6), (1.4, 4.8)], [(1.4, 4.8), (6, 7), (1, 9)]],
    "C": [[(6, 2), (3, 1), (1, 5), (3, 9), (6, 8)]], "D": [[(1, 1), (1, 9)], [(1, 1), (6, 5), (1, 9)]],
    "E": [[(6, 1), (1, 1), (1, 9), (6, 9)], [(1, 5), (5, 5)]], "F": [[(6, 1), (1, 1), (1, 9)], [(1, 5), (5, 5)]],
    "G": [[(6, 2), (3, 1), (1, 5), (3, 9), (6, 8), (6, 5.5), (4, 5.5)]], "H": [[(1, 1), (1, 9)], [(6, 1), (6, 9)], [(1, 5), (6, 5)]],
    "I": [[(3, 1), (3, 9)]], "J": [[(5, 1), (5, 7), (3, 9), (1, 7.5)]], "K": [[(1, 1), (1, 9)], [(6, 1), (1.4, 5), (6, 9)]],
    "L": [[(1, 1), (1, 9), (6, 9)]], "M": [[(1, 9), (1.4, 1), (4, 5.5), (6.6, 1), (7, 9)]], "N": [[(1, 9), (1, 1), (6, 9), (6, 1)]],
    "O": [[(3.5, 1), (1, 5), (3.5, 9), (6, 5), (3.5, 1)]], "P": [[(1, 9), (1, 1)], [(1, 1), (6, 3), (1.2, 5.4)]],
    "Q": [[(3.5, 1), (1, 5), (3.5, 9), (6, 5), (3.5, 1)], [(4, 7), (6.6, 9.6)]], "R": [[(1, 9), (1, 1)], [(1, 1), (6, 3), (1.2, 5.2)], [(2, 5.2), (6, 9)]],
    "S": [[(6, 2), (3, 1), (1.4, 3), (5.4, 6.4), (4, 9), (1, 8)]], "T": [[(0.6, 1), (6.4, 1)], [(3.5, 1), (3.5, 9)]],
    "U": [[(1, 1), (1.2, 7), (3.5, 9), (5.8, 7), (6, 1)]], "V": [[(1, 1), (3.5, 9), (6, 1)]], "W": [[(1, 1), (2.2, 9), (4, 4), (5.8, 9), (7, 1)]],
    "X": [[(1, 1), (6, 9)], [(6, 1), (1, 9)]], "Y": [[(1, 1), (3.5, 5)], [(6, 1), (3, 9)]], "Z": [[(1, 1), (6, 1), (1, 9), (6, 9)]],
    "0": [[(3.5, 1), (1, 5), (3.5, 9), (6, 5), (3.5, 1)], [(5, 3), (2, 7)]], "1": [[(1.6, 3), (3.4, 1), (3.4, 9)]], "2": [[(1, 3), (3.5, 1), (5.6, 3), (1, 9)], [(1, 9), (6, 9)]],
    "3": [[(1, 1.4), (5.4, 2.6), (2.6, 4.8)], [(2.6, 4.8), (6, 7), (1, 9)]], "4": [[(4.6, 9), (4.6, 1), (1, 6), (6.4, 6)]], "5": [[(6, 1), (1.6, 1), (1.4, 4.6), (5.6, 6), (4, 9), (1, 8.4)]],
    "6": [[(5, 1), (1.4, 5), (2, 8.6), (5.4, 7.6), (4.4, 5), (1.6, 6)]], "7": [[(1, 1), (6, 1), (2.6, 9)]], "8": [[(3.5, 1), (1.4, 3), (5.6, 6.8), (3.5, 9), (1.4, 6.8), (5.6, 3), (3.5, 1)]],
    "9": [[(5.6, 4), (3, 5), (1.4, 3), (3.6, 1), (5.6, 3), (5, 9)]], "-": [[(1.4, 5), (5, 5)]], "?": [[(1, 2.6), (3.5, 1), (5.6, 3), (3.4, 5), (3.4, 6.6)], [(3.3, 9), (3.5, 9)]],
    "'": [[(2.4, 0.6), (2, 3)]], ".": [[(2, 8.6), (2.4, 9)]],
}
CORNERS = set("AEFHIKLMNTVWXYZ147-")


def letter(c):
    def draw(p):
        for l in LETTERS[c]:
            p.line(l, INK, 1.35, hard=1.5, shake=0.25, straight=c in CORNERS)
    return draw


for _c in LETTERS:
    PARTS["_" + _c] = (9 if _c in "MW" else 4 if _c in "'." else 5 if _c in "I1" else 8, 11, (0, 0), letter(_c))


def render(name, size=1.0, seed=None):
    w, h, at, f = PARTS[name]
    p = Page(math.ceil(w * size), math.ceil(h * size), seed if seed is not None else sum(ord(c) * (i + 3) for i, c in enumerate(name)), size)
    f(p)
    return p.px, (round(at[0] * size), round(at[1] * size))


def picture(px, dyn=STAND_IN, scale=4, paper=(255, 252, 245)):
    from PIL import Image
    im = np.zeros((*px.shape, 3), np.uint8)
    im[:] = paper
    for b in np.unique(px):
        if b:
            im[px == b] = rgb(int(b), dyn)
    return Image.fromarray(im).resize((px.shape[1] * scale, px.shape[0] * scale), Image.NEAREST)


# where you'd sit on each of them, more or less
SEAT = {"nightglide": (46, 49), "cinderhorn": (48, 45), "tidewyrm": (47, 51), "rimeback": (47, 62), "twinstorm": (54, 54), "thornquill": (48, 48),
        "duneskate": (48, 48), "mirehood": (58, 54), "lumenmoth": (44, 57)}
SIZES = (("", 0.84), ("_s", 0.58), ("_t", 0.4))


def everything():
    """All of it, at the sizes it's wanted in."""
    for name in PARTS:
        if name in DRAGONS:
            for more, size in SIZES:
                yield name + more, *render(name, size)
        else:
            yield name, *render(name)
    for name, more, size in (("goat", "_b", 1.7), ("me_stand", "_s", 0.66), ("me_cheer", "_s", 0.66), ("me_ride", "_s", 0.8), ("egg", "_b", 1.5), ("lantern0", "_s", 0.7), ("lantern2", "_s", 0.7)):
        yield name + more, *render(name, size)


def write(path):
    out = io.BytesIO()
    out.write(b"CRAYON1")
    for d in DRAGONS:
        for coat in COATS[d]:
            out.write(bytes(coat))
        for _, size in SIZES:
            out.write(struct.pack(">bb", *(round((SEAT[d][i] - PARTS[d][2][i]) * size) for i in (0, 1))))
    parts = list(everything())
    out.write(struct.pack(">H", len(parts)))
    for name, px, at in parts:
        n = name.encode()
        out.write(struct.pack(">H", len(n)) + n + struct.pack(">BBhh", px.shape[1], px.shape[0], *at) + px.tobytes())
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f, gzip.GzipFile("", "wb", 9, f, 0) as z:  # no name and no date in it, so it only changes when he does
        z.write(out.getvalue())
    print(len(parts), "parts,", os.path.getsize(path), "bytes")


def dress(kind, coat, jumper=RED, hair=BROWN):
    return {k: MAP[c] for k, c in zip((MAIN, WING, SHINE, BELLY, JUMPER, HAIR), (*COATS[kind][coat], jumper, hair))}


def sheet(path, pics, cols=3):
    from PIL import Image
    W, H = max(i.width for i in pics) + 12, max(i.height for i in pics) + 12
    out = Image.new("RGB", (W * cols, H * -(-len(pics) // cols)), (120, 120, 120))
    for k, i in enumerate(pics):
        out.paste(i, ((k % cols) * W + 6, (k // cols) * H + 6))
    out.save(path)


if __name__ == "__main__":
    a = argparse.ArgumentParser()
    a.add_argument("--sheet")
    a.add_argument("--size", type=float, default=1.0)
    a.add_argument("--coats", action="store_true")
    a.add_argument("names", nargs="*")
    o = a.parse_args()
    if o.sheet and o.coats:
        sheet(o.sheet, [picture(render(n, o.size)[0], dress(n, c), 3) for n in o.names or DRAGONS for c in range(5)], 5)
    elif o.sheet:
        sheet(o.sheet, [picture(render(n, o.size)[0], dress(n, 0) if n in COATS else STAND_IN) for n in o.names or list(PARTS)])
    else:
        write(os.path.normpath(OUT))

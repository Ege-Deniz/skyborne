"""
Draws the Elder: model, skin, glow and its one slow animation. The game shows it at four times this size, so it is about
sixty blocks long.

    python3 -I tools/gen_elder.py

Long and whale-like, four wings that move one pair after the other, trailing whiskers, a pale grooved throat, and a small
wood growing on the moss along its back, with a few stones of somebody's old lookout still standing in it.
"""
import math, os, random, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from dragonkit import Model, kf, loop, merge, mix, shade, wave, write_json
from gen_dragons import ROOT, Base, chain

L = 12.0  # seconds in one slow wingbeat


def model():
    m = Model("elder", tex=512)
    m.bone("root", None, [0, 0, 0])
    m.bone("body", "root", [0, 14, 0])
    # the trunk, in three overlapping barrels so it swells in the middle
    m.cube("body", [-11, 4, -34], [22, 19, 26], "hide", part=0)
    m.cube("body", [-13, 2, -12], [26, 23, 32], "hide", part=1)
    m.cube("body", [-10, 5, 18], [20, 17, 18], "hide", part=2)
    m.cube("body", [-9, 1, -32], [18, 4, 30], "belly")
    m.cube("body", [-10, 0, -10], [20, 3, 30], "belly")
    # moss along the back, in steps
    m.cube("body", [-10, 22, -30], [20, 2, 24], "moss")
    m.cube("body", [-11, 24, -10], [22, 2, 28], "moss")
    m.cube("body", [-8, 25.5, -6], [15, 2, 18], "moss")
    m.cube("body", [-8, 21, 18], [16, 2, 15], "moss")
    # the wood
    rng = random.Random(41)
    for x, z, h, s, base in [(-5, -22, 7, 7, 24), (4, -15, 9, 8, 24), (-6, -3, 10, 9, 27), (3, 3, 13, 10, 27), (-4, 11, 9, 8, 27), (6, 13, 7, 7, 26),
                             (-2, 23, 6, 6, 23), (5, -26, 5, 5, 24), (-9, 6, 5, 5, 26), (8, -4, 6, 6, 26)]:
        m.cube("body", [x - 1, base, z - 1], [2, h, 2], "bark")
        m.cube("body", [x - s / 2, base + h - 2, z - s / 2], [s, s * 0.6, s], "leaf", tint=rng.random())
        m.cube("body", [x - s / 2 + 1.5, base + h - 2 + s * 0.55, z - s / 2 + 1], [s - 3, 2, s - 3], "leaf", tint=rng.random())
    # what's left of a lookout
    m.cube("body", [-9, 24, -17], [3, 9, 3], "stone")
    m.cube("body", [-9, 24, -10], [3, 6, 3], "stone")
    m.cube("body", [-9, 33, -17], [3, 2, 7], "stone")
    # plates down the spine where the moss gives out
    for i, z in enumerate((-33, -28)):
        m.cube("body", [-1, 23, z], [2, 5 - i, 4], "plate")

    chain(m, ["neck", "neck2", "neck3"], "body", [
        ([0, 14, -32], [([-9, 5, -46], [18, 17, 15], "hide"), ([-7, 3, -46], [14, 4, 15], "belly"), ([-1, 22, -44], [2, 4, 9], "plate")], [4, 0, 0]),
        ([0, 14, -45], [([-7.5, 6, -58], [15, 15, 14], "hide"), ([-6, 4, -58], [12, 4, 14], "belly"), ([-1, 21, -56], [2, 4, 8], "plate")], [4, 0, 0]),
        ([0, 14, -57], [([-6.5, 7, -68], [13, 13, 12], "hide"), ([-5, 5.5, -68], [10, 3, 12], "belly"), ([-1, 20, -66], [2, 3, 7], "plate")], [-2, 0, 0]),
    ])
    m.bone("head", "neck3", [0, 14, -67], [-4, 0, 0])
    m.cube("head", [-8, 8, -82], [16, 13, 16], "hide")
    m.cube("head", [-6.5, 8, -97], [13, 8, 16], "hide")
    m.cube("head", [-5, 14, -92], [10, 4, 12], "hide")
    m.cube("head", [-6, 7, -96], [12, 1, 28], "tooth")
    m.pair("head", [7.6, 12, -80], [1, 5, 6], "eye")
    m.pair("head", [6.5, 17, -82], [3, 3, 10], "plate")                                    # heavy brow
    m.pair("head", [4, 19, -70], [4, 4, 14], "horn", pivot=[6, 20, -70], rot=[24, 16, 0])  # horns sweep back in two lengths
    m.pair("head", [8, 25, -58], [3, 3, 16], "horn", pivot=[8, 26, -58], rot=[34, 6, 0])
    m.pair("head", [7, 10, -70], [3, 3, 13], "horn", pivot=[8, 11, -70], rot=[4, 28, 0])
    m.bone("jaw", "head", [0, 8, -72], [5, 0, 0])
    m.cube("jaw", [-6, 4, -95], [12, 3, 26], "belly")
    # whiskers, two long ones each side
    for side, sx in (("right", 1), ("left", -1)):
        prev = "head"
        for i in range(4):
            name = f"{side}_whisker{i + 1}"
            z = -93 + i * 13
            m.bone(name, prev, [sx * 6.5, 10, z], [0, sx * (16 if i == 0 else -4), 0])
            w = 2 if i < 2 else 1
            m.cube(name, [sx * 6.5 - w / 2, 9.5, z], [w, w, 13], "whisker", last=i == 3)
            prev = name

    names = [f"tail{i}" for i in range(1, 8)]
    segs, z, w, h = [], 34, 17, 14
    for i in range(7):
        cubes = [([-w / 2, 14 - h / 2, z], [w, h, 17], "hide"), ([-1, 14 + h / 2, z + 2], [2, max(2, 5 - i // 2), 11], "plate")]
        if i < 4:
            cubes.append(([-w / 2 + 1.5, 13 - h / 2, z], [w - 3, 2, 17], "belly"))
        if i == 6:  # a broad pale fluke
            cubes += [([1, 13.5, z + 4], [30, 1, 26], "fin_flat"), ([-31, 13.5, z + 4], [30, 1, 26], "fin_flat", {"mirrored": True})]
        segs.append(([0, 14, z], cubes))
        z += 15.5
        w, h = max(3, round(w * 0.78)), max(3, round(h * 0.78))
    chain(m, names, "body", segs)

    # two pairs of wings; the back pair is smaller
    for pre, (px, py, pz), a, b, da, db in (("fore", (11, 19, -22), 50, 48, 40, 34), ("hind", (10, 17, 14), 34, 32, 28, 24)):
        r, rt = f"{pre}_right", f"{pre}_right_tip"
        m.bone(r, "body", [px, py, pz])
        m.cube(r, [px, py - 2, pz - 2], [a, 4, 4], "wingbone")
        m.cube(r, [px, py, pz + 1], [a, 1, da], "membrane", fingers=3)
        m.bone(rt, r, [px + a, py, pz])
        m.cube(rt, [px + a, py - 1, pz - 1], [b, 2, 2], "wingbone")
        m.cube(rt, [px + a, py, pz], [b, 1, db], "membrane", part="outer", fingers=4)
        m.mirror_bone(r, f"{pre}_left", "body")
        m.mirror_bone(rt, f"{pre}_left_tip", f"{pre}_left")
    return m, names


class Paint(Base):
    p = dict(hide=(74, 88, 118), dark=(38, 46, 74), under=(110, 124, 148), belly=(206, 210, 206), membrane=(64, 72, 116), membrane_edge=(126, 134, 178),
             wingbone=(46, 54, 84), fin=(92, 104, 150), fin_edge=(176, 190, 220), fin_glow=(170, 200, 255), eye=(255, 226, 150), glow=(170, 205, 255),
             horn=(120, 112, 104), horn_tip=(224, 216, 196), plate=(58, 66, 96), pupil=True)

    def pattern(self, c, f, fx, fy, i, j, w, h, col):
        r = self.rng
        # old scars and barnacle-pale patches
        if f in ("east", "west", "up") and math.sin(i * 0.35 + j * 0.21 + c.origin[2]) > 0.93:
            col = mix(col, self.p["belly"], 0.35)
        if f in ("east", "west") and h > 8:
            # a river of stars along each flank
            band = 0.42 + 0.1 * math.sin((i + c.origin[2]) * 0.16)
            d = abs(fy - band)
            if d < 0.16 and r.random() < 0.10 - d * 0.45:
                g = (255, 250, 230) if r.random() < 0.25 else self.p["glow"]
                return g, g
            if d < 0.1:
                col = mix(col, (96, 116, 166), 0.35)
        return col, None

    def style_belly(self, c, f, fx, fy, i, j, w, h):
        # long throat grooves, like a whale's
        if f in ("up", "down"):
            k = 0.78 if i % 3 == 0 else 1.0
        else:
            k = 0.8 if j % 3 == 0 else 1.0
        return shade(self.p["belly"], k * self.noise(0.05))

    def style_moss(self, c, f, fx, fy, i, j, w, h):
        if f not in ("up", "down") and j == h - 1 and self.rng.random() < 0.45:
            return (0, 0, 0, 0)
        t = 0.5 + 0.5 * math.sin(i * 0.7 + math.sin(j * 0.5) * 2)
        col = mix((66, 104, 60), (112, 146, 74), t * 0.7 + self.rng.random() * 0.3)
        if f == "up" and self.rng.random() < 0.03:
            return self.rng.choice([(236, 214, 120), (232, 236, 240), (214, 150, 190)])
        return shade(col, self.noise(0.06))

    def style_bark(self, c, f, fx, fy, i, j, w, h):
        return shade((86, 66, 52), (0.85 if i % 2 else 1.0) * self.noise(0.08))

    def style_leaf(self, c, f, fx, fy, i, j, w, h):
        base = mix((58, 98, 64), (120, 150, 70), c.data["tint"])
        if self.rng.random() < 0.07 and f != "up":
            return (0, 0, 0, 0)
        return shade(base, (1.12 if f == "up" else 0.8 if f == "down" else 1.0 - fy * 0.2) * self.noise(0.14))

    def style_stone(self, c, f, fx, fy, i, j, w, h):
        k = 0.78 if j % 3 == 2 else 1.0
        col = (150, 160, 176) if self.rng.random() > 0.2 else (96, 124, 88)
        return shade(col, k * self.noise(0.08))

    def style_whisker(self, c, f, fx, fy, i, j, w, h):
        if c.data.get("last"):
            return shade(self.p["glow"], 0.95), self.p["glow"]
        return shade(self.p["horn_tip"], 0.85 * self.noise(0.05))

    def style_eye(self, c, f, fx, fy, i, j, w, h):
        if f not in ("east", "west"):
            return shade(self.p["dark"], 0.8)
        d = math.hypot((fx - 0.5) * 1.1, fy - 0.55)
        if fy < 0.2:
            return shade(self.p["dark"], 0.7)  # a heavy lid
        if d < 0.17:
            return (24, 22, 34), (40, 36, 50)
        return shade(self.p["eye"], 1.1 - d * 0.5), self.p["eye"]

    def membrane_pattern(self, c, f, fx, fy, i, j, w, h, col):
        if self.rng.random() < 0.012:
            return shade(self.p["glow"], 0.95), self.p["glow"]
        if self.rng.random() < 0.02:
            return mix(col, self.p["membrane_edge"], 0.5)
        return col


def flap(pre, phase, amp):
    out = {}
    for side, s in (("right", 1), ("left", -1)):
        out[f"{pre}_{side}"] = {"rotation": wave(L, s * amp, 2, phase, base=[0, 0, s * 5], steps=16)}
        out[f"{pre}_{side}_tip"] = {"rotation": wave(L, s * amp * 1.25, 2, phase + 0.13, steps=16)}  # the tips follow late
    return out


def animation(tails):
    bones = merge(
        {"body": {"position": wave(L, 1.6, 1, 0.3, steps=16), "rotation": wave(L, 1.2, 0, 0.1, steps=16)}},
        {n: {"rotation": [None, wave(L, 2.2, 1, 0.1 + i * 0.12, steps=16)][1]} for i, n in enumerate(("neck", "neck2", "neck3"))},
        {"head": {"rotation": wave(L, 3, 1, 0.5, steps=16)},
         "jaw": {"rotation": kf((0, [0, 0, 0]), (L * 0.4, [3, 0, 0]), (L * 0.6, [6, 0, 0]), (L, [0, 0, 0]))}},
        {n: {"rotation": wave(L, 3 + i * 0.9, 0, 0.15 + i * 0.1, steps=16)} for i, n in enumerate(tails)},
        flap("fore", 0.0, 17), flap("hind", 0.22, 14),
        {f"{s}_whisker{i}": {"rotation": wave(L / 2, 3 + i * 1.5, 0 if i % 2 else 1, 0.14 * i + (0.3 if s == "left" else 0), steps=8)} for s in ("right", "left") for i in range(1, 5)},
    )
    # whiskers use half the length so they sway twice per beat; repeat their keys for the second half
    for name, ch in bones.items():
        if "whisker" in name:
            for channel in ch.values():
                for t, v in list(channel.items()):
                    channel[f"{float(t) + L / 2:g}"] = v
    return {"format_version": "1.8.0", "animations": {"animation.dragon.drift": loop(L, bones)}}


if __name__ == "__main__":
    m, tails = model()
    used = m.layout()
    geo = m.geo_json()
    geo["minecraft:geometry"][0]["description"].update(visible_bounds_width=60, visible_bounds_height=30)
    write_json(os.path.join(ROOT, "geckolib", "models", "entity", "dragon_elder.geo.json"), geo)
    write_json(os.path.join(ROOT, "geckolib", "animations", "entity", "dragon_elder.animation.json"), animation(tails))
    p = Paint(m, seed=99)
    p.paint()
    p.write(os.path.join(ROOT, "textures", "entity"), "dragon_elder")
    print("elder:", len(m.bones), "bones,", sum(len(b.cubes) for b in m.bones), "cubes, texture rows", used, "of", m.tex)

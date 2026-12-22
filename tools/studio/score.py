"""
Music and sound for the trailer: the Elder's tune again, on the mod's own instruments, with every cut on a beat.

    python3 tools/studio/score.py <out.wav>          (cut.py calls it)

The mod's own sound files do the rest: wings, calls, the lanterns going up, and what lives under everything.
"""
import os, subprocess, sys
import numpy as np
ROOT = os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", ".."))
sys.path.insert(0, os.path.join(ROOT, "tools"))
import gen_sounds as G                                   # noqa: E402
from gen_sounds import Desk, play, SR, secs              # noqa: E402

BEAT = 0.75
# scene, how many beats it's on for, seconds into the footage it starts
CUT = [("hand", 6, 0.0), ("key", 6, 0.3), ("pip", 4, 0.1), ("village", 5, 0.1), ("goats", 4, 0.4), ("hatchling", 3, 0.3), ("fetch", 3, 0.3),
       ("shelter", 6, 0.05), ("crossing", 5, 0.1), ("elder", 5, 0.3), ("lights", 10, 0.3)]
TITLE = 8                                                # beats of the name, over the last of the lanterns
DARK, STING, END = 1.1, 3.0, 1.6                         # then a second of nothing, then not nothing


def starts():
    out, b = {}, 0
    for name, beats, _ in CUT:
        out[name] = b * BEAT
        b += beats
    out["title"] = b * BEAT
    out["hollow"] = (b + TITLE) * BEAT + DARK
    out["end"] = out["hollow"] + STING + END
    return out


def clip(name):
    """One of the mod's own sounds."""
    f = os.path.join(ROOT, "src/main/resources/assets/skyborne/sounds", name + ".ogg")
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", f, "-f", "f32le", "-ac", "1", "-ar", str(SR), "-"], capture_output=True, check=True).stdout
    return np.frombuffer(raw, np.float32).astype(float)


def bed(rng, seconds, low, high, swell=0.3):
    """Air, or water, or rain: noise between two pitches that comes and goes a little."""
    n = secs(seconds)
    f = np.fft.rfftfreq(n, 1 / SR)
    x = np.fft.irfft(np.fft.rfft(rng.standard_normal(n)) * np.exp(-(np.log((f + 1) / np.sqrt(low * high)) / np.log(high / low)) ** 2 * 3), n)
    t = np.arange(n) / SR
    x = x / np.abs(x).max() * (1 - swell + swell * np.sin(t * 1.7 + 1) * np.sin(t * 0.6))
    e = min(secs(0.25), n // 3)
    x[:e] *= np.linspace(0, 1, e)
    x[-e:] *= np.linspace(1, 0, e)
    return x


def score():
    rng, at = np.random.default_rng(12), starts()
    d = Desk(at["end"])
    b = lambda n: n * BEAT
    ch = {"D": (38, [57, 62, 66]), "G": (43, [55, 59, 62]), "F#m": (42, [57, 61, 66]), "Bm": (47, [54, 59, 62]), "Em": (40, [55, 59, 64]), "A": (45, [57, 61, 64])}
    tune = [(0, 74, 2), (2, 81, 1), (3, 79, 3), (6, 78, 2), (8, 76, 1), (9, 74, 3), (12, 71, 2), (14, 78, 1), (15, 76, 3), (18, 69, 1), (19, 71, 1), (20, 73, 1), (21, 74, 3)]
    line = ["D", "G", "F#m", "Bm", "G", "Em", "A", "D"]

    # an empty hand: a few notes, not sure of themselves
    for k, (t, note) in enumerate(((0.5, 62), (1.5, 66), (2, 69), (3, 74), (4, 73), (4.5, 69), (5, 73), (5.5, 76))):
        d.put(play("pluck", note, 0.8), b(t), 0.22 + 0.025 * k, 0.35 + 0.05 * k)
    d.put(play("glass", 81, 1.6), b(4), 0.10, 0.6)
    d.put(play("choir", 57, 2.2), b(3), 0.10, 0.3)
    d.put(play("choir", 61, 2.0), b(3.4), 0.10, 0.7)

    def chords(first, names, full):
        for i, name in enumerate(names):
            t0, (bass, notes) = b(first + i * 3), ch[name]
            for k, note in enumerate([bass + 12, notes[0], notes[1], notes[2], notes[1] + 12, notes[0]]):
                d.put(play("pluck", note, 0.5), t0 + b(k / 2) + rng.uniform(0, 0.012), (0.36 if k == 0 else 0.22) * (1 + 0.15 * full), 0.3 + 0.06 * k)
            for j, note in enumerate([bass + 12] + notes):
                d.put(play("choir", note, b(2.9)), t0, (0.06, 0.09, 0.24)[full], 0.15 + 0.23 * j)
            d.put(play("horn", bass, b(2.7)), t0, (0.03, 0.07, 0.24)[full], 0.5)
            if full:
                d.put(play("string", bass, 0.3), t0, (0, 0.10, 0.36)[full], 0.45)
                d.put(big, t0, (0, 0.18, 0.7)[full], 0.5)
                for k in (1, 2):
                    d.put(tick, t0 + b(k), 0.09 * full, 0.62)

    big, tick = G.drum(rng, 60, 0.30, 1.0) * 0.6, G.drum(rng, 240, 0.05, 2.0) * 0.8
    # up: the tune, from here to the rain
    chords(6, line, 1)
    for t, note, long in tune:
        d.put(play("flute", note, b(long) * 0.96), b(6 + t), 0.36, 0.42)
        d.put(play("pluck", note, b(long)), b(6 + t), 0.18, 0.6)
        d.put(play("choir", note - 12, b(long) * 0.95), b(6 + t), 0.07, 0.5)
    # the rain: nearly nothing
    r0 = at["shelter"] / BEAT
    for t, note, long in ((0, 74, 2), (2, 69, 1), (3, 71, 2), (5, 73, 1)):
        d.put(play("glass", note, b(long) * 1.3), b(r0 + t), 0.20, 0.55)
        d.put(play("pluck", note - 12, b(long)), b(r0 + t), 0.18, 0.42)
    d.put(play("choir", 50, b(5.4)), b(r0 + 0.2), 0.10, 0.35)
    d.put(play("choir", 57, b(5.4)), b(r0 + 0.2), 0.09, 0.65)
    # everybody
    c0 = at["crossing"] / BEAT
    chords(c0, line, 2)
    for t, note, long in tune:
        d.put(play("choir", note - 12, b(long) * 0.98), b(c0 + t), 0.42, 0.55)
        d.put(play("choir", note, b(long) * 0.98), b(c0 + t), 0.18, 0.4)
        d.put(play("flute", note, b(long) * 0.96), b(c0 + t), 0.34, 0.35)
        d.put(play("pluck", note, b(long)), b(c0 + t), 0.34, 0.6)
        d.put(play("horn", note - 24, b(long) * 0.95), b(c0 + t), 0.16, 0.5)
    e0 = c0 + 24                                         # and the one who started it
    for k, note in enumerate((50, 57, 62, 66, 69, 74)):
        d.put(play("pluck", note, 1.6), b(e0 + k * 0.5), 0.30, 0.3 + 0.07 * k)
    d.put(play("glass", 86, 2.4), b(e0 + 3), 0.16, 0.6)
    d.put(play("choir", 50, b(3.4)), b(e0), 0.16, 0.4)
    d.put(play("choir", 62, b(3.4)), b(e0), 0.12, 0.6)
    music = np.stack([G.room(d.x[:, c], np.random.default_rng(7 + c), 3.0, 0.45, 3800) for c in (0, 1)], 1)[:d.n]
    music /= np.abs(music).max()

    # ---- what you'd hear if you were there
    s = Desk(at["end"])
    air = np.random.default_rng(3)
    s.put(bed(air, 4.6, 200, 900), 0, 0.10, 0.4)
    s.put(clip("dragon/rimeback_call1"), 2.35, 0.40, 0.62)
    for name, vol, lo, hi in (("key", 0.26, 120, 900), ("pip", 0.30, 200, 1800), ("village", 0.12, 120, 700), ("goats", 0.16, 160, 1000), ("crossing", 0.10, 140, 700), ("elder", 0.12, 90, 500), ("lights", 0.12, 140, 800)):
        beats = next(n for c, n, _ in CUT if c == name)
        s.put(bed(air, beats * BEAT + 0.2, lo, hi, 0.5), max(0, at[name] - 0.1), vol, 0.5)
    wing = [clip(f"dragon/flap{i}") for i in (1, 2, 3)]
    for k, t in enumerate((0.10, 0.88, 1.66)):
        s.put(wing[k % 3], at["key"] + t, 0.75 - 0.12 * k, 0.45)
    for k in range(8):
        s.put(wing[k % 3], at["crossing"] + 0.2 + k * 0.42 + air.uniform(0, 0.2), 0.22, air.uniform(0.2, 0.8))
    for k, t in enumerate((0.2, 1.0, 3.4, 4.2, 5.0)):
        s.put(wing[k % 3], at["lights"] + t, 0.42, 0.5)
    s.put(clip("dragon/nightglide_call1"), at["key"] + 2.1, 0.34, 0.45)
    s.put(clip("dragon/tidewyrm_call1"), at["pip"] + 1.0, 0.30, 0.35)
    s.put(clip("dragon/rimeback_call2"), at["goats"] + 2.2, 0.26, 0.6)
    small = clip("dragon/thornquill_call1")
    s.put(np.interp(np.arange(0, len(small), 1.55), np.arange(len(small)), small), at["hatchling"] + 1.35, 0.42, 0.42)      # small ones are higher
    s.put(clip("dragon/purr"), at["fetch"] + 1.5, 0.30, 0.5)
    wet = bed(air, 4.9, 900, 9000, 0.1) * 0.7 + bed(air, 4.9, 180, 700, 0.2) * 0.5
    s.put(wet, at["shelter"] - 0.2, 0.34, 0.5)
    drops = Desk(4.5)
    for _ in range(70):                                  # on the wing, over your head
        q = np.arange(secs(0.05)) / SR
        drops.put(np.sin(2 * np.pi * air.uniform(170, 420) * q * (1 - 2 * q)) * np.exp(-q * 90), air.uniform(0, 4.3), air.uniform(0.05, 0.22), air.uniform(0.25, 0.75))
    s.x[secs(at["shelter"]):secs(at["shelter"]) + drops.n] += drops.x[:max(0, s.n - secs(at["shelter"]))]
    for k, t in enumerate((0.16, 0.78, 1.40)):           # feet, and something woolly
        s.put(clip(f"item/ball{k + 1}"), at["fetch"] + t, 0.20, 0.5)
    s.put(clip("elder/song1"), at["elder"] + 0.2, 0.34, 0.4)
    s.put(clip("item/lantern1"), at["lights"] + 0.2, 0.30, 0.45)
    # underneath
    h = at["hollow"]
    s.put(bed(air, 3.2, 40, 160, 0.4), h - 0.1, 0.35, 0.5)
    s.put(clip("tyrant/roar"), h + 1.55, 1.0, 0.5)
    return music * 0.80 + s.x * 0.85


def main(out):
    x = score()
    x = x / np.abs(x).max() * 1.15                       # let the loud part be the loud part; only its very tips get rounded off
    x = np.where(np.abs(x) > 0.6, np.sign(x) * (0.6 + 0.3 * np.tanh((np.abs(x) - 0.6) / 0.3)), x)
    raw = (np.clip(x, -1, 1) * 32767).astype("<i2").tobytes()
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "s16le", "-ar", str(SR), "-ac", "2", "-i", "-", out], input=raw, check=True)
    print(out, round(len(x) / SR, 2), "s", {k: round(v, 2) for k, v in starts().items()})


if __name__ == "__main__":
    main(sys.argv[1])

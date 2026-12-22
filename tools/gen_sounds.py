"""
Every sound in Skyborne, made from nothing: no recordings, no samples. A dragon's voice here is a throat (a buzzing source
with jitter and growl) put through a moving set of resonances, plus breath and a room. Each species has its own numbers.

    python3 tools/gen_sounds.py            (needs NumPy, and Blender for writing mono OGG Vorbis)

Set BLENDER to its path if it isn't in /Applications.
"""
import json, os, subprocess, sys, tempfile, wave as wavefile
import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(HERE, "..", "src", "main", "resources", "assets", "skyborne")
OUT = os.path.join(ASSETS, "sounds")
BLENDER = os.environ.get("BLENDER", "/Applications/Blender.app/Contents/MacOS/Blender")
SR = 44100


# ------------------------------------------------------------------ parts
def curve(n, *pts):
    """A smooth line through (time 0..1, value) points."""
    t = np.linspace(0, 1, n)
    xs, ys = zip(*pts)
    raw = np.interp(t, xs, ys)
    k = max(1, n // 40)
    ker = np.hanning(k * 2 + 1)
    return np.convolve(np.pad(raw, k, mode="edge"), ker / ker.sum(), mode="valid")


def drift(n, rng, rate, amt):
    """Slow random wander, around zero."""
    pts = max(4, int(n / SR * rate) + 3)
    return np.interp(np.linspace(0, pts - 1, n), np.arange(pts), rng.standard_normal(pts)) * amt


def shape(x, freqs_gains, size=2048):
    """Time-varying filter: freqs_gains(frame position 0..1, frequencies) -> gain per frequency. Overlap-add."""
    hop = size // 4
    pad = np.concatenate([np.zeros(size), x, np.zeros(size)])
    frames = (len(pad) - size) // hop + 1
    idx = np.arange(size)[None, :] + hop * np.arange(frames)[:, None]
    win = np.hanning(size)
    spec = np.fft.rfft(pad[idx] * win, axis=1)
    f = np.fft.rfftfreq(size, 1 / SR)
    pos = np.clip((np.arange(frames) * hop + size / 2 - size) / len(x), 0, 1)
    y = np.fft.irfft(spec * freqs_gains(pos[:, None], f[None, :]), n=size, axis=1) * win
    out = np.zeros(len(pad))
    for k in range(4):  # every fourth frame sits end to end, so each set can be laid down in one go
        part = y[k::4].reshape(-1)
        out[k * hop:k * hop + len(part)] += part
    return out[size:size + len(x)] / 1.5


def throat(formants, tilt=0.0, low=40):
    """formants: [(freq or [(t, f), ...], bandwidth, gain)]. Returns a gain function for shape()."""
    def g(pos, f):
        total = 0.04
        for fr, bw, gain in formants:
            c = fr if np.isscalar(fr) else np.interp(pos, *zip(*fr))
            total = total + gain / (1 + ((f - c) / bw) ** 2)
        return total * (1 / (1 + (low / np.maximum(f, 1)) ** 4)) * np.maximum(f / 200, 0.05) ** tilt
    return g


def buzz(f0, rng, partials=36, slope=1.1, jitter=0.012, growl=0.0, second=None):
    """The source: a stack of harmonics on a wandering pitch. growl adds the half-pitch flutter of a big animal."""
    n = len(f0)
    f = f0 * (1 + drift(n, rng, 45, jitter) + drift(n, rng, 7, jitter))
    ph = 2 * np.pi * np.cumsum(f) / SR
    x = np.zeros(n)
    for k in range(1, partials + 1):
        live = np.clip((SR * 0.45 - f * k) / 2000, 0, 1)
        x += np.sin(ph * k + k * k * 0.3) / k ** slope * live
    if growl:
        flutter = 0.5 + 0.5 * np.sin(ph * 0.5 + drift(n, rng, 30, 0.9))
        rough = 1 + drift(n, rng, 70, 0.5)
        x = x * (1 - growl + growl * flutter * rough * 1.5)
    return x / 2.2


def air(n, rng):
    return rng.standard_normal(n) * 0.4


def room(x, rng, seconds=0.8, wet=0.2, dark=2600):
    m = int(SR * seconds)
    ir = rng.standard_normal(m) * np.exp(-np.linspace(0, 6.5, m))
    F = np.fft.rfftfreq(m, 1 / SR)
    ir = np.fft.irfft(np.fft.rfft(ir) / (1 + (F / dark) ** 2), n=m)
    ir /= np.sqrt((ir ** 2).sum())
    n = len(x) + m
    size = 1 << (n - 1).bit_length()
    w = np.fft.irfft(np.fft.rfft(x, size) * np.fft.rfft(ir, size), size)[:n]
    dry = np.concatenate([x, np.zeros(m)])
    return dry + w * wet


def bells(freqs, n, decay, rng, bright=1.0):
    t = np.arange(n) / SR
    x = np.zeros(n)
    for f in freqs:
        for ratio, g, d in ((1, 1, 1), (2.76, 0.42 * bright, 0.55), (5.4, 0.2 * bright, 0.32), (8.93, 0.08 * bright, 0.2)):
            if f * ratio < 17000:
                x += g * np.sin(2 * np.pi * f * ratio * t + rng.uniform(0, 6)) * np.exp(-t / (decay * d))
    return x / max(1, len(freqs))


def finish(x, loud=-17.0, peak=-1.5):
    """Trim the silence, soften the ends, and bring it to a level that sits with the game's own sounds."""
    x = x - x.mean(axis=0)
    env = np.abs(x) if x.ndim == 1 else np.abs(x).max(axis=1)
    keep = np.nonzero(env > env.max() * 0.0025)[0]
    x = x[max(0, keep[0] - 200):keep[-1] + 200]
    a, b = min(300, len(x) // 4), min(3000, len(x) // 4)
    f = np.ones(len(x))
    f[:a] = np.linspace(0, 1, a)
    f[-b:] = np.linspace(1, 0, b) ** 1.5
    x = x * (f if x.ndim == 1 else f[:, None])
    e = np.sort((x ** 2).reshape(-1))
    x = x * 10 ** (loud / 20) / np.sqrt(e[len(e) // 2:].mean())   # the louder half sets the level
    lim = 10 ** (peak / 20)
    x = np.tanh(x / lim * 0.9) * lim                                # rounds off peaks instead of clipping them
    return x


def secs(s):
    return int(SR * s)


# ------------------------------------------------------------------ the six voices
def nightglide(kind, rng):
    if kind == "call":  # a low, curious warble, like a question
        n = secs(0.95)
        hi = rng.uniform(300, 340)
        f = curve(n, (0, 170), (0.2, 200), (0.45, 185), (0.75, hi), (1, hi * 0.93)) * (1 + 0.05 * np.sin(2 * np.pi * 17 * np.arange(n) / SR) * curve(n, (0, 1), (0.6, 1), (0.8, 0.1), (1, 0)))
        x = buzz(f, rng, 18, 1.5, growl=0.25) * curve(n, (0, 0), (0.08, 0.9), (0.35, 0.5), (0.7, 1), (1, 0)) + air(n, rng) * 0.05 * curve(n, (0, 1), (1, 0))
        return room(shape(x, throat([([(0, 420), (0.6, 620), (1, 900)], 120, 1), (1500, 260, 0.35), (2700, 400, 0.12)])), rng, 0.7, 0.25)
    n = secs(2.1)  # a falling shriek with a whistle riding on it
    f = curve(n, (0, 240), (0.1, 560), (0.35, 480), (0.7, 230), (1, 120))
    env = curve(n, (0, 0), (0.05, 1), (0.5, 0.85), (0.85, 0.35), (1, 0))
    x = buzz(f, rng, 30, 1.0, 0.02, growl=0.6) * env + air(n, rng) * 0.5 * env
    whistle = np.sin(2 * np.pi * np.cumsum(f * 3.02 + drift(n, rng, 20, 25)) / SR) * env ** 2 * 0.25
    return room(shape(x, throat([([(0, 800), (0.4, 1100), (1, 420)], 220, 1), (1900, 320, 0.6), (3300, 600, 0.3)])) + whistle, rng, 1.6, 0.35)


def cinderhorn(kind, rng):
    if kind == "call":  # a boulder shifting in its chest
        n = secs(1.25)
        f = curve(n, (0, 62), (0.3, 74), (1, 50))
        pulses = 0.55 + 0.45 * np.sin(2 * np.pi * np.cumsum(curve(n, (0, 13), (1, 8))) / SR)
        x = buzz(f, rng, 44, 0.9, 0.03, growl=0.7) * pulses * curve(n, (0, 0), (0.1, 1), (0.6, 0.7), (1, 0)) + air(n, rng) * 0.12
        return room(shape(x, throat([(130, 60, 1.3), (310, 90, 0.9), (720, 180, 0.35)], low=30)), rng, 0.5, 0.18, 1400)
    n = secs(2.6)
    f = curve(n, (0, 58), (0.18, 104), (0.55, 92), (1, 44))
    env = curve(n, (0, 0), (0.08, 0.7), (0.25, 1), (0.7, 0.8), (1, 0))
    x = buzz(f, rng, 60, 0.75, 0.04, growl=0.85) * env + air(n, rng) * 0.45 * env
    crackle = np.zeros(n)
    hits = rng.integers(0, n, 70)
    crackle[hits] = rng.uniform(-1, 1, 70) * env[hits]
    y = shape(x, throat([([(0, 180), (0.3, 420), (1, 170)], 130, 1.3), ([(0, 600), (0.3, 950), (1, 520)], 240, 0.8), (2100, 500, 0.25)], low=30))
    return room(y + shape(crackle * 7, throat([(1900, 1200, 1)])) * 0.5, rng, 1.5, 0.35, 1600)


def tidewyrm(kind, rng):
    if kind == "call":  # whale-like: one long bend, slightly under water
        n = secs(1.5)
        a = rng.uniform(0.95, 1.08)
        f = curve(n, (0, 260 * a), (0.35, 520 * a), (0.6, 430 * a), (1, 640 * a))
        env = curve(n, (0, 0), (0.2, 0.9), (0.7, 1), (1, 0))
        x = buzz(f, rng, 7, 2.1, 0.006) * env * (1 + 0.22 * np.sin(2 * np.pi * 6 * np.arange(n) / SR))
        return room(shape(x, throat([(520, 260, 1), (1300, 300, 0.3)])), rng, 1.4, 0.55, 1800)
    n = secs(2.8)
    f = curve(n, (0, 190), (0.15, 420), (0.4, 330), (0.6, 390), (1, 95))
    env = curve(n, (0, 0), (0.12, 1), (0.75, 0.8), (1, 0))
    x = buzz(f, rng, 26, 1.25, 0.015, growl=0.45) * env + buzz(f * 1.498, rng, 8, 1.8) * env * 0.4 + air(n, rng) * 0.28 * env
    t = np.arange(n) / SR
    bub = 1 + 0.35 * np.sin(2 * np.pi * np.cumsum(9 + drift(n, rng, 8, 5)) / SR)
    return room(shape(x * bub, throat([([(0, 380), (0.4, 700), (1, 300)], 170, 1.1), ([(0, 1200), (1, 800)], 260, 0.5), (2600, 500, 0.15)])), rng, 2.0, 0.5, 2000)


def rimeback(kind, rng):
    if kind == "call":  # breath over the neck of a bottle, with ice in it
        n = secs(1.1)
        a = rng.uniform(0.95, 1.1)
        f = curve(n, (0, 520 * a), (0.4, 600 * a), (0.55, 760 * a), (1, 700 * a))
        env = curve(n, (0, 0), (0.15, 0.8), (0.45, 0.45), (0.65, 1), (1, 0))
        x = buzz(f, rng, 4, 2.4, 0.004) * env + air(n, rng) * 0.35 * env
        y = shape(x, throat([([(0, 540 * a), (0.4, 620 * a), (0.55, 770 * a), (1, 710 * a)], 70, 1.2), (2300, 500, 0.18)]))
        out, ping = np.concatenate([y, np.zeros(secs(0.35))]), bells([2093 * a, 3136 * a], secs(0.7), 0.25, rng) * 0.05
        out[secs(0.7):secs(0.7) + len(ping)] += ping
        return room(out, rng, 1.3, 0.4, 5000)
    n = secs(2.5)  # wind through a pass, with a big animal somewhere in it
    f = curve(n, (0, 130), (0.2, 260), (0.6, 215), (1, 100))
    env = curve(n, (0, 0), (0.15, 1), (0.7, 0.85), (1, 0))
    x = buzz(f, rng, 28, 1.15, 0.02, growl=0.5) * env * 0.8 + air(n, rng) * 1.1 * env
    y = shape(x, throat([([(0, 420), (0.25, 900), (0.6, 760), (1, 380)], 110, 1.3), ([(0, 1300), (0.3, 2100), (1, 1100)], 180, 0.6), (4200, 900, 0.2)]))
    ice = np.pad(bells([1760, 2637, 3520], secs(1.3), 0.4, rng), (secs(0.5), 0))
    y[:len(ice)] += ice[:n] * 0.07
    return room(y, rng, 1.8, 0.4, 4500)


def twinstorm(kind, rng):
    def head(n, base, delay, short):
        f = curve(n, (0, base * 0.8), (0.25, base * 1.35), (1, base * 0.85))
        env = curve(n, (0, 0), (0.1, 1), (0.6, 0.6), (1, 0))
        x = buzz(f, rng, 34, 0.95, 0.025, growl=0.6) * env + air(n, rng) * 0.2 * env
        return np.pad(shape(x, throat([([(0, 480), (0.3, 780 * base / 150), (1, 500)], 150, 1.1), (1700, 300, 0.5), (3000, 500, 0.2)])), (secs(delay), 0))
    if kind == "call":  # one says something, the other finishes the sentence
        a, b = head(secs(0.38), 165, 0.0, True), head(secs(0.5), 126, 0.42, True)
        x = np.zeros(max(len(a), len(b)))
        x[:len(a)] += a
        x[:len(b)] += b
        return room(x, rng, 0.6, 0.22)
    a, b = head(secs(2.2), 150, 0.0, False), head(secs(2.2), 113, 0.16, False)
    x = np.zeros(max(len(a), len(b)))
    x[:len(a)] += a
    x[:len(b)] += b
    n = len(x)
    thunder = shape(air(n, rng) * curve(n, (0, 0), (0.1, 1), (0.3, 0.5), (0.45, 0.8), (1, 0)), throat([(70, 60, 2.2), (160, 80, 0.8)], low=25)) * 1.6
    sparks = np.zeros(n)
    hits = (rng.random(45) ** 1.5 * n).astype(int)
    sparks[hits] = rng.uniform(-1, 1, 45)
    return room(x + thunder + shape(sparks * 6, throat([(5200, 2600, 1)])) * 0.5, rng, 1.9, 0.35, 2400)


def thornquill(kind, rng):
    def rattle(n, rate0, rate1):
        ph = np.cumsum(curve(n, (0, rate0), (1, rate1)) * (1 + drift(n, rng, 20, 0.08))) / SR
        tick = np.exp(-(ph % 1) * 9)
        return shape(air(n, rng) * tick * 2, throat([(3400, 900, 1), (5600, 1200, 0.6)]))
    if kind == "call":  # a chirpy bark and a shake of the quills
        n = secs(0.3)
        a = rng.uniform(0.92, 1.12)
        f = curve(n, (0, 210 * a), (0.3, 400 * a), (1, 230 * a))
        x = buzz(f, rng, 24, 1.1, 0.02, growl=0.35) * curve(n, (0, 0), (0.12, 1), (0.6, 0.5), (1, 0))
        y = shape(x, throat([([(0, 600), (0.3, 1000), (1, 650)], 170, 1.1), (2200, 350, 0.45)]))
        r = rattle(secs(0.6), 34, 18) * curve(secs(0.6), (0, 0), (0.15, 1), (1, 0))
        out = np.zeros(secs(0.92))
        out[:n] += y
        out[secs(0.3):secs(0.3) + len(r)] += r * 0.45
        return room(out, rng, 0.4, 0.15, 5000)
    n = secs(1.9)
    f = curve(n, (0, 150), (0.15, 310), (0.6, 250), (1, 130))
    env = curve(n, (0, 0), (0.07, 1), (0.7, 0.8), (1, 0))
    x = buzz(f, rng, 34, 0.9, 0.05, growl=0.9) * env + air(n, rng) * 0.7 * env
    y = shape(x, throat([([(0, 700), (0.2, 1250), (1, 600)], 230, 1.1), (2400, 450, 0.6), (3800, 700, 0.3)]))
    return room(y + rattle(n, 24, 46) * 0.45 * env, rng, 1.1, 0.28, 4000)


VOICES = dict(nightglide=nightglide, cinderhorn=cinderhorn, tidewyrm=tidewyrm, rimeback=rimeback, twinstorm=twinstorm, thornquill=thornquill)


# ------------------------------------------------------------------ everything else
def purr(rng):
    n = secs(2.4)
    ph = np.cumsum(curve(n, (0, 23), (0.5, 26), (1, 22)) * (1 + drift(n, rng, 9, 0.04))) / SR
    puff = np.exp(-(ph % 1) * 5) * (0.75 + 0.25 * np.sin(np.pi * np.floor(ph)))
    breath = curve(n, (0, 0), (0.12, 1), (0.42, 0.9), (0.5, 0.35), (0.6, 1), (0.92, 0.8), (1, 0))
    x = (buzz(np.full(n, 62.0), rng, 20, 1.0, 0.02) * 0.8 + air(n, rng) * 0.6) * puff * breath
    return room(shape(x, throat([(120, 70, 1.4), (330, 120, 0.6), (900, 300, 0.12)], low=30)), rng, 0.3, 0.12, 1500)


def hurt(rng):
    n = secs(0.5)
    f = curve(n, (0, 330), (0.15, 470), (1, 170)) * rng.uniform(0.92, 1.06)
    env = curve(n, (0, 0), (0.05, 1), (0.5, 0.6), (1, 0))
    x = buzz(f, rng, 26, 1.0, 0.03, growl=0.7) * env + air(n, rng) * 0.35 * env
    return room(shape(x, throat([([(0, 900), (1, 520)], 200, 1), (2100, 350, 0.5)])), rng, 0.5, 0.2)


def flap(rng):
    """Canvas and air: a soft crack as the wing fills, then the push."""
    n = secs(0.62)
    env = curve(n, (0, 0), (0.1, 0.5), (0.24, 1), (0.5, 0.45), (1, 0))
    top = rng.uniform(0.9, 1.15)

    def g(pos, f):
        c = np.interp(pos, [0, 0.22, 0.6, 1], [180, 620 * top, 260, 120])
        return 1 / (1 + (f / c) ** 2.6) * (1 / (1 + (45 / np.maximum(f, 1)) ** 4))
    x = shape(air(n, rng) * env * 3, g)
    t = np.arange(n) / SR
    thump = np.sin(2 * np.pi * np.cumsum(curve(n, (0, 95), (0.4, 52), (1, 40))) / SR) * curve(n, (0, 0), (0.16, 0), (0.24, 1), (0.6, 0.2), (1, 0))
    return room(x + thump * 0.35, rng, 0.35, 0.1, 1500)


def star_fall(rng):
    n = secs(2.6)
    env = curve(n, (0, 0), (0.35, 1), (0.6, 0.8), (1, 0))
    hiss = shape(air(n, rng) * env, throat([([(0, 5200), (0.5, 3000), (1, 900)], 420, 1), ([(0, 7600), (1, 2200)], 700, 0.4)]))
    tone = sum(np.sin(2 * np.pi * np.cumsum(curve(n, (0, f), (0.5, f * 0.8), (1, f * 0.42))) / SR + i) * (0.09 / (i + 1)) for i, f in enumerate((1760, 2637, 3951)))
    return room(hiss * 0.8 + tone * env * (1 + 0.5 * drift(n, rng, 24, 0.7)), rng, 1.8, 0.5, 6000)


def star_chime(rng):
    x = np.zeros(secs(2.4))
    for i, f in enumerate((1174.7, 1480.0, 1760.0, 2217.5, 2960.0)):  # D major seven, going up
        at = secs(0.075 * i)
        b = bells([f, f * 1.003], secs(2.0), 0.75, rng, 0.8) * (0.9 - i * 0.1)
        x[at:at + len(b)] += b[:len(x) - at]
    return room(x, rng, 1.8, 0.35, 7000)


def elder_song(rng, notes):
    """Three or four very long notes. Each slides into the next; a fifth and an octave open up above them."""
    total = sum(d for _, d in notes)
    n = secs(total)
    pts, t = [], 0
    for f, d in notes:
        pts += [((t + d * 0.22) / total, f), ((t + d * 0.8) / total, f * 1.01)]
        t += d
    f = curve(n, (0, notes[0][0] * 0.8), *pts, (1, notes[-1][0] * 0.72))
    env = np.zeros(n)
    t = 0
    for i, (_, d) in enumerate(notes):
        a, m = secs(t), secs(d)
        seg = curve(m, (0, 0.35 if i else 0), (0.3, 1), (0.75, 0.8), (1, 0.35 if i < len(notes) - 1 else 0))
        env[a:a + m] = seg[:len(env) - a]
        t += d
    x = buzz(f, rng, 22, 1.35, 0.004, growl=0.22) * env
    x += buzz(f * 1.5, rng, 8, 1.9, 0.004) * env ** 2 * 0.35 + buzz(f * 2.002, rng, 6, 2.0, 0.004) * env ** 3 * 0.35
    x += np.sin(2 * np.pi * np.cumsum(f * 0.5) / SR) * env * 0.4
    y = shape(x + air(n, rng) * env * 0.05, throat([([(0, 210), (0.4, 420), (0.7, 330), (1, 200)], 110, 1.2), ([(0, 700), (0.5, 1100), (1, 650)], 220, 0.4)], low=35), 4096)
    return room(y, rng, 4.0, 0.9, 1500)


def high_air(rng):
    """Music for above the clouds: slow open chords, a few plucked notes, plenty of nothing. Stereo, about 100 seconds."""
    step, chords = 8.0, [
        (38, [57, 62, 66, 69, 76]), (35, [54, 62, 66, 69, 73]), (43, [55, 59, 66, 69, 74]), (45, [57, 61, 64, 71, 76]),
        (38, [57, 61, 66, 69, 78]), (40, [55, 59, 62, 66, 71]), (43, [59, 62, 66, 69, 73]), (45, [57, 62, 64, 69, 76]),
        (47, [54, 62, 66, 69, 74]), (43, [55, 62, 66, 71, 74]), (45, [57, 61, 64, 69, 73]), (38, [57, 62, 66, 69, 74])]
    n = secs(step * len(chords) + 8)
    left, right = np.zeros(n), np.zeros(n)
    hz = lambda m: 440 * 2 ** ((m - 69) / 12)
    m = secs(step + 6)
    t = np.arange(m) / SR
    swell = curve(m, (0, 0), (0.3, 0.9), (0.55, 1), (1, 0)) ** 1.3
    for i, (bass, notes) in enumerate(chords):
        at = secs(i * step)
        for j, note in enumerate([bass] + notes):
            for ch, det in ((left, 0.9985), (right, 1.0015)):
                f = hz(note) * det
                w = sum(np.sin(2 * np.pi * f * k * t + rng.uniform(0, 6)) * g for k, g in ((1, 1), (2, 0.32), (3, 0.13), (4, 0.05)))
                w *= 1 + 0.12 * np.sin(2 * np.pi * rng.uniform(0.08, 0.22) * t + rng.uniform(0, 6))
                pan = 0.75 + 0.25 * np.cos(j * 1.7 + (0 if ch is left else np.pi))
                ch[at:at + m] += (w * swell * (0.5 if j == 0 else 0.2) * pan)[:n - at]
    scale = [74, 76, 78, 81, 83, 86, 88, 90]
    now, k = 6.0, 3
    while now < step * len(chords) - 3:
        k = int(np.clip(k + rng.integers(-2, 3), 0, len(scale) - 1))
        f, at = hz(scale[k]), secs(now)
        d = min(secs(3.2), n - at)
        tt = np.arange(d) / SR
        pl = sum(np.sin(2 * np.pi * f * q * tt) * np.exp(-tt * (1.4 + q * 1.1)) / q ** 1.6 for q in range(1, 7)) * np.minimum(1, tt / 0.006)
        p, vel = rng.uniform(0.25, 0.75), rng.uniform(0.25, 0.5)
        left[at:at + d] += pl * vel * (1 - p)
        right[at:at + d] += pl * vel * p
        now += float(rng.choice([0.67, 1.33, 2.0, 2.67, 4.0], p=[0.2, 0.25, 0.25, 0.15, 0.15]))
    wetl, wetr = room(left, np.random.default_rng(5), 3.5, 0.6, 3200), room(right, np.random.default_rng(6), 3.5, 0.6, 3200)
    x = np.stack([wetl, wetr], 1)
    fade = np.ones(len(x))
    fade[:secs(3)] = np.linspace(0, 1, secs(3))
    fade[-secs(6):] = np.linspace(1, 0, secs(6))
    return x * fade[:, None]


# ------------------------------------------------------------------ writing it down
def rng_for(name):
    return np.random.default_rng([ord(c) for c in name])


def everything():
    """name -> (samples, loudness)"""
    jobs = {}
    for sp, fn in VOICES.items():
        for i in (1, 2):
            jobs[f"dragon/{sp}_call{i}"] = (lambda fn=fn, sp=sp, i=i: fn("call", rng_for(f"{sp}call{i}")), -19)
        jobs[f"dragon/{sp}_roar1"] = (lambda fn=fn, sp=sp: fn("roar", rng_for(f"{sp}roar1")), -14)
    jobs["dragon/purr"] = (lambda: purr(rng_for("purr")), -22)
    for i in (1, 2):
        jobs[f"dragon/hurt{i}"] = (lambda i=i: hurt(rng_for(f"hurt{i}")), -17)
    for i in (1, 2, 3):
        jobs[f"dragon/flap{i}"] = (lambda i=i: flap(rng_for(f"flap{i}")), -19)
    jobs["star/fall"] = (lambda: star_fall(rng_for("fall")), -22)
    jobs["star/chime"] = (lambda: star_chime(rng_for("chime")), -19)
    jobs["elder/song1"] = (lambda: elder_song(rng_for("song1"), [(82.4, 2.6), (123.5, 3.0), (110.0, 3.4)]), -15)
    jobs["elder/song2"] = (lambda: elder_song(rng_for("song2"), [(110.0, 2.4), (92.5, 2.4), (146.8, 3.0), (82.4, 3.2)]), -15)
    jobs["music/high_air"] = (lambda: high_air(rng_for("music")), -24)
    return jobs


ENCODE = """
import aud, json, sys
import numpy as np, wave
for src, dst, rate in json.load(open(sys.argv[-1])):
    w = wave.open(src)
    ch = w.getnchannels()
    x = np.frombuffer(w.readframes(w.getnframes()), np.int16).astype(np.float32).reshape(-1, ch) / 32768
    aud.Sound.buffer(x.copy(), w.getframerate()).write(dst, w.getframerate(), ch, aud.FORMAT_FLOAT32, aud.CONTAINER_OGG, aud.CODEC_VORBIS, rate)
print("ENCODED")
"""


def main():
    if not os.path.exists(BLENDER):
        raise SystemExit("Blender not found; set BLENDER to its executable")
    with tempfile.TemporaryDirectory() as tmp:
        todo = []
        for name, (make, loud) in everything().items():
            x = finish(make(), loud)
            src, dst = os.path.join(tmp, name.replace("/", "_") + ".wav"), os.path.join(OUT, name + ".ogg")
            os.makedirs(os.path.dirname(dst), exist_ok=True)
            with wavefile.open(src, "wb") as w:
                w.setnchannels(1 if x.ndim == 1 else 2)
                w.setsampwidth(2)
                w.setframerate(SR)
                w.writeframes((np.clip(x, -1, 1) * 32767).astype(np.int16).tobytes())
            todo.append([src, dst, 96000 if x.ndim == 1 else 128000])
        script, listing = os.path.join(tmp, "encode.py"), os.path.join(tmp, "list.json")
        open(script, "w").write(ENCODE)
        json.dump(todo, open(listing, "w"))
        r = subprocess.run([BLENDER, "-b", "--factory-startup", "--python", script, "--", listing], capture_output=True, text=True, timeout=120)
        if "ENCODED" not in r.stdout:
            raise SystemExit(r.stdout + r.stderr)

    events, lang = {}, {}

    def event(name, files, subtitle=None, **extra):
        events[name] = {"sounds": [dict({"name": f"skyborne:{f}"}, **extra) if extra else f"skyborne:{f}" for f in files]}
        if subtitle:
            events[name]["subtitle"] = f"subtitles.skyborne.{name}"
            lang[f"subtitles.skyborne.{name}"] = subtitle
    for sp in VOICES:
        event(f"dragon.{sp}.call", [f"dragon/{sp}_call1", f"dragon/{sp}_call2"], f"{sp.capitalize()} calls")
        event(f"dragon.{sp}.roar", [f"dragon/{sp}_roar1"], f"{sp.capitalize()} roars")
    event("dragon.purr", ["dragon/purr"], "Dragon purrs")
    event("dragon.hurt", ["dragon/hurt1", "dragon/hurt2"], "Dragon hurts")
    event("dragon.flap", ["dragon/flap1", "dragon/flap2", "dragon/flap3"], "Wings beat")
    event("star.fall", ["star/fall"], "Star falls")
    event("star.chime", ["star/chime"], "Star rings")
    event("elder.song", ["elder/song1", "elder/song2"], "The Elder sings")
    event("music.high_air", ["music/high_air"], stream=True)
    json.dump(events, open(os.path.join(ASSETS, "sounds.json"), "w"), indent=2)
    path = os.path.join(ASSETS, "lang", "en_us.json")
    merged = json.load(open(path))
    merged.update(lang)
    with open(path, "w") as f:
        json.dump(merged, f, indent=2, ensure_ascii=False)
        f.write("\n")
    print(len(todo), "sounds written")


if __name__ == "__main__":
    main()

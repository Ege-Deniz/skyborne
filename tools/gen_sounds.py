"""
Every sound in Underwing, made from nothing: no recordings, no samples. A dragon's voice here is a throat (a buzzing source
with jitter and growl) put through a moving set of resonances, plus breath and a room. Each species has its own numbers.

    python3 tools/gen_sounds.py [part of a name ...]      (needs NumPy, and Blender for writing OGG Vorbis)

Give it "tyrant" or "music/" to make only those again. One tune runs through all of it, the Elder's: up a fifth, down a step.
The Lumenmoth hums it, it drifts about in the Hollow, and when the big one wakes it comes back on horns.

Set BLENDER to its path if it isn't in /Applications, and LANG_FILE to put the subtitles somewhere other than en_us.json.
"""
import json, multiprocessing, os, subprocess, sys, tempfile, wave as wavefile
import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(HERE, "..", "src", "main", "resources", "assets", "skyborne")
OUT = os.path.join(ASSETS, "sounds")
LANG = os.environ.get("LANG_FILE", os.path.join(ASSETS, "lang", "en_us.json"))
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


# ------------------------------------------------------------------ the nine voices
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


def duneskate(kind, rng):
    def grit(n, rate):  # dry grains running over each other
        x = np.zeros(n)
        hits = rng.integers(0, n, int(n / SR * rate))
        x[hits] = rng.uniform(-1, 1, len(hits)) * rng.random(len(hits)) ** 2
        return shape(x * 9, throat([(4600, 1800, 1), (7800, 2200, 0.6)]))
    if kind == "call":  # a hiss, a click of the tongue, and a short question
        n = secs(0.85)
        hiss = shape(air(n, rng) * curve(n, (0, 0), (0.12, 0.8), (0.38, 0.5), (0.45, 0), (1, 0)), throat([([(0, 5200), (0.4, 3100)], 700, 1), (7200, 1200, 0.4)]))
        f = curve(n, (0, 190), (0.5, 205), (0.72, 330), (1, 270)) * rng.uniform(0.94, 1.08)
        x = buzz(f, rng, 22, 1.2, 0.02, growl=0.55) * curve(n, (0, 0), (0.48, 0), (0.56, 1), (0.8, 0.7), (1, 0))
        y = shape(x, throat([([(0, 700), (0.6, 760), (0.75, 1150), (1, 800)], 190, 1), (2500, 420, 0.4)]))
        return room(y + hiss * 0.8 + grit(n, 160) * curve(n, (0, 1), (0.4, 0.4), (1, 0)) * 0.5, rng, 0.35, 0.12, 4200)
    n = secs(2.2)  # a rasp that starts low in the sand and comes up out of it
    f = curve(n, (0, 96), (0.22, 250), (0.5, 300), (1, 110))
    env = curve(n, (0, 0), (0.18, 0.9), (0.4, 1), (0.75, 0.7), (1, 0))
    x = buzz(f, rng, 36, 0.85, 0.045, growl=0.95) * env + air(n, rng) * 0.9 * env
    y = shape(x, throat([([(0, 420), (0.3, 1150), (1, 560)], 240, 1.1), (2200, 420, 0.6), (4300, 1000, 0.35)]))
    return room(y + grit(n, 420) * env * 0.9, rng, 1.2, 0.25, 3000)


def mirehood(kind, rng):
    def glug(n, at, f0):  # one bubble coming up through something thick
        x = np.zeros(n)
        m = secs(0.13)
        t = np.arange(m) / SR
        b = np.sin(2 * np.pi * np.cumsum(f0 * (1 + 7 * t)) / SR) * np.exp(-t * 26) * np.minimum(1, t / 0.004)
        a = secs(at)
        x[a:a + m] += b[:max(0, n - a)]
        return x
    if kind == "call":  # somewhere between a bullfrog and a tuba
        n = secs(1.15)
        a = rng.uniform(0.92, 1.08)
        f = curve(n, (0, 78 * a), (0.25, 108 * a), (0.45, 84 * a), (0.6, 92 * a), (1, 66 * a))
        env = curve(n, (0, 0), (0.08, 1), (0.36, 0.7), (0.44, 0.1), (0.56, 0.9), (1, 0))
        x = buzz(f, rng, 26, 1.0, 0.015, growl=0.4) * env
        y = shape(x, throat([([(0, 190), (0.25, 340), (0.45, 210), (0.7, 300), (1, 170)], 80, 1.4), (820, 160, 0.3)], low=30))
        for at in (0.4, 0.52, 0.92):
            y += glug(n, at, rng.uniform(210, 330)) * 0.35
        return room(y, rng, 0.6, 0.25, 1500)
    n = secs(2.7)
    f = curve(n, (0, 70), (0.15, 128), (0.55, 104), (1, 52))
    env = curve(n, (0, 0), (0.1, 1), (0.7, 0.85), (1, 0))
    gargle = 0.62 + 0.38 * np.sin(2 * np.pi * np.cumsum(17 + drift(n, rng, 6, 5)) / SR)
    x = buzz(f, rng, 46, 0.85, 0.03, growl=0.7) * env * gargle + air(n, rng) * 0.3 * env
    y = shape(x, throat([([(0, 240), (0.2, 520), (1, 220)], 120, 1.3), ([(0, 700), (0.3, 1050), (1, 640)], 200, 0.7), (1900, 400, 0.2)], low=30))
    for _ in range(9):
        y += glug(n, rng.uniform(0.2, 2.4), rng.uniform(160, 380)) * 0.3
    return room(y, rng, 1.6, 0.4, 1500)


def lumenmoth(kind, rng):
    if kind == "call":  # a coo with a tremble in it, and one small bell
        n = secs(1.0)
        a = rng.choice([1.0, 1.122, 0.891])
        f = curve(n, (0, 520 * a), (0.3, 660 * a), (0.55, 590 * a), (0.75, 790 * a), (1, 740 * a))
        trill = 1 + 0.035 * np.sin(2 * np.pi * 24 * np.arange(n) / SR)
        env = curve(n, (0, 0), (0.12, 0.8), (0.42, 0.9), (0.5, 0.25), (0.66, 1), (1, 0))
        x = buzz(f * trill, rng, 5, 2.2, 0.004) * env + air(n, rng) * 0.06 * env
        y = np.concatenate([shape(x, throat([(700 * a, 300, 1), (1900, 420, 0.25)])), np.zeros(secs(0.5))])
        b = bells([1318.5 * a, 1975.5 * a], secs(0.9), 0.3, rng) * 0.07
        y[secs(0.6):secs(0.6) + len(b)] += b[:len(y) - secs(0.6)]
        return room(y, rng, 1.4, 0.4, 5200)
    n = secs(2.4)  # not much of a roar. More of a chord
    env = curve(n, (0, 0), (0.12, 1), (0.6, 0.8), (1, 0))
    x = np.zeros(n)
    for ratio, g in ((1, 1), (1.25, 0.7), (1.5, 0.8), (2, 0.45)):
        f = curve(n, (0, 330 * ratio), (0.14, 494 * ratio), (0.6, 440 * ratio), (1, 300 * ratio)) * (1 + 0.012 * np.sin(2 * np.pi * (5 + ratio) * np.arange(n) / SR))
        x += buzz(f, rng, 10, 1.5, 0.008, growl=0.18) * g * env
    y = shape(x + air(n, rng) * 0.25 * env, throat([([(0, 800), (0.2, 1300), (1, 700)], 260, 1), (2900, 500, 0.4)]))
    ring = np.pad(bells([1318.5, 1661.2, 1975.5, 2637], secs(1.9), 0.6, rng), (secs(0.25), 0))
    y[:len(ring)] += ring[:n] * 0.1
    return room(y, rng, 2.0, 0.45, 6000)


VOICES = dict(nightglide=nightglide, cinderhorn=cinderhorn, tidewyrm=tidewyrm, rimeback=rimeback, twinstorm=twinstorm, thornquill=thornquill,
              duneskate=duneskate, mirehood=mirehood, lumenmoth=lumenmoth)


# pitch of the note, partials, slope, growl, breath, throat, how long the room rings, and how dark it is
SYLLABLES = dict(nightglide=(220.0, 16, 1.5, 0.12, 0.05, [([(0, 420), (0.3, 640), (1, 520)], 150, 1), (1500, 260, 0.3)], 0.45, 2600),
                 cinderhorn=(110.0, 30, 1.0, 0.35, 0.10, [([(0, 170), (0.3, 300), (1, 230)], 90, 1.2), (640, 160, 0.5)], 0.4, 1500),
                 tidewyrm=(440.0, 7, 2.1, 0.0, 0.03, [([(0, 430), (0.35, 520), (1, 470)], 240, 1), (1300, 300, 0.3)], 0.7, 1900),
                 rimeback=(659.3, 4, 2.3, 0.0, 0.22, [(670, 110, 1.2), (2300, 500, 0.15)], 0.6, 4600),
                 twinstorm=(164.8, 24, 1.1, 0.25, 0.08, [([(0, 460), (0.3, 720), (1, 540)], 160, 1), (1700, 300, 0.4)], 0.4, 2600),
                 thornquill=(329.6, 18, 1.2, 0.18, 0.06, [([(0, 620), (0.3, 980), (1, 700)], 190, 1), (2200, 350, 0.4)], 0.3, 4600),
                 duneskate=(220.0, 20, 1.2, 0.4, 0.14, [([(0, 640), (0.35, 1020), (1, 780)], 200, 1), (2500, 420, 0.35)], 0.25, 4000),
                 mirehood=(110.0, 22, 1.1, 0.25, 0.04, [([(0, 180), (0.3, 340), (1, 220)], 90, 1.3), (820, 160, 0.35)], 0.45, 1500),
                 lumenmoth=(880.0, 4, 2.3, 0.0, 0.05, [(890, 300, 1), (1900, 420, 0.2)], 0.8, 5000))


def syllable(sp, rng):
    """One small note, the way that kind would say it. The game plays three of them, and those three are somebody's name. They're all
    tuned to an A or an E, so that two dragons who say the same name at once are saying it together."""
    note, partials, slope, growl, breath, formants, ring, dark = SYLLABLES[sp]
    n = secs(0.3)
    f = note * curve(n, (0, 0.86), (0.16, 1), (0.8, 1), (1, 0.95))
    env = curve(n, (0, 0), (0.1, 1), (0.5, 0.75), (1, 0))
    x = buzz(f, rng, partials, slope, 0.005, growl=growl) * env + air(n, rng) * breath * env
    if sp == "twinstorm":  # both of them know it
        x += buzz(f * 1.5, rng, 14, 1.4, 0.005, growl=0.15) * curve(n, (0, 0), (0.25, 1), (0.6, 0.6), (1, 0)) * 0.6
    if sp == "lumenmoth":
        x += bells([note * 2], n, 0.12, rng, 0.4) * env * 0.12
    return room(shape(x, throat(formants, low=min(60, note * 0.4)), 1024), rng, ring, 0.16, dark)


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


def claws(rng):
    """Four big toes closing on something: a creak, and then a clack for each."""
    n = secs(0.42)
    creak = np.zeros(n)
    for i in range(12):
        creak[int(n * 0.45 * (i / 12) ** 0.8 + rng.integers(0, 260))] = rng.uniform(0.2, 0.6)
    x = shape(creak * 10, throat([(700, 260, 1), (1700, 500, 0.5)])) * 0.6
    for i in range(4):
        a, m = secs(0.13 + i * 0.022 + rng.uniform(0, 0.008)), secs(0.1)
        t = np.arange(m) / SR
        x[a:a + m] += sum(np.sin(2 * np.pi * f * rng.uniform(0.95, 1.05) * t) * g for f, g in ((410, 1), (1130, 0.6), (2350, 0.3))) * np.exp(-t * 70) * rng.uniform(0.4, 0.7)
    a, m = secs(0.12), secs(0.2)
    x[a:a + m] += shape(rng.standard_normal(m) * np.exp(-np.arange(m) / SR * 26), throat([(240, 160, 1.4), (900, 500, 0.4)]))
    return room(x, rng, 0.25, 0.1, 2200)


# ------------------------------------------------------------------ nine kinds of breath
def lay(x, y, at, gain=1.0):
    """Put one sound into another, this many seconds in."""
    a = secs(at)
    y = y[:max(0, len(x) - a)]
    x[a:a + len(y)] += y * gain


def specks(n, rng, count, env):
    """Single sharp points, more of them where env is high. Through shape() they turn into ice, grit, sparks or drops."""
    x = np.zeros(n)
    at = rng.choice(n, count, p=env / env.sum())
    x[at] = rng.uniform(0.25, 1, count) * rng.choice([-1, 1], count)
    return x


def bubble(f0, rise=7.0, fall=26.0, long=0.13):
    """One of them, coming up through something. The thicker the stuff, the lower f0 and the slower the rise."""
    t = np.arange(secs(long)) / SR
    return np.sin(2 * np.pi * np.cumsum(f0 * (1 + rise * t)) / SR) * np.exp(-t * fall) * np.minimum(1, t / 0.004)


def breath_frost(rng):
    """A sip of air, and then everything in front of it freezes."""
    n = secs(1.05)
    sip = shape(air(n, rng) * curve(n, (0, 0.2), (0.085, 1), (0.1, 0.05), (1, 0)), throat([([(0, 900), (0.09, 3300)], 260, 1)]))
    cold = shape(air(n, rng) * curve(n, (0, 0), (0.08, 0), (0.12, 1), (0.4, 0.42), (1, 0)), throat([([(0.08, 2600), (0.5, 5200), (1, 6400)], 1100, 1), (8800, 1800, 0.5)], low=900))
    x = sip * 0.55 + cold * 0.55
    crack = curve(n, (0, 0), (0.09, 0), (0.11, 1), (0.35, 0.5), (0.8, 0.12), (1, 0)) + 1e-9
    x += shape(specks(n, rng, 90, crack) * 7, throat([(3600, 700, 1), (7100, 1500, 0.9)], low=900)) * 0.8
    for at in 0.11 + 0.75 * rng.random(24) ** 1.9:  # panes of it, each about as big as a fingernail
        lay(x, bells([rng.uniform(2300, 5600)], secs(0.22), rng.uniform(0.02, 0.055), rng, 1.3), at, rng.uniform(0.07, 0.22))
    return room(x, rng, 0.7, 0.18, 7000)


def breath_steam(rng):
    """A kettle the size of a dragon. The lid goes, and the whistle runs down as the pressure does."""
    n = secs(1.15)
    env = curve(n, (0, 0.3), (0.05, 1), (0.3, 0.8), (0.7, 0.35), (1, 0))
    hiss = shape(air(n, rng) * env, throat([([(0, 3000), (0.08, 5600), (1, 3900)], 1300, 1), (9000, 2500, 0.5)], low=1200))
    f = curve(n, (0, 900), (0.1, 1750), (0.35, 1980), (0.7, 1700), (1, 1050)) * (1 + 0.012 * np.sin(2 * np.pi * 21 * np.arange(n) / SR))
    whistle = buzz(f, rng, 3, 2.2, 0.006) * curve(n, (0, 0), (0.08, 0.3), (0.3, 1), (0.6, 0.6), (1, 0)) * (0.75 + drift(n, rng, 35, 0.22))
    x = hiss * 0.95 + whistle * 0.2
    for at in rng.uniform(0.0, 0.7, 7):  # and it spits
        lay(x, bubble(rng.uniform(700, 1500), 11, 60, 0.05), at, 0.16)
    return room(x, rng, 0.6, 0.16, 4200)


def breath_sand(rng):
    """Dry, from the bottom of the throat, and it goes on being gritty after it's over."""
    n = secs(0.95)
    env = curve(n, (0, 0.4), (0.07, 1), (0.45, 0.7), (1, 0))
    ph = np.cumsum(curve(n, (0, 62), (0.3, 48), (1, 24)) * (1 + drift(n, rng, 25, 0.12))) / SR
    rasp = shape(air(n, rng) * env * np.exp(-(ph % 1) * 4.5) * 2.2, throat([([(0, 1150), (0.25, 1700), (1, 820)], 330, 1.1), (2900, 600, 0.5)], low=300))
    grit = shape(specks(n, rng, 700, env ** 0.5 + 0.03) * 6, throat([([(0, 3400), (1, 2300)], 900, 1), (5200, 1200, 0.3)], low=900))
    voice = shape(buzz(curve(n, (0, 88), (0.2, 124), (1, 70)), rng, 40, 0.8, 0.06, growl=0.95) * env ** 1.5, throat([([(0, 560), (0.25, 980), (1, 480)], 240, 1.1), (2100, 450, 0.45)]))
    return room(rasp * 1.3 + grit * 0.42 + voice * 0.7, rng, 0.3, 0.08, 3000)


def breath_spores(rng):
    """A wet mushroom, stepped on."""
    n = secs(0.95)
    puff = shape(air(n, rng) * curve(n, (0, 0), (0.05, 0.7), (0.1, 1), (0.28, 0.45), (0.6, 0.14), (1, 0)) * 2, throat([([(0, 260), (0.1, 620), (0.5, 380), (1, 240)], 210, 1.2), (1500, 700, 0.14)], low=70))
    t = np.arange(secs(0.3)) / SR
    x = puff
    lay(x, np.sin(2 * np.pi * np.cumsum(150 * np.exp(-t * 9) + 58) / SR) * np.exp(-t * 13) * np.minimum(1, t / 0.012), 0.03, 0.55)
    for at, f0 in ((0.0, 420), (0.05, 300), (0.13, 520), (0.27, 360), (0.42, 610), (0.6, 450)):  # lips, and what was behind them
        lay(x, bubble(f0 * rng.uniform(0.85, 1.15), 9, 30, 0.11), at, 0.3)
    dust = shape(air(n, rng) * curve(n, (0, 0), (0.12, 0.2), (0.35, 1), (1, 0)), throat([(2600, 900, 1)], low=900))
    return room(x + dust * 0.1, rng, 0.5, 0.18, 1500)


def breath_glimmer(rng):
    """Light, if you could hear it arrive. Its notes are the Elder's: up a fifth, down a step."""
    n = secs(1.35)
    x = np.zeros(n)
    m = secs(1.2)
    t = np.arange(m) / SR
    for i, f in enumerate((1318.5, 1975.5, 1760.0, 2637.0)):
        swell = np.minimum(1, t / (0.07 + 0.05 * i)) ** 1.5
        lay(x, (bells([f, f * 1.004], m, 0.42, rng, 0.7) + np.sin(2 * np.pi * f / 2 * t) * np.exp(-t / 0.3) * 0.3) * swell, i * 0.045, 0.8 - i * 0.12)
    shimmer = shape(air(n, rng) * curve(n, (0, 0.1), (0.14, 1), (0.4, 0.4), (1, 0)), throat([([(0, 3200), (0.2, 7200), (1, 5200)], 700, 1)], low=1500))
    return room(x + shimmer * 0.22 * (1 + 0.6 * np.sin(2 * np.pi * 19 * np.arange(n) / SR)), rng, 1.3, 0.28, 7000)


def breath_lightning(rng):
    """Two heads, so two cracks, close enough together to argue about who was first."""
    n = secs(1.05)
    x = np.zeros(n)
    for at, g in ((0.012, 1.0), (0.075, 0.7)):
        m = secs(0.07)
        lay(x, shape(np.concatenate([rng.standard_normal(m) * np.exp(-np.arange(m) / SR * 95), np.zeros(secs(0.03))]), throat([(1500, 900, 1), (4800, 3200, 1.1)], low=250), 256), at, g * 2.6)
    tail = curve(n, (0, 0), (0.1, 1), (0.35, 0.4), (1, 0)) + 1e-9
    x += shape(specks(n, rng, 60, tail ** 2) * 8, throat([(3100, 1100, 1), (6200, 2400, 0.8)], low=700), 512) * 0.7
    arc = np.exp(-(np.cumsum(np.full(n, 118.0) * (1 + drift(n, rng, 40, 0.2))) / SR % 1) * 7) * air(n, rng)
    x += shape(arc * tail * 1.6, throat([([(0, 2600), (1, 1100)], 500, 1)], low=300)) * 0.6
    roll = shape(air(n, rng) * curve(n, (0, 0), (0.08, 0.4), (0.22, 1), (0.4, 0.5), (0.55, 0.7), (1, 0)), throat([(95, 60, 2), (210, 90, 0.7)], low=35))
    return room(x + roll * 0.75, rng, 0.45, 0.1, 2600)


def breath_lava(rng):
    """It clears its throat, and what was in there comes up."""
    n = secs(1.3)
    f = curve(n, (0, 74), (0.06, 118), (0.2, 72), (1, 46))
    env = curve(n, (0, 0), (0.03, 1), (0.16, 0.75), (0.3, 0.3), (1, 0))
    cough = buzz(f, rng, 50, 0.75, 0.06, growl=0.9) * env * 1.9 + air(n, rng) * 2.4 * curve(n, (0, 0.3), (0.04, 1), (0.16, 0.35), (0.4, 0.1), (1, 0))
    x = shape(cough, throat([([(0, 220), (0.07, 620), (0.3, 260), (1, 170)], 150, 1.4), ([(0, 700), (0.07, 1250), (0.4, 640)], 300, 0.55)], low=35))
    boil = 0.55 + 0.45 * np.sin(2 * np.pi * np.cumsum(13 + drift(n, rng, 9, 5)) / SR)
    x += shape(buzz(np.full(n, 58.0), rng, 24, 0.95, 0.04, growl=0.6) * boil * curve(n, (0, 0), (0.12, 0), (0.3, 1), (0.65, 0.6), (1, 0)), throat([(150, 80, 1.2), (430, 140, 0.6)], low=35)) * 0.6
    for at in np.concatenate([[0.16, 0.24], rng.uniform(0.28, 1.05, 9)]):  # thick, and slow to let go
        lay(x, bubble(rng.uniform(95, 230), 5, 17, 0.19), at, rng.uniform(0.18, 0.34))
    x += shape(specks(n, rng, 34, env + 0.05) * 8, throat([(1700, 900, 1)], low=400)) * 0.35
    return room(x, rng, 0.6, 0.18, 1300)


def breath_spines(rng):
    """A rattle, then five of them on their way, one behind the other."""
    n = secs(0.85)
    ph = np.cumsum(curve(n, (0, 58), (0.14, 88), (0.3, 40), (1, 17)) * (1 + drift(n, rng, 20, 0.08))) / SR
    x = shape(air(n, rng) * np.exp(-(ph % 1) * 10) * 2.4 * curve(n, (0, 0.6), (0.08, 1), (0.16, 0.25), (0.42, 0.42), (1, 0)), throat([(2500, 500, 1), (4300, 900, 0.8)], low=700), 512)
    for i in range(5):
        m = secs(0.15)
        whip = shape(air(m, rng) * curve(m, (0, 0), (0.2, 1), (0.45, 0.3), (1, 0)) * 3, throat([([(0, 5200 - i * 300), (0.3, 2700), (1, 800)], 420, 1)], low=400), 512)
        lay(x, whip, 0.05 + i * 0.03 + rng.uniform(0, 0.006), 0.8)
        m = secs(0.05)
        t = np.arange(m) / SR
        lay(x, np.sin(2 * np.pi * np.cumsum(980 * np.exp(-t * 24) + 260) / SR) * np.exp(-t * 75), 0.055 + i * 0.03, 0.4)  # and the quill it left behind
    return room(x, rng, 0.35, 0.1, 4200)


def breath_plasma(rng):
    """Low, and polite about it: a hum that fills up, and then lets go."""
    n = secs(1.15)
    f = curve(n, (0, 66), (0.12, 104), (0.2, 82), (1, 48))
    hum = shape(buzz(f, rng, 14, 1.2, 0.006) + buzz(f * 1.5, rng, 8, 1.5, 0.006) * 0.6, throat([(150, 100, 1.1), (430, 160, 0.7)], low=35)) * curve(n, (0, 0.2), (0.1, 1), (0.16, 0.55), (0.5, 0.4), (1, 0))
    let = curve(n, (0, 0), (0.1, 0), (0.135, 1), (0.3, 0.45), (1, 0))
    rush = shape(air(n, rng) * let * 2, throat([([(0.1, 1700), (0.3, 760), (1, 230)], 320, 1.1)], low=60))
    t = np.arange(secs(0.5)) / SR
    x = hum * 0.8 + rush * 1.4
    lay(x, np.sin(2 * np.pi * np.cumsum(105 * np.exp(-t * 8) + 44) / SR) * np.exp(-t * 7) * np.minimum(1, t / 0.008), 0.13, 0.36)
    ring = np.sin(2 * np.pi * np.cumsum(f * 5.03) / SR) * (0.5 + 0.5 * np.sin(2 * np.pi * np.cumsum(curve(n, (0, 30), (1, 9))) / SR)) * let  # still fizzing as it goes
    return room(x + ring * 0.24, rng, 1.0, 0.28, 1900)


BREATHS = dict(plasma=(breath_plasma, "A hum lets go"), lava=(breath_lava, "Lava comes up"), steam=(breath_steam, "Steam whistles"),
               frost=(breath_frost, "Air freezes"), lightning=(breath_lightning, "Lightning cracks"), spines=(breath_spines, "Quills fly"),
               sand=(breath_sand, "Sand rasps"), spores=(breath_spores, "Spores puff"), glimmer=(breath_glimmer, "Light rings"))
BREATH_LOUD = dict(plasma=-15, lava=-16, spores=-15, sand=-17, steam=-18, frost=-18, lightning=-18, spines=-19, glimmer=-20)  # high ones carry further than low ones


# ------------------------------------------------------------------ having a body
def snore(rng):
    """Asleep: a slow one in with a catch in it, a slower one out."""
    n = secs(3.3)
    into, out = curve(n, (0, 0), (0.16, 0.8), (0.32, 0.55), (0.38, 0), (1, 0)), curve(n, (0, 0), (0.45, 0), (0.56, 1), (0.75, 0.5), (1, 0))
    ph = np.cumsum(curve(n, (0, 19), (0.35, 26), (0.5, 17), (1, 11)) * (1 + drift(n, rng, 8, 0.08))) / SR
    catch = np.exp(-(ph % 1) * 3.5)
    x = shape(air(n, rng) * into * (0.35 + 0.65 * catch) * 1.6, throat([([(0, 420), (0.32, 640)], 170, 1), (1700, 500, 0.12)], low=70))
    x += shape(air(n, rng) * out * 1.9, throat([([(0.4, 520), (1, 230)], 190, 1), (1250, 450, 0.12)], low=60))
    x += shape(buzz(np.full(n, 52.0), rng, 18, 1.05, 0.03) * catch * (into * 0.9 + out * 0.45), throat([(125, 70, 1.4), (300, 110, 0.5)], low=30)) * 0.8
    return room(x, rng, 0.4, 0.14, 1300)


def wet_shake(rng):
    """Head to tail in 1.2 seconds, ten slaps of loose skin to the second, and a great deal of water going elsewhere."""
    n = secs(1.45)
    env = np.interp(np.arange(n) / SR, np.linspace(0, 1.2, 40), np.sin(np.pi * np.linspace(0, 1, 40)) ** 0.8, right=0)
    x = shape(air(n, rng) * env * 0.5, throat([(900, 500, 1), (3200, 1300, 0.4)]))
    for i in range(1, 12):
        m = secs(0.12)
        slap = shape(rng.standard_normal(m) * np.exp(-np.arange(m) / SR * 42) * np.minimum(1, np.arange(m) / 90), throat([(rng.uniform(260, 420), 190, 1.3), (1500, 700, 0.45)], low=80), 512)
        lay(x, slap, i * 0.1 - 0.02 + rng.uniform(-0.008, 0.008), 1.5 * env[secs(i * 0.1)])
    for at in 0.12 + 1.15 * rng.random(46):  # drops
        lay(x, bubble(rng.uniform(900, 2900), 14, 85, 0.045), at, rng.uniform(0.05, 0.2))
    return room(x, rng, 0.3, 0.1, 3400)


def sneeze(rng):
    """Two tenths of a second of meaning to, and then it happens."""
    n = secs(0.85)
    a = rng.uniform(0.93, 1.08)
    gasp = shape(air(n, rng) * curve(n, (0, 0), (0.1, 0.4), (0.2, 0.8), (0.225, 0), (1, 0)), throat([([(0, 650 * a), (0.22, 1500 * a)], 240, 1)]))
    gasp += shape(buzz(curve(n, (0, 170 * a), (0.22, 330 * a), (1, 330 * a)), rng, 14, 1.5, 0.02) * curve(n, (0, 0), (0.12, 0.3), (0.2, 0.5), (0.225, 0), (1, 0)), throat([(700, 260, 1)])) * 0.6
    out = curve(n, (0, 0), (0.232, 0), (0.25, 1), (0.4, 0.4), (0.6, 0.1), (1, 0))
    x = air(n, rng) * out * 1.8 + buzz(curve(n, (0, 420 * a), (0.24, 420 * a), (0.42, 150 * a), (1, 90 * a)), rng, 24, 1.0, 0.04, growl=0.7) * out * 0.8
    y = shape(x, throat([([(0.23, 1300 * a), (0.45, 560 * a), (1, 340 * a)], 260, 1.1), ([(0.23, 3600), (0.5, 2400)], 900, 0.6)]))
    y += shape(specks(n, rng, 50, out + 1e-9) * 6, throat([(3800, 1500, 1)], low=900)) * 0.35  # better not to stand there
    return room(gasp * 0.8 + y, rng, 0.35, 0.12, 2800)


def chew(rng):
    """Three bites, mouth open."""
    n = secs(0.95)
    x = np.zeros(n)
    for i, at in enumerate((0.02, 0.29, 0.56)):
        at += rng.uniform(-0.015, 0.02)
        m = secs(0.17)
        e = curve(m, (0, 0), (0.12, 1), (0.5, 0.4), (1, 0)) + 1e-9
        crunch = shape(specks(m, rng, 60, e) * 7, throat([([(0, 1500), (1, 850)], 420, 1), (2900, 900, 0.5)], low=250), 512)
        lay(x, crunch, at, 0.8 - 0.16 * i)
        lay(x, shape(air(m, rng) * e * 2, throat([([(0, 380), (0.4, 720), (1, 330)], 190, 1.2)], low=90), 512), at + 0.035, 0.8)
        t = np.arange(secs(0.08)) / SR
        lay(x, np.sin(2 * np.pi * np.cumsum(120 * np.exp(-t * 20) + 85) / SR) * np.exp(-t * 34), at, 0.55)  # the jaw
        lay(x, bubble(rng.uniform(330, 560), 8, 38, 0.09), at + rng.uniform(0.09, 0.13), 0.28)
    return room(x, rng, 0.2, 0.08, 2200)


def thud(rng):
    """Front feet, back feet, everything else. Then the wings get put away."""
    n = secs(1.25)
    x = np.zeros(n)
    t = np.arange(secs(0.4)) / SR
    for at, g, f0 in ((0.0, 0.7, 88), (0.075, 1.0, 70)):
        lay(x, np.sin(2 * np.pi * np.cumsum(f0 * np.exp(-t * 11) + 36) / SR) * np.exp(-t * 11) * np.minimum(1, t / 0.004), at, g * 0.75)
        m = secs(0.22)
        lay(x, shape(rng.standard_normal(m) * np.exp(-np.arange(m) / SR * 24), throat([(180, 110, 1.2), (640, 360, 0.7)], low=40), 1024), at, g * 1.1)
    x += shape(specks(n, rng, 60, curve(n, (0, 0.4), (0.07, 1), (0.3, 0.12), (1, 0)) + 1e-9) * 6, throat([(1300, 700, 1)], low=300)) * 0.5  # turf
    ph = np.cumsum(curve(n, (0, 16), (0.4, 24), (1, 9)) * (1 + drift(n, rng, 10, 0.15))) / SR
    skin = air(n, rng) * (0.25 + 0.75 * np.exp(-(ph % 1) * 4)) * curve(n, (0, 0), (0.2, 0), (0.38, 1), (0.6, 0.65), (1, 0))
    return room(x + shape(skin * 1.5, throat([([(0.2, 560), (0.45, 1050), (1, 420)], 320, 1), (2600, 900, 0.16)], low=150)) * 0.42, rng, 0.35, 0.12, 1500)


def wing_snap(rng):
    """Air, torn down the middle."""
    n = secs(0.42)
    top = rng.uniform(0.92, 1.1)
    env = curve(n, (0, 0), (0.1, 0.45), (0.24, 1), (0.42, 0.45), (1, 0))
    ph = np.cumsum(curve(n, (0, 85), (0.25, 170), (1, 70))) / SR
    rip = shape(air(n, rng) * env * (0.35 + 0.65 * np.exp(-(ph % 1) * 3.5)) * 2.6, throat([([(0, 520), (0.24, 2700 * top), (0.5, 1300), (1, 420)], 520, 1), ([(0, 1500), (0.24, 5600)], 1500, 0.35)], low=140), 512)
    m = secs(0.09)
    lay(rip, shape(rng.standard_normal(m) * np.exp(-np.arange(m) / SR * 60), throat([(330, 220, 1.3), (1400, 700, 0.7)], low=70), 256), 0.085, 1.5)  # the skin going tight
    return room(rip, rng, 0.3, 0.1, 2600)


def dig_paws(rng):
    """Two front feet, taking turns, in a hurry. Bits land behind it."""
    n = secs(1.3)
    x, at, i = np.zeros(n), 0.0, 0
    while at < 0.98:
        m = secs(rng.uniform(0.085, 0.11))
        a = rng.uniform(0.85, 1.15) * (1.0 if i % 2 else 0.8)
        e = curve(m, (0, 0), (0.25, 1), (0.6, 0.6), (1, 0)) + 1e-9
        lay(x, shape(air(m, rng) * e * 1.6, throat([([(0, 700 * a), (0.6, 1500 * a), (1, 1000 * a)], 380, 1)], low=180), 512), at, 0.8)
        lay(x, shape(specks(m, rng, 40, e) * 6, throat([(2400 * a, 1000, 1)], low=400), 512), at, 0.7)
        t = np.arange(secs(0.06)) / SR
        lay(x, np.sin(2 * np.pi * np.cumsum(95 * np.exp(-t * 20) + 70) / SR) * np.exp(-t * 45), at, 0.6)
        at += rng.uniform(0.095, 0.125)
        i += 1
    x += shape(specks(n, rng, 70, curve(n, (0, 0), (0.15, 1), (0.8, 1), (1, 0.1)) + 1e-9) * 6, throat([(900, 450, 1)], low=200)) * 0.3
    return room(x, rng, 0.2, 0.07, 1900)


def peep(rng, tune, k=0.75):
    """Very small, very sure of itself. tune: (time, pitch) points. Made a little low (k), because the game plays a hatchling's voice high."""
    n = secs(0.34 / k)
    f = k * curve(n, *tune) * rng.uniform(0.96, 1.04) * (1 + 0.02 * np.sin(2 * np.pi * 31 * np.arange(n) / SR))
    env = curve(n, (0, 0), (0.1, 1), (0.55, 0.8), (1, 0))
    x = buzz(f, rng, 7, 1.9, 0.01, growl=0.25) * env + air(n, rng) * 0.09 * env
    return room(shape(x, throat([([(0, 1000 * k), (0.45, 1650 * k), (1, 1150 * k)], 420 * k, 1), (3100 * k, 600 * k, 0.22)], low=350 * k), 1024), rng, 0.25, 0.1, 5200)


PEEPS = (((0, 780), (0.35, 1010), (1, 1390)), ((0, 1120), (0.3, 1420), (0.6, 1180), (1, 860)), ((0, 900), (0.25, 1300), (0.45, 940), (0.7, 1350), (1, 1180)))


def hum(rng):
    """One note, from the chest, held as long as it's meant. You feel it in the saddle before you hear it."""
    n = secs(3.4)
    f = curve(n, (0, 98), (0.16, 110), (0.8, 110), (1, 104)) * (1 + 0.004 * np.sin(2 * np.pi * 4.6 * np.arange(n) / SR))
    env = curve(n, (0, 0), (0.2, 0.85), (0.45, 1), (0.7, 0.75), (1, 0))
    x = buzz(f, rng, 16, 1.5, 0.004, growl=0.12) * env + buzz(f * 1.5, rng, 7, 2.0, 0.004) * env ** 2 * 0.4 + buzz(f * 2.003, rng, 5, 2.1, 0.004) * env ** 3 * 0.3
    ph = np.cumsum(np.full(n, 24.0) * (1 + drift(n, rng, 6, 0.04))) / SR
    x = x * (0.86 + 0.14 * np.exp(-(ph % 1) * 3)) + air(n, rng) * 0.05 * env
    return room(shape(x, throat([([(0, 190), (0.4, 330), (1, 210)], 130, 1.3), (760, 240, 0.4)], low=45), 4096), rng, 1.6, 0.35, 1500)


# ------------------------------------------------------------------ birds
def gull(rng, cries):
    """Somebody complaining, a long way up. Up quickly, over the top, and a long fall off the end, a few times, each a bit less."""
    parts, at = [], 0
    for i in range(cries):
        long = 0.62 * 0.86 ** i * rng.uniform(0.9, 1.1)
        n = secs(long)
        f = curve(n, (0, 780), (0.16, 1290), (0.42, 1210), (1, 690)) * rng.uniform(0.97, 1.03) * 0.97 ** i * (1 + 0.012 * np.sin(2 * np.pi * 26 * np.arange(n) / SR))
        env = curve(n, (0, 0), (0.08, 1), (0.5, 0.8), (1, 0)) * 0.88 ** i
        x = buzz(f, rng, 9, 1.25, 0.012, growl=0.2) * env + air(n, rng) * 0.06 * env
        parts.append((at, shape(x, throat([([(0, 1500), (0.3, 2350), (1, 1500)], 520, 1), (3700, 700, 0.4)], low=500), 1024)))
        at += int(n * 1.12)
    out = np.zeros(at + secs(0.2))
    for p, x in parts:
        out[p:p + len(x)] += x
    return room(out, rng, 1.9, 0.4, 5200)


def kite(rng):
    """Thin and high and falling, with a shiver in it. It carries for miles."""
    n = secs(1.5)
    f = curve(n, (0, 2050), (0.12, 2900), (0.3, 2700), (1, 1950)) * (1 + curve(n, (0, 0), (0.35, 0.004), (1, 0.022)) * np.sin(2 * np.pi * 17 * np.arange(n) / SR))
    env = curve(n, (0, 0), (0.06, 1), (0.4, 0.7), (1, 0))
    x = buzz(f, rng, 3, 2.4, 0.004) * env + air(n, rng) * 0.03 * env
    return room(shape(x, throat([(2600, 900, 1)], low=900), 1024), rng, 2.4, 0.5, 6000)


# ------------------------------------------------------------------ the egg
def shell(f, g=1.0):
    """A knock on something thin and round and nearly full."""
    t = np.arange(secs(0.09)) / SR
    return sum(np.sin(2 * np.pi * f * r * t + r) * k * np.exp(-t * d) for r, k, d in ((1, 1, 75), (2.3, 0.6, 110), (4.1, 0.35, 170))) * np.minimum(1, t / 0.0007) * g


def egg_tick(rng):
    """Something in there is awake."""
    x = np.zeros(secs(0.4))
    at = 0.01
    for i in range(int(rng.integers(1, 4))):
        lay(x, shell(rng.uniform(820, 1020)), at, 0.9 - 0.2 * i)
        at += rng.uniform(0.075, 0.13)
    return room(x, rng, 0.15, 0.08, 3200)


def egg_crack(rng):
    """A knock from inside, and a line that wasn't there before."""
    n = secs(0.5)
    x = np.zeros(n)
    lay(x, shell(rng.uniform(620, 740)), 0.01, 1.1)
    run = curve(n, (0, 0), (0.04, 0.6), (0.1, 1), (0.35, 0.35), (0.7, 0.05), (1, 0)) + 1e-9
    x += shape(specks(n, rng, 55, run) * 8, throat([(2100, 700, 1), (4600, 1500, 0.8)], low=600), 512) * 0.9
    for at in 0.05 + 0.2 * rng.random(4) ** 1.4:
        lay(x, shell(rng.uniform(1300, 2300)), at, rng.uniform(0.3, 0.6))
    return room(x, rng, 0.2, 0.08, 3600)


def egg_hatch(rng):
    """It gives in, the pieces come off, something wet falls out, and then it has a word to say about it."""
    n = secs(2.0)
    x = np.zeros(n)
    for at in (0.0, 0.26, 0.44):
        lay(x, egg_crack(rng), at, 0.8 + at * 0.5)
    fall = curve(n, (0, 0), (0.24, 0), (0.3, 1), (0.5, 0.25), (0.62, 0), (1, 0)) + 1e-9
    x += shape(specks(n, rng, 70, fall) * 8, throat([(1700, 600, 1), (3900, 1300, 0.7)], low=500), 512) * 0.6
    for at in 0.52 + 0.45 * rng.random(9):  # shell on straw
        lay(x, shell(rng.uniform(1100, 2600)), at, rng.uniform(0.12, 0.34))
    m = secs(0.3)
    lay(x, shape(air(m, rng) * curve(m, (0, 0), (0.25, 1), (1, 0)) * 2, throat([([(0, 340), (0.5, 760), (1, 300)], 200, 1.2)], low=90), 1024), 0.56, 0.6)
    for at, f0 in ((0.6, 380), (0.68, 520), (0.8, 330)):
        lay(x, bubble(f0, 8, 34, 0.1), at, 0.25)
    first = peep(rng, PEEPS[0], 1.0)
    lay(x, first / np.abs(first).max(), 1.3, 0.62)
    return room(x, rng, 0.3, 0.1, 3200)


# file, how it's made, how many of them, and how loud
BODY = (("dragon/snore", snore, 2, -25), ("dragon/wet_shake", wet_shake, 2, -18), ("dragon/sneeze", sneeze, 2, -18), ("dragon/chew", chew, 3, -20), ("dragon/thud", thud, 2, -16),
        ("dragon/wing_snap", wing_snap, 2, -17), ("dragon/dig", dig_paws, 2, -18), ("dragon/hum", hum, 1, -16),
        ("egg/tick", egg_tick, 3, -22), ("egg/crack", egg_crack, 2, -20), ("egg/hatch", egg_hatch, 1, -18))


# ------------------------------------------------------------------ the sky, and people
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


def lullaby(rng):
    """The Elder's tune, hummed very small, in three-time. Nine seconds of it."""
    beat = 0.52
    tune = [(659.3, 2), (987.8, 1), (880.0, 3), (740.0, 2), (659.3, 1), (587.3, 3), (659.3, 1), (740.0, 1), (880.0, 1), (659.3, 3)]
    n = secs(beat * sum(d for _, d in tune) + 0.5)
    f, env = np.zeros(n), np.zeros(n)
    at = 0.0
    for hz, d in tune:
        a, b = secs(at * beat), secs((at + d) * beat)
        f[a:b] = hz
        m = b - a
        env[a:b] = curve(m, (0, 0.25), (0.18, 1), (0.7, 0.75), (1, 0.25))
        at += d
    f[f == 0] = tune[-1][0]
    k = secs(0.06)
    f = np.convolve(np.pad(f, k, mode="edge"), np.hanning(2 * k + 1) / np.hanning(2 * k + 1).sum(), mode="valid")  # slides from note to note
    f = f * (1 + 0.006 * np.sin(2 * np.pi * 5.2 * np.arange(n) / SR))
    env *= curve(n, (0, 0), (0.04, 1), (0.9, 1), (1, 0))
    x = buzz(f, rng, 4, 2.3, 0.003) * env + buzz(f * 0.5, rng, 5, 2.0, 0.003) * env * 0.5 + air(n, rng) * 0.03 * env
    y = shape(x, throat([(620, 300, 1), (1500, 400, 0.2)]))
    at = 0.0
    for hz, d in tune:
        b = bells([hz * 2], secs(1.4), 0.4, rng, 0.6) * 0.05
        a = secs(at * beat)
        y[a:a + len(b)] += b[:n - a]
        at += d
    return room(y, rng, 2.4, 0.55, 4200)


def rope(rng):
    """Fibres going one after another, then all of them, and the loose end hitting the ground."""
    n = secs(0.55)
    x = np.zeros(n)
    for i in range(16):
        x[int(n * 0.36 * (i / 16) ** 0.6 + rng.integers(0, 300))] = rng.uniform(0.2, 0.7)
    creak = shape(x * 14, throat([(1500, 500, 1), (3600, 900, 0.6)]))
    snap = np.zeros(n)
    a = secs(0.21)
    m = secs(0.12)
    snap[a:a + m] = rng.standard_normal(m) * np.exp(-np.arange(m) / SR * 55)
    twang = np.zeros(n)
    m = n - a
    t = np.arange(m) / SR
    twang[a:] = np.sin(2 * np.pi * np.cumsum(170 * np.exp(-t * 3) + 60) / SR) * np.exp(-t * 14)
    return room(creak * 0.7 + shape(snap * 1.6, throat([(900, 600, 1), (4200, 2000, 0.8)])) + twang * 0.4, rng, 0.3, 0.12, 3000)


def net_throw(rng):
    n = secs(0.62)
    env = curve(n, (0, 0), (0.22, 1), (0.6, 0.45), (1, 0))
    ph = np.cumsum(curve(n, (0, 9), (0.4, 26), (1, 15))) / SR
    flutter = 0.45 + 0.55 * np.exp(-(ph % 1) * 4)
    x = shape(air(n, rng) * env * flutter * 2.4, throat([([(0, 500), (0.25, 1500), (1, 420)], 420, 1), (3300, 1200, 0.3)]))
    for at in (0.05, 0.12, 0.31):  # the weights knock together
        b = bells([rng.uniform(1900, 2500)], secs(0.12), 0.03, rng) * 0.12
        x[secs(at):secs(at) + len(b)] += b
    return room(x, rng, 0.3, 0.1, 3000)


VOWELS = {"a": (760, 1220), "o": (480, 860), "e": (520, 1800), "u": (340, 760), "i": (330, 2150), "m": (260, 900)}


def murmur(rng, words):
    """Somebody saying something. You don't catch the words, only that they meant it."""
    out = []
    for w, syllable in enumerate(words):
        n = secs(rng.uniform(0.11, 0.17) * (1.35 if w == len(words) - 1 else 1))
        up = 1.0 + 0.16 * np.sin(w * 1.9) - 0.05 * w
        f = curve(n, (0, 158 * up), (0.4, 176 * up), (1, 150 * up))
        env = curve(n, (0, 0), (0.18, 1), (0.7, 0.8), (1, 0))
        a, b = VOWELS[syllable[0]], VOWELS[syllable[1]]
        x = buzz(f, rng, 26, 1.25, 0.012, growl=0.12) * env + air(n, rng) * 0.05 * env
        y = shape(x, throat([([(0, a[0]), (1, b[0])], 90, 1.2), ([(0, a[1]), (1, b[1])], 130, 0.6), (2600, 320, 0.18)]), 1024)
        k = secs(0.018)
        y[:k] += rng.standard_normal(k) * np.hanning(k) * 0.05  # a consonant, more or less
        out += [y, np.zeros(secs(rng.uniform(0.0, 0.05)))]
    return room(np.concatenate(out), rng, 0.25, 0.08, 3000)


def gate(rng):
    """The air opening: a breath drawn backwards into a chord."""
    n = secs(4.2)
    t = np.arange(n) / SR
    suck = shape(air(n, rng) * curve(n, (0, 0), (0.26, 1), (0.3, 0.15), (1, 0)) * 2, throat([([(0, 300), (0.28, 4200), (1, 700)], 700, 1)]))
    x = np.zeros(n)
    for i, f in enumerate((164.8, 246.9, 440.0, 493.9, 659.3, 987.8)):
        for det in (0.997, 1.003):
            x += np.sin(2 * np.pi * f * det * t + rng.uniform(0, 6)) * curve(n, (0, 0), (0.2 + i * 0.02, 0.05), (0.36 + i * 0.03, 1), (0.7, 0.55), (1, 0)) / (1 + i * 0.5)
    ring = np.zeros(n)
    for i, f in enumerate((659.3, 987.8, 880.0, 1318.5, 1975.5)):
        b = bells([f, f * 1.004], secs(2.2), 0.8, rng, 0.9) * 0.6
        a = secs(1.15 + i * 0.11)
        ring[a:a + len(b)] += b[:n - a]
    thud = np.sin(2 * np.pi * np.cumsum(curve(n, (0, 90), (0.28, 90), (0.4, 42), (1, 34))) / SR) * curve(n, (0, 0), (0.27, 0), (0.29, 1), (0.6, 0.2), (1, 0))
    return room(suck + x * 0.16 + ring * 0.4 + thud * 0.5, rng, 3.4, 0.6, 4500)


def horn_call(rng):
    """A long horn, blown by somebody who means it: up a fifth, then down a step."""
    parts = [(146.8, 0.55), (220.0, 1.0), (196.0, 1.9)]
    n = secs(sum(d for _, d in parts) + 0.2)
    f, env, at = np.zeros(n), np.zeros(n), 0
    for hz, d in parts:
        m = secs(d)
        f[at:at + m] = hz
        env[at:at + m] = curve(m, (0, 0.55 if at else 0), (min(0.4, 0.1 / d), 1), (0.8, 0.85), (1, 0.55 if hz != 196.0 else 0))
        at += m
    f[f == 0] = 196.0
    k = secs(0.03)
    f = np.convolve(np.pad(f, k, mode="edge"), np.hanning(2 * k + 1) / np.hanning(2 * k + 1).sum(), mode="valid")
    x = buzz(f, rng, 28, 0.95, 0.005) * env ** 1.4 + buzz(f * 1.004, rng, 18, 1.3, 0.005) * env * 0.5 + air(n, rng) * 0.05 * env
    return room(shape(x, throat([(420, 220, 1.2), (980, 320, 0.7), (2100, 500, 0.2)])), rng, 3.2, 0.6, 2400)


def crossing(rng):
    """Hundreds of them, a long way up: every voice there is, none of them close, over the rush of all those wings."""
    n = secs(10.5)
    x = np.zeros(n)
    kinds = list(VOICES)
    for i in range(26):
        v = VOICES[kinds[i % len(kinds)]]("call", rng)
        far = rng.uniform(0.25, 1.0)
        v = shape(v, lambda pos, f, c=500 + 2300 * far: 1 / (1 + (f / c) ** 2))
        v = v / (np.abs(v).max() + 1e-9) * (0.10 + 0.5 * far ** 2)
        a = int(rng.uniform(0.02, 0.86) * n)
        x[a:a + len(v)] += v[:n - a]
    beat = 0.55 + 0.45 * np.sin(2 * np.pi * np.cumsum(1.9 * (1 + drift(n, rng, 1.5, 0.12))) / SR)
    x += shape(air(n, rng) * (0.5 + 0.5 * beat) * 1.6, throat([([(0, 260), (0.5, 420), (1, 260)], 200, 1), (1500, 700, 0.12)]))
    for f, g in ((110.0, 1), (164.8, 0.8), (220.0, 0.5), (247.0, 0.3)):  # and under that, if you listen, a chord
        x += buzz(np.full(n, f) * (1 + drift(n, rng, 0.6, 0.004)), rng, 7, 1.9, 0.004) * g * 0.05
    return room(x * curve(n, (0, 0), (0.16, 1), (0.8, 0.95), (1, 0)), rng, 4.0, 1.1, 2200)


def tyrant_song(rng):
    """The same voice as the roar, with nothing round its neck. It knew the Elder's tune all along."""
    x = elder_song(rng, [(55.0, 2.6), (82.4, 3.2), (73.4, 4.4)])
    n = len(x)
    f = curve(n, (0, 105), (0.12, 110), (0.24, 110), (0.32, 164.8), (0.55, 164.8), (0.62, 146.8), (1, 146.8))
    env = curve(n, (0, 0), (0.12, 0.5), (0.35, 1), (0.75, 0.8), (1, 0))
    warm = shape(buzz(f, rng, 26, 1.0, 0.006, growl=0.15) * env, throat([([(0, 300), (0.4, 560), (1, 320)], 140, 1.2), (1050, 260, 0.45), (2500, 500, 0.08)], low=35))
    return room(x / np.abs(x).max() + warm / np.abs(warm).max() * 0.7, rng, 3.4, 0.4, 1800)


# ------------------------------------------------------------------ the big one
def tyrant(kind, rng):
    if kind == "breathe":  # asleep, or tired: air going in and out of something the size of a church
        n = secs(4.0)
        env = curve(n, (0, 0), (0.18, 0.55), (0.4, 0.12), (0.5, 0.2), (0.62, 1), (0.8, 0.6), (1, 0))
        x = shape(air(n, rng) * env * 3, throat([([(0, 420), (0.3, 520), (0.5, 180), (0.65, 300), (1, 120)], 150, 1), ([(0, 1300), (0.6, 900), (1, 400)], 350, 0.3)], low=25))
        rumble = buzz(np.full(n, 33.0), rng, 26, 0.9, 0.04, growl=0.8) * curve(n, (0, 0), (0.5, 0.1), (0.66, 1), (1, 0))
        return room(x + shape(rumble, throat([(90, 50, 1.4), (240, 90, 0.5)], low=25)), rng, 2.4, 0.45, 900)
    if kind == "inhale":  # everything goes towards it, and up, and then stops
        n = secs(2.5)
        env = curve(n, (0, 0), (0.15, 0.25), (0.7, 0.8), (0.95, 1), (1, 0))
        x = shape(air(n, rng) * env * 3, throat([([(0, 160), (0.6, 700), (1, 2300)], 220, 1), ([(0, 500), (1, 4800)], 600, 0.5)], low=30))
        f = curve(n, (0, 48), (0.5, 88), (1, 310))
        howl = shape(buzz(f, rng, 24, 1.0, 0.02, growl=0.5) * env, throat([([(0, 200), (1, 1300)], 160, 1.2)], low=30))
        glow = sum(np.sin(2 * np.pi * np.cumsum(f * r) / SR) for r in (3, 4.5, 6)) * env ** 3 * 0.12
        return room(x + howl * 0.8 + glow, rng, 1.6, 0.35, 3000)
    n = secs(4.6)
    f = curve(n, (0, 40), (0.1, 66), (0.22, 88), (0.5, 74), (0.75, 58), (1, 30))
    env = curve(n, (0, 0), (0.05, 0.6), (0.18, 1), (0.6, 0.9), (0.82, 0.5), (1, 0))
    chest = buzz(f, rng, 70, 0.7, 0.045, growl=0.9) * env + air(n, rng) * 0.6 * env
    y = shape(chest, throat([([(0, 120), (0.2, 330), (0.6, 280), (1, 110)], 110, 1.6), ([(0, 420), (0.22, 820), (1, 360)], 210, 1.0), (1700, 460, 0.35), (3100, 800, 0.12)], low=25))
    g = curve(n, (0, 170), (0.16, 410), (0.45, 350), (1, 120))  # and something higher in it that used to be a voice
    cry = shape(buzz(g, rng, 20, 1.1, 0.02, growl=0.5) * env ** 1.5, throat([([(0, 700), (0.2, 1250), (1, 600)], 230, 1)]))
    sub = np.sin(2 * np.pi * np.cumsum(f * 0.5) / SR) * env
    links = np.zeros(n)
    for _ in range(12):  # chains
        b = bells([rng.uniform(520, 1500)], secs(0.3), 0.07, rng, 1.4) * rng.uniform(0.02, 0.07)
        a = int(rng.uniform(0.05, 0.85) * n)
        links[a:a + len(b)] += b[:n - a]
    return room(y + cry * 0.35 + sub * 0.55 + links, rng, 3.6, 0.55, 1300)


# ------------------------------------------------------------------ the Hollow
def hollow_air(rng):
    """The room itself. Loops: the last two seconds are folded back over the first two."""
    body, lap = secs(26), secs(2)
    n = body + lap
    out = []
    for side in range(2):
        wind = shape(air(n, rng) * (0.7 + drift(n, rng, 0.35, 0.2)), throat([([(0, 190), (0.3, 300), (0.6, 210), (1, 190)], 90, 1), (620, 200, 0.12)], low=30))
        water = shape(air(n, rng) * (0.8 + drift(n, rng, 1.5, 0.12)), throat([(1500, 900, 0.5), (3800, 1600, 0.35)])) * 0.09
        hum = sum(np.sin(2 * np.pi * f * np.arange(n) / SR + rng.uniform(0, 6)) * g * (1 + 0.5 * np.sin(2 * np.pi * r * np.arange(n) / SR + side))
                  for f, g, r in ((82.4, 0.05, 1 / 13), (123.5, 0.035, 1 / 6.5), (164.8, 0.02, 2 / 13)))
        out.append(wind * 0.5 + water + hum)
    x = np.stack(out, 1)
    for _ in range(15):  # drips, a long way off
        f, at, pan = rng.uniform(900, 2300), int(rng.uniform(0.02, 0.86) * body), rng.uniform(0.15, 0.85)
        m = secs(0.05)
        t = np.arange(m) / SR
        d = room(np.sin(2 * np.pi * np.cumsum(f * (1 + 5 * t)) / SR) * np.exp(-t * 90), rng, 1.4, 1.2, 3500) * rng.uniform(0.015, 0.05)
        d = d[:n - at]
        x[at:at + len(d), 0] += d * (1 - pan)
        x[at:at + len(d), 1] += d * pan
    k = np.linspace(0, 1, lap)[:, None]
    x[:lap] = x[:lap] * np.sqrt(k) + x[body:] * np.sqrt(1 - k)
    x = x[:body]
    return x / np.abs(x).max() * 0.22


def hollow_far(rng, sp):
    """One of them, on the far side."""
    x = VOICES[sp]("call", rng)
    n = len(x)
    x = shape(x, lambda pos, f: 1 / (1 + (f / 900) ** 2))
    return room(np.concatenate([x, np.zeros(secs(0.2))]), rng, 4.5, 2.4, 1100)


# ------------------------------------------------------------------ an orchestra, of a sort
NOTE = {}


def hz(m):
    return 440 * 2 ** ((m - 69) / 12)


def play(kind, m, d):
    """One note, kept so it only has to be worked out once. kind: string, horn, choir, pluck, glass, flute."""
    key = (kind, m, round(d, 3))
    if key in NOTE:
        return NOTE[key]
    rng = np.random.default_rng([m, int(d * 1000), len(kind)])
    f0, tail = hz(m), {"string": 0.14, "horn": 0.3, "choir": 0.9, "pluck": 1.6, "glass": 2.4, "flute": 0.35}[kind]
    n = secs(d + tail)
    t = np.arange(n) / SR
    rel = np.clip((d + tail - t) / tail, 0, 1) ** 1.5
    x = np.zeros(n)
    if kind == "string":
        env = np.minimum(1, t / 0.012) * (0.45 + 0.55 * np.exp(-t * 6)) * rel
        for det in (0.9965, 1.0, 1.0038):
            for k in range(1, 40):
                f = f0 * k * det
                if f > 7000:
                    break
                x += np.sin(2 * np.pi * f * t + rng.uniform(0, 6)) / k ** 1.05 * (0.5 + np.exp(-((f - 480) / 420) ** 2)) * np.exp(-t * k * 0.35)
        x *= 0.3
    elif kind == "horn":
        env = np.minimum(1, t / 0.09) * (0.85 + 0.15 * np.exp(-t * 3)) * rel
        for det in (0.9975, 1.002):
            ph = 2 * np.pi * np.cumsum(f0 * det * (1 + 0.003 * np.sin(2 * np.pi * 5 * t) * np.minimum(1, t / 0.6))) / SR
            for k in range(1, 22):
                if f0 * k > 6000:
                    break
                x += np.sin(ph * k + rng.uniform(0, 6)) / k ** 0.7 * np.exp(-f0 * k / 1700) * env ** (0.4 + k * 0.12)
        x *= 0.42
    elif kind == "choir":
        env = np.minimum(1, t / 0.35) ** 1.5 * rel
        for _ in range(6):
            det, wob, p = 1 + rng.normal(0, 0.0032), rng.uniform(4.4, 5.8), rng.uniform(0, 6)
            ph = 2 * np.pi * np.cumsum(f0 * det * (1 + 0.0055 * np.sin(2 * np.pi * wob * t + p))) / SR
            for k in range(1, 26):
                f = f0 * k
                if f > 5000:
                    break
                g = np.exp(-((f - 640) / 210) ** 2) + 0.55 * np.exp(-((f - 1080) / 230) ** 2) + 0.16 * np.exp(-((f - 2700) / 420) ** 2) + 0.05
                x += np.sin(ph * k + rng.uniform(0, 6)) * g / k ** 0.35
        x *= 0.13
    elif kind == "pluck":
        env = np.minimum(1, t / 0.005) * rel
        for k in range(1, 9):
            x += np.sin(2 * np.pi * f0 * k * t) * np.exp(-t * (1.3 + k * 1.1)) / k ** 1.5
        x *= 0.6
    elif kind == "glass":
        env = np.minimum(1, t / 0.03) * rel
        for k, g in ((1, 1), (2.76, 0.18), (4.07, 0.07)):
            x += np.sin(2 * np.pi * f0 * k * t * (1 + rng.normal(0, 0.0004))) * g * np.exp(-t * (0.7 + k * 0.4))
        x *= 0.5
    else:
        env = np.minimum(1, t / 0.12) * rel
        ph = 2 * np.pi * np.cumsum(f0 * (1 + 0.005 * np.sin(2 * np.pi * 4.7 * t) * np.minimum(1, t / 0.8))) / SR
        for k, g in ((1, 1), (2, 0.3), (3, 0.1), (4, 0.03)):
            x += np.sin(ph * k) * g
        x = x * 0.5 + shape(rng.standard_normal(n) * 0.05, throat([(f0 * 2, 300, 1)]))
    NOTE[key] = x * env
    return NOTE[key]


class Desk:
    def __init__(self, seconds):
        self.n = secs(seconds)
        self.x = np.zeros((self.n, 2))

    def put(self, wave, at, vol=1.0, pan=0.5):
        a = secs(at)
        w = wave[:max(0, self.n - a)]
        self.x[a:a + len(w), 0] += w * vol * np.cos(pan * np.pi / 2) * 1.2
        self.x[a:a + len(w), 1] += w * vol * np.sin(pan * np.pi / 2) * 1.2

    def master(self, wet, seconds, dark, fade_in, fade_out):
        x = np.stack([room(self.x[:, c], np.random.default_rng(7 + c), seconds, wet, dark) for c in (0, 1)], 1)
        f = np.ones(len(x))
        if fade_in:
            f[:secs(fade_in)] = np.linspace(0, 1, secs(fade_in))
        f[-secs(fade_out):] = np.linspace(1, 0, secs(fade_out))
        return x * f[:, None]


def drum(rng, low, decay, skin):
    n = secs(decay * 4)
    t = np.arange(n) / SR
    x = np.sin(2 * np.pi * np.cumsum(low * (1 + 1.3 * np.exp(-t * 32))) / SR) * np.exp(-t / decay)
    k = secs(0.05)
    slap = np.zeros(n)
    slap[:k] = rng.standard_normal(k) * np.exp(-np.arange(k) / SR * 90)
    return x + shape(slap, throat([(700, 500, 1), (2400, 900, 0.4)]), 512) * skin


def ball(rng):
    """A tight ball of wool landing on grass: all thump, no ring."""
    n = secs(0.22)
    t = np.arange(n) / SR
    x = np.sin(2 * np.pi * np.cumsum(118 * rng.uniform(0.93, 1.07) * (1 + 0.9 * np.exp(-t * 60))) / SR) * np.exp(-t * 30)
    fluff = shape(rng.standard_normal(n) * np.exp(-t * 46), throat([(620, 520, 1), (1700, 700, 0.3)]), 512)
    return x + fluff * 0.8


def lantern_release(rng):
    """Paper opening out as the air in it warms, a small flame catching, and then it isn't in your hands any more."""
    n = secs(1.7)
    t = np.arange(n) / SR
    rustle = shape(rng.standard_normal(n), throat([(3400, 1500, 1), (6200, 1800, 0.5)])) * np.maximum(0, drift(n, rng, 13, 0.55)) ** 2 * curve(n, (0, 0), (0.06, 1), (0.35, 0.45), (0.6, 0.05), (1, 0))
    breath = shape(rng.standard_normal(n), throat([([(0, 260), (1, 720)], 260, 1)])) * curve(n, (0, 0), (0.3, 0.5), (0.55, 1), (1, 0))
    note = (np.sin(2 * np.pi * 587.3 * t) + 0.5 * np.sin(2 * np.pi * 880 * t)) * curve(n, (0, 0), (0.45, 0), (0.6, 1), (1, 0)) * 0.05
    return room(rustle * 0.5 + breath * 0.7 + note, rng, 0.6, 0.18, 4000)


def lantern_music(rng):
    """
    For the night of the lanterns. The Elder's tune (up a fifth, down a step) as a slow waltz: somebody picks it out alone, a
    flute has it next, then the whole village is humming it, and at the end it's only the one who started.
    """
    beat = 0.84
    bar = beat * 3
    ch = {"D": (38, [57, 62, 66]), "G": (43, [55, 59, 62]), "F#m": (42, [57, 61, 66]), "Bm": (47, [54, 59, 62]), "Em": (40, [55, 59, 64]), "A": (45, [57, 61, 64])}
    a_line, b_line = ["D", "G", "F#m", "Bm", "G", "Em", "A", "D"], ["A", "Bm", "G", "D", "Em", "A", "G", "A"]
    a_tune = [(0, 74, 2), (2, 81, 1), (3, 79, 3), (6, 78, 2), (8, 76, 1), (9, 74, 3), (12, 71, 2), (14, 78, 1), (15, 76, 3), (18, 69, 1), (19, 71, 1), (20, 73, 1), (21, 74, 3)]
    b_tune = [(0, 81, 2), (2, 88, 1), (3, 86, 3), (6, 83, 2), (8, 81, 1), (9, 78, 3), (12, 79, 2), (14, 86, 1), (15, 85, 2), (17, 81, 1), (18, 83, 2), (20, 81, 1), (21, 76, 3)]
    plan = [("alone", a_line, a_tune), ("flute", a_line, a_tune), ("hum", b_line, b_tune), ("all", a_line, a_tune), ("last", a_line, a_tune)]
    d = Desk(bar * (3 + 8 * len(plan)) + 7)
    for i in range(3):                                                       # finding the chord
        for k, note in enumerate((50, 57, 62, 66, 69, 74)[:3 + i * 2]):
            d.put(play("pluck", note, 0.6), i * bar + k * beat * 0.5, 0.26 + 0.03 * i, 0.32 + 0.06 * k)
    for p, (part, line, tune) in enumerate(plan):
        for b, name in enumerate(line):
            t0, (bass, notes) = (3 + p * 8 + b) * bar, ch[name]
            run = [bass + 12, notes[0], notes[1], notes[2], notes[1] + 12 if part in ("hum", "all") else notes[1], notes[0]]
            for k, note in enumerate(run):
                if part in ("alone", "last") and k in (1, 5):
                    continue
                lag = rng.uniform(-0.012, 0.018)
                d.put(play("pluck", note, 0.5), max(0, t0 + k * beat / 2 + lag), (0.34 if k == 0 else 0.2) * rng.uniform(0.85, 1.1), 0.3 + 0.06 * k)
            if part in ("hum", "all"):
                for j, note in enumerate([bass + 12] + notes):
                    d.put(play("choir", note, bar * 0.96), t0 + rng.uniform(0, 0.06), 0.2 if part == "all" else 0.14, 0.15 + 0.23 * j)
                d.put(play("horn", bass, bar * 0.9), t0, 0.12 if part == "all" else 0.07, 0.5)
            if part == "all" and b % 2 == 0:                                       # one lantern, going up
                for e in range(3):
                    d.put(play("glass", (86, 90, 93, 98)[b // 2] + (0 if e < 2 else 12), 0.5), t0 + beat * (1 + e * 0.5), 0.1, 0.2 + 0.3 * e)
        t0 = (3 + p * 8) * bar
        for at, note, long in tune:
            at, long = t0 + at * beat, long * beat
            slow = 1 + 0.03 * max(0, at - t0 - 5 * bar) / bar if part == "last" else 1
            at = t0 + (at - t0) * slow
            if part in ("alone", "last"):
                d.put(play("pluck", note, long), at, 0.52, 0.45)
                d.put(play("glass", note, long * 0.6), at + 0.01, 0.1 if part == "alone" else 0.16, 0.6)
            if part in ("flute", "hum"):
                d.put(play("flute", note, long * 0.96), at, 0.5, 0.42)
            if part in ("hum", "all"):
                d.put(play("choir", note - 12, long * 0.98), at, 0.36 if part == "all" else 0.24, 0.55)
            if part == "all":
                d.put(play("flute", note + (12 if note < 77 else 0), long * 0.96), at, 0.26, 0.35)
                d.put(play("pluck", note, long), at, 0.3, 0.6)
    return d.master(0.5, 3.2, 3600, 0, 5)


def tyrant_music(rng):
    """The Elder's tune, with an army under it. Six quavers to a bar, seventy-two bars, and it goes round again."""
    q = 0.196
    bar = q * 6
    chords = {"Dm": (38, [50, 53, 57]), "Bb": (34, [50, 53, 58]), "C": (36, [52, 55, 60]), "F": (41, [53, 57, 60]), "Gm": (43, [55, 58, 62]), "A": (45, [52, 57, 61]),
              "D": (38, [50, 54, 57]), "Bbm": (34, [49, 53, 58])}
    a_line = ["Dm", "Dm", "Bb", "C", "Dm", "F", "Gm", "A"]
    b_line = ["Bb", "C", "Dm", "Dm", "Gm", "A", "Dm", "A"]
    hymn = ["Bb", "F", "C", "Dm", "Bb", "F", "Gm", "A"]
    # (quavers from the start of the phrase, note, how many quavers)
    a_tune = [(0, 62, 3), (3, 69, 3), (6, 67, 6), (12, 65, 2), (14, 67, 1), (15, 65, 3), (18, 64, 3), (21, 60, 3),
              (24, 62, 3), (27, 69, 3), (30, 72, 6), (36, 70, 2), (38, 69, 1), (39, 67, 3), (42, 69, 6)]
    b_tune = [(0, 74, 3), (3, 70, 3), (6, 72, 2), (8, 74, 1), (9, 76, 3), (12, 77, 6), (18, 76, 3), (21, 74, 3),
              (24, 70, 3), (27, 74, 3), (30, 73, 3), (33, 76, 3), (36, 74, 9), (45, 73, 3)]
    h_tune = [(0, 62, 6), (6, 69, 6), (12, 67, 12), (24, 65, 6), (30, 69, 6), (36, 70, 6), (42, 69, 6)]
    plan = [("intro", a_line), ("a", a_line), ("a2", a_line), ("b", b_line), ("hymn", hymn), ("hymn2", hymn), ("a3", a_line), ("b2", b_line), ("out", a_line)]
    d = Desk(bar * 8 * len(plan) + 1.5)
    big, mid, tick = drum(rng, 58, 0.24, 1.3) * 0.5, drum(rng, 104, 0.16, 1.2) * 0.8, drum(rng, 260, 0.04, 2.2)
    for p, (part, line) in enumerate(plan):
        quiet = part.startswith("hymn")
        for b, name in enumerate(line):
            t0 = (p * 8 + b) * bar
            bass, notes = chords[name]
            # low strings, digging in on the first of every three
            for i in range(6):
                if part == "hymn":
                    continue
                up = [0, 0, 7, 0, 0, 12][i] if part != "hymn2" else [0, 7, 12, 7, 12, 7][i]
                v = (0.5 if i % 3 == 0 else 0.3) * (0.55 if part in ("intro", "hymn2") else 1)
                d.put(play("string", bass + up + 12, q * 0.8), t0 + i * q, v * 1.15, 0.62)
                d.put(play("string", bass + up, q * 0.8), t0 + i * q, v * 0.4, 0.5)
                if part in ("a2", "b", "a3", "b2"):
                    d.put(play("string", notes[(i * 2) % 3] + 12, q * 0.6), t0 + i * q, v * 0.4, 0.3)
            # drums
            if quiet:
                d.put(big, t0, 0.5, 0.5)
                if b % 2 and part == "hymn2":
                    d.put(mid, t0 + 5 * q, 0.35, 0.6)
            else:
                for i, v in ((0, 1.0), (3, 0.75)) if part != "intro" or b > 3 else ((0, 0.8),):
                    d.put(big, t0 + i * q, v, 0.5)
                if part != "intro" or b > 3:
                    for i, v in ((2, 0.4), (4, 0.35), (5, 0.55)):
                        d.put(mid, t0 + i * q, v * rng.uniform(0.85, 1.1), 0.36 + 0.06 * i)
                    for i in range(6):
                        d.put(tick, t0 + i * q, 0.12 * rng.uniform(0.7, 1.2), 0.72)
                if b == 7:  # a roll into the next eight
                    for i in range(8):
                        d.put(mid, t0 + 3 * q + i * q * 3 / 8, 0.2 + 0.07 * i, 0.4)
            # voices
            if quiet or part in ("b", "a3", "b2"):
                for i, note in enumerate(notes):
                    d.put(play("choir", note + 12, bar), t0, 0.5 if quiet else 0.3, 0.25 + 0.25 * i)
                d.put(play("choir", bass + 12, bar), t0, 0.4 if quiet else 0.25, 0.5)
            if part == "out":
                d.put(play("horn", bass + 12, bar * 0.9), t0, 0.35, 0.4)
        tune = {"a": a_tune, "a2": a_tune, "a3": a_tune, "b": b_tune, "b2": b_tune, "hymn": h_tune, "hymn2": h_tune}.get(part, [])
        for at, note, long in tune:
            t0 = p * 8 * bar + at * q
            if quiet:
                d.put(play("choir", note + 12, long * q), t0, 0.75, 0.5)
                if part == "hymn2":
                    d.put(play("horn", note, long * q), t0, 0.5, 0.4)
            else:
                d.put(play("horn", note, long * q * 0.95), t0, 0.85, 0.4)
                d.put(play("horn", note - 12, long * q * 0.95), t0, 0.5, 0.45)
                if part in ("a3", "b2"):
                    d.put(play("string", note + 12, long * q), t0, 0.35, 0.65)
                    d.put(play("choir", note + 12, long * q), t0, 0.35, 0.55)
    return d.master(0.35, 2.2, 2600, 0, 2.2)


def goat_run_music(rng):
    """A jig, for goats. Two fiddles, a whistle, somebody hitting a barrel, and in the third part the Elder's tune at ten times the speed."""
    q = 0.142
    bar = q * 6
    chords = {"D": (38, [57, 62, 66]), "G": (43, [55, 59, 62]), "A": (45, [57, 61, 64]), "Bm": (47, [54, 59, 62]), "Em": (40, [55, 59, 64]), "F#m": (42, [57, 61, 66])}
    a_line, b_line = ["D", "D", "G", "A", "D", "Bm", "Em", "A"], ["Bm", "F#m", "G", "D", "Em", "Bm", "G", "A"]
    c_line = ["D", "A", "Bm", "F#m", "G", "D", "Em", "A"]
    # quavers, as they'd be sung; None is a breath
    a_tune = [74, 69, 74, 78, 74, 78, 81, 78, 74, 78, 74, 69, 71, 74, 79, 83, 79, 74, 73, 76, 81, 79, 76, 73,
              74, 69, 74, 78, 81, 78, 83, 81, 78, 74, 78, 71, 71, 76, 79, 83, 79, 76, 76, 73, 71, 69, 71, 73]
    b_tune = [83, None, 83, 81, 78, 74, 78, None, 78, 81, 85, 81, 83, 79, 74, 79, 83, 86, 81, 78, 74, 69, 74, 78,
              79, 76, 71, 76, 79, 83, 78, 74, 71, 74, 78, 83, 79, 83, 86, 83, 79, 74, 76, 73, 69, 73, 76, 79]
    c_tune = [(0, 74, 3), (3, 81, 6), (9, 79, 3), (12, 78, 6), (18, 76, 3), (21, 73, 3), (24, 74, 3), (27, 81, 6), (33, 83, 3), (36, 79, 6), (42, 76, 3), (45, 73, 3)]
    plan = [("a", a_line), ("a2", a_line), ("b", b_line), ("b2", b_line), ("c", c_line), ("c2", c_line), ("a3", a_line), ("b3", b_line), ("c3", c_line), ("a4", a_line)]
    d = Desk(bar * 8 * len(plan) + 1.2)
    thump, knock, clap = drum(rng, 74, 0.13, 1.0) * 0.55, drum(rng, 190, 0.05, 1.6) * 0.5, drum(rng, 420, 0.02, 3.0) * 0.4
    for p, (part, line) in enumerate(plan):
        full = part not in ("a", "c")
        for b, name in enumerate(line):
            t0, (bass, notes) = (p * 8 + b) * bar, chords[name]
            for i in (0, 3):
                d.put(play("string", bass + (0 if i == 0 else 7), q * 2.2), t0 + i * q, 0.42, 0.55)
                d.put(thump, t0 + i * q, 0.9 if i == 0 else 0.6, 0.5)
                for k, note in enumerate(notes):
                    d.put(play("pluck", note, q), t0 + (i + 2) * q + k * 0.008, 0.26, 0.25 + 0.2 * k)
                    if full:
                        d.put(play("pluck", note, q), t0 + (i + 1) * q + k * 0.008, 0.13, 0.7 - 0.2 * k)
            if full:
                for i in range(6):
                    d.put(knock, t0 + i * q, (0.5 if i % 3 == 0 else 0.22) * rng.uniform(0.8, 1.15), 0.66)
                d.put(clap, t0 + 3 * q, 0.8, 0.4)
            if b == 7:
                for i in range(5):
                    d.put(knock, t0 + 3 * q + i * q * 0.6, 0.3 + 0.1 * i, 0.4)
        t0 = p * 8 * bar
        if part[0] == "c":
            for at, note, long in c_tune:
                d.put(play("flute", note, long * q * 0.95), t0 + at * q, 0.95, 0.42)
                d.put(play("string", note - 12, long * q * 0.95), t0 + at * q, 0.42, 0.6)
                if full:
                    d.put(play("choir", note - 12, long * q), t0 + at * q, 0.3, 0.5)
            continue
        for i, note in enumerate(a_tune if part[0] == "a" else b_tune):
            if note is None:
                continue
            push = 1.0 if i % 3 == 0 else 0.72
            at = max(0, t0 + i * q + (0.012 if i % 3 == 1 else 0) + rng.uniform(-0.004, 0.004))  # nobody plays a jig quite straight
            d.put(play("string", note, q * 0.85), at, 0.62 * push, 0.38)
            if i % 12 == 0:  # and a flick on the way in
                d.put(play("string", note + 2, 0.03), max(0, at - 0.045), 0.3, 0.38)
            if part[1:] in ("3", "4"):
                d.put(play("flute", note + (12 if part == "a4" else 0), q * 0.8), at, 0.5 * push, 0.62)
            elif full:
                d.put(play("string", note - 12, q * 0.85), at + 0.006, 0.3 * push, 0.64)
    return d.master(0.22, 1.1, 4200, 0, 0.8)


def hollow_music(rng):
    """Glass, a harp somewhere, people humming, and now and then a flute that knows the Elder's tune."""
    step = 7.6
    chords = [(40, [59, 62, 66, 71]), (43, [59, 62, 66, 69]), (38, [57, 61, 66, 69]), (45, [57, 59, 64, 69]),
              (40, [55, 59, 66, 71]), (47, [54, 59, 62, 69]), (43, [55, 59, 66, 74]), (45, [57, 61, 64, 71]),
              (38, [57, 62, 66, 73]), (43, [59, 62, 67, 69]), (40, [59, 62, 66, 67]), (42, [57, 61, 64, 69]), (43, [55, 59, 62, 69]), (40, [59, 64, 66, 71])]
    d = Desk(step * len(chords) + 7)
    for i, (bass, notes) in enumerate(chords):
        t0 = i * step
        for j, note in enumerate([bass, bass + 12] + notes[:3]):
            d.put(play("choir", note, step * 0.95), t0 + rng.uniform(0, 0.2), 0.3 if j < 2 else 0.17, 0.15 + 0.17 * j)
        run = [bass + 12] + notes + [notes[1] + 12, notes[2] + 12]  # the harp goes up it, not every time the same way
        for k in range(8 if i % 3 else 5):
            note = run[(k * (2 if i % 2 else 1)) % len(run)]
            d.put(play("pluck", note, 0.5), t0 + 0.4 + k * step / 9 + rng.uniform(-0.03, 0.03), 0.3 * rng.uniform(0.7, 1.1), 0.3 + 0.05 * k)
        for _ in range(3):
            note, at, pan = rng.choice(notes) + 24, t0 + rng.uniform(0.5, step - 1), rng.uniform(0.1, 0.9)
            for e in range(4):  # and its echo off the far wall
                d.put(play("glass", int(note), 0.6), at + e * 0.62, 0.17 * 0.52 ** e, pan if e % 2 == 0 else 1 - pan)
    motif = [(0, 76, 1.6), (1.7, 83, 1.5), (3.3, 81, 3.0)]
    after = [(0, 78, 1.0), (1.1, 79, 1.0), (2.2, 78, 1.0), (3.3, 74, 1.2), (4.6, 76, 2.6)]
    for start, tune, vol in ((2, motif, 0.3), (4, motif, 0.32), (5, after, 0.3), (8, motif, 0.34), (9, after, 0.32), (12, motif, 0.26)):
        for at, note, long in tune:
            d.put(play("flute", note, long), start * step + 0.8 + at, vol, 0.42)
    return d.master(0.7, 4.5, 3400, 2.5, 6)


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
        jobs[f"dragon/{sp}_name"] = (lambda sp=sp: syllable(sp, rng_for(f"{sp}name")), -20)
    jobs["dragon/purr"] = (lambda: purr(rng_for("purr")), -22)
    for i in (1, 2):
        jobs[f"dragon/hurt{i}"] = (lambda i=i: hurt(rng_for(f"hurt{i}")), -17)
    for i in (1, 2, 3):
        jobs[f"dragon/flap{i}"] = (lambda i=i: flap(rng_for(f"flap{i}")), -19)
    for i in (1, 2):
        jobs[f"dragon/claws{i}"] = (lambda i=i: claws(rng_for(f"claws{i}")), -18)
    for kind, (fn, _) in BREATHS.items():
        for i in (1, 2):
            jobs[f"dragon/breath_{kind}{i}"] = (lambda fn=fn, kind=kind, i=i: fn(rng_for(f"{kind}{i}")), BREATH_LOUD[kind])
    for name, fn, count, loud in BODY:
        for i in range(1, count + 1):
            jobs[f"{name}{i}"] = (lambda name=name, fn=fn, i=i: fn(rng_for(f"{name}{i}")), loud)
    for i, cries in enumerate((3, 1, 5)):
        jobs[f"bird/gull{i + 1}"] = (lambda i=i, cries=cries: gull(rng_for(f"gull{i}"), cries), -22)
    for i in range(2):
        jobs[f"bird/kite{i + 1}"] = (lambda i=i: kite(rng_for(f"kite{i}")), -24)
    for i, tune in enumerate(PEEPS):
        jobs[f"dragon/peep{i + 1}"] = (lambda i=i, tune=tune: peep(rng_for(f"peep{i}"), tune), -20)
    jobs["ambient/crossing"] = (lambda: crossing(rng_for("crossing")), -18)
    jobs["tyrant/song"] = (lambda: tyrant_song(rng_for("freesong")), -14)
    jobs["star/fall"] = (lambda: star_fall(rng_for("fall")), -22)
    jobs["star/chime"] = (lambda: star_chime(rng_for("chime")), -19)
    jobs["elder/song1"] = (lambda: elder_song(rng_for("song1"), [(82.4, 2.6), (123.5, 3.0), (110.0, 3.4)]), -15)
    jobs["elder/song2"] = (lambda: elder_song(rng_for("song2"), [(110.0, 2.4), (92.5, 2.4), (146.8, 3.0), (82.4, 3.2)]), -15)
    jobs["dragon/lullaby"] = (lambda: lullaby(rng_for("lullaby")), -20)
    for i in (1, 2):
        jobs[f"item/rope{i}"] = (lambda i=i: rope(rng_for(f"rope{i}")), -18)
        jobs[f"item/net{i}"] = (lambda i=i: net_throw(rng_for(f"net{i}")), -19)
    for i, words in enumerate((("ma", "ue", "ao"), ("eo", "ai", "ma", "ou"), ("oa", "ie"), ("au", "me", "oe", "ia", "am"), ("ie", "ao", "eu"))):
        jobs[f"folk/murmur{i + 1}"] = (lambda i=i, words=words: murmur(rng_for(f"murmur{i}"), words), -23)
    jobs["gate/open"] = (lambda: gate(rng_for("gate")), -17)
    jobs["horn/call"] = (lambda: horn_call(rng_for("horn")), -16)
    jobs["tyrant/roar"] = (lambda: tyrant("roar", rng_for("tyrant")), -13)
    jobs["tyrant/inhale"] = (lambda: tyrant("inhale", rng_for("inhale")), -15)
    jobs["tyrant/breathe"] = (lambda: tyrant("breathe", rng_for("breathe")), -20)
    jobs["ambient/hollow"] = (lambda: hollow_air(rng_for("air")), None)
    for i, sp in enumerate(("tidewyrm", "nightglide", "lumenmoth", "cinderhorn")):
        jobs[f"ambient/far{i + 1}"] = (lambda sp=sp: hollow_far(rng_for("far" + sp), sp), -31)
    for i in (1, 2, 3):
        jobs[f"item/ball{i}"] = (lambda i=i: ball(rng_for(f"ball{i}")), -20)
    for i in (1, 2):
        jobs[f"item/lantern{i}"] = (lambda i=i: lantern_release(rng_for(f"lantern{i}")), -24)
    jobs["music/lanterns"] = (lambda: lantern_music(rng_for("lanterns")), -22)
    jobs["music/high_air"] = (lambda: high_air(rng_for("music")), -24)
    jobs["music/hollow"] = (lambda: hollow_music(rng_for("hollow")), -23)
    jobs["music/goat_run"] = (lambda: goat_run_music(rng_for("goats")), -21)
    jobs["music/tyrant"] = (lambda: tyrant_music(rng_for("tyrantmusic")), -17)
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


def render(name):
    make, loud = everything()[name]
    x = make()
    return name, (x if loud is None else finish(x, loud)).astype(np.float32)  # no loudness given: it's a loop, leave its ends alone


def main():
    if not os.path.exists(BLENDER):
        raise SystemExit("Blender not found; set BLENDER to its executable")
    names = [n for n in everything() if len(sys.argv) < 2 or any(a in n for a in sys.argv[1:])]
    names.sort(key=lambda n: not n.startswith("music/"))  # the long ones first
    with tempfile.TemporaryDirectory() as tmp, multiprocessing.Pool(min(5, len(names))) as pool:
        todo = []
        for name, x in pool.imap_unordered(render, names):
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
        event(f"dragon.{sp}.name", [f"dragon/{sp}_name"], f"{sp.capitalize()} says something short")
    event("dragon.purr", ["dragon/purr"], "Dragon purrs")
    event("dragon.hurt", ["dragon/hurt1", "dragon/hurt2"], "Dragon hurts")
    event("dragon.flap", ["dragon/flap1", "dragon/flap2", "dragon/flap3"], "Wings beat")
    event("dragon.claws", ["dragon/claws1", "dragon/claws2"], "Claws close")
    for kind, (_, words) in BREATHS.items():
        event(f"dragon.breath.{kind}", [f"dragon/breath_{kind}{i}" for i in (1, 2)], words)
    event("dragon.snore", ["dragon/snore1", "dragon/snore2"], "Dragon snores")
    event("dragon.wet_shake", ["dragon/wet_shake1", "dragon/wet_shake2"], "Dragon shakes itself dry")
    event("dragon.sneeze", ["dragon/sneeze1", "dragon/sneeze2"], "Dragon sneezes")
    event("dragon.chew", ["dragon/chew1", "dragon/chew2", "dragon/chew3"], "Dragon chews")
    event("dragon.thud", ["dragon/thud1", "dragon/thud2"], "Something big lands")
    event("dragon.wing_snap", ["dragon/wing_snap1", "dragon/wing_snap2"], "Wings snap")
    event("dragon.dig", ["dragon/dig1", "dragon/dig2"], "Paws dig")
    event("dragon.peep", ["dragon/peep1", "dragon/peep2", "dragon/peep3"], "Hatchling peeps")
    event("dragon.hum", ["dragon/hum1"], "Dragon hums")
    event("bird.gull", ["bird/gull1", "bird/gull2", "bird/gull3"], "Gulls cry")
    event("bird.kite", ["bird/kite1", "bird/kite2"], "Something calls, high up")
    event("egg.tick", ["egg/tick1", "egg/tick2", "egg/tick3"], "Something taps inside the egg")
    event("egg.crack", ["egg/crack1", "egg/crack2"], "Egg cracks")
    event("egg.hatch", ["egg/hatch1"], "Egg hatches")
    event("star.fall", ["star/fall"], "Star falls")
    event("star.chime", ["star/chime"], "Star rings")
    event("elder.song", ["elder/song1", "elder/song2"], "The Elder sings")
    event("dragon.lullaby", ["dragon/lullaby"], "Something hums")
    event("rope.cut", ["item/rope1", "item/rope2"], "Rope gives way")
    event("net.throw", ["item/net1", "item/net2"], "Net whirls")
    event("folk.murmur", [f"folk/murmur{i}" for i in range(1, 6)], "Somebody speaks")
    event("gate.open", ["gate/open"], "The air opens")
    event("horn.call", ["horn/call"], "Horn sounds")
    event("tyrant.roar", ["tyrant/roar"], "The Bound One roars")
    event("tyrant.inhale", ["tyrant/inhale"], "It breathes in")
    event("tyrant.breathe", ["tyrant/breathe"], "Something huge breathes")
    event("tyrant.song", ["tyrant/song"], "The big one sings")
    event("ambient.crossing", ["ambient/crossing"], "A great many dragons pass over")
    event("ambient.hollow", ["ambient/hollow"])
    event("ambient.hollow_far", [f"ambient/far{i}" for i in range(1, 5)])
    event("ball.bounce", [f"item/ball{i}" for i in (1, 2, 3)], "Ball bounces")
    event("lantern.release", ["item/lantern1", "item/lantern2"], "Lantern fills")
    event("music.lanterns", ["music/lanterns"], stream=True)
    event("music.high_air", ["music/high_air"], stream=True)
    event("music.hollow", ["music/hollow"], stream=True)
    event("music.goat_run", ["music/goat_run"], stream=True)
    event("music.tyrant", ["music/tyrant"], stream=True)
    json.dump(events, open(os.path.join(ASSETS, "sounds.json"), "w"), indent=2)
    merged = json.load(open(LANG)) if os.path.exists(LANG) else {}
    merged.update(lang)
    with open(LANG, "w") as f:
        json.dump(merged, f, indent=2, ensure_ascii=False)
        f.write("\n")
    print(len(todo), "sounds written")


if __name__ == "__main__":
    main()

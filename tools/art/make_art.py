"""
Builds every image in docs/art from code, so the look stays consistent and can be regenerated.

    python3 tools/art/make_art.py --fonts <folder with InstrumentSerif-*.ttf and GeistMono.ttf>

Fonts (SIL Open Font License, from Google Fonts): Instrument Serif, Geist Mono.
"""
import argparse, math, os, random
import numpy as np
from PIL import Image, ImageDraw

import halftone as ht
from halftone import PAPER, INK, EMBER, EMBER_HOT, SKY_TOP, SKY_BOTTOM

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.normpath(os.path.join(HERE, "..", "..", "docs", "art"))

VERSION_LINE = "PHASE 01 / 09"


# ------------------------------------------------------------------ hero
HERO_CLOUDS = [
    # (cx, cy, rx, ry, strength) in a 1600 x 640 frame
    (1380, 520, 300, 120, 1.0),
    (1520, 300, 160, 140, 0.9),
    (230, 120, 240, 60, 0.75),
    (660, 590, 220, 60, 0.7),
    (980, 70, 120, 38, 0.55),
    (60, 430, 110, 50, 0.5),
]


def hero_frame(fonts, phase, w=1600, h=640, dragon_w=560, dragon_xy=(770, 128), drift=0.0, flicker=0, clear_word=False):
    s = w / 1600
    img = ht.sky(w, h)
    blobs = [(cx * s + drift * s, cy * s, rx * s, ry * s, st) for cx, cy, rx, ry, st in HERO_CLOUDS]
    field = ht.cloud_field(w, h, blobs, seed=11)
    # keep the corners where labels sit clear of cloud
    field = ht.clear_zones(field, [
        (0, 0, 380 * s, 70 * s), (w - 520 * s, 0, w, 70 * s),
        (w - 470 * s, h - 80 * s, w, h), (0, h - 80 * s, 560 * s, h),
    ] + ([(0, h - 330 * s, 760 * s, h)] if clear_word else []), feather=50 * s)
    ht.draw_dots(img, field, grid=max(6, round(12 * s)), colour=PAPER, min_d=0.06)

    # dragon in block pixels; a soft shadow pass in deep blue gives it depth against the clouds
    dw = round(dragon_w * s)
    dx, dy = dragon_xy[0] * s, dragon_xy[1] * s + 10 * s * math.sin(2 * math.pi * phase)
    grid = max(5, round(12 * s))
    ht.draw_dragon(img, phase, dw, (dx, dy), grid)

    # ember breath from the snout
    sx, sy = ht.snout_point(dw, phase)
    ht.draw_ember(img, (dx + sx, dy + sy - grid / 2), length=260 * s, spread=46 * s, grid=grid, flicker_seed=flicker)

    # type
    ht.text(img, (48 * s, 44 * s), "[ SKYBORNE DRAGONS ]", fonts.mono(round(17 * s)), PAPER, anchor="lt", tracking=1.5 * s)
    ht.text(img, (w - 48 * s, 44 * s), "[ MINECRAFT JAVA 26.3 · NEOFORGE ]", fonts.mono(round(17 * s)), PAPER, anchor="rt", tracking=1.5 * s)
    ht.text(img, (40 * s, h - 124 * s), "Skyborne", fonts.serif_italic(round(210 * s)), PAPER, anchor="ls")
    ht.text(img, (52 * s, h - 46 * s), "TAME  ·  RAISE  ·  BOND  ·  FLY", fonts.mono(round(18 * s)), PAPER, anchor="ls", tracking=2 * s)
    ht.text(img, (w - 48 * s, h - 48 * s), f"{VERSION_LINE}  [ IN FLIGHT ]", fonts.mono(round(17 * s)), PAPER, anchor="rs", tracking=1.5 * s)
    return img


# ------------------------------------------------------------------ species field guide
SPECIES = [
    # number, name, class, breath, skill, home, sky top, sky bottom, dot colour, weather, dragon tweak
    ("01", "Nightglide", "SHADOW CLASS", "Plasma bolt", "Stealth dive", "Night cliffs",
     "#060a1f", "#1b2a5e", "#cfd8ff", "stars", "sleek"),
    ("02", "Cinderhorn", "BOULDER CLASS", "Lava spit", "Ground slam", "Volcano rims",
     "#3b1020", "#c4643a", "#ffd2a8", "ash", "bulky"),
    ("03", "Tidewyrm", "TIDAL CLASS", "Scalding jet", "Deep dive", "Open ocean",
     "#04343f", "#0f7f86", "#bff3ee", "bubbles", "serpent"),
    ("04", "Rimeback", "FROST CLASS", "Ice path", "Endless glide", "Snow peaks",
     "#5b6fae", "#c9e6e2", "#ffffff", "snow", "glide"),
    ("05", "Twinstorm", "STORM CLASS", "Lightning arc", "Cloud dash", "Thunderheads",
     "#1d1b2e", "#5b5878", "#f2e46b", "rain", "twin"),
    ("06", "Thornquill", "SPIKE CLASS", "Spine volley", "Spin shield", "Meadow hills",
     "#2f5d2a", "#b9d77a", "#f6f0c2", "pollen", "spiky"),
]


def weather_field(kind, w, h, seed):
    rng = np.random.default_rng(seed)
    f = np.zeros((h, w))
    if kind == "stars":
        for _ in range(70):
            x, y = rng.integers(0, w), rng.integers(0, int(h * 0.75))
            f[y, x] = rng.uniform(0.25, 1.0)
    elif kind in ("snow", "pollen", "ash"):
        for _ in range(140 if kind == "snow" else 90):
            x, y = rng.integers(0, w), rng.integers(0, h)
            f[y, x] = rng.uniform(0.3, 0.9)
    elif kind == "bubbles":
        for _ in range(26):  # columns of rising bubbles
            x = rng.integers(0, w)
            for y in range(rng.integers(h // 3, h), 0, -rng.integers(14, 30)):
                if rng.random() < 0.7:
                    f[y, x] = rng.uniform(0.3, 1.0) * (y / h)
    return f


TEXT_ZONES = lambda w, h: [(0, 0, w, 64), (0, h - 200, w, h)]


def _in_zones(x, y, zones, pad=6):
    return any(x0 - pad <= x <= x1 + pad and y0 - pad <= y <= y1 + pad for x0, y0, x1, y1 in zones)


def draw_weather(img, kind, colour, seed):
    w, h = img.size
    zones = TEXT_ZONES(w, h)
    d = ImageDraw.Draw(img)
    rng = random.Random(seed)
    if kind == "rain":
        for _ in range(110):  # slanted rain made of short block streaks
            x, y = rng.uniform(0, w), rng.uniform(0, h)
            if _in_zones(x, y, zones, 14):
                continue
            for i in range(3):
                d.rectangle((x - i * 3, y + i * 6, x - i * 3 + 2, y + i * 6 + 4), fill=(170, 170, 200))
        return
    f = weather_field(kind, w, h, seed)
    ys, xs = np.nonzero(f)
    for y, x in zip(ys, xs):
        if _in_zones(x, y, zones):
            continue
        r = 1 + f[y, x] * (2.6 if kind != "bubbles" else 4.2)
        if kind == "bubbles":
            d.ellipse((x - r, y - r, x + r, y + r), outline=colour, width=1)
        else:
            d.ellipse((x - r, y - r, x + r, y + r), fill=colour)


def species_card(fonts, spec, w=480, h=600, seed=0):
    num, name, klass, breath, skill, home, top, bottom, dot, weather, tweak = spec
    img = ht.sky(w, h, ht.hexrgb(top), ht.hexrgb(bottom))
    draw_weather(img, weather, ht.hexrgb(dot), seed)

    # a cloud bank behind the dragon in the species' own dot colour
    field = ht.cloud_field(w, h, [(w * 0.78, h * 0.6, 170, 60, 0.75), (w * 0.12, h * 0.3, 120, 40, 0.5)], seed=seed + 3)
    field = ht.clear_zones(field, TEXT_ZONES(w, h), feather=30)
    ht.draw_dots(img, field, grid=10, colour=ht.hexrgb(dot), min_d=0.1)

    # the dragon, varied per species
    from dragon_shape import parts, W, H
    phase = {"glide": 0.0, "bulky": 0.5, "sleek": 0.12, "twin": 0.3, "spiky": 0.62, "serpent": 0.25}[tweak]
    dw = 470
    p = parts(phase, (dw, round(dw * H / W)))
    arr = {k: np.asarray(v, dtype=float) / 255.0 for k, v in p.items() if k != "eye"}
    if tweak == "bulky":  # heavier, taller body, stubby wings
        b = Image.fromarray((arr["body"] * 255).astype("uint8")).resize((dw, round(dw * H / W * 1.0)))
        arr["body"] = np.asarray(b, dtype=float) / 255.0
        for k in (-6, -12, 5):  # thicker, heavier body
            arr["body"] = np.maximum(arr["body"], np.roll(arr["body"], k, axis=0) * (np.arange(dw) > dw * 0.3)[None, :])
        # stubby wings: shrink the wing masks toward the shoulder
        for key in ("near_wing", "far_wing", "bones"):
            im = Image.fromarray((arr[key] * 255).astype("uint8"))
            small = im.resize((int(dw * 0.62), int(im.height * 0.62)))
            canvas = Image.new("L", im.size, 0)
            canvas.paste(small, (int(dw * 0.22), int(im.height * 0.3)))
            arr[key] = np.asarray(canvas, dtype=float) / 255.0
    if tweak == "serpent":  # no wings, long body
        arr["near_wing"] *= 0
        arr["far_wing"] *= 0
        arr["bones"] *= 0
    if tweak == "twin":  # a second neck and head
        shifted = np.roll(np.roll(arr["body"], -26, axis=0), -14, axis=1)
        mask = np.zeros_like(shifted)
        mask[:, int(dw * 0.62):] = 1
        arr["body"] = np.maximum(arr["body"], shifted * mask)
    if tweak == "spiky":  # spines along the back
        col_top = np.argmax(arr["body"] > 0.5, axis=0)
        sp = arr["body"].copy()
        for x in range(int(dw * 0.08), int(dw * 0.8), 16):
            y0 = col_top[x]
            if y0 > 0:
                for k in range(1, 22):  # tall triangular spines, leaning back
                    half = max(0, 6 - k // 4)
                    xx = x - k // 3
                    sp[max(0, y0 - k), max(0, xx - half): xx + half + 1] = 1
        arr["body"] = sp
    whole = np.maximum(np.maximum(arr["far_wing"], arr["body"]), arr["near_wing"])
    grid = 8
    ox, oy = 10, 96
    ink = ht.INK if weather not in ("stars", "rain") else (8, 8, 14)
    wing = (46, 44, 72) if weather != "ash" else (70, 30, 30)
    far_col = tuple(int(c * 0.75) for c in ht.hexrgb(bottom))
    ht.draw_blocks(img, whole, (ox + 4, oy + 6), grid, tuple(int(c * 0.6) for c in ht.hexrgb(bottom)), gap=0.1)
    ht.draw_blocks(img, arr["far_wing"], (ox, oy), grid, far_col, gap=0.1)
    ht.draw_blocks(img, arr["body"], (ox, oy), grid, ink, gap=0.1)
    ht.draw_blocks(img, arr["near_wing"], (ox, oy), grid, wing, gap=0.1)
    ht.draw_blocks(img, arr["bones"] * arr["near_wing"], (ox, oy), grid, ink, gap=0.1, min_c=0.22)
    ex, ey = p["eye"]
    d = ImageDraw.Draw(img)
    eye_col = {"rain": (242, 228, 107), "bubbles": (120, 255, 230), "snow": (140, 220, 255)}.get(weather, ht.EMBER_HOT)
    gx, gy = ox + (ex // grid) * grid, oy + (ey // grid) * grid
    d.rectangle((gx + 1, gy + 1, gx + grid - 2, gy + grid - 2), fill=eye_col)
    if tweak == "twin":
        d.rectangle((gx + 1 - 16, gy + 1 - 24, gx + grid - 2 - 16, gy + grid - 2 - 24), fill=eye_col)

    # card chrome: number, name, class, stats (dark ink on light skies)
    light = sum(ht.hexrgb(bottom)) / 3 > 170
    paper = ht.INK if light else ht.PAPER
    ht.text(img, (24, 26), f"No. {num}", fonts.mono(15), paper, anchor="lt", tracking=1.2)
    ht.text(img, (w - 24, 26), "[ FIELD GUIDE ]", fonts.mono(15), paper, anchor="rt", tracking=1.2)
    ht.text(img, (22, h - 118), name, fonts.serif_italic(76), paper, anchor="ls")
    ht.text(img, (26, h - 88), klass, fonts.mono(14), paper, anchor="ls", tracking=1.6)
    d.line((24, h - 74, w - 24, h - 74), fill=paper, width=1)
    cols = [("BREATH", breath), ("SKILL", skill), ("HOME", home)]
    cw = (w - 48) / 3
    for i, (label, val) in enumerate(cols):
        x = 24 + i * cw
        ht.text(img, (x, h - 48), label, fonts.mono(12), paper, anchor="ls", tracking=1.4)
        ht.text(img, (x, h - 24), val, fonts.serif(22), paper, anchor="ls")
    # holo-foil edge: a thin iridescent frame (from the "holo, foil & collectibles" board)
    for i, c in enumerate([(255, 196, 216), (153, 237, 255), (155, 224, 143), (242, 228, 107), (255, 196, 216)]):
        d.rectangle((i, i, w - 1 - i, h - 1 - i), outline=c)
    return img


def field_guide(fonts):
    cw, ch, gap = 480, 600, 30
    W2, H2 = cw * 3 + gap * 4, ch * 2 + gap * 3
    sheet = Image.new("RGB", (W2, H2), ht.PAPER)
    for i, spec in enumerate(SPECIES):
        card = species_card(fonts, spec, cw, ch, seed=40 + i)
        x = gap + (i % 3) * (cw + gap)
        y = gap + (i // 3) * (ch + gap)
        sheet.paste(card, (x, y))
    return sheet


# ------------------------------------------------------------------ roadmap
PHASES = [
    ("00", "Setup"), ("01", "First dragon"), ("02", "Flight"), ("03", "Bond"), ("04", "Breath"),
    ("05", "Life cycle"), ("06", "Real art"), ("07", "Species"), ("08", "World"), ("09", "Ace + polish"),
]
DONE = 2  # phases 00 and 01 are done


def roadmap(fonts, w=1600, h=460):
    img = ht.sky(w, h)
    field = ht.cloud_field(w, h, [(1450, 400, 260, 80, 0.8), (150, 420, 220, 60, 0.6), (820, 40, 200, 40, 0.5)], seed=7)
    field = ht.clear_zones(field, [(0, 60, w, 380)], feather=40)
    ht.draw_dots(img, field, grid=12, colour=ht.PAPER, min_d=0.08)
    d = ImageDraw.Draw(img)
    # flight path: a gentle climbing curve of round dots through 10 waypoints
    xs = [90 + i * (w - 180) / (len(PHASES) - 1) for i in range(len(PHASES))]
    ys = [300 - 150 * (i / (len(PHASES) - 1)) ** 0.8 - 26 * math.sin(i * 1.3) for i in range(len(PHASES))]
    pts = []
    for i in range(len(xs) - 1):
        for t in np.linspace(0, 1, 26, endpoint=False):
            pts.append((xs[i] + (xs[i + 1] - xs[i]) * t, ys[i] + (ys[i + 1] - ys[i]) * (3 * t * t - 2 * t * t * t)))
    for j, (x, y) in enumerate(pts):
        done = x <= xs[DONE - 1] + 1
        r = 3.2 if done else 2.2
        d.ellipse((x - r, y - r, x + r, y + r), fill=ht.PAPER if done else (200, 220, 250))
    for i, ((num, name), x, y) in enumerate(zip(PHASES, xs, ys)):
        s = 22
        if i < DONE:
            d.rectangle((x - s / 2, y - s / 2, x + s / 2, y + s / 2), fill=ht.INK)
        elif i == DONE:
            d.rectangle((x - s / 2 - 4, y - s / 2 - 4, x + s / 2 + 4, y + s / 2 + 4), fill=ht.EMBER)
        else:
            d.rectangle((x - s / 2, y - s / 2, x + s / 2, y + s / 2), outline=ht.PAPER, width=2)
        ht.text(img, (x, y + 44), num, fonts.mono(15), ht.PAPER, anchor="ms", tracking=1)
        ht.text(img, (x, y + 76), name, fonts.serif_italic(30), ht.PAPER, anchor="ms")
    # the dragon at the next waypoint
    ht.draw_dragon(img, 0.1, 150, (xs[DONE] - 70, ys[DONE] - 112), 4, shadow=None)
    ht.text(img, (40, 40), "[ FLIGHT PLAN ]", fonts.mono(16), ht.PAPER, anchor="lt", tracking=1.5)
    x = w - 40
    for label, style in (("AHEAD", "open"), ("NEXT", "ember"), ("DONE", "ink")):
        ht.text(img, (x, 40), label, fonts.mono(16), ht.PAPER, anchor="rt", tracking=1.5)
        x -= len(label) * 11.5 + 30
        box = (x, 41, x + 14, 55)
        if style == "open":
            d.rectangle(box, outline=ht.PAPER, width=2)
        else:
            d.rectangle(box, fill=ht.EMBER if style == "ember" else ht.INK)
        x -= 26
    return img


# ------------------------------------------------------------------ icon / logo
def icon(size=512):
    """Mod logo and avatar: the dragon's head in big block pixels, ember eye, on a sky tile with one cloud."""
    from dragon_shape import parts, W, H, OFFSET_Y
    big = 2400
    p = parts(0.0, (big, round(big * H / W)))
    s = big / W
    # crop around the head and neck
    x0, y0 = int(408 * s), int((34 + OFFSET_Y) * s)
    crop = (x0, y0, x0 + int(156 * s), y0 + int(156 * s))
    img = ht.sky(size, size)
    field = ht.cloud_field(size, size, [(size * 0.2, size * 0.86, size * 0.45, size * 0.14, 1.0)], seed=5)
    ht.draw_dots(img, field, grid=max(8, size // 32), colour=ht.PAPER, min_d=0.08)
    body = np.asarray(p["body"].crop(crop).resize((size, size), Image.LANCZOS), dtype=float) / 255.0
    grid = size // 16
    ht.draw_blocks(img, body, (grid * 0.35, grid * 0.5), grid, (11, 60, 140), gap=0.08)
    ht.draw_blocks(img, body, (0, 0), grid, ht.INK, gap=0.08)
    ex, ey = p["eye"]
    ex, ey = (ex - x0) * size / (crop[2] - crop[0]), (ey - y0) * size / (crop[3] - crop[1])
    d = ImageDraw.Draw(img)
    gx, gy = (ex // grid) * grid, (ey // grid) * grid
    d.rectangle((gx + 2, gy + 2, gx + grid - 3, gy + grid - 3), fill=ht.EMBER_HOT)
    return img


def social(fonts):
    return hero_frame(fonts, 0.08, w=1280, h=640, dragon_w=560, dragon_xy=(820, 150), clear_word=True)


def hero_gif(fonts, path, frames=18, w=1200, h=480):
    rgb = [hero_frame(fonts, i / frames, w=w, h=h, flicker=i) for i in range(frames)]
    # one shared palette for every frame, built from a few frames plus big swatches of the accent colours
    # so quantising never drops the ember breath or the eye
    swatch_cols = [EMBER, EMBER_HOT, INK, PAPER, (46, 44, 72), (24, 58, 128), (11, 60, 140)]
    montage = Image.new("RGB", (w, h * 3 + 70))
    for k, idx in enumerate((0, frames // 3, 2 * frames // 3)):
        montage.paste(rgb[idx], (0, h * k))
    dd = ImageDraw.Draw(montage)
    for k, c in enumerate(swatch_cols):
        dd.rectangle((k * (w // len(swatch_cols)), h * 3, (k + 1) * (w // len(swatch_cols)), h * 3 + 70), fill=c)
    pal = montage.quantize(colors=128, method=Image.Quantize.MEDIANCUT, dither=Image.Dither.NONE)
    imgs = [im.quantize(palette=pal, dither=Image.Dither.NONE) for im in rgb]
    imgs[0].save(path, save_all=True, append_images=imgs[1:], duration=70, loop=0, optimize=True, disposal=1)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--fonts", required=True)
    ap.add_argument("--only", default="")
    ap.add_argument("--out", default=OUT)
    args = ap.parse_args()
    fonts = ht.Fonts(args.fonts)
    os.makedirs(args.out, exist_ok=True)
    want = lambda n: args.only in ("", n)

    if args.only == "test":
        hero_frame(fonts, 0.08).save(os.path.join(args.out, "hero_test.png"))
        return
    if want("hero"):
        hero_frame(fonts, 0.08).save(os.path.join(args.out, "hero.png"), optimize=True)
        hero_gif(fonts, os.path.join(args.out, "hero.gif"))
    if want("social"):
        social(fonts).save(os.path.join(args.out, "social-preview.png"), optimize=True)
    if want("guide"):
        field_guide(fonts).save(os.path.join(args.out, "field-guide.png"), optimize=True)
    if want("roadmap"):
        roadmap(fonts).save(os.path.join(args.out, "flight-plan.png"), optimize=True)
    if want("icon"):
        ic = icon(512)
        ic.save(os.path.join(args.out, "icon.png"), optimize=True)
        logo = os.path.normpath(os.path.join(HERE, "..", "..", "src", "main", "resources", "logo.png"))
        ic.resize((256, 256), Image.LANCZOS).save(logo, optimize=True)


if __name__ == "__main__":
    main()

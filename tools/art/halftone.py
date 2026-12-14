"""
Halftone sky toolkit for the Skyborne art: blue sky, round-dot clouds, a dragon made of square block pixels.

The look comes from Ege's reference library:
  - Lio Studio: "blue sky, halftone clouds, one small animal in dots"; dot radius = density x constant on a fixed grid.
  - Locomotive: a sky broken into big pixels; copper as the one warm colour.
  - Stripe Press: serif italic display with tiny mono labels in [ brackets ].
"""
import math, random
import numpy as np
from PIL import Image, ImageDraw, ImageFont

from dragon_shape import silhouette

# ------------------------------------------------------------------ palette
SKY_TOP = (15, 86, 189)      # #0f56bd
SKY_BOTTOM = (110, 164, 234)  # #6ea4ea
PAPER = (244, 243, 238)       # #f4f3ee
INK = (20, 7, 0)              # #140700 warm black
EMBER = (196, 100, 58)        # #c4643a copper
EMBER_HOT = (255, 150, 72)
LEAF = (155, 224, 143)        # #9be08f, Lio's small green


def hexrgb(h):
    h = h.lstrip("#")
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


def sky(w, h, top=SKY_TOP, bottom=SKY_BOTTOM):
    t = np.linspace(0, 1, h)[:, None]
    t = t ** 1.15
    arr = np.zeros((h, w, 3))
    for c in range(3):
        arr[:, :, c] = top[c] + (bottom[c] - top[c]) * t
    return Image.fromarray(arr.astype("uint8"), "RGB")


def cloud_field(w, h, blobs, seed=1):
    """Density field 0..1 made of soft elliptical blobs. blobs: (cx, cy, rx, ry, strength)."""
    rng = np.random.default_rng(seed)
    yy, xx = np.mgrid[0:h, 0:w].astype(float)
    f = np.zeros((h, w))
    for cx, cy, rx, ry, s in blobs:
        # each cloud is a cluster of smaller puffs, so edges are lumpy rather than oval
        for _ in range(9):
            px, py = cx + rng.normal(0, rx * 0.45), cy + rng.normal(0, ry * 0.35)
            prx, pry = rx * rng.uniform(0.35, 0.7), ry * rng.uniform(0.45, 0.9)
            f += s * 0.42 * np.exp(-(((xx - px) / prx) ** 2 + ((yy - py) / pry) ** 2))
    return np.clip(f, 0, 1)


def clear_zones(field, zones, feather=40):
    """Fade the cloud field to zero inside rectangles (x0, y0, x1, y1), with a soft edge."""
    h, w = field.shape
    yy, xx = np.mgrid[0:h, 0:w].astype(float)
    keep = np.ones_like(field)
    for x0, y0, x1, y1 in zones:
        dx = np.maximum(np.maximum(x0 - xx, xx - x1), 0)
        dy = np.maximum(np.maximum(y0 - yy, yy - y1), 0)
        dist = np.hypot(dx, dy)
        keep = np.minimum(keep, np.clip(dist / feather, 0, 1))
    return field * keep


def draw_dots(img, field, grid, colour, max_r=None, min_d=0.08, offset=(0, 0), jitter=0.0, seed=3):
    """Round halftone dots: radius = density x constant (Lio Studio)."""
    d = ImageDraw.Draw(img)
    max_r = max_r or grid * 0.42
    rng = random.Random(seed)
    h, w = field.shape
    for gy in range(grid // 2, h, grid):
        for gx in range(grid // 2, w, grid):
            v = field[gy, gx]
            if v < min_d:
                continue
            r = max(0.9, v * max_r * (1 + rng.uniform(-jitter, jitter)))
            x, y = gx + offset[0], gy + offset[1]
            d.ellipse((x - r, y - r, x + r, y + r), fill=colour)


def draw_blocks(img, coverage, origin, grid, colour, gap=0.12, min_c=0.1, shade=None):
    """Square 'block pixel' halftone: square side grows with coverage. coverage is a float array 0..1."""
    d = ImageDraw.Draw(img)
    ox, oy = origin
    h, w = coverage.shape
    for gy in range(0, h, grid):
        for gx in range(0, w, grid):
            cell = coverage[gy:gy + grid, gx:gx + grid]
            c = float(cell.mean()) if cell.size else 0
            if c < min_c:
                continue
            side = grid * (1 - gap) * (0.55 + 0.45 * c)
            x, y = ox + gx + (grid - side) / 2, oy + gy + (grid - side) / 2
            col = shade(gx, gy, c) if shade else colour
            d.rectangle((x, y, x + side, y + side), fill=col)


def dragon_coverage(phase, width):
    """Silhouette at a given pixel width, as a 0..1 numpy array."""
    from dragon_shape import W, H
    hgt = round(width * H / W)
    sil = silhouette(phase, (width, hgt))
    return np.asarray(sil, dtype=float) / 255.0


def draw_dragon(img, phase, width, origin, grid, body=INK, wing=(46, 44, 72), far=(24, 58, 128),
                bones=INK, eye=EMBER_HOT, shadow=(11, 60, 140), gap=0.1):
    """The layered block-pixel dragon: far wing tinted toward the sky, dark body, lighter membrane, ember eye."""
    from dragon_shape import parts, W, H
    hgt = round(width * H / W)
    p = parts(phase, (width, hgt))
    arr = {k: np.asarray(v, dtype=float) / 255.0 for k, v in p.items() if k != "eye"}
    whole = np.maximum(np.maximum(arr["far_wing"], arr["body"]), arr["near_wing"])
    ox, oy = origin
    if shadow:
        draw_blocks(img, whole, (ox + grid * 0.5, oy + grid * 0.7), grid, shadow, gap=gap)
    draw_blocks(img, arr["far_wing"], (ox, oy), grid, far, gap=gap)
    draw_blocks(img, arr["body"], (ox, oy), grid, body, gap=gap)
    # near wing: membrane blocks, with bone blocks over it
    near = np.clip(arr["near_wing"] - arr["body"] * 0.0, 0, 1)
    draw_blocks(img, near, (ox, oy), grid, wing, gap=gap)
    draw_blocks(img, arr["bones"] * arr["near_wing"], (ox, oy), grid, bones, gap=gap, min_c=0.22)
    # glowing eye: one ember block snapped to the grid
    ex, ey = p["eye"]
    gx, gy = ox + (ex // grid) * grid, oy + (ey // grid) * grid
    d = ImageDraw.Draw(img)
    d.rectangle((gx + 1, gy + 1, gx + grid - 2, gy + grid - 2), fill=eye)
    return hgt


def snout_point(width, phase):
    """Where the breath starts, in the dragon image's pixel space."""
    from dragon_shape import W, H, OFFSET_Y
    bob = -6 * math.cos(2 * math.pi * phase)
    s = width / W
    return (548 * s, (106 + bob + OFFSET_Y) * s)


def draw_ember(img, start, length, spread, grid, flicker_seed, alpha_scale=1.0):
    """A cone of copper blocks: fire breath / ember trail drifting from the snout."""
    d = ImageDraw.Draw(img)
    rng = random.Random(flicker_seed)
    sx, sy = start
    n = int(length / grid)
    for i in range(1, n):
        t = i / n
        width_here = spread * (0.15 + t)
        rows = max(1, int(width_here / grid))
        for j in range(-rows, rows + 1):
            if rng.random() > (1 - t) * 0.95 * alpha_scale:
                continue
            x = sx + i * grid
            y = sy + j * grid + rng.uniform(-grid * 0.3, grid * 0.3)
            side = grid * (0.85 - 0.55 * t) * rng.uniform(0.6, 1.0)
            col = EMBER_HOT if (t < 0.35 and rng.random() < 0.6) else EMBER
            d.rectangle((x, y, x + side, y + side), fill=col)


# ------------------------------------------------------------------ type
class Fonts:
    def __init__(self, folder):
        self.folder = folder

    def serif_italic(self, size):
        return ImageFont.truetype(f"{self.folder}/InstrumentSerif-Italic.ttf", size)

    def serif(self, size):
        return ImageFont.truetype(f"{self.folder}/InstrumentSerif-Regular.ttf", size)

    def mono(self, size, weight=500):
        f = ImageFont.truetype(f"{self.folder}/GeistMono.ttf", size)
        try:
            f.set_variation_by_axes([weight])
        except Exception:
            pass
        return f


def text(img, xy, s, font, fill, anchor="la", tracking=0.0):
    d = ImageDraw.Draw(img)
    if not tracking:
        d.text(xy, s, font=font, fill=fill, anchor=anchor)
        return
    # manual letter spacing for mono caps labels
    x, y = xy
    if anchor[1] == "t":  # convert a top anchor to the baseline so every glyph shares one baseline
        y += font.getmetrics()[0]
    total = sum(d.textlength(ch, font=font) for ch in s) + tracking * (len(s) - 1)
    if anchor[0] == "r":
        x -= total
    elif anchor[0] == "m":
        x -= total / 2
    for ch in s:
        d.text((x, y), ch, font=font, fill=fill, anchor="ls")
        x += d.textlength(ch, font=font) + tracking

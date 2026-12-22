"""
The nine dragons in flight, each over a halftone sky in its own colours, and the Bound One by night. These are the models the
game loads, not drawings of them.

    python3 tools/art/make_portraits.py          (writes docs/art/dragons.png and docs/art/bound.png)
"""
import os, sys
from concurrent.futures import ProcessPoolExecutor
import numpy as np
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path[:0] = [HERE, os.path.join(HERE, "..")]
import halftone as ht
import preview_dragons as P
import preview_giants as G

OUT = os.path.normpath(os.path.join(HERE, "..", "..", "docs", "art"))
W, H = 520, 430
# species: sky top, sky bottom, what it says underneath, pose, how far through it, yaw, pitch, how much of the tile it fills
CAST = {
    "nightglide": ((14, 18, 52), (74, 88, 170), "curious", "glide", 0.6, 48, 18, 1.0),
    "cinderhorn": ((96, 26, 12), (232, 128, 60), "grumpy", "idle", 0.4, 42, 10, 0.86),
    "tidewyrm": ((6, 74, 96), (96, 200, 196), "sings", "glide", 0.9, 58, 22, 1.0),
    "rimeback": ((92, 128, 176), (214, 230, 242), "an old king", "glide", 0.5, 44, 12, 1.0),
    "twinstorm": ((40, 36, 66), (134, 118, 168), "arguing", "fly", 0.05, 46, 12, 0.84),
    "thornquill": ((60, 128, 58), (206, 222, 130), "a puppy", "idle", 0.7, 40, 12, 0.76),
    "duneskate": ((186, 104, 44), (246, 210, 140), "hiding", "glide", 0.4, 40, 34, 1.0),
    "mirehood": ((30, 50, 34), (132, 156, 84), "in a warm puddle", "idle", 0.3, 38, 8, 0.9),
    "lumenmoth": ((52, 42, 92), (226, 158, 186), "patient", "glide", 0.2, 36, 26, 0.95),
}


def cut_out(geo, tex, glow, anim, t, yaw, pitch, size, **kw):
    """The model on nothing: drawn on black and on white, and whatever changes between the two is see-through."""
    k, w = (np.array(P.render(geo, tex, glow, anim, t, yaw, pitch, size, bg=c, **kw)).astype(float) for c in ((1, 1, 1), (255, 255, 255)))
    a = np.clip(1 - (w - k).mean(-1, keepdims=True) / 254, 0, 1)
    return Image.fromarray(np.concatenate([np.clip(k / np.maximum(a, 0.02), 0, 255), a * 255], -1).astype("uint8"), "RGBA")


def tile(name):
    top, bottom, says, pose, t, yaw, pitch, fill = CAST[name]
    seed = list(CAST).index(name)
    img = ht.sky(W, H, top, bottom)
    rnd = np.random.default_rng(seed + 5)
    blobs = [(rnd.uniform(0, W), rnd.uniform(H * 0.55, H * 1.02), rnd.uniform(90, 190), rnd.uniform(30, 64), rnd.uniform(0.5, 0.95)) for _ in range(5)]
    ht.draw_dots(img, ht.cloud_field(W, H, blobs, seed=seed), grid=9, colour=tuple(int(c + (255 - c) * 0.62) for c in bottom), min_d=0.06)
    geo, anims, tex, glow = P.load(name)
    size = int(W * fill)
    d = cut_out(geo, tex, glow, anims["animation.dragon." + pose], t, yaw, pitch, size, hide=["lids", "saddle", "ropes"])
    img.paste(d, ((W - size) // 2, (H - size) // 2 + 26), d)
    pen = ImageDraw.Draw(img)
    pen.text((22, 46), name.capitalize(), font=ImageFont.load_default(30), fill=(255, 255, 255), anchor="ls") # up here the sky has no dots in it
    pen.text((W - 22, 46), says, font=ImageFont.load_default(16), fill=(255, 255, 255), anchor="rs")
    return img


def bound(_):
    w, h = 1560, 620
    img = ht.sky(w, h, (16, 18, 44), (150, 62, 44))
    rnd = np.random.default_rng(4)
    blobs = [(rnd.uniform(0, w), rnd.uniform(h * 0.7, h * 1.05), rnd.uniform(160, 340), rnd.uniform(40, 80), rnd.uniform(0.5, 0.9)) for _ in range(7)]
    ht.draw_dots(img, ht.cloud_field(w, h, blobs, seed=9), grid=11, colour=(255, 150, 92), min_d=0.06)
    geo, anims, tex, glow = G.load("tyrant")
    find = lambda n: anims["animation.dragon." + n]
    lit = np.array(Image.open(os.path.join(P.ROOT, "textures", "entity", "tyrant_cracks2.png")).convert("RGBA"))
    glow = np.where(lit[..., 3:] > 0, lit, glow)
    d = cut_out(geo, tex, glow, P.layered(find("hover"), find("roar_air"), 1.0), 0, 34, 4, 1180, hide=["lids"] + [b for row in G.LOOSE[:2] for b in row], overlays=[lit])
    box = d.getbbox()
    d = d.crop(box)
    k = min(1.0, (h - 40) / d.height)
    d = d.resize((int(d.width * k), int(d.height * k)), Image.LANCZOS)
    img.paste(d, ((w - d.width) // 2, (h - d.height) // 2), d)
    return img


if __name__ == "__main__":
    with ProcessPoolExecutor(min(6, os.cpu_count() or 2)) as pool:
        big = pool.submit(bound, 0)
        tiles = list(pool.map(tile, CAST))
        sheet = Image.new("RGB", (W * 3, H * 3))
        for i, im in enumerate(tiles):
            sheet.paste(im, (i % 3 * W, i // 3 * H))
        sheet.save(os.path.join(OUT, "dragons.png"), optimize=True)
        big.result().save(os.path.join(OUT, "bound.png"), optimize=True)

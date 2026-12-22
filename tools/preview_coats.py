"""One sheet with every coat of every species:  python3 tools/preview_coats.py out.png [size]"""
import os, sys
import numpy as np
from PIL import Image, ImageDraw
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from preview_dragons import ROOT, load, render
from coats import COATS

out = sys.argv[1]
size = int(sys.argv[2]) if len(sys.argv) > 2 else 300
canvas = Image.new("RGB", (5 * size, 6 * size))
for r, sid in enumerate(COATS):
    geo, anims, _, _ = load(sid)
    for c, (coat, _) in enumerate(COATS[sid]):
        base = os.path.join(ROOT, "textures", "entity", f"dragon_{sid}" + (f"_{coat}" if c else ""))
        tex = np.array(Image.open(base + ".png").convert("RGBA"))
        glow = np.array(Image.open(base + "_glowmask.png").convert("RGBA"))
        im = render(geo, tex, glow, anims["animation.dragon.idle"], 0.6, 52, 22, size)
        ImageDraw.Draw(im).text((8, 6), f"{sid} · {coat}" + ("  (rare)" if c == 4 else ""), fill=(20, 24, 32))
        canvas.paste(im, (c * size, r * size))
canvas.save(out)

"""
Draws the needles and the warm valleys without the game: compiles the mod's own generator on its own and renders a few of each.

    python3 tools/preview_skerries.py out.png [how many of each] [seed]        (needs a JDK, Pillow and NumPy)
"""
import glob, os, subprocess, sys, tempfile
import numpy as np
from PIL import Image

import preview_isles as pi

WORLD = os.path.join(pi.HERE, "..", "src", "main", "java", "dev", "skyborne", "world")
COLOURS = dict(
    ROCK=(142, 144, 142), ROCK_B=(120, 124, 122), ROCK_C=(164, 164, 158), MOSSY=(104, 122, 92), TURF=(104, 170, 84), MOSS=(86, 130, 50), SOIL=(120, 86, 58), SNOW=(240, 246, 250), SAND=(222, 208, 160),
    GRAVEL=(138, 132, 128), CLAY=(158, 164, 176), GRASS=(120, 184, 90), FLOWER=(244, 150, 180), FERN=(90, 160, 80), BUSH=(76, 138, 62), LOG=(96, 72, 48), LEAVES=(70, 140, 58),
    LEAVES_BLOOM=(206, 130, 190), VINE=(88, 140, 60), VINE_TIP=(236, 176, 70), WATER=(56, 120, 190), FALL=(170, 210, 255), AIR=(0, 0, 0), MAGMA=(230, 110, 40), VENT=(90, 90, 96),
    PLANK=(150, 108, 66), PLANK_DARK=(74, 50, 30), POST=(104, 76, 46), LANTERN=(255, 206, 120), ROOST=(206, 170, 90), CHEST=(214, 140, 40), SAIL=(176, 52, 44), SAIL_DARK=(110, 72, 50), DRAGON=(255, 0, 255), REED=(150, 190, 90), CLEAR=(0, 0, 0))


def main():
    out, each, seed = (sys.argv[1:] + [None, "3", "4242"][len(sys.argv) - 1:])[:3]
    if not out:
        raise SystemExit(__doc__)
    with tempfile.TemporaryDirectory() as tmp:
        stub = os.path.join(tmp, "Nullable.java")
        open(stub, "w").write("package org.jspecify.annotations; @java.lang.annotation.Target(java.lang.annotation.ElementType.TYPE_USE) public @interface Nullable {}")
        subprocess.run([pi.jdk("javac"), "-d", tmp, stub, *(os.path.join(WORLD, n + ".java") for n in ("Isles", "Trappings", "Skerries")),
                        os.path.join(pi.HERE, "skerries", "Dump.java")], check=True)
        subprocess.run([pi.jdk("java"), "-cp", tmp, "dev.skyborne.world.Dump", seed, tmp, each], check=True)
        mats = open(os.path.join(tmp, "mats.txt")).read().split()
        palette = np.array([(0, 0, 0)] + [COLOURS[m] for m in mats], float)
        tiles = [pi.draw(np.fromfile(f, np.uint8).reshape(pi.N, pi.N, pi.TALL), palette) for f in sorted(glob.glob(os.path.join(tmp, "*.vox")))]
    cols = min(3, len(tiles))
    w, h = max(t.width for t in tiles), max(t.height for t in tiles)
    sheet = Image.new("RGB", (w * cols, h * -(-len(tiles) // cols)), pi.SKY)
    for i, t in enumerate(tiles):
        sheet.paste(t, (i % cols * w + (w - t.width) // 2, i // cols * h + (h - t.height) // 2))
    sheet.save(out)


if __name__ == "__main__":
    main()

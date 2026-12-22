"""
Draws a snare, a trappers' camp and a sky ship without the game, straight from the mod's own generator.

    python3 tools/preview_trappings.py out.png        (needs a JDK, Pillow and NumPy)
"""
import os, subprocess, sys, tempfile
import numpy as np
from PIL import Image
import preview_isles as I

COL = dict(PLANK=(150, 112, 70), PLANK_DARK=(84, 56, 34), LOG_X=(104, 78, 48), LOG_Y=(112, 84, 52), LOG_Z=(104, 78, 48), FENCE=(120, 90, 56), SLAB=(150, 112, 70), TRAPDOOR=(120, 90, 56),
           WOOL=(150, 52, 44), WOOL_DARK=(92, 34, 34), WOOL_LIGHT=(214, 196, 160), CARPET=(150, 52, 44), ROPE=(200, 176, 120), BARS=(120, 124, 130), LANTERN=(255, 200, 110), LANTERN_HUNG=(255, 200, 110),
           FIRE=(255, 140, 40), STONE=(130, 130, 134), BARREL=(134, 98, 58), CHEST=(200, 130, 40), HAY=(208, 176, 66), PATH=(150, 122, 78), CRATE=(170, 130, 80), ANVIL=(70, 70, 76), BURNER=(255, 120, 30),
           LADDER=(170, 130, 80), SPIKE=(160, 130, 90), TRAPPER=(40, 90, 200), CAPTAIN=(30, 30, 160), DRAGON=(60, 200, 120), AIR=(0, 0, 0))

if __name__ == "__main__":
    if len(sys.argv) < 2:
        raise SystemExit(__doc__)
    world = os.path.join(I.HERE, "..", "src", "main", "java", "dev", "skyborne", "world")
    with tempfile.TemporaryDirectory() as tmp:
        stub = os.path.join(tmp, "Nullable.java")
        open(stub, "w").write("package org.jspecify.annotations; @java.lang.annotation.Target(java.lang.annotation.ElementType.TYPE_USE) public @interface Nullable {}")
        subprocess.run([I.jdk("javac"), "-d", tmp, stub, os.path.join(world, "Isles.java"), os.path.join(world, "Trappings.java"), os.path.join(I.HERE, "hollow", "DumpTrappings.java")], check=True)
        subprocess.run([I.jdk("java"), "-cp", tmp, "dev.skyborne.world.DumpTrappings", tmp], check=True)
        pal = np.array([COL[m] for m in open(os.path.join(tmp, "tmats.txt")).read().split()], float)
        I.N, I.TALL, I.S = 64, 64, 6
        tiles = [I.draw(np.fromfile(os.path.join(tmp, k + ".vox"), np.uint8).reshape(64, 64, 64), pal) for k in ("snare", "camp", "ship")]
    sheet = Image.new("RGB", (sum(t.width for t in tiles) + 40, max(t.height for t in tiles) + 20), I.SKY)
    x = 10
    for t in tiles:
        sheet.paste(t, (x, sheet.height - t.height - 10))
        x += t.width + 10
    sheet.save(sys.argv[1])

"""
Draws the sky isles without the game: compiles the mod's own generator on its own, builds one isle of each kind and renders
them side by side.

    python3 tools/preview_isles.py out.png [KIND,KIND] [seed]        (needs a JDK, Pillow and NumPy)
"""
import os, subprocess, sys, tempfile
import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ISLES = os.path.join(HERE, "..", "src", "main", "java", "dev", "skyborne", "world", "Isles.java")
KINDS = "GARDEN,GROVE,RUIN,CRYSTAL,REST,NEST"
COLOURS = dict(
    GRASS=(104, 170, 104), DIRT=(120, 86, 58), STONE=(150, 160, 176), TUFF=(132, 142, 160), MOSS=(104, 170, 104), CALCITE=(222, 224, 220), CLAY=(150, 158, 172), GRAVEL=(130, 124, 120),
    WATER=(64, 120, 220), FALL=(120, 180, 255), SHORT_GRASS=(124, 184, 84), FLOWER_A=(240, 150, 190), FLOWER_B=(250, 225, 110), PETALS=(250, 180, 210), LOG=(84, 58, 46),
    LEAVES=(244, 170, 204), GLOW=(255, 220, 130), VINE=(80, 130, 60), VINE_TIP=(230, 170, 60), CHAIN=(60, 66, 80), BRICK=(136, 136, 138), BRICK_MOSSY=(110, 128, 96), BRICK_CRACKED=(118, 116, 118),
    BRICK_SLAB=(140, 140, 142), FLOOR=(150, 146, 140), PLANK=(130, 92, 56), FENCE=(100, 70, 44), LANTERN=(255, 200, 110), ROOST=(200, 164, 86), CHEST_RUIN=(200, 130, 40), AMETHYST=(142, 98, 204),
    BUDDING=(120, 80, 180), CRYSTAL_GLOW=(235, 200, 255), CLUSTER=(200, 160, 250), BONE_X=(228, 222, 200), BONE_Y=(222, 216, 192), BONE_Z=(228, 222, 200), SKULL_EYE=(120, 240, 230),
    NEST_WALL=(104, 76, 48), NEST_BED=(206, 176, 92), EGG=(60, 70, 140), CHEST_NEST=(200, 130, 40), MOTHER=(255, 0, 0), GALE_X=(140, 230, 255), GALE_Z=(140, 230, 255))
N, TALL, S, SKY = 336, 170, 2, (170, 200, 230)


def jdk(tool):
    home = os.environ.get("JAVA_HOME")
    return os.path.join(home, "bin", tool) if home else tool


def draw(v, palette):
    solid = v > 0
    seen = np.zeros_like(solid)     # faces towards the viewer: +x, +z and up
    seen[:-1] |= solid[:-1] & ~solid[1:]
    seen[:, :-1] |= solid[:, :-1] & ~solid[:, 1:]
    seen[:, :, :-1] |= solid[:, :, :-1] & ~solid[:, :, 1:]
    x, z, y = np.nonzero(seen)
    order = np.argsort(x + z + y, kind="stable")
    x, z, y = x[order], z[order], y[order]
    W, H = N * 2 * S + 8, N * S + TALL * 2 * S + 20

    img = np.zeros((H, W, 3))
    img[:] = SKY
    sx, sy = (x - z) * S + N * S, (x + z) * S // 2 - y * 2 * S + TALL * 2 * S
    base = palette[v[x, z, y]] * (1 + np.random.default_rng(1).uniform(-.06, .06, len(x)))[:, None]
    at, colour = [], []
    for dy in range(3 * S):
        for dx in range(-S, S):
            if dy < S and abs(dx + .5) > S * (1 - abs(dy - S / 2 + .5) / S) + .5:
                continue
            at.append((sy + dy).clip(0, H - 1) * W + (sx + dx).clip(0, W - 1))
            colour.append(np.clip(base * (1.1 if dy < S else 0.62 if dx < 0 else 0.8), 0, 255))
    flat = img.reshape(-1, 3)
    flat[np.stack(at, 1).ravel()] = np.stack(colour, 1).reshape(-1, 3)
    im = Image.fromarray(img.astype(np.uint8)).crop((max(0, sx.min() - 20), max(0, sy.min() - 20), min(W, sx.max() + 20), min(H, sy.max() + 30)))
    im.thumbnail((900, 760), Image.LANCZOS)
    return im


def main():
    out, kinds, seed = (sys.argv[1:] + [None, KINDS, "4242"][len(sys.argv) - 1:])[:3]
    if not out:
        raise SystemExit(__doc__)
    with tempfile.TemporaryDirectory() as tmp:
        stub = os.path.join(tmp, "Nullable.java")   # the one annotation the generator uses
        open(stub, "w").write("package org.jspecify.annotations; @java.lang.annotation.Target(java.lang.annotation.ElementType.TYPE_USE) public @interface Nullable {}")
        subprocess.run([jdk("javac"), "-d", tmp, stub, ISLES, os.path.join(HERE, "isles", "Dump.java")], check=True)
        subprocess.run([jdk("java"), "-cp", tmp, "dev.skyborne.world.Dump", seed, tmp], check=True)
        mats = open(os.path.join(tmp, "mats.txt")).read().split()
        palette = np.array([(0, 0, 0)] + [COLOURS[m] for m in mats], float)
        tiles = [draw(np.fromfile(os.path.join(tmp, k + ".vox"), np.uint8).reshape(N, N, TALL), palette) for k in kinds.split(",")]
    cols = min(3, len(tiles))
    w, h = max(t.width for t in tiles), max(t.height for t in tiles)
    sheet = Image.new("RGB", (w * cols, h * -(-len(tiles) // cols)), SKY)
    for i, t in enumerate(tiles):
        sheet.paste(t, (i % cols * w + (w - t.width) // 2, i // cols * h + (h - t.height) // 2))
    sheet.save(out)


if __name__ == "__main__":
    main()

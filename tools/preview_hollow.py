"""
Draws the Hollow without the game: compiles the mod's own generator on its own and looks at it from a point inside.

    python3 tools/preview_hollow.py out.png [x,y,z,yaw,pitch] [WIDTHxHEIGHT]        (needs a JDK, Pillow and NumPy)

yaw is Minecraft's (0 looks towards +z, 180 towards -z). It marches one ray per pixel through the blocks, so the picture
is about what you would see, with the light guessed at rather than worked out.
"""
import os, subprocess, sys, tempfile
import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
WORLD = os.path.join(HERE, "..", "src", "main", "java", "dev", "skyborne", "world")
COL = dict(AIR=(0, 0, 0), BEDROCK=(40, 40, 44), ROCK=(62, 66, 84), ROCK_PALE=(88, 96, 118), SKYSTONE=(132, 150, 186), MOSS=(84, 128, 74), TURF=(92, 160, 116), SOIL=(104, 82, 70), SAND=(150, 148, 150),
           WATER=(40, 110, 170), FALL=(170, 220, 250), CRYSTAL=(150, 220, 255), CORE=(90, 110, 180), STAR=(255, 236, 170), SPIKE=(110, 120, 150), VINE=(70, 120, 70), VINE_LIT=(255, 190, 90), ROOT=(120, 96, 80),
           SPORE=(250, 130, 190), GRASS=(110, 180, 110), FERN=(90, 160, 100), FLOWER=(220, 150, 230), FLOWER_LIT=(255, 230, 150), LILY=(70, 150, 80), REED=(120, 170, 90), STEM=(206, 200, 190), CAP=(40, 150, 150),
           CAP_LIT=(255, 190, 110), LOG=(92, 62, 58), LEAF=(246, 176, 208), PETALS=(250, 190, 216), BRICK=(136, 140, 150), BRICK_OLD=(108, 126, 104), SLAB=(150, 152, 160), LANTERN=(255, 214, 130), NEST=(120, 88, 56),
           BED=(210, 180, 100), BONE=(228, 222, 200))
LIT = {"CRYSTAL": 1.0, "STAR": 1.3, "VINE_LIT": 1.0, "CAP_LIT": 1.1, "FLOWER_LIT": 1.0, "LANTERN": 1.2, "FALL": 0.35, "CAP": 0.35, "LEAF": 0.2, "WATER": 0.08}


def jdk(tool):
    home = os.environ.get("JAVA_HOME")
    return os.path.join(home, "bin", tool) if home else tool


def volume():
    with tempfile.TemporaryDirectory() as tmp:
        stub = os.path.join(tmp, "Nullable.java")
        open(stub, "w").write("package org.jspecify.annotations; @java.lang.annotation.Target(java.lang.annotation.ElementType.TYPE_USE) public @interface Nullable {}")
        subprocess.run([jdk("javac"), "-d", tmp, stub, os.path.join(WORLD, "Isles.java"), os.path.join(WORLD, "Hollow.java"), os.path.join(HERE, "hollow", "Dump.java")], check=True)
        subprocess.run([jdk("java"), "-cp", tmp, "dev.skyborne.world.Dump", tmp], check=True)
        return np.fromfile(os.path.join(tmp, "hollow.vox"), np.uint8).reshape(440, 440, 256), open(os.path.join(tmp, "mats.txt")).read().split()


def view(vol, mats, eye, yaw, pitch, W, H, fov=78, bright=False):
    """March every pixel's ray block by block."""
    yaw, pitch = np.radians(yaw), np.radians(pitch)
    f = np.array([-np.sin(yaw) * np.cos(pitch), -np.sin(pitch), np.cos(yaw) * np.cos(pitch)])
    r = np.array([-np.cos(yaw), 0, -np.sin(yaw)])
    u = np.cross(r, f)
    k = np.tan(np.radians(fov / 2))
    px, py = np.meshgrid((np.arange(W) + .5) / W * 2 - 1, 1 - (np.arange(H) + .5) / H * 2)
    d = f + (px * k * W / H)[..., None] * r + (py * k)[..., None] * u
    d = (d / np.linalg.norm(d, axis=-1, keepdims=True)).reshape(-1, 3)
    d[np.abs(d) < 1e-6] = 1e-6
    n = len(d)
    cell = np.tile(np.floor(eye).astype(int), (n, 1))
    step = np.sign(d).astype(int)
    delta = np.abs(1 / d)
    tmax = np.where(d > 0, cell + 1 - eye, eye - cell) * delta
    dist, face, hit = np.zeros(n), np.zeros(n, int), np.zeros(n, int)
    glow = np.zeros((n, 3))
    alive = np.arange(n)
    wet = np.zeros(n)
    water, fall, air = mats.index("WATER"), mats.index("FALL"), mats.index("AIR")
    emit = np.array([np.array(COL[m]) / 255 * LIT.get(m, 0) for m in mats])
    for _ in range(900):
        ax = np.argmin(tmax[alive], axis=1)
        dist[alive] = tmax[alive, ax]
        cell[alive, ax] += step[alive, ax]
        tmax[alive, ax] += delta[alive, ax]
        face[alive] = ax
        c = cell[alive]
        ok = (np.abs(c[:, 0]) < 219) & (np.abs(c[:, 2]) < 219) & (c[:, 1] >= 0) & (c[:, 1] < 256)
        m = np.zeros(len(alive), int)
        m[ok] = vol[c[ok, 0] + 220, c[ok, 2] + 220, c[ok, 1]]
        fl = m == fall
        glow[alive[fl]] += np.array([.16, .22, .28])
        solid = (m != air) & ~fl
        hit[alive[solid]] = m[solid]
        alive = alive[ok & ~solid]
        if not len(alive):
            break
    pal = np.array([COL[m] for m in mats], float) / 255
    shade = np.where(face == 1, np.where(step[:, 1] < 0, 1.0, .5), np.where(face == 0, .72, .84))
    p = eye + d * dist[:, None]
    # light: a glow from the great crystal, the shaft of day, and a little from everywhere
    toC = np.hypot(p[:, 0], p[:, 2])
    amb = (0.42 if bright else 0.30) + (0.75 if bright else 0.45) * np.exp(-np.maximum(0, toC - 12) / 70)
    sun = np.exp(-(np.maximum(0, np.hypot(p[:, 0] - 92, p[:, 2] + 72) - 13) / 7) ** 2) * (step[:, 1] < 0)
    noise = 1 + (np.random.default_rng(3).random((997,))[(cell[:, 0] * 7 + cell[:, 1] * 131 + cell[:, 2] * 37) % 997] - .5) * .16
    base = pal[hit] * (shade * noise)[:, None]
    col = base * (amb[:, None] * np.array([.82, .95, 1.12]) + sun[:, None] * np.array([1.0, .94, .8])) + emit[hit] * .75
    fog = 1 - np.exp(-dist / 330)
    haze = np.array([.13, .24, .36]) if not bright else np.array([.26, .42, .52])
    col = col * (1 - fog[:, None]) + haze * fog[:, None]
    # the beam itself
    beam = np.zeros(n)
    for t in np.linspace(0, 1, 40):
        q = eye + d * (dist * t)[:, None]
        beam += (np.hypot(q[:, 0] - 92, q[:, 2] + 72) < 13) * (q[:, 1] > 58) * dist / 40
    col += np.clip(beam / 160, 0, .34)[:, None] * np.array([1, .95, .8]) + np.minimum(glow, .8)
    col[hit == 0] = [.75, .88, 1.0]
    return Image.fromarray((np.clip(col, 0, 1) ** .9 * 255).astype(np.uint8).reshape(H, W, 3))


if __name__ == "__main__":
    if len(sys.argv) < 2:
        raise SystemExit(__doc__)
    v, names = volume()
    ex, ey, ez, yaw, pitch = map(float, (sys.argv[2] if len(sys.argv) > 2 else "0,72,140,180,-6").split(","))
    w, h = map(int, (sys.argv[3] if len(sys.argv) > 3 else "960x540").split("x"))
    view(v, names, np.array([ex, ey, ez]), yaw, pitch, w * 2, h * 2).resize((w, h), Image.LANCZOS).save(sys.argv[1])

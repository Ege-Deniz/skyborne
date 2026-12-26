"""
Draws a made-up piece of the map in the book without the game: python3 tools/preview_chart.py out.png [seed]        (needs a JDK, Pillow and NumPy)
"""
import os, subprocess, sys, tempfile
import numpy as np
from PIL import Image

import preview_isles as pi

SIDE, SHEETS = 64, 3


def noise(rng, n, cells):
    g = rng.random((cells + 2, cells + 2))
    t = np.linspace(0, cells, n, endpoint=False)
    i = t.astype(int)
    f = t - i
    f = f * f * (3 - 2 * f)
    a = g[i][:, i] * (1 - f)[None] + g[i][:, i + 1] * f[None]
    b = g[i + 1][:, i] * (1 - f)[None] + g[i + 1][:, i + 1] * f[None]
    return a * (1 - f)[:, None] + b * f[:, None]


def main():
    if len(sys.argv) < 2:
        raise SystemExit(__doc__)
    n = SIDE * SHEETS
    rng = np.random.default_rng(int(sys.argv[2]) if len(sys.argv) > 2 else 7)
    land = noise(rng, n, 4) * 0.6 + noise(rng, n, 10) * 0.28 + noise(rng, n, 30) * 0.12
    ridge = 1 - np.abs(noise(rng, n, 6) * 2 - 1)
    wood, cold = noise(rng, n, 14), noise(rng, n, 3)
    high = np.clip((land - 0.5) * 22 + np.clip(ridge - 0.7, 0, 1) * 34 * (land > 0.53), 0, 15).astype(int)
    what = np.where(land < 0.38, 1, np.where(land < 0.5, 2, np.where(land < 0.515, 4, np.where(wood > 0.55, 6, 5))))
    what = np.where((what > 3) & (high > 8), 8, what)
    what = np.where((what > 3) & (cold > 0.62), np.where(wood > 0.55, 10, 7), what)
    what = np.where((what == 2) & (cold > 0.72), 3, what)
    p = what * 16 + np.where(what < 4, 0, high)
    x, z = np.mgrid[0:n, 0:n]
    way = np.minimum(np.hypot(x - 60, z - 70) - 48, np.hypot(x - 125, z - 105) - 52)  # as far as somebody has looked
    p = np.where(way > 0, 0, p).astype(np.uint8)
    p[60:66, 60:66] = np.where(p[60:66, 60:66] > 63, 11 * 16, p[60:66, 60:66])
    with tempfile.TemporaryDirectory() as tmp:
        open(os.path.join(tmp, "in"), "wb").write(p.tobytes())
        open(os.path.join(tmp, "D.java"), "w").write("""import java.nio.*; import java.nio.file.*;
            public class D { public static void main(String[] a) throws Exception { byte[] p = Files.readAllBytes(Path.of(a[0])); int n = %d, s = %d, f = dev.skyborne.client.ChartInk.FINE; long t = System.nanoTime();
              for (int i = 0; i < n / s; i++) for (int j = 0; j < n / s; j++) { int[] o = dev.skyborne.client.ChartInk.draw((x, z) -> x < 0 || z < 0 || x >= n || z >= n ? 0 : p[x * n + z], i * s, j * s, s);
                ByteBuffer b = ByteBuffer.allocate(o.length * 4); b.asIntBuffer().put(o); Files.write(Path.of(a[1], i + "_" + j), b.array()); }
              System.out.println((System.nanoTime() - t) / 1e6 / (n / s) / (n / s) + " ms a sheet"); } }""" % (n, SIDE))
        subprocess.run([pi.jdk("javac"), "-d", tmp, os.path.join(pi.HERE, "..", "src", "main", "java", "dev", "skyborne", "client", "ChartInk.java"), os.path.join(tmp, "D.java")], check=True)
        subprocess.run([pi.jdk("java"), "-cp", tmp, "D", os.path.join(tmp, "in"), tmp], check=True)
        k = SIDE * 4
        page = Image.new("RGBA", (k * SHEETS, k * SHEETS), (0xE9, 0xDF, 0xC8, 255))
        for i in range(SHEETS):
            for j in range(SHEETS):
                argb = np.frombuffer(open(os.path.join(tmp, f"{i}_{j}"), "rb").read(), np.uint8).reshape(k, k, 4)
                page.alpha_composite(Image.fromarray(argb[..., [1, 2, 3, 0]].copy(), "RGBA"), (i * k, j * k))
    page.convert("RGB").save(sys.argv[1])


main()

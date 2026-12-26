package dev.skyborne.world;

import java.io.*;

/** Builds a few places at sea with the mod's own generator and writes them out as voxels, for tools/preview_skerries.py. */
public class Dump {
    static final int CHUNKS = 21, LOW = 32, TALL = 170, SEA = 62;

    public static void main(String[] args) throws IOException {
        long seed = Long.parseLong(args[0]);
        File dir = new File(args[1]);
        Skerries.Look[] looks = Skerries.Look.values();
        int needles = 0, kettles = 0, each = Integer.parseInt(args[2]);
        for (int cx = 0; cx < 40 && (needles < each || kettles < each); cx++) {
            Skerries.Spot spot = Skerries.spot(seed, cx, 3);
            if (spot == null || (spot.kind() == Skerries.Kind.NEEDLES ? needles : kettles) >= each) continue;
            int n = spot.kind() == Skerries.Kind.NEEDLES ? needles++ : kettles++;
            Skerries.Place p = Skerries.place(spot, looks[n % looks.length], SEA);
            int x0 = ((int) Math.floor(p.x()) >> 4) - CHUNKS / 2, z0 = ((int) Math.floor(p.z()) >> 4) - CHUNKS / 2;
            byte[] vox = new byte[CHUNKS * 16 * CHUNKS * 16 * TALL];
            long start = System.nanoTime(), worst = 0;
            int[] blocks = {0};
            for (int i = 0; i < CHUNKS; i++) for (int j = 0; j < CHUNKS; j++) {
                int ci = x0 + i, cj = z0 + j;
                long t = System.nanoTime();
                Skerries.fill(p, ci, cj, (x, z) -> 40, (x, y, z, m) -> {
                    if (x >> 4 != ci || z >> 4 != cj) throw new IllegalStateException("block outside its own chunk at " + x + " " + y + " " + z);
                    blocks[0]++;
                    if (y < LOW) return;
                    if (y >= LOW + TALL) throw new IllegalStateException("block too high at y " + y);
                    vox[((x - (x0 << 4)) * CHUNKS * 16 + (z - (z0 << 4))) * TALL + y - LOW] = (byte) (m == Skerries.Mat.AIR || m == Skerries.Mat.CLEAR ? 127 : m.ordinal() + 1);
                });
                worst = Math.max(worst, System.nanoTime() - t);
            }
            for (int i = 0; i < vox.length; i++) if (vox[i] == 0 && i % TALL <= SEA - LOW) vox[i] = (byte) (Skerries.Mat.WATER.ordinal() + 1); else if (vox[i] == 127) vox[i] = 0;
            System.out.printf("%s %s: %d needles, %d arches, wreck %s, %d blocks, %.2f ms per chunk, %.1f at worst%n", p.kind(), p.look(), p.stacks().size(), p.arches().size(), Skerries.wreckAt(p) != null,
                    blocks[0], (System.nanoTime() - start) / 1e6 / CHUNKS / CHUNKS, worst / 1e6);
            try (OutputStream o = new FileOutputStream(new File(dir, p.kind() + "" + n + ".vox"))) {
                o.write(vox);
            }
        }
        try (PrintWriter w = new PrintWriter(new File(dir, "mats.txt"))) {
            for (Skerries.Mat m : Skerries.Mat.values()) w.println(m);
        }
    }
}

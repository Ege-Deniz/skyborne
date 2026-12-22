package dev.skyborne.world;

import java.io.*;
import java.util.*;

/** Builds one isle of each kind with the mod's own generator and writes it out as voxels, for tools/preview_isles.py. */
public class Dump {
    static final int CHUNKS = 21, LOW = 150, TALL = 170;

    public static void main(String[] args) throws IOException {
        long seed = Long.parseLong(args[0]);
        File dir = new File(args[1]);
        Set<Isles.Kind> done = EnumSet.noneOf(Isles.Kind.class);
        for (int cx = -20; cx < 20; cx++) for (int cz = -20; cz < 20; cz++) {
            Isles.Cluster c = Isles.cluster(seed, cx, cz);
            if (c == null || !done.add(c.kind())) continue;
            int x0 = ((int) Math.floor(c.main().x()) >> 4) - CHUNKS / 2, z0 = ((int) Math.floor(c.main().z()) >> 4) - CHUNKS / 2;
            byte[] vox = new byte[CHUNKS * 16 * CHUNKS * 16 * TALL];
            long start = System.nanoTime();
            for (int i = 0; i < CHUNKS; i++) for (int j = 0; j < CHUNKS; j++) {
                int ci = x0 + i, cj = z0 + j;
                Isles.fill(seed, ci, cj, (x, y, z, m) -> {
                    if (x >> 4 != ci || z >> 4 != cj) throw new IllegalStateException("block outside its own chunk at " + x + " " + y + " " + z);
                    if (y < LOW || y >= LOW + TALL) throw new IllegalStateException("block too low or too high at y " + y);
                    vox[((x - (x0 << 4)) * CHUNKS * 16 + (z - (z0 << 4))) * TALL + y - LOW] = (byte) (m == null ? 0 : m.ordinal() + 1);
                });
            }
            System.out.printf("%s: %d isles, %.2f ms per chunk%n", c.kind(), c.isles().size(), (System.nanoTime() - start) / 1e6 / CHUNKS / CHUNKS);
            try (OutputStream o = new FileOutputStream(new File(dir, c.kind() + ".vox"))) {
                o.write(vox);
            }
        }
        try (PrintWriter w = new PrintWriter(new File(dir, "mats.txt"))) {
            for (Isles.Mat m : Isles.Mat.values()) w.println(m);
        }
    }
}

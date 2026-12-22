package dev.skyborne.world;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Writes a snare, a camp and a ship as blocks of bytes (64 x 64 x 64, middle of the floor at 32, 14, 32). */
final class DumpTrappings {
    public static void main(String[] args) throws IOException {
        StringBuilder names = new StringBuilder();
        for (Trappings.Mat m : Trappings.Mat.values()) names.append(m).append(' ');
        Files.writeString(Path.of(args[0], "tmats.txt"), names);
        for (String what : new String[] {"snare", "camp", "ship"}) {
            byte[] v = new byte[64 * 64 * 64];
            Trappings.Sink out = (x, y, z, m) -> {
                int i = x + 32, j = y + 14, k = z + 32;
                if (i >= 0 && j >= 0 && k >= 0 && i < 64 && j < 64 && k < 64) v[(i * 64 + k) * 64 + j] = (byte) (m.ordinal());
            };
            if (what.equals("snare")) Trappings.snare(5, out);
            else if (what.equals("camp")) Trappings.camp(5, out);
            else Trappings.ship(5, out);
            Files.write(Path.of(args[0], what + ".vox"), v);
        }
    }
}

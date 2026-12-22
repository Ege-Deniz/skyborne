package dev.skyborne.world;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Writes the whole Hollow as one block of bytes (x, z, y) for tools/preview_hollow.py. */
final class Dump {
    public static void main(String[] args) throws IOException {
        int n = 440, half = n / 2;
        Hollow.Mat[] all = Hollow.Mat.values(), col = new Hollow.Mat[Hollow.HEIGHT];
        StringBuilder names = new StringBuilder();
        for (Hollow.Mat m : all) names.append(m).append(' ');
        Files.writeString(Path.of(args[0], "mats.txt"), names);
        try (var out = new BufferedOutputStream(Files.newOutputStream(Path.of(args[0], "hollow.vox")), 1 << 20)) {
            byte[] row = new byte[Hollow.HEIGHT];
            for (int x = -half; x < half; x++) for (int z = -half; z < half; z++) {
                Hollow.column(x, z, col);
                for (int y = 0; y < row.length; y++) row[y] = (byte) col[y].ordinal();
                out.write(row);
            }
        }
    }
}

package dev.skyborne.haven;

import dev.skyborne.Skyborne;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;

/**
 * The village as it was drawn: made by {@code tools/gen_haven.py}, which is where to go to change any of it. Every column of it
 * from the bottom up, which way to look for it from just outside, and who and what goes where.
 */
public final class HavenPlan {
    /** What a column is to the land: nothing of ours, ours, ours only if nothing's there already, or only something in the air. */
    static final byte NOT_OURS = 0, OURS = 1, SKIRT = 2, OVER = 3;

    /** Somebody, or something that isn't only a block. */
    record Note(String kind, String name, int x, int y, int z, int more) {}

    final int reach, low, high, edge;
    final String[] palette;
    /** For every column: how high the ground is, what it is to the land, and its blocks in runs of (what, how many). */
    final byte[] ground, kind;
    final short[][] runs;
    /** From just outside: the way to the nearest bit of it. */
    private final byte[] nearX, nearZ;
    final List<Note> notes = new ArrayList<>();

    private static HavenPlan plan;

    static synchronized HavenPlan get() {
        if (plan == null) {
            try (InputStream raw = HavenPlan.class.getResourceAsStream("/data/" + Skyborne.MODID + "/haven/haven.bin")) {
                if (raw == null) throw new IOException("it isn't there");
                plan = new HavenPlan(new DataInputStream(new java.io.BufferedInputStream(new GZIPInputStream(raw))));
            } catch (IOException e) {
                throw new IllegalStateException("Can't read the plan of Haven", e);
            }
        }
        return plan;
    }

    private HavenPlan(DataInputStream in) throws IOException {
        if (!new String(in.readNBytes(6), java.nio.charset.StandardCharsets.US_ASCII).equals("HAVEN1")) throw new IOException("not a plan");
        this.reach = in.readUnsignedShort();
        this.low = in.readByte();
        this.high = in.readByte();
        this.edge = in.readUnsignedShort();
        this.palette = new String[in.readUnsignedShort()];
        for (int i = 0; i < this.palette.length; i++) this.palette[i] = in.readUTF();
        int side = this.reach * 2 + 1, n = side * side;
        this.ground = new byte[n];
        this.kind = new byte[n];
        this.runs = new short[n][];
        for (int i = 0; i < n; i++) {
            this.kind[i] = in.readByte();
            this.ground[i] = in.readByte();
            short[] r = new short[in.readUnsignedByte() * 2];
            for (int k = 0; k < r.length; k += 2) {
                r[k] = in.readShort();
                r[k + 1] = (short) in.readUnsignedByte();
            }
            this.runs[i] = r;
        }
        int all = (side + this.edge * 2) * (side + this.edge * 2);
        this.nearX = new byte[all];
        this.nearZ = new byte[all];
        for (int i = 0; i < all; i++) {
            this.nearX[i] = in.readByte();
            this.nearZ[i] = in.readByte();
        }
        int count = in.readUnsignedShort();
        for (int i = 0; i < count; i++) {
            String[] w = in.readUTF().split(" ");
            // "roost 3 x y z yaw", "folk isla x y z roam", "chest eggs x y z south", "villager x y z", ...
            boolean named = w.length > 4 && !w[0].equals("dummy");
            int at = named ? 2 : 1;
            this.notes.add(new Note(w[0], named ? w[1] : "", Integer.parseInt(w[at]), Integer.parseInt(w[at + 1]), Integer.parseInt(w[at + 2]),
                    w.length > at + 3 && !w[0].equals("chest") ? Integer.parseInt(w[at + 3]) : 0));
        }
    }

    int column(int x, int z) {
        return Math.abs(x) > this.reach || Math.abs(z) > this.reach ? -1 : (x + this.reach) * (this.reach * 2 + 1) + z + this.reach;
    }

    /** The column of it nearest to somewhere just outside, or -1 if that's too far off to matter. */
    int nearest(int x, int z) {
        int far = this.reach + this.edge;
        if (Math.abs(x) > far || Math.abs(z) > far) return -1;
        int i = (x + far) * (far * 2 + 1) + z + far;
        return this.nearX[i] == 0 && this.nearZ[i] == 0 ? -1 : this.column(x + this.nearX[i], z + this.nearZ[i]);
    }

    double howFar(int x, int z) {
        int far = this.reach + this.edge, i = (x + far) * (far * 2 + 1) + z + far;
        return Math.hypot(this.nearX[i], this.nearZ[i]);
    }

    Note note(String kind) {
        for (Note n : this.notes) if (n.kind.equals(kind)) return n;
        throw new IllegalStateException("Nothing in the plan of Haven called " + kind);
    }
}

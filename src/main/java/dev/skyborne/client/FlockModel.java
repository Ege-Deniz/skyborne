package dev.skyborne.client;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * One of the nine, light enough to draw a flock of: the same boxes and the same skin as the real one, and its own wingbeat, but
 * already posed. Made from the finished models by tools/gen_flock.py. The biggest sides come first, so one that is far away can
 * be drawn with only the start of the list.
 */
final class FlockModel {
    static final byte GLOWS = 1;
    /** A corner and the two edges that leave it, each x to its right, y up, z ahead. */
    private static final int NUMBERS = 9;
    private static final float UNIT = 1 / 256F;

    final int sides;
    /** How many moments of a wingbeat there are. One more follows them, for gliding. */
    final int beats;
    /** Four to a side: u0 v0 u1 v1. */
    final float[] uv;
    final byte[] flags;
    private final short[] at;

    private FlockModel(int sides, int moments) {
        this.sides = sides;
        this.beats = moments - 1;
        this.uv = new float[sides * 4];
        this.flags = new byte[sides];
        this.at = new short[sides * moments * NUMBERS];
    }

    static FlockModel read(InputStream stream) throws IOException {
        DataInputStream in = new DataInputStream(stream);
        FlockModel m = new FlockModel(in.readShort(), in.readShort());
        int each = (m.beats + 1) * NUMBERS;
        for (int s = 0; s < m.sides; s++) {
            for (int i = 0; i < 4; i++) m.uv[s * 4 + i] = in.readFloat();
            m.flags[s] = in.readByte();
            for (int i = 0; i < each; i++) m.at[s * each + i] = in.readShort();
        }
        return m;
    }

    /** Where one side is, {@code beat} (0 to 1) of the way through a wingbeat, and {@code glide} (0 to 1) of the way to not beating at all. */
    void pose(int side, float beat, float glide, float[] out) {
        float m = beat * this.beats;
        int a = Math.min((int) m, this.beats - 1), start = side * (this.beats + 1) * NUMBERS;
        float k = m - a, ka = (1 - k) * (1 - glide) * UNIT, kb = k * (1 - glide) * UNIT, kg = glide * UNIT;
        int pa = start + a * NUMBERS, pb = start + (a + 1) % this.beats * NUMBERS, pg = start + this.beats * NUMBERS;
        for (int i = 0; i < NUMBERS; i++) out[i] = this.at[pa + i] * ka + this.at[pb + i] * kb + this.at[pg + i] * kg;
    }
}

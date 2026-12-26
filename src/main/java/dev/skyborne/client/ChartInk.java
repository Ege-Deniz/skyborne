package dev.skyborne.client;

/**
 * How the map looks: pen and a little wash on paper. Plain sums, no game in it, so {@code tools/preview_chart.py} can draw one too.
 * A point is one of {@code world.Chart}'s: what it is in the high half, how high (or deep) in the low one, nothing if nobody's been.
 */
public final class ChartInk {
    /** Pixels to a point. */
    public static final int FINE = 4;
    private static final int INK = 0x3B2F25;

    private ChartInk() {}

    public interface Points {
        int at(int x, int z);
    }

    private static boolean wet(int what) {
        return what == 1 || what == 2 || what == 3;
    }

    private static int hash(int x, int z, int salt) {
        int h = x * 374761393 + z * 668265263 + salt * 1274126177;
        h = (h ^ h >>> 13) * 1103515245;
        return (h ^ h >>> 16) & 0x7FFFFFFF;
    }

    private static float noise(float x, float z, int salt) {
        int x0 = (int) Math.floor(x), z0 = (int) Math.floor(z);
        float u = x - x0, v = z - z0;
        u = u * u * (3 - 2 * u);
        v = v * v * (3 - 2 * v);
        float a = hash(x0, z0, salt) % 1024 / 1023F, b = hash(x0 + 1, z0, salt) % 1024 / 1023F, c = hash(x0, z0 + 1, salt) % 1024 / 1023F, d = hash(x0 + 1, z0 + 1, salt) % 1024 / 1023F;
        return (a + (b - a) * u) * (1 - v) + (c + (d - c) * u) * v;
    }

    private static float mid(float[] f, int w, float x, float z) {
        int x0 = (int) Math.floor(x), z0 = (int) Math.floor(z);
        float u = x - x0, v = z - z0;
        int i = x0 * w + z0;
        return (f[i] * (1 - u) + f[i + w] * u) * (1 - v) + (f[i + 1] * (1 - u) + f[i + w + 1] * u) * v;
    }

    private static float[] soften(float[] f, int w, int r) {
        float[] a = new float[f.length], b = new float[f.length];
        for (int x = 0; x < w; x++) for (int z = 0; z < w; z++) {
            float s = 0;
            for (int k = -r; k <= r; k++) s += f[x * w + Math.clamp(z + k, 0, w - 1)];
            a[x * w + z] = s / (2 * r + 1);
        }
        for (int x = 0; x < w; x++) for (int z = 0; z < w; z++) {
            float s = 0;
            for (int k = -r; k <= r; k++) s += a[Math.clamp(x + k, 0, w - 1) * w + z];
            b[x * w + z] = s / (2 * r + 1);
        }
        return b;
    }

    /** What the wash is on dry land. */
    private static int wash(int what) {
        return switch (what) {
            case 4 -> 0xE9D9A8;
            case 6 -> 0xBCC59A;
            case 7 -> 0xECEAE2;
            case 8 -> 0xCDC2AE;
            case 9 -> 0xD9AC82;
            case 10 -> 0xC6D0C2;
            case 11 -> 0xD9BE98;
            case 12 -> 0xDB8A58;
            case 13 -> 0xB5B192;
            default -> 0xD7D6AC;
        };
    }

    private static int mix(int a, int b, float t) {
        t = Math.clamp(t, 0F, 1F);
        int r = Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t), g = Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t);
        return r << 16 | g << 8 | Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
    }

    /**
     * One sheet, {@code side} points square, starting at point x0, z0. Colours are ARGB; {@code out[py * width + px]}, north at the top.
     * It looks a few points past its own edges, so that sheets meet without a seam.
     */
    public static int[] draw(Points points, int x0, int z0, int side) {
        int pad = 8, w = side + 2 * pad, n = side * FINE;
        int[] raw = new int[w * w];
        float[] seen = new float[w * w], water = new float[w * w], high = new float[w * w];
        for (int i = 0; i < w; i++) for (int j = 0; j < w; j++) {
            int p = points.at(x0 + i - pad, z0 + j - pad) & 255, k = i * w + j;
            raw[k] = p;
            seen[k] = p == 0 ? 0 : 1;
            water[k] = p != 0 && wet(p >> 4) ? 1 : 0;
            high[k] = p == 0 || wet(p >> 4) ? 0 : p & 15;
        }
        // past the edge of what's been seen, carry on with whatever was there: no coast where the looking stopped
        for (int round = 0; round < 3; round++) {
            float[] was = water.clone(), had = high.clone();
            boolean[] known = new boolean[w * w];
            for (int k = 0; k < known.length; k++) known[k] = raw[k] != 0;
            for (int i = 1; i < w - 1; i++) for (int j = 1; j < w - 1; j++) {
                int k = i * w + j;
                if (known[k]) continue;
                float s = 0, h = 0;
                int c = 0;
                int from = 0;
                for (int d : new int[] {-w, w, -1, 1, -w - 1, -w + 1, w - 1, w + 1}) if (known[k + d]) {
                    s += was[k + d];
                    h += had[k + d];
                    c++;
                    from = raw[k + d];
                }
                if (c == 0) continue;
                water[k] = s / c > 0.5F ? 1 : 0;
                high[k] = h / c;
                raw[k] = from & 255 | 256; // a guess
            }
        }
        float[] down = new float[w * w];
        for (int k = 0; k < down.length; k++) down[k] = (raw[k] & 255) >> 4 == 1 ? 1 : 0;
        down = soften(down, w, 2);
        float[] edge = soften(seen, w, 1), off = soften(soften(water, w, 2), w, 2), hill = soften(high, w, 1);
        int[] out = new int[n * n];
        for (int py = 0; py < n; py++) for (int px = 0; px < n; px++) {
            int wx = x0 * FINE + px, wz = z0 * FINE + py;
            // a hand isn't quite steady
            float jx = (noise(wx / 7F, wz / 7F, 1) - 0.5F) * 0.7F, jz = (noise(wx / 7F, wz / 7F, 2) - 0.5F) * 0.7F;
            float x = pad + (px + 0.5F) / FINE - 0.5F + jx, z = pad + (py + 0.5F) / FINE - 0.5F + jz;
            float s = mid(edge, w, x, z) + (noise(wx / 5F, wz / 5F, 3) - 0.5F) * 0.5F;
            if (s < 0.42F) continue;
            float solid = Math.clamp((s - 0.42F) / 0.3F, 0F, 1F);
            // and where the wood stops and the field begins is anybody's guess, so it wanders
            float ox = (noise(wx / 4F, wz / 4F, 12) - 0.5F) * 1.5F, oz = (noise(wx / 4F, wz / 4F, 13) - 0.5F) * 1.5F;
            int what = (raw[Math.round(x) * w + Math.round(z)] & 255) >> 4, by = (raw[Math.round(x + ox) * w + Math.round(z + oz)] & 255) >> 4;
            if (by != 0 && wet(by) == wet(what)) what = by;
            float sea = mid(water, w, x, z), far = mid(off, w, x, z), grain = noise(wx / 3F, wz / 3F, 4) - 0.5F, blot = noise(wx / 23F, wz / 23F, 5) - 0.5F;
            float ink = 0;
            int c;
            if (sea > 0.5F) {
                boolean ice = what == 3;
                float deep = Math.clamp((far - 0.55F) / 0.45F, 0F, 1F) * (0.45F + 0.55F * mid(down, w, x, z));
                c = ice ? 0xDDE3DE : mix(0xC5CDBE, 0x9BB0AE, deep);
                c = mix(c, 0x8FA3A1, 0.12F * blot + 0.05F * grain);
                if (!ice) {
                    // lines that follow the shore out, each fainter than the last
                    for (int k = 0; k < 3; k++) {
                        float at = 0.66F + k * 0.12F, wide = 0.012F + 0.004F * k;
                        if (Math.abs(far - at) < wide && noise(wx / 9F, wz / 9F, 6 + k) > 0.3F + 0.1F * k) ink = Math.max(ink, 0.34F - 0.09F * k);
                    }
                } else if (Math.floorMod(wx + wz * 2, 17) == 0 && noise(wx / 6F, wz / 6F, 9) > 0.62F) ink = 0.25F;
                if (sea < 0.72F) ink = Math.max(ink, sea < 0.62F ? 0.85F : 0.3F);
            } else {
                if (wet(what)) what = 5; // the edge of the wash runs over a bit
                c = mix(wash(what), 0xF0E4C8, 0.18F + 0.25F * blot);
                float h = mid(hill, w, x, z), slope = mid(hill, w, x + 0.8F, z + 0.8F) - mid(hill, w, x - 0.8F, z - 0.8F); // the light comes from the north-west
                c = mix(c, 0xFFF9E8, Math.clamp(slope * 0.22F, 0F, 0.4F));
                c = mix(c, 0x9A7F5E, Math.clamp(-slope * 0.16F, 0F, 0.42F));
                c = mix(c, 0xB79B72, 0.1F * grain);
                if (slope < -0.55F && Math.floorMod(wx - wz, slope < -1.5F ? 3 : 5) == 0 && noise(wx / 4F, wz / 4F, 8) > 0.28F) ink = Math.min(0.5F, 0.2F - slope * 0.13F);
                float line = h / 3;
                if (h > 2.6F && Math.abs(line - Math.round(line)) < 0.045F + 0.02F * Math.abs(slope)) ink = Math.max(ink, 0.18F);
                if (sea > 0.4F) ink = Math.max(ink, 0.9F);
            }
            c = mix(c, INK, ink * (0.86F + 0.28F * grain));
            if (solid < 1) c = mix(c, 0xA58A64, (1 - solid) * 0.35F);
            out[py * n + px] = Math.round(255 * solid * 0.94F) << 24 | c;
        }
        // and the little things: trees, tops, roofs
        for (int j = -4; j < side + 4; j++) for (int i = -4; i < side + 4; i++) {
            int wx = x0 + i, wz = z0 + j, k = (i + pad) * w + j + pad, p = raw[k];
            if (p == 0 || p > 255 || edge[k] < 0.99F) continue;
            int what = p >> 4, h = p & 15, r = hash(wx, wz, 11);
            int px = i * FINE + r % 4, py = j * FINE + r / 7 % 4;
            boolean top = h >= 5 && !wet(what);
            for (int a = -3; top && a <= 3; a++) for (int b = -3; b <= 3; b++) {
                int o = raw[k + a * w + b];
                if (o != 0 && !wet((o & 255) >> 4) && ((o & 15) > h || (o & 15) == h && (a < 0 || a == 0 && b < 0))) top = false;
            }
            if (top) mountain(out, n, px, py, 5 + Math.min(9, h), what == 7 || what == 10 || h > 11, r);
            else if (what == 6 || what == 10) {
                if (Math.floorMod(wx, 2) == Math.floorMod(wz / 2, 2) && Math.floorMod(wz, 2) == 0 && r % 5 != 0) stamp(out, n, px, py, what == 10 ? FIR : r % 3 == 0 ? FIR : TREE);
            } else if (what == 11 && Math.floorMod(wx, 3) == 0 && Math.floorMod(wz, 3) == 0) stamp(out, n, px, py, ROOF);
            else if (what == 5 && r % 37 == 0) stamp(out, n, px, py, TUFT);
            else if (what == 4 && r % 29 == 0) stamp(out, n, px, py, DOTS);
            else if (what == 13 && r % 13 == 0) stamp(out, n, px, py, REED);
            else if (what == 1 && r % 211 == 0) stamp(out, n, px, py, WAVE);
        }
        return out;
    }

    private static final String[] TREE = {" ### ", "#...#", "#..##", " ### ", "  #  "}, FIR = {"  #  ", " #.# ", " #.# ", "#..##", "  #  "}, ROOF = {"  #  ", " #o# ", "#ooo#", "#...#", "#####"},
            TUFT = {"# # #", " ### "}, DOTS = {"#  # ", "     ", "  #  "}, REED = {" # # ", " # ##", "# ## ", "#####"}, WAVE = {" ##   ##  ", "#  ###  ##"};

    private static void stamp(int[] out, int n, int x, int y, String[] what) {
        for (int j = 0; j < what.length; j++) for (int i = 0; i < what[j].length(); i++) {
            char c = what[j].charAt(i);
            if (c != ' ') dab(out, n, x + i - 2, y + j - what.length + 1, c == '#' ? INK : c == 'o' ? 0xB4583C : 0xE8DDBE, c == '#' ? 0.62F : 0.55F);
        }
    }

    private static void mountain(int[] out, int n, int x, int y, int tall, boolean snow, int r) {
        int lean = r % 3 - 1;
        for (int j = 0; j <= tall; j++) {
            int half = Math.round(j * 0.72F) + (j > 2 && (r >> j & 1) == 1 ? 1 : 0), mid = x + lean * (tall - j) / 5;
            for (int i = -half; i <= half; i++) {
                boolean line = i == -half || i == half, dark = i > 0 && (i + j) % 3 == 0 && j > (snow ? tall / 3 : 1);
                float fade = j > tall * 0.7F ? 1 - (j - tall * 0.7F) / (tall * 0.42F) : 1;
                dab(out, n, mid + i, y - tall + j, line || dark ? INK : snow && j < tall / 2 ? 0xFBF8EE : i > 0 ? 0xC4AE8C : 0xE6D9BB, (line ? 0.85F : dark ? 0.5F : 0.8F) * fade);
            }
        }
    }

    private static void dab(int[] out, int n, int x, int y, int c, float much) {
        if (x < 0 || y < 0 || x >= n || y >= n) return;
        int was = out[y * n + x];
        if (was >>> 24 < 200) return;
        out[y * n + x] = was & 0xFF000000 | mix(was & 0xFFFFFF, c, much);
    }
}

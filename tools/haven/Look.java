import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.IntStream;

/** Looks at a box of blocks without the game: java Look.java blocks.vox blocks.txt out.png WxH hour x,y,z,yaw,pitch[,fov] ... (tools/gen_haven.py writes both) */
public class Look {
    static int nx, ny, nz, ox, oy, oz;
    static short[] g;
    static byte[] lit;
    static float[][] top, side;
    static float[] emit;
    static float[][][] boxes;
    static boolean[] air, water, full;

    static int at(int x, int y, int z) { return x < 0 || y < 0 || z < 0 || x >= nx || y >= ny || z >= nz ? 0 : g[(x * nz + z) * ny + y] & 0xFFFF; }
    static int light(int x, int y, int z) { return x < 0 || y < 0 || z < 0 || x >= nx || y >= ny || z >= nz ? 0 : lit[(x * nz + z) * ny + y]; }

    /** hit: distance, face, block, cell x y z */
    static boolean cast(double ex, double ey, double ez, double dx, double dy, double dz, double far, boolean seeWater, double[] hit) {
        int x = (int) Math.floor(ex), y = (int) Math.floor(ey), z = (int) Math.floor(ez);
        int sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
        double ax = Math.abs(1 / dx), ay = Math.abs(1 / dy), az = Math.abs(1 / dz);
        double tx = (dx > 0 ? x + 1 - ex : ex - x) * ax, ty = (dy > 0 ? y + 1 - ey : ey - y) * ay, tz = (dz > 0 ? z + 1 - ez : ez - z) * az, t = 0;
        while (t < far) {
            int b = at(x, y, z);
            if (!air[b] && (seeWater || !water[b])) {
                double best = 1e9;
                int face = 0;
                for (float[] q : boxes[b]) {
                    double a = -1e9, c = 1e9;
                    int f = 0;
                    double[] o = {ex - x, ey - y, ez - z}, d = {dx, dy, dz};
                    for (int i = 0; i < 3; i++) {
                        double u = (q[i] - o[i]) / d[i], v = (q[i + 3] - o[i]) / d[i];
                        if (u > v) { double w = u; u = v; v = w; }
                        if (u > a) { a = u; f = i; }
                        c = Math.min(c, v);
                    }
                    if (a <= c && c > 1e-4 && a > 1e-4 && a < best) { best = a; face = f; }
                }
                if (best < 1e8) { hit[0] = best; hit[1] = face; hit[2] = b; hit[3] = x; hit[4] = y; hit[5] = z; return true; }
            }
            if (tx < ty && tx < tz) { t = tx; tx += ax; x += sx; } else if (ty < tz) { t = ty; ty += ay; y += sy; } else { t = tz; tz += az; z += sz; }
            if (y < 0 && sy < 0 || y >= ny && sy > 0 || x < 0 && sx < 0 || x >= nx && sx > 0 || z < 0 && sz < 0 || z >= nz && sz > 0) return false;
        }
        return false;
    }

    public static void main(String[] a) throws Exception {
        ByteBuffer v = ByteBuffer.wrap(Files.readAllBytes(Path.of(a[0]))).order(ByteOrder.LITTLE_ENDIAN);
        nx = v.getInt(); ny = v.getInt(); nz = v.getInt(); ox = v.getInt(); oy = v.getInt(); oz = v.getInt();
        g = new short[nx * ny * nz];
        v.asShortBuffer().get(g);
        List<String> rows = Files.readAllLines(Path.of(a[1]));
        int n = rows.size();
        top = new float[n][]; side = new float[n][]; emit = new float[n]; boxes = new float[n][][]; air = new boolean[n]; water = new boolean[n]; full = new boolean[n];
        for (int i = 0; i < n; i++) { // name|r g b|r g b|light|x0 y0 z0 x1 y1 z1;...
            String[] p = rows.get(i).split("\\|", -1);
            top[i] = floats(p[1]); side[i] = floats(p[2]); emit[i] = Float.parseFloat(p[3]);
            air[i] = p[4].isEmpty(); water[i] = p[0].startsWith("water");
            boxes[i] = air[i] ? new float[0][] : Arrays.stream(p[4].split(";")).map(Look::floats).toArray(float[][]::new);
            full[i] = !air[i] && !water[i] && p[4].equals("0 0 0 1 1 1");
        }
        lit = new byte[g.length];
        ArrayDeque<int[]> q = new ArrayDeque<>();
        for (int x = 0; x < nx; x++) for (int z = 0; z < nz; z++) for (int y = 0; y < ny; y++) {
            int e = (int) emit[at(x, y, z)];
            if (e > 0) { lit[(x * nz + z) * ny + y] = (byte) e; q.add(new int[] {x, y, z}); }
        }
        int[][] six = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        while (!q.isEmpty()) {
            int[] c = q.poll();
            int l = light(c[0], c[1], c[2]) - 1;
            if (l <= 0) continue;
            for (int[] s : six) {
                int x = c[0] + s[0], y = c[1] + s[1], z = c[2] + s[2];
                if (x < 0 || y < 0 || z < 0 || x >= nx || y >= ny || z >= nz || full[at(x, y, z)] || light(x, y, z) >= l) continue;
                lit[(x * nz + z) * ny + y] = (byte) l;
                q.add(new int[] {x, y, z});
            }
        }
        int W = Integer.parseInt(a[3].split("x")[0]), H = Integer.parseInt(a[3].split("x")[1]);
        int cols = a.length - 5 > 1 ? 2 : 1, lines = (a.length - 5 + cols - 1) / cols;
        BufferedImage sheet = new BufferedImage(W * cols, H * lines, BufferedImage.TYPE_INT_RGB);
        for (int s = 5; s < a.length; s++) {
            double hour = Double.parseDouble(a[4]);
            String view = a[s];
            if (view.contains("@")) { hour = Double.parseDouble(view.split("@")[1]); view = view.split("@")[0]; }
            shoot(sheet, (s - 5) % cols * W, (s - 5) / cols * H, W, H, floats(view.replace(',', ' ')), hour);
        }
        javax.imageio.ImageIO.write(sheet, a[2].endsWith("jpg") ? "jpg" : "png", new File(a[2]));
    }

    static float[] floats(String s) {
        String[] p = s.trim().split("\\s+");
        float[] f = new float[p.length];
        for (int i = 0; i < f.length; i++) f[i] = Float.parseFloat(p[i]);
        return f;
    }

    static void shoot(BufferedImage out, int px, int py, int W, int H, float[] c, double hour) {
        double yaw = Math.toRadians(c[3]), pitch = Math.toRadians(c[4]), k = Math.tan(Math.toRadians((c.length > 5 ? c[5] : 70) / 2));
        double fx = -Math.sin(yaw) * Math.cos(pitch), fy = -Math.sin(pitch), fz = Math.cos(yaw) * Math.cos(pitch), rx = -Math.cos(yaw), rz = -Math.sin(yaw);
        double turn = rz * fx - rx * fz < 0 ? -1 : 1, ux = -rz * fy * turn, uy = (rz * fx - rx * fz) * turn, uz = rx * fy * turn; // right x forward, whichever way up is
        boolean night = hour > 19 || hour < 5;
        double sa = Math.PI * (Math.min(18.4, Math.max(5.6, hour)) - 6) / 12, lx = Math.cos(sa) * 0.8 + 0.12, ly = Math.max(0.16, Math.sin(sa)), lz = 0.45, ll = Math.sqrt(lx * lx + ly * ly + lz * lz);
        double sx = lx / ll, sy = ly / ll, sz = lz / ll, low = 1 - Math.min(1, ly * 1.6);
        double[] sun = night ? new double[] {.10, .13, .22} : new double[] {1.0, .94 - low * .22, .82 - low * .42}, sky = night ? new double[] {.075, .095, .17} : new double[] {.44 - low * .06, .52 - low * .10, .66 - low * .1};
        double[] hz = night ? new double[] {.05, .07, .14} : new double[] {.72 + low * .2, .82 - low * .08, .95 - low * .3}, zen = night ? new double[] {.01, .015, .05} : new double[] {.32, .52, .86};
        IntStream.range(0, H).parallel().forEach(j -> {
            double[] hit = new double[6], h2 = new double[6];
            Random r = new Random(j * 7919L);
            for (int i = 0; i < W; i++) {
                double[] sum = new double[3];
                for (int ss = 0; ss < 2; ss++) {
                    double qx = ((i + (ss == 0 ? .25 : .75)) / W * 2 - 1) * k * W / H, qy = (1 - (j + (ss == 0 ? .25 : .75)) / H * 2) * k;
                    double dx = fx + rx * qx + ux * qy, dy = fy + uy * qy, dz = fz + rz * qx + uz * qy, dl = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    dx = dx / dl + 1e-7; dy = dy / dl + 1e-7; dz = dz / dl + 1e-7;
                    double up = Math.max(0, dy), t = Math.pow(up, .6);
                    double[] back = {hz[0] + (zen[0] - hz[0]) * t, hz[1] + (zen[1] - hz[1]) * t, hz[2] + (zen[2] - hz[2]) * t}, col = back;
                    double ex = c[0] - ox, ey = c[1] - oy, ez = c[2] - oz, start = 0;
                    // from outside the box, step up to it
                    double in = 0;
                    if (ey >= ny) in = dy < 0 ? (ey - ny + .01) / -dy : 1e9;
                    if (ez >= nz) in = Math.max(in, dz < 0 ? (ez - nz + .01) / -dz : 1e9);
                    if (ez < 0) in = Math.max(in, dz > 0 ? (.01 - ez) / dz : 1e9);
                    if (ex >= nx) in = Math.max(in, dx < 0 ? (ex - nx + .01) / -dx : 1e9);
                    if (ex < 0) in = Math.max(in, dx > 0 ? (.01 - ex) / dx : 1e9);
                    boolean got = in < 1e8 && cast(ex + dx * in, ey + dy * in, ez + dz * in, dx, dy, dz, 900, true, hit);
                    double seaT = dy < 0 ? (ey + oy + .12) / -dy : 1e9; // the sea all round
                    if (!got && seaT < 2000) { hit[0] = seaT; hit[2] = -1; in = 0; got = true; }
                    if (got) {
                        double T = in + hit[0], wx = ex + dx * T, wy = ey + dy * T, wz = ez + dz * T;
                        int b = (int) hit[2], f = (int) hit[1];
                        boolean wet = b < 0 || water[b];
                        if (wet) {
                            double fres = .12 + .6 * Math.pow(1 - Math.abs(dy), 4), glint = Math.sin(wx * 1.7 + wz * .6) * Math.sin(wz * 1.9 - wx * .3) * .02;
                            double[] deep = night ? new double[] {.02, .04, .09} : new double[] {.10, .30, .44};
                            if (cast(wx + dx * .01, wy + dy * .01, wz + dz * .01, dx, dy, dz, 14, false, h2)) {
                                double m = Math.exp(-h2[0] / 5) * .7;
                                float[] p = top[(int) h2[2]];
                                double el = Math.pow(.8, 15 - light((int) h2[3], (int) h2[4] + 1, (int) h2[5]));
                                for (int q = 0; q < 3; q++) deep[q] = deep[q] * (1 - m) + p[q] * (sky[q] + .5 * sun[q] + el) * m * (q == 0 ? .6 : .95);
                            }
                            double rdy = -dy;
                            double[] mir = {hz[0] + (zen[0] - hz[0]) * Math.pow(Math.max(0, rdy), .6), hz[1] + (zen[1] - hz[1]) * Math.pow(Math.max(0, rdy), .6), hz[2] + (zen[2] - hz[2]) * Math.pow(Math.max(0, rdy), .6)};
                            if (b >= 0 && f == 1 && cast(wx, wy + .01, wz, dx, rdy, dz, 200, false, h2)) {
                                float[] p = h2[1] == 1 ? top[(int) h2[2]] : side[(int) h2[2]];
                                double el = Math.max(emit[(int) h2[2]] / 12, Math.pow(.8, 15 - light((int) h2[3], (int) h2[4], (int) h2[5])) * .9);
                                for (int q = 0; q < 3; q++) mir[q] = p[q] * (sky[q] * .8 + sun[q] * .45 + el * (q == 0 ? 1.1 : q == 1 ? .8 : .5));
                            }
                            col = new double[] {deep[0] * (1 - fres) + mir[0] * fres + glint, deep[1] * (1 - fres) + mir[1] * fres + glint, deep[2] * (1 - fres) + mir[2] * fres + glint};
                        } else {
                            double nxx = f == 0 ? -Math.signum(dx) : 0, nyy = f == 1 ? -Math.signum(dy) : 0, nzz = f == 2 ? -Math.signum(dz) : 0;
                            double sxp = wx + nxx * .01, syp = wy + nyy * .01, szp = wz + nzz * .01, nl = nxx * sx + nyy * sy + nzz * sz;
                            double s = nl > 0 && !cast(sxp, syp, szp, sx + 1e-7, sy, sz, 160, false, h2) ? nl : 0, open = 0;
                            for (int q = 0; q < 4; q++) {
                                double ax = r.nextGaussian() + nxx * 1.2, ay = r.nextGaussian() + nyy * 1.2 + .5, az = r.nextGaussian() + nzz * 1.2, al = Math.sqrt(ax * ax + ay * ay + az * az) + 1e-6;
                                if (!cast(sxp, syp, szp, ax / al + 1e-7, ay / al + 1e-7, az / al + 1e-7, 14, false, h2)) open += .25;
                            }
                            float[] p = f == 1 && dy < 0 ? top[b] : side[b];
                            int L = light((int) Math.floor(sxp), (int) Math.floor(syp), (int) Math.floor(szp));
                            double el = L == 0 ? 0 : Math.pow(.83, 15 - L) * (night ? 1.05 : .45), noise = 1 + ((((int) hit[3] * 73856093 ^ (int) hit[4] * 19349663 ^ (int) hit[5] * 83492791) >>> 9 & 63) / 63.0 - .5) * .13;
                            col = new double[3];
                            for (int q = 0; q < 3; q++) col[q] = p[q] * noise * (sky[q] * (.25 + .75 * open) + sun[q] * s * .95 + el * (q == 0 ? 1.15 : q == 1 ? .82 : .50)) + (emit[b] > 0 ? p[q] * emit[b] / 15 * (night ? .9 : .5) : 0);
                        }
                        double fog = 1 - Math.exp(-Math.max(0, T - 60) / 700);
                        for (int q = 0; q < 3; q++) col[q] = col[q] * (1 - fog) + hz[q] * fog;
                    }
                    for (int q = 0; q < 3; q++) sum[q] += col[q] / 2;
                }
                int rgb = 0;
                for (int q = 0; q < 3; q++) { double e = sum[q] * (night ? 1.5 : 1.12); e = Math.pow(e / (1 + e * .18), 1 / 1.25); rgb = rgb << 8 | (int) (Math.min(1, Math.max(0, e)) * 255); }
                out.setRGB(px + i, py + j, rgb);
            }
        });
    }
}

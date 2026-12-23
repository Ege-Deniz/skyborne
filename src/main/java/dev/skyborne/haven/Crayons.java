package dev.skyborne.haven;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.zip.GZIPInputStream;

/**
 * Pip's crayons, and what he does with them. {@code tools/gen_pip.py} drew all the parts, which is where to go to change how
 * anything looks; this puts them on one sheet of paper, never twice the same way. It knows nothing about the game, only which
 * colour goes where, so it can be run and looked at without starting it.
 */
public final class Crayons {
    public static final int SIDE = 128;

    /** What's happening in it. The words are for the lang file: pip.skyborne.it.(name). */
    public enum Scene {
        STANDING, FALLING, LANTERNS, GOAT, FOOT, RIDING, RAIN, STORM, NIGHT, SHINING, FIGHT, GOLD, EGG, BALL, ON_HEAD, ISLE, STAR, HOME;

        public final String id = this.name().toLowerCase(Locale.ROOT);
    }

    /** Who he's drawing. {@code who} is any number that's always the same for the same person, so your jumper doesn't change colour. */
    public record Sitters(String you, int who, boolean hat, String dragon, int kind, int coat, boolean small) {}

    // the box: map colours by their number, as in the script
    private static final int GRASS = 1, SAND = 2, RED = 4, ICE = 5, GREEN = 7, WHITE = 8, BLUE = 12, PAPER = 14, ORANGE = 15, SKY = 17, YELLOW = 18, LIME = 19,
            PINK = 20, GREY = 21, SILVER = 22, PURPLE = 24, NAVY = 25, BROWN = 26, BLACK = 29, GOLD = 30, TAN = 40, TEAL = 56;
    // whatever colour it is
    private static final int MAIN = 52, WING = 53, SHINE = 54, BELLY = 55, JUMPER = 57, HAIR = 59, INK = 61;
    private static final int[] JUMPERS = {RED, ORANGE, LIME, PURPLE, BLUE, PINK, TEAL, GREEN}, HAIRS = {BROWN, GREY, ORANGE, TAN, GOLD, BLACK};
    private static final int GROUND = 95;

    private record Part(int w, int h, int x, int y, byte[] px) {}

    private static Crayons box;

    private final Map<String, Part> parts = new HashMap<>();
    private final String[] kinds = {"nightglide", "cinderhorn", "tidewyrm", "rimeback", "twinstorm", "thornquill", "duneskate", "mirehood", "lumenmoth"};
    private final byte[][][] coats = new byte[this.kinds.length][5][4];
    /** Where you sit on it, from the middle of its feet: big, small, and smallest. */
    private final byte[][] seats = new byte[this.kinds.length][6];

    private static synchronized Crayons box() {
        if (box == null) {
            try (InputStream raw = Crayons.class.getResourceAsStream("/data/skyborne/pip/crayons.bin")) {
                if (raw == null) throw new IOException("they aren't there");
                box = new Crayons(new DataInputStream(new BufferedInputStream(new GZIPInputStream(raw))));
            } catch (IOException e) {
                throw new IllegalStateException("Can't find Pip's crayons", e);
            }
        }
        return box;
    }

    private Crayons(DataInputStream in) throws IOException {
        if (!new String(in.readNBytes(7), StandardCharsets.US_ASCII).equals("CRAYON1")) throw new IOException("not crayons");
        for (int k = 0; k < this.kinds.length; k++) {
            for (byte[] coat : this.coats[k]) in.readFully(coat);
            in.readFully(this.seats[k]);
        }
        int n = in.readUnsignedShort();
        for (int i = 0; i < n; i++) {
            String name = in.readUTF();
            int w = in.readUnsignedByte(), h = in.readUnsignedByte(), x = in.readShort(), y = in.readShort();
            this.parts.put(name, new Part(w, h, x, y, in.readNBytes(w * h)));
        }
    }

    /** It takes a lot of blue to do a blue one. */
    public static boolean runsOut(int kind, int coat) {
        int c = box().coats[kind][coat][0];
        return c == NAVY || c == SKY || c == BLUE || c == ICE;
    }

    /** One drawing, as the map wants it: 128 by 128, a colour a byte. */
    public static byte[] draw(Sitters s, Scene scene, long seed) {
        return new Sheet(box(), s, new Random(seed)).draw(scene);
    }

    private static final class Sheet {
        private final Crayons box;
        private final Sitters s;
        private final Random r;
        private final boolean flip;
        private final byte[] px = new byte[SIDE * SIDE];
        private final int[] crayon = new int[64];
        private final boolean outOfBlue;

        Sheet(Crayons box, Sitters s, Random r) {
            this.box = box;
            this.s = s;
            this.r = r;
            this.flip = r.nextInt(3) == 0;
            this.outOfBlue = runsOut(s.kind, s.coat);
            java.util.Arrays.fill(this.px, (byte) (PAPER << 2 | 2));
            for (int i = 0; i < 64; i++) this.crayon[i] = i;
            byte[] coat = box.coats[s.kind][s.coat];
            this.crayon[MAIN] = coat[0];
            this.crayon[WING] = coat[1];
            this.crayon[SHINE] = coat[2];
            this.crayon[BELLY] = coat[3];
            this.crayon[JUMPER] = JUMPERS[Math.floorMod(s.who, JUMPERS.length)];
            this.crayon[HAIR] = HAIRS[Math.floorMod(s.who / JUMPERS.length, HAIRS.length)];
        }

        // ------------------------------------------------ sticking things down

        private void put(String name, int x, int y) {
            this.put(name, x, y, this.flip, false);
        }

        /** {@code flip}: facing the other way, and on the other side of the sheet. */
        private void put(String name, int x, int y, boolean flip, boolean upsideDown) {
            Part p = this.box.parts.get(name);
            if (p == null) return;
            boolean dragon = this.outOfBlue && name.startsWith(this.box.kinds[this.s.kind]);
            for (int j = 0; j < p.h; j++) {
                for (int i = 0; i < p.w; i++) {
                    int b = p.px[j * p.w + i] & 255;
                    if (b == 0) continue;
                    int at = x + i - p.x, down = upsideDown ? y - j + p.y : y + j - p.y;
                    if (flip) at = SIDE - 1 - at;
                    if (at < 0 || at >= SIDE || down < 0 || down >= SIDE) continue;
                    int slot = b >> 2, c = this.crayon[slot];
                    // it's a long dragon, and it was a short crayon
                    if (dragon && slot == MAIN && i > p.w * 0.6 + (j * 7 % 5) * 0.6) c = GREEN;
                    this.px[down * SIDE + at] = (byte) (c << 2 | b & 3);
                }
            }
        }

        private int near(int x, int by) {
            return x + this.r.nextInt(by * 2 + 1) - by;
        }

        private void dragon(String size, int x, int y) {
            this.put(this.box.kinds[this.s.kind] + size, x, y);
        }

        /** You, standing or otherwise, and something on your head if he felt like it. {@code up}: from your feet to your hair. */
        private void you(String how, int x, int y, int up) {
            this.put(how, x, y);
            if (up <= 0) return;
            if (this.s.hat) this.put("hat4", x, y - up, this.flip, false);
            else if (this.r.nextInt(5) < 2) this.put("hat" + this.r.nextInt(4), x, y - up, this.flip, false);
        }

        /** On its back. Your legs go down both sides, because he can see both of them in his head. */
        private void riding(int size, int x, int y) {
            byte[] seat = this.box.seats[this.s.kind];
            this.you(size == 0 ? "me_ride" : "me_ride_s", x + seat[size * 2], y + seat[size * 2 + 1] + 4, size == 0 ? 24 : 19);
        }

        private void sun() {
            int k = this.r.nextInt(4);
            if (k == 0) this.put("sun0", 0, 0);
            else this.put("sun" + k, this.near(20, 3), this.near(21, 2));
        }

        private void day() {
            this.put("sky", 0, 0, false, false);
            this.sun();
            if (this.r.nextInt(3) != 0) this.put("cloud0", this.near(62, 14), this.near(17, 3));
            for (int i = this.r.nextInt(3); i > 0; i--) this.put("bird", this.near(50, 14), this.near(30, 5));
        }

        private void night() {
            this.put("dark", 0, 0, false, false);
            this.put("moon", this.near(16, 3), this.near(17, 2));
        }

        private void ground() {
            this.put("grass", 0, GROUND);
        }

        /** The corner he had some space left in. */
        private void somethingElse(int x) {
            switch (this.r.nextInt(6)) {
                case 0, 1 -> this.put("flower" + this.r.nextInt(2), x, GROUND + 2);
                case 2 -> {
                    this.put("flower0", x - 4, GROUND + 2);
                    this.put("flower1", x + 6, GROUND + 3);
                }
                case 3 -> this.put("sandwich", x, GROUND - 1); // that's your sandwich
                default -> {}
            }
        }

        // ------------------------------------------------ what's going on

        byte[] draw(Scene scene) {
            String big = this.s.small ? "_s" : "";
            int size = this.s.small ? 1 : 0;
            switch (scene) {
                case FALLING -> {
                    this.day();
                    this.put("cloud0", this.near(104, 8), 24);
                    this.dragon("", 83, 101);
                    this.you("me_fall", this.near(21, 2), this.near(67, 4), 0);
                    this.put(this.s.hat ? "hat4" : "hat1", this.near(33, 3), this.near(29, 2), this.flip, true); // you had it on when you set off
                }
                case LANTERNS -> {
                    this.night();
                    this.ground();
                    int[] xs = {42, 62, 82, 103, 119, 52, 92}, ys = {34, 18, 40, 22, 42, 52, 12};
                    int first = this.r.nextInt(3);
                    for (int i = 0; i < xs.length; i++) this.put((i + first) % 3 == 2 ? "lantern1" : (i + first) % 3 == 1 ? "lantern2" : "lantern0", this.near(xs[i], 4), this.near(ys[i], 4));
                    this.dragon("_s", 86, GROUND + 1);
                    this.you("me_cheer", this.near(26, 3), GROUND + 3, 33);
                }
                case GOAT -> {
                    this.day();
                    this.ground();
                    this.dragon("_s", 97, this.near(62, 3)); // it was mostly up there
                    this.you("me_cheer", 17, GROUND + 3, 33);
                    this.put("goat_b", 62, GROUND + 4);
                    this.put("hat0", 47, GROUND - 40);
                }
                case FOOT -> {
                    this.day();
                    this.ground();
                    this.put("foot", 46, -8);
                    this.dragon("_s", 30, GROUND + 1);
                    this.you("me_cheer_s", 66, GROUND + 7, 0);
                }
                case RIDING -> {
                    this.day();
                    this.dragon(big, 72, 88);
                    this.riding(size, 72, 88);
                    this.put("puff", this.near(30, 8), 93);
                    this.put("puff", this.near(98, 8), 95);
                }
                case RAIN, STORM -> {
                    this.put("rain", 0, 14);
                    this.put("cloud1", this.near(24, 5), 11);
                    this.put("cloud1", this.near(68, 5), 9);
                    this.put("cloud1", this.near(108, 4), 12);
                    if (scene == Scene.STORM) {
                        this.dragon(big, 74, 92);
                        this.riding(size, 74, 92);
                        this.put("zap", this.near(24, 5), 18);
                        this.put("zap", this.near(112, 3), 20);
                    } else {
                        this.put("wet", 0, GROUND);
                        this.dragon(big, 84, GROUND + 1);
                        for (int y = 57; y < GROUND + 6; y++) for (int x = 6; x < 46; x++) this.dry(x, y);
                        this.you("me_sit", 25, GROUND + 4, 0);
                        this.put("canopy", 60, 72);
                    }
                }
                case NIGHT, SHINING -> {
                    this.night();
                    this.ground();
                    for (int i = 0; i < 5; i++) this.put(i % 2 == 0 ? "star" : "spark", this.near(44 + i * 18, 5), this.near(14, 8));
                    if (scene == Scene.SHINING) this.put("shine", 78, 64);
                    this.dragon(scene == Scene.SHINING ? "_s" : big, 82, GROUND + 1);
                    this.you("me_sit", this.near(19, 2), GROUND + 4, 26);
                }
                case FIGHT -> {
                    this.day();
                    this.ground();
                    this.dragon(big, 84, GROUND - 2);
                    this.you("me_cheer", 17, GROUND - 1, 33);
                    this.put("flat", this.near(52, 4), GROUND + 6);
                }
                case GOLD -> {
                    this.day();
                    this.ground();
                    this.dragon(big, 85, GROUND);
                    this.you("me_cheer", 16, GROUND + 2, 33);
                    this.put("gold", 43, GROUND + 5);
                    this.put("spark", 34, GROUND - 20);
                    this.put("spark", 50, GROUND - 24);
                }
                case EGG -> {
                    this.day();
                    this.ground();
                    this.dragon(big, 85, GROUND);
                    this.you("me_stand", 16, GROUND + 2, 33);
                    this.put("egg_b", 43, GROUND + 1);
                    this.put("bed", 43, GROUND + 6);
                }
                case BALL -> {
                    this.day();
                    this.ground();
                    this.dragon(big, 85, GROUND + 1);
                    this.you("me_stand", 17, GROUND + 3, 33);
                    this.put("ball", this.near(42, 2), this.near(52, 5));
                }
                case ON_HEAD -> {
                    this.day();
                    this.ground();
                    this.you("me_stand", 60, GROUND + 3, 0);
                    this.dragon("_t", 60, GROUND - 28);
                    this.somethingElse(100);
                    this.put("house", 104, GROUND + 1);
                }
                case ISLE -> {
                    this.day();
                    this.put("isle", 26, 72);
                    this.dragon(big, 86, 101);
                    this.you("me_sit", 22, 71, 0);
                }
                case STAR -> {
                    this.put("dark", 0, 0, false, false);
                    this.put("moon", 112, 17);
                    this.dragon(big, 76, 98);
                    this.riding(size, 76, 98);
                    this.put("star", this.near(20, 4), this.near(40, 5));
                    for (int i = 0; i < 4; i++) this.put("spark", 28 + i * 7, 32 - i * 6);
                }
                case HOME -> {
                    this.day();
                    this.ground();
                    this.put("house", 20, GROUND - 5);
                    this.dragon(big, 84, GROUND);
                    this.you("me_stand", 38, GROUND + 4, 33);
                }
                default -> {
                    this.day();
                    this.ground();
                    this.dragon(big, 84, GROUND + 1);
                    this.you(this.r.nextBoolean() ? "me_stand" : "me_cheer", this.near(17, 1), GROUND + 3, 33);
                    this.somethingElse(this.near(41, 2));
                }
            }
            this.names();
            return this.px;
        }

        /** It isn't raining under there. That's the point of it. */
        private void dry(int x, int y) {
            int at = this.flip ? SIDE - 1 - x : x, i = y * SIDE + at, c = (this.px[i] & 255) >> 2;
            if (y < GROUND && (c == BLUE || c == SKY)) this.px[i] = (byte) (PAPER << 2 | 2);
        }

        // ------------------------------------------------ in his best writing

        private void names() {
            this.write(this.s.you, 104, this.flip, this.crayon[JUMPER]);
            int ink = this.crayon[MAIN], w = this.write(this.s.dragon, 116, !this.flip, ink == SAND || ink == WHITE || ink == SILVER || ink == YELLOW ? BLACK : ink);
            if (w < 92) this.write("PIP", 116, this.flip, BLACK);
        }

        /** Every so often one of them comes out backwards. */
        private int write(String name, int y, boolean right, int ink) {
            String t = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toUpperCase(Locale.ROOT).strip();
            if (t.length() > 16) t = t.substring(0, 16).strip();
            int n = t.length(), width = 0, back = 2;
            for (int i = 0; i < n; i++) width += this.advance(t.charAt(i));
            double squeeze = Math.min(1.0, 123.0 / Math.max(1, width));
            width = (int) (width * squeeze);
            double x = right ? SIDE - 2 - width - this.r.nextInt(3) : 2 + this.r.nextInt(3);
            x = Math.max(1, x);
            int was = this.crayon[INK];
            this.crayon[INK] = ink;
            for (int i = 0; i < n; i++) {
                char c = t.charAt(i);
                boolean backwards = back > 0 && n > 2 && this.r.nextInt(9) == 0;
                if (backwards) back--;
                if (c != ' ') this.letter(this.box.parts.containsKey("_" + c) ? "_" + c : "squiggle", (int) Math.round(x), y + (this.r.nextInt(4) == 0 ? 1 : 0), backwards);
                x += this.advance(c) * squeeze;
            }
            this.crayon[INK] = was;
            return width;
        }

        private int advance(char c) {
            if (c == ' ') return 5;
            Part p = this.box.parts.get("_" + c);
            return p == null ? 10 : p.w;
        }

        private void letter(String name, int x, int y, boolean backwards) {
            Part p = this.box.parts.get(name);
            this.put(name, backwards ? SIDE - x - p.w : x, y, backwards, false);
        }
    }
}

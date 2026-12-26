package dev.skyborne.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import org.joml.Matrix3x2fStack;
import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.network.ChartPayload;
import dev.skyborne.world.Chart;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/**
 * The map in the back of the book ({@link Chart}). Drag it about, scroll to look closer. It goes on drawing itself while it's open,
 * so you can glide along and watch the coast appear.
 */
@EventBusSubscriber(modid = Skyborne.MODID, value = Dist.CLIENT)
public class ChartScreen extends Screen {
    private static final int INK = 0xFF3B2F25, FAINT = 0xFF8C7B66, EDGE = 0xFF6B4F35;
    private static final Identifier PAPER = gui("chart_paper"), MARKS = gui("chart_marks"), ROSE = gui("chart_rose");
    private static final List<String> ICONS = List.of("you", "haven", "bed", "isle", "needles", "valley", "mark", "heard");
    private static final int PIXELS = Chart.SIDE * ChartInk.FINE, MOST = 120;
    private static final float CLOSE = 1.1F, WIDE = 0.07F;

    private static final Map<Long, Sheet> sheets = new HashMap<>();
    private static List<Chart.Place> places = List.of();
    private static List<Chart.Mark> marks = List.of();
    private static int[] trail = new int[0];
    /** The part of the book that was open last. */
    static boolean last;
    private static float wasZoom = 0.32F;

    private static final class Paper extends DynamicTexture {
        Paper(NativeImage image) {
            super(() -> "Underwing map", image);
            this.sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        }
    }

    private static final class Sheet {
        int version = -1;
        byte @Nullable [] points;
        @Nullable Paper paper;
        @Nullable CompletableFuture<int[]> pen;
        boolean stale = true;
        long used, since;
    }

    private final ItemStack codex;
    private int left, top, w, h;
    private double x, z;
    private float zoom = wasZoom, to = wasZoom;
    private double overX, overY;
    private boolean following = true;
    private int age;

    public ChartScreen(ItemStack codex) {
        super(Component.translatable("chart.skyborne.title"));
        this.codex = codex;
        last = true;
    }

    private static Identifier gui(String name) {
        return Identifier.fromNamespaceAndPath(Skyborne.MODID, "textures/gui/" + name + ".png");
    }

    // ================================================================ what's on it

    public static void onChart(ChartPayload msg) {
        for (ChartPayload.Sheet s : msg.sheets()) {
            Sheet sheet = sheets.computeIfAbsent(s.at(), k -> new Sheet());
            sheet.version = s.version();
            sheet.points = ChartPayload.unpack(s.points());
            int sx = (int) (s.at() >> 32), sz = (int) s.at();
            for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
                Sheet by = sheets.get(Chart.key(sx + i, sz + j)); // the ones next to it look over the edge
                if (by != null) by.stale = true;
            }
        }
        if (!msg.whole()) return;
        places = msg.places();
        marks = msg.marks();
        trail = msg.trail().stream().mapToInt(Integer::intValue).toArray();
    }

    @SubscribeEvent
    static void onLeave(ClientPlayerNetworkEvent.LoggingOut event) {
        for (Sheet s : sheets.values()) if (s.paper != null) s.paper.close();
        sheets.clear();
        places = List.of();
        marks = List.of();
        trail = new int[0];
    }

    private static void ask() {
        Map<Long, Integer> have = new HashMap<>();
        for (var e : sheets.entrySet()) if (e.getValue().version >= 0 && have.size() < 2000) have.put(e.getKey(), e.getValue().version);
        ClientPacketDistributor.sendToServer(new ChartPayload.Ask(have));
    }

    private static void draw(long at, Sheet s) {
        int sx = (int) (at >> 32), sz = (int) at;
        byte[][] around = new byte[9][];
        for (int i = 0; i < 9; i++) {
            Sheet by = sheets.get(Chart.key(sx + i / 3 - 1, sz + i % 3 - 1));
            around[i] = by == null ? null : by.points;
        }
        int x0 = sx * Chart.SIDE, z0 = sz * Chart.SIDE;
        s.stale = false;
        s.pen = CompletableFuture.supplyAsync(() -> ChartInk.draw((x, z) -> {
            byte[] p = around[(Math.floorDiv(x, Chart.SIDE) - sx + 1) * 3 + Math.floorDiv(z, Chart.SIDE) - sz + 1];
            return p == null ? 0 : p[Math.floorMod(x, Chart.SIDE) * Chart.SIDE + Math.floorMod(z, Chart.SIDE)];
        }, x0, z0, Chart.SIDE), Util.backgroundExecutor());
    }

    private static void dry(Sheet s) {
        if (s.pen == null || !s.pen.isDone()) return;
        CompletableFuture<int[]> pen = s.pen;
        s.pen = null;
        if (pen.isCompletedExceptionally()) return;
        int[] drawn = pen.join();
        NativeImage image = s.paper == null ? new NativeImage(PIXELS, PIXELS, false) : s.paper.getPixels();
        if (image == null) return;
        for (int j = 0; j < PIXELS; j++) for (int i = 0; i < PIXELS; i++) image.setPixel(i, j, drawn[j * PIXELS + i]);
        if (s.paper == null) {
            s.paper = new Paper(image);
            s.since = Util.getMillis();
        } else s.paper.upload();
    }

    // ================================================================ handling it

    @Override
    protected void init() {
        this.w = Math.min(this.width - 24, 520);
        this.h = Math.min(this.height - 24, 330);
        this.left = (this.width - this.w) / 2;
        this.top = (this.height - this.h) / 2;
        Component back = Component.translatable("chart.skyborne.back");
        Ribbon ribbon = new Ribbon(0, this.top - 3, back, () -> {
            last = false;
            this.minecraft.gui.setScreen(new CodexScreen(this.codex));
        });
        ribbon.setX(this.left + this.w - 12 - ribbon.getWidth());
        this.addRenderableWidget(ribbon);
        if (this.age == 0) {
            ask();
            this.home();
        }
    }

    private boolean here() {
        return this.minecraft.level != null && this.minecraft.player != null && this.minecraft.level.dimension() == Level.OVERWORLD;
    }

    private void home() {
        if (!this.here()) return;
        this.x = this.minecraft.player.getX();
        this.z = this.minecraft.player.getZ();
    }

    @Override
    public void tick() {
        if (++this.age % 30 == 0) ask();
        List<Sheet> dry = sheets.values().stream().filter(s -> s.paper != null).sorted(java.util.Comparator.comparingLong(s -> s.used)).toList();
        for (int i = 0; i < dry.size() - MOST; i++) { // too many to have lying about: put the ones nobody's looking at away
            dry.get(i).paper.close();
            dry.get(i).paper = null;
            dry.get(i).stale = true;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        wasZoom = this.to;
        super.removed();
    }

    private boolean over(double mx, double my) {
        return mx >= this.left && mx < this.left + this.w && my >= this.top && my < this.top + this.h;
    }

    private boolean onRose(double mx, double my) {
        return Math.hypot(mx - (this.left + this.w - 30), my - (this.top + this.h - 30)) < 22;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        if (this.onRose(event.x(), event.y())) this.following = true;
        return this.over(event.x(), event.y());
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        this.pan(-dx, -dy);
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        this.to = Mth.clamp(this.to * (float) Math.exp(Mth.clamp(scrollY, -4, 4) * 0.16), WIDE, CLOSE);
        this.overX = mx - (this.left + this.w / 2.0);
        this.overY = my - (this.top + this.h / 2.0);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        double step = 40;
        switch (event.key()) {
            case InputConstants.KEY_LEFT -> this.pan(-step, 0);
            case InputConstants.KEY_RIGHT -> this.pan(step, 0);
            case InputConstants.KEY_UP -> this.pan(0, -step);
            case InputConstants.KEY_DOWN -> this.pan(0, step);
            default -> {
                if (!this.minecraft.options.keyInventory.matches(event)) return super.keyPressed(event);
                this.onClose();
            }
        }
        return true;
    }

    private void pan(double dx, double dy) {
        this.following = false;
        this.x += dx / this.zoom;
        this.z += dy / this.zoom;
    }

    // ================================================================ looking at it

    private double sx(double wx) {
        return this.left + this.w / 2.0 + (wx - this.x) * this.zoom;
    }

    private double sy(double wz) {
        return this.top + this.h / 2.0 + (wz - this.z) * this.zoom;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        super.extractBackground(g, mouseX, mouseY, a);
        int x0 = this.left, y0 = this.top, x1 = x0 + this.w, y1 = y0 + this.h;
        float was = this.zoom;
        this.zoom += (this.to - this.zoom) * Math.min(1F, 0.35F * a);
        if (this.following && this.here()) {
            var p = this.minecraft.player.getPosition(this.minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false));
            double k = Math.min(1, 0.4 * a);
            this.x += (p.x - this.x) * k;
            this.z += (p.z - this.z) * k;
        } else { // whatever's under the pointer stays under the pointer
            this.x += this.overX / was - this.overX / this.zoom;
            this.z += this.overY / was - this.overY / this.zoom;
        }
        g.fill(x0 - 3, y0 - 3, x1 + 3, y1 + 3, EDGE);
        g.enableScissor(x0, y0, x1, y1);
        int px = Mth.floor(this.x * this.zoom), py = Mth.floor(this.z * this.zoom); // the paper moves with what's drawn on it
        for (int i = x0 - Math.floorMod(px, 256); i < x1; i += 256) for (int j = y0 - Math.floorMod(py, 256); j < y1; j += 256) g.blit(RenderPipelines.GUI_TEXTURED, PAPER, i, j, 0, 0, 256, 256, 256, 256);
        this.sheets(g);
        this.trail(g);
        for (int i = 0; i < 9; i++) { // darker towards the edges, from being handled
            int c = 0x0C5A3C1E;
            g.fill(x0, y0, x1, y0 + i, c);
            g.fill(x0, y1 - i, x1, y1, c);
            g.fill(x0, y0, x0 + i, y1, c);
            g.fill(x1 - i, y0, x1, y1, c);
        }
        g.disableScissor();
        g.outline(x0 + 3, y0 + 3, this.w - 6, this.h - 6, 0x603B2F25);
    }

    private void sheets(GuiGraphicsExtractor g) {
        double hw = this.w / 2.0 / this.zoom, hh = this.h / 2.0 / this.zoom;
        long now = Util.getMillis();
        float k = this.zoom * Chart.SHEET / PIXELS;
        Matrix3x2fStack pose = g.pose();
        for (int i = Mth.floor((this.x - hw) / Chart.SHEET); i <= Mth.floor((this.x + hw) / Chart.SHEET); i++) {
            for (int j = Mth.floor((this.z - hh) / Chart.SHEET); j <= Mth.floor((this.z + hh) / Chart.SHEET); j++) {
                long at = Chart.key(i, j);
                Sheet s = sheets.get(at);
                if (s == null || s.points == null) continue;
                s.used = now;
                if (s.pen != null) dry(s);
                if (s.stale && s.pen == null) draw(at, s);
                if (s.paper == null) continue;
                pose.pushMatrix();
                pose.translate((float) this.sx(i * (double) Chart.SHEET), (float) this.sy(j * (double) Chart.SHEET));
                pose.scale(k, k);
                g.blit(s.paper.getTextureView(), s.paper.getSampler(), 0, 0, PIXELS, PIXELS, 0, 1, 0, 1);
                pose.popMatrix();
            }
        }
    }

    /** Where you've flown, in dots. The older it is, the paler. */
    private void trail(GuiGraphicsExtractor g) {
        double gap = 5, over = 0;
        int n = trail.length / 2;
        for (int i = 1; i < n; i++) {
            if (trail[i * 2] == Chart.GAP || trail[i * 2 - 2] == Chart.GAP) continue;
            double ax = this.sx(trail[i * 2 - 2]), ay = this.sy(trail[i * 2 - 1]), bx = this.sx(trail[i * 2]), by = this.sy(trail[i * 2 + 1]), len = Math.hypot(bx - ax, by - ay);
            if (Math.max(ax, bx) < this.left || Math.min(ax, bx) > this.left + this.w || Math.max(ay, by) < this.top || Math.min(ay, by) > this.top + this.h) {
                over = 0;
                continue;
            }
            int alpha = 70 + 130 * i / n;
            for (; over < len; over += gap) {
                int dx = Mth.floor(ax + (bx - ax) * over / len), dy = Mth.floor(ay + (by - ay) * over / len);
                g.fill(dx, dy, dx + 1, dy + 1, alpha << 24 | 0x8E3423);
                if (this.zoom > 0.2F) g.fill(dx + 1, dy, dx + 2, dy + 1, alpha / 2 << 24 | 0x8E3423);
            }
            over -= len;
        }
    }

    private void icon(GuiGraphicsExtractor g, String what, double x, double y, float size, float turn, float alpha) {
        Matrix3x2fStack pose = g.pose();
        pose.pushMatrix();
        pose.translate((float) x, (float) y);
        if (turn != 0) pose.rotate(turn);
        pose.scale(size, size);
        g.blit(RenderPipelines.GUI_TEXTURED, MARKS, -8, -8, 16 * Math.max(0, ICONS.indexOf(what)), 0, 16, 16, 16 * ICONS.size(), 16, Math.round(alpha * 255) << 24 | 0xFFFFFF);
        pose.popMatrix();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        int x0 = this.left, y0 = this.top, x1 = x0 + this.w, y1 = y0 + this.h;
        List<Component> tip = new ArrayList<>();
        g.enableScissor(x0 + 4, y0 + 4, x1 - 4, y1 - 4);
        this.marks(g, mouseX, mouseY, tip);
        List<int[]> written = new ArrayList<>();
        for (Chart.Place p : places) {
            double px = this.sx(p.x()), py = this.sy(p.z()), cx = Mth.clamp(px, x0 + 13, x1 - 13), cy = Mth.clamp(py, y0 + 29, y1 - 13);
            boolean off = px < x0 || px > x1 || py < y0 || py > y1;
            if (!off) {
                cx = px;
                cy = py;
            }
            // the way home is always on it, if only at the edge, and so is the way to anywhere you've been told about
            if (off && !p.kind().equals("haven") && !p.kind().equals("bed") && !(p.heard() && Math.hypot(p.x() - this.x, p.z() - this.z) < 5000)) continue;
            boolean at = Math.hypot(mouseX - cx, mouseY - cy) < 9;
            this.icon(g, p.heard() ? "heard" : p.kind(), cx, cy, at ? 1.15F : off ? 0.85F : 1F, 0, off || p.heard() ? 0.85F : 1F);
            if (p.heard() || off) {
                if (at) tip.add(Component.translatable(p.heard() ? "chart.skyborne.heard." + p.kind() : p.name()));
            } else if (this.zoom > 0.15F || at) {
                Component name = Component.translatable(p.name());
                int wide = this.font.width(name), tx = Mth.floor(px) - wide / 2, ty = Mth.floor(py) + 10;
                if (!at && written.stream().anyMatch(o -> tx < o[0] + o[2] && tx + wide > o[0] && Math.abs(ty - o[1]) < 10)) continue;
                written.add(new int[] {tx, ty, wide});
                g.fill(tx - 2, ty - 1, tx + wide + 2, ty + 9, 0x70EFE4C8);
                g.text(this.font, name, tx, ty, INK, false);
            }
        }
        if (this.here()) {
            var p = this.minecraft.player;
            float pt = this.minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false), yaw = p.getVehicle() instanceof DragonEntity d ? d.getViewYRot(pt) : p.getViewYRot(pt);
            var at = p.getPosition(pt);
            this.icon(g, "you", this.sx(at.x), this.sy(at.z), 1.25F, (yaw + 180) * Mth.DEG_TO_RAD, 1F);
        }
        g.disableScissor();
        g.fill(x0 + 7, y0 + 7, x0 + 13 + this.font.width(this.title), y0 + 19, 0x90EFE4C8);
        g.text(this.font, this.title, x0 + 10, y0 + 9, INK, false);
        g.blit(RenderPipelines.GUI_TEXTURED, ROSE, x1 - 54, y1 - 54, 0, 0, 48, 48, 64, 64, 64, 64, this.onRose(mouseX, mouseY) ? 0xFFFFFFFF : 0xD0FFFFFF);
        if (this.age > 20 && sheets.isEmpty()) {
            int y = y0 + this.h / 2 + 20;
            for (FormattedCharSequence line : this.font.split(Component.translatable("chart.skyborne.empty"), this.w - 80)) {
                g.text(this.font, line, x0 + (this.w - this.font.width(line)) / 2, y, FAINT, false);
                y += 10;
            }
        }
        super.extractRenderState(g, mouseX, mouseY, a);
        if (this.onRose(mouseX, mouseY) && !this.following) tip.add(Component.translatable("chart.skyborne.you"));
        if (!tip.isEmpty() && this.over(mouseX, mouseY)) {
            List<FormattedCharSequence> lines = new ArrayList<>();
            for (Component c : tip) lines.addAll(this.font.split(c, 190));
            this.slip(g, lines, mouseX, mouseY);
        }
    }

    /** A slip of paper with a few words on it. */
    private void slip(GuiGraphicsExtractor g, List<FormattedCharSequence> lines, int mouseX, int mouseY) {
        int wide = 0, tall = lines.size() * 10 + 7;
        for (FormattedCharSequence l : lines) wide = Math.max(wide, this.font.width(l));
        int x = Math.min(mouseX + 10, this.left + this.w - wide - 14), y = Mth.clamp(mouseY - tall / 2, this.top + 4, this.top + this.h - tall - 4);
        if (x < mouseX + 4) x = Math.max(this.left + 4, mouseX - wide - 20);
        g.nextStratum();
        g.fill(x + 2, y + 2, x + wide + 12, y + tall + 2, 0x38000000);
        g.fill(x, y, x + wide + 10, y + tall, 0xFFF4EAD0);
        g.outline(x, y, wide + 10, tall, 0xFF9C8260);
        for (int i = 0; i < lines.size(); i++) g.text(this.font, lines.get(i), x + 5, y + 5 + i * 10, INK, false);
    }

    /** What happened where. Things that happened close together share a mark. */
    private void marks(GuiGraphicsExtractor g, int mouseX, int mouseY, List<Component> tip) {
        List<double[]> put = new ArrayList<>();
        for (int i = marks.size() - 1; i >= 0; i--) {
            Chart.Mark m = marks.get(i);
            double x = this.sx(m.x()), y = this.sy(m.z());
            if (!this.over(x, y)) continue;
            double[] with = null;
            for (double[] o : put) if (Math.hypot(o[0] - x, o[1] - y) < 11) with = o;
            if (with == null) {
                put.add(with = new double[] {x, y});
                boolean at = Math.hypot(mouseX - x, mouseY - y) < 7;
                this.icon(g, "mark", x, y, at ? 0.95F : 0.75F, (float) ((m.x() * 31 + m.z()) % 9 - 4) * 0.09F, at ? 1F : 0.8F);
            }
            if (Math.hypot(mouseX - with[0], mouseY - with[1]) >= 7 || tip.size() > 5) continue;
            tip.add(tip.size() == 5 ? Component.translatable("chart.skyborne.more") : Component.translatable("chart.skyborne.mark", m.what().day() + 1, m.who(), m.what().text()));
        }
    }
}

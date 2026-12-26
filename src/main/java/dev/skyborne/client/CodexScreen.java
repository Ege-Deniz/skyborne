package dev.skyborne.client;

import java.util.EnumMap;
import java.util.Map;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.DragonSkill;
import dev.skyborne.entity.DragonSpecies;
import dev.skyborne.item.DragonCodexItem;
import dev.skyborne.registry.ModEntities;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.ItemStack;

/**
 * The Dragon Codex: one page per species. Pages for species you have met show the dragon turning slowly, what it
 * breathes, where it lives, its skill and how it flies. The rest are blank silhouettes with a hint where to look.
 */
public class CodexScreen extends Screen {
    private static final int W = 340, H = 256;
    private static final int PAPER = 0xF0E9DFC8, INK = 0xFF3B2F25, FAINT = 0xFF8C7B66, EDGE = 0xFF6B4F35;

    private final ItemStack codex;
    private DragonSpecies page = DragonSpecies.NIGHTGLIDE;
    private final Map<DragonSpecies, DragonEntity> models = new EnumMap<>(DragonSpecies.class);
    private int left, top;
    private boolean warned;

    public CodexScreen(ItemStack codex) {
        super(Component.translatable("item.skyborne.dragon_codex"));
        this.codex = codex;
        for (DragonSpecies sp : DragonSpecies.values()) {
            if (DragonCodexItem.hasSeen(codex, sp)) {
                this.page = sp;
                break;
            }
        }
    }

    /** A line in the list down the side, in ink like the rest. */
    private final class Entry extends AbstractButton {
        private final DragonSpecies sp;
        private final boolean seen;
        private float in;

        Entry(int x, int y, DragonSpecies sp, boolean seen) {
            super(x, y, 84, 20, seen ? sp.displayName() : Component.literal("? ? ?"));
            this.sp = sp;
            this.seen = seen;
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
            boolean open = CodexScreen.this.page == this.sp;
            this.in += ((open ? 1 : this.isHoveredOrFocused() ? 0.6F : 0) - this.in) * Math.min(1F, 0.35F * a + 0.1F);
            int x = this.getX(), y = this.getY(), col = this.seen ? this.sp.color & 0xFFFFFF : 0x8C7B66, off = Math.round(this.in * 4);
            g.fill(x, y + 1, x + Math.round(this.getWidth() * this.in), y + 19, 0x38000000 | col);
            g.fill(x, y + 1, x + 2 + off / 2, y + 19, (this.seen ? 0xFF000000 : 0x60000000) | col);
            g.fill(x + 6, y + 19, x + this.getWidth(), y + 20, 0x283B2F25);
            g.text(CodexScreen.this.font, this.getMessage(), x + 8 + off, y + 6, this.seen || open ? INK : FAINT, false);
        }

        @Override
        public void playDownSound(SoundManager sounds) {
            sounds.play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1.2F, 0.7F));
        }

        @Override
        public void onPress(InputWithModifiers input) {
            CodexScreen.this.page = this.sp;
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            this.defaultButtonNarrationText(output);
        }
    }

    /** Where it was left open: at the dragons, or at the map. */
    public static Screen open(ItemStack codex) {
        return ChartScreen.last ? new ChartScreen(codex) : new CodexScreen(codex);
    }

    @Override
    protected void init() {
        this.left = (this.width - W) / 2;
        this.top = (this.height - H) / 2;
        Ribbon map = new Ribbon(0, this.top - 3, Component.translatable("chart.skyborne.open"), () -> this.minecraft.gui.setScreen(new ChartScreen(this.codex)));
        map.setX(this.left + W - 48 - map.getWidth());
        this.addRenderableWidget(map);
        int y = this.top + 30;
        for (DragonSpecies sp : DragonSpecies.values()) {
            this.addRenderableWidget(new Entry(this.left + 8, y, sp, DragonCodexItem.hasSeen(this.codex, sp)));
            y += 23;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        super.extractBackground(g, mouseX, mouseY, a);
        int x0 = this.left, y0 = this.top;
        g.fill(x0 - 3, y0 - 3, x0 + W + 3, y0 + H + 3, EDGE);
        g.fill(x0, y0, x0 + W, y0 + H, PAPER);
        g.fill(x0 + 98, y0 + 8, x0 + 99, y0 + H - 8, 0x40000000); // the spine
        int col = 0xFF000000 | this.page.color;
        g.fill(x0 + 104, y0 + 26, x0 + 104 + 104, y0 + 26 + 104, 0x22000000);
        g.outline(x0 + 104, y0 + 26, 104, 104, (col & 0x00FFFFFF) | 0x90000000);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        super.extractRenderState(g, mouseX, mouseY, a);
        int x0 = this.left, y0 = this.top;
        int seenCount = Integer.bitCount(DragonCodexItem.seen(this.codex));
        g.text(this.font, this.title, x0 + 10, y0 + 10, INK, false);
        String count = seenCount + " / " + DragonSpecies.values().length;
        g.text(this.font, count, x0 + W - 10 - this.font.width(count), y0 + 10, FAINT, false);

        DragonSpecies sp = this.page;
        boolean seen = DragonCodexItem.hasSeen(this.codex, sp);
        int px = x0 + 104, py = y0 + 26;
        int tx = x0 + 214, tw = W - 214 - 10;

        if (!seen) {
            g.centeredText(this.font, "?", px + 52, py + 48, FAINT);
            g.text(this.font, Component.literal("? ? ?"), tx, py, INK, false);
            g.textWithWordWrap(this.font, Component.translatable("codex.skyborne.unknown"), tx, py + 14, tw, FAINT, false);
            g.textWithWordWrap(this.font, Component.translatable("codex.skyborne." + sp.id + ".hint"), px, py + 112, W - 114, INK, false);
            return;
        }

        // the dragon itself, turning slowly
        DragonEntity model = this.model(sp);
        if (model != null) {
            float t = (Util.getMillis() % 12000L) / 12000.0F;
            float spin = Mth.sin(t * Mth.TWO_PI) * 6.0F;
            try {
                InventoryScreen.renderEntityInInventoryFollowsAngle(g, px + 2, py + 2, px + 102, py + 102, 26, 0.0F, spin, -0.35F, model);
            } catch (RuntimeException e) {
                // a preview is nice to have, never worth a crash
                if (!this.warned) dev.skyborne.Skyborne.LOGGER.warn("Codex preview failed", e);
                this.warned = true;
            }
        }

        int col = 0xFF000000 | sp.color;
        g.text(this.font, sp.displayName(), tx, py, darker(col), false);
        int y = py + 13;
        y = line(g, "codex.skyborne.breath", Component.translatable("breath.skyborne." + sp.breath.name().toLowerCase(java.util.Locale.ROOT)), tx, y, tw);
        y = line(g, "codex.skyborne.home", Component.translatable("codex.skyborne." + sp.id + ".home"), tx, y, tw);
        y = line(g, "codex.skyborne.skill", DragonSkill.of(sp).displayName(), tx, y, tw);
        y += 3;
        y = bar(g, "codex.skyborne.speed", sp.speed / 1.2F, tx, y, tw, col);
        y = bar(g, "codex.skyborne.agility", sp.agility / 1.25F, tx, y, tw, col);
        y = bar(g, "codex.skyborne.health", sp.health / 64.0F, tx, y, tw, col);
        y = bar(g, "codex.skyborne.shots", sp.shots / 8.0F, tx, y, tw, col);

        int ly = Math.max(py + 110, y + 4);
        ly = g.textWithWordWrap(this.font, Component.translatable("codex.skyborne." + sp.id + ".lore"), px, ly, W - 114, INK, false) + 2;
        ly = g.textWithWordWrap(this.font, Component.translatable("skill.skyborne." + DragonSkill.of(sp).id + ".desc"), px, ly + 2, W - 114, FAINT, false) + 4;
        g.textWithWordWrap(this.font, Component.translatable("codex.skyborne.at_home").append(" ").append(Component.translatable("codex.skyborne." + sp.id + ".work")), px, ly, W - 114, INK, false);
    }

    private int line(GuiGraphicsExtractor g, String key, Component value, int x, int y, int w) {
        g.text(this.font, Component.translatable(key), x, y, FAINT, false);
        return g.textWithWordWrap(this.font, value, x, y + 9, w, INK, false) + 3;
    }

    private int bar(GuiGraphicsExtractor g, String key, float fill, int x, int y, int w, int col) {
        g.text(this.font, Component.translatable(key), x, y, FAINT, false);
        int bx = x + 44, bw = w - 44;
        g.fill(bx, y + 2, bx + bw, y + 6, 0x30000000);
        g.fill(bx, y + 2, bx + Math.round(bw * Mth.clamp(fill, 0, 1)), y + 6, col);
        return y + 11;
    }

    private static int darker(int argb) {
        int r = (argb >> 16 & 255) * 3 / 5, gg = (argb >> 8 & 255) * 3 / 5, b = (argb & 255) * 3 / 5;
        return 0xFF000000 | r << 16 | gg << 8 | b;
    }

    private DragonEntity model(DragonSpecies sp) {
        if (this.minecraft == null || this.minecraft.level == null) return null;
        return this.models.computeIfAbsent(sp, s -> {
            DragonEntity d = ModEntities.DRAGON.get().create(this.minecraft.level, EntitySpawnReason.LOAD);
            if (d != null) {
                d.setId(-4200 - s.ordinal()); // never added to the world, but the renderer wants an id
                d.setSpecies(s);
                d.setGenes(0); // the classic coat
            }
            return d;
        });
    }
}

package dev.skyborne.client;

import java.util.List;

import org.jspecify.annotations.Nullable;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.Coat;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.DragonSpecies;
import dev.skyborne.entity.Memory;
import dev.skyborne.network.StoryPayload;
import dev.skyborne.registry.ModEntities;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntitySpawnReason;

/**
 * One dragon's page in your codex. On the left, who it is: its coat, its temper, how it feels about you, its parents. On
 * the right, everything the two of you have been through, in its own order. No numbers, only days.
 */
public class StoryScreen extends Screen {
    private static final int W = 356, H = 236, SPLIT = 138;
    private static final int PAPER = 0xF0E9DFC8, INK = 0xFF3B2F25, FAINT = 0xFF8C7B66, EDGE = 0xFF6B4F35;

    private final StoryPayload story;
    private final DragonEntity dragon;
    private @Nullable DragonEntity portrait;
    private int left, top;
    private float scroll, scrollTarget;
    private int contentHeight;
    private boolean placed, warned, sent;

    public StoryScreen(StoryPayload story, DragonEntity dragon) {
        super(dragon.getDisplayName());
        this.story = story;
        this.dragon = dragon;
    }

    @Override
    protected void init() {
        this.left = (this.width - W) / 2;
        this.top = (this.height - H) / 2;
        if (this.portrait == null && this.minecraft != null && this.minecraft.level != null) {
            // a copy to pose for the picture, so the real one can keep doing whatever it's doing
            DragonEntity d = ModEntities.DRAGON.get().create(this.minecraft.level, EntitySpawnReason.LOAD);
            if (d != null) {
                d.setId(-4300);
                d.setSpecies(this.dragon.getSpecies());
                d.setGenes(this.dragon.getGenes());
                d.setStarlit(this.dragon.isStarlit());
                d.setDragonSaddled(this.dragon.hasDragonSaddle());
                d.setCloth(this.dragon.getCloth());
                d.setBags(this.dragon.hasBags());
                d.setGarland(this.dragon.hasGarland());
                if (this.dragon.isBaby()) {
                    d.setGrowth(this.dragon.getGrowth());
                    d.setAge(AgeableMob.BABY_START_AGE);
                }
                this.portrait = d;
            }
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        this.scrollTarget = Mth.clamp(this.scrollTarget - (float) scrollY * 24, 0, this.maxScroll());
        return true;
    }

    /** The picture is also how you show it to somebody: click it, and there's an address on your clipboard. */
    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 0 && this.overPicture(event.x(), event.y())) {
            SendDragon.copy(this.minecraft, this.dragon, this.story.memories());
            this.sent = true;
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    private boolean overPicture(double x, double y) {
        return x >= this.left + 10 && x < this.left + 128 && y >= this.top + 10 && y < this.top + 110;
    }

    private int maxScroll() {
        return Math.max(0, this.contentHeight - (H - 44));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        super.extractBackground(g, mouseX, mouseY, a);
        int x0 = this.left, y0 = this.top;
        g.fill(x0 - 3, y0 - 3, x0 + W + 3, y0 + H + 3, EDGE);
        g.fill(x0, y0, x0 + W, y0 + H, PAPER);
        g.fill(x0 + SPLIT, y0 + 8, x0 + SPLIT + 1, y0 + H - 8, 0x40000000);
        g.fill(x0 + 10, y0 + 10, x0 + 128, y0 + 110, 0x22000000);
        g.outline(x0 + 10, y0 + 10, 118, 100, (this.dragon.getSpecies().color & 0xFFFFFF) | 0x90000000);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        super.extractRenderState(g, mouseX, mouseY, a);
        this.scroll += (this.scrollTarget - this.scroll) * Math.min(1.0F, 0.35F * a);
        this.portrait(g);
        Component show = Component.translatable(this.sent ? "story.skyborne.page.shown" : "story.skyborne.page.show");
        g.text(this.font, show, this.left + 69 - this.font.width(show) / 2, this.top + 99, this.sent || this.overPicture(mouseX, mouseY) ? INK : FAINT, false);
        this.aboutIt(g);
        this.memories(g);
    }

    private void portrait(GuiGraphicsExtractor g) {
        if (this.portrait == null) return;
        int x = this.left + 10, y = this.top + 10;
        float spin = Mth.sin((Util.getMillis() % 14000L) / 14000.0F * Mth.TWO_PI) * 6.0F;
        try {
            // a hatchling is drawn small already: hold it closer, but leave it looking like the small one it is
            int size = Math.round(this.portrait.isBaby() ? 27 * Mth.lerp(this.portrait.getGrowth(), 0.6F, 0.9F) / this.portrait.getAgeScale() : 27);
            InventoryScreen.renderEntityInInventoryFollowsAngle(g, x + 2, y + 2, x + 116, y + 98, size, 0.0F, spin, -0.35F, this.portrait);
        } catch (RuntimeException e) {
            if (!this.warned) Skyborne.LOGGER.warn("Dragon portrait failed", e);
            this.warned = true;
        }
    }

    private void aboutIt(GuiGraphicsExtractor g) {
        int x = this.left + 10, w = SPLIT - 18, y = this.top + 116;
        DragonSpecies sp = this.dragon.getSpecies();
        int genes = this.dragon.getGenes(), coat = Coat.visible(genes), hidden = Coat.hidden(genes);
        g.text(this.font, this.dragon.getDisplayName(), x, y, INK, false);
        y += 11;
        y = this.para(g, Component.translatable("story.skyborne.page.coat", Coat.name(sp, coat), sp.displayName()), x, y, w, FAINT) + 3;
        Component marks = Coat.markingsName(genes);
        if (marks != null) y = this.para(g, marks, x, y - 2, w, FAINT) + 3;
        y = this.para(g, Component.translatable("story.skyborne.page.temper." + this.dragon.getPersonality().id), x, y, w, INK) + 1;
        y = this.para(g, this.dragon.isBaby() ? Component.translatable("story.skyborne.page.age." + (int) Math.min(3, this.dragon.getGrowth() * 4))
                : Component.translatable("story.skyborne.page.feeling." + this.dragon.feeling()), x, y, w, INK) + 1;
        if (!this.story.favorite().isEmpty()) {
            y = this.para(g, Component.translatable("story.skyborne.page.loves", Component.translatable(this.story.favorite())), x, y, w, INK) + 1;
        }
        y += 2;
        if (!this.story.mother().isEmpty() && !this.story.father().isEmpty()) {
            y = this.para(g, Component.translatable("story.skyborne.page.parents", this.story.mother(), this.story.father()), x, y, w, FAINT) + 1;
        }
        if (hidden != coat) {
            this.para(g, Component.translatable("story.skyborne.page.hidden", Coat.name(sp, hidden)), x, y, w, FAINT);
        }
    }

    private int para(GuiGraphicsExtractor g, Component text, int x, int y, int w, int color) {
        g.textWithWordWrap(this.font, text, x, y, w, color, false);
        return y + this.font.wordWrapHeight(text, w);
    }

    private void memories(GuiGraphicsExtractor g) {
        int x = this.left + SPLIT + 12, w = W - SPLIT - 24;
        int y0 = this.top + 26, y1 = this.top + H - 12;
        g.text(this.font, Component.translatable("story.skyborne.page.title"), x, this.top + 11, INK, false);
        List<Memory> all = this.story.memories();
        if (all.isEmpty()) {
            this.para(g, Component.translatable("story.skyborne.page.empty"), x, y0 + 4, w, FAINT);
            return;
        }
        g.enableScissor(x - 2, y0, x + w + 4, y1);
        int y = y0 - Math.round(this.scroll), start = y, day = Integer.MIN_VALUE;
        for (Memory m : all) {
            if (m.day() != day) {
                if (day != Integer.MIN_VALUE) y += 4;
                day = m.day();
                g.text(this.font, Component.translatable("story.skyborne.page.day", day + 1), x, y, FAINT, false);
                y += 11;
            }
            y = this.para(g, m.text(), x + 4, y, w - 4, INK) + 3;
        }
        g.disableScissor();
        this.contentHeight = y - start;
        if (!this.placed) { // open on the latest page
            this.placed = true;
            this.scroll = this.scrollTarget = this.maxScroll();
        }
        int max = this.maxScroll();
        if (max > 0) {
            int track = y1 - y0, knob = Math.max(12, track * track / this.contentHeight);
            int ky = y0 + Math.round((track - knob) * this.scroll / max);
            g.fill(this.left + W - 6, ky, this.left + W - 4, ky + knob, 0x608C7B66);
        }
    }
}

package dev.skyborne.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

/** A bookmark, hanging over the top of the page. It turns to another part of the book. */
public class Ribbon extends AbstractButton {
    private final Runnable turn;
    private float out;

    public Ribbon(int x, int y, Component text, Runnable turn) {
        super(x, y, Minecraft.getInstance().font.width(text) + 12, 22, text);
        this.turn = turn;
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        this.out += ((this.isHoveredOrFocused() ? 1 : 0) - this.out) * Math.min(1F, 0.4F * a + 0.1F);
        Font font = Minecraft.getInstance().font;
        int x = this.getX(), y = this.getY(), w = this.getWidth(), h = 17 + Math.round(3 * this.out), red = this.isHoveredOrFocused() ? 0xFFB0452F : 0xFF9A3A28;
        g.fill(x + 1, y, x + w + 1, y + h, 0x30000000);
        g.fill(x, y, x + w, y + h, red);
        for (int i = 0; i < w; i++) { // cut to a swallow's tail
            int t = Math.min(i, w - 1 - i) * 5 / Math.max(1, w / 2);
            g.fill(x + i, y + h, x + i + 1, y + h + 5 - t, red);
        }
        g.fill(x + 2, y, x + 3, y + h, 0x40FFE0B0);
        g.fill(x + w - 3, y, x + w - 2, y + h, 0x40FFE0B0);
        g.text(font, this.getMessage(), x + 6, y + h - 12, 0xFFF6E8CC, false);
    }

    @Override
    public void playDownSound(SoundManager sounds) {
        sounds.play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1.0F, 1.0F));
    }

    @Override
    public void onPress(InputWithModifiers input) {
        this.turn.run();
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        this.defaultButtonNarrationText(output);
    }
}

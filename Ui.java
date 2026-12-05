package de.payfx;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

/** Draws menu text with the smooth "modern" font (Instrument Sans) instead of the pixel font. */
final class Ui {
    private Ui() {}

    private static final Style MODERN = Style.EMPTY.withFont(
            new FontDescription.Resource(Identifier.fromNamespaceAndPath("payfx", "modern")));

    private static Component c(String s) {
        return Cfg.modernFont ? Component.literal(s).withStyle(MODERN) : Component.literal(s);
    }

    static void text(GuiGraphics g, Font font, String s, int x, int y, int color) {
        g.drawString(font, c(s), x, y, color);
    }

    private static Component hc(String s) {
        return Cfg.hudFont ? Component.literal(s).withStyle(MODERN) : Component.literal(s);
    }

    /** Text on the game screen (HUD, own texts): modern or Minecraft font, depending on the setting. */
    static void htext(GuiGraphics g, Font font, String s, int x, int y, int color) {
        g.drawString(font, hc(s), x, y, color);
    }

    static int hw(Font font, String s) {
        return font.width(hc(s));
    }

    static int w(Font font, String s) {
        return font.width(c(s));
    }
}

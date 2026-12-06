package de.payfx;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

/**
 * Draws text with the smooth "modern" font (Instrument Sans) instead of the pixel font.
 * If the font did not load (it would show as empty boxes), it switches itself back to the Minecraft font.
 */
final class Ui {
    private Ui() {}

    private static final Style MODERN = Style.EMPTY.withFont(
            new FontDescription.Resource(Identifier.fromNamespaceAndPath("payfx", "modern")));

    /** 0 = not checked yet, 1 = modern font works, 2 = font missing -> use the Minecraft font. */
    private static int state = 0;

    private static boolean usable(Font font) {
        if (state == 0) {
            try {
                int a = font.width(Component.literal("iiiiiiii").withStyle(MODERN));
                int b = font.width(Component.literal("WWWWWWWW").withStyle(MODERN));
                // missing glyphs are all the same box: then every letter has the same width
                state = a != b ? 1 : 2;
            } catch (Throwable t) {
                state = 2;
            }
        }
        return state == 1;
    }

    /** True when the smooth font is really in use (for the status line). */
    static boolean modernWorks() {
        return state == 1;
    }

    private static Component c(Font font, String s, boolean modern) {
        return modern && usable(font) ? Component.literal(s).withStyle(MODERN) : Component.literal(s);
    }

    /** Menu text. */
    static void text(GuiGraphics g, Font font, String s, int x, int y, int color) {
        g.drawString(font, c(font, s, Cfg.modernFont), x, y, color);
    }

    static int w(Font font, String s) {
        return font.width(c(font, s, Cfg.modernFont));
    }

    /** Text on the game screen (HUD, own texts). */
    static void htext(GuiGraphics g, Font font, String s, int x, int y, int color) {
        g.drawString(font, c(font, s, Cfg.hudFont), x, y, color);
    }

    static int hw(Font font, String s) {
        return font.width(c(font, s, Cfg.hudFont));
    }
}

package de.payfx;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Overview of all colours or all effects for a text: click one to use it. */
public class PickerScreen extends Screen {
    private final Screen parent;
    private final TextHud.T t;
    private final boolean colors;
    private double scroll;

    PickerScreen(Screen parent, TextHud.T t, boolean colors) {
        super(Component.literal(colors ? "Colors" : "Effects"));
        this.parent = parent;
        this.t = t;
        this.colors = colors;
    }

    @Override
    public boolean isPauseScreen() { return false; }

    private int count() { return colors ? TextHud.PALETTE.length : TextHud.EFFECTS.length; }
    private int cw() { return colors ? 24 : 128; }
    private int ch() { return colors ? 24 : 18; }
    private int gap() { return 4; }
    private int cols() { return Math.max(1, (width - 40) / (cw() + gap())); }
    private int rows() { return (count() + cols() - 1) / cols(); }
    private int x0() { return (width - (cols() * (cw() + gap()) - gap())) / 2; }
    private int top() { return 30; }
    private int bottom() { return height - 24; }
    private double maxScroll() { return Math.max(0, rows() * (ch() + gap()) - (bottom() - top())); }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        try {
            renderInner(g, mx, my);
        } catch (RuntimeException e) {
            Safe.screenFailed(e);
        }
    }

    private void renderInner(GuiGraphics g, int mx, int my) {
        g.fillGradient(0, 0, width, height, 0xE0050510, 0xF0140A28);
        scroll = Math.max(-maxScroll(), Math.min(0, scroll));
        String title = colors ? "ALL COLORS  (" + count() + ")" : "ALL EFFECTS  (" + count() + ")";
        Ui.text(g, font, title, (width - Ui.w(font, title)) / 2, 10, 0xFFD2B0FF);
        int cur = colors ? -1 : t.effect;
        for (int i = 0; i < count(); i++) {
            if (colors && TextHud.PALETTE[i] == t.color) cur = i;
        }
        int cols = cols();
        for (int i = 0; i < count(); i++) {
            int x = x0() + (i % cols) * (cw() + gap());
            int y = top() + (int) scroll + (i / cols) * (ch() + gap());
            if (y < top() || y + ch() > bottom()) continue;
            boolean hov = mx >= x && mx < x + cw() && my >= y && my < y + ch() && my >= top() && my < bottom();
            if (i == cur) g.fill(x - 2, y - 2, x + cw() + 2, y + ch() + 2, 0xFFFFFFFF);
            else if (hov) g.fill(x - 1, y - 1, x + cw() + 1, y + ch() + 1, 0xFFB06CFF);
            if (colors) {
                g.fill(x, y, x + cw(), y + ch(), TextHud.PALETTE[i]);
            } else {
                g.fill(x, y, x + cw(), y + ch(), 0xFF14141E);
                TextHud.draw(g, font, TextHud.EFFECTS[i], x + 4, y + 5, t.color, i);
            }
        }
        double max = maxScroll();
        if (max > 0) {
            int viewH = bottom() - top();
            int barH = Math.max(20, (int) (viewH * (double) viewH / (viewH + max)));
            int barY = top() + (int) ((-scroll / max) * (viewH - barH));
            g.fill(width - 8, top(), width - 5, bottom(), 0x40FFFFFF);
            g.fill(width - 8, barY, width - 5, barY + barH, 0xFFB06CFF);
        }
        String hint = "Click to choose   |   mouse wheel: scroll   |   ESC: back";
        Ui.text(g, font, hint, (width - Ui.w(font, hint)) / 2, height - 14, 0xFF7A7A90);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        if (my >= top() && my < bottom()) {
            int col = (int) Math.floor((mx - x0()) / (cw() + gap()));
            double inX = (mx - x0()) - col * (cw() + gap());
            int row = (int) Math.floor((my - top() - scroll) / (ch() + gap()));
            double inY = (my - top() - scroll) - row * (ch() + gap());
            int i = row * cols() + col;
            if (col >= 0 && col < cols() && row >= 0 && inX < cw() && inY < ch() && i >= 0 && i < count()) {
                if (colors) t.color = TextHud.PALETTE[i];
                else t.effect = i;
                TextHud.save();
                Minecraft.getInstance().setScreen(parent);
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll += scrollY * 24.0;
        scroll = Math.max(-maxScroll(), Math.min(0, scroll));
        return true;
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }
}

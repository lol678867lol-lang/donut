package de.payfx;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** Move the built-in PayFX screen elements: click to pick up, move the mouse, click to drop. Arrow keys nudge. */
public class HudLayoutScreen extends Screen {
    private static final int[] BW = {170, 150, 190, 120};
    private static final int[] BH = {24, 50, 60, 24};
    private int grabbed = -1, selected = -1, dx, dy, resetX, resetY;

    public HudLayoutScreen() {
        super(Component.literal("PayFX layout"));
    }

    @Override
    public boolean isPauseScreen() { return false; }

    private int defX(int id) {
        return switch (id) {
            case HudPos.PROFIT -> 6;
            case HudPos.LIST -> Cfg.payListSide.equals("right") ? width - BW[1] - 6 : 6;
            case HudPos.AUCTION -> width - BW[2] - 6;
            default -> (width - BW[3]) / 2;
        };
    }

    private int defY(int id) {
        return switch (id) {
            case HudPos.PROFIT -> 6;
            case HudPos.LIST -> Cfg.payListSide.equals("right") ? 70 : (Cfg.profitHud ? 32 : 6);
            case HudPos.AUCTION -> 6;
            default -> 26;
        };
    }

    private int bx(int id) { return HudPos.custom(id) ? (int) (Cfg.posX[id] * width) : defX(id); }
    private int by(int id) { return HudPos.custom(id) ? (int) (Cfg.posY[id] * height) : defY(id); }

    private void set(int id, int x, int y) {
        Cfg.posX[id] = Math.max(0, Math.min(0.95, x / (double) width));
        Cfg.posY[id] = Math.max(0, Math.min(Math.max(0.05, (height - 50 - BH[id]) / (double) height), y / (double) height));
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        try {
            renderInner(g, mx, my, delta);
        } catch (RuntimeException e) {
            Safe.screenFailed(e);
        }
    }

    private void renderInner(GuiGraphics g, int mx, int my, float delta) {
        g.fill(0, 0, width, height, 0x70000010);
        for (int i = 1; i < 10; i++) {
            g.fill(width * i / 10, 0, width * i / 10 + 1, height, 0x14FFFFFF);
            g.fill(0, height * i / 10, width, height * i / 10 + 1, 0x14FFFFFF);
        }
        if (grabbed >= 0) set(grabbed, mx - dx, my - dy);
        else {
            // rescue: bring elements that ended up under the bottom bar back up
            for (int i = 0; i < 4; i++) if (HudPos.custom(i)) set(i, bx(i), by(i));
        }
        for (int id = 0; id < 4; id++) {
            int x = bx(id), y = by(id);
            boolean sel = id == selected;
            boolean hov = mx >= x && mx < x + BW[id] && my >= y && my < y + BH[id];
            g.fill(x - 1, y - 1, x + BW[id] + 1, y + BH[id] + 1, sel ? (grabbed == id ? 0xFFFFD166 : 0xFFB06CFF) : 0xFF5A5A7A);
            g.fill(x, y, x + BW[id], y + BH[id], hov || sel ? 0xE02A1A4A : 0xE0141420);
            g.drawString(font, HudPos.NAMES[id], x + 5, y + 5, 0xFFFFFFFF);
            g.drawString(font, HudPos.custom(id) ? "custom position" : "default position", x + 5, y + 16, 0xFF7A7A90);
        }
        g.fill(0, height - 40, width, height, 0xF00A0A14);
        String t = grabbed >= 0 ? "Move the mouse, then click to drop it here"
                : "Click an element to pick it up   |   arrow keys nudge   |   ESC: done";
        g.drawString(font, t, (width - font.width(t)) / 2, height - 36, grabbed >= 0 ? 0xFFFFD166 : 0xFF9A9AB0);
        resetX = width / 2 - 60;
        resetY = height - 22;
        boolean hov = mx >= resetX && mx < resetX + 120 && my >= resetY && my < resetY + 16;
        g.fill(resetX, resetY, resetX + 120, resetY + 16, hov ? 0xFF5A1E1E : 0xFF3A1414);
        String b = "Reset all positions";
        g.drawString(font, b, resetX + (120 - font.width(b)) / 2, resetY + 4, 0xFFFF9A9A);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() != 0) return super.mouseClicked(event, doubleClick);
        double mx = event.x(), my = event.y();
        if (grabbed >= 0) {
            grabbed = -1;
            Cfg.save();
            return true;
        }
        if (mx >= resetX && mx < resetX + 120 && my >= resetY && my < resetY + 16) {
            for (int i = 0; i < 4; i++) {
                Cfg.posX[i] = -1;
                Cfg.posY[i] = -1;
            }
            Cfg.save();
            return true;
        }
        for (int id = 3; id >= 0; id--) {
            int x = bx(id), y = by(id);
            if (mx >= x && mx < x + BW[id] && my >= y && my < y + BH[id]) {
                selected = grabbed = id;
                dx = (int) mx - x;
                dy = (int) my - y;
                if (!HudPos.custom(id)) set(id, x, y);
                return true;
            }
        }
        selected = -1;
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (selected >= 0) {
            int ddx = 0, ddy = 0;
            switch (event.key()) {
                case GLFW.GLFW_KEY_LEFT -> ddx = -1;
                case GLFW.GLFW_KEY_RIGHT -> ddx = 1;
                case GLFW.GLFW_KEY_UP -> ddy = -1;
                case GLFW.GLFW_KEY_DOWN -> ddy = 1;
                default -> {
                }
            }
            if (ddx != 0 || ddy != 0) {
                set(selected, bx(selected) + ddx, by(selected) + ddy);
                Cfg.save();
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        Cfg.save();
        super.onClose();
    }
}

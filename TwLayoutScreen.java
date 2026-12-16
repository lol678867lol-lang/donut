package de.payfx;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** Click the stats block or the chat to pick it up, move the mouse, click again to drop it. Arrow keys nudge. */
public class TwLayoutScreen extends Screen {
    private int grabbed = -1;   // 0 = stats, 1 = chat
    private int selected = -1;
    private int dx, dy;

    public TwLayoutScreen() {
        super(Component.literal("TwitchHUD layout"));
    }

    @Override
    public boolean isPauseScreen() { return false; }

    /** Lowest allowed position, so elements never end up under the bottom bar (where they could not be picked up). */
    private double maxY() { return Math.max(0.1, (height - 60) / (double) height); }

    private int sx() { return (int) (TwCfg.statsX * width); }
    private int sy() { return (int) (TwCfg.statsY * height); }
    private int cx() { return (int) (TwCfg.chatX * width); }
    private int cy() { return (int) (TwCfg.chatY * height); }

    private int statsH() { return TwitchHud.statsLines(true); }

    private boolean overStats(double mx, double my) {
        float sc = TwitchHud.scale();
        return mx >= sx() - 2 && mx < sx() + (int) (110 * sc) && my >= sy() - 2 && my < sy() + (int) (statsH() * 10 * sc) + 2;
    }

    private int wx(int i) { return (int) (Widgets.x[i] * width); }
    private int wy(int i) { return (int) (Widgets.y[i] * height); }

    private boolean overWidget(int i, double mx, double my) {
        if (!Widgets.visible(i, true)) return false;
        float sc = TwitchHud.scale();
        int w = (int) (Widgets.width(font, i, true) * sc);
        return mx >= wx(i) - 2 && mx < wx(i) + w && my >= wy(i) - 2 && my < wy(i) + (int) (Widgets.H * sc);
    }

    private boolean overChat(double mx, double my) {
        int w = TwitchHud.chatWidth(Minecraft.getInstance());
        float sc = TwitchHud.scale();
        return mx >= cx() - 2 && mx < cx() + (int) (w * sc) && my >= cy() - 2 && my < cy() + (int) (TwCfg.chatLines * 10 * sc) + 2;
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
        if (grabbed < 0) {
            TwCfg.statsY = Math.min(TwCfg.statsY, maxY());
            TwCfg.chatY = Math.min(TwCfg.chatY, maxY());
        }
        if (grabbed >= 0) {
            double fx = Math.max(0, Math.min(0.9, (mx - dx) / (double) width));
            double fy = Math.max(0, Math.min(maxY(), (my - dy) / (double) height));
            if (grabbed >= 10) {
                Widgets.x[grabbed - 10] = fx;
                Widgets.y[grabbed - 10] = fy;
            } else if (grabbed == 0) {
                TwCfg.statsX = fx;
                TwCfg.statsY = fy;
            } else {
                TwCfg.chatX = fx;
                TwCfg.chatY = fy;
            }
        }
        Minecraft mc = Minecraft.getInstance();
        if (selected == 0 || grabbed == 0) g.fill(sx() - 4, sy() - 4, sx() + (int) (112 * TwitchHud.scale()), sy() + (int) (statsH() * 10 * TwitchHud.scale()) + 4, grabbed == 0 ? 0x80FFD166 : 0x609146FF);
        TwitchHud.drawStatsScaled(g, mc, sx(), sy(), true);
        int cw = TwitchHud.chatWidth(mc);
        if (selected == 1 || grabbed == 1) g.fill(cx() - 4, cy() - 4, cx() + (int) (cw * TwitchHud.scale()) + 2, cy() + (int) (34 * TwitchHud.scale()), grabbed == 1 ? 0x80FFD166 : 0x609146FF);
        TwitchHud.drawChatScaled(g, mc, cx(), cy(), true);

        float wsc = TwitchHud.scale();
        for (int i = 0; i < Widgets.N; i++) {
            if (!Widgets.visible(i, true)) continue;
            int px = wx(i), py = wy(i);
            int w = (int) (Widgets.width(font, i, true) * wsc);
            if (selected == 10 + i || grabbed == 10 + i) g.fill(px - 4, py - 4, px + w + 2, py + (int) (Widgets.H * wsc) + 3, grabbed == 10 + i ? 0x80FFD166 : 0x609146FF);
            if (wsc == 1.0F) {
                Widgets.draw(g, mc, i, px, py, true);
            } else {
                g.pose().pushMatrix();
                g.pose().scale(wsc, wsc);
                Widgets.draw(g, mc, i, Math.round(px / wsc), Math.round(py / wsc), true);
                g.pose().popMatrix();
            }
        }

        String t = grabbed >= 0 ? "Move the mouse, then click to drop it here"
                : "Click the stats block, chat or a viewer box to pick it up   |   arrow keys nudge   |   ESC: done";
        g.fill(0, height - 20, width, height, 0xF00A0A14);
        Ui.text(g, font, t, (width - Ui.w(font, t)) / 2, height - 14, grabbed >= 0 ? 0xFFFFD166 : 0xFF9A9AB0);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() != 0) return super.mouseClicked(event, doubleClick);
        double mx = event.x(), my = event.y();
        if (grabbed >= 0) {
            grabbed = -1;
            TwCfg.save();
            Widgets.save();
            return true;
        }
        for (int i = Widgets.N - 1; i >= 0; i--) {
            if (overWidget(i, mx, my)) {
                selected = grabbed = 10 + i;
                dx = (int) mx - wx(i);
                dy = (int) my - wy(i);
                return true;
            }
        }
        if (TwCfg.showStats && overStats(mx, my)) {
            selected = grabbed = 0;
            dx = (int) mx - sx();
            dy = (int) my - sy();
            return true;
        }
        if ((TwCfg.showChat || YtCfg.showChat) && overChat(mx, my)) {
            selected = grabbed = 1;
            dx = (int) mx - cx();
            dy = (int) my - cy();
            return true;
        }
        selected = -1;
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (selected >= 0) {
            double ddx = 0, ddy = 0;
            switch (event.key()) {
                case GLFW.GLFW_KEY_LEFT -> ddx = -1;
                case GLFW.GLFW_KEY_RIGHT -> ddx = 1;
                case GLFW.GLFW_KEY_UP -> ddy = -1;
                case GLFW.GLFW_KEY_DOWN -> ddy = 1;
                default -> {
                }
            }
            if (ddx != 0 || ddy != 0) {
                if (selected >= 10) {
                    int wi = selected - 10;
                    Widgets.x[wi] = Math.max(0, Math.min(0.9, Widgets.x[wi] + ddx / width));
                    Widgets.y[wi] = Math.max(0, Math.min(maxY(), Widgets.y[wi] + ddy / height));
                } else if (selected == 0) {
                    TwCfg.statsX = Math.max(0, Math.min(0.9, TwCfg.statsX + ddx / width));
                    TwCfg.statsY = Math.max(0, Math.min(maxY(), TwCfg.statsY + ddy / height));
                } else {
                    TwCfg.chatX = Math.max(0, Math.min(0.9, TwCfg.chatX + ddx / width));
                    TwCfg.chatY = Math.max(0, Math.min(maxY(), TwCfg.chatY + ddy / height));
                }
                TwCfg.save();
                Widgets.save();
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        TwCfg.save();
        Widgets.save();
        super.onClose();
    }
}

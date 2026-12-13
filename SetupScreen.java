package de.payfx;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Setup assistant: a few pages to set up the most important things. Opens on the first start, or with /payfx setup. */
public class SetupScreen extends Screen {
    private record Hit(int x, int y, int w, int h, Runnable r) {}

    private static final double[] INTENSITY = {0.25, 0.5, 1.0, 1.5, 2.0};
    private static final int PAGES = 6;

    private final List<Hit> hits = new ArrayList<>();
    private int page = 0;
    private EditBox channel;

    public SetupScreen() {
        super(Component.literal("PayFX setup"));
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    protected void init() {
        channel = new EditBox(font, width / 2 - 100, height / 2 - 6, 200, 16, Component.literal("channel"));
        channel.setMaxLength(30);
        channel.setValue(TwCfg.channel);
        addWidget(channel);
    }

    private void button(GuiGraphics g, int mx, int my, int x, int y, int bw, int bh, String label, int color, Runnable r) {
        boolean hov = mx >= x && mx < x + bw && my >= y && my < y + bh;
        g.fill(x, y, x + bw, y + bh, 0xFF000000 | (color & 0xFFFFFF));
        g.fill(x + 1, y + 1, x + bw - 1, y + bh - 1, hov ? 0xFF262638 : 0xFF181826);
        Ui.text(g, font, label, x + (bw - Ui.w(font, label)) / 2, y + (bh - 8) / 2, hov ? 0xFFFFFFFF : (0xFF000000 | (color & 0xFFFFFF)));
        hits.add(new Hit(x, y, bw, bh, r));
    }

    private void center(GuiGraphics g, String s, int y, int color) {
        Ui.text(g, font, s, (width - Ui.w(font, s)) / 2, y, color);
    }

    private void toggle(GuiGraphics g, int mx, int my, int y, String label, boolean on, Runnable flip) {
        int w = 300, x = (width - w) / 2;
        button(g, mx, my, x, y, w, 18, label + ":   " + (on ? "ON" : "OFF"), on ? 0x5CFF7A : 0xFF6A6A, flip);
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
        hits.clear();
        g.fillGradient(0, 0, width, height, 0xC0050510, 0xF0140A28);
        int top = height / 2 - 70;
        center(g, "P A Y F X   S E T U P", top - 22, 0xFFFFD166);
        center(g, "Step " + (page + 1) + " of " + PAGES, top - 10, 0xFF7A7A90);
        switch (page) {
            case 0 -> {
                center(g, "Welcome! This takes one minute.", top + 14, 0xFFFFFFFF);
                center(g, "PayFX counts your money, plays effects for payments,", top + 34, 0xFFB8B8C8);
                center(g, "warns before big /pay and shows your profit.", top + 46, 0xFFB8B8C8);
                center(g, "You can change everything later with C.", top + 66, 0xFFB8B8C8);
            }
            case 1 -> {
                center(g, "Tax: how much does the server take?", top + 8, 0xFFFFFFFF);
                center(g, "Used to show your real profit after taxes.", top + 20, 0xFFB8B8C8);
                int y = top + 40;
                center(g, "Tax on payments you receive:  " + (int) Cfg.taxPercent + " %", y, 0xFFFFD166);
                button(g, mx, my, width / 2 - 70, y + 12, 60, 16, "-", 0xFFFFD166, () -> Cfg.taxPercent = Math.max(0, Cfg.taxPercent - 1));
                button(g, mx, my, width / 2 + 10, y + 12, 60, 16, "+", 0xFFFFD166, () -> Cfg.taxPercent = Math.min(50, Cfg.taxPercent + 1));
                y += 40;
                center(g, "Tax on payments you send:  " + (int) Cfg.payTaxPercent + " %", y, 0xFFFFD166);
                button(g, mx, my, width / 2 - 70, y + 12, 60, 16, "-", 0xFFFFD166, () -> Cfg.payTaxPercent = Math.max(0, Cfg.payTaxPercent - 1));
                button(g, mx, my, width / 2 + 10, y + 12, 60, 16, "+", 0xFFFFD166, () -> Cfg.payTaxPercent = Math.min(50, Cfg.payTaxPercent + 1));
            }
            case 2 -> {
                center(g, "Effects for payments you receive", top + 8, 0xFFFFFFFF);
                toggle(g, mx, my, top + 26, "Effects", Cfg.effects, () -> Cfg.effects = !Cfg.effects);
                toggle(g, mx, my, top + 48, "Sounds", Cfg.sounds, () -> Cfg.sounds = !Cfg.sounds);
                toggle(g, mx, my, top + 70, "Screen shake", Cfg.shake, () -> Cfg.shake = !Cfg.shake);
                int idx = 2;
                for (int i = 0; i < INTENSITY.length; i++) if (Math.abs(INTENSITY[i] - Cfg.intensity) < 0.01) idx = i;
                final int cur = idx;
                button(g, mx, my, (width - 300) / 2, top + 92, 300, 18, "Particle amount:   x" + Cfg.intensity + "   (click to change)", 0xFFD166,
                        () -> Cfg.intensity = INTENSITY[(cur + 1) % INTENSITY.length]);
                center(g, "Small to Crazy payments each have their own effect (test them in the C menu).", top + 120, 0xFF7A7A90);
            }
            case 3 -> {
                center(g, "What should be counted?", top + 8, 0xFFFFFFFF);
                toggle(g, mx, my, top + 26, "Count EVERYTHING (AH, /shop, selling)", Cfg.countAll, () -> Cfg.countAll = !Cfg.countAll);
                toggle(g, mx, my, top + 48, "Warn before big /pay", Cfg.payWarn, () -> Cfg.payWarn = !Cfg.payWarn);
                toggle(g, mx, my, top + 70, "Confirm expensive AH buys", Cfg.ahConfirm, () -> Cfg.ahConfirm = !Cfg.ahConfirm);
                toggle(g, mx, my, top + 92, "Summary in chat when joining", Cfg.joinSummary, () -> Cfg.joinSummary = !Cfg.joinSummary);
                center(g, "With 'count everything' purchases show up as [AH], [Shop] ... in your statistics.", top + 120, 0xFF7A7A90);
            }
            case 4 -> {
                center(g, "Twitch (optional)", top + 8, 0xFFFFFFFF);
                center(g, "Your Twitch channel name:", top + 28, 0xFFB8B8C8);
                channel.render(g, mx, my, delta);
                center(g, "With only the channel you already get your chat.", top + 70, 0xFFB8B8C8);
                center(g, "For viewers, followers and the bot type  /twitch tutorial  in the chat.", top + 84, 0xFFB8B8C8);
            }
            default -> {
                center(g, "All set!", top + 14, 0xFF5CFF7A);
                center(g, "C = menu    Y = statistics    J = Twitch", top + 36, 0xFFFFFFFF);
                center(g, "/payfx help  shows all commands.", top + 52, 0xFFB8B8C8);
                center(g, "/payfx setup  opens this assistant again.", top + 66, 0xFFB8B8C8);
            }
        }
        int by = top + 150;
        if (page > 0) button(g, mx, my, width / 2 - 130, by, 80, 18, "Back", 0xB8B8C8, () -> page--);
        if (page < PAGES - 1) {
            button(g, mx, my, width / 2 + 50, by, 80, 18, "Next", 0x5CFF7A, this::next);
        } else {
            button(g, mx, my, width / 2 + 50, by, 80, 18, "Finish", 0x5CFF7A, this::onClose);
        }
        button(g, mx, my, width / 2 - 40, by, 80, 18, "Skip", 0x7A7A90, this::onClose);
    }

    private void next() {
        if (page == 4) saveChannel();
        Cfg.save();
        page++;
    }

    private void saveChannel() {
        String c = channel.getValue().trim().toLowerCase(Locale.ROOT).replace("#", "");
        if (!c.isEmpty() && !c.equals(TwCfg.channel)) {
            TwCfg.channel = c;
            TwCfg.save();
            TwitchHud.reconnect();
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        for (Hit h : new ArrayList<>(hits)) {
            if (mx >= h.x() && mx < h.x() + h.w() && my >= h.y() && my < h.y() + h.h()) {
                h.r().run();
                Cfg.save();
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        if (page >= 4) saveChannel();
        Cfg.save();
        Minecraft.getInstance().setScreen(null);
    }
}

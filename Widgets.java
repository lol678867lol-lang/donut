package de.payfx;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Properties;

/** Small boxes you can move in the J menu (Move HUD): viewers per platform, all viewers together, mystery box price. */
final class Widgets {
    private Widgets() {}

    static final int N = 5;
    static final String[] NAMES = {"Twitch viewers (purple)", "YouTube viewers (red)", "Kick viewers (green)", "All viewers together", "Mystery box price"};
    static final int[] COLORS = {0xFFB06CFF, 0xFFFF4D4D, 0xFF53FC18, 0xFFFFD166, 0xFFFFD166};
    static final boolean[] on = {true, true, true, true, true};
    static final double[] x = {0.80, 0.80, 0.80, 0.80, 0.38};
    static final double[] y = {0.03, 0.09, 0.15, 0.21, 0.02};
    static final int H = 12;

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("payfx-widgets.properties");
    }

    static void load() {
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            Properties p = new Properties();
            try (InputStream in = Files.newInputStream(f)) {
                p.load(in);
            }
            for (int i = 0; i < N; i++) {
                on[i] = Boolean.parseBoolean(p.getProperty("on" + i, Boolean.toString(on[i])));
                x[i] = Double.parseDouble(p.getProperty("x" + i, Double.toString(x[i])));
                y[i] = Double.parseDouble(p.getProperty("y" + i, Double.toString(y[i])));
            }
        } catch (Exception ignored) {
        }
    }

    static void save() {
        try {
            Properties p = new Properties();
            for (int i = 0; i < N; i++) {
                p.setProperty("on" + i, Boolean.toString(on[i]));
                p.setProperty("x" + i, Double.toString(x[i]));
                p.setProperty("y" + i, Double.toString(y[i]));
            }
            try (OutputStream out = Files.newOutputStream(file())) {
                p.store(out, "PayFX movable boxes");
            }
        } catch (Exception ignored) {
        }
    }

    /** In stream mode the YouTube and Kick boxes are hidden (they carry the platform name). */
    static boolean visible(int i, boolean preview) {
        if (!on[i]) return false;
        return switch (i) {
            case 0 -> TwCfg.enabled;
            case 1 -> !TwCfg.streamMode && YtCfg.enabled && (preview || !YtCfg.apiKey.isEmpty());
            case 2 -> !TwCfg.streamMode && KickCfg.enabled && (preview || !KickCfg.channel.isEmpty());
            case 3 -> TwCfg.enabled || YtCfg.enabled || KickCfg.enabled;
            default -> BoxChallenge.enabled || preview;
        };
    }

    private static long all() {
        long t = 0;
        if (TwCfg.enabled) t += Math.max(0, TwitchHud.viewersShown());
        if (YtCfg.enabled && YtApi.live) t += Math.max(0, YtApi.viewers);
        if (KickCfg.enabled && KickApi.live) t += Math.max(0, KickApi.viewers);
        return t;
    }

    static String text(int i, boolean preview) {
        return switch (i) {
            case 0 -> "Twitch viewers: " + (preview ? "123" : TwitchHud.num(TwitchHud.viewersShown()));
            case 1 -> "YouTube viewers: " + (preview ? "45" : YtApi.live ? TwitchHud.num(YtApi.viewers) : "offline");
            case 2 -> "Kick viewers: " + (preview ? "30" : KickApi.live ? TwitchHud.num(KickApi.viewers) : "offline");
            case 3 -> "All viewers: " + (preview ? "198" : TwitchHud.num(all()));
            default -> "Buying Mystery Box for: " + PayFx.fmt(preview ? 100_000 : BoxChallenge.price);
        };
    }

    static int width(Font f, int i, boolean preview) {
        return Ui.hw(f, text(i, preview)) + 12;
    }

    static void draw(GuiGraphics g, Minecraft mc, int i, int px, int py, boolean preview) {
        Font f = mc.font;
        String s = text(i, preview);
        int w = width(f, i, preview);
        int col = COLORS[i];
        if (i == 4 && !preview && System.currentTimeMillis() - BoxChallenge.flashAt < 1800) {
            // the price just changed: gold flash
            boolean b = ((System.currentTimeMillis() - BoxChallenge.flashAt) / 120) % 2 == 0;
            g.fill(px - 3, py - 3, px + w + 1, py + H + 1, b ? 0xB0FFD166 : 0x60FFD166);
            col = b ? 0xFFFFFFFF : 0xFFFFD166;
        }
        g.fill(px - 2, py - 2, px + w, py + H, 0x90000000);
        g.fill(px - 2, py - 2, px, py + H, COLORS[i]);
        Ui.htext(g, f, s, px + 4, py, col);
    }

    static void drawAll(GuiGraphics g, Minecraft mc, int W, int Hh) {
        float sc = TwitchHud.scale();
        for (int i = 0; i < N; i++) {
            if (!visible(i, false)) continue;
            int px = (int) (x[i] * W), py = (int) (y[i] * Hh);
            if (sc == 1.0F) {
                draw(g, mc, i, px, py, false);
            } else {
                g.pose().pushMatrix();
                g.pose().scale(sc, sc);
                draw(g, mc, i, Math.round(px / sc), Math.round(py / sc), false);
                g.pose().popMatrix();
            }
        }
    }
}

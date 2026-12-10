package de.payfx;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** Your own texts on the screen: you choose what they say (with live placeholders) and where they are. */
final class TextHud {
    private TextHud() {}

    static final class T {
        String text;
        double fx, fy;   // position as a fraction of the screen (0..1), so it works at every resolution
        int color;
        int effect;      // index into EFFECTS
        double size = 1.0; // text size factor

        T(String text, double fx, double fy, int color) {
            this.text = text;
            this.fx = fx;
            this.fy = fy;
            this.color = color;
        }
    }

    private static final int[] BASE_COLORS = {0xFFFFFFFF, 0xFFFFD166, 0xFF66FF99, 0xFFFF6A6A, 0xFF4DEEEA, 0xFFB06CFF, 0xFFFFAA44,
            0xFFFF4D4D, 0xFF9146FF, 0xFFFF6AA8, 0xFF3D8BFF, 0xFF00E5A0, 0xFFB8FF3D, 0xFFFFE600, 0xFFFF7A1E, 0xFFFF00C8,
            0xFF00FFFF, 0xFFC0C0C0, 0xFF8A8AA0, 0xFFFFD700, 0xFF7CFFCB, 0xFFFF9A9A, 0xFFA0C4FF, 0xFFE0B0FF};
    private static final String[] BASE_FX = {"None", "Shadow", "Outline", "Rainbow", "Wave", "Pulse", "Blink", "Shine",
            "Glitch", "Neon", "Fire", "Ice", "Matrix", "Shake", "Gradient", "Twitch+YT", "Disco", "Typewriter"};
    private static final String[] SCHEME_NAMES = {"Sunset", "Ocean", "Forest", "Lava", "Candy", "Gold", "Toxic", "Galaxy", "Mint", "Blood"};
    private static final int[][] SCHEMES = {{0xFFFF9A1E, 0xFFFF3D8B}, {0xFF1E6BFF, 0xFF4DEEEA}, {0xFF1E8B3D, 0xFFB8FF3D},
            {0xFFFF1E1E, 0xFFFFE066}, {0xFFFF6AC8, 0xFF6AE8FF}, {0xFFB8860B, 0xFFFFF0A0}, {0xFFB8FF00, 0xFFB000FF},
            {0xFF7A2BFF, 0xFF2B8BFF}, {0xFF00D9A0, 0xFFFFFFFF}, {0xFF7A0000, 0xFFFF3030}};
    private static final String[] MOTION_NAMES = {"Wave", "Bounce", "Shake", "Swing", "Float"};

    /** The 24 hand-picked colours plus 50 more (12 hues in 4 strengths and 2 greys). */
    static final int[] PALETTE = buildPalette();
    /** The 18 classic effects plus 50 colour-scheme effects (10 schemes x 5 movements). */
    static final String[] EFFECTS = buildEffects();

    private static int[] buildPalette() {
        int[] out = new int[BASE_COLORS.length + 50];
        System.arraycopy(BASE_COLORS, 0, out, 0, BASE_COLORS.length);
        int k = BASE_COLORS.length;
        float[][] sv = {{1.0F, 1.0F}, {0.6F, 1.0F}, {1.0F, 0.6F}, {0.35F, 1.0F}};
        for (float[] x : sv) {
            for (int h = 0; h < 12; h++) out[k++] = hsv(h / 12.0F, x[0], x[1]);
        }
        out[k++] = 0xFFE8E8E8;
        out[k] = 0xFF7A7A96;
        return out;
    }

    private static String[] buildEffects() {
        String[] out = new String[BASE_FX.length + SCHEME_NAMES.length * MOTION_NAMES.length];
        System.arraycopy(BASE_FX, 0, out, 0, BASE_FX.length);
        int k = BASE_FX.length;
        for (String s : SCHEME_NAMES) {
            for (String m : MOTION_NAMES) out[k++] = s + " " + m;
        }
        return out;
    }

    private static int mix(int a, int b, double k) {
        int r = (int) (((a >> 16) & 255) * (1 - k) + ((b >> 16) & 255) * k);
        int gr = (int) (((a >> 8) & 255) * (1 - k) + ((b >> 8) & 255) * k);
        int bl = (int) ((a & 255) * (1 - k) + (b & 255) * k);
        return 0xFF000000 | (r << 16) | (gr << 8) | bl;
    }

    /** Effects 18 and up: two colours that flow into each other, plus one movement. */
    private static void drawScheme(GuiGraphics g, Font font, String s, int x, int y, int effect) {
        long now = System.currentTimeMillis();
        int idx = effect - BASE_FX.length;
        int[] cc = SCHEMES[Math.min(SCHEMES.length - 1, idx / MOTION_NAMES.length)];
        int m = idx % MOTION_NAMES.length;
        int cx = x;
        for (int i = 0; i < s.length(); i++) {
            String ch = String.valueOf(s.charAt(i));
            double k = 0.5 + 0.5 * Math.sin(now / 500.0 - i * 0.45);
            int col = mix(cc[0], cc[1], k);
            int dx = 0, dy = 0;
            switch (m) {
                case 0 -> dy = (int) Math.round(Math.sin(now / 180.0 + i * 0.6) * 2.5);
                case 1 -> dy = -(int) Math.round(Math.abs(Math.sin(now / 220.0 + i * 0.5)) * 4);
                case 2 -> {
                    dx = (int) Math.round(Math.sin(now / 17.0 + i * 3.1) * 1.2);
                    dy = (int) Math.round(Math.cos(now / 19.0 + i * 2.3) * 1.2);
                }
                case 3 -> dx = (int) Math.round(Math.sin(now / 260.0 + i * 0.4) * 2.0);
                default -> dy = (int) Math.round(Math.sin(now / 400.0) * 3);
            }
            Ui.htext(g, font, ch, cx + dx + 1, y + dy + 1, 0xFF000000);
            Ui.htext(g, font, ch, cx + dx, y + dy, col);
            cx += Ui.hw(font, ch);
        }
    }

    static final List<T> LIST = new ArrayList<>();
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("payfx-texts.txt");
    }

    static void load() {
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            for (String line : Files.readAllLines(f)) {
                if (line.startsWith("v3;")) {
                    String[] p = line.substring(3).split(";", 6);
                    if (p.length < 6) continue;
                    T t = new T(p[5], Double.parseDouble(p[0]), Double.parseDouble(p[1]), Integer.parseInt(p[2]));
                    t.effect = Math.max(0, Math.min(EFFECTS.length - 1, Integer.parseInt(p[3])));
                    t.size = Math.max(0.5, Math.min(10, Double.parseDouble(p[4])));
                    LIST.add(t);
                    continue;
                }
                if (line.startsWith("v2;")) {
                    String[] p = line.substring(3).split(";", 5);
                    if (p.length < 5) continue;
                    T t = new T(p[4], Double.parseDouble(p[0]), Double.parseDouble(p[1]), Integer.parseInt(p[2]));
                    t.effect = Math.max(0, Math.min(EFFECTS.length - 1, Integer.parseInt(p[3])));
                    LIST.add(t);
                    continue;
                }
                String[] p = line.split(";", 4);
                if (p.length < 4) continue;
                LIST.add(new T(p[3], Double.parseDouble(p[0]), Double.parseDouble(p[1]), Integer.parseInt(p[2])));
            }
        } catch (Exception ignored) {
        }
    }

    static void save() {
        try {
            StringBuilder sb = new StringBuilder();
            for (T t : LIST) {
                sb.append("v3;").append(t.fx).append(';').append(t.fy).append(';').append(t.color).append(';').append(t.effect).append(';').append(t.size).append(';')
                        .append(t.text.replace('\n', ' ').replace('\r', ' ')).append('\n');
            }
            Files.writeString(file(), sb.toString());
        } catch (Exception ignored) {
        }
    }

    /** Replaces the placeholders with live values. */
    static String resolve(String t) {
        if (!t.contains("{")) return t;
        long s = History.sessionStart;
        return t.replace("{profit}", PayFx.fmtSigned(History.net(s)))
                .replace("{today}", PayFx.fmtSigned(History.net(History.startOfToday())))
                .replace("{all}", PayFx.fmtSigned(History.net(0)))
                .replace("{tax}", PayFx.fmt(History.tax(s)))
                .replace("{income}", PayFx.fmt(History.sum(true, s)))
                .replace("{expenses}", PayFx.fmt(History.sum(false, s)))
                .replace("{goal}", Cfg.goal > 0 ? PayFx.fmt(Cfg.goal) : "off")
                .replace("{time}", Auction.timeLeftText())
                .replace("{leader}", Auction.leaderName())
                .replace("{item}", Auction.itemName())
                .replace("{viewers}", TwitchHud.num(TwApi.viewers))
                .replace("{followers}", TwitchHud.num(TwApi.followers))
                .replace("{chatters}", TwitchHud.num(TwApi.chatters))
                .replace("{uptime}", TwitchHud.uptime())
                .replace("{peak}", TwitchHud.num(TwApi.peak))
                .replace("{perhour}", PayFx.fmtSigned(perHour()))
                .replace("{clock}", LocalTime.now().format(CLOCK));
    }

    /** Profit per hour of this session. */
    static double perHour() {
        double hours = Math.max(1.0 / 60.0, (System.currentTimeMillis() - History.sessionStart) / 3_600_000.0);
        return History.net(History.sessionStart) / hours;
    }

    static void render(GuiGraphics g, Minecraft mc) {
        if (LIST.isEmpty() || mc.screen instanceof TextEditorScreen) return;
        int W = mc.getWindow().getGuiScaledWidth(), H = mc.getWindow().getGuiScaledHeight();
        for (T t : LIST) {
            drawSized(g, mc.font, resolve(t.text), (int) (t.fx * W), (int) (t.fy * H), t.color, t.effect, t.size);
        }
    }

    private static int hsv(float h, float s, float v) {
        h = h - (float) Math.floor(h);
        float c = v * s, x = c * (1 - Math.abs((h * 6) % 2 - 1)), m = v - c;
        float r, gr, b;
        int k = (int) (h * 6);
        switch (k) {
            case 0 -> { r = c; gr = x; b = 0; }
            case 1 -> { r = x; gr = c; b = 0; }
            case 2 -> { r = 0; gr = c; b = x; }
            case 3 -> { r = 0; gr = x; b = c; }
            case 4 -> { r = x; gr = 0; b = c; }
            default -> { r = c; gr = 0; b = x; }
        }
        return 0xFF000000 | ((int) ((r + m) * 255) << 16) | ((int) ((gr + m) * 255) << 8) | (int) ((b + m) * 255);
    }

    private static int scale(int argb, float f) {
        f = Math.max(0, Math.min(1.4F, f));
        int r = Math.min(255, (int) (((argb >> 16) & 255) * f));
        int gr = Math.min(255, (int) (((argb >> 8) & 255) * f));
        int b = Math.min(255, (int) ((argb & 255) * f));
        return 0xFF000000 | (r << 16) | (gr << 8) | b;
    }

    /** Same as draw, but bigger or smaller (size 1 = normal). */
    static void drawSized(GuiGraphics g, Font font, String s, int x, int y, int color, int effect, double size) {
        if (Math.abs(size - 1.0) < 0.01) {
            draw(g, font, s, x, y, color, effect);
            return;
        }
        float sc = (float) size;
        g.pose().pushMatrix();
        g.pose().scale(sc, sc);
        draw(g, font, s, Math.round(x / sc), Math.round(y / sc), color, effect);
        g.pose().popMatrix();
    }

    /** Draws a text with one of the EFFECTS (also used by the editor so the preview matches). */
    static void draw(GuiGraphics g, Font font, String s, int x, int y, int color, int effect) {
        long now = System.currentTimeMillis();
        if (effect >= BASE_FX.length) {
            drawScheme(g, font, s, x, y, effect);
            return;
        }
        switch (effect) {
            case 1 -> {
                Ui.htext(g, font, s, x + 1, y + 1, 0xFF000000);
                Ui.htext(g, font, s, x, y, color);
            }
            case 2 -> {
                Ui.htext(g, font, s, x - 1, y, 0xFF000000);
                Ui.htext(g, font, s, x + 1, y, 0xFF000000);
                Ui.htext(g, font, s, x, y - 1, 0xFF000000);
                Ui.htext(g, font, s, x, y + 1, 0xFF000000);
                Ui.htext(g, font, s, x, y, color);
            }
            case 3, 4, 7 -> {
                int cx = x;
                for (int i = 0; i < s.length(); i++) {
                    String ch = String.valueOf(s.charAt(i));
                    int col = color, dy = 0;
                    if (effect == 3) col = hsv((float) ((now % 2500) / 2500.0 - i * 0.06), 0.8F, 1.0F);
                    if (effect == 4) dy = (int) Math.round(Math.sin(now / 180.0 + i * 0.6) * 2.5);
                    if (effect == 7) {
                        double d = ((now / 40.0) % (s.length() + 14)) - 7 - i;
                        col = scale(color, 1.0F + (float) Math.max(0, 0.45 - Math.abs(d) * 0.12));
                        if (Math.abs(d) < 1.5) col = 0xFFFFFFFF;
                    }
                    Ui.htext(g, font, ch, cx + 1, y + dy + 1, 0xFF000000);
                    Ui.htext(g, font, ch, cx, y + dy, col);
                    cx += Ui.hw(font, ch);
                }
            }
            case 5 -> {
                float f = 0.65F + 0.35F * (float) Math.sin(now / 260.0);
                Ui.htext(g, font, s, x + 1, y + 1, 0xFF000000);
                Ui.htext(g, font, s, x, y, scale(color, f));
            }
            case 6 -> {
                if ((now / 450) % 2 == 0) {
                    Ui.htext(g, font, s, x + 1, y + 1, 0xFF000000);
                    Ui.htext(g, font, s, x, y, color);
                }
            }
            case 8 -> {
                int j = (now / 90) % 9 == 0 ? 2 + (int) ((now / 30) % 3) : 1;
                Ui.htext(g, font, s, x - j, y, 0xFFFF2D2D);
                Ui.htext(g, font, s, x + j, y, 0xFF00FFFF);
                Ui.htext(g, font, s, x, y, color);
            }
            case 9 -> {
                int glow = (int) (60 + 50 * Math.sin(now / 300.0));
                int gc = (glow << 24) | (color & 0xFFFFFF);
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dy = -1; dy <= 1; dy++) {
                        if (dx != 0 || dy != 0) Ui.htext(g, font, s, x + dx, y + dy, gc);
                    }
                }
                Ui.htext(g, font, s, x, y, 0xFFFFFFFF);
            }
            case 10, 11, 12, 13, 14, 15, 16, 17 -> {
                int cx = x;
                int n = Math.max(1, s.length());
                for (int i = 0; i < s.length(); i++) {
                    String ch = String.valueOf(s.charAt(i));
                    int col = color, dx = 0, dy = 0;
                    boolean show = true;
                    switch (effect) {
                        case 10 -> { // fire: flickers between yellow, orange and red, letters jump a little
                            double k = 0.5 + 0.5 * Math.sin(now / 90.0 + i * 1.7);
                            col = k > 0.66 ? 0xFFFFE066 : k > 0.33 ? 0xFFFF9A1E : 0xFFFF3B1E;
                            dy = (int) Math.round(Math.sin(now / 70.0 + i * 2.1) * 1.2);
                        }
                        case 11 -> { // ice: blue to white shimmer
                            double k = 0.5 + 0.5 * Math.sin(now / 400.0 - i * 0.5);
                            col = 0xFF000000 | ((int) (120 + 135 * k) << 16) | ((int) (200 + 55 * k) << 8) | 255;
                        }
                        case 12 -> { // matrix: green, one bright wave runs through
                            double d = ((now / 55.0) % (n + 8)) - i;
                            col = d > 0 && d < 4 ? 0xFFB8FFB8 : 0xFF00C040;
                        }
                        case 13 -> { // shake
                            dx = (int) Math.round(Math.sin(now / 17.0 + i * 3.1) * 1.2);
                            dy = (int) Math.round(Math.cos(now / 19.0 + i * 2.3) * 1.2);
                        }
                        case 14 -> { // gradient from your colour to the opposite one
                            float k = n == 1 ? 0 : i / (float) (n - 1);
                            int r2 = 255 - ((color >> 16) & 255), g2 = 255 - ((color >> 8) & 255), b2 = 255 - (color & 255);
                            int r = (int) (((color >> 16) & 255) * (1 - k) + r2 * k);
                            int gg = (int) (((color >> 8) & 255) * (1 - k) + g2 * k);
                            int b = (int) ((color & 255) * (1 - k) + b2 * k);
                            col = 0xFF000000 | (r << 16) | (gg << 8) | b;
                        }
                        case 15 -> { // Twitch purple and YouTube red, letter by letter
                            col = ((i + (int) (now / 400)) % 2 == 0) ? 0xFF9146FF : 0xFFFF2D2D;
                        }
                        case 16 -> { // disco: every letter changes colour fast
                            col = hsv(((now / 120) + i * 7L) % 12 / 12.0F, 0.9F, 1.0F);
                        }
                        default -> { // typewriter: letters appear one by one, then it starts again
                            long step = (now / 150) % (n + 8);
                            show = i < step;
                        }
                    }
                    if (show) {
                        Ui.htext(g, font, ch, cx + dx + 1, y + dy + 1, 0xFF000000);
                        Ui.htext(g, font, ch, cx + dx, y + dy, col);
                    }
                    cx += Ui.hw(font, ch);
                }
            }
            default -> Ui.htext(g, font, s, x, y, color);
        }
    }
}

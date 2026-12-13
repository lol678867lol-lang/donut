package de.payfx;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Money show for payment effects: coins, bills and dollar signs fountain out of the screen, rain down, bounce and
 * pile up at the bottom; golden light rays, a big counting amount, cash-register sounds and golden frame glow.
 * Tier numbers: 1 small, 2 medium, 3 large, 4 huge, 5 crazy.
 */
final class MoneyFx {
    private MoneyFx() {}

    private static final Random R = new Random();
    private static final int MAX = 700;

    private static final class P {
        double x, y, vx, vy, ph, spin, size, life, maxLife, gr = 900;
        int kind, bounces, color;
        boolean grav;
    }

    private static final List<P> L = new ArrayList<>();
    private static final int[] GEMS = {0x4DEEEA, 0x3DDC84, 0xFF3B5C, 0xB06CFF, 0x5CA8FF};
    private static final String[] SYM = {"7", "$", "*", "#", "@", "7"};

    private static final class Ring {
        double r, speed, life;
        int color;
    }

    private static final List<Ring> RINGS = new ArrayList<>();
    private static int owedRing, owedFw;
    private static int tier, age, total;
    private static boolean running;
    private static double amount;
    private static String who = "";
    private static long last;
    // spawn requests collected in the game tick and executed in the next frame (needs the screen size)
    private static int owedRain, owedLeft, owedRight, owedCenter, owedUp;

    static void clear() {
        L.clear();
        RINGS.clear();
        owedRing = owedFw = 0;
        running = false;
        owedRain = owedLeft = owedRight = owedCenter = owedUp = 0;
    }

    static void start(int t, int ticks, double a, String payer) {
        tier = t;
        age = 0;
        total = ticks;
        amount = a;
        who = payer;
        running = true;
        owedRing += tier >= 2 ? 2 : 0;
        owedUp += new int[]{0, 18, 70, 160, 280, 450}[Math.max(0, Math.min(5, t))];
    }

    static void end() {
        running = false;
    }

    private static int stopAge(int t, int i) {
        return (t == 5 ? 70 : 44) + i * 22;
    }

    private static void sound(Minecraft mc, SoundEvent s, float pitch) {
        if (!Cfg.sounds) return;
        mc.getSoundManager().play(SimpleSoundInstance.forUI(s, pitch));
    }

    private static int n(double base) {
        return Math.max(0, (int) Math.round(base * Cfg.intensity));
    }

    /** Called every game tick while a payment effect runs. */
    static void tick(Minecraft mc, int t, int a, int ticks) {
        if (!running) return;
        age = a;
        LocalPlayer p = mc.player;
        // cash register cascade
        int every = t >= 4 ? 2 : t == 3 ? 2 : 3;
        int until = t == 5 ? 300 : t == 4 ? 110 : t == 3 ? 70 : t == 2 ? 24 : 6;
        if (age <= until && age % every == 0) {
            sound(mc, SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0F + R.nextFloat() * 0.9F);
            if (t >= 3 && age % 6 == 0) sound(mc, SoundEvents.EXPERIENCE_ORB_PICKUP, 1.6F + R.nextFloat() * 0.4F);
        }
        if (age == 1 && t >= 2) sound(mc, SoundEvents.PLAYER_LEVELUP, 1.9F);
        if (age == 1 && t >= 4) sound(mc, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.4F);
        // rain
        owedRain += new int[]{0, 0, 3, 6, 10, 18}[Math.max(0, Math.min(5, t))] * (age < ticks - 40 ? 1 : 0);
        // side cannons
        if (t >= 4 && age % 2 == 0 && age < ticks - 50) {
            owedLeft += 3 + (t - 4) * 2;
            owedRight += 3 + (t - 4) * 2;
        }
        if (t == 4 && age % 40 == 20 || t == 3 && age == 104 || t == 5 && (age == 240 || age == 262)) owedRing += 3;
        if (t >= 4 && age > 15 && age % (t == 5 ? 6 : 12) == 0 && age < ticks - 40) owedFw++;
        if (t == 3 && age % 25 == 0) owedFw++;
        // slot machine reel stops
        if (t >= 4) {
            for (int i = 0; i < 3; i++) {
                if (age == stopAge(t, i)) {
                    sound(mc, SoundEvents.EXPERIENCE_ORB_PICKUP, 0.7F + i * 0.45F);
                    sound(mc, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 0.8F + i * 0.3F);
                    if (i == 2) {
                        sound(mc, SoundEvents.TOTEM_USE, 1.3F);
                        sound(mc, SoundEvents.FIREWORK_ROCKET_BLAST, 1.0F);
                        owedCenter += t == 5 ? 160 : 90;
                        owedRing += 3;
                        owedFw += 3;
                    }
                }
            }
        }
        // pulses from the middle
        if (t == 4 && age % 40 == 20) owedCenter += 60;
        if (t == 3 && age == 104) owedCenter += 140;
        if (t == 5 && age == 240) owedCenter += 320;
        if (t == 5 && age > 240 && age % 15 == 0) owedUp += 40;
        if (t == 3 && age % 30 == 10) owedUp += 20;
        if (t == 2 && age % 20 == 10) owedUp += 12;
        if (age == 1 || age == 104 && t == 3 || age == 240 && t == 5) {
            sound(mc, SoundEvents.TOTEM_USE, 1.6F);
            sound(mc, SoundEvents.FIREWORK_ROCKET_BLAST, 1.2F);
        }
        // golden sparkles in the world
        if (p != null && mc.level != null && t >= 2 && age % 2 == 0) {
            int c = n(t * 2);
            for (int i = 0; i < c; i++) {
                mc.level.addParticle(ParticleTypes.WAX_ON, p.getX() + (R.nextDouble() - 0.5) * 7, p.getY() + 2.5 + R.nextDouble() * 2.5,
                        p.getZ() + (R.nextDouble() - 0.5) * 7, 0, -0.08, 0);
            }
        }
    }

    // ------------------------------------------------------------------ spawning

    private static P make(double x, double y, double vx, double vy, boolean grav) {
        P q = new P();
        q.x = x;
        q.y = y;
        q.vx = vx;
        q.vy = vy;
        q.grav = grav;
        int r = R.nextInt(100);
        q.kind = r < 42 ? 0 : r < 57 ? 1 : r < 68 ? 2 : r < 76 ? 3 : tier >= 3 ? (r < 88 ? 4 : 5) : 0;
        q.color = GEMS[R.nextInt(GEMS.length)];
        q.size = q.kind == 1 ? 5 + R.nextDouble() * 4 : 4 + R.nextDouble() * 5 + (tier >= 4 ? 1.5 : 0);
        q.ph = R.nextDouble() * 6.28;
        q.spin = 4 + R.nextDouble() * 9;
        q.maxLife = q.life = 5 + R.nextDouble() * 4;
        return q;
    }

    private static void add(P q) {
        if (L.size() < MAX) L.add(q);
    }

    private static void spawn(int W, int H) {
        for (int i = 0; i < n(owedUp); i++) {
            double x = W / 2.0 + (R.nextDouble() - 0.5) * W * 0.5;
            add(make(x, H + 6, (W / 2.0 - x) * 0.25 + (R.nextDouble() - 0.5) * 140, -(H * (0.9 + R.nextDouble() * 0.9)), true));
        }
        for (int i = 0; i < n(owedLeft); i++) add(make(-4, H * (0.55 + R.nextDouble() * 0.4), 160 + R.nextDouble() * 260, -(260 + R.nextDouble() * 320), true));
        for (int i = 0; i < n(owedRight); i++) add(make(W + 4, H * (0.55 + R.nextDouble() * 0.4), -(160 + R.nextDouble() * 260), -(260 + R.nextDouble() * 320), true));
        for (int i = 0; i < n(owedCenter); i++) {
            double a = R.nextDouble() * Math.PI * 2, sp = 120 + R.nextDouble() * (tier == 5 ? 620 : 420);
            add(make(W / 2.0, H * 0.34, Math.cos(a) * sp, Math.sin(a) * sp - 120, true));
        }
        for (int i = 0; i < n(owedRain); i++) {
            P q = make(R.nextDouble() * W, -8, (R.nextDouble() - 0.5) * 40, 100 + R.nextDouble() * 160, false);
            q.maxLife = q.life = 4 + R.nextDouble() * 2;
            add(q);
        }
        for (int i = 0; i < owedRing; i++) {
            Ring rg = new Ring();
            rg.r = 10 - i * 18;
            rg.speed = 260 + i * 40;
            rg.life = 1.6;
            rg.color = i % 2 == 0 ? 0xFFD84A : 0xFFFFFF;
            if (RINGS.size() < 24) RINGS.add(rg);
        }
        for (int b = 0; b < owedFw && b < 4; b++) {
            double cx = W * (0.12 + R.nextDouble() * 0.76), cy = H * (0.1 + R.nextDouble() * 0.45);
            int base = java.awt.Color.HSBtoRGB(R.nextFloat(), 0.7f, 1.0f) & 0xFFFFFF;
            for (int i = 0; i < n(38); i++) {
                double a = R.nextDouble() * Math.PI * 2, sp = 60 + R.nextDouble() * 220;
                P q = make(cx, cy, Math.cos(a) * sp, Math.sin(a) * sp, true);
                q.kind = 6;
                q.color = R.nextInt(4) == 0 ? 0xFFFFFF : base;
                q.gr = 220;
                q.maxLife = q.life = 0.9 + R.nextDouble() * 0.9;
                add(q);
            }
        }
        owedRain = owedLeft = owedRight = owedCenter = owedUp = owedRing = owedFw = 0;
    }

    // ------------------------------------------------------------------ drawing

    private static int col(int rgb, double a) {
        return (Math.max(0, Math.min(255, (int) (a * 255))) << 24) | (rgb & 0xFFFFFF);
    }

    private static void ellipse(GuiGraphics g, int cx, int cy, int rx, int ry, int argb) {
        if (rx < 1) rx = 1;
        int st = ry > 5 ? 2 : 1;
        for (int dy = -ry; dy <= ry; dy += st) {
            int hw = (int) Math.round(rx * Math.sqrt(Math.max(0, 1.0 - (double) dy * dy / ((double) ry * ry))));
            g.fill(cx - hw, cy + dy, cx + hw + 1, cy + dy + st, argb);
        }
    }

    private static void drawOne(GuiGraphics g, Minecraft mc, P q) {
        double a = Math.min(1.0, q.life / 1.2);
        double c = Math.cos(q.ph);
        double w = Math.abs(c);
        int x = (int) q.x, y = (int) q.y, s = (int) Math.round(q.size);
        switch (q.kind) {
            case 0 -> {
                int rx = Math.max(1, (int) Math.round(s * w));
                ellipse(g, x, y, rx, s, col(0xB8860B, a));
                ellipse(g, x, y, Math.max(1, rx - 1), s - 1, col(c > 0 ? 0xFFD84A : 0xE8B520, a));
                if (rx > 3) g.fill(x - 1, y - s + 3, x + 1, y + s - 2, col(0xB8860B, a * 0.8));
                if (w > 0.6) g.fill(x - rx + 2, y - s + 2, x - rx + 4, y - s + 4, col(0xFFFFFF, a * 0.9));
            }
            case 1 -> {
                int bw = Math.max(2, (int) Math.round(s * 2.2 * w)), bh = (int) Math.round(s * 1.2);
                g.fill(x - bw, y - bh, x + bw, y + bh, col(0x1E6B34, a));
                g.fill(x - bw + 1, y - bh + 1, x + bw - 1, y + bh - 1, col(c > 0 ? 0x4CCB78 : 0x38A860, a));
                if (bw > 5) ellipse(g, x, y, Math.max(1, bw / 3), Math.max(1, bh / 2), col(0x1E6B34, a));
            }
            case 2 -> {
                Ui.htext(g, mc.font, "$", x - 2, y - 4, col(0xFFE066, a));
            }
            case 4 -> {
                int hh = Math.max(3, (int) Math.round(s * 0.9)), top = Math.max(3, (int) Math.round(s * 1.1 * (0.6 + 0.4 * w)));
                for (int dy = 0; dy < hh; dy++) {
                    int half = top + dy;
                    g.fill(x - half, y - hh / 2 + dy, x + half, y - hh / 2 + dy + 1, col(dy < 2 ? 0xFFF2A0 : dy > hh - 3 ? 0xA87800 : 0xE6B422, a));
                }
                g.fill(x - top + 1, y - hh / 2, x + top - 1, y - hh / 2 + 1, col(0xFFFFFF, a * 0.8));
            }
            case 5 -> {
                int gs = Math.max(3, (int) Math.round(s * 0.9));
                int hwid = Math.max(1, (int) Math.round(gs * (0.5 + 0.5 * w)));
                for (int dy = -gs; dy <= gs; dy++) {
                    int half = (int) ((gs - Math.abs(dy)) * hwid / (double) gs);
                    g.fill(x - half, y + dy, x + half + 1, y + dy + 1, col(dy < 0 ? q.color : darken(q.color), a));
                }
                g.fill(x - 1, y - gs + 2, x + 1, y - gs + 4, col(0xFFFFFF, a * 0.9));
            }
            case 6 -> {
                g.fill(x - 1, y - 1, x + 2, y + 2, col(q.color, a));
                g.fill((int) (x - q.vx * 0.02), (int) (y - q.vy * 0.02), (int) (x - q.vx * 0.02) + 2, (int) (y - q.vy * 0.02) + 2, col(q.color, a * 0.5));
            }
            default -> {
                int len = (int) Math.round(2 + s * 0.6 * (0.5 + 0.5 * Math.sin(q.ph * 1.7)));
                int cc = col(0xFFFFFF, a);
                g.fill(x - len, y, x + len + 1, y + 1, cc);
                g.fill(x, y - len, x + 1, y + len + 1, cc);
            }
        }
    }

    private static int darken(int rgb) {
        int r = ((rgb >> 16) & 255) * 6 / 10, gg = ((rgb >> 8) & 255) * 6 / 10, b = (rgb & 255) * 6 / 10;
        return (r << 16) | (gg << 8) | b;
    }

    private static void slot(GuiGraphics g, Minecraft mc, int W, int H) {
        if (tier < 4 || age < 6 || age > total - 34) return;
        int bw = 34, bh = 44, gap = 6;
        int sx = (W - (3 * bw + 2 * gap)) / 2, sy = (int) (H * 0.56);
        boolean done = age >= stopAge(tier, 2);
        boolean flash = done && (age / 3) % 2 == 0;
        g.fill(sx - 8, sy - 8, sx + 3 * bw + 2 * gap + 8, sy + bh + 8, flash ? 0xFFFFFFFF : 0xFFD8A400);
        g.fill(sx - 6, sy - 6, sx + 3 * bw + 2 * gap + 6, sy + bh + 6, 0xFF2A1A00);
        for (int i = 0; i < 3; i++) {
            int rx = sx + i * (bw + gap);
            boolean stopped = age >= stopAge(tier, i);
            g.fill(rx, sy, rx + bw, sy + bh, flash ? 0xFFFFF2A0 : 0xFF101018);
            String sym = stopped ? "7" : SYM[(age / 2 + i * 3) % SYM.length];
            int color = stopped ? (flash ? 0xFFB00020 : 0xFFFF3B3B) : 0xFFFFD166;
            g.pose().pushMatrix();
            g.pose().scale(3.0F, 3.0F);
            int jit = stopped ? 0 : ((age * 5 + i * 7) % 6) - 3;
            Ui.htext(g, mc.font, sym, Math.round((rx + bw / 2 - 9) / 3.0F), Math.round((sy + 6 + jit) / 3.0F), color);
            g.pose().popMatrix();
            if (!stopped) {
                g.fill(rx, sy, rx + bw, sy + 7, 0x90000000);
                g.fill(rx, sy + bh - 7, rx + bw, sy + bh, 0x90000000);
            }
        }
        String label = done ? (tier == 5 ? "MEGA JACKPOT!!!" : "JACKPOT!!") : "SPINNING ...";
        int lc = done ? java.awt.Color.HSBtoRGB((age * 0.03f) % 1.0f, 0.5f, 1.0f) | 0xFF000000 : 0xFFFFD166;
        int lw = Ui.hw(mc.font, label);
        Ui.htext(g, mc.font, label, (W - lw) / 2, sy + bh + 14, lc);
    }

    private static void flood(GuiGraphics g, int W, int H) {
        if (tier < 5 || age < 240 || age > 345) return;
        double lvl = age < 262 ? (age - 240) / 22.0 : age < 322 ? 1.0 : Math.max(0, (345 - age) / 23.0);
        double base = H - lvl * H * 0.30;
        for (int x = 0; x < W; x += 6) {
            double top = base - Math.sin(x * 0.05 + age * 0.22) * 6 - Math.sin(x * 0.13 - age * 0.15) * 3;
            g.fillGradient(x, (int) top, x + 6, H, col(0xFFE066, 0.60), col(0xB8860B, 0.85));
        }
    }

    private static void rings(GuiGraphics g, int cx, int cy, double dt) {
        for (int i = RINGS.size() - 1; i >= 0; i--) {
            Ring rg = RINGS.get(i);
            rg.life -= dt;
            if (rg.r > -1000) rg.r += rg.speed * dt;
            if (rg.life <= 0) {
                RINGS.remove(i);
                continue;
            }
            if (rg.r < 4) continue;
            int steps = (int) Math.min(120, rg.r * 0.6 + 20);
            double a = Math.min(1.0, rg.life / 0.8);
            for (int k = 0; k < steps; k++) {
                double an = Math.PI * 2 * k / steps;
                int px = (int) (cx + Math.cos(an) * rg.r), py = (int) (cy + Math.sin(an) * rg.r);
                g.fill(px - 1, py - 1, px + 2, py + 2, col(rg.color, a));
            }
        }
    }

    private static void rays(GuiGraphics g, int cx, int cy, int W, int H) {
        int n = tier >= 5 ? 14 : 10;
        double rot = age * 0.012;
        double pulse = 0.55 + 0.45 * Math.sin(age * 0.15);
        double max = Math.hypot(W, H) * 0.6;
        for (int i = 0; i < n; i++) {
            double ang = rot + i * Math.PI * 2 / n;
            double dx = Math.cos(ang), dy = Math.sin(ang);
            for (double d = 30; d < max; d += 7) {
                double f = 1.0 - d / max;
                int w = (int) (2 + d * 0.025);
                int x = (int) (cx + dx * d), y = (int) (cy + dy * d);
                g.fill(x - w, y - w, x + w, y + w, col(i % 2 == 0 ? 0xFFD84A : 0xFFF2A0, f * 0.30 * pulse));
            }
        }
    }

    private static void bigText(GuiGraphics g, Minecraft mc, int W, int H) {
        if (tier < 2) return;
        int fadeStart = total - 34;
        double pop = Math.min(1.0, age / 8.0);
        double over = 1.0 + (pop < 1.0 ? 0 : Math.max(0, 0.25 - (age - 8) * 0.03));
        double sc = new double[]{0, 1, 2.0, 3.0, 4.0, 5.0}[tier] * Math.min(1.0, 0.3 + pop * 0.7) * over;
        double shown = amount * Math.min(1.0, age / 44.0);
        String s = "+" + PayFx.fmt(shown);
        // never wider than the screen: fit the text, also while the number counts up
        String widest = "+" + PayFx.fmt(amount);
        sc = Math.min(sc, Math.max(1.0, W * 0.9 / Math.max(1, Ui.hw(mc.font, widest))));
        double fade = age > fadeStart ? Math.max(0, 1.0 - (age - fadeStart) / 34.0) : 1.0;
        int cy = (int) (H * (tier >= 3 ? 0.34 : 0.28) - (age > fadeStart ? (age - fadeStart) * 1.5 : 0));
        if (fade <= 0) return;
        // gold band behind the amount
        int bh = (int) (12 * sc) + 14;
        g.fillGradient(0, cy - bh, W, cy, col(0xFFD84A, 0.0), col(0xFFD84A, 0.28 * fade));
        g.fillGradient(0, cy, W, cy + bh, col(0xFFD84A, 0.28 * fade), col(0xFFD84A, 0.0));
        float f = (float) sc;
        int tw = Ui.hw(mc.font, s);
        int x0 = (int) ((W - tw * f) / 2.0 / f);
        int y0 = (int) ((cy - 4 * f) / f);
        g.pose().pushMatrix();
        g.pose().scale(f, f);
        int xx = x0;
        for (int i = 0; i < s.length(); i++) {
            String ch = s.substring(i, i + 1);
            double sh = 0.5 + 0.5 * Math.sin(i * 0.9 - age * 0.35);
            int r = 255, gg = (int) (190 + 65 * sh), b = (int) (40 + 190 * sh * sh);
            if (tier == 5) {
                float hue = ((age * 0.02f + i * 0.08f) % 1.0f);
                int rgb = java.awt.Color.HSBtoRGB(hue, 0.55f, 1.0f);
                r = (rgb >> 16) & 255;
                gg = (rgb >> 8) & 255;
                b = rgb & 255;
            }
            int a = (int) (255 * fade);
            Ui.htext(g, mc.font, ch, xx + 1, y0 + 1, (a << 24));
            Ui.htext(g, mc.font, ch, xx, y0, (a << 24) | (r << 16) | (gg << 8) | b);
            xx += Ui.hw(mc.font, ch);
        }
        g.pose().popMatrix();
        String from = "from " + who;
        int fw = Ui.hw(mc.font, from);
        int fy = cy + (int) (6 * f) + 4;
        Ui.htext(g, mc.font, from, (W - fw) / 2 + 1, fy + 1, ((int) (255 * fade) << 24));
        Ui.htext(g, mc.font, from, (W - fw) / 2, fy, ((int) (255 * fade) << 24) | 0xFFF2A0);
    }

    static void hud(GuiGraphics g, Minecraft mc) {
        long now = System.nanoTime();
        double dt = last == 0 ? 0.016 : Math.min(0.05, (now - last) / 1e9);
        last = now;
        if (!running && L.isEmpty()) return;
        int W = mc.getWindow().getGuiScaledWidth(), H = mc.getWindow().getGuiScaledHeight();
        spawn(W, H);
        // golden glow at the edges
        if (running && Cfg.flash && tier >= 2) {
            double pulse = 0.5 + 0.5 * Math.sin(age * 0.2);
            double k = (tier - 1) * 0.07 * (0.6 + 0.4 * pulse);
            int tn = 6 + tier * 5;
            g.fillGradient(0, 0, W, tn, col(0xFFD84A, k * 2), col(0xFFD84A, 0));
            g.fillGradient(0, H - tn, W, H, col(0xFFD84A, 0), col(0xFFD84A, k * 2));
        }
        if (running && tier >= 4) rays(g, W / 2, (int) (H * 0.34), W, H);
        flood(g, W, H);
        rings(g, W / 2, (int) (H * 0.34), dt);
        // particles
        for (int i = L.size() - 1; i >= 0; i--) {
            P q = L.get(i);
            q.life -= dt;
            q.ph += q.spin * dt;
            if (q.grav) q.vy += q.gr * dt;
            q.x += q.vx * dt;
            q.y += q.vy * dt;
            if (!q.grav) q.x += Math.sin(q.ph * 0.3 + q.y * 0.02) * 20 * dt;
            if (q.grav && q.y > H - 6 && q.vy > 0) {
                q.y = H - 6;
                if (q.bounces < 2) {
                    q.vy = -q.vy * 0.45;
                    q.vx *= 0.7;
                    q.bounces++;
                } else {
                    q.vy = 0;
                    q.vx = 0;
                    q.spin = 0;
                    q.grav = false;
                    q.life = Math.min(q.life, 2.2 + R.nextDouble() * 2);
                }
            }
            if (q.life <= 0 || q.y > H + 30 || q.x < -40 || q.x > W + 40) {
                L.remove(i);
                continue;
            }
        }
        for (P q : L) drawOne(g, mc, q);
        if (running) {
            bigText(g, mc, W, H);
            slot(g, mc, W, H);
        }
    }
}

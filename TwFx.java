package de.payfx;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayDeque;
import java.util.Random;

/**
 * Effects for Twitch events:
 *  - new follower: a toast slides in from the top with a pixel heart, hearts spiral around you
 *  - raid: bars slam in from both sides, red war frame, flame rings and fire pillars, thunder and horns
 */
final class TwFx {
    private TwFx() {}

    private static final Random RNG = new Random();

    private record Fx(boolean raid, String name, long viewers) {}

    private static final ArrayDeque<Fx> PENDING = new ArrayDeque<>();
    private static Fx cur;
    private static int age;

    private static final int FOLLOW_TICKS = 90;
    private static final int RAID_TICKS = 170;

    // ------------------------------------------------------------------ start

    static void follow(String name) {
        PENDING.add(new Fx(false, name, 0));
        if (PENDING.size() > 8) PENDING.poll();
    }

    static void raid(String name, long viewers) {
        PENDING.add(new Fx(true, name, viewers));
        if (PENDING.size() > 8) PENDING.poll();
    }

    private static void sound(Minecraft mc, net.minecraft.sounds.SoundEvent s, float pitch) {
        mc.getSoundManager().play(SimpleSoundInstance.forUI(s, pitch));
    }

    // ------------------------------------------------------------------ tick (particles + sounds)

    static void tick(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) {
            return;
        }
        if (cur == null) {
            cur = PENDING.poll();
            if (cur == null) return;
            age = 0;
            if (cur.raid()) {
                sound(mc, SoundEvents.LIGHTNING_BOLT_THUNDER, 0.9F);
                sound(mc, SoundEvents.TOTEM_USE, 0.8F);
                mc.player.displayClientMessage(Component.literal("[Twitch] RAID! " + cur.name() + " (" + cur.viewers() + " viewers)"), false);
            } else {
                sound(mc, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0F);
                mc.player.displayClientMessage(Component.literal("[Twitch] NEW FOLLOWER " + cur.name()), false);
            }
        }
        if (cur.raid()) tickRaid(mc, p);
        else tickFollow(mc, p);
        age++;
        if (age >= (cur.raid() ? RAID_TICKS : FOLLOW_TICKS)) cur = null;
    }

    private static int n(int base) {
        return Math.max(1, Math.round((float) (base * Cfg.intensity)));
    }

    private static void tickFollow(Minecraft mc, LocalPlayer p) {
        if (age == 6) sound(mc, SoundEvents.PLAYER_LEVELUP, 1.7F);
        if (age == 0) {
            for (int i = 0; i < n(30); i++) {
                double a = RNG.nextDouble() * Math.PI * 2;
                mc.level.addParticle(ParticleTypes.HAPPY_VILLAGER, p.getX() + Math.cos(a) * 1.5, p.getY() + 0.5 + RNG.nextDouble() * 1.8,
                        p.getZ() + Math.sin(a) * 1.5, 0, 0.05, 0);
            }
        }
        if (age < 60) {
            // two hearts and some purple sparkles climb up in a spiral around you
            for (int k = 0; k < 2; k++) {
                double a = age * 0.45 + k * Math.PI;
                double r = 1.1 + 0.25 * Math.sin(age * 0.2);
                double y = p.getY() + (age % 30) * 0.08;
                mc.level.addParticle(ParticleTypes.HEART, p.getX() + Math.cos(a) * r, y, p.getZ() + Math.sin(a) * r, 0, 0.04, 0);
                mc.level.addParticle(ParticleTypes.WITCH, p.getX() + Math.cos(a + 1.5) * r, y + 0.4, p.getZ() + Math.sin(a + 1.5) * r, 0, 0.03, 0);
            }
        }
        if (age == 20 || age == 40) {
            for (int i = 0; i < n(14); i++) {
                mc.level.addParticle(ParticleTypes.HEART, p.getX() + (RNG.nextDouble() - 0.5) * 2.4, p.getY() + 1.0 + RNG.nextDouble(),
                        p.getZ() + (RNG.nextDouble() - 0.5) * 2.4, 0, 0.08, 0);
            }
        }
    }

    private static void ringAt(Minecraft mc, ParticleOptions o, double cx, double cy, double cz, int cnt, double radius, double speed) {
        cnt = n(cnt);
        for (int i = 0; i < cnt; i++) {
            double a = i * Math.PI * 2 / cnt;
            mc.level.addParticle(o, cx + Math.cos(a) * radius, cy, cz + Math.sin(a) * radius, Math.cos(a) * speed, 0.02, Math.sin(a) * speed);
        }
    }

    private static void tickRaid(Minecraft mc, LocalPlayer p) {
        double x = p.getX(), y = p.getY(), z = p.getZ();
        if (age == 0) {
            mc.level.addParticle(ParticleTypes.EXPLOSION_EMITTER, x, y + 1, z, 0, 0, 0);
            for (int i = 0; i < n(80); i++) {
                double a = RNG.nextDouble() * Math.PI * 2, r = RNG.nextDouble() * 4;
                mc.level.addParticle(ParticleTypes.FIREWORK, x + Math.cos(a) * r, y + 0.5, z + Math.sin(a) * r,
                        (RNG.nextDouble() - 0.5) * 0.8, RNG.nextDouble() * 0.8, (RNG.nextDouble() - 0.5) * 0.8);
            }
        }
        if (age == 10 || age == 40 || age == 70) sound(mc, SoundEvents.FIREWORK_ROCKET_BLAST, 0.7F + RNG.nextFloat() * 0.3F);
        if (age == 25) sound(mc, SoundEvents.LIGHTNING_BOLT_THUNDER, 1.1F);
        // flame rings that roll out from you
        if (age % 14 == 4 && age < 120) {
            ringAt(mc, ParticleTypes.FLAME, x, y + 0.2, z, 56, 1.2, 0.22);
            ringAt(mc, ParticleTypes.LARGE_SMOKE, x, y + 0.3, z, 28, 1.0, 0.14);
        }
        // the war band: pillars of fire around you that rise during the effect
        if (age % 3 == 0 && age < 130) {
            int pillars = 10;
            for (int i = 0; i < pillars; i++) {
                double a = i * Math.PI * 2 / pillars + age * 0.01;
                double px = x + Math.cos(a) * 7.0, pz = z + Math.sin(a) * 7.0;
                double h = Math.min(7.0, age * 0.12);
                for (double yy = 0; yy < h; yy += 0.7) {
                    mc.level.addParticle(ParticleTypes.FLAME, px + (RNG.nextDouble() - 0.5) * 0.3, y + yy, pz + (RNG.nextDouble() - 0.5) * 0.3, 0, 0.02, 0);
                }
                mc.level.addParticle(ParticleTypes.LARGE_SMOKE, px, y + h, pz, 0, 0.05, 0);
            }
        }
        // sparks falling from the sky
        if (age % 2 == 0 && age < 140) {
            for (int i = 0; i < n(6); i++) {
                mc.level.addParticle(ParticleTypes.CRIT, x + (RNG.nextDouble() - 0.5) * 16, y + 6 + RNG.nextDouble() * 4,
                        z + (RNG.nextDouble() - 0.5) * 16, 0, -0.25, 0);
            }
        }
    }

    // ------------------------------------------------------------------ HUD

    private static float ease(float t) {
        t = Math.max(0, Math.min(1, t));
        return 1 - (1 - t) * (1 - t) * (1 - t);
    }

    private static void drawHeart(GuiGraphics g, int x, int y, int px, int color) {
        String[] rows = {" XX XX ", "XXXXXXX", "XXXXXXX", " XXXXX ", "  XXX  ", "   X   "};
        for (int r = 0; r < rows.length; r++) {
            for (int c = 0; c < 7; c++) {
                if (rows[r].charAt(c) == 'X') g.fill(x + c * px, y + r * px, x + (c + 1) * px, y + (r + 1) * px, color);
            }
        }
    }

    static void hud(GuiGraphics g, Minecraft mc) {
        Fx f = cur;
        if (f == null || mc.player == null) return;
        int W = mc.getWindow().getGuiScaledWidth(), H = mc.getWindow().getGuiScaledHeight();
        if (f.raid()) hudRaid(g, mc, f, W, H);
        else hudFollow(g, mc, f, W);
    }

    private static void hudFollow(GuiGraphics g, Minecraft mc, Fx f, int W) {
        float p;
        if (age < 12) p = ease(age / 12.0F);
        else if (age > FOLLOW_TICKS - 12) p = ease((FOLLOW_TICKS - age) / 12.0F);
        else p = 1;
        int nameW = Ui.hw(mc.font, f.name());
        int w = Math.max(190, nameW + 56);
        int h = 32;
        int x = (W - w) / 2;
        int y = (int) (-h - 4 + (h + 4 + 12) * p);
        int glow = 40 + (int) (Math.abs(Math.sin(age * 0.2)) * 60);
        g.fill(x - 3, y - 3, x + w + 3, y + h + 3, (glow << 24) | 0x9146FF);
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF9146FF);
        g.fill(x, y, x + w, y + h, 0xF2140A28);
        g.fill(x, y, x + 3, y + h, 0xFFFF6AA8);
        int beat = (age % 20) < 4 ? 3 : 2;
        drawHeart(g, x + 10 + (3 - beat) * 2, y + 10 + (3 - beat), beat, 0xFFFF6AA8);
        Ui.htext(g, mc.font, "NEW FOLLOWER", x + 34, y + 6, 0xFFD2B0FF);
        Ui.htext(g, mc.font, f.name(), x + 34, y + 18, 0xFFFFFFFF);
        // time bar
        int bw = (int) (w * (1.0F - (float) age / FOLLOW_TICKS));
        g.fill(x, y + h - 2, x + bw, y + h, 0xFFFF6AA8);
        // little glints
        for (int i = 0; i < 3; i++) {
            int gx = x + 20 + ((age * 3 + i * 53) % (w - 30));
            int gy = y + 3 + ((age + i * 7) % (h - 6));
            if ((age + i * 5) % 12 < 3) g.fill(gx, gy, gx + 2, gy + 2, 0xFFFFFFFF);
        }
    }

    private static void hudRaid(GuiGraphics g, Minecraft mc, Fx f, int W, int H) {
        float fadeOut = age > RAID_TICKS - 25 ? (RAID_TICKS - age) / 25.0F : 1.0F;
        if (age < 8) g.fill(0, 0, W, H, ((int) ((8 - age) / 8.0F * 200) << 24) | 0xFFFFFF);
        // red war frame
        int fa = (int) ((70 + Math.abs(Math.sin(age * 0.25)) * 120) * fadeOut);
        int fc = (Math.max(0, Math.min(255, fa)) << 24) | 0xFF3B1E;
        int t = 7;
        g.fill(0, 0, W, t, fc);
        g.fill(0, H - t, W, H, fc);
        g.fill(0, t, t, H - t, fc);
        g.fill(W - t, t, W, H - t, fc);
        // the two bars slam in from the sides and meet in the middle
        float p = ease(age / 12.0F);
        int bh = 44;
        int by = H / 4 - bh / 2;
        int half = W / 2;
        int reach = (int) (half * p);
        int a = (int) (235 * fadeOut);
        int bc = (Math.max(0, Math.min(255, a)) << 24) | 0x1A0A0A;
        int ec = (Math.max(0, Math.min(255, (int) (255 * fadeOut))) << 24) | 0xFF7A1E;
        g.fill(0, by, reach, by + bh, bc);
        g.fill(W - reach, by, W, by + bh, bc);
        g.fill(0, by, reach, by + 2, ec);
        g.fill(0, by + bh - 2, reach, by + bh, ec);
        g.fill(W - reach, by, W, by + 2, ec);
        g.fill(W - reach, by + bh - 2, W, by + bh, ec);
        if (age >= 10 && fadeOut > 0.05F) {
            int shake = age < 30 ? (int) Math.round(Math.sin(age * 2.3) * 2) : 0;
            String title = "R A I D !";
            int tw = Ui.hw(mc.font, title);
            int tx = (W - tw) / 2 + shake, ty = by + 8;
            int col = 0xFFFF8A1E;
            // thick look: draw it a few times shifted
            Ui.htext(g, mc.font, title, tx - 1, ty, 0xFF000000);
            Ui.htext(g, mc.font, title, tx + 1, ty + 1, 0xFF000000);
            Ui.htext(g, mc.font, title, tx, ty, col);
            Ui.htext(g, mc.font, title, tx + 1, ty, col);
            String sub = f.name() + " raids with " + f.viewers() + " viewers!";
            Ui.htext(g, mc.font, sub, (W - Ui.hw(mc.font, sub)) / 2, by + 26, 0xFFFFFFFF);
        }
    }
}

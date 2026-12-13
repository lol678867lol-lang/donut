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

    private record Fx(int kind, String title, String name, long viewers) {
        boolean raid() {
            return kind == 1;
        }
    }

    private static final ArrayDeque<Fx> PENDING = new ArrayDeque<>();
    private static Fx cur;
    private static int age;

    private static final int FOLLOW_TICKS = 90;
    private static final int RAID_TICKS = 170;
    private static final int CRAZY_TICKS = 150;

    // ------------------------------------------------------------------ start

    static void follow(String name) {
        PENDING.add(new Fx(0, "NEW FOLLOWER", name, 0));
        if (PENDING.size() > 8) PENDING.poll();
    }

    static void raid(String name, long viewers) {
        PENDING.add(new Fx(1, "RAID!", name, viewers));
        if (PENDING.size() > 8) PENDING.poll();
    }

    static void clear() {
        PENDING.clear();
        cur = null;
    }

    /** Your daily profit goal was reached: money rain, green and gold fireworks, counting coins. */
    static void dailyGoal(String sub) {
        PENDING.add(new Fx(5, "DAILY GOAL REACHED!", sub, (long) Cfg.goal));
        if (PENDING.size() > 8) PENDING.poll();
    }

    /** Small toast on the way to the daily goal (25 / 50 / 75 %). */
    static void milestone(String title, String sub) {
        PENDING.add(new Fx(6, title, sub, 0));
        if (PENDING.size() > 8) PENDING.poll();
    }

    /** The follower goal was reached: the biggest show of the mod (charge-up, supernova, rainbow rays). */
    static void goal(String title, String sub, long count) {
        PENDING.add(new Fx(7, title, sub, count));
        if (PENDING.size() > 8) PENDING.poll();
    }

    /** Twitch sub, resub or gift sub. Strength grows with the money: 1 = sub, 2 = resub, 3 = gift sub, 4 = many gift subs. */
    static void sub(String title, String who) {
        int level = title.startsWith("GIFT SUBS") ? 4 : title.startsWith("GIFT") ? 3 : title.startsWith("RESUB") ? 2 : 1;
        PENDING.add(new Fx(2, title, who, level));
        if (PENDING.size() > 8) PENDING.poll();
    }

    /** New YouTube subscriber (like a Twitch follower): toast with the new total. */
    static void ytSub(long total) {
        PENDING.add(new Fx(4, "NEW SUBSCRIBER", "Now " + TwitchHud.num(total) + " subscribers", total));
        if (PENDING.size() > 8) PENDING.poll();
    }

    /** New Kick follower: green toast with the new total. */
    static void kickFollow(long total) {
        PENDING.add(new Fx(8, "NEW KICK FOLLOWER", "Now " + TwitchHud.num(total) + " followers", total));
        if (PENDING.size() > 8) PENDING.poll();
    }

    /** New YouTube channel member (paid): the crazy red storm. */
    static void ytMember(String who) {
        PENDING.add(new Fx(3, "NEW MEMBER", who + " joined as a member!", 0));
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
            if (cur.kind() == 2) {
                sound(mc, SoundEvents.TOTEM_USE, 1.2F);
                boolean goal = cur.title().contains("GOAL");
                mc.player.displayClientMessage(Component.literal(goal ? "[Goal] " : "[Twitch] ").withStyle(net.minecraft.network.chat.Style.EMPTY.withColor(goal ? 0xFFD166 : 0xB06CFF))
                        .append(Component.literal(cur.title() + " " + cur.name())), false);
            } else if (cur.kind() == 3) {
                sound(mc, SoundEvents.LIGHTNING_BOLT_THUNDER, 0.8F);
                mc.player.displayClientMessage(Component.literal("[YouTube] ").withStyle(net.minecraft.network.chat.Style.EMPTY.withColor(0xFF4D4D))
                        .append(Component.literal(cur.title() + " " + cur.name())), false);
            } else if (cur.kind() == 5 || cur.kind() == 6 || cur.kind() == 7) {
                sound(mc, cur.kind() == 5 ? SoundEvents.TOTEM_USE : SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0F);
                mc.player.displayClientMessage(Component.literal("[Goal] ").withStyle(net.minecraft.network.chat.Style.EMPTY.withColor(0xFFD166))
                        .append(Component.literal(cur.title() + " " + cur.name())), false);
            } else if (cur.kind() == 8) {
                sound(mc, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.2F);
                mc.player.displayClientMessage(Component.literal("[Kick] ").withStyle(net.minecraft.network.chat.Style.EMPTY.withColor(0x53FC18))
                        .append(Component.literal("New follower! " + cur.name())), false);
            } else if (cur.kind() == 4) {
                sound(mc, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0F);
                mc.player.displayClientMessage(Component.literal("[YouTube] ").withStyle(net.minecraft.network.chat.Style.EMPTY.withColor(0xFF4D4D))
                        .append(Component.literal("New subscriber! " + cur.name())), false);
            } else if (cur.raid()) {
                sound(mc, SoundEvents.LIGHTNING_BOLT_THUNDER, 0.9F);
                sound(mc, SoundEvents.TOTEM_USE, 0.8F);
                mc.player.displayClientMessage(Component.literal("[Twitch] RAID! " + cur.name() + " (" + cur.viewers() + " viewers)"), false);
            } else {
                sound(mc, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0F);
                mc.player.displayClientMessage(Component.literal("[Twitch] NEW FOLLOWER " + cur.name()), false);
            }
        }
        switch (cur.kind()) {
            case 1 -> tickRaid(mc, p);
            case 2 -> tickSub(mc, p);
            case 5 -> tickGoal(mc, p);
            case 7 -> tickBigGoal(mc, p);
            case 3 -> tickYt(mc, p);
            default -> tickFollow(mc, p);
        }
        age++;
        if (age >= lenOf(cur)) cur = null;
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
        switch (f.kind()) {
            case 1 -> hudRaid(g, mc, f, W, H);
            case 2 -> hudSub(g, mc, f, W, H);
            case 5 -> hudGoal(g, mc, f, W, H);
            case 7 -> hudBigGoal(g, mc, f, W, H);
            case 3 -> hudYt(g, mc, f, W, H);
            default -> hudFollow(g, mc, f, W);
        }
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
        boolean yt = f.kind() == 4;
        boolean ms = f.kind() == 6;
        boolean kk = f.kind() == 8;
        int main = kk ? 0xFF53FC18 : ms ? 0xFF3DDC84 : yt ? 0xFFFF2D2D : 0xFF9146FF;
        int accent = kk ? 0xFFB6FF8A : ms ? 0xFFFFD166 : yt ? 0xFFFF6A6A : 0xFFFF6AA8;
        int glow = 40 + (int) (Math.abs(Math.sin(age * 0.2)) * 60);
        g.fill(x - 3, y - 3, x + w + 3, y + h + 3, (glow << 24) | (main & 0xFFFFFF));
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, main);
        g.fill(x, y, x + w, y + h, kk ? 0xF2102808 : ms ? 0xF20A2814 : yt ? 0xF2280A0A : 0xF2140A28);
        g.fill(x, y, x + 3, y + h, accent);
        int beat = (age % 20) < 4 ? 3 : 2;
        drawHeart(g, x + 10 + (3 - beat) * 2, y + 10 + (3 - beat), beat, accent);
        Ui.htext(g, mc.font, f.title(), x + 34, y + 6, kk ? 0xFFD8FFC0 : ms ? 0xFFC8FFD8 : yt ? 0xFFFFC0C0 : 0xFFD2B0FF);
        Ui.htext(g, mc.font, f.name(), x + 34, y + 18, 0xFFFFFFFF);
        // time bar
        int bw = (int) (w * (1.0F - (float) age / FOLLOW_TICKS));
        g.fill(x, y + h - 2, x + bw, y + h, accent);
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

    // ------------------------------------------------------------------ CRAZY effects: Twitch sub (rainbow party) and YouTube subscriber (red storm)

    private static void burst(Minecraft mc, ParticleOptions o, double cx, double cy, double cz, int cnt, double speed) {
        cnt = n(cnt);
        for (int i = 0; i < cnt; i++) {
            double th = RNG.nextDouble() * Math.PI * 2, ph = Math.acos(2 * RNG.nextDouble() - 1);
            mc.level.addParticle(o, cx, cy, cz, Math.sin(ph) * Math.cos(th) * speed, Math.cos(ph) * speed, Math.sin(ph) * Math.sin(th) * speed);
        }
    }

    private static int rainbow(float h) {
        h = h - (float) Math.floor(h);
        float r = Math.max(0, Math.min(1, Math.abs(h * 6 - 3) - 1));
        float gr = Math.max(0, Math.min(1, 2 - Math.abs(h * 6 - 2)));
        float b = Math.max(0, Math.min(1, 2 - Math.abs(h * 6 - 4)));
        return ((int) (r * 255) << 16) | ((int) (gr * 255) << 8) | (int) (b * 255);
    }

    private static int argb(int alpha, int rgb) {
        return (Math.max(0, Math.min(255, alpha)) << 24) | (rgb & 0xFFFFFF);
    }

    private static int lenOf(Fx f) {
        return switch (f.kind()) {
            case 1 -> RAID_TICKS;
            case 2 -> CRAZY_TICKS + 30 * (int) Math.max(1, f.viewers());
            case 5 -> 180;
            case 7 -> 240;
            case 3 -> CRAZY_TICKS;
            default -> FOLLOW_TICKS;
        };
    }

    private static float fadeOut() {
        int len = lenOf(cur);
        return age > len - 20 ? Math.max(0, (len - age) / 20.0F) : 1.0F;
    }

    private static float fxScale() {
        return Math.min(1.6F, TwitchHud.scale());
    }

    private static void big(GuiGraphics g, Minecraft mc, String s, int cx, int y, float sc, int color) {
        sc *= fxScale();
        g.pose().pushMatrix();
        g.pose().translate((float) cx, (float) y);
        g.pose().scale(sc, sc);
        Ui.htext(g, mc.font, s, -Ui.hw(mc.font, s) / 2, 0, color);
        g.pose().popMatrix();
    }

    private static void tickSub(Minecraft mc, LocalPlayer p) {
        double x = p.getX(), y = p.getY(), z = p.getZ();
        int lv = (int) Math.max(1, cur.viewers());
        int len = lenOf(cur);
        if (age == 0) {
            mc.level.addParticle(ParticleTypes.EXPLOSION_EMITTER, x, y + 1, z, 0, 0, 0);
            burst(mc, ParticleTypes.TOTEM_OF_UNDYING, x, y + 1, z, 140 * lv, 0.7);
            burst(mc, ParticleTypes.END_ROD, x, y + 1, z, 60 * lv, 0.35);
            if (lv >= 3) burst(mc, ParticleTypes.FLAME, x, y + 1, z, 100 * lv, 0.9);
        }
        // paid subs get the full show: a second wave in the middle, thunder and a heart fountain
        if (lv >= 2 && age == 55) {
            mc.level.addParticle(ParticleTypes.EXPLOSION_EMITTER, x, y + 2, z, 0, 0, 0);
            burst(mc, ParticleTypes.TOTEM_OF_UNDYING, x, y + 2, z, 120 * lv, 0.8);
            sound(mc, SoundEvents.TOTEM_USE, 1.4F);
        }
        if (lv >= 3 && age % 4 == 0 && age < len - 30) {
            burst(mc, ParticleTypes.HEART, x, y + 1.5, z, 10 * lv, 0.45);
        }
        if (lv >= 4 && age % 20 == 10 && age < len - 30) {
            sound(mc, SoundEvents.LIGHTNING_BOLT_THUNDER, 1.0F + RNG.nextFloat() * 0.4F);
            for (int b = 0; b < 4; b++) {
                double a = RNG.nextDouble() * Math.PI * 2, r = 2 + RNG.nextDouble() * 6;
                double lx = x + Math.cos(a) * r, lz = z + Math.sin(a) * r;
                for (double yy = 0; yy < 14; yy += 0.6) mc.level.addParticle(ParticleTypes.ELECTRIC_SPARK, lx, y + yy, lz, 0, 0, 0);
                burst(mc, ParticleTypes.FIREWORK, lx, y + 0.5, lz, 30, 0.4);
            }
        }
        if (age == 3) sound(mc, SoundEvents.PLAYER_LEVELUP, 1.0F);
        if (age >= 12 && age <= 36 && age % 6 == 0) sound(mc, SoundEvents.EXPERIENCE_ORB_PICKUP, 0.8F + (age - 12) / 24.0F * 1.2F);
        if (age >= 25 && age % 25 == 0 && age < len - 40) {
            sound(mc, SoundEvents.FIREWORK_ROCKET_BLAST, 0.8F + RNG.nextFloat() * 0.5F);
            for (int b = 0; b < 2 + lv; b++) {
                double a = RNG.nextDouble() * Math.PI * 2, r = 3 + RNG.nextDouble() * 4;
                burst(mc, ParticleTypes.FIREWORK, x + Math.cos(a) * r, y + 3 + RNG.nextDouble() * 3, z + Math.sin(a) * r, 45, 0.35);
            }
        }
        if (age < len - 40) {
            // triple helix climbing around you (more strands for more expensive subs)
            for (int k = 0; k < 2 + lv; k++) {
                double a = age * 0.55 + k * Math.PI * 2 / (2 + lv);
                double r = 1.5 + 0.4 * Math.sin(age * 0.15) + (k >= 3 ? 1.2 : 0);
                double yy = y + (age * 0.07 + k * 1.3) % 5;
                ParticleOptions o = k % 3 == 0 ? ParticleTypes.WITCH : k % 3 == 1 ? ParticleTypes.END_ROD : ParticleTypes.TOTEM_OF_UNDYING;
                mc.level.addParticle(o, x + Math.cos(a) * r, yy, z + Math.sin(a) * r, 0, 0.03, 0);
            }
        }
        if (age % 18 == 6 && age < len - 40) {
            ringAt(mc, ParticleTypes.END_ROD, x, y + 0.2, z, 48, 1.0, 0.3);
            ringAt(mc, ParticleTypes.ELECTRIC_SPARK, x, y + 1.2, z, 36, 0.8, 0.2);
        }
        if (age < len - 30) {
            // confetti rain
            for (int i = 0; i < n(8 * lv); i++) {
                mc.level.addParticle(RNG.nextBoolean() ? ParticleTypes.TOTEM_OF_UNDYING : ParticleTypes.FIREWORK,
                        x + (RNG.nextDouble() - 0.5) * 12, y + 7 + RNG.nextDouble() * 3, z + (RNG.nextDouble() - 0.5) * 12, 0, -0.2, 0);
            }
        }
    }

    private static void tickYt(Minecraft mc, LocalPlayer p) {
        double x = p.getX(), y = p.getY(), z = p.getZ();
        if (age == 0) {
            mc.level.addParticle(ParticleTypes.EXPLOSION_EMITTER, x, y + 1, z, 0, 0, 0);
            burst(mc, ParticleTypes.HEART, x, y + 1, z, 50, 0.5);
            burst(mc, ParticleTypes.FLAME, x, y + 1, z, 80, 0.6);
        }
        if (age == 2) sound(mc, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 0.8F);
        if (age == 60) {
            sound(mc, SoundEvents.TOTEM_USE, 0.9F);
            burst(mc, ParticleTypes.HEART, x, y + 1.5, z, 70, 0.6);
            burst(mc, ParticleTypes.FLAME, x, y + 1.5, z, 90, 0.7);
        }
        if (age < 115) {
            // fire tornado that widens upwards
            for (int h = 0; h < 16; h++) {
                double hy = h * 0.45, r = 0.4 + hy * 0.35, a = age * 0.6 + h * 0.9;
                double px = x + Math.cos(a) * r, pz = z + Math.sin(a) * r;
                mc.level.addParticle(ParticleTypes.FLAME, px, y + hy, pz, 0, 0.03, 0);
                if (h % 3 == 0) mc.level.addParticle(ParticleTypes.LARGE_SMOKE, px, y + hy, pz, 0, 0.04, 0);
                if (h % 5 == 0) mc.level.addParticle(ParticleTypes.LAVA, px, y + hy, pz, 0, 0, 0);
            }
        }
        if (age % 9 == 3 && age < 108) {
            // lightning columns from the sky
            double a = RNG.nextDouble() * Math.PI * 2, r = 2 + RNG.nextDouble() * 5;
            double lx = x + Math.cos(a) * r, lz = z + Math.sin(a) * r;
            for (double yy = 0; yy < 14; yy += 0.6) {
                mc.level.addParticle(ParticleTypes.ELECTRIC_SPARK, lx + (RNG.nextDouble() - 0.5) * 0.5, y + yy, lz + (RNG.nextDouble() - 0.5) * 0.5, 0, 0, 0);
            }
            burst(mc, ParticleTypes.END_ROD, lx, y + 0.3, lz, 14, 0.25);
            if (age % 27 == 3) sound(mc, SoundEvents.LIGHTNING_BOLT_THUNDER, 0.8F + RNG.nextFloat() * 0.5F);
        }
        if (age < 125) {
            for (int i = 0; i < n(5); i++) {
                mc.level.addParticle(ParticleTypes.FLAME, x + (RNG.nextDouble() - 0.5) * 12, y + 8 + RNG.nextDouble() * 3,
                        z + (RNG.nextDouble() - 0.5) * 12, 0, -0.12, 0);
            }
        }
    }

    private static void hudSub(GuiGraphics g, Minecraft mc, Fx f, int W, int H) {
        float fade = fadeOut();
        // rainbow strobe over the whole screen + white flash at the start
        g.fill(0, 0, W, H, argb((int) ((age % 6 < 3 ? 40 : 18) * fade), rainbow(age * 0.04F)));
        if (age < 6) g.fill(0, 0, W, H, argb((int) ((6 - age) / 6.0F * 190), 0xFFFFFF));
        // rotating rainbow frame
        int seg = 24;
        for (int i = 0; i <= W / seg; i++) {
            int c = argb((int) (210 * fade), rainbow(i * 0.07F + age * 0.05F));
            g.fill(i * seg, 0, i * seg + seg - 2, 6, c);
            g.fill(W - (i + 1) * seg, H - 6, W - i * seg - 2, H, c);
        }
        for (int i = 0; i <= H / seg; i++) {
            int c = argb((int) (210 * fade), rainbow(i * 0.07F + age * 0.05F + 0.5F));
            g.fill(W - 6, i * seg, W, i * seg + seg - 2, c);
            g.fill(0, H - (i + 1) * seg, 6, H - i * seg - 2, c);
        }
        // confetti
        int lv = (int) Math.max(1, f.viewers());
        for (int i = 0; i < 60 + 40 * lv; i++) {
            int cx = (int) ((i * 7919L + 13) % W) + (int) (Math.sin(age * 0.1 + i) * 12);
            int cy = (int) ((age * 4L + i * 131L) % (H + 20)) - 10;
            int sz = 2 + i % 3;
            g.fill(cx, cy, cx + sz, cy + sz + 2, argb((int) (230 * fade), rainbow(i * 0.13F + age * 0.03F)));
        }
        // gold coins rain down - this one cost somebody real money
        for (int i = 0; i < 12 * lv; i++) {
            int cx = (int) ((i * 4231L + 77) % W);
            int cy = (int) ((age * 6L + i * 97L) % (H + 30)) - 15;
            int d = 3 + (i % 3);
            g.fill(cx, cy, cx + d + 2, cy + d + 2, argb((int) (255 * fade), 0xB8860B));
            g.fill(cx + 1, cy + 1, cx + d + 1, cy + d + 1, argb((int) (255 * fade), 0xFFD700));
            if ((age + i) % 9 < 2) g.fill(cx + 1, cy + 1, cx + 3, cy + 3, argb((int) (255 * fade), 0xFFFFFF));
        }
        // banner
        float p = ease(age / 10.0F);
        int by = (int) (-60 + (H / 4 - 10 + 60) * p);
        g.fill(0, by, W, by + 62, argb((int) (190 * fade), 0x000000));
        g.fill(0, by, W, by + 2, argb((int) (255 * fade), rainbow(age * 0.05F)));
        g.fill(0, by + 60, W, by + 62, argb((int) (255 * fade), rainbow(age * 0.05F + 0.5F)));
        // letters, each in its own colour and bouncing
        String title = f.title();
        float sc = (3.0F + 0.5F * (lv - 1) + (age % 10 < 3 ? 0.4F : 0.0F)) * fxScale();
        g.pose().pushMatrix();
        g.pose().translate((float) W / 2, (float) by + 6);
        g.pose().scale(sc, sc);
        int total = Ui.hw(mc.font, title);
        int lx = -total / 2;
        for (int i = 0; i < title.length(); i++) {
            String s = String.valueOf(title.charAt(i));
            int bob = (int) Math.round(Math.sin(age * 0.4 + i * 0.7) * 2);
            Ui.htext(g, mc.font, s, lx, bob, 0xFF000000 | rainbow(i * 0.12F + age * 0.06F));
            lx += Ui.hw(mc.font, s);
        }
        g.pose().popMatrix();
        big(g, mc, f.name(), W / 2, by + 42, 1.5F, argb((int) (255 * fade), 0xFFFFFF));
    }

    private static void hudYt(GuiGraphics g, Minecraft mc, Fx f, int W, int H) {
        float fade = fadeOut();
        // cinema bars and red pulse
        int bar = (int) (H * 0.12F * ease(age / 10.0F) * fade);
        g.fill(0, 0, W, bar, 0xFF000000);
        g.fill(0, H - bar, W, H, 0xFF000000);
        int ra = (int) ((age < 8 ? (8 - age) / 8.0F * 200 : 30 + 25 * Math.abs(Math.sin(age * 0.3))) * fade);
        g.fill(0, 0, W, H, argb(ra, 0xFF0000));
        for (int yy = age % 4; yy < H; yy += 4) g.fill(0, yy, W, yy + 1, argb((int) (40 * fade), 0x000000));
        int cx = W / 2, cy = H / 4 + 14;
        // expanding red rings
        for (int k = 0; k < 3; k++) {
            int r = (age * 6 + k * 70) % 260;
            int a = (int) ((1.0F - r / 260.0F) * 200 * fade);
            g.fill(cx - r, cy - r, cx + r, cy - r + 2, argb(a, 0xFF2020));
            g.fill(cx - r, cy + r - 2, cx + r, cy + r, argb(a, 0xFF2020));
            g.fill(cx - r, cy - r, cx - r + 2, cy + r, argb(a, 0xFF2020));
            g.fill(cx + r - 2, cy - r, cx + r, cy + r, argb(a, 0xFF2020));
        }
        // the play button, bouncing
        float bounce = 1.0F + (float) Math.max(0, Math.sin(age * 0.5)) * 0.12F * (age < 100 ? 1 : 0);
        float grow = ease(age / 12.0F) * bounce;
        int bw = (int) (74 * grow), bh = (int) (52 * grow);
        g.fill(cx - bw / 2, cy - bh / 2 + 3, cx + bw / 2, cy + bh / 2 - 3, argb((int) (255 * fade), 0xFF0000));
        g.fill(cx - bw / 2 + 3, cy - bh / 2, cx + bw / 2 - 3, cy + bh / 2, argb((int) (255 * fade), 0xFF0000));
        int th = bh / 2, tw = (int) (th * 0.9F);
        for (int c = 0; c < tw; c++) {
            int hh = (int) ((1.0F - c / (float) Math.max(1, tw)) * th / 2);
            g.fill(cx - tw / 3 + c, cy - hh, cx - tw / 3 + c + 1, cy + hh, argb((int) (255 * fade), 0xFFFFFF));
        }
        // glitch title: red / cyan / white copies that jump around
        int j = age % 7 < 2 ? 3 + RNG.nextInt(4) : 1;
        String title = f.title();
        big(g, mc, title, cx - j, cy + 42, 2.5F, argb((int) (230 * fade), 0xFF0000));
        big(g, mc, title, cx + j, cy + 42, 2.5F, argb((int) (230 * fade), 0x00FFFF));
        big(g, mc, title, cx, cy + 42, 2.5F, argb((int) (255 * fade), 0xFFFFFF));
        big(g, mc, f.name(), cx, cy + 70, 1.4F, argb((int) (255 * fade), 0xFFC0C0));
    }

    // ------------------------------------------------------------------ daily profit goal: money, green and gold

    private static void tickGoal(Minecraft mc, LocalPlayer p) {
        double x = p.getX(), y = p.getY(), z = p.getZ();
        if (age == 0) {
            mc.level.addParticle(ParticleTypes.EXPLOSION_EMITTER, x, y + 1, z, 0, 0, 0);
            burst(mc, ParticleTypes.TOTEM_OF_UNDYING, x, y + 1, z, 160, 0.7);
            burst(mc, ParticleTypes.HAPPY_VILLAGER, x, y + 1, z, 100, 0.5);
            burst(mc, ParticleTypes.END_ROD, x, y + 1, z, 60, 0.3);
        }
        // coin counting sounds, rising
        if (age >= 10 && age <= 70 && age % 10 == 0) sound(mc, SoundEvents.EXPERIENCE_ORB_PICKUP, 0.7F + (age - 10) / 60.0F * 1.3F);
        if (age == 75) sound(mc, SoundEvents.PLAYER_LEVELUP, 1.0F);
        // money fountain
        if (age < 120) {
            for (int i = 0; i < n(7); i++) {
                mc.level.addParticle(RNG.nextBoolean() ? ParticleTypes.TOTEM_OF_UNDYING : ParticleTypes.HAPPY_VILLAGER,
                        x, y + 0.6, z, (RNG.nextDouble() - 0.5) * 0.5, 0.55 + RNG.nextDouble() * 0.3, (RNG.nextDouble() - 0.5) * 0.5);
            }
        }
        // two rising spirals
        if (age < 140) {
            for (int k = 0; k < 2; k++) {
                double a = age * 0.45 + k * Math.PI;
                double yy = y + (age * 0.07) % 7;
                mc.level.addParticle(k == 0 ? ParticleTypes.HAPPY_VILLAGER : ParticleTypes.END_ROD, x + Math.cos(a) * 1.8, yy, z + Math.sin(a) * 1.8, 0, 0.03, 0);
            }
        }
        // shock rings
        if (age % 16 == 4 && age < 120) {
            ringAt(mc, ParticleTypes.HAPPY_VILLAGER, x, y + 0.2, z, 44, 1.0, 0.3);
            ringAt(mc, ParticleTypes.TOTEM_OF_UNDYING, x, y + 1.0, z, 30, 0.8, 0.22);
        }
        // fireworks around you
        if (age >= 20 && age % 25 == 20 && age < 150) {
            sound(mc, SoundEvents.FIREWORK_ROCKET_BLAST, 0.8F + RNG.nextFloat() * 0.5F);
            for (int b = 0; b < 3; b++) {
                double a = RNG.nextDouble() * Math.PI * 2, r = 3 + RNG.nextDouble() * 4;
                burst(mc, ParticleTypes.FIREWORK, x + Math.cos(a) * r, y + 3 + RNG.nextDouble() * 3, z + Math.sin(a) * r, 40, 0.35);
                burst(mc, ParticleTypes.TOTEM_OF_UNDYING, x + Math.cos(a) * r, y + 3 + RNG.nextDouble() * 3, z + Math.sin(a) * r, 18, 0.25);
            }
        }
        // bill rain from above
        if (age < 140) {
            for (int i = 0; i < n(6); i++) {
                mc.level.addParticle(ParticleTypes.HAPPY_VILLAGER, x + (RNG.nextDouble() - 0.5) * 12, y + 7 + RNG.nextDouble() * 3,
                        z + (RNG.nextDouble() - 0.5) * 12, 0, -0.18, 0);
            }
        }
    }

    private static void hudGoal(GuiGraphics g, Minecraft mc, Fx f, int W, int H) {
        float fade = fadeOut();
        // gold flash at the start, then a green glow that breathes
        if (age < 7) g.fill(0, 0, W, H, argb((int) ((7 - age) / 7.0F * 200), 0xFFE066));
        g.fill(0, 0, W, H, argb((int) ((22 + 16 * Math.abs(Math.sin(age * 0.12))) * fade), 0x30E070));
        // frame of gold and green blocks that run around the screen
        int seg = 20;
        for (int i = 0; i <= W / seg; i++) {
            int c = argb((int) (230 * fade), (i + age / 3) % 2 == 0 ? 0xFFD166 : 0x3DDC84);
            g.fill(i * seg, 0, i * seg + seg - 2, 5, c);
            g.fill(W - (i + 1) * seg, H - 5, W - i * seg - 2, H, c);
        }
        // money rain: green notes with a gold seal, and coins
        for (int i = 0; i < 46; i++) {
            int cx = (int) ((i * 6151L + 29) % W) + (int) (Math.sin(age * 0.07 + i) * 16);
            int cy = (int) ((age * (3 + i % 3) + i * 113L) % (H + 30)) - 15;
            if (i % 3 == 0) {
                g.fill(cx, cy, cx + 13, cy + 7, argb((int) (235 * fade), 0x1E7A3C));
                g.fill(cx + 1, cy + 1, cx + 12, cy + 6, argb((int) (235 * fade), 0x3DDC84));
                g.fill(cx + 5, cy + 2, cx + 8, cy + 5, argb((int) (235 * fade), 0xFFD166));
            } else {
                int d = 4 + i % 3;
                g.fill(cx, cy, cx + d + 2, cy + d + 2, argb((int) (255 * fade), 0xB8860B));
                g.fill(cx + 1, cy + 1, cx + d + 1, cy + d + 1, argb((int) (255 * fade), 0xFFD700));
            }
        }
        // sparkles
        for (int i = 0; i < 24; i++) {
            if ((age + i * 7) % 18 > 4) continue;
            int sx = (int) ((i * 3571L + 11) % W), sy = (int) ((i * 2713L + 5) % H);
            g.fill(sx - 3, sy, sx + 4, sy + 1, argb((int) (255 * fade), 0xFFFFFF));
            g.fill(sx, sy - 3, sx + 1, sy + 4, argb((int) (255 * fade), 0xFFFFFF));
        }
        // banner
        float p = ease(age / 10.0F);
        int by = (int) (-70 + (H / 4 - 16 + 70) * p);
        g.fill(0, by, W, by + 76, argb((int) (200 * fade), 0x04140A));
        g.fill(0, by, W, by + 2, argb((int) (255 * fade), 0xFFD166));
        g.fill(0, by + 74, W, by + 76, argb((int) (255 * fade), 0x3DDC84));
        // title with a shine that sweeps over the letters
        String title = f.title();
        float sc = (2.4F + (age % 12 < 3 ? 0.25F : 0.0F)) * fxScale();
        g.pose().pushMatrix();
        g.pose().translate((float) W / 2, (float) by + 8);
        g.pose().scale(sc, sc);
        int total = Ui.hw(mc.font, title);
        int lx = -total / 2;
        double sweep = (age * 0.6) % (title.length() + 12) - 6;
        for (int i = 0; i < title.length(); i++) {
            String s = String.valueOf(title.charAt(i));
            double d = Math.abs(i - sweep);
            int col = d < 1.5 ? 0xFFFFFFFF : d < 3 ? 0xFFFFF0A0 : 0xFFFFC83D;
            int bob = (int) Math.round(Math.sin(age * 0.3 + i * 0.5) * 1.5);
            Ui.htext(g, mc.font, s, lx, bob, argb((int) (255 * fade), col));
            lx += Ui.hw(mc.font, s);
        }
        g.pose().popMatrix();
        // counting up profit and the sub line
        double goal = Math.max(1, f.viewers());
        double shown = goal * ease(Math.min(1.0F, age / 70.0F));
        big(g, mc, "+" + PayFx.fmt(shown), W / 2, by + 36, 1.8F, argb((int) (255 * fade), age >= 70 ? 0x66FF99 : 0xFFFFFF));
        big(g, mc, f.name(), W / 2, by + 58, 1.0F, argb((int) (255 * fade), 0xFFE9A8));
    }

    // ------------------------------------------------------------------ follower goal: charge-up, supernova, rainbow rays

    private static final int CHARGE = 35;

    private static void tickBigGoal(Minecraft mc, LocalPlayer p) {
        double x = p.getX(), y = p.getY(), z = p.getZ();
        if (age == 0) sound(mc, SoundEvents.LIGHTNING_BOLT_THUNDER, 0.6F);
        if (age < CHARGE) {
            // everything is sucked into you
            for (int i = 0; i < n(14); i++) {
                double a = RNG.nextDouble() * Math.PI * 2, r = 5 + RNG.nextDouble() * 3, h = RNG.nextDouble() * 4;
                double px = x + Math.cos(a) * r, pz = z + Math.sin(a) * r;
                mc.level.addParticle(i % 2 == 0 ? ParticleTypes.END_ROD : ParticleTypes.WITCH, px, y + h, pz,
                        -Math.cos(a) * 0.3, (1.0 - h) * 0.05, -Math.sin(a) * 0.3);
            }
            if (age % 7 == 0) sound(mc, SoundEvents.EXPERIENCE_ORB_PICKUP, 0.6F + age / 35.0F * 1.4F);
            return;
        }
        int t = age - CHARGE;
        if (t == 0) {
            sound(mc, SoundEvents.TOTEM_USE, 1.3F);
            sound(mc, SoundEvents.LIGHTNING_BOLT_THUNDER, 1.4F);
            sound(mc, SoundEvents.FIREWORK_ROCKET_BLAST, 0.8F);
            mc.level.addParticle(ParticleTypes.EXPLOSION_EMITTER, x, y + 1, z, 0, 0, 0);
            burst(mc, ParticleTypes.END_ROD, x, y + 1.2, z, 220, 0.9);
            burst(mc, ParticleTypes.TOTEM_OF_UNDYING, x, y + 1.2, z, 220, 0.8);
            burst(mc, ParticleTypes.FIREWORK, x, y + 1.2, z, 160, 0.7);
            burst(mc, ParticleTypes.FLAME, x, y + 1.2, z, 140, 0.6);
            burst(mc, ParticleTypes.HEART, x, y + 1.2, z, 70, 0.5);
            burst(mc, ParticleTypes.ELECTRIC_SPARK, x, y + 1.2, z, 120, 0.9);
        }
        // light pillar into the sky
        if (t < 150) {
            for (double yy = 0; yy < 18; yy += 0.8) {
                mc.level.addParticle(ParticleTypes.END_ROD, x + (RNG.nextDouble() - 0.5) * 0.4, y + yy, z + (RNG.nextDouble() - 0.5) * 0.4, 0, 0.1, 0);
            }
        }
        // three rainbow-ish spirals
        if (t < 170) {
            for (int k = 0; k < 4; k++) {
                double a = t * 0.5 + k * Math.PI / 2;
                double r = 2.2 + 0.8 * Math.sin(t * 0.1);
                double yy = y + (t * 0.09 + k * 1.7) % 9;
                ParticleOptions o = k == 0 ? ParticleTypes.WITCH : k == 1 ? ParticleTypes.HAPPY_VILLAGER : k == 2 ? ParticleTypes.TOTEM_OF_UNDYING : ParticleTypes.FLAME;
                mc.level.addParticle(o, x + Math.cos(a) * r, yy, z + Math.sin(a) * r, 0, 0.04, 0);
            }
        }
        // shock rings
        if (t % 14 == 6 && t < 140) {
            ringAt(mc, ParticleTypes.END_ROD, x, y + 0.2, z, 56, 1.0, 0.4);
            ringAt(mc, ParticleTypes.ELECTRIC_SPARK, x, y + 1.0, z, 40, 0.8, 0.3);
            ringAt(mc, ParticleTypes.TOTEM_OF_UNDYING, x, y + 2.0, z, 30, 0.8, 0.25);
        }
        // firework barrage
        if (t % 10 == 5 && t < 160) {
            sound(mc, SoundEvents.FIREWORK_ROCKET_BLAST, 0.8F + RNG.nextFloat() * 0.6F);
            for (int b = 0; b < 3; b++) {
                double a = RNG.nextDouble() * Math.PI * 2, r = 2 + RNG.nextDouble() * 7;
                burst(mc, ParticleTypes.FIREWORK, x + Math.cos(a) * r, y + 3 + RNG.nextDouble() * 5, z + Math.sin(a) * r, 40, 0.4);
            }
        }
        // lightning ring
        if (t % 20 == 8 && t < 140) {
            sound(mc, SoundEvents.LIGHTNING_BOLT_THUNDER, 1.0F + RNG.nextFloat() * 0.4F);
            for (int b = 0; b < 6; b++) {
                double a = b * Math.PI / 3 + RNG.nextDouble() * 0.4, r = 5 + RNG.nextDouble() * 3;
                double lx = x + Math.cos(a) * r, lz = z + Math.sin(a) * r;
                for (double yy = 0; yy < 16; yy += 0.6) mc.level.addParticle(ParticleTypes.ELECTRIC_SPARK, lx + (RNG.nextDouble() - 0.5) * 0.4, y + yy, lz + (RNG.nextDouble() - 0.5) * 0.4, 0, 0, 0);
            }
        }
        if (t == 60) sound(mc, SoundEvents.PLAYER_LEVELUP, 1.0F);
        // confetti rain
        if (t < 170) {
            for (int i = 0; i < n(12); i++) {
                mc.level.addParticle(RNG.nextBoolean() ? ParticleTypes.TOTEM_OF_UNDYING : ParticleTypes.FIREWORK,
                        x + (RNG.nextDouble() - 0.5) * 14, y + 8 + RNG.nextDouble() * 3, z + (RNG.nextDouble() - 0.5) * 14, 0, -0.22, 0);
            }
        }
    }

    private static void hudBigGoal(GuiGraphics g, Minecraft mc, Fx f, int W, int H) {
        float fade = fadeOut();
        int cx = W / 2, cy = H / 3;
        boolean charge = age < CHARGE;
        // darkness while charging, then a white-out
        if (charge) g.fill(0, 0, W, H, argb((int) (150.0 * age / CHARGE), 0x000010));
        int t = age - CHARGE;
        if (t >= 0 && t < 14) g.fill(0, 0, W, H, argb((int) ((14 - t) / 14.0F * 255), 0xFFFFFF));
        if (!charge) g.fill(0, 0, W, H, argb((int) ((age % 6 < 3 ? 34 : 14) * fade), rainbow(age * 0.03F)));
        // rotating rays from the middle, growing while charging
        int len = charge ? 30 + age * 6 : 250;
        for (int k = 0; k < 12; k++) {
            double a = age * 0.035 + k * Math.PI / 6;
            int col = rainbow(k / 12.0F + age * 0.02F);
            for (int r = 18; r < len; r += 6) {
                int px = cx + (int) (Math.cos(a) * r), py = cy + (int) (Math.sin(a) * r * 0.62);
                int al = (int) ((charge ? 150 : 200) * (1.0F - (float) r / (len + 10)) * fade);
                g.fill(px, py, px + 3, py + 3, argb(al, col));
            }
        }
        // expanding rainbow rings
        if (!charge) {
            for (int k = 0; k < 4; k++) {
                int r = (t * 7 + k * 60) % 300;
                int a = (int) ((1.0F - r / 300.0F) * 210 * fade);
                int c = rainbow(k * 0.25F + age * 0.03F);
                g.fill(cx - r, cy - r, cx + r, cy - r + 2, argb(a, c));
                g.fill(cx - r, cy + r - 2, cx + r, cy + r, argb(a, c));
                g.fill(cx - r, cy - r, cx - r + 2, cy + r, argb(a, c));
                g.fill(cx + r - 2, cy - r, cx + r, cy + r, argb(a, c));
            }
        }
        // rainbow frame
        int seg = 22;
        for (int i = 0; i <= W / seg; i++) {
            int c = argb((int) (220 * fade), rainbow(i * 0.06F + age * 0.06F));
            g.fill(i * seg, 0, i * seg + seg - 2, 7, c);
            g.fill(W - (i + 1) * seg, H - 7, W - i * seg - 2, H, c);
        }
        for (int i = 0; i <= H / seg; i++) {
            int c = argb((int) (220 * fade), rainbow(i * 0.06F + age * 0.06F + 0.5F));
            g.fill(W - 7, i * seg, W, i * seg + seg - 2, c);
            g.fill(0, H - (i + 1) * seg, 7, H - i * seg - 2, c);
        }
        // dense confetti + gold coins after the explosion
        if (!charge) {
            for (int i = 0; i < 140; i++) {
                int px = (int) ((i * 7919L + 13) % W) + (int) (Math.sin(age * 0.1 + i) * 14);
                int py = (int) ((age * (3 + i % 4) + i * 131L) % (H + 20)) - 10;
                int sz = 2 + i % 3;
                g.fill(px, py, px + sz, py + sz + 2, argb((int) (230 * fade), rainbow(i * 0.11F + age * 0.04F)));
            }
        }
        // title slams in from huge
        if (!charge) {
            float sc = (t < 8 ? 9.0F - 5.5F * ease(t / 8.0F) : 3.5F + (age % 10 < 3 ? 0.4F : 0.0F)) * fxScale();
            String title = f.title();
            int shake = t < 20 ? 3 : 1;
            g.pose().pushMatrix();
            g.pose().translate((float) cx + RNG.nextInt(shake * 2 + 1) - shake, (float) cy - 20 + RNG.nextInt(shake * 2 + 1) - shake);
            g.pose().scale(sc, sc);
            int total = Ui.hw(mc.font, title);
            int lx = -total / 2;
            for (int i = 0; i < title.length(); i++) {
                String s = String.valueOf(title.charAt(i));
                int bob = (int) Math.round(Math.sin(age * 0.4 + i * 0.7) * 2);
                Ui.htext(g, mc.font, s, lx, bob, 0xFF000000 | rainbow(i * 0.08F + age * 0.07F));
                lx += Ui.hw(mc.font, s);
            }
            g.pose().popMatrix();
            // followers counter, pulsing
            float pulse = 1.0F + (age % 14 < 4 ? 0.15F : 0.0F);
            big(g, mc, f.name(), cx, cy + 40, 2.0F * pulse, argb((int) (255 * fade), 0xFFFFFF));
            big(g, mc, "NEW MILESTONE!", cx, cy + 66, 1.3F, argb((int) (255 * fade), rainbow(age * 0.05F)));
        } else {
            big(g, mc, "...", cx, cy, 3.0F, argb(255, 0xFFFFFF));
        }
    }
}

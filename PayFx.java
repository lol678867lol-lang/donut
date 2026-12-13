package de.payfx;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

import java.util.Locale;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PayFX: Wenn dir jemand Geld bezahlt, gibt es einen Effekt - je nach Betrag.
 *   bis 500k      kein Effekt
 *   501k - 5m     kleiner Effekt
 *   5m - 25m      mittlerer Effekt
 *   25m - 250m    grosser Effekt
 *   250m - 1b     sehr grosser Effekt
 *   ueber 1b      verrueckter Effekt
 * Befehle: /payfx test <betrag>, /payfx debug, /payfx regex [muster], /payfx reset
 */
public class PayFx implements ClientModInitializer {
    enum Tier {
        NONE(0), SMALL(40), MEDIUM(80), LARGE(140), HUGE(240), CRAZY(400);
        final int ticks;
        Tier(int t) { ticks = t; }
    }

    private static Pattern pattern = Pattern.compile(Cfg.DEFAULT_REGEX);
    static boolean debug;
    static boolean learn;
    static boolean learnExpense;
    private static Pattern expensePattern;
    private static final Random RNG = new Random();

    // laufender Effekt
    private static Tier tier = Tier.NONE;
    private static int age;
    private static String payer = "";
    private static double amount;

    // ------------------------------------------------------------------ Betrag und Stufe

    static Tier tierOf(double a) {
        if (a <= Cfg.tiers[0]) return Tier.NONE;
        if (a <= Cfg.tiers[1]) return Tier.SMALL;
        if (a <= Cfg.tiers[2]) return Tier.MEDIUM;
        if (a <= Cfg.tiers[3]) return Tier.LARGE;
        if (a <= Cfg.tiers[4]) return Tier.HUGE;
        return Tier.CRAZY;
    }

    static double parse(String num, String suffix) {
        String n = num.replace(",", "");
        while (n.endsWith(".")) n = n.substring(0, n.length() - 1);
        if (n.isEmpty()) return -1;
        double v;
        try {
            v = Double.parseDouble(n);
        } catch (NumberFormatException e) {
            return -1;
        }
        switch (suffix.toLowerCase(Locale.ROOT)) {
            case "k": return v * 1e3;
            case "m": return v * 1e6;
            case "b": return v * 1e9;
            case "t": return v * 1e12;
            default: return v;
        }
    }

    /** "5m", "250k", "1.5b", "$30m" or "1200000" -> number, -1 on error. */
    static double parseAmount(String raw) {
        String s = raw.toLowerCase(Locale.ROOT).replace("$", "").trim();
        if (s.isEmpty()) return -1;
        String suffix = s.substring(s.length() - 1);
        if (suffix.length() == 1 && "kmbt".contains(suffix)) return parse(s.substring(0, s.length() - 1), suffix);
        return parse(s, "");
    }

    static String fmtSigned(double v) {
        return (v < 0 ? "-" : "+") + fmt(Math.abs(v));
    }

    static String fmt(double a) {
        if (a >= 1e12) return String.format(Locale.ROOT, "$%.2fT", a / 1e12);
        if (a >= 1e9) return String.format(Locale.ROOT, "$%.2fB", a / 1e9);
        if (a >= 1e6) return String.format(Locale.ROOT, "$%.2fM", a / 1e6);
        if (a >= 1e3) return String.format(Locale.ROOT, "$%.1fK", a / 1e3);
        return String.format(Locale.ROOT, "$%.0f", a);
    }

    // ------------------------------------------------------------------ Nachrichten

    /** Muster setzen (aus dem Menue). false = ungueltig. */
    static boolean setRegex(String r) {
        try {
            pattern = Pattern.compile(r);
            Cfg.regex = r;
            Cfg.save();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** /payfx <root> add|remove <name> | list  for a set of lower-case names. */
    private static LiteralArgumentBuilder<FabricClientCommandSource> nameList(String root, java.util.Set<String> set, String what) {
        return ClientCommandManager.literal(root)
            .then(ClientCommandManager.literal("add")
                .then(ClientCommandManager.argument("name", StringArgumentType.word()).executes(ctx -> {
                    set.add(StringArgumentType.getString(ctx, "name").toLowerCase(Locale.ROOT));
                    Cfg.save();
                    ctx.getSource().sendFeedback(Component.literal(what + ": added " + StringArgumentType.getString(ctx, "name")));
                    return 1;
                })))
            .then(ClientCommandManager.literal("remove")
                .then(ClientCommandManager.argument("name", StringArgumentType.word()).executes(ctx -> {
                    boolean ok = set.remove(StringArgumentType.getString(ctx, "name").toLowerCase(Locale.ROOT));
                    Cfg.save();
                    ctx.getSource().sendFeedback(Component.literal(ok ? what + ": removed" : "Not in the list."));
                    return 1;
                })))
            .then(ClientCommandManager.literal("list").executes(ctx -> {
                ctx.getSource().sendFeedback(Component.literal(what + ": " + (set.isEmpty() ? "(empty)" : String.join(", ", set))));
                return 1;
            }));
    }

    static void say(Minecraft mc, String s) {
        if (mc.player != null) mc.player.displayClientMessage(Component.literal("[PayFX] " + s), false);
    }

    private static String lastText = "";
    private static long lastAt;

    private static void onMessage(String text) {
        if (Stealth.on) return;
        Minecraft mc = Minecraft.getInstance();
        // The same message can arrive twice (chat + action bar) - only count it once
        long now = System.currentTimeMillis();
        if (text.equals(lastText) && now - lastAt < 1500) return;
        lastText = text;
        lastAt = now;
        if (debug && (text.contains("$") || text.toLowerCase(Locale.ROOT).contains("pay"))) say(mc, "Message: " + text);
        if (learn && text.contains("$")) {
            learnFrom(mc, text);
            return;
        }
        if (expensePattern != null) {
            Matcher em = expensePattern.matcher(text);
            if (em.find()) {
                try {
                    double ea = parse(em.group("num"), em.group("suf") == null ? "" : em.group("suf"));
                    String en = "?";
                    try {
                        en = em.group("name");
                    } catch (IllegalArgumentException ignored) {
                    }
                    if (ea > 0 && !Guard.isEchoOfOwnPay(ea) && Cfg.countPay) History.add(en == null ? "?" : en, ea, false);
                } catch (IllegalArgumentException ignored) {
                }
                return;
            }
        }
        Matcher m = pattern.matcher(text);
        if (!m.find()) {
            if (Cfg.countAll) Extras.countAll(mc, text, debug);
            return;
        }
        String who, num, suf;
        try {
            who = m.group("name");
            num = m.group("num");
            suf = m.group("suf");
        } catch (IllegalArgumentException e) {
            if (m.groupCount() < 3) return;
            who = m.group(1);
            num = m.group(2);
            suf = m.group(3);
        }
        if (who == null || num == null) return;
        double a = parse(num, suf == null ? "" : suf);
        if (a < 0) return;
        if (Cfg.ignored.contains(who.toLowerCase(Locale.ROOT))) return;
        History.Entry big = History.biggest();
        boolean newRecord = Cfg.recordAlert && big != null && a > big.amount() && History.incomeCount() >= 3;
        if (Cfg.countPay) History.add(who, a, true);
        Auction.pay(who, a);
        Mods.check(mc, who, a);
        if (Cfg.effects) trigger(mc, who, a);
        if (newRecord) say(mc, "NEW RECORD! " + who + " paid " + fmt(a) + " - your biggest payment so far (before: " + fmt(big.amount()) + ").");
    }

    private static final java.util.Set<String> STOP = java.util.Set.of("paid", "sent", "gave", "you", "your", "received", "from", "has", "have",
            "the", "to", "payed", "pay", "money", "of", "and", "was", "were", "just", "got", "get", "new", "player");

    /** Lernmodus: aus einer echten Zahlungsnachricht ein Muster bauen. */
    private static void learnFrom(Minecraft mc, String text) {
        Matcher am = Pattern.compile("\\$\\s*([\\d.,]+)\\s*([kmbtKMBT]?)").matcher(text);
        if (!am.find()) return;
        Matcher nm = Pattern.compile("\\b\\w{3,16}\\b").matcher(text);
        int ns = -1, ne = -1;
        boolean after = text.toLowerCase(Locale.ROOT).matches("^\\W*you\\b.*") || text.toLowerCase(Locale.ROOT).contains(" from ");
        while (nm.find()) {
            String w = nm.group().toLowerCase(Locale.ROOT);
            if (STOP.contains(w) || w.matches("[\\d.,]+[kmbt]?")) continue;
            boolean isAfter = nm.start() > am.end();
            if (after != isAfter) continue;
            ns = nm.start();
            ne = nm.end();
            break;
        }
        if (ns < 0) {
            say(mc, "Could not detect the name. Message: " + text);
            learn = false;
            return;
        }
        String nameRx = "(?<name>\\w{3,16})";
        String amtRx = "\\$\\s*(?<num>[\\d.,]+)\\s*(?<suf>[kmbtKMBT]?)";
        String rx;
        if (ne <= am.start()) {
            rx = nameRx + Pattern.quote(text.substring(ne, am.start())) + amtRx;
        } else {
            rx = amtRx + Pattern.quote(text.substring(am.end(), ns)) + nameRx;
        }
        try {
            if (learnExpense) {
                expensePattern = Pattern.compile(rx);
                Cfg.expenseRegex = rx;
            } else {
                pattern = Pattern.compile(rx);
                Cfg.regex = rx;
            }
            Cfg.save();
            learn = false;
            say(mc, "Learned! Name '" + text.substring(ns, ne) + "', amount '" + am.group(1) + am.group(2) + "'. "
                    + (learnExpense ? "Messages like this now count as an expense." : "Pattern saved."));
        } catch (Exception e) {
            say(mc, "Learning failed: " + e.getMessage());
            learn = false;
        }
    }

    private static final java.util.ArrayDeque<Object[]> QUEUE = new java.util.ArrayDeque<>();

    static void trigger(Minecraft mc, String who, double a) {
        Tier t = tierOf(a);
        if (Cfg.vips.contains(who.toLowerCase(Locale.ROOT)) && t.ordinal() < Tier.MEDIUM.ordinal() && a > 0) t = Tier.MEDIUM;
        if (debug) say(mc, "Payment detected: " + who + " " + fmt(a) + " -> " + t);
        if (t == Tier.NONE || mc.player == null || !Cfg.tierOn[t.ordinal() - 1]) return;
        // An effect is still running: a bigger one takes over, a smaller one waits its turn
        if (tier != Tier.NONE) {
            if (t.ordinal() > tier.ordinal()) {
                start(mc, who, a, t);
            } else if (QUEUE.size() < 8) {
                QUEUE.add(new Object[]{who, a});
            }
            return;
        }
        start(mc, who, a, t);
    }

    private static void start(Minecraft mc, String who, double a, Tier t) {
        tier = t;
        age = 0;
        payer = who;
        amount = a;
        sound(mc, t == Tier.SMALL ? SoundEvents.EXPERIENCE_ORB_PICKUP : SoundEvents.PLAYER_LEVELUP, 1.0F);
        MoneyFx.start(t.ordinal(), t.ticks, a, who);
        mc.gui.setTimes(5, Math.min(60, t.ticks / 2), 15);
        if (t != Tier.SMALL) {
            mc.gui.setSubtitle(Component.literal((Mods.isMod(who) ? "[" + Cfg.modTitle + "] " : Cfg.vips.contains(who.toLowerCase(Locale.ROOT)) ? "VIP " : "") + who + " paid you " + fmt(a)).withStyle(Style.EMPTY.withColor(0xFFE066)));
            mc.gui.setTitle(Component.literal(titleOf(t)).withStyle(Style.EMPTY.withColor(colorOf(t))));
        } else {
            // Action bar text is easily overwritten by the server, so also write it to the chat
            mc.gui.setOverlayMessage(Component.literal("+" + fmt(a) + " from " + who).withStyle(Style.EMPTY.withColor(0x66FF99)), false);
            say(mc, "+" + fmt(a) + " from " + who);
        }
    }

    private static String titleOf(Tier t) {
        switch (t) {
            case MEDIUM: return "PAYMENT!";
            case LARGE: return "BIG PAYMENT!";
            case HUGE: return "HUGE PAYMENT!!";
            default: return "JACKPOT!!!";
        }
    }

    private static int colorOf(Tier t) {
        switch (t) {
            case SMALL: return 0x66FF99;
            case MEDIUM: return 0xFFD166;
            case LARGE: return 0xFF9A3C;
            case HUGE: return 0x4DEEEA;
            default: return 0xFF4DFF;
        }
    }

    private static int hsv(float h) {
        float r = Math.max(0f, Math.min(1f, Math.abs(((h * 6f) % 6f) - 3f) - 1f));
        float g = Math.max(0f, Math.min(1f, 2f - Math.abs(((h * 6f) % 6f) - 2f)));
        float b = Math.max(0f, Math.min(1f, 2f - Math.abs(((h * 6f) % 6f) - 4f)));
        return ((int) (r * 255) << 16) | ((int) (g * 255) << 8) | (int) (b * 255);
    }

    private static void sound(Minecraft mc, SoundEvent s, float pitch) {
        if (!Cfg.sounds) return;
        mc.getSoundManager().play(SimpleSoundInstance.forUI(s, pitch));
    }

    private static void burst(Minecraft mc, ParticleOptions p, int n, double radius, double up, double speed) {
        LocalPlayer pl = mc.player;
        n = Math.max(1, Math.round((float) (n * Cfg.intensity)));
        for (int i = 0; i < n; i++) {
            double ang = RNG.nextDouble() * Math.PI * 2;
            double r = radius * (0.3 + RNG.nextDouble() * 0.7);
            mc.level.addParticle(p, pl.getX() + Math.cos(ang) * r, pl.getY() + up + RNG.nextDouble() * 2.0, pl.getZ() + Math.sin(ang) * r,
                    (RNG.nextDouble() - 0.5) * speed, RNG.nextDouble() * speed, (RNG.nextDouble() - 0.5) * speed);
        }
    }

    // centre of the black hole / solar system in the world
    private static double fxX, fxY, fxZ;
    private static final double[] PLANET_R = {2.8, 3.9, 5.2, 6.7, 8.6, 10.8};
    private static final ParticleOptions[] PLANET_P = {ParticleTypes.CRIT, ParticleTypes.WITCH, ParticleTypes.HAPPY_VILLAGER,
            ParticleTypes.FLAME, ParticleTypes.TOTEM_OF_UNDYING, ParticleTypes.SOUL_FIRE_FLAME};

    private static void setCenter(LocalPlayer p, double dist, double up) {
        double rad = Math.toRadians(p.getYRot());
        fxX = p.getX() - Math.sin(rad) * dist;
        fxY = p.getY() + up;
        fxZ = p.getZ() + Math.cos(rad) * dist;
    }

    private static double[] unit() {
        double x = RNG.nextGaussian(), y = RNG.nextGaussian(), z = RNG.nextGaussian();
        double l = Math.sqrt(x * x + y * y + z * z);
        if (l < 1e-6) return new double[]{0, 1, 0};
        return new double[]{x / l, y / l, z / l};
    }

    /** Particles flying out of a point in every direction. */
    private static void sphere(Minecraft mc, ParticleOptions o, double cx, double cy, double cz, int cnt, double speed) {
        cnt = n(cnt);
        for (int i = 0; i < cnt; i++) {
            double[] v = unit();
            double sp = speed * (0.5 + RNG.nextDouble() * 0.5);
            mc.level.addParticle(o, cx, cy, cz, v[0] * sp, v[1] * sp, v[2] * sp);
        }
    }

    private static double[] planetPos(int i, int t) {
        double a = t * (0.9 / PLANET_R[i]) + i * 1.05;
        return new double[]{fxX + Math.cos(a) * PLANET_R[i], fxY, fxZ + Math.sin(a) * PLANET_R[i]};
    }

    private static int n(int base) {
        return Math.max(1, Math.round((float) (base * Cfg.intensity)));
    }

    /** A meteor: a trail of fire falling diagonally from the sky and exploding on the ground near you. */
    private static void meteor(Minecraft mc, double x, double y, double z) {
        double ang = RNG.nextDouble() * Math.PI * 2, r = 5 + RNG.nextDouble() * 9;
        double tx = x + Math.cos(ang) * r, tz = z + Math.sin(ang) * r;
        double sx = tx + 9, sz = tz + 5;
        int steps = 26;
        for (int i = 0; i <= steps; i++) {
            double t = i / (double) steps;
            double px = sx + (tx - sx) * t, pz = sz + (tz - sz) * t, py = y + 28 - 28 * t;
            mc.level.addParticle(ParticleTypes.FLAME, px, py, pz, 0, -0.08, 0);
            if (i % 3 == 0) mc.level.addParticle(ParticleTypes.LARGE_SMOKE, px, py, pz, 0, 0.0, 0);
        }
        mc.level.addParticle(ParticleTypes.EXPLOSION_EMITTER, tx, y + 0.5, tz, 0, 0, 0);
    }

    /** Flat ring around any point that flies outwards. */
    private static void ringAt(Minecraft mc, ParticleOptions p, double cx, double cy, double cz, int n, double radius, double speed) {
        n = Math.max(8, Math.round((float) (n * Cfg.intensity)));
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n;
            mc.level.addParticle(p, cx + Math.cos(a) * radius, cy, cz + Math.sin(a) * radius, Math.cos(a) * speed, 0.02, Math.sin(a) * speed);
        }
    }

    /** Tall beam of light straight above the player. */
    private static void beam(Minecraft mc, ParticleOptions p, int height) {
        LocalPlayer pl = mc.player;
        for (double h = 0; h < height; h += 0.5) {
            mc.level.addParticle(p, pl.getX() + (RNG.nextDouble() - 0.5) * 0.4, pl.getY() + h, pl.getZ() + (RNG.nextDouble() - 0.5) * 0.4, 0, 0.12, 0);
        }
    }

    /** A zig-zag lightning bolt from the sky down to the ground at (x, z). */
    private static void bolt(Minecraft mc, double x, double y, double z) {
        double cx = x, cz = z;
        int steps = 34;
        for (int i = 0; i <= steps; i++) {
            double yy = y + 24 - i * (24.0 / steps);
            cx += (RNG.nextDouble() - 0.5) * 1.0;
            cz += (RNG.nextDouble() - 0.5) * 1.0;
            mc.level.addParticle(ParticleTypes.ELECTRIC_SPARK, cx, yy, cz, 0, 0, 0);
            if (i % 3 == 0) mc.level.addParticle(ParticleTypes.END_ROD, cx, yy, cz, 0, 0, 0);
        }
        mc.level.addParticle(ParticleTypes.EXPLOSION_EMITTER, cx, y + 0.5, cz, 0, 0, 0);
    }

    /** Particles falling from above (confetti / coin rain). */
    private static void rain(Minecraft mc, ParticleOptions p, int n, double radius, double height) {
        LocalPlayer pl = mc.player;
        n = Math.max(1, Math.round((float) (n * Cfg.intensity)));
        for (int i = 0; i < n; i++) {
            double ang = RNG.nextDouble() * Math.PI * 2;
            double r = radius * Math.sqrt(RNG.nextDouble());
            mc.level.addParticle(p, pl.getX() + Math.cos(ang) * r, pl.getY() + height + RNG.nextDouble(), pl.getZ() + Math.sin(ang) * r,
                    (RNG.nextDouble() - 0.5) * 0.05, -0.25 - RNG.nextDouble() * 0.15, (RNG.nextDouble() - 0.5) * 0.05);
        }
    }

    /** Flat ring that flies outwards (shockwave). */
    private static void ring(Minecraft mc, ParticleOptions p, int n, double radius, double y, double speed) {
        LocalPlayer pl = mc.player;
        n = Math.max(8, Math.round((float) (n * Cfg.intensity)));
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n;
            mc.level.addParticle(p, pl.getX() + Math.cos(a) * radius, pl.getY() + y, pl.getZ() + Math.sin(a) * radius,
                    Math.cos(a) * speed, 0.01, Math.sin(a) * speed);
        }
    }

    /** Tall pillars of light around the player, with a firework burst on top. */
    private static void pillars(Minecraft mc, ParticleOptions p, int count, double radius, int heightBlocks) {
        LocalPlayer pl = mc.player;
        count = Math.max(1, Math.round((float) (count * Cfg.intensity)));
        for (int k = 0; k < count; k++) {
            double ang = RNG.nextDouble() * Math.PI * 2;
            double r = radius * (0.6 + RNG.nextDouble() * 0.4);
            double px = pl.getX() + Math.cos(ang) * r, pz = pl.getZ() + Math.sin(ang) * r;
            for (int h = 0; h < heightBlocks; h++) {
                mc.level.addParticle(p, px, pl.getY() + h, pz, 0, 0.05, 0);
            }
            mc.level.addParticle(ParticleTypes.FIREWORK, px, pl.getY() + heightBlocks, pz, 0, 0.1, 0);
            mc.level.addParticle(ParticleTypes.FIREWORK, px, pl.getY() + heightBlocks, pz, 0.1, 0.05, 0.1);
            mc.level.addParticle(ParticleTypes.FIREWORK, px, pl.getY() + heightBlocks, pz, -0.1, 0.05, -0.1);
        }
    }

    // ------------------------------------------------------------------ Effekte pro Tick

    private static int goalTicks;

    private static volatile boolean welcomePending = true;

    /** Short money summary in chat, shown once after joining a world. */
    private static void welcome(Minecraft mc) {
        welcomePending = false;
        if (!Cfg.joinSummary) return;
        long day = History.startOfToday();
        double today = History.net(day);
        say(mc, "Today: " + fmtSigned(today) + "   |   all time: " + fmtSigned(History.net(0))
                + "   |   tax paid today: " + fmt(History.tax(day)));
        if (Cfg.goal > 0) say(mc, "Goal: " + fmt(Cfg.goal) + "  (open the statistics with Y)");
    }

    private static void tick(Minecraft mc) {
        if (Stealth.on) return;
        if (welcomePending && mc.player != null && mc.level != null) welcome(mc);
        Auction.tick(mc);
        Extras.tick(mc);
        if (++goalTicks >= 20) {
            goalTicks = 0;
            History.checkGoal(mc);
        }
        if (tier == Tier.NONE || mc.player == null || mc.level == null) return;
        age++;
        if (age > tier.ticks) {
            tier = Tier.NONE;
            MoneyFx.end();
            Object[] next = QUEUE.poll();
            if (next != null) trigger(mc, (String) next[0], (Double) next[1]);
            return;
        }
        LocalPlayer p = mc.player;
        MoneyFx.tick(mc, tier.ordinal(), age, tier.ticks);
        if (tier.ordinal() >= Tier.LARGE.ordinal()) {
            double ang = age * 0.45;
            for (int k = 0; k < 2; k++) {
                double a = ang + k * Math.PI;
                mc.level.addParticle(ParticleTypes.END_ROD, p.getX() + Math.cos(a) * 1.4, p.getY() + (age % 40) / 40.0 * 2.2,
                        p.getZ() + Math.sin(a) * 1.4, 0, 0.02, 0);
            }
            if (age % 20 == 0) {
                for (int i = 0; i < 24; i++) {
                    double a = i * Math.PI / 12.0;
                    double r = 0.6 + age / 8.0;
                    mc.level.addParticle(ParticleTypes.FIREWORK, p.getX() + Math.cos(a) * r, p.getY() + 0.2, p.getZ() + Math.sin(a) * r,
                            Math.cos(a) * 0.1, 0.02, Math.sin(a) * 0.1);
                }
            }
        }
        if (tier.ordinal() >= Tier.MEDIUM.ordinal()) {
            // coin chimes with rising pitch
            if (age == 1 || age == 4 || age == 7 || age == 10) {
                sound(mc, SoundEvents.EXPERIENCE_ORB_PICKUP, 0.8F + (age / 3) * 0.2F);
            }
            // shockwave rings
            if (age == 1 || age == 8 || age == 15) {
                ring(mc, ParticleTypes.ELECTRIC_SPARK, 36, 0.8 + age * 0.12, 0.3, 0.12 + tier.ordinal() * 0.03);
            }
            // confetti rain
            if (age % 2 == 0 && age < tier.ticks - 20) {
                rain(mc, ParticleTypes.TOTEM_OF_UNDYING, tier.ordinal() * 2 - 2, 3.5, 4.0);
            }
            if (tier == Tier.HUGE && age % 25 == 5) pillars(mc, ParticleTypes.SOUL_FIRE_FLAME, 3, 4.0, 9);
            if (tier == Tier.CRAZY && age % 10 == 5) pillars(mc, ParticleTypes.END_ROD, 4, 6.0, 12);
        }
        switch (tier) {
            case SMALL:
                if (age % 4 == 0) burst(mc, ParticleTypes.HAPPY_VILLAGER, 4, 1.2, 0.2, 0.1);
                break;
            case MEDIUM:
                if (age == 1) sound(mc, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0F);
                if (age % 2 == 0) burst(mc, ParticleTypes.TOTEM_OF_UNDYING, 6, 1.5, 0.2, 0.4);
                break;
            case LARGE:
                // BLACK HOLE: a dark core opens in front of you and swallows everything, then collapses in a flash
                if (age <= 1) setCenter(p, 8.0, 3.0);
                if (age == 1) sound(mc, SoundEvents.LIGHTNING_BOLT_THUNDER, 0.5F);
                if (age == 1) sound(mc, SoundEvents.TOTEM_USE, 0.5F);
                if (age % 40 == 20) sound(mc, SoundEvents.LIGHTNING_BOLT_THUNDER, 0.5F);
                if (age < 104) {
                    double grow = Math.min(1.0, age / 20.0);
                    // black core
                    for (int i = 0; i < 6; i++) {
                        mc.level.addParticle(ParticleTypes.SQUID_INK, fxX + (RNG.nextDouble() - 0.5) * 1.4 * grow, fxY + (RNG.nextDouble() - 0.5) * 1.4 * grow,
                                fxZ + (RNG.nextDouble() - 0.5) * 1.4 * grow, 0, 0, 0);
                    }
                    mc.level.addParticle(ParticleTypes.LARGE_SMOKE, fxX, fxY, fxZ, 0, 0, 0);
                    // accretion disk (tilted): matter spirals in and glows hotter near the core
                    int dots = Math.max(4, Math.round((float) (14 * Cfg.intensity)));
                    for (int i = 0; i < dots; i++) {
                        double r = 1.6 + RNG.nextDouble() * 4.6;
                        double ang = RNG.nextDouble() * Math.PI * 2;
                        double ox = Math.cos(ang) * r, oz = Math.sin(ang) * r;
                        double oy = oz * 0.35;            // tilt
                        double tx = -Math.sin(ang), tz = Math.cos(ang);   // direction of rotation
                        double sp = 0.30 / Math.sqrt(r), in = 0.05;
                        ParticleOptions pt = r < 2.6 ? ParticleTypes.END_ROD : (r < 4.0 ? ParticleTypes.FLAME : ParticleTypes.SOUL_FIRE_FLAME);
                        mc.level.addParticle(pt, fxX + ox, fxY + oy * grow, fxZ + oz * grow, tx * sp - Math.cos(ang) * in, 0, tz * sp - Math.sin(ang) * in);
                    }
                    // polar jets
                    for (int i = 0; i < 2; i++) {
                        mc.level.addParticle(ParticleTypes.END_ROD, fxX, fxY, fxZ, (RNG.nextDouble() - 0.5) * 0.04, 0.45, (RNG.nextDouble() - 0.5) * 0.04);
                        mc.level.addParticle(ParticleTypes.END_ROD, fxX, fxY, fxZ, (RNG.nextDouble() - 0.5) * 0.04, -0.45, (RNG.nextDouble() - 0.5) * 0.04);
                    }
                    // things in the room get pulled towards the hole
                    for (int i = 0; i < n(4); i++) {
                        double ang = RNG.nextDouble() * Math.PI * 2, rr = 7 + RNG.nextDouble() * 5, yy = (RNG.nextDouble() - 0.5) * 6;
                        double sx = fxX + Math.cos(ang) * rr, sy = fxY + yy, sz = fxZ + Math.sin(ang) * rr;
                        mc.level.addParticle(ParticleTypes.PORTAL, sx, sy, sz, (fxX - sx) * 0.9, (fxY - sy) * 0.9, (fxZ - sz) * 0.9);
                    }
                    if (age > 20 && Cfg.shake) {
                        float k = Math.min(1.0F, (age - 20) / 60.0F) * 0.8F;
                        p.setYRot(p.getYRot() + (RNG.nextFloat() - 0.5F) * 1.5F * k);
                    }
                } else if (age == 104) {
                    // implosion -> everything bursts out of the point
                    sound(mc, SoundEvents.TOTEM_USE, 1.2F);
                    sound(mc, SoundEvents.LIGHTNING_BOLT_THUNDER, 1.0F);
                    sphere(mc, ParticleTypes.END_ROD, fxX, fxY, fxZ, 160, 1.3);
                    sphere(mc, ParticleTypes.FIREWORK, fxX, fxY, fxZ, 100, 0.9);
                    mc.level.addParticle(ParticleTypes.EXPLOSION_EMITTER, fxX, fxY, fxZ, 0, 0, 0);
                    ringAt(mc, ParticleTypes.END_ROD, fxX, fxY, fxZ, 72, 0.5, 0.8);
                } else if (age < 124 && age % 4 == 0) {
                    ringAt(mc, ParticleTypes.SOUL_FIRE_FLAME, fxX, fxY, fxZ, 48, 0.6, 0.5);
                }
                break;
            case HUGE:
                if (age == 1) {
                    sound(mc, SoundEvents.TOTEM_USE, 1.0F);
                    sound(mc, SoundEvents.LIGHTNING_BOLT_THUNDER, 1.0F);
                }
                if (age % 40 == 0) sound(mc, SoundEvents.FIREWORK_ROCKET_BLAST, 0.8F);
                burst(mc, ParticleTypes.END_ROD, 6, 2.5, 0.0, 0.6);
                burst(mc, ParticleTypes.FIREWORK, 4, 2.5, 0.2, 0.6);
                if (age % 2 == 0) burst(mc, ParticleTypes.TOTEM_OF_UNDYING, 6, 3.0, 0.2, 0.7);
                // signature: a beam of light into the sky and ice-blue rings flying out
                if (age % 2 == 0) beam(mc, ParticleTypes.END_ROD, 26);
                if (age % 12 == 0) ringAt(mc, ParticleTypes.SOUL_FIRE_FLAME, p.getX(), p.getY() + 0.2, p.getZ(), 48, 1.0, 0.18);
                break;
            default:
                // THE SOLAR SYSTEM: a sun and six planets orbit in front of you, the sun overloads and the whole system explodes
                if (age <= 1) setCenter(p, 13.0, 7.0);
                if (age == 1) sound(mc, SoundEvents.TOTEM_USE, 0.7F);
                if (age < 240) {
                    if (age % 30 == 10) sound(mc, SoundEvents.LIGHTNING_BOLT_THUNDER, 0.5F + age / 600.0F);
                    double sunR = (0.5 + Math.min(1.8, age * 0.012)) * (age > 150 ? 1.0 + 0.15 * Math.sin(age * (0.2 + (age - 150) * 0.004)) : 1.0);
                    for (int i = 0; i < n(14); i++) {
                        double[] v = unit();
                        ParticleOptions sp = i % 3 == 0 ? ParticleTypes.LAVA : (age > 200 && i % 3 == 1 ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.FLAME);
                        mc.level.addParticle(sp, fxX + v[0] * sunR, fxY + v[1] * sunR, fxZ + v[2] * sunR, v[0] * 0.02, v[1] * 0.02, v[2] * 0.02);
                    }
                    mc.level.addParticle(ParticleTypes.END_ROD, fxX, fxY, fxZ, 0, 0, 0);
                    for (int i = 0; i < PLANET_R.length; i++) {
                        double[] pp = planetPos(i, age);
                        ParticleOptions pt = PLANET_P[i];
                        for (int k = 0; k < 3; k++) {
                            mc.level.addParticle(pt, pp[0] + (RNG.nextDouble() - 0.5) * 0.35, pp[1] + (RNG.nextDouble() - 0.5) * 0.35, pp[2] + (RNG.nextDouble() - 0.5) * 0.35, 0, 0, 0);
                        }
                        // the ringed planet
                        if (i == 4 && age % 2 == 0) {
                            for (int k = 0; k < 12; k++) {
                                double a2 = k * Math.PI / 6 + age * 0.05;
                                mc.level.addParticle(ParticleTypes.END_ROD, pp[0] + Math.cos(a2) * 1.3, pp[1], pp[2] + Math.sin(a2) * 1.3, 0, 0, 0);
                            }
                        }
                        // faint orbit line
                        if (age % 2 == 0) {
                            double a2 = RNG.nextDouble() * Math.PI * 2;
                            mc.level.addParticle(ParticleTypes.END_ROD, fxX + Math.cos(a2) * PLANET_R[i], fxY, fxZ + Math.sin(a2) * PLANET_R[i], 0, 0, 0);
                        }
                    }
                    if (age > 190 && Cfg.shake) {
                        float k = Math.min(1.0F, (age - 190) / 50.0F);
                        p.setYRot(p.getYRot() + (RNG.nextFloat() - 0.5F) * 2.5F * k);
                        p.setXRot(Math.max(-90.0F, Math.min(90.0F, p.getXRot() + (RNG.nextFloat() - 0.5F) * 1.5F * k)));
                    }
                } else if (age == 240) {
                    // SUPERNOVA
                    sound(mc, SoundEvents.TOTEM_USE, 0.6F);
                    sound(mc, SoundEvents.LIGHTNING_BOLT_THUNDER, 0.5F);
                    sound(mc, SoundEvents.FIREWORK_ROCKET_BLAST, 0.5F);
                    sphere(mc, ParticleTypes.FLAME, fxX, fxY, fxZ, 320, 1.3);
                    sphere(mc, ParticleTypes.END_ROD, fxX, fxY, fxZ, 220, 1.7);
                    sphere(mc, ParticleTypes.FIREWORK, fxX, fxY, fxZ, 160, 1.0);
                    for (int i = 0; i < 8; i++) {
                        double[] v = unit();
                        mc.level.addParticle(ParticleTypes.EXPLOSION_EMITTER, fxX + v[0] * 2.5, fxY + v[1] * 2.5, fxZ + v[2] * 2.5, 0, 0, 0);
                    }
                    for (int i = 0; i < PLANET_R.length; i++) {
                        double[] pp = planetPos(i, age);
                        sphere(mc, PLANET_P[i], pp[0], pp[1], pp[2], 60, 0.7);
                        mc.level.addParticle(ParticleTypes.EXPLOSION_EMITTER, pp[0], pp[1], pp[2], 0, 0, 0);
                    }
                    ringAt(mc, ParticleTypes.FLAME, fxX, fxY, fxZ, 90, 0.8, 1.0);
                    ringAt(mc, ParticleTypes.END_ROD, fxX, fxY + 0.5, fxZ, 90, 0.8, 1.4);
                } else if (age < 340) {
                    // shells of fire fly outwards, the debris rains down
                    if (age % 3 == 0) sphere(mc, ParticleTypes.FLAME, fxX, fxY, fxZ, 40, 0.5 + (age - 240) * 0.004);
                    if (age % 6 == 0) sphere(mc, ParticleTypes.FIREWORK, fxX, fxY, fxZ, 50, 0.9);
                    if (age % 20 == 0) ringAt(mc, ParticleTypes.SOUL_FIRE_FLAME, fxX, fxY, fxZ, 70, 1.0, 0.9);
                    if (age % 6 == 1) meteor(mc, p.getX(), p.getY(), p.getZ());
                    if (age % 25 == 0) sound(mc, SoundEvents.LIGHTNING_BOLT_THUNDER, 0.6F + RNG.nextFloat() * 0.5F);
                    if (Cfg.shake && age < 300) {
                        float k = (300 - age) / 60.0F;
                        p.setYRot(p.getYRot() + (RNG.nextFloat() - 0.5F) * 3.0F * k);
                        p.setXRot(Math.max(-90.0F, Math.min(90.0F, p.getXRot() + (RNG.nextFloat() - 0.5F) * 2.0F * k)));
                    }
                } else if (age < 400) {
                    // embers settle
                    if (age % 3 == 0) rain(mc, ParticleTypes.FLAME, 6, 8.0, 8.0);
                    if (age % 12 == 0) ringAt(mc, ParticleTypes.FIREWORK, p.getX() + (RNG.nextDouble() - 0.5) * 10, p.getY() + 10, p.getZ() + (RNG.nextDouble() - 0.5) * 10, 36, 0.3, 0.25);
                }
                if (age % 3 == 0) {
                    mc.gui.setTimes(0, 20, 10);
                    String ti = age < 240 ? "JACKPOT!!! " + fmt(amount) : "SUPERNOVA!!!";
                    String su = age < 240 ? payer + " paid you" : "everything explodes";
                    mc.gui.setTitle(Component.literal(ti).withStyle(Style.EMPTY.withColor(age < 240 ? 0xFFD166 : hsv((age % 30) / 30.0F))));
                    mc.gui.setSubtitle(Component.literal(su).withStyle(Style.EMPTY.withColor(age < 240 ? 0xFFFFFF : hsv(((age + 15) % 30) / 30.0F))));
                }
                break;
        }
    }

    /** Banner oben: rutscht herein, der Betrag zaehlt hoch. */
    private static void banner(GuiGraphics g, Minecraft mc) {
        if (tier.ordinal() < Tier.MEDIUM.ordinal()) return;
        int W = mc.getWindow().getGuiScaledWidth();
        int stay = tier.ticks - 12;
        int y;
        if (age < 8) y = -22 + age * 3;
        else if (age > stay) y = -(age - stay) * 3;
        else y = 2;
        if (y < -22) return;
        double shown = amount * Math.min(1.0, age / 40.0);
        String s = "+" + fmt(shown) + "   from " + payer;
        int w = Ui.hw(mc.font, s) + 40;
        int x = (W - w) / 2;
        int c = colorOf(tier);
        if (tier == Tier.CRAZY) c = hsv((age % 40) / 40.0F);
        g.fill(x - 2, y - 2, x + w + 2, y + 20, 0xFF000000 | c);
        g.fill(x, y, x + w, y + 18, 0xF0101018);
        Ui.htext(g, mc.font, s, x + 20, y + 5, 0xFF000000 | c);
        int sx = x + (age * 6) % (w + 60) - 30;
        int s1 = Math.max(x, sx), s2 = Math.min(x + w, sx + 16);
        if (s2 > s1) g.fill(s1, y, s2, y + 18, 0x40FFFFFF);
    }

    private static void disc(GuiGraphics g, int cx, int cy, int r, int argb) {
        for (int dy = -r; dy <= r; dy++) {
            int hw = (int) Math.sqrt((double) r * r - (double) dy * dy);
            g.fill(cx - hw, cy + dy, cx + hw + 1, cy + dy + 1, argb);
        }
    }

    /** Dotted circle (ry = vertical squash, dash > 0 makes it a rotating dashed ring). */
    private static void circle(GuiGraphics g, int cx, int cy, double r, double ry, int steps, int size, int argb, int dash) {
        for (int k = 0; k < steps; k++) {
            if (dash > 0 && ((k + age / 2) % dash) >= dash / 2) continue;
            double a = Math.PI * 2 * k / steps;
            int x = (int) (cx + Math.cos(a) * r), y = (int) (cy + Math.sin(a) * r * ry);
            g.fill(x, y, x + size, y + size, argb);
        }
    }

    private static int withAlpha(int rgb, int a) {
        return (Math.max(0, Math.min(255, a)) << 24) | (rgb & 0xFFFFFF);
    }

    /** Black hole on the screen: dark vignette, matter spiralling in, glowing ring, black core. */
    private static void blackHoleHud(GuiGraphics g, int W, int H) {
        if (age >= 125) return;
        float grow = Math.min(1.0F, age / 25.0F);
        float shrink = age < 96 ? 1.0F : Math.max(0.0F, 1.0F - (age - 96) / 8.0F);
        float out = age < 104 ? 1.0F : Math.max(0.0F, 1.0F - (age - 104) / 16.0F);
        int cx = W / 2, cy = H / 2 - 8;
        // vignette: the edges of the screen go dark
        int va = (int) (210 * grow * out);
        if (va > 0) {
            g.fillGradient(0, 0, W, H / 3, va << 24, 0);
            g.fillGradient(0, H - H / 3, W, H, 0, va << 24);
            for (int k = 0; k < 14; k++) {
                int a = va * (14 - k) / 16;
                g.fill(k * 10, H / 3, k * 10 + 10, H - H / 3, a << 24);
                g.fill(W - k * 10 - 10, H / 3, W - k * 10, H - H / 3, a << 24);
            }
        }
        // matter spirals into the hole
        if (age < 104) {
            int reach = (int) (Math.min(W, H) * 0.46);
            for (int i = 0; i < 70; i++) {
                float t = ((age * 0.016F) + i / 70.0F) % 1.0F;
                double r = 20 + (1.0F - t) * reach;
                double a = i * 2.4 + t * 9.0 + age * 0.05;
                int x = (int) (cx + Math.cos(a) * r), y = (int) (cy + Math.sin(a) * r * 0.7);
                int col = t > 0.8F ? 0xFFFFFF : (t > 0.5F ? 0xFFB347 : 0x8A5CFF);
                int sz = t > 0.7F ? 3 : 2;
                g.fill(x, y, x + sz, y + sz, withAlpha(col, (int) (200 * grow * (0.3F + t))));
            }
        }
        int core = (int) (22 * grow * shrink * (1.0F + 0.04F * Math.sin(age * 0.4)));
        if (core > 2) {
            circle(g, cx, cy, core + 3, 1.0, 100, 2, withAlpha(0xFF9A3C, (int) (220 * grow)), 6);
            circle(g, cx, cy, core + 8, 1.0, 120, 2, withAlpha(0xFFD166, (int) (180 * grow)), 8);
            circle(g, cx, cy, core + 14, 1.0, 140, 1, withAlpha(0xFFFFFF, (int) (140 * grow)), 10);
            circle(g, cx, cy, core + 1, 1.0, 120, 1, withAlpha(0xFFFFFF, 255), 0);
            disc(g, cx, cy, core, 0xFF000000);
        }
    }

    private static final int[] PLANET_COL = {0xB0B0B0, 0xD27AFF, 0x4D9BFF, 0xFF6A3C, 0xFFD166, 0x4DEEEA};

    /** Hologram of the solar system that overloads and explodes. */
    private static void solarHud(GuiGraphics g, Minecraft mc, int W, int H) {
        float in = Math.min(1.0F, age / 20.0F);
        int cx = W / 2, cy = H / 3;
        double maxR = Math.min(W, H) * 0.27;
        if (age < 240) {
            int jx = age > 200 ? (int) (Math.sin(age * 3.1) * ((age - 200) / 12.0)) : 0;
            int jy = age > 200 ? (int) (Math.cos(age * 2.7) * ((age - 200) / 14.0)) : 0;
            int x0 = cx + jx, y0 = cy + jy;
            for (int i = 0; i < PLANET_R.length; i++) {
                double rr = maxR * PLANET_R[i] / PLANET_R[PLANET_R.length - 1];
                circle(g, x0, y0, rr, 0.5, 100, 1, withAlpha(0xAAD0FF, (int) (80 * in)), 0);
            }
            int sun = (int) (6 + 4 * Math.min(1.0F, age / 130.0F) + (age > 150 ? 2 * Math.sin(age * 0.4) : 0));
            int sunCol = age > 200 ? (age % 4 < 2 ? 0xFF4D2E : 0xFFFFFF) : 0xFFD166;
            disc(g, x0, y0, sun + 4, withAlpha(sunCol, (int) (70 * in)));
            disc(g, x0, y0, sun, withAlpha(sunCol, (int) (255 * in)));
            for (int i = 0; i < PLANET_R.length; i++) {
                double rr = maxR * PLANET_R[i] / PLANET_R[PLANET_R.length - 1];
                double a = age * (0.9 / PLANET_R[i]) + i * 1.05;
                int px = (int) (x0 + Math.cos(a) * rr), py = (int) (y0 + Math.sin(a) * rr * 0.5);
                int sz = i == 4 ? 5 : 3;
                g.fill(px - sz / 2, py - sz / 2, px + sz / 2 + 1, py + sz / 2 + 1, withAlpha(PLANET_COL[i], (int) (255 * in)));
                if (i == 4) circle(g, px, py, 6, 0.35, 24, 1, withAlpha(0xFFFFFF, (int) (200 * in)), 0);
            }
            if (age > 200) {
                String warn = age % 8 < 4 ? "!! SYSTEM OVERLOAD !!" : "";
                if (!warn.isEmpty()) Ui.htext(g, mc.font, warn, cx - Ui.hw(mc.font, warn) / 2, (int) (cy + maxR * 0.5 + 16), 0xFFFF4D2E);
            }
        } else {
            int t = age - 240;
            if (t < 80) {
                int fa = (int) ((1.0F - t / 80.0F) * 230);
                circle(g, cx, cy, t * 14.0, 0.6, 240, 3, withAlpha(0xFF9A3C, fa), 0);
                circle(g, cx, cy, t * 9.0, 0.6, 200, 2, withAlpha(0xFFFFFF, fa), 0);
                circle(g, cx, cy, t * 20.0, 0.6, 260, 2, withAlpha(0xFF4D2E, fa / 2), 0);
                // the planets are flung away
                for (int i = 0; i < PLANET_R.length; i++) {
                    double rr = maxR * PLANET_R[i] / PLANET_R[PLANET_R.length - 1];
                    double a = 240 * (0.9 / PLANET_R[i]) + i * 1.05;
                    double dx = Math.cos(a), dy = Math.sin(a) * 0.5;
                    for (int k = 0; k < 5; k++) {
                        double tt = Math.max(0, t - k * 1.5);
                        int px = (int) (cx + dx * rr + dx * tt * 7), py = (int) (cy + dy * rr + dy * tt * 7);
                        g.fill(px, py, px + 4 - k / 2, py + 4 - k / 2, withAlpha(PLANET_COL[i], fa - k * 35));
                    }
                }
                // sparks
                for (int i = 0; i < 70; i++) {
                    double a = i * 2.399;
                    double d = t * (2 + (i % 5) * 1.6);
                    int px = (int) (cx + Math.cos(a) * d), py = (int) (cy + Math.sin(a) * d * 0.75);
                    g.fill(px, py, px + 2, py + 2, withAlpha(i % 2 == 0 ? 0xFFD166 : 0xFFFFFF, fa));
                }
            }
        }
    }

    /** Falling squares (gold coins or rainbow confetti). The positions come from a fixed pattern so nothing flickers. */
    private static void sparkles(GuiGraphics g, int W, int H, int count, boolean rainbow, float fade) {
        int a = Math.max(0, Math.min(255, (int) (230 * fade)));
        if (a == 0) return;
        for (int i = 0; i < count; i++) {
            long h = (i + 1) * 2654435761L;
            int x = (int) Math.floorMod(h >>> 3, (long) Math.max(1, W));
            int speed = 1 + (int) ((h >>> 11) & 3);
            int y = (int) Math.floorMod((long) (age * speed * 1.6) + (h >>> 17), (long) Math.max(1, H));
            int size = 2 + (int) ((h >>> 23) & 3);
            int col = rainbow ? hsv(((i * 37 + age * 3) % 360) / 360.0F) : (i % 3 == 0 ? 0xFFFFFF : 0xFFD166);
            g.fill(x, y, x + size, y + size, (a << 24) | col);
        }
    }

    private static void hud(GuiGraphics g, Minecraft mc) {
        if (Stealth.on) return;
        Auction.hud(g, mc);
        History.hud(g, mc);
        History.payList(g, mc);
        History.goalHud(g, mc);
        TextHud.render(g, mc);
        MoneyFx.hud(g, mc);
        banner(g, mc);
        if (tier == Tier.NONE || tier == Tier.SMALL || !Cfg.flash) return;
        int W = mc.getWindow().getGuiScaledWidth(), H = mc.getWindow().getGuiScaledHeight();
        float fade = 1.0F - (float) age / tier.ticks;
        int alpha;
        int rgb;
        switch (tier) {
            case MEDIUM:
                alpha = (int) (Math.max(0, 1.0F - age / 12.0F) * 70);
                rgb = 0xFFD166;
                break;
            case LARGE:
                // white flash when the black hole collapses (age 104)
                alpha = age < 104 || age >= 130 ? 0 : (age < 108 ? (age - 104) * 64 : (int) ((130 - age) / 22.0F * 255));
                rgb = 0xFFFFFF;
                break;
            case HUGE:
                // signature: the screen goes dark for a moment, then a white flash, then ice-blue pulses
                if (age < 14) g.fill(0, 0, W, H, ((int) ((14 - age) / 14.0F * 170) << 24));
                if (age < 14) {
                    alpha = 0;
                    rgb = 0x4DEEEA;
                } else if (age < 24) {
                    alpha = (int) ((24 - age) / 10.0F * 220);
                    rgb = 0xFFFFFF;
                } else {
                    alpha = (int) (Math.max(0, 1.0F - age / 50.0F) * 130 + (age % 20 < 3 ? 40 : 0) * fade);
                    rgb = 0x4DEEEA;
                }
                break;
            default:
                if (age < 240) {
                    // the sun overloads: red pulses
                    alpha = age > 200 ? (int) (Math.abs(Math.sin(age * 0.5)) * ((age - 200) / 40.0F) * 70) : 0;
                    rgb = 0xFF4D2E;
                } else if (age < 256) {
                    alpha = (int) ((256 - age) / 16.0F * 255);   // supernova flash
                    rgb = 0xFFFFFF;
                } else {
                    alpha = (int) (Math.max(0, 1.0F - (age - 256) / 120.0F) * 70);
                    rgb = 0xFF7A1E;
                }
                break;
        }
        if (tier.ordinal() >= Tier.HUGE.ordinal()) {
            // pulsing glow frame around the screen
            int fa = 70 + (int) (Math.abs(Math.sin(age * 0.2)) * 110);
            int fc = (Math.min(255, (int) (fa * Math.min(1.0F, fade * 3))) << 24) | rgb;
            int t = tier == Tier.CRAZY ? 8 : 5;
            g.fill(0, 0, W, t, fc);
            g.fill(0, H - t, W, H, fc);
            g.fill(0, t, t, H - t, fc);
            g.fill(W - t, t, W, H - t, fc);
        }
        if (tier == Tier.LARGE) blackHoleHud(g, W, H);
        else if (tier == Tier.CRAZY) solarHud(g, mc, W, H);
        if (alpha <= 0) return;
        g.fill(0, 0, W, H, (Math.min(255, alpha) << 24) | rgb);
    }

    // ------------------------------------------------------------------ Start

    @Override
    public void onInitializeClient() {
        Cfg.load();
        History.load();
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> welcomePending = true);
        AuctionLog.load();
        TextHud.load();
        try {
            if (!Cfg.expenseRegex.isEmpty()) expensePattern = Pattern.compile(Cfg.expenseRegex);
        } catch (Exception ignored) {
        }
        try {
            pattern = Pattern.compile(Cfg.regex);
        } catch (Exception e) {
            pattern = Pattern.compile(Cfg.DEFAULT_REGEX);
        }

        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("payfx", "main"));
        KeyMapping openGui = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.payfx.gui", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_C, category));

        TwitchHud.init(category);

        KeyMapping stealth = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.payfx.stealth", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_APOSTROPHE /* the key labeled Ä on a German keyboard */, category));

        KeyMapping openStats = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.payfx.stats", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_Z /* the key labeled Y on a German keyboard */, category));

        // System messages and action bar text (many servers send payments there) ...
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> Safe.run(() -> onMessage(message.getString())));
        // ... and normal chat messages
        ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, time) -> Safe.run(() -> onMessage(message.getString())));

        // Gesendete Befehle: grosse /pay abfangen
        ClientSendMessageEvents.ALLOW_COMMAND.register(cmd -> {
            try {
                return Guard.allowCommand(cmd);
            } catch (RuntimeException e) {
                Safe.log(e);
                return true;
            }
        });

        ClientTickEvents.START_CLIENT_TICK.register(mc -> Safe.run(() -> Shortcut.poll(mc)));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (stealth.consumeClick()) {
                if (mc.screen == null) Stealth.toggle(mc);
            }
            while (openStats.consumeClick()) {
                if (!Stealth.on && mc.screen == null && mc.player != null) mc.setScreen(new HistoryScreen());
            }
            while (openGui.consumeClick()) {
                if (!Stealth.on && mc.screen == null && mc.player != null) mc.setScreen(new PayFxScreen());
            }
            Safe.run(() -> tick(mc));
        });

        // Fenster: T-Shortcut im Chat, Klick-Rueckfrage im Auktionshaus
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (!Stealth.on) Safe.run(() -> Shortcut.onScreen(client, screen));
            if (debug && screen instanceof AbstractContainerScreen<?>) {
                say(client, "Window title: " + screen.getTitle().getString());
            }
            if (screen instanceof AbstractContainerScreen<?>) {
                ScreenMouseEvents.allowMouseClick(screen).register((sc, click) -> {
                    try {
                        return Guard.allowClick(sc, click.x(), click.y());
                    } catch (RuntimeException e) {
                        Safe.log(e);
                        return true;
                    }
                });
            }
        });

        Auction.init();

        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath("payfx", "overlay"),
                (graphics, deltaTracker) -> Safe.run(() -> hud(graphics, Minecraft.getInstance())));

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
            dispatcher.register(ClientCommandManager.literal("payfx")
                .then(ClientCommandManager.literal("test")
                    .then(ClientCommandManager.argument("amount", StringArgumentType.word()).executes(ctx -> {
                        double a = parseAmount(StringArgumentType.getString(ctx, "amount"));
                        if (a < 0) {
                            ctx.getSource().sendFeedback(Component.literal("Could not read the amount. Examples: 600k, 5m, 30m, 300m, 2b"));
                            return 0;
                        }
                        ctx.getSource().sendFeedback(Component.literal("Test: " + fmt(a) + " -> tier " + tierOf(a)));
                        trigger(Minecraft.getInstance(), "Tester", a);
                        return 1;
                    })))
                .then(Extras.countAllNode())
                .then(Extras.countNode())
                .then(Extras.sourcesNode())
                .then(Extras.profileNode())
                .then(Extras.setupNode())
                .then(ClientCommandManager.literal("tax")
                    .then(ClientCommandManager.argument("percent", StringArgumentType.word()).executes(ctx -> {
                        try {
                            double t = Double.parseDouble(StringArgumentType.getString(ctx, "percent").replace("%", "").replace(",", "."));
                            if (t < 0 || t > 100) return 0;
                            Cfg.taxPercent = t;
                            Cfg.save();
                            ctx.getSource().sendFeedback(Component.literal("Tax set to " + t + "% (subtracted from received payments in the statistics)."));
                            return 1;
                        } catch (NumberFormatException e) {
                            ctx.getSource().sendFeedback(Component.literal("Use a number, e.g. /payfx tax 5"));
                            return 0;
                        }
                    })))
                .then(ClientCommandManager.literal("paytax")
                    .then(ClientCommandManager.argument("percent", StringArgumentType.word()).executes(ctx -> {
                        try {
                            double t = Double.parseDouble(StringArgumentType.getString(ctx, "percent").replace("%", "").replace(",", "."));
                            if (t < 0 || t > 100) return 0;
                            Cfg.payTaxPercent = t;
                            Cfg.save();
                            ctx.getSource().sendFeedback(Component.literal("Tax on sent payments: " + t + "% (counted on top of the amount you /pay)."));
                            return 1;
                        } catch (NumberFormatException e) {
                            ctx.getSource().sendFeedback(Component.literal("Use a number, e.g. /payfx paytax 2"));
                            return 0;
                        }
                    })))
                .then(ClientCommandManager.literal("expense")
                    .then(ClientCommandManager.argument("amount", StringArgumentType.word()).executes(ctx -> {
                        double a = parseAmount(StringArgumentType.getString(ctx, "amount"));
                        if (a <= 0) return 0;
                        History.add("manual", a, false);
                        ctx.getSource().sendFeedback(Component.literal("Expense recorded: " + fmt(a)));
                        return 1;
                    })))
                .then(ClientCommandManager.literal("income")
                    .then(ClientCommandManager.argument("amount", StringArgumentType.word()).executes(ctx -> {
                        double a = parseAmount(StringArgumentType.getString(ctx, "amount"));
                        if (a <= 0) return 0;
                        History.add("manual", a, true);
                        ctx.getSource().sendFeedback(Component.literal("Income recorded: " + fmt(a)));
                        return 1;
                    })))
                .then(ClientCommandManager.literal("paylist")
                    .then(ClientCommandManager.argument("mode", StringArgumentType.word()).executes(ctx -> {
                        String md = StringArgumentType.getString(ctx, "mode").toLowerCase(Locale.ROOT);
                        if (!java.util.List.of("both", "received", "sent", "off").contains(md)) {
                            ctx.getSource().sendFeedback(Component.literal("Use: /payfx paylist both | received | sent | off"));
                            return 0;
                        }
                        Cfg.payListMode = md;
                        Cfg.save();
                        ctx.getSource().sendFeedback(Component.literal("Pay list: " + md));
                        return 1;
                    })))
                .then(ClientCommandManager.literal("goal")
                    .then(ClientCommandManager.argument("amount", StringArgumentType.word()).executes(ctx -> {
                        String raw = StringArgumentType.getString(ctx, "amount");
                        double a = raw.equalsIgnoreCase("off") ? 0 : parseAmount(raw);
                        if (a < 0) return 0;
                        Cfg.goal = a;
                        Cfg.save();
                        ctx.getSource().sendFeedback(Component.literal(a == 0 ? "Daily goal off." : "Daily profit goal: " + fmt(a)));
                        return 1;
                    })))
                .then(nameList("mod", Cfg.mods, "Mod list"))
                .then(ClientCommandManager.literal("modat")
                    .then(ClientCommandManager.argument("amount", StringArgumentType.word()).executes(ctx -> {
                        String raw = StringArgumentType.getString(ctx, "amount");
                        double a = raw.equalsIgnoreCase("off") ? 0 : parseAmount(raw);
                        if (a < 0) return 0;
                        Cfg.modAt = a;
                        Cfg.save();
                        ctx.getSource().sendFeedback(Component.literal(a == 0 ? "Mod rank off." : "Whoever pays you " + fmt(a) + (Cfg.modTotal ? " in total" : " at once") + " becomes " + Cfg.modTitle + "."));
                        return 1;
                    })))
                .then(ClientCommandManager.literal("modtitle")
                    .then(ClientCommandManager.argument("word", StringArgumentType.word()).executes(ctx -> {
                        Cfg.modTitle = StringArgumentType.getString(ctx, "word").toUpperCase(Locale.ROOT);
                        Cfg.save();
                        ctx.getSource().sendFeedback(Component.literal("Rank name: " + Cfg.modTitle));
                        return 1;
                    })))
                .then(nameList("vip", Cfg.vips, "VIP list"))
                .then(nameList("ignore", Cfg.ignored, "Ignore list"))
                .then(ClientCommandManager.literal("help").executes(ctx -> {
                    String[] h = {
                        "C = menu, Y = statistics, J = Twitch menu",
                        "/payfx test <amount>   preview an effect",
                        "/payfx profit | stats | undo | session | export",
                        "/payfx tax <%> | paytax <%> | goal <amount|off>",
                        "/payfx expense <amount> | income <amount>",
                        "/payfx paylist both|received|sent|off",
                        "/payfx vip add|remove|list <name>  (always at least a medium effect)",
                        "/payfx ignore add|remove|list <name>  (payment not counted)",
                        "/payfx layout (move screen elements) | text (own texts)",
                        "/payfx learn | learn expense | debug | regex",
                        "/auction start [min] | end | queue | value <amount> | min <amount> | history",
                        "/twitchhud channel <name> | clientid <id> | token <token> | status | followgoal <n>"};
                    for (String l : h) ctx.getSource().sendFeedback(Component.literal(l));
                    return 1;
                }))
                .then(ClientCommandManager.literal("layout").executes(ctx -> {
                    Minecraft m = Minecraft.getInstance();
                    m.execute(() -> m.setScreen(new HudLayoutScreen()));
                    return 1;
                }))
                .then(ClientCommandManager.literal("text").executes(ctx -> {
                    Minecraft m = Minecraft.getInstance();
                    m.execute(() -> m.setScreen(new TextEditorScreen()));
                    return 1;
                }))
                .then(ClientCommandManager.literal("export").executes(ctx -> {
                    String f = History.export();
                    ctx.getSource().sendFeedback(Component.literal(f == null ? "Export failed." : "Exported to " + f + " (open it with Excel)"));
                    return f == null ? 0 : 1;
                }))
                .then(ClientCommandManager.literal("undo").executes(ctx -> {
                    History.Entry e = History.undoLast();
                    ctx.getSource().sendFeedback(Component.literal(e == null ? "Nothing to undo."
                            : "Removed: " + (e.income() ? "income " : "expense ") + fmt(e.amount()) + " (" + e.name() + ")"));
                    return 1;
                }))
                .then(ClientCommandManager.literal("session").executes(ctx -> {
                    History.sessionStart = System.currentTimeMillis();
                    ctx.getSource().sendFeedback(Component.literal("Session profit reset to 0."));
                    return 1;
                }))
                .then(ClientCommandManager.literal("profit").executes(ctx -> {
                    long[] since = {History.sessionStart, History.startOfToday(), 0L};
                    String[] n = {"Session", "Today", "All time"};
                    for (int i = 0; i < 3; i++) {
                        ctx.getSource().sendFeedback(Component.literal(n[i] + ": in " + fmt(History.sum(true, since[i]))
                                + " - tax " + fmt(History.tax(since[i])) + " (in " + fmt(History.incomeTax(since[i])) + " / sent " + fmt(History.sentTax(since[i])) + ")"
                                + " - out " + fmt(History.sum(false, since[i]))
                                + "  =  " + fmtSigned(History.net(since[i]))));
                    }
                    return 1;
                }))
                .then(ClientCommandManager.literal("stats").executes(ctx -> {
                    Minecraft m = Minecraft.getInstance();
                    m.execute(() -> m.setScreen(new HistoryScreen()));
                    return 1;
                }))
                .then(ClientCommandManager.literal("learn")
                    .then(ClientCommandManager.literal("expense").executes(ctx -> {
                        learn = true;
                        learnExpense = true;
                        ctx.getSource().sendFeedback(Component.literal("Learn mode (expense): the next message containing $ is learned as a message about money you SPENT (it needs a player name in it, e.g. 'You paid Steve $5M')."));
                        return 1;
                    }))
                    .executes(ctx -> {
                    learnExpense = false;
                    learn = true;
                    ctx.getSource().sendFeedback(Component.literal("Learn mode: have someone pay you now. The next message containing $ is learned as the payment format."));
                    return 1;
                }))
                .then(ClientCommandManager.literal("history").executes(ctx -> {
                    Minecraft m = Minecraft.getInstance();
                    m.execute(() -> m.setScreen(new HistoryScreen()));
                    return 1;
                }))
                .then(ClientCommandManager.literal("yes").executes(ctx -> {
                    if (!Guard.confirm()) ctx.getSource().sendFeedback(Component.literal("Nothing to confirm."));
                    return 1;
                }))
                .then(ClientCommandManager.literal("debug").executes(ctx -> {
                    debug = !debug;
                    ctx.getSource().sendFeedback(Component.literal("Debug " + (debug ? "ON: messages containing $ or 'pay' and window titles are shown." : "off")));
                    return 1;
                }))
                .then(ClientCommandManager.literal("limit")
                    .then(ClientCommandManager.literal("pay")
                        .then(ClientCommandManager.argument("amount", StringArgumentType.word()).executes(ctx -> {
                            double a = parseAmount(StringArgumentType.getString(ctx, "amount"));
                            if (a < 0) return 0;
                            Cfg.payLimit = a;
                            Cfg.save();
                            ctx.getSource().sendFeedback(Component.literal("Pay warning above " + fmt(a)));
                            return 1;
                        })))
                    .then(ClientCommandManager.literal("ah")
                        .then(ClientCommandManager.argument("amount", StringArgumentType.word()).executes(ctx -> {
                            double a = parseAmount(StringArgumentType.getString(ctx, "amount"));
                            if (a < 0) return 0;
                            Cfg.ahLimit = a;
                            Cfg.save();
                            ctx.getSource().sendFeedback(Component.literal("AH confirmation above " + fmt(a)));
                            return 1;
                        }))))
                .then(ClientCommandManager.literal("ahtitle")
                    .then(ClientCommandManager.argument("text", StringArgumentType.greedyString()).executes(ctx -> {
                        Cfg.ahTitle = StringArgumentType.getString(ctx, "text").trim();
                        Cfg.save();
                        ctx.getSource().sendFeedback(Component.literal("Auction house window detected by: '" + Cfg.ahTitle + "'"));
                        return 1;
                    })))
                .then(ClientCommandManager.literal("reset").executes(ctx -> {
                    Cfg.regex = Cfg.DEFAULT_REGEX;
                    pattern = Pattern.compile(Cfg.DEFAULT_REGEX);
                    Cfg.save();
                    ctx.getSource().sendFeedback(Component.literal("Pattern reset."));
                    return 1;
                }))
                .then(ClientCommandManager.literal("regex")
                    .executes(ctx -> {
                        ctx.getSource().sendFeedback(Component.literal("Pattern: " + pattern.pattern() + "   (group 1 name, 2 number, 3 k/m/b/t)"));
                        return 1;
                    })
                    .then(ClientCommandManager.argument("pattern", StringArgumentType.greedyString()).executes(ctx -> {
                        String r = StringArgumentType.getString(ctx, "pattern");
                        try {
                            pattern = Pattern.compile(r);
                            Cfg.regex = r;
                            Cfg.save();
                            ctx.getSource().sendFeedback(Component.literal("Pattern saved."));
                        } catch (Exception e) {
                            ctx.getSource().sendFeedback(Component.literal("Invalid pattern: " + e.getMessage()));
                        }
                        return 1;
                    })))));
    }
}

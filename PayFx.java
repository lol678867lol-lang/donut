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
                    if (ea > 0 && !Guard.isEchoOfOwnPay(ea)) History.add(en == null ? "?" : en, ea, false);
                } catch (IllegalArgumentException ignored) {
                }
                return;
            }
        }
        Matcher m = pattern.matcher(text);
        if (!m.find()) return;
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
        History.add(who, a, true);
        Auction.pay(who, a);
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
        mc.gui.setTimes(5, Math.min(60, t.ticks / 2), 15);
        if (t != Tier.SMALL) {
            mc.gui.setSubtitle(Component.literal((Cfg.vips.contains(who.toLowerCase(Locale.ROOT)) ? "VIP " : "") + who + " paid you " + fmt(a)).withStyle(Style.EMPTY.withColor(0xFFE066)));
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
        if (welcomePending && mc.player != null && mc.level != null) welcome(mc);
        Auction.tick(mc);
        if (++goalTicks >= 20) {
            goalTicks = 0;
            History.checkGoal(mc);
        }
        if (tier == Tier.NONE || mc.player == null || mc.level == null) return;
        age++;
        if (age > tier.ticks) {
            tier = Tier.NONE;
            Object[] next = QUEUE.poll();
            if (next != null) trigger(mc, (String) next[0], (Double) next[1]);
            return;
        }
        LocalPlayer p = mc.player;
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
                if (age == 1) sound(mc, SoundEvents.FIREWORK_ROCKET_BLAST, 1.0F);
                if (age == 10) sound(mc, SoundEvents.FIREWORK_ROCKET_BLAST, 1.2F);
                burst(mc, ParticleTypes.FIREWORK, 4, 2.0, 0.2, 0.5);
                if (age % 3 == 0) burst(mc, ParticleTypes.TOTEM_OF_UNDYING, 5, 2.0, 0.2, 0.5);
                // signature: a golden triple helix climbs around you, flame rings on the ground, fireworks in the sky
                if (age < 100) {
                    for (int s = 0; s < 3; s++) {
                        double a = age * 0.35 + s * 2.094;
                        double hh = (age % 40) * 0.1;
                        mc.level.addParticle(ParticleTypes.TOTEM_OF_UNDYING, p.getX() + Math.cos(a) * 1.6, p.getY() + hh, p.getZ() + Math.sin(a) * 1.6, 0, 0.03, 0);
                        mc.level.addParticle(ParticleTypes.FLAME, p.getX() + Math.cos(a) * 1.6, p.getY() + hh + 0.3, p.getZ() + Math.sin(a) * 1.6, 0, 0.02, 0);
                    }
                }
                if (age % 16 == 2 && age < 100) ringAt(mc, ParticleTypes.FLAME, p.getX(), p.getY() + 0.15, p.getZ(), 40, 1.0, 0.2);
                if (age == 4 || age == 22 || age == 40) {
                    ringAt(mc, ParticleTypes.FIREWORK, p.getX() + (RNG.nextDouble() - 0.5) * 6, p.getY() + 8, p.getZ() + (RNG.nextDouble() - 0.5) * 6, 36, 0.2, 0.22);
                }
                if (age == 22) sound(mc, SoundEvents.PLAYER_LEVELUP, 1.5F);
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
                // VERRUECKT: Gewitter, Explosionen, Konfetti, Kamera wackelt, Regenbogen-Titel
                if (age == 1) sound(mc, SoundEvents.TOTEM_USE, 0.8F);
                if (age % 20 == 1) sound(mc, SoundEvents.LIGHTNING_BOLT_THUNDER, 0.7F + RNG.nextFloat() * 0.6F);
                if (age % 15 == 5) sound(mc, SoundEvents.FIREWORK_ROCKET_BLAST, 0.6F + RNG.nextFloat() * 0.8F);
                burst(mc, ParticleTypes.TOTEM_OF_UNDYING, 8, 4.0, 0.0, 0.9);
                burst(mc, ParticleTypes.FIREWORK, 8, 4.0, 0.0, 0.9);
                burst(mc, ParticleTypes.END_ROD, 6, 4.0, 1.0, 0.5);
                if (age % 12 == 0) burst(mc, ParticleTypes.EXPLOSION_EMITTER, 1, 5.0, 0.5, 0.0);
                // signature: lightning bolts striking around you, fireworks bursting high in the sky, a beam of light
                if (age % 8 == 3) {
                    double a = RNG.nextDouble() * Math.PI * 2, r = 4 + RNG.nextDouble() * 8;
                    bolt(mc, p.getX() + Math.cos(a) * r, p.getY(), p.getZ() + Math.sin(a) * r);
                }
                if (age % 6 == 0) {
                    double a = RNG.nextDouble() * Math.PI * 2, r = 3 + RNG.nextDouble() * 7;
                    ringAt(mc, ParticleTypes.FIREWORK, p.getX() + Math.cos(a) * r, p.getY() + 6 + RNG.nextDouble() * 8, p.getZ() + Math.sin(a) * r, 28, 0.3, 0.2);
                }
                if (age % 2 == 0) beam(mc, ParticleTypes.END_ROD, 18);
                // signature 2: a multi-coloured tornado, shockwaves, meteors from the sky, a huge finale
                {
                    ParticleOptions[] mix = {ParticleTypes.FLAME, ParticleTypes.SOUL_FIRE_FLAME, ParticleTypes.END_ROD,
                            ParticleTypes.ELECTRIC_SPARK, ParticleTypes.TOTEM_OF_UNDYING};
                    if (age < 330) {
                        for (int i = 0; i < 5; i++) {
                            double a = age * 0.5 + i * 1.2566;
                            double hh = (age * 0.15 + i * 2.4) % 12;
                            double rr = 0.5 + hh * 0.35;
                            mc.level.addParticle(mix[i], p.getX() + Math.cos(a) * rr, p.getY() + hh, p.getZ() + Math.sin(a) * rr, 0, 0.05, 0);
                        }
                    }
                    if (age % 20 == 0 && age < 330) {
                        ringAt(mc, (age / 20) % 2 == 0 ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.FLAME, p.getX(), p.getY() + 0.2, p.getZ(), 64, 1.0, 0.3);
                    }
                    if (age % 5 == 1 && age > 30 && age < 300) meteor(mc, p.getX(), p.getY(), p.getZ());
                    if (age == 330) {
                        sound(mc, SoundEvents.TOTEM_USE, 1.0F);
                        sound(mc, SoundEvents.LIGHTNING_BOLT_THUNDER, 1.3F);
                        burst(mc, ParticleTypes.EXPLOSION_EMITTER, 6, 7.0, 0.5, 0.0);
                    }
                    if (age >= 330 && age <= 380 && age % 4 == 0) {
                        ringAt(mc, ParticleTypes.FIREWORK, p.getX() + (RNG.nextDouble() - 0.5) * 10, p.getY() + 9 + RNG.nextDouble() * 6,
                                p.getZ() + (RNG.nextDouble() - 0.5) * 10, 40, 0.3, 0.3);
                    }
                }
                if (age < 300 && Cfg.shake) {
                    float k = age < 60 ? 1.0F : 0.5F;
                    p.setYRot(p.getYRot() + (RNG.nextFloat() - 0.5F) * 3.0F * k);
                    p.setXRot(Math.max(-90.0F, Math.min(90.0F, p.getXRot() + (RNG.nextFloat() - 0.5F) * 2.0F * k)));
                }
                if (age % 3 == 0) {
                    mc.gui.setTimes(0, 20, 10);
                    mc.gui.setTitle(Component.literal("JACKPOT!!! " + fmt(amount) + " !!!").withStyle(Style.EMPTY.withColor(hsv((age % 30) / 30.0F))));
                    mc.gui.setSubtitle(Component.literal(payer + " went absolutely crazy").withStyle(Style.EMPTY.withColor(hsv(((age + 15) % 30) / 30.0F))));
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
        Auction.hud(g, mc);
        History.hud(g, mc);
        History.payList(g, mc);
        History.goalHud(g, mc);
        TextHud.render(g, mc);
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
                alpha = (int) (Math.max(0, 1.0F - age / 25.0F) * 110);
                rgb = 0xFF9A3C;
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
                alpha = 90 + (int) (Math.abs(Math.sin(age * 0.4)) * 80);
                rgb = hsv((age % 40) / 40.0F);
                break;
        }
        if (tier.ordinal() >= Tier.LARGE.ordinal()) {
            // pulsing glow frame around the screen
            int fa = 70 + (int) (Math.abs(Math.sin(age * 0.2)) * 110);
            int fc = (Math.min(255, (int) (fa * Math.min(1.0F, fade * 3))) << 24) | rgb;
            int t = tier == Tier.CRAZY ? 8 : 5;
            g.fill(0, 0, W, t, fc);
            g.fill(0, H - t, W, H, fc);
            g.fill(0, t, t, H - t, fc);
            g.fill(W - t, t, W, H - t, fc);
        }
        if (tier == Tier.LARGE) {
            // a golden light sweeps across the screen, coins and sparkles fall
            int sx = (age * 16) % (W + 240) - 120;
            for (int k = 0; k < 9; k++) {
                int a = (int) (60 * (1.0F - Math.abs(k - 4) / 5.0F) * Math.min(1.0F, fade * 2));
                if (a > 0) g.fill(sx + k * 12, 0, sx + k * 12 + 12, H, (a << 24) | 0xFFD166);
            }
            sparkles(g, W, H, 40, false, fade);
        } else if (tier == Tier.CRAZY) {
            // disco: strobe at the start, a rainbow wash from top and bottom, falling confetti
            if (age < 120 && age % 10 < 2) g.fill(0, 0, W, H, 0x40FFFFFF);
            int top = (int) (70 * Math.min(1.0F, fade * 3));
            if (top > 0) {
                g.fillGradient(0, 0, W, H / 3, (top << 24) | hsv((age % 60) / 60.0F), 0x00000000);
                g.fillGradient(0, H - H / 3, W, H, 0x00000000, (top << 24) | hsv(((age + 30) % 60) / 60.0F));
            }
            // rainbow scan bar
            int bx = (age * 9) % (W + 60) - 30;
            g.fill(bx, 0, bx + 6, H, ((int) (60 * Math.min(1.0F, fade * 3)) << 24) | hsv((age % 50) / 50.0F));
            sparkles(g, W, H, 90, true, Math.min(1.0F, fade * 2));
        }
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
            while (openStats.consumeClick()) {
                if (mc.screen == null && mc.player != null) mc.setScreen(new HistoryScreen());
            }
            while (openGui.consumeClick()) {
                if (mc.screen == null && mc.player != null) mc.setScreen(new PayFxScreen());
            }
            Safe.run(() -> tick(mc));
        });

        // Fenster: T-Shortcut im Chat, Klick-Rueckfrage im Auktionshaus
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            Safe.run(() -> Shortcut.onScreen(client, screen));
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

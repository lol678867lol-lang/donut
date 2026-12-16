package de.payfx;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.sounds.SoundEvents;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Mystery box challenge: every box costs more than the last one. The overlay shows "Buying Mystery Box for: 100K".
 * When you /pay exactly the shown price, the price goes up by the step (50k -> 100k -> 150k ...).
 * Also by hand: /mbox next | prev | reset | set <amount> | step <amount> | start <amount> | on | off
 */
final class BoxChallenge {
    private BoxChallenge() {}

    static boolean enabled = false;
    static boolean auto = true;
    static double start = 50_000;
    static double step = 50_000;
    static double price = 50_000;
    static int count = 0;
    static long flashAt;

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("payfx-box.properties");
    }

    static void load() {
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            Properties p = new Properties();
            try (InputStream in = Files.newInputStream(f)) {
                p.load(in);
            }
            enabled = Boolean.parseBoolean(p.getProperty("enabled", "false"));
            auto = Boolean.parseBoolean(p.getProperty("auto", "true"));
            start = Double.parseDouble(p.getProperty("start", "50000"));
            step = Double.parseDouble(p.getProperty("step", "50000"));
            price = Double.parseDouble(p.getProperty("price", "50000"));
            count = Integer.parseInt(p.getProperty("count", "0"));
        } catch (Exception ignored) {
        }
    }

    static void save() {
        try {
            Properties p = new Properties();
            p.setProperty("enabled", Boolean.toString(enabled));
            p.setProperty("auto", Boolean.toString(auto));
            p.setProperty("start", Double.toString(start));
            p.setProperty("step", Double.toString(step));
            p.setProperty("price", Double.toString(price));
            p.setProperty("count", Integer.toString(count));
            try (OutputStream out = Files.newOutputStream(file())) {
                p.store(out, "PayFX mystery box challenge");
            }
        } catch (Exception ignored) {
        }
    }

    private static void say(String s) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && !Stealth.on) {
            mc.player.displayClientMessage(Component.literal("[PayFX] " + s).withStyle(Style.EMPTY.withColor(0xFFD166)), false);
        }
    }

    static void changed(boolean sound) {
        flashAt = System.currentTimeMillis();
        save();
        Minecraft mc = Minecraft.getInstance();
        if (sound && Cfg.sounds && !Stealth.on) mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.4F));
        say("Mystery box price: " + PayFx.fmt(price) + "  (box #" + (count + 1) + ")");
    }

    static void next() {
        price += step;
        count++;
        changed(true);
    }

    static void prev() {
        price = Math.max(0, price - step);
        count = Math.max(0, count - 1);
        changed(false);
    }

    static void reset() {
        price = start;
        count = 0;
        changed(false);
    }

    /** Called for every command you send (without "/"). */
    static void onCommand(String cmd) {
        if (!enabled || !auto || Stealth.on) return;
        String[] p = cmd.trim().split("\\s+");
        if (p.length < 3 || !p[0].equalsIgnoreCase("pay")) return;
        double a = PayFx.parseAmount(p[2]);
        if (a > 0 && Math.abs(a - price) < 0.5) {
            Minecraft.getInstance().execute(BoxChallenge::next);
        }
    }

    private static int amountCmd(FabricClientCommandSource s, String raw, int what) {
        double a = PayFx.parseAmount(raw);
        if (a < 0) {
            s.sendFeedback(Component.literal("Could not read the amount. Examples: 50k, 2.5m"));
            return 0;
        }
        if (what == 0) price = a;
        else if (what == 1) step = a;
        else start = a;
        changed(false);
        return 1;
    }

    static void register(CommandDispatcher<FabricClientCommandSource> d) {
        d.register(ClientCommandManager.literal("mbox")
                .then(ClientCommandManager.literal("on").executes(c -> {
                    enabled = true;
                    save();
                    say("Mystery box overlay ON");
                    return 1;
                }))
                .then(ClientCommandManager.literal("off").executes(c -> {
                    enabled = false;
                    save();
                    say("Mystery box overlay OFF");
                    return 1;
                }))
                .then(ClientCommandManager.literal("next").executes(c -> {
                    next();
                    return 1;
                }))
                .then(ClientCommandManager.literal("prev").executes(c -> {
                    prev();
                    return 1;
                }))
                .then(ClientCommandManager.literal("reset").executes(c -> {
                    reset();
                    return 1;
                }))
                .then(ClientCommandManager.literal("set").then(ClientCommandManager.argument("amount", StringArgumentType.word())
                        .executes(c -> amountCmd(c.getSource(), StringArgumentType.getString(c, "amount"), 0))))
                .then(ClientCommandManager.literal("step").then(ClientCommandManager.argument("amount", StringArgumentType.word())
                        .executes(c -> amountCmd(c.getSource(), StringArgumentType.getString(c, "amount"), 1))))
                .then(ClientCommandManager.literal("start").then(ClientCommandManager.argument("amount", StringArgumentType.word())
                        .executes(c -> amountCmd(c.getSource(), StringArgumentType.getString(c, "amount"), 2))))
                .executes(c -> {
                    c.getSource().sendFeedback(Component.literal("/mbox on|off|next|prev|reset|set <amount>|step <amount>|start <amount>   (now: "
                            + PayFx.fmt(price) + ", step " + PayFx.fmt(step) + ")"));
                    return 1;
                }));
    }
}

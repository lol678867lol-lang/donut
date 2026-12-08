package de.payfx;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Count-everything mode, profiles and the setup assistant (commands and helpers). */
final class Extras {
    private Extras() {}

    static volatile boolean openSetup = false;

    // ------------------------------------------------------------------ count everything

    static final String DEFAULT_EXPENSE = "(?i)\\b(?:bought|purchased|paid|spent|buying)\\b.*?\\$\\s?(?<num>[\\d][\\d.,]*)\\s?(?<suf>[kmbt])?\\b";
    static final String DEFAULT_INCOME = "(?i)\\b(?:sold|earned|received|gained|selling)\\b.*?\\$\\s?(?<num>[\\d][\\d.,]*)\\s?(?<suf>[kmbt])?\\b";

    private static Pattern exp, inc;
    private static String expSrc = "", incSrc = "";

    private static Pattern compile(String src, String fallback) {
        try {
            return Pattern.compile(src.isEmpty() ? fallback : src);
        } catch (Exception e) {
            return Pattern.compile(fallback);
        }
    }

    /**
     * Called for server messages that are not a payment to you. Counts what you bought or sold (AH, /shop, /sell, ...)
     * as expense or income and tags it with where it came from, e.g. [AH] or [Shop]. Returns true if it counted something.
     */
    static boolean countAll(Minecraft mc, String text, boolean debug) {
        if (!Cfg.countAll) return false;
        // lines that look like chat from a player (name: text, <name> text) are never counted
        int colon = text.indexOf(": ");
        if ((colon > 0 && colon < 24) || text.startsWith("<")) return false;
        String low = text.toLowerCase(Locale.ROOT);
        if (low.contains("paid you") || low.contains("sent you")) return false;
        if (exp == null || !expSrc.equals(Cfg.allExpenseRegex)) {
            expSrc = Cfg.allExpenseRegex;
            exp = compile(expSrc, DEFAULT_EXPENSE);
        }
        if (inc == null || !incSrc.equals(Cfg.allIncomeRegex)) {
            incSrc = Cfg.allIncomeRegex;
            inc = compile(incSrc, DEFAULT_INCOME);
        }
        for (int pass = 0; pass < 2; pass++) {
            boolean income = pass == 1;
            java.util.regex.Matcher m = (income ? inc : exp).matcher(text);
            if (!m.find()) continue;
            if (!aboutMe(mc, text.substring(0, m.start()))) continue;
            double a;
            try {
                String suf = "";
                try {
                    suf = m.group("suf") == null ? "" : m.group("suf");
                } catch (IllegalArgumentException ignored) {
                }
                a = PayFx.parse(m.group("num"), suf);
            } catch (IllegalArgumentException e) {
                continue;
            }
            if (a <= 0) continue;
            if (!income && Guard.isEchoOfOwnPay(a)) return true;
            String tag = Guard.sourceTag();
            if (!tagEnabled(tag)) return true;
            History.add(tag, a, income);
            if (debug) PayFx.say(mc, "Counted " + (income ? "income " : "expense ") + PayFx.fmt(a) + " as " + tag);
            return true;
        }
        return false;
    }

    /**
     * Only things YOU did count. The text in front of the verb (bought / sold ...) must be empty,
     * contain \"you\" or your own name. "Test sold something for 10m" (a friend) is skipped.
     */
    static boolean aboutMe(Minecraft mc, String prefix) {
        String p = prefix.replaceAll("\\[[^\\]]*\\]", " ").replaceAll("[^\\p{L}\\p{N}_ ]", " ").trim().toLowerCase(Locale.ROOT);
        if (p.isEmpty()) return true;
        for (String w : p.split("\\s+")) {
            if (w.equals("you") || w.equals("youre")) return true;
        }
        try {
            String me = mc.player == null ? "" : mc.player.getName().getString().toLowerCase(Locale.ROOT);
            if (!me.isEmpty() && p.contains(me)) return true;
        } catch (RuntimeException ignored) {
        }
        return false;
    }

    /** Is this source switched on in the settings? */
    static boolean tagEnabled(String tag) {
        switch (tag) {
            case "[AH]": return Cfg.countAh;
            case "[Shop]": return Cfg.countShop;
            case "[Sell]": return Cfg.countSell;
            case "[Order]": return Cfg.countOrder;
            default: return Cfg.countOther;
        }
    }

    private static String onOff(boolean b) {
        return b ? "ON" : "OFF";
    }

    /** /payfx count [payments|ah|shop|sell|order|other] [on|off] */
    static LiteralArgumentBuilder<FabricClientCommandSource> countNode() {
        LiteralArgumentBuilder<FabricClientCommandSource> n = ClientCommandManager.literal("count")
                .executes(ctx -> {
                    FabricClientCommandSource s = ctx.getSource();
                    reply(s, "What counts in your statistics:");
                    reply(s, "  payments (received + sent): " + onOff(Cfg.countPay));
                    reply(s, "  [AH]: " + onOff(Cfg.countAh) + "   [Shop]: " + onOff(Cfg.countShop) + "   [Sell]: " + onOff(Cfg.countSell)
                            + "   [Order]: " + onOff(Cfg.countOrder) + "   [Other]: " + onOff(Cfg.countOther));
                    reply(s, "  AH / Shop / Sell / Order / Other only count while /payfx countall is ON (now " + onOff(Cfg.countAll) + ").");
                    reply(s, "Change: /payfx count payments|ah|shop|sell|order|other on|off");
                    return 1;
                });
        String[] names = {"payments", "ah", "shop", "sell", "order", "other"};
        for (String name : names) {
            n.then(ClientCommandManager.literal(name)
                    .then(ClientCommandManager.literal("on").executes(ctx -> setCount(ctx.getSource(), name, true)))
                    .then(ClientCommandManager.literal("off").executes(ctx -> setCount(ctx.getSource(), name, false))));
        }
        return n;
    }

    private static int setCount(FabricClientCommandSource s, String name, boolean on) {
        switch (name) {
            case "payments" -> Cfg.countPay = on;
            case "ah" -> Cfg.countAh = on;
            case "shop" -> Cfg.countShop = on;
            case "sell" -> Cfg.countSell = on;
            case "order" -> Cfg.countOrder = on;
            default -> Cfg.countOther = on;
        }
        Cfg.save();
        return reply(s, "Counting " + name + ": " + onOff(on));
    }

    private static int reply(FabricClientCommandSource s, String text) {
        s.sendFeedback(Component.literal(text));
        return 1;
    }

    static LiteralArgumentBuilder<FabricClientCommandSource> countAllNode() {
        return ClientCommandManager.literal("countall")
                .executes(ctx -> {
                    FabricClientCommandSource s = ctx.getSource();
                    reply(s, "Count everything: " + (Cfg.countAll ? "ON" : "OFF")
                            + "  (AH, /shop, /sell, orders ... are counted as expenses / income with a tag like [AH])");
                    reply(s, "Switch: /payfx countall on|off      Show totals: /payfx sources");
                    reply(s, "Teach it your server's messages: /payfx countall expense <regex>  |  income <regex>  |  reset");
                    return 1;
                })
                .then(ClientCommandManager.literal("on").executes(ctx -> {
                    Cfg.countAll = true;
                    Cfg.save();
                    return reply(ctx.getSource(), "Count everything is ON. Test it with /payfx debug on to see what gets counted.");
                }))
                .then(ClientCommandManager.literal("off").executes(ctx -> {
                    Cfg.countAll = false;
                    Cfg.save();
                    return reply(ctx.getSource(), "Count everything is OFF.");
                }))
                .then(ClientCommandManager.literal("reset").executes(ctx -> {
                    Cfg.allExpenseRegex = "";
                    Cfg.allIncomeRegex = "";
                    Cfg.save();
                    return reply(ctx.getSource(), "Back to the built-in patterns.");
                }))
                .then(ClientCommandManager.literal("expense")
                        .then(ClientCommandManager.argument("regex", StringArgumentType.greedyString()).executes(ctx -> {
                            String r = StringArgumentType.getString(ctx, "regex");
                            try {
                                Pattern.compile(r);
                            } catch (Exception e) {
                                return reply(ctx.getSource(), "That is not a valid pattern.");
                            }
                            Cfg.allExpenseRegex = r;
                            Cfg.save();
                            return reply(ctx.getSource(), "Saved. Use named groups (?<num>...) and optional (?<suf>...) for K/M/B.");
                        })))
                .then(ClientCommandManager.literal("income")
                        .then(ClientCommandManager.argument("regex", StringArgumentType.greedyString()).executes(ctx -> {
                            String r = StringArgumentType.getString(ctx, "regex");
                            try {
                                Pattern.compile(r);
                            } catch (Exception e) {
                                return reply(ctx.getSource(), "That is not a valid pattern.");
                            }
                            Cfg.allIncomeRegex = r;
                            Cfg.save();
                            return reply(ctx.getSource(), "Saved. Use named groups (?<num>...) and optional (?<suf>...) for K/M/B.");
                        })));
    }

    /** /payfx sources: totals per tag ([AH], [Shop], ...). */
    static LiteralArgumentBuilder<FabricClientCommandSource> sourcesNode() {
        return ClientCommandManager.literal("sources").executes(ctx -> {
            FabricClientCommandSource s = ctx.getSource();
            Map<String, double[]> all = new TreeMap<>();
            for (History.Entry e : new ArrayList<>(History.LIST)) {
                if (!e.name().startsWith("[")) continue;
                double[] t = all.computeIfAbsent(e.name(), k -> new double[2]);
                t[e.income() ? 0 : 1] += e.amount();
            }
            if (all.isEmpty()) {
                return reply(s, "Nothing counted by source yet. Turn on /payfx countall on and buy something in /ah or /shop.");
            }
            reply(s, "Totals by source (all time):");
            for (Map.Entry<String, double[]> e : all.entrySet()) {
                double in = e.getValue()[0], out = e.getValue()[1];
                reply(s, "  " + e.getKey() + "   income " + PayFx.fmt(in) + "   spent " + PayFx.fmt(out) + "   = " + PayFx.fmtSigned(in - out));
            }
            return 1;
        });
    }

    // ------------------------------------------------------------------ profiles

    private static Path dir() {
        return FabricLoader.getInstance().getConfigDir().resolve("payfx-profiles");
    }

    static String cleanName(String n) {
        return n.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "");
    }

    static List<String> profileNames() {
        List<String> out = new ArrayList<>();
        try {
            if (!Files.isDirectory(dir())) return out;
            try (Stream<Path> st = Files.list(dir())) {
                st.forEach(p -> {
                    String f = p.getFileName().toString();
                    if (f.endsWith(".properties")) out.add(f.substring(0, f.length() - 11));
                });
            }
        } catch (Exception ignored) {
        }
        java.util.Collections.sort(out);
        return out;
    }

    static boolean saveProfile(String raw) {
        String n = cleanName(raw);
        if (n.isEmpty()) return false;
        try {
            Cfg.save();
            Files.createDirectories(dir());
            Files.copy(Cfg.file(), dir().resolve(n + ".properties"), StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    static boolean loadProfile(String raw) {
        String n = cleanName(raw);
        Path p = dir().resolve(n + ".properties");
        if (n.isEmpty() || !Files.exists(p)) return false;
        try {
            Files.copy(p, Cfg.file(), StandardCopyOption.REPLACE_EXISTING);
            Cfg.load();
            PayFx.setRegex(Cfg.regex);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    static boolean deleteProfile(String raw) {
        try {
            return Files.deleteIfExists(dir().resolve(cleanName(raw) + ".properties"));
        } catch (Exception e) {
            return false;
        }
    }

    static LiteralArgumentBuilder<FabricClientCommandSource> profileNode() {
        return ClientCommandManager.literal("profile")
                .executes(ctx -> {
                    List<String> l = profileNames();
                    reply(ctx.getSource(), "Profiles: " + (l.isEmpty() ? "none yet" : String.join(", ", l)));
                    reply(ctx.getSource(), "/payfx profile save <name>   |   load <name>   |   delete <name>");
                    reply(ctx.getSource(), "A profile keeps all PayFX settings (effects, positions, tiers ...). Twitch token and texts are not included.");
                    return 1;
                })
                .then(ClientCommandManager.literal("save")
                        .then(ClientCommandManager.argument("name", StringArgumentType.word()).executes(ctx -> {
                            String n = StringArgumentType.getString(ctx, "name");
                            return reply(ctx.getSource(), saveProfile(n) ? "Profile '" + cleanName(n) + "' saved." : "Could not save the profile.");
                        })))
                .then(ClientCommandManager.literal("load")
                        .then(ClientCommandManager.argument("name", StringArgumentType.word()).executes(ctx -> {
                            String n = StringArgumentType.getString(ctx, "name");
                            return reply(ctx.getSource(), loadProfile(n) ? "Profile '" + cleanName(n) + "' loaded." : "There is no profile '" + n + "'.");
                        })))
                .then(ClientCommandManager.literal("delete")
                        .then(ClientCommandManager.argument("name", StringArgumentType.word()).executes(ctx -> {
                            String n = StringArgumentType.getString(ctx, "name");
                            return reply(ctx.getSource(), deleteProfile(n) ? "Profile '" + cleanName(n) + "' deleted." : "There is no profile '" + n + "'.");
                        })));
    }

    // ------------------------------------------------------------------ setup assistant

    static LiteralArgumentBuilder<FabricClientCommandSource> setupNode() {
        return ClientCommandManager.literal("setup").executes(ctx -> {
            openSetup = true;
            return reply(ctx.getSource(), "Opening the setup assistant ...");
        });
    }

    /** Called every client tick: opens the setup assistant on the first start or when asked for. */
    static void tick(Minecraft mc) {
        if (mc.player == null || mc.screen != null) return;
        if (openSetup || (!Cfg.setupDone && mc.level != null && mc.player.tickCount > 100)) {
            openSetup = false;
            Cfg.setupDone = true;      // do not nag again, even if the person closes it
            Cfg.save();
            mc.setScreen(new SetupScreen());
        }
    }
}

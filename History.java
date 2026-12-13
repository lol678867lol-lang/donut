package de.payfx;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Ledger of all money in (received payments) and out (sent payments, expenses), saved in config/payfx-history.txt. */
final class History {
    private History() {}

    record Entry(long ts, String name, double amount, boolean income) {}

    static final List<Entry> LIST = new ArrayList<>();
    static long sessionStart = System.currentTimeMillis();

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("payfx-history.txt");
    }

    static void load() {
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            try {
                // safety copy of the ledger on every start
                Files.copy(f, f.resolveSibling("payfx-history.bak"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (Exception ignored) {
            }
            for (String line : Files.readAllLines(f)) {
                String[] p = line.split(";");
                if (p.length < 3) continue;
                boolean income = p.length < 4 || !p[3].equals("E");
                LIST.add(new Entry(Long.parseLong(p[0]), p[1], Double.parseDouble(p[2]), income));
            }
            while (LIST.size() > 5000) LIST.remove(0);
        } catch (Exception ignored) {
        }
    }

    static void add(String name, double amount, boolean income) {
        Entry e = new Entry(System.currentTimeMillis(), name, amount, income);
        LIST.add(e);
        try {
            Files.writeString(file(), e.ts() + ";" + e.name() + ";" + e.amount() + ";" + (income ? "I" : "E") + "\n",
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception ignored) {
        }
    }

    private static void rewrite() {
        try {
            StringBuilder sb = new StringBuilder();
            for (Entry e : LIST) sb.append(e.ts()).append(';').append(e.name()).append(';').append(e.amount()).append(';').append(e.income() ? "I" : "E").append('\n');
            Files.writeString(file(), sb.toString());
        } catch (Exception ignored) {
        }
    }

    /** Removes the newest entry (for mistakes). Returns it, or null if the list is empty. */
    static Entry undoLast() {
        if (LIST.isEmpty()) return null;
        Entry e = LIST.remove(LIST.size() - 1);
        rewrite();
        return e;
    }

    static void clear() {
        LIST.clear();
        try {
            Files.deleteIfExists(file());
        } catch (Exception ignored) {
        }
    }

    /** Received money per player, highest first. */
    static List<Map.Entry<String, Double>> totals() {
        Map<String, Double> m = new HashMap<>();
        for (Entry e : LIST) if (e.income()) m.merge(e.name(), e.amount(), Double::sum);
        List<Map.Entry<String, Double>> l = new ArrayList<>(m.entrySet());
        l.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
        return l;
    }

    static long startOfToday() {
        return LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    /** Sum of income (true) or expenses (false) since the given time. */
    static double sum(boolean income, long since) {
        double s = 0;
        for (Entry e : LIST) if (e.income() == income && e.ts() >= since) s += e.amount();
        return s;
    }

    /** True for money you sent to a player (not auction item value or manual entries). */
    static boolean isPay(Entry e) {
        return !e.income() && !e.name().startsWith("Auction: ") && !e.name().equals("manual");
    }

    static double sentBetween(long from, long to) {
        double s = 0;
        for (Entry e : LIST) if (isPay(e) && e.ts() >= from && e.ts() < to) s += e.amount();
        return s;
    }

    /** Tax taken from money you received. */
    static double incomeTax(long since) {
        return sum(true, since) * Cfg.taxPercent / 100.0;
    }

    /** Tax on money you sent with /pay (on top of the amount). */
    static double sentTax(long since) {
        return sentBetween(since, Long.MAX_VALUE) * Cfg.payTaxPercent / 100.0;
    }

    /** All tax lost: on income and on sent payments. */
    static double tax(long since) {
        return incomeTax(since) + sentTax(since);
    }

    static double taxBetween(long from, long to) {
        return sumBetween(true, from, to) * Cfg.taxPercent / 100.0 + sentBetween(from, to) * Cfg.payTaxPercent / 100.0;
    }

    /** Income minus tax minus expenses. */
    static double net(long since) {
        return sum(true, since) - tax(since) - sum(false, since);
    }

    /** Biggest payment you ever received, or null. */
    static Entry biggest() {
        Entry best = null;
        for (Entry e : LIST) if (e.income() && (best == null || e.amount() > best.amount())) best = e;
        return best;
    }

    static int incomeCount() {
        int n = 0;
        for (Entry e : LIST) if (e.income()) n++;
        return n;
    }

    static long dayStart(int daysAgo) {
        return LocalDate.now().minusDays(daysAgo).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    /** Profit (after tax) between two points in time. */
    static double netBetween(long from, long to) {
        return sumBetween(true, from, to) - sumBetween(false, from, to) - taxBetween(from, to);
    }

    static double sumBetween(boolean income, long from, long to) {
        double s = 0;
        for (Entry e : LIST) if (e.income() == income && e.ts() >= from && e.ts() < to) s += e.amount();
        return s;
    }

    /** Number of received payments per player. */
    static Map<String, Integer> counts() {
        Map<String, Integer> m = new HashMap<>();
        for (Entry e : LIST) if (e.income()) m.merge(e.name(), 1, Integer::sum);
        return m;
    }

    static boolean knows(String name) {
        for (Entry e : LIST) if (e.name().equalsIgnoreCase(name)) return true;
        return false;
    }

    /** Writes config/payfx-export.csv (open it in Excel). Returns the file path or null. */
    static String export() {
        try {
            Path f = FabricLoader.getInstance().getConfigDir().resolve("payfx-export.csv");
            java.time.format.DateTimeFormatter df = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());
            StringBuilder sb = new StringBuilder("date;type;name;amount;tax_on_income\n");
            for (Entry e : LIST) {
                sb.append(df.format(java.time.Instant.ofEpochMilli(e.ts()))).append(';').append(e.income() ? "income" : "expense").append(';')
                        .append(e.name()).append(';').append((long) e.amount()).append(';')
                        .append((long) (e.income() ? e.amount() * Cfg.taxPercent / 100.0 : (isPay(e) ? e.amount() * Cfg.payTaxPercent / 100.0 : 0))).append('\n');
            }
            Files.writeString(f, sb.toString());
            return f.toString();
        } catch (Exception ex) {
            return null;
        }
    }

    private static String goalDoneDay = "";

    /** Called about once per second: announces when today's profit goal is reached. */
    private static String msDay = "";
    private static int msDone;

    static void checkGoal(Minecraft mc) {
        if (Cfg.goal <= 0 || mc.player == null) return;
        String today = LocalDate.now().toString();
        double profit = net(startOfToday());
        int pct = (int) (profit * 100 / Cfg.goal);
        int[] marks = {25, 50, 75};
        if (!msDay.equals(today)) {
            // first look today: remember where you are, no pop-ups for what was already reached
            msDay = today;
            msDone = pct >= 75 ? 3 : pct >= 50 ? 2 : pct >= 25 ? 1 : 0;
        } else if (Cfg.goalMilestones && !goalDoneDay.equals(today)) {
            for (int i = msDone; i < marks.length; i++) {
                if (pct >= marks[i]) {
                    msDone = i + 1;
                    TwFx.milestone(marks[i] + "% OF DAILY GOAL", PayFx.fmt(Math.max(0, Cfg.goal - profit)) + " to go");
                }
            }
        }
        if (goalDoneDay.equals(today)) return;
        if (profit >= Cfg.goal) {
            goalDoneDay = today;
            PayFx.say(mc, "DAILY GOAL REACHED! Profit today: " + PayFx.fmtSigned(profit));
            if (Cfg.goalEffect) {
                TwFx.dailyGoal("Profit today: " + PayFx.fmtSigned(profit));
            } else {
                mc.gui.setTimes(5, 70, 20);
                mc.gui.setTitle(net.minecraft.network.chat.Component.literal("GOAL REACHED!").withStyle(net.minecraft.network.chat.Style.EMPTY.withColor(0x66FF99)));
                mc.gui.setSubtitle(net.minecraft.network.chat.Component.literal("Daily profit " + PayFx.fmt(Cfg.goal)).withStyle(net.minecraft.network.chat.Style.EMPTY.withColor(0xFFD166)));
                if (Cfg.sounds) mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0F));
            }
        }
    }

    /** Progress bar for the daily goal (top centre). */
    static void goalHud(GuiGraphics g, Minecraft mc) {
        if (Cfg.goal <= 0) return;
        double n = net(startOfToday());
        double f = Math.max(0, Math.min(1, n / Cfg.goal));
        int W = mc.getWindow().getGuiScaledWidth();
        int w = 120, x = HudPos.x(HudPos.GOAL, (W - w) / 2), y = HudPos.y(HudPos.GOAL, 26);
        long now = System.currentTimeMillis();
        if (f >= 1) {
            int ga = 60 + (int) (60 * Math.abs(Math.sin(now / 250.0)));
            g.fill(x - 3, y - 3, x + w + 3, y + 9, (ga << 24) | 0x3DDC84);
        }
        g.fill(x - 1, y - 1, x + w + 1, y + 7, 0xFF000000);
        g.fill(x, y, x + w, y + 6, 0xFF2A2A3A);
        int fillW = (int) (w * f);
        g.fill(x, y, x + fillW, y + 6, f >= 1 ? 0xFF3DDC84 : 0xFFFFD166);
        // a light streak runs over the filled part
        if (fillW > 6) {
            int sx = x + (int) ((now / 12) % (fillW + 20)) - 10;
            int a0 = Math.max(x, sx), a1 = Math.min(x + fillW, sx + 8);
            if (a1 > a0) g.fill(a0, y, a1, y + 6, 0x60FFFFFF);
        }
        // marks at 25 / 50 / 75 %
        for (int m = 1; m <= 3; m++) g.fill(x + w * m / 4, y, x + w * m / 4 + 1, y + 6, 0x80000000);
        String s = "Goal " + PayFx.fmtSigned(n) + " / " + PayFx.fmt(Cfg.goal);
        Ui.htext(g, mc.font, s, x + (w - Ui.hw(mc.font, s)) / 2, y + 9, 0xFFFFFFFF);
    }

    /** Pay list on the screen: the last 5 payments (green = received, red = sent), filtered by Cfg.payListMode. */
    static void payList(GuiGraphics g, Minecraft mc) {
        String mode = Cfg.payListMode;
        if (mode.equals("off")) return;
        boolean right = Cfg.payListSide.equals("right") && !HudPos.custom(HudPos.LIST);
        int y = HudPos.y(HudPos.LIST, right ? 70 : (Cfg.profitHud ? 32 : 6));
        int lx = HudPos.x(HudPos.LIST, 6);
        int shown = 0;
        int max = (int) Cfg.payListCount;
        int W = mc.getWindow().getGuiScaledWidth();
        for (int i = LIST.size() - 1; i >= 0 && shown < max; i--) {
            Entry e = LIST.get(i);
            if (e.name().startsWith("Auction: ")) continue;
            if (e.income() ? mode.equals("sent") : mode.equals("received")) continue;
            String s = (e.income() ? "+" : "-") + PayFx.fmt(e.amount()) + "  " + (e.income() && Mods.isMod(e.name()) ? "[" + Cfg.modTitle + "] " : "") + e.name();
            Ui.htext(g, mc.font, s, right ? W - Ui.hw(mc.font, s) - 6 : lx, y, e.income() ? 0xFF66FF99 : 0xFFFF6A6A);
            y += 10;
            shown++;
        }
    }

    /** Small line on the screen: profit of this session. */
    static void hud(GuiGraphics g, Minecraft mc) {
        if (!Cfg.profitHud) return;
        double n = net(sessionStart);
        String s = "Session profit: " + PayFx.fmtSigned(n);
        int hx = HudPos.x(HudPos.PROFIT, 6), hy = HudPos.y(HudPos.PROFIT, 6);
        Ui.htext(g, mc.font, s, hx, hy, n >= 0 ? 0xFF66FF99 : 0xFFFF6A6A);
        String t = "Tax lost: -" + PayFx.fmt(tax(sessionStart)) + "  (in " + Cfg.taxPercent + "% / out " + Cfg.payTaxPercent + "%)";
        Ui.htext(g, mc.font, t, hx, hy + 12, 0xFFFFAA44);
    }
}

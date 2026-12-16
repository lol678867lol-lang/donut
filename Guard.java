package de.payfx;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Rueckfragen: grosse /pay und teure Kaeufe im Auktionshaus muessen bestaetigt werden. */
final class Guard {
    private Guard() {}

    private static String pending;
    private static long pendingAt;
    private static int pendingHave, pendingNeed;
    private static int slotHave, slotNeed;

    /** How many confirmations an amount needs: over 150M = 5, over 80M = 4, over 20M = 3, over your own limit = 1, else 0. */
    static int needFor(double amount, double limit) {
        if (amount > 150_000_000) return 5;
        if (amount > 80_000_000) return 4;
        if (amount > 20_000_000) return 3;
        return amount > limit ? 1 : 0;
    }
    private static boolean bypass;

    private static Slot lastSlot;
    private static long lastSlotAt;

    private static final Pattern PRICE = Pattern.compile("\\$\\s*([\\d.,]+)\\s*([kmbtKMBT]?)");

    private static void warn(Minecraft mc, String title, String line) {
        if (mc.player == null) return;
        mc.player.displayClientMessage(Component.literal("[PayFX] " + line).withStyle(Style.EMPTY.withColor(0xFF6A6A)), false);
        mc.gui.setTimes(3, 40, 10);
        mc.gui.setTitle(Component.literal(title).withStyle(Style.EMPTY.withColor(0xFF4D4D)));
        mc.gui.setSubtitle(Component.literal(line).withStyle(Style.EMPTY.withColor(0xFFE066)));
    }

    /** Called for every sent command (without "/"). false = command is blocked. */
    private static String lastCmd = "";
    private static long lastCmdAt;

    static boolean allowCommand(String cmd) {
        boolean ok = check(cmd);
        if (ok) {
            record(cmd);
            BoxChallenge.onCommand(cmd);
            lastCmd = cmd.trim().toLowerCase(java.util.Locale.ROOT);
            lastCmdAt = System.currentTimeMillis();
        }
        return ok;
    }

    /** Where did the money go / come from? Guessed from the last command you typed. */
    static String sourceTag() {
        if (System.currentTimeMillis() - lastCmdAt > 20_000 || lastCmd.isEmpty()) return "[Other]";
        String c = lastCmd.split("\\s+")[0];
        switch (c) {
            case "ah": case "auction": case "auctionhouse": return "[AH]";
            case "shop": case "buy": case "market": return "[Shop]";
            case "sell": case "sellall": case "sellhand": return "[Sell]";
            case "order": case "orders": return "[Order]";
            default: return "[Other]";
        }
    }

    /** A /pay that goes out counts as an expense. */
    private static void record(String cmd) {
        if (Stealth.on) return;
        String[] p = cmd.trim().split("\\s+");
        if (p.length < 3 || !p[0].equalsIgnoreCase("pay")) return;
        double a = PayFx.parseAmount(p[2]);
        if (a > 0) {
            if (Cfg.countPay) History.add(p[1], a, false);
            lastPayAmount = a;
            lastPayAt = System.currentTimeMillis();
        }
    }

    private static double lastPayAmount;
    private static long lastPayAt;

    /** True once if a server message about money you spent is just the echo of the /pay you sent a moment ago. */
    static boolean isEchoOfOwnPay(double amount) {
        if (lastPayAmount > 0 && Math.abs(amount - lastPayAmount) < 1 && System.currentTimeMillis() - lastPayAt < 6000) {
            lastPayAmount = 0;
            return true;
        }
        return false;
    }

    private static boolean check(String cmd) {
        if (Stealth.on) return true;
        if (!Cfg.payWarn) return true;
        if (bypass) {
            bypass = false;
            return true;
        }
        String[] p = cmd.trim().split("\\s+");
        if (p.length < 3 || !p[0].equalsIgnoreCase("pay")) return true;
        double a = PayFx.parseAmount(p[2]);
        if (a < 0) return true;
        int need = needFor(a, Cfg.payLimit);
        if (need == 0) return true;
        long now = System.currentTimeMillis();
        Minecraft mc = Minecraft.getInstance();
        if (cmd.equals(pending) && now - pendingAt < 15_000) {
            pendingHave++;
            pendingAt = now;
            if (pendingHave >= pendingNeed) {
                pending = null;
                return true;
            }
            warn(mc, "CONFIRM " + pendingHave + " / " + pendingNeed, "/pay " + p[1] + " " + PayFx.fmt(a)
                    + " - send it " + (pendingNeed - pendingHave) + " more time(s), or /payfx yes");
            return false;
        }
        pending = cmd;
        pendingAt = now;
        pendingHave = 0;
        pendingNeed = need;
        warn(mc, "BIG PAYMENT!",
                "/pay " + p[1] + " " + PayFx.fmt(a) + (History.knows(p[1]) ? "" : "  (NEW recipient - check the name!)")
                        + " - needs " + need + " confirmation(s): send the command again " + need + "x, or /payfx yes");
        return false;
    }

    /** /payfx yes */
    static boolean confirm() {
        Minecraft mc = Minecraft.getInstance();
        if (pending == null || System.currentTimeMillis() - pendingAt > 15_000 || mc.getConnection() == null) return false;
        pendingHave++;
        pendingAt = System.currentTimeMillis();
        if (pendingHave < pendingNeed) {
            warn(mc, "CONFIRM " + pendingHave + " / " + pendingNeed, "/payfx yes " + (pendingNeed - pendingHave) + " more time(s)");
            return true;
        }
        String c = pending;
        pending = null;
        bypass = true;
        mc.getConnection().sendCommand(c);
        return true;
    }

    static double priceOf(ItemStack st) {
        ItemLore lore = st.get(DataComponents.LORE);
        if (lore == null) return -1;
        double firstAny = -1;
        for (Component line : lore.lines()) {
            String s = line.getString();
            Matcher m = PRICE.matcher(s);
            if (!m.find()) continue;
            double v = PayFx.parse(m.group(1), m.group(2));
            if (v < 0) continue;
            if (s.toLowerCase(Locale.ROOT).contains("price") || s.toLowerCase(Locale.ROOT).contains("preis")) return v;
            if (firstAny < 0) firstAny = v;
        }
        return firstAny;
    }

    /** Slot unter der Maus in einem Kisten-Fenster (Standard-Layout, 176 Pixel breit). */
    private static Slot slotAt(AbstractContainerScreen<?> acs, Screen screen, double mx, double my) {
        if (!(acs.getMenu() instanceof ChestMenu cm)) return null;
        int left = (screen.width - 176) / 2;
        int top = (screen.height - (114 + cm.getRowCount() * 18)) / 2;
        for (Slot s : cm.slots) {
            if (mx >= left + s.x - 1 && mx < left + s.x + 17 && my >= top + s.y - 1 && my < top + s.y + 17) return s;
        }
        return null;
    }

    /** Klick in einem Container-Fenster. false = Klick wird blockiert. */
    static boolean allowClick(Screen screen, double mx, double my) {
        if (Stealth.on) return true;
        if (!Cfg.ahConfirm) return true;
        if (!(screen instanceof AbstractContainerScreen<?> acs)) return true;
        if (!screen.getTitle().getString().toLowerCase(Locale.ROOT).contains(Cfg.ahTitle.toLowerCase(Locale.ROOT))) return true;
        Slot s = slotAt(acs, screen, mx, my);
        if (s == null || !s.hasItem()) return true;
        double price = priceOf(s.getItem());
        int need = needFor(price, Cfg.ahLimit);
        if (need == 0) return true;
        long now = System.currentTimeMillis();
        if (s == lastSlot && now - lastSlotAt < 10_000) {
            slotHave++;
            lastSlotAt = now;
            if (slotHave >= slotNeed) {
                lastSlot = null;
                return true;
            }
            warn(Minecraft.getInstance(), "CONFIRM " + slotHave + " / " + slotNeed,
                    s.getItem().getHoverName().getString() + " - click " + (slotNeed - slotHave) + " more time(s)");
            return false;
        }
        lastSlot = s;
        lastSlotAt = now;
        slotHave = 0;
        slotNeed = need;
        warn(Minecraft.getInstance(), "EXPENSIVE PURCHASE!",
                s.getItem().getHoverName().getString() + " costs " + PayFx.fmt(price) + " - click " + need + " more time(s) to buy");
        return false;
    }
}

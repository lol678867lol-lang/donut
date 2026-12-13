package de.payfx;

import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Einstellungen (werden in config/payfx.properties gespeichert). */
final class Cfg {
    private Cfg() {}

    static final String DEFAULT_REGEX = "(?i)(\\w{3,16})\\s+(?:paid|sent|gave|payed)\\s+you\\s+\\$?\\s*([\\d.,]+)\\s*([kmbt]?)\\b";

    static boolean effects = true;       // Effekte bei erhaltenen Zahlungen
    static boolean payWarn = true;       // Rueckfrage bei grossen /pay
    static boolean ahConfirm = true;     // Rueckfrage bei teuren Kaeufen im AH
    static boolean auctionShow = true;   // Auktion (Item + Anzeige) zeigen
    static boolean tShortcut = true;     // T oeffnet den Chat mit /ah <Block>
    static boolean needMiddle = false;   // Shortcut nur bei gedruecktem Mausrad
    static String shortMode = "ah";      // "ah" oder "order"
    static String ahTitle = "auction";   // Teil des Fenstertitels vom Auktionshaus
    static boolean sounds = true;
    static boolean flash = true;
    static boolean shake = true;
    static double auctionDist = 2.5;
    static double taxPercent = 2;        // tax the server takes from your income (%)
    static double payTaxPercent = 2;     // tax on payments you send (%), counted on top of the amount
    static double[] posX = {-1, -1, -1, -1};   // screen element positions, -1 = default
    static double[] posY = {-1, -1, -1, -1};
    static java.util.LinkedHashSet<String> vips = new java.util.LinkedHashSet<>();     // payers who always get at least a medium effect
    static java.util.LinkedHashSet<String> ignored = new java.util.LinkedHashSet<>();  // payers that are not counted at all
    static boolean recordAlert = true;
    static double modAt = 0;             // payment (or total) needed to become MOD, 0 = off
    static boolean modTotal = true;      // true = everything the person paid you counts, false = one single payment
    static boolean modAnnounce = true;   // show "X is now a MOD" on screen
    static String modTitle = "MOD";
    static java.util.LinkedHashSet<String> mods = new java.util.LinkedHashSet<>();
    static double goal = 0;              // daily profit goal (0 = off)
    static boolean goalEffect = true;    // big effect when the daily goal is reached
    static boolean goalMilestones = true; // pop-ups at 25 / 50 / 75 %
    static boolean countPay = true;       // payments (received and sent) count in the statistics
    static boolean countAh = true;        // [AH]    (only with countAll)
    static boolean countShop = true;      // [Shop]
    static boolean countSell = true;      // [Sell]
    static boolean countOrder = true;     // [Order]
    static boolean countOther = true;     // [Other]
    static boolean countAll = false;      // count AH, /shop, selling ... as well
    static String allExpenseRegex = "";   // empty = built-in
    static String allIncomeRegex = "";
    static boolean setupDone = false;     // setup assistant was shown
    static boolean joinSummary = true;    // chat summary when you join a world
    static boolean hudFont = false;       // modern font on the game screen (HUD, own texts)
    static boolean modernFont = true;     // smooth font in menus
    static double intensity = 1;         // particle amount multiplier
    static double payListCount = 5;      // entries in the pay list
    static String payListSide = "left";  // left / right
    static double auctionSnipe = 0;      // seconds; a bid in the last N seconds extends the auction (0 = off)
    static String payListMode = "both";  // off / both / received / sent
    static boolean profitHud = false;    // show session profit on screen
    static String expenseRegex = "";     // optional: pattern for messages about money you spent
    static double auctionMinutes = 0;
    static double auctionMin = 0;        // Mindestgebot
    static boolean auctionSay = false;   // Fuehrung im oeffentlichen Chat ansagen
    /** Betrag, ab dem Stufe 1 (klein) ... 5 (crazy) beginnt (Effekt gilt fuer Betraege darueber). */
    static double[] tiers = {500_000, 5_000_000, 25_000_000, 250_000_000, 1_000_000_000};
    static boolean[] tierOn = {true, true, true, true, true};
    static double payLimit = 25_000_000;
    static double ahLimit = 5_000_000;
    static String regex = DEFAULT_REGEX;

    static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("payfx.properties");
    }

    static void load() {
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            Properties p = new Properties();
            try (Reader r = Files.newBufferedReader(f)) {
                p.load(r);
            }
            effects = Boolean.parseBoolean(p.getProperty("effects", "true"));
            payWarn = Boolean.parseBoolean(p.getProperty("payWarn", "true"));
            ahConfirm = Boolean.parseBoolean(p.getProperty("ahConfirm", "true"));
            auctionShow = Boolean.parseBoolean(p.getProperty("auctionShow", "true"));
            tShortcut = Boolean.parseBoolean(p.getProperty("tShortcut", "true"));
            needMiddle = Boolean.parseBoolean(p.getProperty("needMiddle", "false"));
            shortMode = p.getProperty("shortMode", "ah");
            ahTitle = p.getProperty("ahTitle", "auction");
            payLimit = Double.parseDouble(p.getProperty("payLimit", "25000000"));
            ahLimit = Double.parseDouble(p.getProperty("ahLimit", "5000000"));
            regex = p.getProperty("regex", DEFAULT_REGEX);
            sounds = Boolean.parseBoolean(p.getProperty("sounds", "true"));
            flash = Boolean.parseBoolean(p.getProperty("flash", "true"));
            shake = Boolean.parseBoolean(p.getProperty("shake", "true"));
            auctionDist = Double.parseDouble(p.getProperty("auctionDist", "2.5"));
            auctionMinutes = Double.parseDouble(p.getProperty("auctionMinutes", "0"));
            taxPercent = Double.parseDouble(p.getProperty("taxPercent", "2"));
            profitHud = Boolean.parseBoolean(p.getProperty("profitHud", "false"));
            payListMode = p.getProperty("payListMode", "both");
            payListCount = Double.parseDouble(p.getProperty("payListCount", "5"));
            goal = Double.parseDouble(p.getProperty("goal", "0"));
            goalEffect = Boolean.parseBoolean(p.getProperty("goalEffect", "true"));
            goalMilestones = Boolean.parseBoolean(p.getProperty("goalMilestones", "true"));
            recordAlert = Boolean.parseBoolean(p.getProperty("recordAlert", "true"));
            modAt = Double.parseDouble(p.getProperty("modAt", "0"));
            modTotal = Boolean.parseBoolean(p.getProperty("modTotal", "true"));
            modAnnounce = Boolean.parseBoolean(p.getProperty("modAnnounce", "true"));
            modTitle = p.getProperty("modTitle", "MOD").trim().isEmpty() ? "MOD" : p.getProperty("modTitle", "MOD").trim();
            for (String v : p.getProperty("mods", "").split(",")) if (!v.isBlank()) mods.add(v.trim().toLowerCase());
            for (String v : p.getProperty("vips", "").split(",")) if (!v.isBlank()) vips.add(v.trim().toLowerCase());
            for (String v : p.getProperty("ignored", "").split(",")) if (!v.isBlank()) ignored.add(v.trim().toLowerCase());
            for (int i = 0; i < 4; i++) {
                posX[i] = Double.parseDouble(p.getProperty("posX" + i, "-1"));
                posY[i] = Double.parseDouble(p.getProperty("posY" + i, "-1"));
            }
            payTaxPercent = Double.parseDouble(p.getProperty("payTaxPercent", "2"));
            modernFont = Boolean.parseBoolean(p.getProperty("modernFont", "true"));
            hudFont = Boolean.parseBoolean(p.getProperty("hudFont", "false"));
            joinSummary = Boolean.parseBoolean(p.getProperty("joinSummary", "true"));
            countAll = Boolean.parseBoolean(p.getProperty("countAll", "false"));
            countPay = Boolean.parseBoolean(p.getProperty("countPay", "true"));
            countAh = Boolean.parseBoolean(p.getProperty("countAh", "true"));
            countShop = Boolean.parseBoolean(p.getProperty("countShop", "true"));
            countSell = Boolean.parseBoolean(p.getProperty("countSell", "true"));
            countOrder = Boolean.parseBoolean(p.getProperty("countOrder", "true"));
            countOther = Boolean.parseBoolean(p.getProperty("countOther", "true"));
            allExpenseRegex = p.getProperty("allExpenseRegex", "");
            allIncomeRegex = p.getProperty("allIncomeRegex", "");
            setupDone = Boolean.parseBoolean(p.getProperty("setupDone", "false"));
            intensity = Double.parseDouble(p.getProperty("intensity", "1"));
            payListSide = p.getProperty("payListSide", "left");
            auctionSnipe = Double.parseDouble(p.getProperty("auctionSnipe", "0"));
            expenseRegex = p.getProperty("expenseRegex", "");
            auctionMin = Double.parseDouble(p.getProperty("auctionMin", "0"));
            auctionSay = Boolean.parseBoolean(p.getProperty("auctionSay", "false"));
            String[] t = p.getProperty("tiers", "500000,5000000,25000000,250000000,1000000000").split(",");
            for (int i = 0; i < 5 && i < t.length; i++) tiers[i] = Double.parseDouble(t[i].trim());
            String on = p.getProperty("tierOn", "11111");
            for (int i = 0; i < 5 && i < on.length(); i++) tierOn[i] = on.charAt(i) == '1';
        } catch (Exception ignored) {
        }
    }

    static void save() {
        try {
            Properties p = new Properties();
            p.setProperty("effects", Boolean.toString(effects));
            p.setProperty("payWarn", Boolean.toString(payWarn));
            p.setProperty("ahConfirm", Boolean.toString(ahConfirm));
            p.setProperty("auctionShow", Boolean.toString(auctionShow));
            p.setProperty("tShortcut", Boolean.toString(tShortcut));
            p.setProperty("needMiddle", Boolean.toString(needMiddle));
            p.setProperty("shortMode", shortMode);
            p.setProperty("ahTitle", ahTitle);
            p.setProperty("payLimit", Double.toString(payLimit));
            p.setProperty("ahLimit", Double.toString(ahLimit));
            p.setProperty("regex", regex);
            p.setProperty("sounds", Boolean.toString(sounds));
            p.setProperty("flash", Boolean.toString(flash));
            p.setProperty("shake", Boolean.toString(shake));
            p.setProperty("auctionDist", Double.toString(auctionDist));
            p.setProperty("auctionMinutes", Double.toString(auctionMinutes));
            p.setProperty("taxPercent", Double.toString(taxPercent));
            p.setProperty("profitHud", Boolean.toString(profitHud));
            p.setProperty("payListMode", payListMode);
            p.setProperty("payListCount", Double.toString(payListCount));
            p.setProperty("goal", Double.toString(goal));
            p.setProperty("goalEffect", Boolean.toString(goalEffect));
            p.setProperty("goalMilestones", Boolean.toString(goalMilestones));
            p.setProperty("recordAlert", Boolean.toString(recordAlert));
            p.setProperty("modAt", Double.toString(modAt));
            p.setProperty("modTotal", Boolean.toString(modTotal));
            p.setProperty("modAnnounce", Boolean.toString(modAnnounce));
            p.setProperty("modTitle", modTitle);
            p.setProperty("mods", String.join(",", mods));
            p.setProperty("vips", String.join(",", vips));
            p.setProperty("ignored", String.join(",", ignored));
            for (int i = 0; i < 4; i++) {
                p.setProperty("posX" + i, Double.toString(posX[i]));
                p.setProperty("posY" + i, Double.toString(posY[i]));
            }
            p.setProperty("payTaxPercent", Double.toString(payTaxPercent));
            p.setProperty("modernFont", Boolean.toString(modernFont));
            p.setProperty("hudFont", Boolean.toString(hudFont));
            p.setProperty("joinSummary", Boolean.toString(joinSummary));
            p.setProperty("countAll", Boolean.toString(countAll));
            p.setProperty("countPay", Boolean.toString(countPay));
            p.setProperty("countAh", Boolean.toString(countAh));
            p.setProperty("countShop", Boolean.toString(countShop));
            p.setProperty("countSell", Boolean.toString(countSell));
            p.setProperty("countOrder", Boolean.toString(countOrder));
            p.setProperty("countOther", Boolean.toString(countOther));
            p.setProperty("allExpenseRegex", allExpenseRegex);
            p.setProperty("allIncomeRegex", allIncomeRegex);
            p.setProperty("setupDone", Boolean.toString(setupDone));
            p.setProperty("intensity", Double.toString(intensity));
            p.setProperty("payListSide", payListSide);
            p.setProperty("auctionSnipe", Double.toString(auctionSnipe));
            p.setProperty("expenseRegex", expenseRegex);
            p.setProperty("auctionMin", Double.toString(auctionMin));
            p.setProperty("auctionSay", Boolean.toString(auctionSay));
            StringBuilder tb = new StringBuilder();
            StringBuilder on = new StringBuilder();
            for (int i = 0; i < 5; i++) {
                tb.append(i > 0 ? "," : "").append((long) tiers[i]);
                on.append(tierOn[i] ? '1' : '0');
            }
            p.setProperty("tiers", tb.toString());
            p.setProperty("tierOn", on.toString());
            try (Writer w = Files.newBufferedWriter(file())) {
                p.store(w, "PayFX");
            }
        } catch (Exception ignored) {
        }
    }
}

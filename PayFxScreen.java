package de.payfx;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.DoubleFunction;

/** Menu (C key): configure everything. Click = toggle or change a value (left of the value = lower, right = higher). Mouse wheel scrolls. */
public class PayFxScreen extends Screen {
    private static final int ROW = 18, W = 300, TOP = 50;
    private static final double[] AMOUNTS = {100e3, 250e3, 500e3, 1e6, 2e6, 5e6, 10e6, 25e6, 50e6, 100e6, 250e6, 500e6, 1e9, 2e9, 5e9, 10e9};
    private static final double[] TAX = {0, 1, 2, 3, 4, 5, 7.5, 10, 12.5, 15, 20, 25, 30};
    private static final double[] MODAT = {0, 1e6, 5e6, 10e6, 25e6, 50e6, 100e6, 250e6, 500e6, 1e9};
    private static final double[] GOALS = {0, 10e6, 50e6, 100e6, 250e6, 500e6, 1e9, 5e9, 10e9};
    private static final double[] INTENS = {0.25, 0.5, 1, 1.5, 2};
    private static final double[] COUNTS = {3, 5, 8, 10};
    private static final double[] SNIPE = {0, 5, 10, 20, 30, 60};
    private static final double[] MINUTES = {0, 1, 2, 3, 5, 10, 15, 30, 60};
    private static final double[] MINBID = {0, 100e3, 500e3, 1e6, 5e6, 10e6, 50e6, 100e6, 500e6, 1e9};
    private static final double[] DISTS = {1.5, 2.0, 2.5, 3.0, 4.0, 5.0, 6.0};

    private abstract static class Row {
        final String label;
        Row(String label) { this.label = label; }
        String label() { return label; }
        abstract String value();
        abstract int color();
        abstract void click(int dir);
        boolean header() { return false; }
    }

    private final List<Row> rows = new ArrayList<>();
    private double scroll;
    private int x0;
    private EditBox ahBox, rxBox;
    private boolean rxOk = true;

    private final List<Row> all = new ArrayList<>();
    private EditBox searchBox;
    private String query = "";

    private void applyFilter() {
        String q = query.trim().toLowerCase(java.util.Locale.ROOT);
        rows.clear();
        if (q.isEmpty()) {
            rows.addAll(all);
        } else {
            Row hd = null;
            for (Row r : all) {
                if (r.header()) {
                    hd = r;
                    continue;
                }
                if (r.label().toLowerCase(java.util.Locale.ROOT).contains(q)) {
                    if (hd != null) {
                        rows.add(hd);
                        hd = null;
                    }
                    rows.add(r);
                }
            }
        }
        scroll = 0;
    }

    private void initSearch(int bx, int by) {
        if (all.isEmpty()) all.addAll(rows);
        searchBox = new EditBox(font, bx, by, W, 14, Component.literal("Search"));
        searchBox.setMaxLength(40);
        searchBox.setValue(query);
        searchBox.setResponder(v -> {
            query = v;
            applyFilter();
        });
        addWidget(searchBox);
        applyFilter();
    }

    private void drawSearch(GuiGraphics g, int mx, int my, float delta) {
        searchBox.render(g, mx, my, delta);
        if (query.isEmpty() && !searchBox.isFocused()) Ui.text(g, font, "Search settings ...", searchBox.getX() + 4, searchBox.getY() + 3, 0xFF7A7A90);
    }

    private Row header(String text) {
        return new Row(text) {
            String value() { return ""; }
            int color() { return 0; }
            void click(int dir) {}
            boolean header() { return true; }
        };
    }

    private Row toggle(String label, BooleanSupplier get, Consumer<Boolean> set) {
        return new Row(label) {
            String value() { return get.getAsBoolean() ? "ON" : "OFF"; }
            int color() { return get.getAsBoolean() ? 0xFF5CFF7A : 0xFFFF6A6A; }
            void click(int dir) { set.accept(!get.getAsBoolean()); }
        };
    }

    private Row stepper(String label, double[] list, DoubleSupplier get, DoubleConsumer set, DoubleFunction<String> fmt) {
        return new Row(label) {
            String value() { return "<  " + fmt.apply(get.getAsDouble()) + "  >"; }
            int color() { return 0xFFFFFFFF; }
            void click(int dir) {
                int best = 0;
                for (int i = 0; i < list.length; i++) {
                    if (Math.abs(list[i] - get.getAsDouble()) < Math.abs(list[best] - get.getAsDouble())) best = i;
                }
                int n = Math.max(0, Math.min(list.length - 1, best + dir));
                set.accept(list[n]);
            }
        };
    }

    private Row action(String label, String valueText, Runnable r) {
        return new Row(label) {
            String value() { return valueText; }
            int color() { return 0xFFFFD166; }
            void click(int dir) { r.run(); }
        };
    }

    private void setTier(int i, double v) {
        double lo = i > 0 ? Cfg.tiers[i - 1] : 0;
        double hi = i < 4 ? Cfg.tiers[i + 1] : Double.MAX_VALUE;
        Cfg.tiers[i] = Math.max(lo, Math.min(hi, v));
    }

    public PayFxScreen() {
        super(Component.literal("PayFX"));
        rows.add(action(">> STATISTICS & CHARTS <<", "open", () -> Minecraft.getInstance().setScreen(new HistoryScreen())));
        rows.add(action(">> AUCTION LIST (search) <<", "open", () -> Minecraft.getInstance().setScreen(new AuctionScreen())));
        rows.add(action(">> MOVE SCREEN ELEMENTS <<", "open", () -> Minecraft.getInstance().setScreen(new HudLayoutScreen())));
        rows.add(action(">> TWITCH (viewers, chat) <<", "open", () -> Minecraft.getInstance().setScreen(new TwMenuScreen())));
        rows.add(action(">> TEXT EDITOR (own texts) <<", "open", () -> Minecraft.getInstance().setScreen(new TextEditorScreen())));
        rows.add(action(">> SETUP ASSISTANT <<", "open", () -> Minecraft.getInstance().setScreen(new SetupScreen())));
        rows.add(toggle("Count EVERYTHING (AH, /shop, selling)", () -> Cfg.countAll, v -> Cfg.countAll = v));
        rows.add(header("What counts in the statistics"));
        rows.add(toggle("Payments (received and sent)", () -> Cfg.countPay, v -> Cfg.countPay = v));
        rows.add(toggle("AH purchases / sales     [AH]", () -> Cfg.countAh, v -> Cfg.countAh = v));
        rows.add(toggle("/shop purchases          [Shop]", () -> Cfg.countShop, v -> Cfg.countShop = v));
        rows.add(toggle("Selling (/sell)          [Sell]", () -> Cfg.countSell, v -> Cfg.countSell = v));
        rows.add(toggle("Orders                   [Order]", () -> Cfg.countOrder, v -> Cfg.countOrder = v));
        rows.add(toggle("Everything else          [Other]", () -> Cfg.countOther, v -> Cfg.countOther = v));
        rows.add(header("Profiles  (all PayFX settings)"));
        rows.add(action("Save current settings as 'streaming'", "save", () -> Extras.saveProfile("streaming")));
        rows.add(action("Save current settings as 'normal'", "save", () -> Extras.saveProfile("normal")));
        for (String pn : Extras.profileNames()) {
            rows.add(action("Load profile: " + pn, "load", () -> {
                Extras.loadProfile(pn);
                Minecraft.getInstance().setScreen(new PayFxScreen());
            }));
        }
        rows.add(header("Display"));
        rows.add(toggle("Summary in chat when joining", () -> Cfg.joinSummary, v -> Cfg.joinSummary = v));
        rows.add(toggle("Modern font on screen: HUD + texts (OFF = Minecraft)", () -> Cfg.hudFont, v -> Cfg.hudFont = v));
        rows.add(toggle("Modern font in menus  (OFF = Minecraft font)", () -> Cfg.modernFont, v -> Cfg.modernFont = v));
        rows.add(header("Payment effects"));
        rows.add(toggle("Effects (master switch)", () -> Cfg.effects, v -> Cfg.effects = v));
        rows.add(toggle("Sounds", () -> Cfg.sounds, v -> Cfg.sounds = v));
        rows.add(toggle("Screen flash", () -> Cfg.flash, v -> Cfg.flash = v));
        rows.add(toggle("Camera shake (Crazy)", () -> Cfg.shake, v -> Cfg.shake = v));
        rows.add(stepper("Effect intensity (particles)", INTENS, () -> Cfg.intensity, v -> Cfg.intensity = v, d -> (int) (d * 100) + "%"));
        rows.add(header("Test effects (click to preview)"));
        String[] tn = {"Small", "Medium", "Large", "Huge", "Crazy"};
        double[] ta = {1e6, 10e6, 100e6, 500e6, 2e9};
        for (int i = 0; i < tn.length; i++) {
            final double amt = ta[i];
            rows.add(action("Test: " + tn[i], PayFx.fmt(amt), () -> PayFx.trigger(Minecraft.getInstance(), "TestPlayer", amt)));
        }
        rows.add(header("Tiers: amount above which the tier applies"));
        String[] names = {"Small", "Medium", "Large", "Huge", "Crazy"};
        for (int i = 0; i < 5; i++) {
            final int k = i;
            rows.add(stepper(names[i] + " above", AMOUNTS, () -> Cfg.tiers[k], v -> setTier(k, v), PayFx::fmt));
            rows.add(toggle(names[i] + " effect", () -> Cfg.tierOn[k], v -> Cfg.tierOn[k] = v));
        }
        rows.add(header("Warnings"));
        rows.add(toggle("Pay warning", () -> Cfg.payWarn, v -> Cfg.payWarn = v));
        rows.add(stepper("  above", AMOUNTS, () -> Cfg.payLimit, v -> Cfg.payLimit = v, PayFx::fmt));
        rows.add(action("  type your own amount", "type", () -> Minecraft.getInstance().setScreen(new NumberScreen(this, "Pay warning above", () -> Cfg.payLimit, v -> Cfg.payLimit = v, PayFx::fmt))));
        rows.add(toggle("AH confirmation", () -> Cfg.ahConfirm, v -> Cfg.ahConfirm = v));
        rows.add(stepper("  above", AMOUNTS, () -> Cfg.ahLimit, v -> Cfg.ahLimit = v, PayFx::fmt));
        rows.add(action("  type your own amount", "type", () -> Minecraft.getInstance().setScreen(new NumberScreen(this, "AH confirmation above", () -> Cfg.ahLimit, v -> Cfg.ahLimit = v, PayFx::fmt))));
        rows.add(header("Auction"));
        rows.add(toggle("Show auction", () -> Cfg.auctionShow, v -> Cfg.auctionShow = v));
        rows.add(stepper("Item distance", DISTS, () -> Cfg.auctionDist, v -> Cfg.auctionDist = v, d -> d + " blocks"));
        rows.add(stepper("Duration (0 = no limit)", MINUTES, () -> Cfg.auctionMinutes, v -> Cfg.auctionMinutes = v, d -> d == 0 ? "no limit" : (int) (double) d + " min"));
        rows.add(action("  type your own duration (minutes)", "type", () -> Minecraft.getInstance().setScreen(new NumberScreen(this, "Auction duration in minutes (0 = no limit)", () -> Cfg.auctionMinutes, v -> Cfg.auctionMinutes = v, d -> d == 0 ? "no limit" : (long) d + " min"))));
        rows.add(stepper("Minimum bid", MINBID, () -> Cfg.auctionMin, v -> Cfg.auctionMin = v, d -> d == 0 ? "none" : PayFx.fmt(d)));
        rows.add(action("  type your own minimum bid", "type", () -> Minecraft.getInstance().setScreen(new NumberScreen(this, "Auction minimum bid", () -> Cfg.auctionMin, v -> Cfg.auctionMin = v, d -> d == 0 ? "none" : PayFx.fmt(d)))));
        rows.add(toggle("Announce leader in chat", () -> Cfg.auctionSay, v -> Cfg.auctionSay = v));
        rows.add(stepper("Anti-sniping (extend on late bid)", SNIPE, () -> Cfg.auctionSnipe, v -> Cfg.auctionSnipe = v, d -> d == 0 ? "off" : (int) (double) d + " s"));
        rows.add(header("Rank for big payers (MOD)"));
        rows.add(stepper("Whoever pays you this much becomes MOD", MODAT, () -> Cfg.modAt, v -> Cfg.modAt = v, d -> d == 0 ? "off" : PayFx.fmt(d)));
        rows.add(action("  type your own amount", "type", () -> Minecraft.getInstance().setScreen(new NumberScreen(this, "Amount to become MOD", () -> Cfg.modAt, v -> Cfg.modAt = v, d -> d == 0 ? "off" : PayFx.fmt(d)))));
        rows.add(toggle("Everything they paid you counts (OFF = one single payment)", () -> Cfg.modTotal, v -> Cfg.modTotal = v));
        rows.add(toggle("Show \"X is now a MOD\" on screen", () -> Cfg.modAnnounce, v -> Cfg.modAnnounce = v));
        rows.add(action("Test: new MOD announcement", "play", () -> Mods.announce(Minecraft.getInstance(), "TestPlayer")));
        rows.add(action("Show the mod list in chat", "show", () -> PayFx.say(Minecraft.getInstance(), "Mods: " + (Cfg.mods.isEmpty() ? "(nobody yet)" : String.join(", ", Cfg.mods)))));
        rows.add(header("Profit & statistics"));
        rows.add(stepper("Tax on income (received)", TAX, () -> Cfg.taxPercent, v -> Cfg.taxPercent = v, d -> d + "%"));
        rows.add(stepper("Tax on sent payments (/pay)", TAX, () -> Cfg.payTaxPercent, v -> Cfg.payTaxPercent = v, d -> d + "%"));
        rows.add(toggle("Show session profit on screen", () -> Cfg.profitHud, v -> Cfg.profitHud = v));
        rows.add(stepper("Daily profit goal (bar on screen)", GOALS, () -> Cfg.goal, v -> Cfg.goal = v, d -> d == 0 ? "off" : PayFx.fmt(d)));
        rows.add(toggle("Big effect when the daily goal is reached", () -> Cfg.goalEffect, v -> Cfg.goalEffect = v));
        rows.add(toggle("Pop-ups at 25 / 50 / 75 % of the goal", () -> Cfg.goalMilestones, v -> Cfg.goalMilestones = v));
        rows.add(action("Test: daily goal effect", "play", () -> TwFx.dailyGoal("Profit today: +" + PayFx.fmt(Cfg.goal > 0 ? Cfg.goal : 10_000_000))));
        rows.add(action("Test: 50 % pop-up", "play", () -> TwFx.milestone("50% OF DAILY GOAL", "5M to go")));
        rows.add(action("  type your own daily goal", "type", () -> Minecraft.getInstance().setScreen(new NumberScreen(this, "Daily profit goal", () -> Cfg.goal, v -> Cfg.goal = v, d -> d == 0 ? "off" : PayFx.fmt(d)))));
        rows.add(new Row("Pay list on screen (last 5)") {
            String value() {
                return switch (Cfg.payListMode) {
                    case "received" -> "received only (green)";
                    case "sent" -> "sent only (red)";
                    case "off" -> "off";
                    default -> "both";
                };
            }
            int color() {
                return switch (Cfg.payListMode) {
                    case "received" -> 0xFF66FF99;
                    case "sent" -> 0xFFFF6A6A;
                    case "off" -> 0xFF7A7A90;
                    default -> 0xFFFFD166;
                };
            }
            void click(int dir) {
                String[] m = {"both", "received", "sent", "off"};
                int i = 0;
                for (int k = 0; k < m.length; k++) if (m[k].equals(Cfg.payListMode)) i = k;
                Cfg.payListMode = m[(i + (dir > 0 ? 1 : m.length - 1)) % m.length];
            }
        });
        rows.add(stepper("Pay list entries", COUNTS, () -> Cfg.payListCount, v -> Cfg.payListCount = v, d -> Integer.toString((int) (double) d)));
        rows.add(new Row("Pay list position") {
            String value() { return Cfg.payListSide.equals("right") ? "top right" : "top left"; }
            int color() { return 0xFFFFD166; }
            void click(int dir) { Cfg.payListSide = Cfg.payListSide.equals("right") ? "left" : "right"; }
        });
        rows.add(action("Export statistics (CSV)", "export", () -> {
            String f = History.export();
            Minecraft m = Minecraft.getInstance();
            PayFx.say(m, f == null ? "Export failed." : "Exported to " + f);
        }));
        rows.add(action("Statistics (profit, history)", "open", () -> {
            Minecraft m = Minecraft.getInstance();
            m.setScreen(new HistoryScreen());
        }));
        rows.add(action("Auction log (worth, search)", "open", () -> {
            Minecraft m = Minecraft.getInstance();
            m.setScreen(new AuctionScreen());
        }));
        rows.add(header("Shortcut (T key)"));
        rows.add(toggle("T shortcut (block in view)", () -> Cfg.tShortcut, v -> Cfg.tShortcut = v));
        rows.add(toggle("Only with mouse wheel pressed", () -> Cfg.needMiddle, v -> Cfg.needMiddle = v));
        rows.add(new Row("Command") {
            String value() { return "/" + Cfg.shortMode + "  (click)"; }
            int color() { return 0xFFFFD166; }
            void click(int dir) { Cfg.shortMode = Cfg.shortMode.equals("ah") ? "order" : "ah"; }
        });
    }

    @Override
    protected void init() {
        x0 = (width - W) / 2;
        initSearch(x0, 26);
        ahBox = new EditBox(font, x0, height - 64, W, 14, Component.literal("Auction house title"));
        ahBox.setMaxLength(60);
        ahBox.setValue(Cfg.ahTitle);
        ahBox.setResponder(v -> {
            Cfg.ahTitle = v;
            Cfg.save();
        });
        addWidget(ahBox);
        rxBox = new EditBox(font, x0, height - 38, W, 14, Component.literal("Payment pattern"));
        rxBox.setMaxLength(400);
        rxBox.setValue(Cfg.regex);
        rxBox.setResponder(v -> rxOk = PayFx.setRegex(v));
        addWidget(rxBox);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    private int contentH() {
        return rows.size() * ROW;
    }

    private void clampScroll() {
        int max = Math.max(0, contentH() + TOP + 90 - height);
        scroll = Math.max(-max, Math.min(0, scroll));
    }

    private final long openedAt = System.currentTimeMillis();

    private static int lerp(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int gg = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return 0xFF000000 | (r << 16) | (gg << 8) | bl;
    }

    /** Slowly moving gold <-> violet accent colour. */
    private static int accent(double phase) {
        float t = (float) (0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 900.0 + phase));
        return lerp(0xFFD166, 0xB06CFF, t);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        try {
            renderInner(g, mx, my, delta);
        } catch (RuntimeException e) {
            Safe.screenFailed(e);
        }
    }

    private void renderInner(GuiGraphics g, int mx, int my, float delta) {
        float fade = Math.min(1f, (System.currentTimeMillis() - openedAt) / 200f);
        g.fillGradient(0, 0, width, height, ((int) (fade * 170) << 24) | 0x050510, ((int) (fade * 225) << 24) | 0x140A28);
        clampScroll();
        x0 = (width - W) / 2;
        int listBottom = height - 80;

        // card behind the list
        g.fill(x0 - 6, TOP - 6, x0 + W + 6, listBottom + 2, accent(0) & 0x40FFFFFF | 0x40000000);
        g.fill(x0 - 5, TOP - 5, x0 + W + 5, listBottom + 1, 0xE00C0C16);

        int y = TOP + (int) scroll;
        int idx = 0;
        for (Row r : rows) {
            if (y + ROW > TOP - 4 && y < listBottom) {
                int top = Math.max(y, TOP - 4), bot = Math.min(y + ROW, listBottom);
                if (r.header()) {
                    g.fill(x0, y + 3, x0 + W, y + ROW - 1, 0xFF22163F);
                    g.fill(x0, y + 3, x0 + 3, y + ROW - 1, accent(idx * 0.7));
                    Ui.text(g, font, r.label().toUpperCase(), x0 + 9, y + 6, 0xFFFFD166);
                } else {
                    String v = r.value();
                    boolean hov = mx >= x0 && mx < x0 + W && my >= Math.max(y, TOP - 4) && my < Math.min(y + ROW - 1, listBottom);
                    boolean big = r.label().startsWith(">>");
                    if (big) {
                        int c1 = hov ? 0xFF6A3FC0 : 0xFF4A2A90, c2 = hov ? 0xFFB07A20 : 0xFF8A5A10;
                        g.fillGradient(x0, y, x0 + W, y + ROW - 1, c1, c2);
                        String t = r.label().replace(">>", "").replace("<<", "").trim();
                        Ui.text(g, font, t, x0 + (W - Ui.w(font, t)) / 2, y + 5, 0xFFFFFFFF);
                    } else {
                        g.fill(x0, y, x0 + W, y + ROW - 1, hov ? 0xFF20202F : 0xFF14141E);
                        if (hov) g.fill(x0, y, x0 + 2, y + ROW - 1, accent(idx * 0.3));
                        Ui.text(g, font, r.label(), x0 + 9, y + 5, 0xFFE8E8F4);
                        if (v.equals("ON") || v.equals("OFF")) {
                            boolean on = v.equals("ON");
                            int px = x0 + W - 34, py = y + 4;
                            g.fill(px, py, px + 26, py + 10, on ? 0xFF2E9A55 : 0xFF5A2A2A);
                            g.fill(on ? px + 16 : px + 1, py + 1, on ? px + 25 : px + 10, py + 9, 0xFFFFFFFF);
                        } else if (v.startsWith("<")) {
                            String mid = v.substring(1, v.length() - 1).trim();
                            boolean leftHalf = mx < x0 + W - 70;
                            int rx = x0 + W - 8;
                            Ui.text(g, font, ">", rx - Ui.w(font, ">"), y + 5, hov && !leftHalf ? 0xFFFFFFFF : 0xFFFFD166);
                            int mrx = rx - Ui.w(font, ">") - 6;
                            Ui.text(g, font, mid, mrx - Ui.w(font, mid), y + 5, 0xFFFFFFFF);
                            Ui.text(g, font, "<", mrx - Ui.w(font, mid) - 6 - Ui.w(font, "<"), y + 5, hov && leftHalf ? 0xFFFFFFFF : 0xFFFFD166);
                        } else if (!v.isEmpty()) {
                            int bw = Ui.w(font, v) + 12;
                            int bxx = x0 + W - 8 - bw;
                            g.fill(bxx, y + 2, bxx + bw, y + ROW - 3, hov ? 0xFF3A2A66 : 0xFF2A1A4A);
                            Ui.text(g, font, v, bxx + 6, y + 5, r.color());
                        }
                    }
                }
            }
            y += ROW;
            idx++;
        }

        // scrollbar
        int viewH = listBottom - TOP;
        int total = contentH();
        if (total > viewH) {
            int barH = Math.max(14, viewH * viewH / total);
            double maxScroll = total - viewH + 10;
            int barY = TOP + (int) ((-scroll / maxScroll) * (viewH - barH));
            g.fill(x0 + W + 2, TOP, x0 + W + 4, listBottom, 0xFF1A1A28);
            g.fill(x0 + W + 2, barY, x0 + W + 4, barY + barH, accent(0));
        }

        // header + footer
        g.fillGradient(0, 0, width, TOP - 6, 0xF00A0A14, 0xC00A0A14);
        g.fill(0, TOP - 7, width, TOP - 6, accent(0));
        g.fill(0, listBottom + 2, width, height, 0xF00A0A14);
        g.fill(0, listBottom + 2, width, listBottom + 3, accent(1.5));
        Ui.text(g, font, "Auction house window title (part of the title, e.g. auction)", x0, height - 76, 0xFFB8B8C8);
        Ui.text(g, font, "Payment pattern (regex with name / num / suf)" + (rxOk ? "" : "  - INVALID"), x0, height - 50, rxOk ? 0xFFB8B8C8 : 0xFFFF6A6A);
        ahBox.render(g, mx, my, delta);
        drawSearch(g, mx, my, delta);
        rxBox.render(g, mx, my, delta);

        String title = "P A Y F X";
        int tx = (width - Ui.w(font, title)) / 2;
        for (int i = 0; i < title.length(); i++) {
            String ch = title.substring(i, i + 1);
            Ui.text(g, font, ch, tx, 10, accent(i * 0.5));
            tx += Ui.w(font, ch);
        }
        String hint = "Click a row: switch / change value (left of value = lower, right = higher)   Wheel: scroll   C / ESC: close";
        Ui.text(g, font, hint, (width - Ui.w(font, hint)) / 2, height - 14, 0xFF7A7A90);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        if (my < TOP - 6 || my > height - 80 || mx < x0 || mx >= x0 + W) return super.mouseClicked(event, doubleClick);
        int i = (int) ((my - TOP - scroll) / ROW);
        if (i >= 0 && i < rows.size()) {
            Row r = rows.get(i);
            if (!r.header()) {
                int dir = mx < x0 + W - 70 ? -1 : 1;
                r.click(dir);
                Cfg.save();
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll += scrollY * 24.0;
        clampScroll();
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (getFocused() instanceof EditBox) return super.keyPressed(event);
        if (event.key() == GLFW.GLFW_KEY_C) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }
}

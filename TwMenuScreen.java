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

/** Menu (J key): switches, values and status. */
public class TwMenuScreen extends Screen {
    private static final int ROW = 18, W = 320;
    private static final double[] LINES = {4, 6, 8, 10, 15};
    private static final double[] FADE = {0, 10, 20, 30, 60, 120};
    private static final double[] FGOAL = {0, 100, 500, 1000, 2500, 5000, 10000, 50000};
    private static final double[] BOTMIN = {0, 5, 10, 15, 20, 30, 45, 60, 120};
    private static final double[] SIZES = {100, 125, 150, 175, 200, 250, 300, 400, 500};
    private static final double[] YTPOLL = {10, 15, 20, 30, 60};
    private static final double[] YTSTATS = {15, 30, 60, 120};
    private static final double[] REFRESH = {1, 2, 5, 10, 15, 30, 60, 120};

    private abstract static class Row {
        final String label;
        Row(String l) { label = l; }
        abstract String value();
        abstract int color();
        abstract void click(int dir);
        boolean header() { return false; }
        int accent() { return TwitchHud.PURPLE; }
    }

    private final List<Row> rows = new ArrayList<>();
    private int x0, top;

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
                if (r.label.toLowerCase(java.util.Locale.ROOT).contains(q)) {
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

    private Row header(String t, int accentColor) {
        return new Row(t) {
            int accent() { return accentColor; }
            String value() { return ""; }
            int color() { return 0; }
            void click(int d) {}
            boolean header() { return true; }
        };
    }

    private Row header(String t) {
        return header(t, TwitchHud.PURPLE);
    }

    private Row toggle(String l, BooleanSupplier get, Consumer<Boolean> set) {
        return new Row(l) {
            String value() { return get.getAsBoolean() ? "ON" : "OFF"; }
            int color() { return get.getAsBoolean() ? 0xFF5CFF7A : 0xFFFF6A6A; }
            void click(int d) { set.accept(!get.getAsBoolean()); }
        };
    }

    private Row stepper(String l, double[] list, DoubleSupplier get, DoubleConsumer set, String unit) {
        return new Row(l) {
            String value() { return "<  " + (int) get.getAsDouble() + unit + "  >"; }
            int color() { return 0xFFFFFFFF; }
            void click(int d) {
                int best = 0;
                for (int i = 0; i < list.length; i++) if (Math.abs(list[i] - get.getAsDouble()) < Math.abs(list[best] - get.getAsDouble())) best = i;
                set.accept(list[Math.max(0, Math.min(list.length - 1, best + d))]);
            }
        };
    }

    private Row action(String l, String v, Runnable r) {
        return new Row(l) {
            String value() { return v; }
            int color() { return 0xFFFFD166; }
            void click(int d) { r.run(); }
        };
    }

    public TwMenuScreen() {
        super(Component.literal("TwitchHUD"));
        rows.add(header("Mystery box challenge", 0xFFFFD166));
        rows.add(toggle("Show the mystery box price on screen", () -> BoxChallenge.enabled, v -> {
            BoxChallenge.enabled = v;
            BoxChallenge.save();
        }));
        rows.add(toggle("Price goes up when I /pay exactly the price", () -> BoxChallenge.auto, v -> {
            BoxChallenge.auto = v;
            BoxChallenge.save();
        }));
        rows.add(action("Next price  (price + step)", "+", BoxChallenge::next));
        rows.add(action("Previous price", "-", BoxChallenge::prev));
        rows.add(action("Back to the start price", "reset", BoxChallenge::reset));
        rows.add(action("  type the current price", "type", () -> Minecraft.getInstance().setScreen(new NumberScreen(this, "Mystery box price now",
                () -> BoxChallenge.price, v -> {
                    BoxChallenge.price = v;
                    BoxChallenge.changed(false);
                }, PayFx::fmt))));
        rows.add(action("  type the step (how much more each box)", "type", () -> Minecraft.getInstance().setScreen(new NumberScreen(this, "Step per box",
                () -> BoxChallenge.step, v -> {
                    BoxChallenge.step = v;
                    BoxChallenge.save();
                }, PayFx::fmt))));
        rows.add(action("  type the start price", "type", () -> Minecraft.getInstance().setScreen(new NumberScreen(this, "Start price",
                () -> BoxChallenge.start, v -> {
                    BoxChallenge.start = v;
                    BoxChallenge.save();
                }, PayFx::fmt))));
        rows.add(header("Movable boxes  (move them with the layout button)", 0xFFFFD166));
        for (int wi = 0; wi < Widgets.N; wi++) {
            final int k = wi;
            rows.add(toggle(Widgets.NAMES[wi], () -> Widgets.on[k], v -> {
                Widgets.on[k] = v;
                Widgets.save();
            }));
        }
        rows.add(header("Stream mode"));
        rows.add(toggle("STREAM MODE: no YT/Kick chat or alerts, only numbers", () -> TwCfg.streamMode, v -> TwCfg.streamMode = v));
        rows.add(toggle("Switch on automatically when Twitch goes live", () -> TwCfg.autoStream, v -> TwCfg.autoStream = v));
        rows.add(toggle("Corner dot when a message arrives (red YouTube, green Kick)", () -> TwCfg.msgDots, v -> TwCfg.msgDots = v));
        rows.add(action("Test: show both dots", "show", () -> {
            YtApi.lastMsg = System.currentTimeMillis();
            KickApi.lastMsg = System.currentTimeMillis();
        }));
        rows.add(header("Platforms  (OFF = hidden and not connected)"));
        rows.add(toggle("Twitch ON / OFF", () -> TwCfg.enabled, v -> {
            TwCfg.enabled = v;
            TwChat.restart();
            TwApi.restart();
        }));
        rows.add(toggle("YouTube ON / OFF", () -> YtCfg.enabled, v -> {
            YtCfg.enabled = v;
            YtApi.restart();
        }));
        rows.add(toggle("Kick ON / OFF", () -> KickCfg.enabled, v -> {
            KickCfg.enabled = v;
            KickApi.restart();
        }));
        rows.add(header("Show on screen"));
        rows.add(stepper("HUD text size (stats + chat)", SIZES, () -> TwCfg.hudScale, v -> TwCfg.hudScale = v, " %"));
        rows.add(toggle("Stats block (live / viewers / followers)", () -> TwCfg.showStats, v -> TwCfg.showStats = v));
        rows.add(toggle("Show viewers", () -> TwCfg.showViewers, v -> TwCfg.showViewers = v));
        rows.add(toggle("Show followers", () -> TwCfg.showFollowers, v -> TwCfg.showFollowers = v));
        rows.add(toggle("Show chatters (people in chat)", () -> TwCfg.showChatters, v -> TwCfg.showChatters = v));
        rows.add(toggle("Smooth viewer animation (cosmetic)", () -> TwCfg.smooth, v -> TwCfg.smooth = v));
        rows.add(toggle("Show stream uptime", () -> TwCfg.showUptime, v -> TwCfg.showUptime = v));
        rows.add(toggle("Show peak viewers", () -> TwCfg.showPeak, v -> TwCfg.showPeak = v));
        rows.add(stepper("Follower goal (bar, 0 = off)", FGOAL, () -> TwCfg.followGoal, v -> TwCfg.followGoal = v, ""));
        rows.add(action("  type your own follower goal", "type", () -> Minecraft.getInstance().setScreen(new NumberScreen(this, "Follower goal", () -> TwCfg.followGoal, v -> TwCfg.followGoal = v, d -> d == 0 ? "off" : TwitchHud.num((long) d)))));
        rows.add(toggle("Effect when the follower goal is reached", () -> TwCfg.goalFx, v -> TwCfg.goalFx = v));
        rows.add(action("Test: goal reached effect", "play", () -> TwFx.goal("GOAL REACHED!", "5K followers!", 5000)));
        rows.add(toggle("List of latest followers", () -> TwCfg.showFollowerList, v -> TwCfg.showFollowerList = v));
        rows.add(toggle("Alert + sound on new follower", () -> TwCfg.followAlert, v -> TwCfg.followAlert = v));
        rows.add(toggle("Alerts for subs, gifts, raids, bits", () -> TwCfg.eventAlerts, v -> TwCfg.eventAlerts = v));
        rows.add(toggle("Raid effect (flames, bars, thunder)", () -> TwCfg.raidFx, v -> TwCfg.raidFx = v));
        rows.add(action("Test: new follower effect", "play", () -> TwFx.follow("TestFollower")));
        rows.add(action("Test: raid effect", "play", () -> TwFx.raid("TestStreamer", 250)));
        rows.add(toggle("CRAZY effect on Twitch subs / resubs / gifts", () -> TwCfg.subFx, v -> TwCfg.subFx = v));
        rows.add(action("Test: Twitch sub effect", "play", () -> TwFx.sub("NEW SUB!", "TestSubscriber")));
        rows.add(header("Chat filter"));
        rows.add(toggle("Show badges ([MOD] [VIP] [SUB])", () -> TwCfg.showBadges, v -> TwCfg.showBadges = v));
        rows.add(toggle("Sound when your name / keyword is written", () -> TwCfg.hlSound, v -> TwCfg.hlSound = v));
        rows.add(toggle("Hide chat commands (!...)", () -> TwCfg.hideCommands, v -> TwCfg.hideCommands = v));
        rows.add(toggle("Hide chat bots (Nightbot, ...)", () -> TwCfg.hideBots, v -> TwCfg.hideBots = v));
        rows.add(stepper("Fade chat out after (0 = never)", FADE, () -> TwCfg.chatFade, v -> TwCfg.chatFade = v, " s"));
        rows.add(toggle("Twitch chat (purple)", () -> TwCfg.showChat, v -> TwCfg.showChat = v));
        rows.add(stepper("Chat lines", LINES, () -> TwCfg.chatLines, v -> TwCfg.chatLines = v, ""));
        rows.add(toggle("Also write chat into Minecraft chat", () -> TwCfg.chatInMc, v -> TwCfg.chatInMc = v));
        rows.add(header("YouTube  (red)", YtCfg.RED));
        rows.add(toggle("Show YouTube viewers next to Twitch viewers", () -> YtCfg.showViewers, v -> YtCfg.showViewers = v));
        rows.add(toggle("Show subscribers (under followers)", () -> YtCfg.showSubs, v -> YtCfg.showSubs = v));
        rows.add(toggle("YouTube chat (red)", () -> YtCfg.showChat, v -> YtCfg.showChat = v));
        rows.add(toggle("Also write YouTube chat into Minecraft chat", () -> YtCfg.chatInMc, v -> YtCfg.chatInMc = v));
        rows.add(toggle("Toast + sound on new subscriber (like a follower)", () -> YtCfg.subFx, v -> YtCfg.subFx = v));
        rows.add(action("Test: YouTube subscriber toast", "play", () -> TwFx.ytSub(12345)));
        rows.add(toggle("CRAZY effect on new channel member (paid)", () -> YtCfg.memberFx, v -> YtCfg.memberFx = v));
        rows.add(action("Test: YouTube member effect", "play", () -> TwFx.ytMember("TestMember")));
        rows.add(toggle("Plain banner instead (when effect is off)", () -> YtCfg.subAlert, v -> YtCfg.subAlert = v));
        rows.add(stepper("Read YouTube chat every", YTPOLL, () -> YtCfg.chatPoll, v -> YtCfg.chatPoll = v, " s"));
        rows.add(stepper("Refresh YouTube viewers every", YTSTATS, () -> YtCfg.statsRefresh, v -> YtCfg.statsRefresh = v, " s"));
        rows.add(toggle("Slow down automatically below 30% quota", () -> YtCfg.autoSlow, v -> YtCfg.autoSlow = v));
        rows.add(action("Test: YouTube chat message", "show", YtApi::test));
        rows.add(action("Reconnect YouTube", "go", YtApi::restart));
        rows.add(header("Kick  (green)", KickCfg.GREEN));
        rows.add(toggle("Show Kick viewers", () -> KickCfg.showViewers, v -> KickCfg.showViewers = v));
        rows.add(toggle("Show Kick followers", () -> KickCfg.showFollowers, v -> KickCfg.showFollowers = v));
        rows.add(toggle("Kick chat (green)", () -> KickCfg.showChat, v -> KickCfg.showChat = v));
        rows.add(toggle("Also write Kick chat into Minecraft chat", () -> KickCfg.chatInMc, v -> KickCfg.chatInMc = v));
        rows.add(toggle("Toast + sound on new Kick follower", () -> KickCfg.followFx, v -> KickCfg.followFx = v));
        rows.add(action("Test: Kick follower toast", "play", () -> TwFx.kickFollow(1234)));
        rows.add(toggle("Crazy effect on Kick subs", () -> KickCfg.subFx, v -> KickCfg.subFx = v));
        rows.add(action("Test: Kick chat message", "show", KickApi::test));
        rows.add(action("Reconnect Kick  (channel: /kick channel <name>)", "go", KickApi::restart));
        rows.add(header("Chat bot  (writes into your Twitch chat)"));
        rows.add(toggle("Bot ON / OFF  (needs permission user:write:chat)", () -> TwBot.enabled, v -> TwBot.enabled = v));
        rows.add(stepper("Timed message every (0 = off, only while live)", BOTMIN, () -> TwBot.timerMin, v -> TwBot.setTimer((int) v), " min"));
        rows.add(toggle("Thank new followers", () -> TwBot.thankFollow, v -> TwBot.thankFollow = v));
        rows.add(toggle("Thank subs and gift subs", () -> TwBot.thankSub, v -> TwBot.thankSub = v));
        rows.add(toggle("Thank raids", () -> TwBot.thankRaid, v -> TwBot.thankRaid = v));
        rows.add(toggle("Answer !viewers !followers !uptime", () -> TwBot.builtin, v -> TwBot.builtin = v));
        rows.add(action("Edit bot messages and own commands", "open", () -> Minecraft.getInstance().setScreen(new TwBotScreen())));
        rows.add(action("Send a test message to my chat", "send", () -> TwBot.send("Test message from PayFX - the bot works!")));
        rows.add(header("Layout"));
        rows.add(action("Move stats and chat on screen", "open", () -> Minecraft.getInstance().setScreen(new TwLayoutScreen())));
        rows.add(header("Connection"));
        rows.add(stepper("Refresh viewers/followers every", REFRESH, () -> TwCfg.refresh, v -> {
            TwCfg.refresh = v;
        }, " s"));
        rows.add(action("Reconnect chat and API", "go", TwitchHud::reconnect));
    }

    @Override
    protected void init() {
        initSearch((width - W) / 2, 24);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    private double scroll;

    private int viewTop() { return 48; }
    private int viewBottom() { return height - 20; }
    private int contentHeight() { return rows.size() * ROW + 88; }
    private double maxScroll() { return Math.max(0, contentHeight() + 10 - (viewBottom() - viewTop())); }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        try {
            renderInner(g, mx, my, delta);
        } catch (RuntimeException e) {
            Safe.screenFailed(e);
        }
    }

    private void line(GuiGraphics g, String s, int x, int y, int color) {
        if (y >= viewTop() && y + 9 <= viewBottom()) Ui.text(g, font, s, x, y, color);
    }

    private void renderInner(GuiGraphics g, int mx, int my, float delta) {
        g.fillGradient(0, 0, width, height, 0xB0050510, 0xE0140A28);
        x0 = (width - W) / 2;
        top = viewTop();
        scroll = Math.max(-maxScroll(), Math.min(0, scroll));
        int vb = viewBottom();
        String title = "T W I T C H  +  Y O U T U B E";
        Ui.text(g, font, title, (width - Ui.w(font, title)) / 2, 10, TwitchHud.PURPLE);
        g.fill(x0 - 5, top - 5, x0 + W + 5, vb + 3, 0x609146FF);
        g.fill(x0 - 4, top - 4, x0 + W + 4, vb + 2, 0xE00C0C16);
        drawSearch(g, mx, my, delta);
        int y = top + (int) scroll;
        for (Row r : rows) {
            if (y >= top && y + ROW - 1 <= vb) {
                if (r.header()) {
                    g.fill(x0, y + 3, x0 + W, y + ROW - 1, 0xFF22163F);
                    g.fill(x0, y + 3, x0 + 3, y + ROW - 1, 0xFF000000 | r.accent());
                    Ui.text(g, font, r.label.toUpperCase(), x0 + 9, y + 6, 0xFFD2B0FF);
                } else {
                    boolean hov = mx >= x0 && mx < x0 + W && my >= y && my < y + ROW - 1 && my >= top && my < vb;
                    g.fill(x0, y, x0 + W, y + ROW - 1, hov ? 0xFF20202F : 0xFF14141E);
                    Ui.text(g, font, r.label, x0 + 9, y + 5, 0xFFE8E8F4);
                    String v = r.value();
                    Ui.text(g, font, v, x0 + W - 8 - Ui.w(font, v), y + 5, r.color());
                }
            }
            y += ROW;
        }
        y += 10;
        line(g, "Channel: " + (TwCfg.channel.isEmpty() ? "(not set)" : TwCfg.channel), x0, y, 0xFFFFFFFF);
        line(g, "Chat: " + TwChat.status, x0, y + 12, 0xFFB8B8C8);
        line(g, "Stats: " + TwApi.status, x0, y + 24, 0xFFB8B8C8);
        line(g, "Bot: " + TwBot.status, x0, y + 36, 0xFFB8B8C8);
        line(g, "YouTube: " + YtApi.status, x0, y + 48, 0xFFFF9A9A);
        line(g, "YouTube quota left today (estimate): " + YtApi.quotaLeftPct() + "%"
                + (YtApi.slowExtraSec() > 0 ? "  -> chat every " + (int) (YtCfg.chatPoll + YtApi.slowExtraSec()) + " s" : ""), x0, y + 60, 0xFFB8B8C8);
        line(g, "Kick: " + KickApi.status + "  |  chat: " + KickApi.chatStatus, x0, y + 84, 0xFFB8FF9A);
        line(g, "Help: /twitch tutorial   /twitch help   /youtube tutorial", x0, y + 72, 0xFF7A7A90);

        // scrollbar
        double max = maxScroll();
        if (max > 0) {
            int viewH = vb - top;
            int barH = Math.max(20, (int) (viewH * (double) viewH / (viewH + max)));
            int barY = top + (int) ((-scroll / max) * (viewH - barH));
            g.fill(x0 + W + 8, top, x0 + W + 11, vb, 0x40FFFFFF);
            g.fill(x0 + W + 8, barY, x0 + W + 11, barY + barH, 0xFF9146FF);
        }
        String hint = "Click a row: switch / change value   Mouse wheel / arrow keys: scroll   ESC / J: close";
        Ui.text(g, font, hint, (width - Ui.w(font, hint)) / 2, height - 12, 0xFF7A7A90);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        if (mx >= x0 && mx < x0 + W && my >= top && my < viewBottom()) {
            int i = (int) Math.floor((my - top - scroll) / ROW);
            if (i >= 0 && i < rows.size() && !rows.get(i).header()) {
                rows.get(i).click(mx < x0 + W - 70 ? -1 : 1);
                TwCfg.save();
                TwBot.save();
                YtCfg.save();
                KickCfg.save();
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll += scrollY * 24.0;
        scroll = Math.max(-maxScroll(), Math.min(0, scroll));
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (getFocused() instanceof EditBox) return super.keyPressed(event);
        int k = event.key();
        if (k == GLFW.GLFW_KEY_J) {
            onClose();
            return true;
        }
        if (k == GLFW.GLFW_KEY_DOWN || k == GLFW.GLFW_KEY_PAGE_DOWN) {
            scroll -= k == GLFW.GLFW_KEY_DOWN ? 24 : 150;
            scroll = Math.max(-maxScroll(), Math.min(0, scroll));
            return true;
        }
        if (k == GLFW.GLFW_KEY_UP || k == GLFW.GLFW_KEY_PAGE_UP) {
            scroll += k == GLFW.GLFW_KEY_UP ? 24 : 150;
            scroll = Math.max(-maxScroll(), Math.min(0, scroll));
            return true;
        }
        return super.keyPressed(event);
    }
}

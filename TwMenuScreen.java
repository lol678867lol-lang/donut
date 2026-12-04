package de.payfx;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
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
    private static final double[] REFRESH = {1, 2, 5, 10, 15, 30, 60, 120};

    private abstract static class Row {
        final String label;
        Row(String l) { label = l; }
        abstract String value();
        abstract int color();
        abstract void click(int dir);
        boolean header() { return false; }
    }

    private final List<Row> rows = new ArrayList<>();
    private int x0, top;

    private Row header(String t) {
        return new Row(t) {
            String value() { return ""; }
            int color() { return 0; }
            void click(int d) {}
            boolean header() { return true; }
        };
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
        rows.add(header("Show on screen"));
        rows.add(toggle("Stats block (live / viewers / followers)", () -> TwCfg.showStats, v -> TwCfg.showStats = v));
        rows.add(toggle("Show viewers", () -> TwCfg.showViewers, v -> TwCfg.showViewers = v));
        rows.add(toggle("Show followers", () -> TwCfg.showFollowers, v -> TwCfg.showFollowers = v));
        rows.add(toggle("Show chatters (people in chat)", () -> TwCfg.showChatters, v -> TwCfg.showChatters = v));
        rows.add(toggle("Smooth viewer animation (cosmetic)", () -> TwCfg.smooth, v -> TwCfg.smooth = v));
        rows.add(toggle("Show stream uptime", () -> TwCfg.showUptime, v -> TwCfg.showUptime = v));
        rows.add(toggle("Show peak viewers", () -> TwCfg.showPeak, v -> TwCfg.showPeak = v));
        rows.add(stepper("Follower goal (bar, 0 = off)", FGOAL, () -> TwCfg.followGoal, v -> TwCfg.followGoal = v, ""));
        rows.add(toggle("List of latest followers", () -> TwCfg.showFollowerList, v -> TwCfg.showFollowerList = v));
        rows.add(toggle("Alert + sound on new follower", () -> TwCfg.followAlert, v -> TwCfg.followAlert = v));
        rows.add(toggle("Alerts for subs, gifts, raids, bits", () -> TwCfg.eventAlerts, v -> TwCfg.eventAlerts = v));
        rows.add(header("Chat filter"));
        rows.add(toggle("Show badges ([MOD] [VIP] [SUB])", () -> TwCfg.showBadges, v -> TwCfg.showBadges = v));
        rows.add(toggle("Sound when your name / keyword is written", () -> TwCfg.hlSound, v -> TwCfg.hlSound = v));
        rows.add(toggle("Hide chat commands (!...)", () -> TwCfg.hideCommands, v -> TwCfg.hideCommands = v));
        rows.add(toggle("Hide chat bots (Nightbot, ...)", () -> TwCfg.hideBots, v -> TwCfg.hideBots = v));
        rows.add(stepper("Fade chat out after (0 = never)", FADE, () -> TwCfg.chatFade, v -> TwCfg.chatFade = v, " s"));
        rows.add(toggle("Twitch chat", () -> TwCfg.showChat, v -> TwCfg.showChat = v));
        rows.add(stepper("Chat lines", LINES, () -> TwCfg.chatLines, v -> TwCfg.chatLines = v, ""));
        rows.add(toggle("Also write chat into Minecraft chat", () -> TwCfg.chatInMc, v -> TwCfg.chatInMc = v));
        rows.add(header("Layout"));
        rows.add(action("Move stats and chat on screen", "open", () -> Minecraft.getInstance().setScreen(new TwLayoutScreen())));
        rows.add(header("Connection"));
        rows.add(stepper("Refresh viewers/followers every", REFRESH, () -> TwCfg.refresh, v -> {
            TwCfg.refresh = v;
        }, " s"));
        rows.add(action("Reconnect chat and API", "go", TwitchHud::reconnect));
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        try {
            renderInner(g, mx, my, delta);
        } catch (RuntimeException e) {
            Safe.screenFailed(e);
        }
    }

    private void renderInner(GuiGraphics g, int mx, int my, float delta) {
        g.fillGradient(0, 0, width, height, 0xB0050510, 0xE0140A28);
        x0 = (width - W) / 2;
        top = 34;
        String title = "T W I T C H H U D";
        g.drawString(font, title, (width - font.width(title)) / 2, 10, TwitchHud.PURPLE);
        g.fill(x0 - 5, top - 5, x0 + W + 5, top + rows.size() * ROW + 5, 0x609146FF);
        g.fill(x0 - 4, top - 4, x0 + W + 4, top + rows.size() * ROW + 4, 0xE00C0C16);
        int y = top;
        for (Row r : rows) {
            if (r.header()) {
                g.fill(x0, y + 3, x0 + W, y + ROW - 1, 0xFF22163F);
                g.fill(x0, y + 3, x0 + 3, y + ROW - 1, TwitchHud.PURPLE);
                g.drawString(font, r.label.toUpperCase(), x0 + 9, y + 6, 0xFFD2B0FF);
            } else {
                boolean hov = mx >= x0 && mx < x0 + W && my >= y && my < y + ROW - 1;
                g.fill(x0, y, x0 + W, y + ROW - 1, hov ? 0xFF20202F : 0xFF14141E);
                g.drawString(font, r.label, x0 + 9, y + 5, 0xFFE8E8F4);
                String v = r.value();
                g.drawString(font, v, x0 + W - 8 - font.width(v), y + 5, r.color());
            }
            y += ROW;
        }
        y += 10;
        g.drawString(font, "Channel: " + (TwCfg.channel.isEmpty() ? "(not set)" : TwCfg.channel), x0, y, 0xFFFFFFFF);
        g.drawString(font, "Chat: " + TwChat.status, x0, y + 12, 0xFFB8B8C8);
        g.drawString(font, "Stats: " + TwApi.status, x0, y + 24, 0xFFB8B8C8);
        g.drawString(font, "Set up with commands:  /twitchhud channel <name>   /twitchhud clientid <id>   /twitchhud token <token>", x0, y + 40, 0xFF7A7A90);
        String hint = "Click a row: switch / change value   ESC / J: close";
        g.drawString(font, hint, (width - font.width(hint)) / 2, height - 12, 0xFF7A7A90);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        if (mx >= x0 && mx < x0 + W && my >= top) {
            int i = (int) ((my - top) / ROW);
            if (i >= 0 && i < rows.size() && !rows.get(i).header()) {
                rows.get(i).click(mx < x0 + W - 70 ? -1 : 1);
                TwCfg.save();
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == GLFW.GLFW_KEY_J) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }
}

package de.payfx;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.Locale;

/** TwitchHUD: followers, viewers and chat of your Twitch channel on the Minecraft screen. */
public final class TwitchHud {
    private TwitchHud() {}

    static final int PURPLE = 0xFF9146FF;

    static String fit(Font f, String s, int w) {
        while (s.length() > 1 && f.width(s) > w) s = s.substring(0, s.length() - 1);
        return s;
    }

    static String num(long n) {
        if (n < 0) return "?";
        if (n >= 1_000_000) return String.format(Locale.ROOT, "%.2fM", n / 1e6);
        if (n >= 10_000) return String.format(Locale.ROOT, "%.1fK", n / 1e3);
        return Long.toString(n);
    }

    private static double shownViewers = -1;
    private static long lastNs;

    /** Viewer number for display: moves smoothly towards the real value (looks alive, the real value is Twitch's latest). */
    static long viewersShown() {
        long target = TwApi.viewers;
        if (target < 0) return -1;
        long now = System.nanoTime();
        double dt = lastNs == 0 ? 0 : Math.min(0.5, (now - lastNs) / 1e9);
        lastNs = now;
        if (!TwCfg.smooth || shownViewers < 0) {
            shownViewers = target;
        } else {
            shownViewers += (target - shownViewers) * Math.min(1.0, dt * 0.35);
            if (Math.abs(target - shownViewers) < 0.5) shownViewers = target;
        }
        return Math.round(shownViewers);
    }

    static int statsLines(boolean preview) {
        return 1 + (TwCfg.showViewers ? 1 : 0) + (TwCfg.showFollowers ? 1 : 0) + (TwCfg.showChatters && (preview || TwApi.chatters >= 0) ? 1 : 0);
    }

    /** Draws the stats block. preview = fake numbers (layout editor). Returns its width. */
    static int drawStats(GuiGraphics g, Minecraft mc, int x, int y, boolean preview) {
        Font f = mc.font;
        boolean live = preview || TwApi.live;
        String l1 = (live ? "LIVE" : "OFFLINE");
        String l2 = "Viewers: " + (preview ? "123" : num(viewersShown()));
        String l4 = "Chatters: " + (preview ? "87" : num(TwApi.chatters));
        boolean showCh = TwCfg.showChatters && (preview || TwApi.chatters >= 0);
        String l3 = "Followers: " + (preview ? "4.5K" : num(TwApi.followers));
        int lines = statsLines(preview);
        int w = Math.max(Math.max(f.width(l1), showCh ? f.width(l4) : 0),
                Math.max(TwCfg.showViewers ? f.width(l2) : 0, TwCfg.showFollowers ? f.width(l3) : 0)) + 14;
        g.fill(x - 2, y - 2, x + w, y + lines * 10 + 2, 0x90000000);
        g.fill(x - 2, y - 2, x, y + lines * 10 + 2, PURPLE);
        int yy = y;
        g.drawString(f, l1, x + 4, yy, live ? 0xFFFF4D4D : 0xFF9A9AB0);
        yy += 10;
        if (TwCfg.showViewers) {
            g.drawString(f, l2, x + 4, yy, 0xFFFFFFFF);
            yy += 10;
        }
        if (TwCfg.showFollowers) {
            g.drawString(f, l3, x + 4, yy, 0xFFFFFFFF);
            yy += 10;
        }
        if (showCh) g.drawString(f, l4, x + 4, yy, 0xFFFFFFFF);
        return w;
    }

    static int chatWidth(Minecraft mc) {
        return Math.min(300, mc.getWindow().getGuiScaledWidth() / 3);
    }

    /** Draws the chat block. preview = sample lines when the chat is empty. */
    static void drawChat(GuiGraphics g, Minecraft mc, int x, int y, boolean preview) {
        Font f = mc.font;
        int n = (int) TwCfg.chatLines;
        List<TwChat.Msg> msgs = TwChat.last(n);
        if (msgs.isEmpty() && !preview) return;
        int w = chatWidth(mc);
        int rows = msgs.isEmpty() ? 3 : msgs.size();
        g.fill(x - 2, y - 2, x + w, y + rows * 10 + 2, 0x80000000);
        g.fill(x - 2, y - 2, x, y + rows * 10 + 2, PURPLE);
        if (msgs.isEmpty()) {
            String[] s = {"ViewerOne: hello!", "ViewerTwo: nice stream", "ViewerThree: Kappa"};
            int[] c = {0xFFFF6A6A, 0xFF66FF99, 0xFF4DEEEA};
            for (int i = 0; i < 3; i++) g.drawString(f, s[i], x + 4, y + i * 10, c[i]);
            return;
        }
        for (int i = 0; i < msgs.size(); i++) {
            TwChat.Msg m = msgs.get(i);
            String name = m.name() + ": ";
            int nw = f.width(name);
            g.drawString(f, name, x + 4, y + i * 10, m.color());
            g.drawString(f, fit(f, m.text(), w - nw - 8), x + 4 + nw, y + i * 10, 0xFFFFFFFF);
        }
    }

    private static void hud(GuiGraphics g, Minecraft mc) {
        if (mc.screen instanceof TwLayoutScreen) return;
        int W = mc.getWindow().getGuiScaledWidth(), H = mc.getWindow().getGuiScaledHeight();
        if (TwCfg.showStats) drawStats(g, mc, (int) (TwCfg.statsX * W), (int) (TwCfg.statsY * H), false);
        if (TwCfg.showChat) drawChat(g, mc, (int) (TwCfg.chatX * W), (int) (TwCfg.chatY * H), false);
    }

    static void reconnect() {
        TwChat.restart();
        TwApi.restart();
    }

    static void init(KeyMapping.Category category) {
        TwCfg.load();
        reconnect();

        KeyMapping open = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.twitchhud.menu", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J, category));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (open.consumeClick()) {
                if (mc.screen == null && mc.player != null) mc.setScreen(new TwMenuScreen());
            }
        });

        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath("twitchhud", "overlay"),
                (graphics, deltaTracker) -> hud(graphics, Minecraft.getInstance()));

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
            dispatcher.register(ClientCommandManager.literal("twitchhud")
                .then(ClientCommandManager.literal("channel")
                    .then(ClientCommandManager.argument("name", StringArgumentType.word()).executes(ctx -> {
                        TwCfg.channel = StringArgumentType.getString(ctx, "name").toLowerCase(Locale.ROOT).replace("#", "");
                        TwCfg.save();
                        reconnect();
                        ctx.getSource().sendFeedback(Component.literal("Channel: " + TwCfg.channel));
                        return 1;
                    })))
                .then(ClientCommandManager.literal("clientid")
                    .then(ClientCommandManager.argument("id", StringArgumentType.word()).executes(ctx -> {
                        TwCfg.clientId = StringArgumentType.getString(ctx, "id");
                        TwCfg.save();
                        TwApi.restart();
                        ctx.getSource().sendFeedback(Component.literal("Client ID saved."));
                        return 1;
                    })))
                .then(ClientCommandManager.literal("token")
                    .then(ClientCommandManager.argument("token", StringArgumentType.word()).executes(ctx -> {
                        TwCfg.token = StringArgumentType.getString(ctx, "token").replace("oauth:", "");
                        TwCfg.save();
                        TwApi.restart();
                        ctx.getSource().sendFeedback(Component.literal("Token saved (it is never shown on screen)."));
                        return 1;
                    })))
                .then(ClientCommandManager.literal("reconnect").executes(ctx -> {
                    reconnect();
                    ctx.getSource().sendFeedback(Component.literal("Reconnecting ..."));
                    return 1;
                }))
                .then(ClientCommandManager.literal("status").executes(ctx -> {
                    ctx.getSource().sendFeedback(Component.literal("Chat: " + TwChat.status));
                    ctx.getSource().sendFeedback(Component.literal("API: " + TwApi.status));
                    return 1;
                }))
                .then(ClientCommandManager.literal("layout").executes(ctx -> {
                    Minecraft m = Minecraft.getInstance();
                    m.execute(() -> m.setScreen(new TwLayoutScreen()));
                    return 1;
                }))
                .executes(ctx -> {
                    Minecraft m = Minecraft.getInstance();
                    m.execute(() -> m.setScreen(new TwMenuScreen()));
                    return 1;
                })));
    }
}

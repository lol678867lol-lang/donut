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
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.Locale;

/** TwitchHUD: followers, viewers and chat of your Twitch channel on the Minecraft screen. */
public final class TwitchHud {
    private TwitchHud() {}

    static final int PURPLE = 0xFF9146FF;

    static String fit(Font f, String s, int w) {
        while (s.length() > 1 && Ui.hw(f, s) > w) s = s.substring(0, s.length() - 1);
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

    static boolean ytShown(boolean preview) {
        return !TwCfg.streamMode && YtCfg.enabled && (preview || !YtCfg.apiKey.isEmpty());
    }

    static boolean kickShown(boolean preview) {
        return !TwCfg.streamMode && KickCfg.enabled && (preview || !KickCfg.channel.isEmpty());
    }

    /** Neutral lines for stream mode: only numbers, no platform names. */
    static boolean subsLine(boolean preview) {
        return YtCfg.enabled && YtCfg.showSubs && (preview || !YtCfg.apiKey.isEmpty());
    }

    static boolean kickFLine(boolean preview) {
        return TwCfg.streamMode && KickCfg.enabled && KickCfg.showFollowers && (preview || !KickCfg.channel.isEmpty());
    }

    private static boolean extraViewers(boolean preview) {
        return (YtCfg.enabled && YtCfg.showViewers && (preview || !YtCfg.apiKey.isEmpty()))
                || (KickCfg.enabled && KickCfg.showViewers && (preview || !KickCfg.channel.isEmpty()));
    }

    /** Viewers of all platforms added up (Twitch + YouTube + Kick). */
    static long totalViewers() {
        long t = 0;
        if (TwCfg.enabled && TwCfg.showViewers) t += Math.max(0, viewersShown());
        if (YtCfg.enabled && YtCfg.showViewers && YtApi.live) t += Math.max(0, YtApi.viewers);
        if (KickCfg.enabled && KickCfg.showViewers && KickApi.live) t += Math.max(0, KickApi.viewers);
        return t;
    }

    static boolean viewersLine(boolean preview) {
        return (TwCfg.enabled && TwCfg.showViewers) || (ytShown(preview) && YtCfg.showViewers) || (TwCfg.streamMode && extraViewers(preview));
    }

    static int statsLines(boolean preview) {
        return 1 + (viewersLine(preview) ? 1 : 0) + (TwCfg.enabled && TwCfg.showFollowers ? 1 : 0) + (subsLine(preview) ? 1 : 0) + (kickFLine(preview) ? 1 : 0) + (kickShown(preview) ? 1 : 0) + (TwCfg.enabled && TwCfg.showChatters ? 1 : 0)
                + (TwCfg.enabled && TwCfg.showUptime ? 1 : 0) + (TwCfg.enabled && TwCfg.showPeak ? 1 : 0) + ((TwCfg.enabled && TwCfg.followGoal > 0) ? 1 : 0)
                + (TwCfg.enabled && TwCfg.showFollowerList ? 1 + followerRows(preview) : 0);
    }

    static int followerRows(boolean preview) {
        return preview ? 3 : Math.max(1, Math.min(5, TwApi.recentFollowers.size()));
    }

    static String uptime() {
        if (!TwApi.live || TwApi.startedAt <= 0) return "-";
        long s = Math.max(0, (System.currentTimeMillis() - TwApi.startedAt) / 1000);
        return String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60);
    }

    private static void alert(Minecraft mc, String title, String sub, float pitch) {
        if (mc.player == null) return;
        mc.gui.setTimes(5, 60, 15);
        mc.gui.setTitle(Component.literal(title).withStyle(Style.EMPTY.withColor(0x9146FF)));
        mc.gui.setSubtitle(Component.literal(sub).withStyle(Style.EMPTY.withColor(0xFFFFFF)));
        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, pitch));
        mc.player.displayClientMessage(Component.literal("[Twitch] " + title + " " + sub), false);
    }

    private static double lastGoal = -1;
    private static boolean goalDone, goalArmed;

    /** Plays the goal effect once when the follower count reaches the goal (not at start-up when you are already above it). */
    private static void goalCheck() {
        long f = TwApi.followers;
        double goal = TwCfg.followGoal;
        if (!TwCfg.enabled || goal <= 0 || f < 0) return;
        if (goal != lastGoal) {
            lastGoal = goal;
            goalDone = f >= goal;
            goalArmed = !goalDone;
            return;
        }
        if (f >= goal) {
            if (!goalDone) {
                goalDone = true;
                if (goalArmed && TwCfg.goalFx) TwFx.goal("GOAL REACHED!", num(f) + " followers!", f);
            }
        } else {
            goalDone = false;
            goalArmed = true;
        }
    }

    private static void subAlert(Minecraft mc, long total) {
        if (mc.player == null) return;
        mc.gui.setTimes(5, 60, 15);
        mc.gui.setTitle(Component.literal("NEW SUBSCRIBER!").withStyle(Style.EMPTY.withColor(0xFF4D4D)));
        mc.gui.setSubtitle(Component.literal("YouTube: " + num(total) + " subscribers").withStyle(Style.EMPTY.withColor(0xFFFFFF)));
        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.3F));
        mc.player.displayClientMessage(Component.literal("[YouTube] ").withStyle(Style.EMPTY.withColor(0xFF4D4D))
                .append(Component.literal("New subscriber! Now " + num(total))), false);
    }

    private static void followAlert(Minecraft mc, String name) {
        alert(mc, "NEW FOLLOWER!", name, 1.3F);
    }

    /** Draws the stats block. preview = fake numbers (layout editor). Returns its width. */
    static int drawStats(GuiGraphics g, Minecraft mc, int x, int y, boolean preview) {
        Font f = mc.font;
        boolean live = preview || TwApi.live;
        String l1 = TwCfg.enabled ? (live ? "LIVE" : "OFFLINE") : "";
        boolean yt = ytShown(preview);
        boolean vTw = (TwCfg.enabled && TwCfg.showViewers), vYt = yt && YtCfg.showViewers;
        String l2 = vTw ? "Viewers: " + (preview ? "123" : num(viewersShown())) : "Viewers";
        String l2b = vYt ? "  |  YT " + (preview ? "45" : num(YtApi.viewers)) : "";
        String l1b = yt ? (TwCfg.enabled ? "  |  YT " : "YT ") + (preview || YtApi.live ? "LIVE" : "OFFLINE") : "";
        if (TwCfg.streamMode && viewersLine(preview)) l2 = "Viewers: " + (preview ? "198" : num(totalViewers()));
        boolean subsOn = subsLine(preview);
        boolean kickF = kickFLine(preview);
        String lkf = "Followers 2: " + (preview ? "800" : num(KickApi.followers));
        String l8 = "Subscribers: " + (preview ? "1.2K" : YtApi.subsHidden ? "hidden" : num(YtApi.subs));
        String l4 = "Chatters: " + (preview ? "87" : num(TwApi.chatters));
        boolean showCh = (TwCfg.enabled && TwCfg.showChatters);
        String l3 = "Followers: " + (preview ? "4.5K" : num(TwApi.followers));
        int lines = statsLines(preview);
        java.util.List<String> fl = new java.util.ArrayList<>();
        if (TwCfg.enabled && TwCfg.showFollowerList) {
            if (preview) {
                fl.add("+ NewFollowerOne");
                fl.add("+ NewFollowerTwo");
                fl.add("+ NewFollowerThree");
            } else {
                for (int i = 0; i < Math.min(5, TwApi.recentFollowers.size()); i++) fl.add("+ " + TwApi.recentFollowers.get(i));
                if (fl.isEmpty()) fl.add("(none yet)");
            }
        }
        int w = Math.max(Math.max(Ui.hw(f, l1 + l1b), showCh ? Ui.hw(f, l4) : 0),
                Math.max(viewersLine(preview) ? Ui.hw(f, l2 + l2b) : 0, (TwCfg.enabled && TwCfg.showFollowers) ? Ui.hw(f, l3) : 0));
        if (subsOn) w = Math.max(w, Ui.hw(f, l8));
        if (kickF) w = Math.max(w, Ui.hw(f, lkf));
        boolean kick = kickShown(preview);
        String lk = "Kick " + (preview || KickApi.live ? "LIVE" : "OFFLINE")
                + (KickCfg.showViewers ? "  " + (preview ? "30" : num(KickApi.viewers)) + " viewers" : "")
                + (KickCfg.showFollowers ? "  " + (preview ? "800" : num(KickApi.followers)) + " followers" : "");
        if (kick) w = Math.max(w, Ui.hw(f, lk));
        if (TwCfg.enabled && TwCfg.showFollowerList) {
            w = Math.max(w, Ui.hw(f, "Latest followers"));
            for (String s : fl) w = Math.max(w, Ui.hw(f, s));
        }
        String l5 = "Uptime: " + (preview ? "1:23:45" : uptime());
        String l6 = "Follow goal: " + (preview ? "4.5K" : num(TwApi.followers)) + " / " + num((long) TwCfg.followGoal);
        String l7 = "Peak viewers: " + (preview ? "150" : num(TwApi.peak));
        if (TwCfg.enabled && TwCfg.showUptime) w = Math.max(w, Ui.hw(f, l5));
        if (TwCfg.enabled && TwCfg.showPeak) w = Math.max(w, Ui.hw(f, l7));
        if ((TwCfg.enabled && TwCfg.followGoal > 0)) w = Math.max(w, Ui.hw(f, l6));
        w += 14;
        g.fill(x - 2, y - 2, x + w, y + lines * 10 + 2, 0x90000000);
        g.fill(x - 2, y - 2, x, y + lines * 10 + 2, PURPLE);
        int yy = y;
        Ui.htext(g, f, l1, x + 4, yy, live ? 0xFFB06CFF : 0xFF9A9AB0);
        if (yt) Ui.htext(g, f, l1b, x + 4 + Ui.hw(f, l1), yy, (preview || YtApi.live) ? YtCfg.RED : 0xFF9A9AB0);
        yy += 10;
        if (viewersLine(preview)) {
            Ui.htext(g, f, l2, x + 4, yy, 0xFFFFFFFF);
            if (vYt) Ui.htext(g, f, l2b, x + 4 + Ui.hw(f, l2), yy, YtCfg.RED);
            yy += 10;
        }
        if (TwCfg.enabled && TwCfg.showFollowers) {
            Ui.htext(g, f, l3, x + 4, yy, 0xFFFFFFFF);
            yy += 10;
        }
        if (subsOn) {
            Ui.htext(g, f, l8, x + 4, yy, 0xFFFF7A7A);
            yy += 10;
        }
        if (kickF) {
            Ui.htext(g, f, lkf, x + 4, yy, 0xFFFFFFFF);
            yy += 10;
        }
        if (kick) {
            Ui.htext(g, f, lk, x + 4, yy, (preview || KickApi.live) ? KickCfg.GREEN : 0xFF9A9AB0);
            yy += 10;
        }
        if (showCh) {
            Ui.htext(g, f, l4, x + 4, yy, 0xFFFFFFFF);
            yy += 10;
        }
        if (TwCfg.enabled && TwCfg.showUptime) {
            Ui.htext(g, f, l5, x + 4, yy, 0xFFFFFFFF);
            yy += 10;
        }
        if (TwCfg.enabled && TwCfg.showPeak) {
            Ui.htext(g, f, l7, x + 4, yy, 0xFFFFFFFF);
            yy += 10;
        }
        if ((TwCfg.enabled && TwCfg.followGoal > 0)) {
            double fr = preview ? 0.9 : Math.max(0, Math.min(1, TwApi.followers / TwCfg.followGoal));
            g.fill(x + 2, yy - 1, x + 2 + (int) ((w - 4) * fr), yy + 9, 0x709146FF);
            Ui.htext(g, f, l6, x + 4, yy, 0xFFFFFFFF);
            yy += 10;
        }
        if (TwCfg.enabled && TwCfg.showFollowerList) {
            Ui.htext(g, f, "Latest followers", x + 4, yy, 0xFFD2B0FF);
            yy += 10;
            for (String s : fl) {
                Ui.htext(g, f, s, x + 4, yy, 0xFF66FF99);
                yy += 10;
            }
        }
        return w;
    }

    /** Text size of the stats block and the chat (menu: HUD text size). */
    static float scale() {
        return (float) Math.max(0.5, Math.min(6.0, TwCfg.hudScale / 100.0));
    }

    static int chatWidth(Minecraft mc) {
        return Math.min(300, (int) (mc.getWindow().getGuiScaledWidth() / 3 / scale()));
    }

    static void drawStatsScaled(GuiGraphics g, Minecraft mc, int x, int y, boolean preview) {
        float s = scale();
        if (s == 1.0F) {
            drawStats(g, mc, x, y, preview);
            return;
        }
        g.pose().pushMatrix();
        g.pose().scale(s, s);
        drawStats(g, mc, Math.round(x / s), Math.round(y / s), preview);
        g.pose().popMatrix();
    }

    static void drawChatScaled(GuiGraphics g, Minecraft mc, int x, int y, boolean preview) {
        float s = scale();
        if (s == 1.0F) {
            drawChat(g, mc, x, y, preview);
            return;
        }
        g.pose().pushMatrix();
        g.pose().scale(s, s);
        drawChat(g, mc, Math.round(x / s), Math.round(y / s), preview);
        g.pose().popMatrix();
    }

    /** Draws the chat block. preview = sample lines when the chat is empty. */
    static void drawChat(GuiGraphics g, Minecraft mc, int x, int y, boolean preview) {
        Font f = mc.font;
        int n = (int) TwCfg.chatLines;
        List<TwChat.Msg> msgs = TwChat.last(n);
        if (TwCfg.chatFade > 0 && !preview) {
            long now = System.currentTimeMillis();
            msgs.removeIf(mm -> now - mm.ts() > (long) (TwCfg.chatFade * 1000));
        }
        if (msgs.isEmpty() && !preview) return;
        int w = chatWidth(mc);
        int rows = msgs.isEmpty() ? 3 : msgs.size();
        g.fill(x - 2, y - 2, x + w, y + rows * 10 + 2, 0x80000000);
        if (msgs.isEmpty()) {
            g.fill(x - 2, y - 2, x, y + 22, PURPLE);
            g.fill(x - 2, y + 22, x, y + 32, YtCfg.RED);
            String[] s = {"ViewerOne: hello!", "ViewerTwo: nice stream", "YouTubeViewer: hi from YouTube!"};
            int[] c = {0xFFB06CFF, 0xFFB06CFF, YtCfg.RED};
            for (int i = 0; i < 3; i++) Ui.htext(g, f, s[i], x + 4, y + i * 10, c[i]);
            return;
        }
        for (int i = 0; i < msgs.size(); i++) {
            g.fill(x - 2, y + i * 10 - (i == 0 ? 2 : 0), x, y + i * 10 + 10 + (i == msgs.size() - 1 ? 2 : 0),
                    msgs.get(i).kick() ? KickCfg.GREEN : msgs.get(i).yt() ? YtCfg.RED : PURPLE);
        }
        for (int i = 0; i < msgs.size(); i++) {
            TwChat.Msg m = msgs.get(i);
            if (m.hl()) g.fill(x - 1, y + i * 10 - 1, x + w - 1, y + i * 10 + 9, 0x70FFD166);
            String name = (TwCfg.showBadges && !m.badge().isEmpty() ? m.badge() + " " : "") + m.name() + ": ";
            int nw = Ui.hw(f, name);
            Ui.htext(g, f, name, x + 4, y + i * 10, m.kick() ? KickCfg.GREEN : m.yt() ? YtCfg.RED : 0xFFB06CFF);
            Ui.htext(g, f, fit(f, m.text(), w - nw - 8), x + 4 + nw, y + i * 10, 0xFFFFFFFF);
        }
    }

    private static void hud(GuiGraphics g, Minecraft mc) {
        if (Stealth.on) return;
        if (mc.screen instanceof TwLayoutScreen) return;
        int W = mc.getWindow().getGuiScaledWidth(), H = mc.getWindow().getGuiScaledHeight();
        if (TwCfg.showStats && (TwCfg.enabled || ytShown(false) || kickShown(false) || subsLine(false) || kickFLine(false))) drawStatsScaled(g, mc, (int) (TwCfg.statsX * W), (int) (TwCfg.statsY * H), false);
        if ((TwCfg.enabled && TwCfg.showChat) || (YtCfg.enabled && YtCfg.showChat) || (KickCfg.enabled && KickCfg.showChat)) drawChatScaled(g, mc, (int) (TwCfg.chatX * W), (int) (TwCfg.chatY * H), false);
        TwFx.hud(g, mc);
        if (TwCfg.streamMode && TwCfg.msgDots) drawDots(g, W);
    }

    private static void dot(GuiGraphics g, int cx, int cy, int rgb, double a) {
        int r = 4;
        int pulse = (int) (Math.abs(Math.sin(System.currentTimeMillis() / 220.0)) * 40);
        int al = (int) (Math.max(0, Math.min(1, a)) * (215 + pulse * 0.9));
        for (int dy = -r; dy <= r; dy++) {
            int hw = (int) Math.round(Math.sqrt(r * r - dy * dy));
            g.fill(cx - hw, cy + dy, cx + hw + 1, cy + dy + 1, (Math.min(255, al) << 24) | rgb);
        }
    }

    /** Stream mode: a small dot in the top right corner shows that a chat message arrived on YouTube (red) or Kick (green). */
    private static void drawDots(GuiGraphics g, int W) {
        long now = System.currentTimeMillis();
        int x = W - 10;
        long ya = now - YtApi.lastMsg, ka = now - KickApi.lastMsg;
        if (YtCfg.enabled && ya >= 0 && ya < 5000) {
            dot(g, x, 8, 0xFF3B3B, (5000 - ya) / 1500.0);
            x -= 12;
        }
        if (KickCfg.enabled && ka >= 0 && ka < 5000) dot(g, x, 8, 0x53FC18, (5000 - ka) / 1500.0);
    }

    private static boolean prevLive, prevMode, autoOn;
    private static long offlineSince;

    /** Stream mode starts by itself when Twitch goes live. It ends by itself only after Twitch was offline for 3 minutes. */
    private static void autoStream(Minecraft mc) {
        if (TwCfg.autoStream && TwCfg.enabled) {
            boolean l = TwApi.live;
            long now = System.currentTimeMillis();
            if (l && !prevLive && !TwCfg.streamMode) {
                TwCfg.streamMode = true;
                autoOn = true;
                TwCfg.save();
                if (mc.player != null) PayFx.say(mc, "Stream mode ON (Twitch is live): YouTube/Kick chat and alerts are hidden.");
            }
            if (l) offlineSince = 0;
            else if (prevLive) offlineSince = now;
            if (!l && autoOn && TwCfg.streamMode && offlineSince > 0 && now - offlineSince > 180_000L) {
                TwCfg.streamMode = false;
                autoOn = false;
                TwCfg.save();
                if (mc.player != null) PayFx.say(mc, "Stream mode OFF (Twitch has been offline for 3 minutes).");
            }
            prevLive = l;
        }
        if (TwCfg.streamMode && !prevMode) TwChat.purgeOthers();
        if (!TwCfg.streamMode) autoOn = false;
        prevMode = TwCfg.streamMode;
    }

    static void reconnect() {
        TwChat.restart();
        TwApi.restart();
        YtApi.restart();
        KickApi.restart();
    }

    static void init(KeyMapping.Category category) {
        TwCfg.load();
        TwBot.load();
        YtCfg.load();
        KickCfg.load();
        reconnect();

        KeyMapping open = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.twitchhud.menu", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J, category));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> Safe.run(() -> {
            while (open.consumeClick()) {
                if (!Stealth.on && mc.screen == null && mc.player != null) mc.setScreen(new TwMenuScreen());
            }
            autoStream(mc);
            if (Stealth.on) {
                TwApi.NEW_FOLLOWS.clear();
                TwChat.EVENTS.clear();
                YtApi.NEW_SUBS.clear();
                YtApi.NEW_MEMBERS.clear();
                KickApi.NEW_FOLLOWS.clear();
                KickApi.NEW_SUBS.clear();
                return;
            }
            TwBot.tick();
            TwFx.tick(mc);
            goalCheck();
            String nf;
            while ((nf = TwApi.NEW_FOLLOWS.poll()) != null) {
                TwBot.onFollow(nf);
                if (TwCfg.followAlert) TwFx.follow(nf);
            }
            Long kf;
            while ((kf = KickApi.NEW_FOLLOWS.poll()) != null) {
                if (KickCfg.followFx && !TwCfg.streamMode) TwFx.kickFollow(kf);
            }
            String ks;
            while ((ks = KickApi.NEW_SUBS.poll()) != null) {
                if (!TwCfg.streamMode) TwFx.ytMember(ks);
            }
            String mem;
            while ((mem = YtApi.NEW_MEMBERS.poll()) != null) {
                if (!TwCfg.streamMode) TwFx.ytMember(mem);
            }
            Long ns;
            while ((ns = YtApi.NEW_SUBS.poll()) != null) {
                if (TwCfg.streamMode) continue;
                if (YtCfg.subFx) TwFx.ytSub(ns);
                else if (YtCfg.subAlert) subAlert(mc, ns);
            }
            String[] ev;
            while ((ev = TwChat.EVENTS.poll()) != null) {
                TwBot.onEvent(ev[0], ev[1]);
                if (ev[0].equals("RAID!") && TwCfg.raidFx) {
                    long vc = 0;
                    try {
                        String t = ev[1];
                        int o = t.indexOf('('), c = t.indexOf(" viewers");
                        if (o >= 0 && c > o) vc = Long.parseLong(t.substring(o + 1, c).trim());
                    } catch (NumberFormatException ignored) {
                    }
                    TwFx.raid(ev[1].split(" ", 2)[0], vc);
                } else if (TwCfg.subFx && (ev[0].equals("NEW SUB!") || ev[0].equals("RESUB!") || ev[0].equals("GIFT SUB!") || ev[0].equals("GIFT SUBS!"))) {
                    TwFx.sub(ev[0], ev[1]);
                } else if (TwCfg.eventAlerts) {
                    alert(mc, ev[0], ev[1], 1.0F);
                }
            }
        }));

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> TwHelp.register(dispatcher));
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> YtHelp.register(dispatcher));
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> KickHelp.register(dispatcher));

        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath("twitchhud", "overlay"),
                (graphics, deltaTracker) -> Safe.run(() -> hud(graphics, Minecraft.getInstance())));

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
                .then(ClientCommandManager.literal("keyword")
                    .then(ClientCommandManager.argument("words", StringArgumentType.greedyString()).executes(ctx -> {
                        String w = StringArgumentType.getString(ctx, "words").trim();
                        TwCfg.keywords = w.equalsIgnoreCase("off") ? "" : w;
                        TwCfg.save();
                        ctx.getSource().sendFeedback(Component.literal(TwCfg.keywords.isEmpty() ? "Highlight words off (your channel name is always highlighted)."
                                : "Highlighted chat words: " + TwCfg.keywords));
                        return 1;
                    })))
                .then(ClientCommandManager.literal("followgoal")
                    .then(ClientCommandManager.argument("amount", StringArgumentType.word()).executes(ctx -> {
                        String raw = StringArgumentType.getString(ctx, "amount");
                        try {
                            double a = raw.equalsIgnoreCase("off") ? 0 : Double.parseDouble(raw);
                            if (a < 0) return 0;
                            TwCfg.followGoal = a;
                            TwCfg.save();
                            ctx.getSource().sendFeedback(Component.literal(a == 0 ? "Follower goal off." : "Follower goal: " + (long) a));
                            return 1;
                        } catch (NumberFormatException e) {
                            ctx.getSource().sendFeedback(Component.literal("Use a number, e.g. /twitchhud followgoal 5000  (or off)"));
                            return 0;
                        }
                    })))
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

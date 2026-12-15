package de.payfx;

import net.fabricmc.loader.api.FabricLoader;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Settings, saved in config/twitchhud.properties. */
final class TwCfg {
    private TwCfg() {}

    static String channel = "";
    static String clientId = "";
    static String token = "";

    static boolean enabled = true;
    static boolean showStats = true;
    static double hudScale = 100;
    /** Stream mode: YouTube and Kick are hidden (chat, numbers, effects) so only Twitch shows on the stream. */
    static boolean streamMode = false;
    static boolean msgDots = true;
    /** Switch stream mode on by itself when Twitch goes live. */
    static boolean autoStream = true;
    static boolean subFx = true;
    static boolean goalFx = true;
    static boolean showFollowers = true;
    static boolean showViewers = true;
    static boolean showChat = true;
    static boolean showChatters = true;
    static boolean smooth = true;
    static boolean showFollowerList = true;
    static boolean followAlert = true;
    static boolean showUptime = true;
    static boolean showPeak = true;
    static boolean showBadges = true;
    static boolean hlSound = true;
    static String keywords = "";
    static boolean eventAlerts = true;
    static boolean raidFx = true;
    static boolean hideCommands = false;
    static boolean hideBots = true;
    static double chatFade = 0;
    static double followGoal = 0;
    static boolean chatInMc = false;
    static double chatLines = 8;
    static double refresh = 30;

    static double statsX = 0.01, statsY = 0.30;
    static double chatX = 0.01, chatY = 0.40;

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("twitchhud.properties");
    }

    static void load() {
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            Properties p = new Properties();
            try (InputStream in = Files.newInputStream(f)) {
                p.load(in);
            }
            channel = p.getProperty("channel", "").trim().toLowerCase().replace("#", "");
            clientId = p.getProperty("clientId", "").trim();
            token = p.getProperty("token", "").trim().replace("oauth:", "");
            enabled = Boolean.parseBoolean(p.getProperty("enabled", "true"));
            showStats = Boolean.parseBoolean(p.getProperty("showStats", "true"));
            hudScale = Double.parseDouble(p.getProperty("hudScale", "100"));
            streamMode = Boolean.parseBoolean(p.getProperty("streamMode", "false"));
            msgDots = Boolean.parseBoolean(p.getProperty("msgDots", "true"));
            autoStream = Boolean.parseBoolean(p.getProperty("autoStream", "true"));
            subFx = Boolean.parseBoolean(p.getProperty("subFx", "true"));
            goalFx = Boolean.parseBoolean(p.getProperty("goalFx", "true"));
            showFollowers = Boolean.parseBoolean(p.getProperty("showFollowers", "true"));
            showViewers = Boolean.parseBoolean(p.getProperty("showViewers", "true"));
            showChat = Boolean.parseBoolean(p.getProperty("showChat", "true"));
            showChatters = Boolean.parseBoolean(p.getProperty("showChatters", "true"));
            smooth = Boolean.parseBoolean(p.getProperty("smooth", "true"));
            showFollowerList = Boolean.parseBoolean(p.getProperty("showFollowerList", "true"));
            followAlert = Boolean.parseBoolean(p.getProperty("followAlert", "true"));
            showUptime = Boolean.parseBoolean(p.getProperty("showUptime", "true"));
            showPeak = Boolean.parseBoolean(p.getProperty("showPeak", "true"));
            showBadges = Boolean.parseBoolean(p.getProperty("showBadges", "true"));
            hlSound = Boolean.parseBoolean(p.getProperty("hlSound", "true"));
            keywords = p.getProperty("keywords", "");
            eventAlerts = Boolean.parseBoolean(p.getProperty("eventAlerts", "true"));
            raidFx = Boolean.parseBoolean(p.getProperty("raidFx", "true"));
            hideCommands = Boolean.parseBoolean(p.getProperty("hideCommands", "false"));
            hideBots = Boolean.parseBoolean(p.getProperty("hideBots", "true"));
            chatFade = Double.parseDouble(p.getProperty("chatFade", "0"));
            followGoal = Double.parseDouble(p.getProperty("followGoal", "0"));
            chatInMc = Boolean.parseBoolean(p.getProperty("chatInMc", "false"));
            chatLines = Double.parseDouble(p.getProperty("chatLines", "8"));
            refresh = Double.parseDouble(p.getProperty("refresh", "30"));
            statsX = Double.parseDouble(p.getProperty("statsX", "0.01"));
            statsY = Double.parseDouble(p.getProperty("statsY", "0.30"));
            chatX = Double.parseDouble(p.getProperty("chatX", "0.01"));
            chatY = Double.parseDouble(p.getProperty("chatY", "0.40"));
        } catch (Exception ignored) {
        }
    }

    static void save() {
        try {
            Properties p = new Properties();
            p.setProperty("channel", channel);
            p.setProperty("clientId", clientId);
            p.setProperty("token", token);
            p.setProperty("enabled", Boolean.toString(enabled));
            p.setProperty("showStats", Boolean.toString(showStats));
            p.setProperty("hudScale", Double.toString(hudScale));
            p.setProperty("streamMode", Boolean.toString(streamMode));
            p.setProperty("msgDots", Boolean.toString(msgDots));
            p.setProperty("autoStream", Boolean.toString(autoStream));
            p.setProperty("subFx", Boolean.toString(subFx));
            p.setProperty("goalFx", Boolean.toString(goalFx));
            p.setProperty("showFollowers", Boolean.toString(showFollowers));
            p.setProperty("showViewers", Boolean.toString(showViewers));
            p.setProperty("showChat", Boolean.toString(showChat));
            p.setProperty("showChatters", Boolean.toString(showChatters));
            p.setProperty("smooth", Boolean.toString(smooth));
            p.setProperty("showFollowerList", Boolean.toString(showFollowerList));
            p.setProperty("followAlert", Boolean.toString(followAlert));
            p.setProperty("showUptime", Boolean.toString(showUptime));
            p.setProperty("showPeak", Boolean.toString(showPeak));
            p.setProperty("showBadges", Boolean.toString(showBadges));
            p.setProperty("hlSound", Boolean.toString(hlSound));
            p.setProperty("keywords", keywords);
            p.setProperty("eventAlerts", Boolean.toString(eventAlerts));
            p.setProperty("raidFx", Boolean.toString(raidFx));
            p.setProperty("hideCommands", Boolean.toString(hideCommands));
            p.setProperty("hideBots", Boolean.toString(hideBots));
            p.setProperty("chatFade", Double.toString(chatFade));
            p.setProperty("followGoal", Double.toString(followGoal));
            p.setProperty("chatInMc", Boolean.toString(chatInMc));
            p.setProperty("chatLines", Double.toString(chatLines));
            p.setProperty("refresh", Double.toString(refresh));
            p.setProperty("statsX", Double.toString(statsX));
            p.setProperty("statsY", Double.toString(statsY));
            p.setProperty("chatX", Double.toString(chatX));
            p.setProperty("chatY", Double.toString(chatY));
            try (OutputStream out = Files.newOutputStream(file())) {
                p.store(out, "TwitchHUD");
            }
        } catch (Exception ignored) {
        }
    }
}

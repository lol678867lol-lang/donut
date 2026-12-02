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

    static boolean showStats = true;
    static boolean showFollowers = true;
    static boolean showViewers = true;
    static boolean showChat = true;
    static boolean showChatters = true;
    static boolean smooth = true;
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
            showStats = Boolean.parseBoolean(p.getProperty("showStats", "true"));
            showFollowers = Boolean.parseBoolean(p.getProperty("showFollowers", "true"));
            showViewers = Boolean.parseBoolean(p.getProperty("showViewers", "true"));
            showChat = Boolean.parseBoolean(p.getProperty("showChat", "true"));
            showChatters = Boolean.parseBoolean(p.getProperty("showChatters", "true"));
            smooth = Boolean.parseBoolean(p.getProperty("smooth", "true"));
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
            p.setProperty("showStats", Boolean.toString(showStats));
            p.setProperty("showFollowers", Boolean.toString(showFollowers));
            p.setProperty("showViewers", Boolean.toString(showViewers));
            p.setProperty("showChat", Boolean.toString(showChat));
            p.setProperty("showChatters", Boolean.toString(showChatters));
            p.setProperty("smooth", Boolean.toString(smooth));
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

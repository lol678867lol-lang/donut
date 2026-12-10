package de.payfx;

import net.fabricmc.loader.api.FabricLoader;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** YouTube settings, saved in config/payfx-youtube.properties. The API key is never shown on screen. */
final class YtCfg {
    private YtCfg() {}

    static final int RED = 0xFFFF4D4D;

    static String apiKey = "";
    static String channel = "";
    static String videoId = "";
    static boolean enabled = true;
    static boolean showViewers = true;
    static boolean showSubs = true;
    static boolean showChat = true;
    static boolean chatInMc = false;
    static boolean subAlert = true;
    static boolean subFx = true;
    static boolean memberFx = true;
    static double chatPoll = 15;
    static boolean autoSlow = true;
    static long usedUnits = 0;
    static String usedDay = "";
    static double statsRefresh = 30;

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("payfx-youtube.properties");
    }

    static boolean ready() {
        return enabled && !apiKey.isEmpty() && !(channel.isEmpty() && videoId.isEmpty());
    }

    static void load() {
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            Properties p = new Properties();
            try (InputStream in = Files.newInputStream(f)) {
                p.load(in);
            }
            apiKey = p.getProperty("apiKey", "").trim();
            channel = p.getProperty("channel", "").trim();
            videoId = p.getProperty("videoId", "").trim();
            enabled = Boolean.parseBoolean(p.getProperty("enabled", "true"));
            showViewers = Boolean.parseBoolean(p.getProperty("showViewers", "true"));
            showSubs = Boolean.parseBoolean(p.getProperty("showSubs", "true"));
            showChat = Boolean.parseBoolean(p.getProperty("showChat", "true"));
            chatInMc = Boolean.parseBoolean(p.getProperty("chatInMc", "false"));
            subAlert = Boolean.parseBoolean(p.getProperty("subAlert", "true"));
            subFx = Boolean.parseBoolean(p.getProperty("subFx", "true"));
            memberFx = Boolean.parseBoolean(p.getProperty("memberFx", "true"));
            chatPoll = Double.parseDouble(p.getProperty("chatPoll", "15"));
            statsRefresh = Double.parseDouble(p.getProperty("statsRefresh", "30"));
            autoSlow = Boolean.parseBoolean(p.getProperty("autoSlow", "true"));
            usedUnits = Long.parseLong(p.getProperty("usedUnits", "0"));
            usedDay = p.getProperty("usedDay", "");
        } catch (Exception ignored) {
        }
    }

    static void save() {
        try {
            Properties p = new Properties();
            p.setProperty("apiKey", apiKey);
            p.setProperty("channel", channel);
            p.setProperty("videoId", videoId);
            p.setProperty("enabled", Boolean.toString(enabled));
            p.setProperty("showViewers", Boolean.toString(showViewers));
            p.setProperty("showSubs", Boolean.toString(showSubs));
            p.setProperty("showChat", Boolean.toString(showChat));
            p.setProperty("chatInMc", Boolean.toString(chatInMc));
            p.setProperty("subAlert", Boolean.toString(subAlert));
            p.setProperty("subFx", Boolean.toString(subFx));
            p.setProperty("memberFx", Boolean.toString(memberFx));
            p.setProperty("chatPoll", Double.toString(chatPoll));
            p.setProperty("statsRefresh", Double.toString(statsRefresh));
            p.setProperty("autoSlow", Boolean.toString(autoSlow));
            p.setProperty("usedUnits", Long.toString(usedUnits));
            p.setProperty("usedDay", usedDay);
            try (OutputStream out = Files.newOutputStream(file())) {
                p.store(out, "PayFX YouTube");
            }
        } catch (Exception ignored) {
        }
    }
}

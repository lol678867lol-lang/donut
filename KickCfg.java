package de.payfx;

import net.fabricmc.loader.api.FabricLoader;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Kick settings, saved in config/payfx-kick.properties. The optional client secret is never shown on screen. */
final class KickCfg {
    private KickCfg() {}

    static final int GREEN = 0xFF53FC18;

    static String channel = "";
    static String clientId = "";
    static String clientSecret = "";
    static boolean enabled = false;
    static boolean showViewers = true;
    static boolean showFollowers = true;
    static boolean showChat = true;
    static boolean chatInMc = false;
    static boolean followFx = true;
    static boolean subFx = true;
    static double statsRefresh = 30;

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("payfx-kick.properties");
    }

    static boolean ready() {
        return enabled && !channel.isEmpty();
    }

    static void load() {
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            Properties p = new Properties();
            try (InputStream in = Files.newInputStream(f)) {
                p.load(in);
            }
            channel = p.getProperty("channel", "").trim();
            clientId = p.getProperty("clientId", "").trim();
            clientSecret = p.getProperty("clientSecret", "").trim();
            enabled = Boolean.parseBoolean(p.getProperty("enabled", "false"));
            showViewers = Boolean.parseBoolean(p.getProperty("showViewers", "true"));
            showFollowers = Boolean.parseBoolean(p.getProperty("showFollowers", "true"));
            showChat = Boolean.parseBoolean(p.getProperty("showChat", "true"));
            chatInMc = Boolean.parseBoolean(p.getProperty("chatInMc", "false"));
            followFx = Boolean.parseBoolean(p.getProperty("followFx", "true"));
            subFx = Boolean.parseBoolean(p.getProperty("subFx", "true"));
            statsRefresh = Double.parseDouble(p.getProperty("statsRefresh", "30"));
        } catch (Exception ignored) {
        }
    }

    static void save() {
        try {
            Properties p = new Properties();
            p.setProperty("channel", channel);
            p.setProperty("clientId", clientId);
            p.setProperty("clientSecret", clientSecret);
            p.setProperty("enabled", Boolean.toString(enabled));
            p.setProperty("showViewers", Boolean.toString(showViewers));
            p.setProperty("showFollowers", Boolean.toString(showFollowers));
            p.setProperty("showChat", Boolean.toString(showChat));
            p.setProperty("chatInMc", Boolean.toString(chatInMc));
            p.setProperty("followFx", Boolean.toString(followFx));
            p.setProperty("subFx", Boolean.toString(subFx));
            p.setProperty("statsRefresh", Double.toString(statsRefresh));
            try (OutputStream out = Files.newOutputStream(file())) {
                p.store(out, "PayFX Kick");
            }
        } catch (Exception ignored) {
        }
    }
}

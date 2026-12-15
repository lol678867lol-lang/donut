package de.payfx;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import javax.net.ssl.SSLSocketFactory;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Reads the chat of a Twitch channel over IRC (anonymous, read-only - no login needed). */
final class TwChat {
    private TwChat() {}

    record Msg(String name, int color, String text, long ts, String badge, boolean hl, boolean yt, boolean kick, String id) {
        Msg(String name, int color, String text, long ts, String badge, boolean hl, boolean yt, boolean kick) {
            this(name, color, text, ts, badge, hl, yt, kick, "");
        }

        Msg(String name, int color, String text, long ts, String badge, boolean hl, boolean yt) {
            this(name, color, text, ts, badge, hl, yt, false, "");
        }
    }

    // ---- messages deleted by a moderator (Twitch CLEARMSG / CLEARCHAT, YouTube, Kick) disappear here too

    static synchronized void removeId(String id) {
        if (id == null || id.isEmpty()) return;
        MSGS.removeIf(m -> id.equals(m.id()));
    }

    /** Removes all messages of one user on one platform: 0 = Twitch, 1 = YouTube, 2 = Kick. */
    static synchronized void removeUser(String name, int platform) {
        if (name == null || name.isEmpty()) return;
        MSGS.removeIf(m -> m.name().equalsIgnoreCase(name) && (m.kick() ? 2 : m.yt() ? 1 : 0) == platform);
    }

    static synchronized void clearPlatform(int platform) {
        MSGS.removeIf(m -> (m.kick() ? 2 : m.yt() ? 1 : 0) == platform);
    }

    /** Events from the chat (subs, raids, bits): {title, subtitle}. */
    static final java.util.concurrent.ConcurrentLinkedQueue<String[]> EVENTS = new java.util.concurrent.ConcurrentLinkedQueue<>();
    private static final java.util.Set<String> BOTS = java.util.Set.of("nightbot", "streamelements", "streamlabs", "moobot", "fossabot", "wizebot", "soundalerts", "commanderroot", "sery_bot");

    private static final List<Msg> MSGS = new ArrayList<>();
    static volatile String status = "not connected";

    private static Thread thread;
    private static volatile Socket socket;
    private static volatile boolean stop;

    /** Last n messages, oldest first. */
    static synchronized List<Msg> last(int n) {
        List<Msg> out = new ArrayList<>();
        for (int i = MSGS.size() - 1; i >= 0 && out.size() < n; i--) {
            Msg m = MSGS.get(i);
            if (TwCfg.streamMode && (m.yt() || m.kick())) continue;
            if (m.kick() ? (KickCfg.enabled && KickCfg.showChat) : m.yt() ? (YtCfg.enabled && YtCfg.showChat) : (TwCfg.enabled && TwCfg.showChat)) out.add(0, m);
        }
        return out;
    }

    static void addExternal(Msg m) {
        if (TwCfg.streamMode) return;   // dropped for good: they must not show up when stream mode ends
        add(m);
    }

    /** Deletes all YouTube and Kick messages (when stream mode starts). */
    static synchronized void purgeOthers() {
        MSGS.removeIf(m -> m.yt() || m.kick());
    }

    private static synchronized void add(Msg m) {
        MSGS.add(m);
        while (MSGS.size() > 60) MSGS.remove(0);
    }

    static synchronized void restart() {
        stop = true;
        try {
            if (socket != null) socket.close();
        } catch (Exception ignored) {
        }
        if (!TwCfg.enabled) {
            status = "off";
            return;
        }
        if (TwCfg.channel.isEmpty()) {
            status = "no channel set  (/twitchhud channel <name>)";
            return;
        }
        stop = false;
        final String channel = TwCfg.channel;
        thread = new Thread(() -> run(channel), "TwitchHUD-chat");
        thread.setDaemon(true);
        thread.start();
    }

    private static void run(String channel) {
        while (!stop && channel.equals(TwCfg.channel)) {
            try {
                status = "connecting ...";
                Socket s = SSLSocketFactory.getDefault().createSocket("irc.chat.twitch.tv", 6697);
                socket = s;
                s.setSoTimeout(360_000);
                BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                BufferedWriter out = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8));
                send(out, "PASS SCHMOOPIIE");
                send(out, "NICK justinfan" + (10000 + (int) (Math.random() * 80000)));
                send(out, "CAP REQ :twitch.tv/tags twitch.tv/commands");
                send(out, "JOIN #" + channel);
                String line;
                while (!stop && (line = in.readLine()) != null) {
                    if (line.startsWith("PING")) {
                        send(out, "PONG :tmi.twitch.tv");
                    } else if (line.contains(" JOIN #") || line.contains(" 366 ")) {
                        status = "connected to #" + channel;
                    } else if (line.contains(" USERNOTICE #")) {
                        notice(line);
                    } else if (line.contains(" CLEARMSG #")) {
                        removeId(tag(line.startsWith("@") ? line.substring(1, Math.max(1, line.indexOf(' '))) : "", "target-msg-id"));
                    } else if (line.contains(" CLEARCHAT #")) {
                        clearChatLine(line);
                    } else if (line.contains(" PRIVMSG #")) {
                        handle(line);
                    }
                }
            } catch (Exception e) {
                if (!stop) status = "connection lost - retrying ...";
            }
            try {
                if (socket != null) socket.close();
            } catch (Exception ignored) {
            }
            if (stop) break;
            try {
                Thread.sleep(5000);
            } catch (InterruptedException e) {
                break;
            }
        }
    }

    /** Ban or timeout removes that user's messages, a plain CLEARCHAT clears the whole chat. */
    private static void clearChatLine(String line) {
        int cc = line.indexOf(" CLEARCHAT #");
        int colon = cc < 0 ? -1 : line.indexOf(" :", cc);
        if (colon < 0) {
            clearPlatform(0);
        } else {
            removeUser(line.substring(colon + 2).trim(), 0);
        }
    }

    private static void send(BufferedWriter out, String s) throws java.io.IOException {
        out.write(s + "\r\n");
        out.flush();
    }

    private static void handle(String line) {
        String tags = "";
        String rest = line;
        if (line.startsWith("@")) {
            int sp = line.indexOf(' ');
            if (sp < 0) return;
            tags = line.substring(1, sp);
            rest = line.substring(sp + 1);
        }
        String name = tag(tags, "display-name");
        if (name.isEmpty() && rest.startsWith(":")) {
            int ex = rest.indexOf('!');
            if (ex > 0) name = rest.substring(1, ex);
        }
        int priv = rest.indexOf(" PRIVMSG #");
        int colon = priv < 0 ? -1 : rest.indexOf(" :", priv);
        if (colon < 0) return;
        String text = rest.substring(colon + 2);
        if (text.startsWith("\u0001ACTION ")) text = text.substring(8).replace("\u0001", "");
        int color = 0xFFB06CFF;
        String c = tag(tags, "color");
        if (c.length() == 7 && c.startsWith("#")) {
            try {
                color = 0xFF000000 | Integer.parseInt(c.substring(1), 16);
            } catch (NumberFormatException ignored) {
            }
        } else if (!name.isEmpty()) {
            int[] pal = {0xFFFF6A6A, 0xFF66FF99, 0xFF4DEEEA, 0xFFFFD166, 0xFFB06CFF, 0xFFFFAA44};
            color = pal[Math.abs(name.hashCode()) % pal.length];
        }
        if (!Stealth.on) TwBot.onChat(name, text);
        String bits = tag(tags, "bits");
        if (!bits.isEmpty() && TwCfg.eventAlerts) EVENTS.add(new String[]{"BITS!", (name.isEmpty() ? "?" : name) + " cheered " + bits});
        if (TwCfg.hideCommands && text.startsWith("!")) return;
        if (TwCfg.hideBots && BOTS.contains(name.toLowerCase())) return;
        String badges = tag(tags, "badges");
        String badge = badges.contains("broadcaster") ? "[B]" : badges.contains("moderator") ? "[MOD]"
                : badges.contains("vip") ? "[VIP]" : badges.contains("subscriber") ? "[SUB]" : "";
        boolean hl = false;
        String low = text.toLowerCase();
        if (!TwCfg.channel.isEmpty() && low.contains(TwCfg.channel)) hl = true;
        for (String kw : TwCfg.keywords.split(",")) {
            kw = kw.trim().toLowerCase();
            if (!kw.isEmpty() && low.contains(kw)) hl = true;
        }
        final Msg m = new Msg(name.isEmpty() ? "?" : name, color, text, System.currentTimeMillis(), badge, hl, false, false, tag(tags, "id"));
        if (hl && TwCfg.hlSound && !Stealth.on) {
            Minecraft mm = Minecraft.getInstance();
            mm.execute(() -> mm.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.EXPERIENCE_ORB_PICKUP, 1.6F)));
        }
        add(m);
        if (TwCfg.chatInMc && !Stealth.on) {
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> {
                if (mc.player != null) mc.player.displayClientMessage(Component.literal("[Twitch] ").withStyle(net.minecraft.network.chat.Style.EMPTY.withColor(0xB06CFF))
                        .append(Component.literal(m.name() + ": " + m.text())), false);
            });
        }
    }

    /** Subs, resubs, gift subs and raids (USERNOTICE lines). */
    private static void notice(String line) {
        if (!(TwCfg.eventAlerts || TwCfg.raidFx || TwCfg.subFx || TwBot.enabled) || !line.startsWith("@")) return;
        int sp = line.indexOf(' ');
        if (sp < 0) return;
        String tags = line.substring(1, sp);
        String id = tag(tags, "msg-id");
        String name = tag(tags, "display-name");
        if (name.isEmpty()) name = tag(tags, "login");
        if (name.isEmpty()) name = "?";
        switch (id) {
            case "sub" -> EVENTS.add(new String[]{"NEW SUB!", name});
            case "resub" -> EVENTS.add(new String[]{"RESUB!", name + " (" + tag(tags, "msg-param-cumulative-months") + " months)"});
            case "subgift" -> EVENTS.add(new String[]{"GIFT SUB!", name + " -> " + tag(tags, "msg-param-recipient-display-name")});
            case "submysterygift" -> EVENTS.add(new String[]{"GIFT SUBS!", name + " x" + tag(tags, "msg-param-mass-gift-count")});
            case "raid" -> EVENTS.add(new String[]{"RAID!", name + " (" + tag(tags, "msg-param-viewerCount") + " viewers)"});
            default -> {
            }
        }
    }

    private static String tag(String tags, String key) {
        for (String t : tags.split(";")) {
            int eq = t.indexOf('=');
            if (eq > 0 && t.substring(0, eq).equals(key)) return t.substring(eq + 1);
        }
        return "";
    }
}

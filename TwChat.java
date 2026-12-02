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

    record Msg(String name, int color, String text) {}

    private static final List<Msg> MSGS = new ArrayList<>();
    static volatile String status = "not connected";

    private static Thread thread;
    private static volatile Socket socket;
    private static volatile boolean stop;

    /** Last n messages, oldest first. */
    static synchronized List<Msg> last(int n) {
        int from = Math.max(0, MSGS.size() - n);
        return new ArrayList<>(MSGS.subList(from, MSGS.size()));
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
                send(out, "CAP REQ :twitch.tv/tags");
                send(out, "JOIN #" + channel);
                String line;
                while (!stop && (line = in.readLine()) != null) {
                    if (line.startsWith("PING")) {
                        send(out, "PONG :tmi.twitch.tv");
                    } else if (line.contains(" JOIN #") || line.contains(" 366 ")) {
                        status = "connected to #" + channel;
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
        final Msg m = new Msg(name.isEmpty() ? "?" : name, color, text);
        add(m);
        if (TwCfg.chatInMc) {
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> {
                if (mc.player != null) mc.player.displayClientMessage(Component.literal("[Twitch] " + m.name() + ": " + m.text()), false);
            });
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

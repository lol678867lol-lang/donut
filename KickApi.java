package de.payfx;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Kick: live state, viewers, followers and chat (read only).
 * Stats come from Kick's website API (no login). Chat comes from Kick's chat websocket (unofficial).
 * Optional fallback: official API with your own client id + secret (stats only).
 */
final class KickApi {
    private KickApi() {}

    static volatile boolean live;
    static volatile long viewers = -1;
    static volatile long lastMsg;
    static volatile long followers = -1;
    static volatile long subs = -1;
    static volatile String status = "off";
    static volatile String chatStatus = "-";
    static final ConcurrentLinkedQueue<Long> NEW_FOLLOWS = new ConcurrentLinkedQueue<>();
    static final ConcurrentLinkedQueue<String> NEW_SUBS = new ConcurrentLinkedQueue<>();

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    private static final String PUSHER = "wss://ws-us2.pusher.com/app/32cbd69e4b950bf97679?protocol=7&client=js&version=8.4.0-rc2&flash=false";
    private static Thread thread;
    private static volatile boolean stop;
    private static volatile WebSocket ws;
    private static volatile long chatroom = -1;
    private static long nextStats, nextChatTry, lastFollowers = -1;
    private static String token = "";
    private static long tokenUntil;
    private static final StringBuilder PART = new StringBuilder();

    static synchronized void restart() {
        stop = true;
        if (thread != null) thread.interrupt();
        closeWs();
        live = false;
        viewers = followers = subs = -1;
        chatroom = -1;
        lastFollowers = -1;
        nextStats = nextChatTry = 0;
        token = "";
        PART.setLength(0);
        chatStatus = "-";
        if (!KickCfg.enabled) {
            status = "off";
            return;
        }
        if (KickCfg.channel.isEmpty()) {
            status = "no channel set  (/kick channel yourname)";
            return;
        }
        stop = false;
        status = "connecting ...";
        thread = new Thread(KickApi::loop, "PayFX-kick");
        thread.setDaemon(true);
        thread.start();
    }

    private static void closeWs() {
        try {
            WebSocket w = ws;
            ws = null;
            if (w != null) w.abort();
        } catch (Exception ignored) {
        }
    }

    private static void loop() {
        while (!stop) {
            try {
                long now = System.currentTimeMillis();
                if (now >= nextStats) {
                    nextStats = now + (long) (Math.max(15, KickCfg.statsRefresh) * 1000);
                    stats();
                }
                if (chatroom > 0 && ws == null && now >= nextChatTry) {
                    nextChatTry = now + 15000;
                    connectChat();
                }
            } catch (InterruptedException e) {
                return;
            } catch (Exception e) {
                status = "error: " + e.getClass().getSimpleName();
            }
            try {
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    // ---------------------------------------------------------------- stats

    private static String slug() {
        String s = KickCfg.channel.trim().toLowerCase(java.util.Locale.ROOT);
        int i = s.lastIndexOf('/');
        if (i >= 0) s = s.substring(i + 1);
        return s.replace(' ', '-').replace('_', '-');
    }

    private static HttpResponse<String> get(String url, String bearer) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10)).GET()
                .header("Accept", "application/json")
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36");
        if (bearer != null) b.header("Authorization", "Bearer " + bearer);
        return HTTP.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static void stats() throws Exception {
        HttpResponse<String> r = get("https://kick.com/api/v2/channels/" + slug(), null);
        if (r.statusCode() == 200) {
            JsonObject o = JsonParser.parseString(r.body()).getAsJsonObject();
            JsonObject cr = o.has("chatroom") && o.get("chatroom").isJsonObject() ? o.getAsJsonObject("chatroom") : null;
            if (cr != null && cr.has("id")) chatroom = cr.get("id").getAsLong();
            if (o.has("followers_count") && !o.get("followers_count").isJsonNull()) setFollowers(o.get("followers_count").getAsLong());
            JsonElement ls = o.get("livestream");
            if (ls != null && ls.isJsonObject()) {
                live = true;
                JsonObject l = ls.getAsJsonObject();
                viewers = l.has("viewer_count") && !l.get("viewer_count").isJsonNull() ? l.get("viewer_count").getAsLong() : 0;
            } else {
                live = false;
                viewers = 0;
            }
            status = "ok" + (live ? " - LIVE" : " - offline");
            return;
        }
        if (!KickCfg.clientId.isEmpty() && !KickCfg.clientSecret.isEmpty()) {
            if (officialStats()) return;
        }
        status = r.statusCode() == 403 || r.statusCode() == 429
                ? "Kick blocks the request (HTTP " + r.statusCode() + "). Retrying; or use /kick client <id> <secret>"
                : r.statusCode() == 404 ? "channel '" + slug() + "' not found" : "Kick answered HTTP " + r.statusCode();
        nextStats = System.currentTimeMillis() + 60000;
    }

    private static boolean officialStats() throws Exception {
        long now = System.currentTimeMillis();
        if (token.isEmpty() || now > tokenUntil) {
            String body = "grant_type=client_credentials&client_id=" + java.net.URLEncoder.encode(KickCfg.clientId, StandardCharsets.UTF_8)
                    + "&client_secret=" + java.net.URLEncoder.encode(KickCfg.clientSecret, StandardCharsets.UTF_8);
            HttpRequest req = HttpRequest.newBuilder(URI.create("https://id.kick.com/oauth/token")).timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build();
            HttpResponse<String> tr = HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (tr.statusCode() != 200) {
                status = "Kick login with client id/secret failed (HTTP " + tr.statusCode() + ")";
                return false;
            }
            JsonObject t = JsonParser.parseString(tr.body()).getAsJsonObject();
            token = t.get("access_token").getAsString();
            tokenUntil = now + Math.max(60, t.has("expires_in") ? t.get("expires_in").getAsLong() : 3600) * 1000 - 60000;
        }
        HttpResponse<String> r = get("https://api.kick.com/public/v1/channels?slug=" + slug(), token);
        if (r.statusCode() != 200) {
            status = "Kick official API: HTTP " + r.statusCode();
            return false;
        }
        JsonArray d = JsonParser.parseString(r.body()).getAsJsonObject().getAsJsonArray("data");
        if (d == null || d.size() == 0) {
            status = "channel '" + slug() + "' not found";
            return false;
        }
        JsonObject c = d.get(0).getAsJsonObject();
        JsonElement st = c.get("stream");
        if (st != null && st.isJsonObject()) {
            JsonObject s = st.getAsJsonObject();
            live = s.has("is_live") && s.get("is_live").getAsBoolean();
            viewers = s.has("viewer_count") && !s.get("viewer_count").isJsonNull() ? s.get("viewer_count").getAsLong() : 0;
        }
        if (c.has("active_subscribers_count") && !c.get("active_subscribers_count").isJsonNull()) subs = c.get("active_subscribers_count").getAsLong();
        status = "ok (official API)" + (live ? " - LIVE" : " - offline");
        return true;
    }

    private static void setFollowers(long n) {
        if (lastFollowers >= 0 && n > lastFollowers) NEW_FOLLOWS.add(n);
        lastFollowers = Math.max(lastFollowers, n);
        followers = n;
    }

    // ---------------------------------------------------------------- chat

    private static void connectChat() {
        chatStatus = "connecting ...";
        final long room = chatroom;
        HTTP.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(8)).buildAsync(URI.create(PUSHER), new WebSocket.Listener() {
            @Override
            public void onOpen(WebSocket w) {
                ws = w;
                w.request(1);
            }

            @Override
            public CompletionStage<?> onText(WebSocket w, CharSequence data, boolean last) {
                PART.append(data);
                if (last) {
                    String msg = PART.toString();
                    PART.setLength(0);
                    try {
                        handle(w, msg, room);
                    } catch (Exception ignored) {
                    }
                }
                w.request(1);
                return null;
            }

            @Override
            public CompletionStage<?> onClose(WebSocket w, int code, String reason) {
                if (ws == w) ws = null;
                chatStatus = "closed, reconnecting ...";
                return null;
            }

            @Override
            public void onError(WebSocket w, Throwable error) {
                if (ws == w) ws = null;
                chatStatus = "error, reconnecting ...";
            }
        }).exceptionally(e -> {
            ws = null;
            chatStatus = "chat connection failed (retrying)";
            return null;
        });
    }

    private static void handle(WebSocket w, String raw, long room) {
        JsonObject o = JsonParser.parseString(raw).getAsJsonObject();
        String ev = o.has("event") ? o.get("event").getAsString() : "";
        switch (ev) {
            case "pusher:connection_established" -> {
                w.sendText("{\"event\":\"pusher:subscribe\",\"data\":{\"auth\":\"\",\"channel\":\"chatrooms." + room + ".v2\"}}", true);
                chatStatus = "connected";
            }
            case "pusher:ping" -> w.sendText("{\"event\":\"pusher:pong\",\"data\":{}}", true);
            case "App\\Events\\ChatMessageEvent" -> chatMsg(inner(o));
            case "App\\Events\\MessageDeletedEvent" -> {
                JsonObject d = inner(o);
                if (d != null) {
                    String mid = d.has("message") && d.get("message").isJsonObject() && d.getAsJsonObject("message").has("id")
                            ? d.getAsJsonObject("message").get("id").getAsString() : d.has("id") ? d.get("id").getAsString() : "";
                    TwChat.removeId("kick:" + mid);
                }
            }
            case "App\\Events\\UserBannedEvent" -> {
                JsonObject d = inner(o);
                if (d != null && d.has("user") && d.get("user").isJsonObject() && d.getAsJsonObject("user").has("username")) {
                    TwChat.removeUser(d.getAsJsonObject("user").get("username").getAsString(), 2);
                }
            }
            case "App\\Events\\SubscriptionEvent" -> {
                JsonObject d = inner(o);
                if (d != null && d.has("username")) {
                    String n = d.get("username").getAsString();
                    if (KickCfg.subFx) NEW_SUBS.add(n);
                }
            }
            case "App\\Events\\GiftedSubscriptionsEvent" -> {
                JsonObject d = inner(o);
                if (d != null && d.has("gifter_username") && KickCfg.subFx) NEW_SUBS.add(d.get("gifter_username").getAsString() + " (gifts)");
            }
            default -> {
            }
        }
    }

    private static JsonObject inner(JsonObject o) {
        if (!o.has("data")) return null;
        JsonElement d = o.get("data");
        if (d.isJsonPrimitive()) return JsonParser.parseString(d.getAsString()).getAsJsonObject();
        return d.isJsonObject() ? d.getAsJsonObject() : null;
    }

    private static void chatMsg(JsonObject d) {
        if (d == null || !d.has("sender") || !d.has("content")) return;
        JsonObject s = d.getAsJsonObject("sender");
        String name = s.has("username") ? s.get("username").getAsString() : "?";
        String text = d.get("content").getAsString().replaceAll("\\[emote:\\d+:([^\\]]+)\\]", "$1");
        int color = KickCfg.GREEN;
        String badge = "";
        if (s.has("identity") && s.get("identity").isJsonObject()) {
            JsonObject id = s.getAsJsonObject("identity");
            JsonElement badges = id.get("badges");
            if (badges != null && badges.isJsonArray()) {
                for (JsonElement b : badges.getAsJsonArray()) {
                    String t = b.isJsonObject() && b.getAsJsonObject().has("type") ? b.getAsJsonObject().get("type").getAsString() : "";
                    if (t.equals("broadcaster")) badge = "[HOST]";
                    else if (t.equals("moderator") && badge.isEmpty()) badge = "[MOD]";
                }
            }
        }
        TwChat.Msg m = new TwChat.Msg(name, color, text, System.currentTimeMillis(), badge, false, false, true, "kick:" + (d.has("id") ? d.get("id").getAsString() : ""));
        lastMsg = System.currentTimeMillis();
        TwChat.addExternal(m);
        mirror(m);
    }

    static void mirror(TwChat.Msg m) {
        if (!KickCfg.chatInMc || Stealth.on || TwCfg.streamMode) return;
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.player != null) {
                String b = m.badge().isEmpty() ? "" : m.badge() + " ";
                mc.player.displayClientMessage(Component.literal("[Kick] ").withStyle(Style.EMPTY.withColor(0x53FC18))
                        .append(Component.literal(b + m.name() + ": " + m.text())), false);
            }
        });
    }

    static void test() {
        TwChat.Msg m = new TwChat.Msg("TestViewer", KickCfg.GREEN, "Hello from Kick!", System.currentTimeMillis(), "", false, false, true);
        lastMsg = System.currentTimeMillis();
        TwChat.addExternal(m);
        mirror(m);
    }
}

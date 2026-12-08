package de.payfx;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/** Viewers and followers from the official Twitch API (needs a Client ID and a token, see /twitchhud). */
final class TwApi {
    private TwApi() {}

    static volatile boolean live;
    static volatile long viewers = -1;
    static volatile long startedAt = 0;
    static volatile long peak = 0;
    static volatile long followers = -1;
    static volatile java.util.List<String> recentFollowers = java.util.List.of();
    static final java.util.concurrent.ConcurrentLinkedQueue<String> NEW_FOLLOWS = new java.util.concurrent.ConcurrentLinkedQueue<>();
    private static java.util.Set<String> seenIds = new java.util.HashSet<>();
    static volatile long chatters = -1;
    static volatile String status = "waiting ...";

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    private static Thread thread;
    private static volatile boolean stop;
    private static String cachedLogin = "";
    private static String cachedId = "";

    /** Twitch user id of the channel (empty until the first API refresh worked). */
    static String channelId() {
        return cachedId;
    }

    static synchronized void restart() {
        stop = true;
        if (thread != null) thread.interrupt();
        live = false;
        viewers = -1;
        followers = -1;
        chatters = -1;
        recentFollowers = java.util.List.of();
        seenIds = new java.util.HashSet<>();
        if (!TwCfg.enabled) {
            status = "off";
            return;
        }
        if (TwCfg.channel.isEmpty()) {
            status = "no channel set";
            return;
        }
        if (TwCfg.clientId.isEmpty() || TwCfg.token.isEmpty()) {
            status = "no Client ID / token  (/twitchhud clientid, /twitchhud token)";
            return;
        }
        stop = false;
        thread = new Thread(TwApi::loop, "TwitchHUD-api");
        thread.setDaemon(true);
        thread.start();
    }

    private static void loop() {
        while (!stop) {
            try {
                refresh();
            } catch (InterruptedException e) {
                return;
            } catch (Exception e) {
                status = "error: " + e.getClass().getSimpleName();
            }
            try {
                Thread.sleep((long) Math.max(1, TwCfg.refresh) * 1000L);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private static HttpResponse<String> get(String url) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .header("Client-Id", TwCfg.clientId)
                .header("Authorization", "Bearer " + TwCfg.token)
                .GET().build();
        return HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static void refresh() throws Exception {
        String login = TwCfg.channel;
        if (!login.equals(cachedLogin) || cachedId.isEmpty()) {
            HttpResponse<String> r = get("https://api.twitch.tv/helix/users?login=" + URLEncoder.encode(login, StandardCharsets.UTF_8));
            if (r.statusCode() == 401) {
                status = "token invalid or expired (401)";
                return;
            }
            JsonArray data = JsonParser.parseString(r.body()).getAsJsonObject().getAsJsonArray("data");
            if (data == null || data.size() == 0) {
                status = "channel '" + login + "' not found";
                return;
            }
            cachedId = data.get(0).getAsJsonObject().get("id").getAsString();
            cachedLogin = login;
        }
        // viewers
        HttpResponse<String> sr = get("https://api.twitch.tv/helix/streams?user_id=" + cachedId);
        if (sr.statusCode() == 401) {
            status = "token invalid or expired (401)";
            return;
        }
        JsonArray sd = JsonParser.parseString(sr.body()).getAsJsonObject().getAsJsonArray("data");
        if (sd != null && sd.size() > 0) {
            live = true;
            viewers = sd.get(0).getAsJsonObject().get("viewer_count").getAsLong();
            if (viewers > peak) peak = viewers;
            try {
                startedAt = java.time.Instant.parse(sd.get(0).getAsJsonObject().get("started_at").getAsString()).toEpochMilli();
            } catch (Exception e) {
                startedAt = 0;
            }
        } else {
            live = false;
            viewers = 0;
            startedAt = 0;
            peak = 0;
        }
        // followers
        HttpResponse<String> fr = get("https://api.twitch.tv/helix/channels/followers?broadcaster_id=" + cachedId + "&first=5");
        if (fr.statusCode() == 200) {
            JsonObject fo = JsonParser.parseString(fr.body()).getAsJsonObject();
            followers = fo.has("total") ? fo.get("total").getAsLong() : -1;
            // who followed last (newest first) + detect new followers since the last check
            JsonArray fd = fo.has("data") && fo.get("data").isJsonArray() ? fo.getAsJsonArray("data") : new JsonArray();
            java.util.List<String> names = new java.util.ArrayList<>();
            java.util.Set<String> ids = new java.util.HashSet<>();
            for (int i = 0; i < fd.size(); i++) {
                JsonObject u = fd.get(i).getAsJsonObject();
                String id = u.has("user_id") ? u.get("user_id").getAsString() : "";
                String n = u.has("user_name") ? u.get("user_name").getAsString() : (u.has("user_login") ? u.get("user_login").getAsString() : "?");
                names.add(n);
                ids.add(id);
                if (!seenIds.isEmpty() && !seenIds.contains(id)) NEW_FOLLOWS.add(n);
            }
            recentFollowers = names;
            if (!ids.isEmpty()) seenIds = ids;
            status = "ok";
        } else if (fr.statusCode() == 401 || fr.statusCode() == 403) {
            followers = -1;
            status = "viewers ok - followers need scope moderator:read:followers (token of the broadcaster)";
        } else {
            status = "followers: HTTP " + fr.statusCode();
        }
        // chatters currently connected to the chat (token of the channel owner, scope moderator:read:chatters)
        HttpResponse<String> cr = get("https://api.twitch.tv/helix/chat/chatters?broadcaster_id=" + cachedId
                + "&moderator_id=" + cachedId + "&first=1");
        if (cr.statusCode() == 200) {
            JsonObject co = JsonParser.parseString(cr.body()).getAsJsonObject();
            chatters = co.has("total") ? co.get("total").getAsLong() : -1;
        } else {
            chatters = -1;
            if (status.equals("ok")) status = "ok - chatters need scope moderator:read:chatters";
        }
    }
}

package de.payfx;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

/** YouTube Data API v3: live detection, viewers, subscribers and live chat (read only, API key only). */
final class YtApi {
    private YtApi() {}

    static volatile boolean live;
    static volatile long viewers = -1;
    static volatile long lastMsg;
    static volatile long subs = -1;
    static volatile boolean subsHidden;
    static volatile String status = "off";
    static final ConcurrentLinkedQueue<Long> NEW_SUBS = new ConcurrentLinkedQueue<>();
    static final ConcurrentLinkedQueue<String> NEW_MEMBERS = new ConcurrentLinkedQueue<>();

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    private static Thread thread;
    private static volatile boolean stop;

    private static String channelId = "", uploads = "", liveVideo = "", chatId = "", pageToken = "", lastReason = "";
    private static boolean firstPoll;
    private static long nextSubs, nextLive, nextViewers, nextChat, blockedUntil, lastSubs = -1;

    static synchronized void restart() {
        stop = true;
        if (thread != null) thread.interrupt();
        live = false;
        viewers = -1;
        subs = -1;
        subsHidden = false;
        channelId = "";
        uploads = "";
        liveVideo = "";
        chatId = "";
        pageToken = "";
        lastReason = "";
        lastSubs = -1;
        nextSubs = nextLive = nextViewers = nextChat = blockedUntil = 0;
        if (!YtCfg.enabled) {
            status = "off";
            return;
        }
        if (YtCfg.apiKey.isEmpty()) {
            status = "no API key  (/youtube tutorial)";
            return;
        }
        if (YtCfg.channel.isEmpty() && YtCfg.videoId.isEmpty()) {
            status = "no channel set  (/youtube channel @yourname)";
            return;
        }
        stop = false;
        status = "connecting ...";
        thread = new Thread(YtApi::loop, "PayFX-youtube");
        thread.setDaemon(true);
        thread.start();
    }

    private static void loop() {
        while (!stop) {
            try {
                step(System.currentTimeMillis());
            } catch (InterruptedException e) {
                return;
            } catch (Exception e) {
                status = "error: " + e.getClass().getSimpleName();
                blockedUntil = System.currentTimeMillis() + 15000;
            }
            try {
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private static void step(long now) throws Exception {
        if (now < blockedUntil) return;
        if (channelId.isEmpty() && !YtCfg.channel.isEmpty()) {
            if (!resolve()) {
                blockedUntil = now + 30000;
                return;
            }
        }
        if (!channelId.isEmpty() && now >= nextSubs) {
            nextSubs = now + (long) (120000 * slowFactor());
            subs();
        }
        if (liveVideo.isEmpty()) {
            if (now >= nextLive) {
                nextLive = now + (long) (60000 * slowFactor());
                findLive();
                nextViewers = now + (long) (YtCfg.statsRefresh * slowFactor() * 1000);
                nextChat = now;
            }
            return;
        }
        if (now >= nextViewers) {
            nextViewers = now + (long) (Math.max(10, YtCfg.statsRefresh) * slowFactor() * 1000);
            viewers();
        }
        if (!chatId.isEmpty() && now >= nextChat) chat(now);
    }

    // ---------------------------------------------------------------- http

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    /** Calls the API. Returns null on any error (status and lastReason are set). */
    private static JsonObject call(String path) throws Exception {
        addUnits(path.startsWith("liveChat") ? 5 : 1);
        String url = "https://www.googleapis.com/youtube/v3/" + path + (path.contains("?") ? "&" : "?") + "key=" + enc(YtCfg.apiKey);
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10)).GET().build();
        HttpResponse<String> r = HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        JsonObject o;
        try {
            o = JsonParser.parseString(r.body()).getAsJsonObject();
        } catch (Exception e) {
            lastReason = "http" + r.statusCode();
            status = "YouTube answered with HTTP " + r.statusCode();
            blockedUntil = System.currentTimeMillis() + 15000;
            return null;
        }
        if (r.statusCode() >= 400) {
            String reason = "http" + r.statusCode();
            try {
                reason = o.getAsJsonObject("error").getAsJsonArray("errors").get(0).getAsJsonObject().get("reason").getAsString();
            } catch (Exception ignored) {
            }
            lastReason = reason;
            long wait = 20000;
            if (reason.equals("quotaExceeded") || reason.equals("dailyLimitExceeded") || reason.equals("rateLimitExceeded")) {
                status = "daily YouTube quota used up - continues later (resets about 9:00 German time)";
                wait = 15 * 60000L;
            } else if (reason.equals("keyInvalid") || reason.equals("badRequest")) {
                status = "API key not accepted  (/youtube apikey ...)";
                wait = 60000;
            } else if (reason.equals("accessNotConfigured") || reason.equals("forbidden") && r.statusCode() == 403 && !reason.startsWith("liveChat")) {
                status = "YouTube Data API v3 is not enabled for this key (see /youtube tutorial 3)";
                wait = 60000;
            } else if (reason.equals("ipRefererBlocked") || reason.equals("API_KEY_HTTP_REFERRER_BLOCKED")) {
                status = "API key has a website restriction - remove it (/youtube tutorial 4)";
                wait = 60000;
            } else if (reason.startsWith("liveChat")) {
                status = "live chat ended / not available";
                wait = 0;
            } else {
                status = "YouTube error: " + reason;
            }
            blockedUntil = System.currentTimeMillis() + wait;
            return null;
        }
        lastReason = "";
        return o;
    }

    // ---------------------------------------------------------------- quota (own estimate, 10,000 units per day, reset at midnight Pacific time)

    static final long QUOTA = 10000;
    private static int unsaved;

    private static void addUnits(int u) {
        String day = java.time.LocalDate.now(java.time.ZoneId.of("America/Los_Angeles")).toString();
        if (!day.equals(YtCfg.usedDay)) {
            YtCfg.usedDay = day;
            YtCfg.usedUnits = 0;
        }
        YtCfg.usedUnits += u;
        if (++unsaved >= 10) {
            unsaved = 0;
            YtCfg.save();
        }
    }

    /** Estimated quota left today, 0..100. */
    static int quotaLeftPct() {
        String day = java.time.LocalDate.now(java.time.ZoneId.of("America/Los_Angeles")).toString();
        long used = day.equals(YtCfg.usedDay) ? YtCfg.usedUnits : 0;
        return (int) Math.max(0, Math.min(100, 100 - used * 100 / QUOTA));
    }

    /** Extra seconds added to the intervals when less than 30% of the quota is left (15 s -> 20 s -> 25 s ...). */
    static int slowExtraSec() {
        if (!YtCfg.autoSlow) return 0;
        int left = quotaLeftPct();
        if (left >= 30) return 0;
        return 5 * (1 + (29 - left) / 5);
    }

    static double slowFactor() {
        return (YtCfg.chatPoll + slowExtraSec()) / YtCfg.chatPoll;
    }

    private static JsonArray items(JsonObject o) {
        return o.has("items") && o.get("items").isJsonArray() ? o.getAsJsonArray("items") : new JsonArray();
    }

    private static String str(JsonObject o, String k) {
        return o != null && o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : "";
    }

    private static JsonObject obj(JsonObject o, String k) {
        return o != null && o.has(k) && o.get(k).isJsonObject() ? o.getAsJsonObject(k) : null;
    }

    // ---------------------------------------------------------------- channel, subscribers

    private static boolean resolve() throws Exception {
        String c = YtCfg.channel.trim();
        String q;
        if (c.startsWith("UC") && c.length() >= 20) q = "id=" + enc(c);
        else q = "forHandle=" + enc(c.startsWith("@") ? c : "@" + c);
        JsonObject o = call("channels?part=contentDetails,statistics&" + q);
        if (o == null) return false;
        JsonArray it = items(o);
        if (it.size() == 0) {
            status = "YouTube channel '" + c + "' not found (use the @handle or the UC... id)";
            return false;
        }
        JsonObject ch = it.get(0).getAsJsonObject();
        channelId = str(ch, "id");
        JsonObject cd = obj(ch, "contentDetails");
        JsonObject rp = obj(cd, "relatedPlaylists");
        uploads = str(rp, "uploads");
        readStats(obj(ch, "statistics"));
        status = "ok - waiting for a live stream";
        nextSubs = System.currentTimeMillis() + 120000;
        return true;
    }

    private static void subs() throws Exception {
        JsonObject o = call("channels?part=statistics&id=" + enc(channelId));
        if (o == null) return;
        JsonArray it = items(o);
        if (it.size() > 0) readStats(obj(it.get(0).getAsJsonObject(), "statistics"));
    }

    private static void readStats(JsonObject st) {
        if (st == null) return;
        subsHidden = st.has("hiddenSubscriberCount") && st.get("hiddenSubscriberCount").getAsBoolean();
        if (subsHidden || !st.has("subscriberCount")) {
            subs = -1;
            return;
        }
        long n = Long.parseLong(st.get("subscriberCount").getAsString());
        if (lastSubs >= 0 && n > lastSubs) NEW_SUBS.add(n);
        lastSubs = Math.max(lastSubs, n);
        subs = n;
    }

    // ---------------------------------------------------------------- live stream

    private static void findLive() throws Exception {
        List<String> ids = new ArrayList<>();
        if (!YtCfg.videoId.isEmpty()) {
            ids.add(YtCfg.videoId);
        } else if (!uploads.isEmpty()) {
            JsonObject o = call("playlistItems?part=contentDetails&maxResults=8&playlistId=" + enc(uploads));
            if (o == null) return;
            for (JsonElement e : items(o)) {
                String v = str(obj(e.getAsJsonObject(), "contentDetails"), "videoId");
                if (!v.isEmpty()) ids.add(v);
            }
        }
        if (ids.isEmpty()) {
            live = false;
            viewers = -1;
            status = "ok - waiting for a live stream";
            return;
        }
        JsonObject o = call("videos?part=liveStreamingDetails&id=" + enc(String.join(",", ids)));
        if (o == null) return;
        for (JsonElement e : items(o)) {
            JsonObject v = e.getAsJsonObject();
            JsonObject d = obj(v, "liveStreamingDetails");
            if (d == null || !d.has("actualStartTime") || d.has("actualEndTime")) continue;
            liveVideo = str(v, "id");
            chatId = str(d, "activeLiveChatId");
            pageToken = "";
            firstPoll = true;
            live = true;
            viewers = d.has("concurrentViewers") ? Long.parseLong(d.get("concurrentViewers").getAsString()) : 0;
            status = chatId.isEmpty() ? "live (chat is off for this stream)" : "live - chat connected";
            return;
        }
        live = false;
        viewers = -1;
        status = "ok - waiting for a live stream";
    }

    private static void viewers() throws Exception {
        JsonObject o = call("videos?part=liveStreamingDetails&id=" + enc(liveVideo));
        if (o == null) return;
        JsonArray it = items(o);
        JsonObject d = it.size() > 0 ? obj(it.get(0).getAsJsonObject(), "liveStreamingDetails") : null;
        if (d == null || d.has("actualEndTime")) {
            endLive();
            return;
        }
        viewers = d.has("concurrentViewers") ? Long.parseLong(d.get("concurrentViewers").getAsString()) : 0;
    }

    private static void endLive() {
        live = false;
        viewers = -1;
        liveVideo = "";
        chatId = "";
        pageToken = "";
        nextLive = System.currentTimeMillis() + 20000;
        status = "stream ended - waiting for the next one";
    }

    // ---------------------------------------------------------------- chat

    private static void chat(long now) throws Exception {
        String p = "liveChat/messages?part=snippet,authorDetails&maxResults=200&liveChatId=" + enc(chatId)
                + (pageToken.isEmpty() ? "" : "&pageToken=" + enc(pageToken));
        JsonObject o = call(p);
        if (o == null) {
            if (lastReason.startsWith("liveChat")) {
                endLive();
                blockedUntil = 0;
            }
            nextChat = now + 30000;
            return;
        }
        pageToken = str(o, "nextPageToken");
        long poll = o.has("pollingIntervalMillis") ? o.get("pollingIntervalMillis").getAsLong() : 20000;
        nextChat = now + Math.max(poll, (long) ((YtCfg.chatPoll + slowExtraSec()) * 1000));
        if (firstPoll) {
            firstPoll = false; // old messages from before you started are skipped
            return;
        }
        for (JsonElement e : items(o)) {
            try {
                handle(e.getAsJsonObject());
            } catch (RuntimeException ignored) {
            }
        }
    }

    private static void handle(JsonObject m) {
        JsonObject sn = obj(m, "snippet");
        JsonObject au = obj(m, "authorDetails");
        String type = str(sn, "type");
        if (type.equals("messageDeletedEvent")) {
            TwChat.removeId("yt:" + str(obj(sn, "messageDeletedDetails"), "deletedMessageId"));
            return;
        }
        if (type.equals("userBannedEvent")) {
            JsonObject bd = obj(obj(sn, "userBannedDetails"), "bannedUserDetails");
            TwChat.removeUser(str(bd, "displayName"), 1);
            return;
        }
        if (!(type.equals("textMessageEvent") || type.equals("superChatEvent") || type.equals("superStickerEvent")
                || type.equals("newSponsorEvent") || type.equals("memberMilestoneChatEvent"))) return;
        String text = str(sn, "displayMessage");
        if (text.isEmpty()) return;
        String name = str(au, "displayName");
        if (name.isEmpty()) name = "?";
        if (TwCfg.hideCommands && text.startsWith("!")) return;
        String badge = "";
        JsonObject sc = obj(sn, "superChatDetails");
        if (sc != null) badge = "[" + str(sc, "amountDisplayString") + "]";
        else if (type.equals("newSponsorEvent")) badge = "[NEW MEMBER]";
        else if (str(au, "isChatOwner").equals("true")) badge = "[OWNER]";
        else if (str(au, "isChatModerator").equals("true")) badge = "[MOD]";
        else if (str(au, "isChatSponsor").equals("true")) badge = "[MEMBER]";
        boolean hl = false;
        String low = text.toLowerCase();
        for (String kw : TwCfg.keywords.split(",")) {
            kw = kw.trim().toLowerCase();
            if (!kw.isEmpty() && low.contains(kw)) hl = true;
        }
        if (sc != null) hl = true;
        if (type.equals("newSponsorEvent") && YtCfg.memberFx) NEW_MEMBERS.add(name);
        final TwChat.Msg msg = new TwChat.Msg(name, YtCfg.RED, text, System.currentTimeMillis(), badge, hl, true, false, "yt:" + str(m, "id"));
        lastMsg = System.currentTimeMillis();
        TwChat.addExternal(msg);
        mirror(msg);
    }

    static void mirror(TwChat.Msg m) {
        if (!YtCfg.chatInMc || Stealth.on || TwCfg.streamMode) return;
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.player != null) {
                String b = m.badge().isEmpty() ? "" : m.badge() + " ";
                mc.player.displayClientMessage(Component.literal("[YouTube] ").withStyle(Style.EMPTY.withColor(0xFF4D4D))
                        .append(Component.literal(b + m.name() + ": " + m.text())), false);
            }
        });
    }

    static void test() {
        TwChat.Msg m = new TwChat.Msg("TestViewer", YtCfg.RED, "Hello from YouTube!", System.currentTimeMillis(), "", false, true);
        lastMsg = System.currentTimeMillis();
        TwChat.addExternal(m);
        mirror(m);
    }
}

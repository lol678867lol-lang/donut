package de.payfx;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;

import java.io.Reader;
import java.io.Writer;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Chat bot: writes into your Twitch chat (as your own account, with the same token as the overlay).
 * Needs the token scope user:write:chat. Everything is OFF until you switch it on (/twitch bot on).
 * It never sends faster than 1 message per 2 seconds and at most 15 messages per 30 seconds.
 */
final class TwBot {
    private TwBot() {}

    static volatile boolean enabled = false;
    static boolean builtin = true;          // !viewers !followers !uptime
    static boolean thankFollow = true;
    static boolean thankSub = true;
    static boolean thankRaid = true;
    static int timerMin = 0;                // 0 = off
    static String timerText = "Thanks for watching! Follow if you like the stream.";
    static String followText = "Thanks for the follow, {user}! Welcome!";
    static String subText = "Thank you for the sub, {user}! You are awesome!";
    static String raidText = "Welcome raiders from {user}! Thanks for the raid!";
    static final Map<String, String> COMMANDS = new ConcurrentSkipListMap<>();
    static volatile String status = "off";

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    private static final LinkedBlockingQueue<String> QUEUE = new LinkedBlockingQueue<>(50);
    private static final ArrayDeque<Long> SENT = new ArrayDeque<>();
    private static final Map<String, Long> COOLDOWN = new java.util.concurrent.ConcurrentHashMap<>();
    private static Thread worker;
    private static long lastTimer = System.currentTimeMillis();

    // ------------------------------------------------------------------ config

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("payfx-bot.properties");
    }

    static void load() {
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            Properties p = new Properties();
            try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
                p.load(r);
            }
            enabled = Boolean.parseBoolean(p.getProperty("enabled", "false"));
            builtin = Boolean.parseBoolean(p.getProperty("builtin", "true"));
            thankFollow = Boolean.parseBoolean(p.getProperty("thankFollow", "true"));
            thankSub = Boolean.parseBoolean(p.getProperty("thankSub", "true"));
            thankRaid = Boolean.parseBoolean(p.getProperty("thankRaid", "true"));
            timerMin = Integer.parseInt(p.getProperty("timerMin", "0"));
            timerText = p.getProperty("timerText", timerText);
            followText = p.getProperty("followText", followText);
            subText = p.getProperty("subText", subText);
            raidText = p.getProperty("raidText", raidText);
            COMMANDS.clear();
            for (String k : p.stringPropertyNames()) {
                if (k.startsWith("cmd.")) COMMANDS.put(k.substring(4).toLowerCase(), p.getProperty(k));
            }
        } catch (Exception ignored) {
        }
        status = enabled ? "on" : "off";
    }

    static void save() {
        try {
            Properties p = new Properties();
            p.setProperty("enabled", Boolean.toString(enabled));
            p.setProperty("builtin", Boolean.toString(builtin));
            p.setProperty("thankFollow", Boolean.toString(thankFollow));
            p.setProperty("thankSub", Boolean.toString(thankSub));
            p.setProperty("thankRaid", Boolean.toString(thankRaid));
            p.setProperty("timerMin", Integer.toString(timerMin));
            p.setProperty("timerText", timerText);
            p.setProperty("followText", followText);
            p.setProperty("subText", subText);
            p.setProperty("raidText", raidText);
            for (Map.Entry<String, String> e : COMMANDS.entrySet()) p.setProperty("cmd." + e.getKey(), e.getValue());
            try (Writer w = Files.newBufferedWriter(file(), StandardCharsets.UTF_8)) {
                p.store(w, "PayFX chat bot");
            }
        } catch (Exception ignored) {
        }
    }

    // ------------------------------------------------------------------ sending

    private static String fill(String t, String user) {
        return t.replace("{user}", user)
                .replace("{channel}", TwCfg.channel)
                .replace("{viewers}", TwitchHud.num(TwApi.viewers))
                .replace("{followers}", TwitchHud.num(TwApi.followers))
                .replace("{uptime}", TwitchHud.uptime());
    }

    /** Puts a message in the send queue. Returns false when the bot cannot send right now. */
    static boolean send(String text) {
        if (text == null) return false;
        String t = text.replace('\n', ' ').replace('\r', ' ').trim();
        if (t.isEmpty()) return false;
        if (t.length() > 450) t = t.substring(0, 450);
        // never start with ! or / : the bot must not trigger commands (also not its own) or chat commands
        if (t.startsWith("!") || t.startsWith("/") || t.startsWith(".")) t = "- " + t;
        if (TwCfg.clientId.isEmpty() || TwCfg.token.isEmpty()) {
            status = "needs Client ID + token (/twitch tutorial)";
            return false;
        }
        if (!QUEUE.offer(t)) {
            status = "too many messages waiting - dropped";
            return false;
        }
        startWorker();
        return true;
    }

    private static synchronized void startWorker() {
        if (worker != null && worker.isAlive()) return;
        worker = new Thread(TwBot::loop, "payfx-bot");
        worker.setDaemon(true);
        worker.start();
    }

    private static void loop() {
        while (true) {
            try {
                String msg = QUEUE.take();
                // at most 15 messages per 30 seconds
                long now = System.currentTimeMillis();
                while (!SENT.isEmpty() && now - SENT.peekFirst() > 30_000) SENT.pollFirst();
                if (SENT.size() >= 15) {
                    Thread.sleep(Math.max(500, 30_000 - (now - SENT.peekFirst())));
                }
                post(msg);
                SENT.addLast(System.currentTimeMillis());
                Thread.sleep(2000);
            } catch (InterruptedException e) {
                return;
            } catch (Exception e) {
                status = "error: " + e.getClass().getSimpleName();
            }
        }
    }

    private static void post(String msg) throws Exception {
        String id = TwApi.channelId();
        if (id.isEmpty()) {
            status = "waiting for the API (channel id not known yet)";
            return;
        }
        JsonObject body = new JsonObject();
        body.addProperty("broadcaster_id", id);
        body.addProperty("sender_id", id);
        body.addProperty("message", msg);
        HttpRequest req = HttpRequest.newBuilder(URI.create("https://api.twitch.tv/helix/chat/messages"))
                .timeout(Duration.ofSeconds(10))
                .header("Client-Id", TwCfg.clientId)
                .header("Authorization", "Bearer " + TwCfg.token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8)).build();
        HttpResponse<String> r = HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (r.statusCode() == 200) {
            status = "ok";
            try {
                JsonArray d = JsonParser.parseString(r.body()).getAsJsonObject().getAsJsonArray("data");
                if (d != null && d.size() > 0 && !d.get(0).getAsJsonObject().get("is_sent").getAsBoolean()) {
                    status = "message was not sent (blocked by Twitch / AutoMod)";
                }
            } catch (Exception ignored) {
            }
        } else if (r.statusCode() == 401 || r.statusCode() == 403) {
            status = "token needs the permission user:write:chat - redo /twitch tutorial 5 with the new link";
        } else {
            status = "HTTP " + r.statusCode();
        }
    }

    // ------------------------------------------------------------------ reactions

    private static boolean cool(String key, long ms) {
        long now = System.currentTimeMillis();
        Long last = COOLDOWN.get(key);
        if (last != null && now - last < ms) return false;
        COOLDOWN.put(key, now);
        return true;
    }

    /** Called for every chat message (from the chat connection thread). */
    static void onChat(String name, String text) {
        if (!enabled || !text.startsWith("!") || name == null) return;
        if (name.toLowerCase().endsWith("bot")) return;
        String cmd = text.split("\\s+", 2)[0].substring(1).toLowerCase();
        if (cmd.isEmpty() || !cool("cmd:" + cmd, 8000) || !cool("global", 2000)) return;
        String reply = COMMANDS.get(cmd);
        if (reply == null && builtin) {
            switch (cmd) {
                case "viewers" -> reply = TwApi.viewers < 0 ? null : "Viewers right now: {viewers}";
                case "followers" -> reply = TwApi.followers < 0 ? null : "{channel} has {followers} followers!";
                case "uptime" -> reply = TwApi.live ? "Live for {uptime}" : null;
                default -> {
                }
            }
        }
        if (reply != null) send(fill(reply, name));
    }

    static void onFollow(String name) {
        if (enabled && thankFollow) send(fill(followText, name));
    }

    /** ev = {title, text} as put into TwChat.EVENTS. */
    static void onEvent(String title, String text) {
        if (!enabled) return;
        String who = text.split(" ", 2)[0];
        if (thankSub && (title.equals("NEW SUB!") || title.equals("RESUB!") || title.equals("GIFT SUB!") || title.equals("GIFT SUBS!"))) {
            send(fill(subText, who));
        } else if (thankRaid && title.equals("RAID!")) {
            send(fill(raidText, who));
        }
    }

    static void setTimer(int minutes) {
        timerMin = Math.max(0, minutes);
        lastTimer = System.currentTimeMillis();
    }

    /** Called every client tick: the timed message (only while you are live). */
    static void tick() {
        if (!enabled || timerMin <= 0) return;
        long now = System.currentTimeMillis();
        if (now - lastTimer < timerMin * 60_000L) return;
        lastTimer = now;
        if (TwApi.live) send(fill(timerText, ""));
    }

    // ------------------------------------------------------------------ commands: /twitch bot ...

    private static int reply(FabricClientCommandSource s, String text) {
        s.sendFeedback(Component.literal(text));
        return 1;
    }

    private static String onoff(boolean b) {
        return b ? "ON" : "OFF";
    }

    private static int info(FabricClientCommandSource s) {
        reply(s, "Chat bot: " + onoff(enabled) + "   (last result: " + status + ")");
        reply(s, "  built-in !viewers !followers !uptime: " + onoff(builtin));
        reply(s, "  thank new followers: " + onoff(thankFollow) + "  subs: " + onoff(thankSub) + "  raids: " + onoff(thankRaid));
        reply(s, "  timed message: " + (timerMin > 0 ? "every " + timerMin + " min, only while live" : "off"));
        reply(s, "  own commands: " + (COMMANDS.isEmpty() ? "none" : "!" + String.join(" !", COMMANDS.keySet())));
        reply(s, "More: /twitch help bot");
        return 1;
    }

    static LiteralArgumentBuilder<FabricClientCommandSource> node() {
        return ClientCommandManager.literal("bot")
                .executes(ctx -> info(ctx.getSource()))
                .then(ClientCommandManager.literal("on").executes(ctx -> {
                    enabled = true;
                    save();
                    status = "on";
                    return reply(ctx.getSource(), "Chat bot ON. It needs the token permission user:write:chat (see /twitch help bot).");
                }))
                .then(ClientCommandManager.literal("off").executes(ctx -> {
                    enabled = false;
                    QUEUE.clear();
                    save();
                    status = "off";
                    return reply(ctx.getSource(), "Chat bot OFF.");
                }))
                .then(ClientCommandManager.literal("say")
                        .then(ClientCommandManager.argument("text", StringArgumentType.greedyString()).executes(ctx -> {
                            boolean ok = send(StringArgumentType.getString(ctx, "text"));
                            return reply(ctx.getSource(), ok ? "Sending to your chat ..." : "Could not send: " + status);
                        })))
                .then(ClientCommandManager.literal("toggle")
                        .then(ClientCommandManager.literal("follow").executes(ctx -> {
                            thankFollow = !thankFollow;
                            save();
                            return reply(ctx.getSource(), "Thank new followers: " + onoff(thankFollow));
                        }))
                        .then(ClientCommandManager.literal("sub").executes(ctx -> {
                            thankSub = !thankSub;
                            save();
                            return reply(ctx.getSource(), "Thank subs: " + onoff(thankSub));
                        }))
                        .then(ClientCommandManager.literal("raid").executes(ctx -> {
                            thankRaid = !thankRaid;
                            save();
                            return reply(ctx.getSource(), "Thank raids: " + onoff(thankRaid));
                        }))
                        .then(ClientCommandManager.literal("builtin").executes(ctx -> {
                            builtin = !builtin;
                            save();
                            return reply(ctx.getSource(), "Built-in !viewers !followers !uptime: " + onoff(builtin));
                        })))
                .then(ClientCommandManager.literal("text")
                        .then(textNode("follow"))
                        .then(textNode("sub"))
                        .then(textNode("raid"))
                        .then(textNode("timer")))
                .then(ClientCommandManager.literal("timer")
                        .then(ClientCommandManager.argument("minutes", StringArgumentType.word()).executes(ctx -> {
                            String raw = StringArgumentType.getString(ctx, "minutes");
                            try {
                                int m = raw.equalsIgnoreCase("off") ? 0 : Integer.parseInt(raw);
                                if (m < 0 || (m > 0 && m < 5)) return reply(ctx.getSource(), "Use off or at least 5 minutes (no spam).");
                                timerMin = m;
                                lastTimer = System.currentTimeMillis();
                                save();
                                return reply(ctx.getSource(), m == 0 ? "Timed message off." : "Timed message every " + m + " minutes while you are live.");
                            } catch (NumberFormatException e) {
                                return reply(ctx.getSource(), "Use a number of minutes, e.g. /twitch bot timer 15  (or off)");
                            }
                        })))
                .then(ClientCommandManager.literal("add")
                        .then(ClientCommandManager.argument("name", StringArgumentType.word())
                                .then(ClientCommandManager.argument("reply", StringArgumentType.greedyString()).executes(ctx -> {
                                    String n = StringArgumentType.getString(ctx, "name").toLowerCase().replace("!", "");
                                    COMMANDS.put(n, StringArgumentType.getString(ctx, "reply"));
                                    save();
                                    return reply(ctx.getSource(), "Command !" + n + " saved. Viewers type !" + n + " in your chat.");
                                }))))
                .then(ClientCommandManager.literal("remove")
                        .then(ClientCommandManager.argument("name", StringArgumentType.word()).executes(ctx -> {
                            String n = StringArgumentType.getString(ctx, "name").toLowerCase().replace("!", "");
                            boolean had = COMMANDS.remove(n) != null;
                            save();
                            return reply(ctx.getSource(), had ? "Command !" + n + " removed." : "There is no command !" + n);
                        })))
                .then(ClientCommandManager.literal("list").executes(ctx -> {
                    if (COMMANDS.isEmpty()) return reply(ctx.getSource(), "No own commands yet. Add one: /twitch bot add discord Join us at ...");
                    for (Map.Entry<String, String> e : COMMANDS.entrySet()) reply(ctx.getSource(), "!" + e.getKey() + "  ->  " + e.getValue());
                    return 1;
                }));
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> textNode(String which) {
        return ClientCommandManager.literal(which)
                .then(ClientCommandManager.argument("text", StringArgumentType.greedyString()).executes(ctx -> {
                    String t = StringArgumentType.getString(ctx, "text");
                    switch (which) {
                        case "follow" -> followText = t;
                        case "sub" -> subText = t;
                        case "raid" -> raidText = t;
                        default -> timerText = t;
                    }
                    save();
                    return reply(ctx.getSource(), "Saved. You can use {user} {channel} {viewers} {followers} {uptime}");
                }));
    }
}

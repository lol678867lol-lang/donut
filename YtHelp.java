package de.payfx;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

import java.net.URI;

/** /youtube tutorial, channel, apikey, video, status, reconnect. */
final class YtHelp {
    private YtHelp() {}

    private static final int STEPS = 7;

    private static void line(FabricClientCommandSource s, String text, ChatFormatting c) {
        s.sendFeedback(Component.literal(text).withStyle(c));
    }

    private static void plain(FabricClientCommandSource s, String t) {
        line(s, t, ChatFormatting.WHITE);
    }

    private static void cmd(FabricClientCommandSource s, String t) {
        line(s, "   " + t, ChatFormatting.AQUA);
    }

    private static void link(FabricClientCommandSource s, String label, String url) {
        s.sendFeedback(Component.literal("   >> " + label + " (click to open)")
                .withStyle(Style.EMPTY.withColor(ChatFormatting.GREEN).withUnderlined(true)
                        .withClickEvent(new ClickEvent.OpenUrl(URI.create(url)))));
    }

    private static String mark(boolean ok) {
        return ok ? "[done] " : "[todo] ";
    }

    static int tutorial(FabricClientCommandSource s, int step) {
        line(s, "", ChatFormatting.WHITE);
        line(s, "=== YOUTUBE TUTORIAL  -  step " + step + " of " + STEPS + " ===", ChatFormatting.GOLD);
        switch (step) {
            case 1 -> {
                plain(s, "This shows your YouTube viewers, subscribers and live chat next to Twitch (YouTube = red, Twitch = purple).");
                plain(s, "You need a free Google API key. It is read-only and costs nothing. About 5 minutes, once.");
                plain(s, "Your progress:");
                plain(s, "   " + mark(!YtCfg.apiKey.isEmpty()) + "API key");
                plain(s, "   " + mark(!YtCfg.channel.isEmpty()) + "Channel");
            }
            case 2 -> {
                plain(s, "Create a Google Cloud project (any name, for example PayFX):");
                link(s, "Create project", "https://console.cloud.google.com/projectcreate");
            }
            case 3 -> {
                plain(s, "Switch on the YouTube Data API v3 for that project: open the page and click ENABLE.");
                link(s, "YouTube Data API v3", "https://console.cloud.google.com/apis/library/youtube.googleapis.com");
            }
            case 4 -> {
                plain(s, "Create the key: Create credentials -> API key. Do NOT add a website restriction.");
                plain(s, "(Optional: restrict it to \"YouTube Data API v3\" only.)");
                link(s, "Credentials", "https://console.cloud.google.com/apis/credentials");
            }
            case 5 -> {
                plain(s, "Copy the key and type:");
                cmd(s, "/youtube apikey PASTE_THE_KEY");
                line(s, "The key is like a password: never show it on stream or to anyone. The mod never displays it.", ChatFormatting.RED);
                plain(s, "   " + mark(!YtCfg.apiKey.isEmpty()) + (YtCfg.apiKey.isEmpty() ? "no key yet" : "key saved (hidden)"));
            }
            case 6 -> {
                plain(s, "Tell the mod your channel (the @handle shown on your channel page):");
                cmd(s, "/youtube channel @yourname");
                plain(s, "That is all. You never enter a video id: when you go live, the mod finds the stream by itself.");
                plain(s, "   " + mark(!YtCfg.channel.isEmpty()) + (YtCfg.channel.isEmpty() ? "no channel yet" : "channel: " + YtCfg.channel));
            }
            default -> {
                plain(s, "Check it:");
                cmd(s, "/youtube status");
                plain(s, "Press J for the menu (red YouTube section). Chat is read every 15 s.");
                plain(s, "Free daily quota is 10,000 units. Below 30% left the mod slows down on its own (15 s -> 20 s -> 25 s ...).");
                line(s, "Subscriber counts from YouTube are rounded (e.g. 1.23K) and can be hidden by the channel.", ChatFormatting.GRAY);
                line(s, "Done! Have fun.", ChatFormatting.GREEN);
            }
        }
        line(s, "Next: /youtube tutorial " + (step < STEPS ? step + 1 : 1) + (step > 1 ? "   |   back: /youtube tutorial " + (step - 1) : ""), ChatFormatting.YELLOW);
        return 1;
    }

    static void register(CommandDispatcher<FabricClientCommandSource> d) {
        d.register(ClientCommandManager.literal("youtube")
                .then(ClientCommandManager.literal("tutorial")
                        .then(ClientCommandManager.argument("step", IntegerArgumentType.integer(1, STEPS))
                                .executes(ctx -> tutorial(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "step"))))
                        .executes(ctx -> tutorial(ctx.getSource(), 1)))
                .then(ClientCommandManager.literal("apikey")
                        .then(ClientCommandManager.argument("key", StringArgumentType.word()).executes(ctx -> {
                            YtCfg.apiKey = StringArgumentType.getString(ctx, "key").trim();
                            YtCfg.save();
                            YtApi.restart();
                            ctx.getSource().sendFeedback(Component.literal("API key saved (it is never shown on screen)."));
                            return 1;
                        })))
                .then(ClientCommandManager.literal("channel")
                        .then(ClientCommandManager.argument("name", StringArgumentType.greedyString()).executes(ctx -> {
                            YtCfg.channel = StringArgumentType.getString(ctx, "name").trim();
                            YtCfg.save();
                            YtApi.restart();
                            ctx.getSource().sendFeedback(Component.literal("YouTube channel: " + YtCfg.channel));
                            return 1;
                        })))
                .then(ClientCommandManager.literal("video")
                        .then(ClientCommandManager.argument("id", StringArgumentType.word()).executes(ctx -> {
                            String v = StringArgumentType.getString(ctx, "id").trim();
                            YtCfg.videoId = v.equalsIgnoreCase("off") ? "" : v;
                            YtCfg.save();
                            YtApi.restart();
                            ctx.getSource().sendFeedback(Component.literal(YtCfg.videoId.isEmpty()
                                    ? "Automatic live detection (no video id)." : "Fixed stream video id: " + YtCfg.videoId));
                            return 1;
                        })))
                .then(ClientCommandManager.literal("test").executes(ctx -> {
                    TwFx.ytSub(12345);
                    TwFx.ytMember("TestMember");
                    return 1;
                }))
                .then(ClientCommandManager.literal("status").executes(ctx -> {
                    ctx.getSource().sendFeedback(Component.literal("YouTube: " + YtApi.status));
                    ctx.getSource().sendFeedback(Component.literal("Quota left today (estimate): " + YtApi.quotaLeftPct() + "%, chat every "
                            + (int) (YtCfg.chatPoll + YtApi.slowExtraSec()) + " s"));
                    return 1;
                }))
                .then(ClientCommandManager.literal("on").executes(ctx -> {
                    YtCfg.enabled = true;
                    YtCfg.save();
                    YtApi.restart();
                    ctx.getSource().sendFeedback(Component.literal("YouTube ON."));
                    return 1;
                }))
                .then(ClientCommandManager.literal("off").executes(ctx -> {
                    YtCfg.enabled = false;
                    YtCfg.save();
                    YtApi.restart();
                    ctx.getSource().sendFeedback(Component.literal("YouTube OFF (hidden, not connected). /youtube on to show it again."));
                    return 1;
                }))
                .then(ClientCommandManager.literal("reconnect").executes(ctx -> {
                    YtApi.restart();
                    ctx.getSource().sendFeedback(Component.literal("Reconnecting YouTube ..."));
                    return 1;
                }))
                .executes(ctx -> {
                    Minecraft m = Minecraft.getInstance();
                    m.execute(() -> m.setScreen(new TwMenuScreen()));
                    return 1;
                }));
    }
}

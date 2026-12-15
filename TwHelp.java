package de.payfx;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

import java.net.URI;

/** /twitch tutorial (step by step) and /twitch help (one section at a time). */
final class TwHelp {
    private TwHelp() {}

    private static final int STEPS = 9;
    private static final String[] SECTIONS = {"setup", "commands", "overlay", "alerts", "bot", "problems"};

    // ------------------------------------------------------------------ small helpers

    private static void line(FabricClientCommandSource s, String text, ChatFormatting color) {
        s.sendFeedback(Component.literal(text).withStyle(color));
    }

    private static void plain(FabricClientCommandSource s, String text) {
        line(s, text, ChatFormatting.WHITE);
    }

    private static void title(FabricClientCommandSource s, String text) {
        line(s, "", ChatFormatting.WHITE);
        line(s, "=== " + text + " ===", ChatFormatting.GOLD);
    }

    private static void cmd(FabricClientCommandSource s, String text) {
        line(s, "   " + text, ChatFormatting.AQUA);
    }

    private static void link(FabricClientCommandSource s, String label, String url) {
        MutableComponent c = Component.literal("   >> " + label + " (click to open)")
                .withStyle(Style.EMPTY.withColor(ChatFormatting.GREEN).withUnderlined(true)
                        .withClickEvent(new ClickEvent.OpenUrl(URI.create(url))));
        s.sendFeedback(c);
    }

    private static void nav(FabricClientCommandSource s, int step) {
        String next = step < STEPS ? "/twitch tutorial " + (step + 1) : "/twitch help";
        line(s, "Next: type  " + next + (step > 1 ? "   |   back: /twitch tutorial " + (step - 1) : ""), ChatFormatting.YELLOW);
    }

    private static String mark(boolean ok) {
        return ok ? "[done] " : "[todo] ";
    }

    // ------------------------------------------------------------------ tutorial

    static int tutorial(FabricClientCommandSource s, int step) {
        if (step < 1 || step > STEPS) {
            line(s, "The tutorial has steps 1 to " + STEPS + ". Start with /twitch tutorial 1", ChatFormatting.RED);
            return 0;
        }
        title(s, "TWITCH TUTORIAL  -  step " + step + " of " + STEPS);
        switch (step) {
            case 1 -> {
                plain(s, "This shows your Twitch viewers, followers and chat inside Minecraft.");
                plain(s, "You do this once. It takes about 5 minutes.");
                line(s, "What you need: a Twitch account and a browser.", ChatFormatting.GRAY);
                plain(s, "Your progress so far:");
                plain(s, "   " + mark(!TwCfg.channel.isEmpty()) + "Channel name (chat works with just this)");
                plain(s, "   " + mark(!TwCfg.clientId.isEmpty()) + "Client ID");
                plain(s, "   " + mark(!TwCfg.token.isEmpty()) + "Token (needed for viewers, followers, chatters)");
            }
            case 2 -> {
                plain(s, "Tell the mod whose channel to show. Use your Twitch name:");
                cmd(s, "/twitchhud channel YOURNAME");
                plain(s, "The chat now appears right away. Viewers and followers need the next steps.");
                plain(s, "   " + mark(!TwCfg.channel.isEmpty()) + (TwCfg.channel.isEmpty() ? "no channel set yet" : "channel: " + TwCfg.channel));
            }
            case 3 -> {
                plain(s, "Create a free Twitch app. It only gives you an ID, it costs nothing.");
                link(s, "Twitch developer console", "https://dev.twitch.tv/console");
                plain(s, "1. Log in, click \"Register Your Application\".");
                plain(s, "2. Name: anything unique, for example PayFX-YOURNAME");
                plain(s, "3. OAuth Redirect URL: exactly the text below (http, NOT https!)");
                cmd(s, "http://localhost");
                plain(s, "4. Category: Other.  Client Type: Public (or Confidential).");
                plain(s, "5. Click Create, then \"Manage\" on your new app.");
            }
            case 4 -> {
                plain(s, "On the page of your app you see a \"Client ID\". Copy it and type:");
                cmd(s, "/twitchhud clientid PASTE_THE_ID_HERE");
                line(s, "Do not use the Client Secret, only the Client ID.", ChatFormatting.GRAY);
                plain(s, "   " + mark(!TwCfg.clientId.isEmpty()) + (TwCfg.clientId.isEmpty() ? "no Client ID yet" : "Client ID saved"));
            }
            case 5 -> {
                if (TwCfg.clientId.isEmpty()) {
                    line(s, "Do step 4 first: the link below needs your Client ID.", ChatFormatting.RED);
                    break;
                }
                plain(s, "Now you allow the app to read your followers and chatters.");
                link(s, "Allow access on Twitch", "https://id.twitch.tv/oauth2/authorize?response_type=token&client_id="
                        + TwCfg.clientId + "&redirect_uri=http://localhost&scope=moderator:read:followers+moderator:read:chatters+user:write:chat");
                plain(s, "Click \"Authorize\". Then your browser shows an error page like");
                plain(s, "\"localhost refused to connect\". That is normal!");
                plain(s, "Look at the address bar. Copy only the part after access_token=");
                plain(s, "up to the next & sign. That is your token.");
            }
            case 6 -> {
                plain(s, "Type this with the token you copied:");
                cmd(s, "/twitchhud token PASTE_THE_TOKEN_HERE");
                line(s, "The token is like a password: never show it to anyone or on stream.", ChatFormatting.RED);
                plain(s, "   " + mark(!TwCfg.token.isEmpty()) + (TwCfg.token.isEmpty() ? "no token yet" : "token saved (hidden)"));
            }
            case 7 -> {
                plain(s, "Check that everything works:");
                cmd(s, "/twitchhud status");
                plain(s, "Chat and API should say connected / OK. Then press J to open the Twitch menu.");
                plain(s, "If something says error or 401, see /twitch help problems");
            }
            case 8 -> {
                plain(s, "Make it yours:");
                cmd(s, "/twitchhud layout     (move stats and chat on screen)");
                cmd(s, "press J                (switch things on and off)");
                cmd(s, "/twitchhud followgoal 1000   (follower goal bar)");
                plain(s, "All commands and settings: /twitch help");
            }
            default -> {
                plain(s, "Optional: a chat bot that writes into YOUR Twitch chat.");
                plain(s, "It thanks new followers, subs and raids, and answers !viewers !followers !uptime and your own commands.");
                plain(s, "It writes as your own account and needs the permission user:write:chat.");
                plain(s, "If you made your token with the link of step 5 from this version, you already have it. Otherwise repeat steps 5 and 6.");
                cmd(s, "/twitch bot on");
                cmd(s, "/twitch bot say Hello chat!   (test)");
                plain(s, "Everything about the bot: /twitch help bot");
                line(s, "Done! Have fun.", ChatFormatting.GREEN);
            }
        }
        nav(s, step);
        return 1;
    }

    // ------------------------------------------------------------------ help

    static int help(FabricClientCommandSource s, String section) {
        switch (section) {
            case "setup" -> {
                title(s, "HELP: setup");
                plain(s, "First time: follow /twitch tutorial (8 short steps).");
                plain(s, "Chat only needs a channel. Viewers, followers and chatters also need a Client ID and a token.");
                cmd(s, "/twitchhud channel NAME");
                cmd(s, "/twitchhud clientid ID");
                cmd(s, "/twitchhud token TOKEN");
                cmd(s, "/twitchhud reconnect   (connect again)");
            }
            case "commands" -> {
                title(s, "HELP: commands");
                cmd(s, "/twitch tutorial [step]   step by step setup");
                cmd(s, "/twitch help [section]    this help");
                cmd(s, "/twitch bot                chat bot (see /twitch help bot)");
                cmd(s, "/twitch test follow|raid   play the follower / raid effect");
                cmd(s, "/twitchhud                 open the Twitch menu (also key J)");
                cmd(s, "/twitchhud layout          move stats and chat");
                cmd(s, "/twitchhud status          is chat / API connected?");
                cmd(s, "/twitchhud keyword a b     highlight words in chat (off = none)");
                cmd(s, "/twitchhud followgoal N    follower goal (off = none)");
                cmd(s, "/twitchhud reconnect       connect again");
            }
            case "overlay" -> {
                title(s, "HELP: overlay");
                plain(s, "Stats block: live status, viewers, followers, chatters, uptime, peak, follow goal, latest followers.");
                plain(s, "Chat block: badges, highlights, optional fade, bots and !commands can be hidden.");
                plain(s, "Open the menu with J to switch every part on or off, or use /twitchhud layout to move them.");
                plain(s, "Your own texts can show the numbers too: {viewers} {followers} {chatters} {uptime} {peak}");
            }
            case "alerts" -> {
                title(s, "HELP: alerts");
                plain(s, "New follower: banner + sound (needs Client ID and token).");
                plain(s, "Subs, gifted subs, raids and bits: banner from the chat connection.");
                plain(s, "Highlight sound: when your name or a keyword is written in chat.");
                plain(s, "All of these can be switched off in the Twitch menu (J).");
            }
            case "bot" -> {
                title(s, "HELP: chat bot");
                plain(s, "The bot writes into your Twitch chat as your own account. It is OFF until you switch it on.");
                plain(s, "It needs the permission user:write:chat: use the link of tutorial step 5 and redo step 6.");
                cmd(s, "/twitch bot on | off          switch on / off");
                cmd(s, "/twitch bot say TEXT          write a message now");
                cmd(s, "/twitch bot toggle follow|sub|raid|builtin");
                cmd(s, "/twitch bot text follow|sub|raid|timer TEXT   (use {user} {channel} {viewers} {followers} {uptime})");
                cmd(s, "/twitch bot timer 15|off      timed message, only while live");
                cmd(s, "/twitch bot add NAME TEXT     own command, viewers type !NAME");
                cmd(s, "/twitch bot remove NAME  |  /twitch bot list");
                plain(s, "Built-in: !viewers !followers !uptime. Limits: 1 message per 2 s, max 15 per 30 s, never starts with ! or /.");
            }
            case "problems" -> {
                title(s, "HELP: problems");
                plain(s, "No chat: is the channel right? /twitchhud channel NAME, then /twitchhud reconnect");
                plain(s, "Viewers or followers show ?: Client ID or token missing or old. Redo tutorial steps 5 and 6.");
                plain(s, "401 / unauthorized: the token expired. Get a new one with tutorial step 5.");
                plain(s, "invalid client: the Client ID has a typo. Redo step 4.");
                plain(s, "redirect_mismatch: the app must have the redirect URL http://localhost (not https). Fix it in the console.");
                plain(s, "Always look at: /twitchhud status");
            }
            default -> {
                title(s, "TWITCH HELP");
                plain(s, "Pick a section:");
                cmd(s, "/twitch help setup       connect your account");
                cmd(s, "/twitch help commands    all commands");
                cmd(s, "/twitch help overlay     what is on the screen");
                cmd(s, "/twitch help alerts      follower and event alerts");
                cmd(s, "/twitch help bot         chat bot");
                cmd(s, "/twitch help problems    something does not work");
                plain(s, "New here? Start with /twitch tutorial");
                plain(s, "YouTube (viewers, subscribers, chat): /youtube tutorial");
            }
        }
        return 1;
    }

    // ------------------------------------------------------------------ registration

    private static int setStream(FabricClientCommandSource s, boolean on) {
        TwCfg.streamMode = on;
        TwCfg.save();
        s.sendFeedback(Component.literal(on ? "STREAM MODE ON: YouTube and Kick are hidden, only Twitch shows."
                : "Stream mode OFF: YouTube and Kick are visible again."));
        return 1;
    }

    static void register(CommandDispatcher<FabricClientCommandSource> d) {
        d.register(ClientCommandManager.literal("streammode")
                .then(ClientCommandManager.literal("on").executes(ctx -> setStream(ctx.getSource(), true)))
                .then(ClientCommandManager.literal("off").executes(ctx -> setStream(ctx.getSource(), false)))
                .executes(ctx -> setStream(ctx.getSource(), !TwCfg.streamMode)));
        LiteralArgumentBuilder<FabricClientCommandSource> help = ClientCommandManager.literal("help")
                .executes(ctx -> help(ctx.getSource(), ""));
        for (String sec : SECTIONS) {
            help.then(ClientCommandManager.literal(sec).executes(ctx -> help(ctx.getSource(), sec)));
        }
        d.register(ClientCommandManager.literal("twitch")
                .then(ClientCommandManager.literal("tutorial")
                        .then(ClientCommandManager.argument("step", IntegerArgumentType.integer(1, STEPS))
                                .executes(ctx -> tutorial(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "step"))))
                        .executes(ctx -> tutorial(ctx.getSource(), 1)))
                .then(help)
                .then(ClientCommandManager.literal("on").executes(ctx -> {
                    TwCfg.enabled = true;
                    TwCfg.save();
                    TwChat.restart();
                    TwApi.restart();
                    ctx.getSource().sendFeedback(Component.literal("Twitch ON."));
                    return 1;
                }))
                .then(ClientCommandManager.literal("off").executes(ctx -> {
                    TwCfg.enabled = false;
                    TwCfg.save();
                    TwChat.restart();
                    TwApi.restart();
                    ctx.getSource().sendFeedback(Component.literal("Twitch OFF (hidden, not connected). /twitch on to show it again."));
                    return 1;
                }))
                .then(TwBot.node())
                .then(ClientCommandManager.literal("test")
                        .then(ClientCommandManager.literal("follow").executes(ctx -> {
                            TwFx.follow("TestFollower");
                            return 1;
                        }))
                        .then(ClientCommandManager.literal("goal").executes(ctx -> {
                            TwFx.goal("GOAL REACHED!", "5K followers!", 5000);
                            return 1;
                        }))
                        .then(ClientCommandManager.literal("sub").executes(ctx -> {
                            TwFx.sub("NEW SUB!", "TestSubscriber");
                            return 1;
                        }))
                        .then(ClientCommandManager.literal("raid").executes(ctx -> {
                            TwFx.raid("TestStreamer", 250);
                            return 1;
                        })))
                .executes(ctx -> help(ctx.getSource(), "")));
    }
}

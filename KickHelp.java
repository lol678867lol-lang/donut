package de.payfx;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** /kick channel, on, off, status, test, reconnect, client (optional official API). */
final class KickHelp {
    private KickHelp() {}

    private static void say(FabricClientCommandSource s, String t) {
        s.sendFeedback(Component.literal(t));
    }

    static void register(CommandDispatcher<FabricClientCommandSource> d) {
        d.register(ClientCommandManager.literal("kick")
                .then(ClientCommandManager.literal("channel")
                        .then(ClientCommandManager.argument("name", StringArgumentType.greedyString()).executes(ctx -> {
                            KickCfg.channel = StringArgumentType.getString(ctx, "name").trim();
                            KickCfg.enabled = true;
                            KickCfg.save();
                            KickApi.restart();
                            say(ctx.getSource(), "Kick channel: " + KickCfg.channel + "  (Kick is now ON)");
                            return 1;
                        })))
                .then(ClientCommandManager.literal("client")
                        .then(ClientCommandManager.argument("id", StringArgumentType.word())
                                .then(ClientCommandManager.argument("secret", StringArgumentType.word()).executes(ctx -> {
                                    KickCfg.clientId = StringArgumentType.getString(ctx, "id").trim();
                                    KickCfg.clientSecret = StringArgumentType.getString(ctx, "secret").trim();
                                    KickCfg.save();
                                    KickApi.restart();
                                    say(ctx.getSource(), "Kick client id/secret saved (the secret is never shown on screen).");
                                    return 1;
                                }))))
                .then(ClientCommandManager.literal("test").executes(ctx -> {
                    TwFx.kickFollow(1234);
                    KickApi.test();
                    return 1;
                }))
                .then(ClientCommandManager.literal("status").executes(ctx -> {
                    say(ctx.getSource(), "Kick: " + KickApi.status);
                    say(ctx.getSource(), "Kick chat: " + KickApi.chatStatus);
                    return 1;
                }))
                .then(ClientCommandManager.literal("on").executes(ctx -> {
                    KickCfg.enabled = true;
                    KickCfg.save();
                    KickApi.restart();
                    say(ctx.getSource(), "Kick ON.");
                    return 1;
                }))
                .then(ClientCommandManager.literal("off").executes(ctx -> {
                    KickCfg.enabled = false;
                    KickCfg.save();
                    KickApi.restart();
                    say(ctx.getSource(), "Kick OFF (hidden, not connected).");
                    return 1;
                }))
                .then(ClientCommandManager.literal("reconnect").executes(ctx -> {
                    KickApi.restart();
                    say(ctx.getSource(), "Reconnecting Kick ...");
                    return 1;
                }))
                .then(ClientCommandManager.literal("help").executes(ctx -> {
                    say(ctx.getSource(), "/kick channel <name>  - your channel or any channel you want to watch (turns Kick on)");
                    say(ctx.getSource(), "/kick on | off | status | test | reconnect");
                    say(ctx.getSource(), "Optional, if Kick blocks the normal way: /kick client <clientId> <clientSecret>  (from dev.kick.com)");
                    return 1;
                }))
                .executes(ctx -> {
                    Minecraft m = Minecraft.getInstance();
                    m.execute(() -> m.setScreen(new TwMenuScreen()));
                    return 1;
                }));
    }
}

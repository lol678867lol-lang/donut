package de.payfx;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Crash guard: a bug in one of our screens or overlays must never crash the game. */
final class Safe {
    private Safe() {}

    private static long lastLog;

    static void log(Throwable t) {
        long now = System.currentTimeMillis();
        if (now - lastLog < 5000) return;
        lastLog = now;
        System.err.println("[PayFX] error (ignored): " + t);
        t.printStackTrace();
    }

    /** Runs overlay / tick code; on an error it is logged and the game goes on. */
    static void run(Runnable r) {
        try {
            r.run();
        } catch (RuntimeException e) {
            log(e);
        }
    }

    /** A screen failed while drawing: close it and tell the player. */
    static void screenFailed(RuntimeException e) {
        log(e);
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(null);
        if (mc.player != null) {
            mc.player.displayClientMessage(Component.literal("[PayFX] A screen had an error and was closed: " + e), false);
        }
    }
}

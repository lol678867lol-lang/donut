package de.payfx;

import net.minecraft.client.Minecraft;

/** Positions of the built-in screen elements (as a fraction of the screen). x < 0 = default position. */
final class HudPos {
    private HudPos() {}

    static final int PROFIT = 0, LIST = 1, AUCTION = 2, GOAL = 3;
    static final String[] NAMES = {"Profit + tax lines", "Pay list", "Auction overlay", "Daily goal bar"};

    static boolean custom(int id) {
        return Cfg.posX[id] >= 0;
    }

    static int x(int id, int def) {
        return custom(id) ? (int) (Cfg.posX[id] * Minecraft.getInstance().getWindow().getGuiScaledWidth()) : def;
    }

    static int y(int id, int def) {
        return custom(id) ? (int) (Cfg.posY[id] * Minecraft.getInstance().getWindow().getGuiScaledHeight()) : def;
    }
}

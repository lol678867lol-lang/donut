package de.payfx;

import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;

import java.util.Locale;

/** Rank for big payers: whoever pays you enough (in one payment or in total) becomes a MOD. */
final class Mods {
    private Mods() {}

    static boolean isMod(String name) {
        return name != null && Cfg.mods.contains(name.toLowerCase(Locale.ROOT));
    }

    /** Called for every payment you receive, after it was added to the statistics. */
    static void check(Minecraft mc, String who, double amount) {
        if (Cfg.modAt <= 0 || who == null || isMod(who)) return;
        double value = amount;
        if (Cfg.modTotal) {
            double sum = 0;
            for (History.Entry e : History.LIST) {
                if (e.income() && e.name().equalsIgnoreCase(who)) sum += e.amount();
            }
            // when payments are not counted in the statistics, this payment is not in the list yet
            value = Cfg.countPay ? Math.max(sum, amount) : sum + amount;
        }
        if (value < Cfg.modAt) return;
        Cfg.mods.add(who.toLowerCase(Locale.ROOT));
        Cfg.save();
        announce(mc, who);
    }

    static void announce(Minecraft mc, String who) {
        if (!Cfg.modAnnounce) return;
        TwFx.milestone("NEW " + Cfg.modTitle + "!", who + " is now a " + Cfg.modTitle + "!");
        if (Cfg.sounds) mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.0F));
    }
}

package de.payfx;

import net.minecraft.client.Minecraft;

/** Stealth switch (key next to Enter, the "ae" key on a German keyboard): while on, the mod does nothing and shows nothing. */
final class Stealth {
    private Stealth() {}

    static volatile boolean on;

    static void toggle(Minecraft mc) {
        on = !on;
        if (on) {
            TwFx.clear();
            MoneyFx.clear();
            TwApi.NEW_FOLLOWS.clear();
            TwChat.EVENTS.clear();
            YtApi.NEW_SUBS.clear();
            YtApi.NEW_MEMBERS.clear();
            KickApi.NEW_FOLLOWS.clear();
            KickApi.NEW_SUBS.clear();
        } else {
            PayFx.say(mc, "Visible again.");
        }
    }
}

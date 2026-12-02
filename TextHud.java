package de.payfx;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** Your own texts on the screen: you choose what they say (with live placeholders) and where they are. */
final class TextHud {
    private TextHud() {}

    static final class T {
        String text;
        double fx, fy;   // position as a fraction of the screen (0..1), so it works at every resolution
        int color;

        T(String text, double fx, double fy, int color) {
            this.text = text;
            this.fx = fx;
            this.fy = fy;
            this.color = color;
        }
    }

    static final int[] PALETTE = {0xFFFFFFFF, 0xFFFFD166, 0xFF66FF99, 0xFFFF6A6A, 0xFF4DEEEA, 0xFFB06CFF, 0xFFFFAA44};
    static final List<T> LIST = new ArrayList<>();
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("payfx-texts.txt");
    }

    static void load() {
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            for (String line : Files.readAllLines(f)) {
                String[] p = line.split(";", 4);
                if (p.length < 4) continue;
                LIST.add(new T(p[3], Double.parseDouble(p[0]), Double.parseDouble(p[1]), Integer.parseInt(p[2])));
            }
        } catch (Exception ignored) {
        }
    }

    static void save() {
        try {
            StringBuilder sb = new StringBuilder();
            for (T t : LIST) {
                sb.append(t.fx).append(';').append(t.fy).append(';').append(t.color).append(';')
                        .append(t.text.replace('\n', ' ').replace('\r', ' ')).append('\n');
            }
            Files.writeString(file(), sb.toString());
        } catch (Exception ignored) {
        }
    }

    /** Replaces the placeholders with live values. */
    static String resolve(String t) {
        if (!t.contains("{")) return t;
        long s = History.sessionStart;
        return t.replace("{profit}", PayFx.fmtSigned(History.net(s)))
                .replace("{today}", PayFx.fmtSigned(History.net(History.startOfToday())))
                .replace("{all}", PayFx.fmtSigned(History.net(0)))
                .replace("{tax}", PayFx.fmt(History.tax(s)))
                .replace("{income}", PayFx.fmt(History.sum(true, s)))
                .replace("{expenses}", PayFx.fmt(History.sum(false, s)))
                .replace("{goal}", Cfg.goal > 0 ? PayFx.fmt(Cfg.goal) : "off")
                .replace("{time}", Auction.timeLeftText())
                .replace("{leader}", Auction.leaderName())
                .replace("{item}", Auction.itemName())
                .replace("{clock}", LocalTime.now().format(CLOCK));
    }

    static void render(GuiGraphics g, Minecraft mc) {
        if (LIST.isEmpty() || mc.screen instanceof TextEditorScreen) return;
        int W = mc.getWindow().getGuiScaledWidth(), H = mc.getWindow().getGuiScaledHeight();
        for (T t : LIST) {
            g.drawString(mc.font, resolve(t.text), (int) (t.fx * W), (int) (t.fy * H), t.color);
        }
    }
}

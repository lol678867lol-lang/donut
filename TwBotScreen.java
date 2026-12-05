package de.payfx;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Bot messages: type what the bot writes (timed message, thank-you texts) and your own !commands. */
public class TwBotScreen extends Screen {
    private record Hit(int x, int y, int w, int h, Runnable r) {}

    private final List<Hit> hits = new ArrayList<>();
    private final List<EditBox> boxes = new ArrayList<>();
    private EditBox timerBox, followBox, subBox, raidBox, cName, cReply;
    private int x0, w;
    private String note = "";

    public TwBotScreen() {
        super(Component.literal("Bot messages"));
    }

    @Override
    public boolean isPauseScreen() { return false; }

    private EditBox box(int y, String value, java.util.function.Consumer<String> set) {
        EditBox b = new EditBox(font, x0, y, w, 14, Component.literal("text"));
        b.setMaxLength(400);
        b.setValue(value);
        b.setResponder(v -> {
            set.accept(v);
            TwBot.save();
        });
        addWidget(b);
        boxes.add(b);
        return b;
    }

    @Override
    protected void init() {
        boxes.clear();
        w = Math.min(width - 20, 360);
        x0 = (width - w) / 2;
        int y = 44;
        timerBox = box(y, TwBot.timerText, v -> TwBot.timerText = v);
        y += 36;
        followBox = box(y, TwBot.followText, v -> TwBot.followText = v);
        y += 36;
        subBox = box(y, TwBot.subText, v -> TwBot.subText = v);
        y += 36;
        raidBox = box(y, TwBot.raidText, v -> TwBot.raidText = v);
        // add-command row (y of the list is computed in render, boxes sit at a fixed place below the 4 messages)
        int cy = 44 + 4 * 36 + 18;
        cName = new EditBox(font, x0, cy, 80, 14, Component.literal("name"));
        cName.setMaxLength(20);
        addWidget(cName);
        cReply = new EditBox(font, x0 + 86, cy, w - 86 - 50, 14, Component.literal("reply"));
        cReply.setMaxLength(300);
        addWidget(cReply);
        boxes.add(cName);
        boxes.add(cReply);
    }

    private void button(GuiGraphics g, int mx, int my, int x, int y, int bw, int bh, String label, int color, Runnable r) {
        boolean hov = mx >= x && mx < x + bw && my >= y && my < y + bh;
        g.fill(x, y, x + bw, y + bh, 0xFF000000 | (color & 0xFFFFFF));
        g.fill(x + 1, y + 1, x + bw - 1, y + bh - 1, hov ? 0xFF262638 : 0xFF181826);
        Ui.text(g, font, label, x + (bw - Ui.w(font, label)) / 2, y + (bh - 8) / 2, hov ? 0xFFFFFFFF : color);
        hits.add(new Hit(x, y, bw, bh, r));
    }

    private void addCommand() {
        String n = cName.getValue().trim().toLowerCase().replace("!", "").replaceAll("[^a-z0-9_]", "");
        String r = cReply.getValue().trim();
        if (n.isEmpty() || r.isEmpty()) {
            note = "Type a command name and what the bot should answer.";
            return;
        }
        TwBot.COMMANDS.put(n, r);
        TwBot.save();
        cName.setValue("");
        cReply.setValue("");
        note = "Command !" + n + " saved.";
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        try {
            renderInner(g, mx, my, delta);
        } catch (RuntimeException e) {
            Safe.screenFailed(e);
        }
    }

    private void renderInner(GuiGraphics g, int mx, int my, float delta) {
        hits.clear();
        g.fillGradient(0, 0, width, height, 0xB0050510, 0xE0140A28);
        String title = "B O T   M E S S A G E S";
        Ui.text(g, font, title, (width - Ui.w(font, title)) / 2, 10, TwitchHud.PURPLE);
        String sub = TwBot.enabled ? "Bot is ON" : "Bot is OFF  (switch it on in the Twitch menu)";
        Ui.text(g, font, sub, (width - Ui.w(font, sub)) / 2, 24, TwBot.enabled ? 0xFF5CFF7A : 0xFFFF6A6A);

        String[] labels = {
                "Timed message  (every " + (TwBot.timerMin > 0 ? TwBot.timerMin + " min, only while live" : "- off, set the time in the Twitch menu") + ")",
                "When someone follows", "When someone subscribes or gifts", "When someone raids"};
        for (int i = 0; i < 4; i++) Ui.text(g, font, labels[i], x0, 34 + i * 36, 0xFFD2B0FF);
        for (EditBox b : boxes) if (b != cName && b != cReply) b.render(g, mx, my, delta);

        int y = 44 + 4 * 36;
        Ui.text(g, font, "You can write: {user} {channel} {viewers} {followers} {uptime}", x0, y - 12, 0xFF7A7A90);
        Ui.text(g, font, "Own commands  (name without !, then the answer)", x0, y + 2, 0xFFD2B0FF);
        cName.render(g, mx, my, delta);
        cReply.render(g, mx, my, delta);
        button(g, mx, my, x0 + w - 44, y + 16, 44, 14, "Add", 0xFF5CFF7A, this::addCommand);

        int ly = y + 38;
        int shown = 0;
        for (Map.Entry<String, String> e : TwBot.COMMANDS.entrySet()) {
            if (ly + 12 > height - 24) {
                Ui.text(g, font, "... more (use /twitch bot list)", x0, ly, 0xFF7A7A90);
                break;
            }
            String t = "!" + e.getKey() + "  ->  " + e.getValue();
            while (Ui.w(font, t) > w - 50 && t.length() > 8) t = t.substring(0, t.length() - 1);
            Ui.text(g, font, t, x0, ly, 0xFFE8E8F4);
            final String key = e.getKey();
            button(g, mx, my, x0 + w - 44, ly - 3, 44, 13, "Delete", 0xFFFF6A6A, () -> {
                TwBot.COMMANDS.remove(key);
                TwBot.save();
            });
            ly += 14;
            shown++;
        }
        if (shown == 0) Ui.text(g, font, "No own commands yet.", x0, ly, 0xFF7A7A90);

        if (!note.isEmpty()) Ui.text(g, font, note, x0, height - 24, 0xFFFFD166);
        button(g, mx, my, width - 64, height - 22, 56, 16, "Back", 0xFFFFD166, this::onClose);
        Ui.text(g, font, "Your texts are saved while you type.   ESC: back", 8, height - 12, 0xFF7A7A90);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        for (Hit h : new ArrayList<>(hits)) {
            if (mx >= h.x() && mx < h.x() + h.w() && my >= h.y() && my < h.y() + h.h()) {
                h.r().run();
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        for (EditBox b : boxes) {
            if (b.isFocused()) return super.keyPressed(event);
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        TwBot.save();
        Minecraft.getInstance().setScreen(new TwMenuScreen());
    }
}

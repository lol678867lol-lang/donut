package de.payfx;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.DoubleSupplier;

/** Type any number (5k, 2.5m, 1b or plain digits). 0 or "off" switches the setting off. */
public class NumberScreen extends Screen {
    private final Screen parent;
    private final String what;
    private final DoubleSupplier get;
    private final DoubleConsumer set;
    private final DoubleFunction<String> fmt;
    private EditBox box;
    private String error = "";
    private int by;

    NumberScreen(Screen parent, String what, DoubleSupplier get, DoubleConsumer set, DoubleFunction<String> fmt) {
        super(Component.literal(what));
        this.parent = parent;
        this.what = what;
        this.get = get;
        this.set = set;
        this.fmt = fmt;
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    protected void init() {
        box = new EditBox(font, width / 2 - 90, height / 2 - 4, 180, 16, Component.literal("Value"));
        box.setMaxLength(24);
        addWidget(box);
        setFocused(box);
        box.setFocused(true);
    }

    private void save() {
        String raw = box.getValue().trim().toLowerCase(java.util.Locale.ROOT);
        double v;
        if (raw.equals("off") || raw.equals("0")) {
            v = 0;
        } else {
            v = PayFx.parseAmount(raw);
            if (v < 0) {
                error = "Could not read that. Examples: 5000, 5k, 2.5m, 1b, off";
                return;
            }
        }
        set.accept(v);
        Cfg.save();
        TwCfg.save();
        TwBot.save();
        YtCfg.save();
        Minecraft.getInstance().setScreen(parent);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        try {
            g.fillGradient(0, 0, width, height, 0xE0050510, 0xF0140A28);
            Ui.text(g, font, what, (width - Ui.w(font, what)) / 2, height / 2 - 52, 0xFFD2B0FF);
            String cur = "Now: " + fmt.apply(get.getAsDouble());
            Ui.text(g, font, cur, (width - Ui.w(font, cur)) / 2, height / 2 - 36, 0xFFFFFFFF);
            String hint = "Type the new value and press Enter   (5000, 5k, 2.5m, 1b  -  0 or off = off)";
            Ui.text(g, font, hint, (width - Ui.w(font, hint)) / 2, height / 2 - 20, 0xFF9A9AB0);
            box.render(g, mx, my, delta);
            if (!error.isEmpty()) Ui.text(g, font, error, (width - Ui.w(font, error)) / 2, height / 2 + 18, 0xFFFF6A6A);
            by = height / 2 + 34;
            String[] n = {"Save", "Cancel"};
            for (int i = 0; i < 2; i++) {
                int x = width / 2 - 78 + i * 84;
                boolean hov = mx >= x && mx < x + 72 && my >= by && my < by + 18;
                int base = i == 0 ? 0xFF1E4A2E : 0xFF3A1414;
                g.fill(x, by, x + 72, by + 18, hov ? base + 0x00181818 : base);
                Ui.text(g, font, n[i], x + (72 - Ui.w(font, n[i])) / 2, by + 5, 0xFFFFFFFF);
            }
        } catch (RuntimeException e) {
            Safe.screenFailed(e);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        if (my >= by && my < by + 18) {
            if (mx >= width / 2 - 78 && mx < width / 2 - 6) {
                save();
                return true;
            }
            if (mx >= width / 2 + 6 && mx < width / 2 + 78) {
                Minecraft.getInstance().setScreen(parent);
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
            save();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }
}

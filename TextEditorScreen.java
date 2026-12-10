package de.payfx;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * Text editor: click a text to pick it up, move the mouse, click again to drop it.
 * Arrow keys nudge the selected text by one pixel. The box at the bottom changes what it says.
 */
public class TextEditorScreen extends Screen {
    private EditBox box;
    private TextHud.T sel;
    private boolean grabbed;
    private int grabDx, grabDy;
    private int btnY;

    public TextEditorScreen() {
        super(Component.literal("PayFX Text Editor"));
    }

    @Override
    public boolean isPauseScreen() { return false; }

    /** Lowest allowed position: above the bottom bar, so a text can always be clicked again. */
    private double maxFy() { return Math.max(0.1, (height - 95) / (double) height); }

    @Override
    protected void init() {
        for (TextHud.T t : TextHud.LIST) t.fy = Math.min(t.fy, maxFy());
        int w = Math.min(360, width - 20);
        box = new EditBox(font, (width - w) / 2, height - 56, w, 14, Component.literal("Text"));
        box.setMaxLength(120);
        box.setResponder(v -> {
            if (sel != null) {
                sel.text = v;
                TextHud.save();
            }
        });
        addWidget(box);
        if (sel != null) box.setValue(sel.text);
    }

    private void select(TextHud.T t) {
        sel = t;
        box.setValue(t == null ? "" : t.text);
    }

    private int px(TextHud.T t) { return (int) (t.fx * width); }
    private int py(TextHud.T t) { return (int) (t.fy * height); }

    private boolean over(TextHud.T t, double mx, double my) {
        int x = px(t), y = py(t);
        int w = (int) (Math.max(20, Ui.hw(font, TextHud.resolve(t.text))) * t.size);
        return mx >= x - 2 && mx < x + w + 2 && my >= y - 2 && my < y + (int) (11 * t.size);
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
        g.fill(0, 0, width, height, 0x70000010);
        // faint grid so positions are easy to judge
        for (int i = 1; i < 10; i++) {
            g.fill(width * i / 10, 0, width * i / 10 + 1, height, 0x14FFFFFF);
            g.fill(0, height * i / 10, width, height * i / 10 + 1, 0x14FFFFFF);
        }
        if (grabbed && sel != null) {
            sel.fx = Math.max(0, Math.min(0.98, (mx - grabDx) / (double) width));
            sel.fy = Math.max(0, Math.min(maxFy(), (my - grabDy) / (double) height));
        }
        for (TextHud.T t : TextHud.LIST) {
            String s = TextHud.resolve(t.text);
            int x = px(t), y = py(t);
            if (t == sel) {
                int w = (int) (Ui.hw(font, s) * t.size);
                g.fill(x - 3, y - 3, x + w + 3, y + (int) (12 * t.size), grabbed ? 0x80FFD166 : 0x60B06CFF);
            } else if (over(t, mx, my)) {
                g.fill(x - 2, y - 2, x + (int) (Ui.hw(font, s) * t.size) + 2, y + (int) (11 * t.size), 0x30FFFFFF);
            }
            TextHud.drawSized(g, font, s, x, y, t.color, t.effect, t.size);
        }
        if (TextHud.LIST.isEmpty()) {
            String e = "No texts yet - click \"+ Add text\" below.";
            Ui.text(g, font, e, (width - Ui.w(font, e)) / 2, height / 2 - 20, 0xFF9A9AB0);
        }

        // bottom bar
        g.fill(0, height - 80, width, height, 0xF00A0A14);
        g.fill(0, height - 80, width, height - 79, 0xFFB06CFF);
        String help = grabbed ? "Move the mouse, then click to drop the text here"
                : "Click a text to pick it up   |   arrow keys nudge   |   placeholders: {profit} {today} {all} {tax} {income} {expenses} {goal} {time} {leader} {item} {clock}";
        String shown = help;
        while (Ui.w(font, shown) > width - 10 && shown.length() > 10) shown = shown.substring(0, shown.length() - 1);
        Ui.text(g, font, shown, 6, height - 76, grabbed ? 0xFFFFD166 : 0xFF9A9AB0);
        Ui.text(g, font, sel == null ? "Type your text here, then click \"+ Add text\"  (or click a text to edit it):" : "What the text says:   (effect: " + TextHud.EFFECTS[sel.effect] + ", size: " + sel.size + "x)", box.getX(), height - 68, 0xFFB8B8C8);
        box.render(g, mx, my, delta);

        btnY = height - 34;
        int[] bx = btnXs();
        for (int i = 0; i < NAMES.length; i++) {
            int x = bx[i], bw = BW[i];
            boolean hov = mx >= x && mx < x + bw && my >= btnY && my < btnY + 18;
            int base = i == 1 ? 0xFF3A1414 : (i == 7 ? 0xFF1E4A2E : (i == 3 || i == 5 ? 0xFF3A2A6A : 0xFF2A1A4A));
            g.fill(x, btnY, x + bw, btnY + 18, hov ? base + 0x00181818 : base);
            if (i == 2 && sel != null) g.fill(x + 4, btnY + 14, x + bw - 4, btnY + 16, sel.color);
            Ui.text(g, font, NAMES[i], x + (bw - Ui.w(font, NAMES[i])) / 2, btnY + 5, 0xFFFFFFFF);
        }
    }

    private static final String[] NAMES = {"+ Add text", "Delete", "Color", "...", "Effect", "...", "Size", "Done"};
    private static final int[] BW = {72, 72, 72, 18, 72, 18, 72, 72};
    private static final int[] GAP = {8, 8, 2, 8, 2, 8, 8, 0};

    private int[] btnXs() {
        int total = 0;
        for (int i = 0; i < BW.length; i++) total += BW[i] + GAP[i];
        int x = (width - total) / 2;
        int[] out = new int[BW.length];
        for (int i = 0; i < BW.length; i++) {
            out[i] = x;
            x += BW[i] + GAP[i];
        }
        return out;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        if (event.button() != 0) return super.mouseClicked(event, doubleClick);
        if (grabbed) {
            grabbed = false;
            TextHud.save();
            return true;
        }
        if (my >= btnY && my < btnY + 18) {
            int[] bx = btnXs();
            int i = -1;
            for (int k = 0; k < BW.length; k++) if (mx >= bx[k] && mx < bx[k] + BW[k]) i = k;
            if (i >= 0) {
                switch (i) {
                    case 0 -> {
                        // text typed into the box before pressing the button becomes the new text
                        String typed = sel == null ? box.getValue().trim() : "";
                        TextHud.T t = new TextHud.T(typed.isEmpty() ? "New text" : typed, 0.4, 0.12 + 0.04 * (TextHud.LIST.size() % 8), TextHud.PALETTE[1]);
                        TextHud.LIST.add(t);
                        select(t);
                        // ready to type: the box is focused and the placeholder text is fully selected
                        setFocused(box);
                        box.setFocused(true);
                        if (typed.isEmpty()) box.setHighlightPos(0);
                        TextHud.save();
                    }
                    case 1 -> {
                        if (sel != null) {
                            TextHud.LIST.remove(sel);
                            select(null);
                            TextHud.save();
                        }
                    }
                    case 2 -> {
                        if (sel != null) {
                            int k = 0;
                            for (int c = 0; c < TextHud.PALETTE.length; c++) if (TextHud.PALETTE[c] == sel.color) k = c;
                            sel.color = TextHud.PALETTE[(k + 1) % TextHud.PALETTE.length];
                            TextHud.save();
                        }
                    }
                    case 3 -> {
                        if (sel != null) net.minecraft.client.Minecraft.getInstance().setScreen(new PickerScreen(this, sel, true));
                    }
                    case 4 -> {
                        if (sel != null) {
                            sel.effect = (sel.effect + 1) % TextHud.EFFECTS.length;
                            TextHud.save();
                        }
                    }
                    case 5 -> {
                        if (sel != null) net.minecraft.client.Minecraft.getInstance().setScreen(new PickerScreen(this, sel, false));
                    }
                    case 6 -> {
                        if (sel != null) {
                            double[] sizes = {1, 1.5, 2, 3, 4, 6, 8};
                            int k = 0;
                            for (int c = 0; c < sizes.length; c++) if (Math.abs(sizes[c] - sel.size) < 0.01) k = c;
                            sel.size = sizes[(k + 1) % sizes.length];
                            TextHud.save();
                        }
                    }
                    default -> onClose();
                }
                return true;
            }
        }
        if (my < height - 80) {
            box.setFocused(false);
            for (int i = TextHud.LIST.size() - 1; i >= 0; i--) {
                TextHud.T t = TextHud.LIST.get(i);
                if (over(t, mx, my)) {
                    select(t);
                    grabbed = true;
                    grabDx = (int) mx - px(t);
                    grabDy = (int) my - py(t);
                    return true;
                }
            }
            select(null);
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (!box.isFocused() && sel != null && (event.key() == GLFW.GLFW_KEY_DELETE || event.key() == GLFW.GLFW_KEY_BACKSPACE)) {
            TextHud.LIST.remove(sel);
            select(null);
            TextHud.save();
            return true;
        }
        if (!box.isFocused() && sel != null) {
            double dx = 0, dy = 0;
            switch (event.key()) {
                case GLFW.GLFW_KEY_LEFT -> dx = -1;
                case GLFW.GLFW_KEY_RIGHT -> dx = 1;
                case GLFW.GLFW_KEY_UP -> dy = -1;
                case GLFW.GLFW_KEY_DOWN -> dy = 1;
                default -> {
                }
            }
            if (dx != 0 || dy != 0) {
                sel.fx = Math.max(0, Math.min(0.98, sel.fx + dx / width));
                sel.fy = Math.max(0, Math.min(maxFy(), sel.fy + dy / height));
                TextHud.save();
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        TextHud.save();
        super.onClose();
    }
}

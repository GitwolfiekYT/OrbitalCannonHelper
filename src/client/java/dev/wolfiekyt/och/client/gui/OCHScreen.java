package dev.wolfiekyt.och.client.gui;

import dev.wolfiekyt.och.client.OCHClient;
import dev.wolfiekyt.och.client.config.OCHConfig;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

public final class OCHScreen extends Screen {
    private int panelX;
    private int panelY;
    private boolean draggingSlider;
    private boolean listeningForKey;
    private ButtonWidget keyButton;
    private final Screen parent;

    public OCHScreen() {
        this(null);
    }

    public OCHScreen(Screen parent) {
        super(Text.literal("Orbital Dog Cannon"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        panelX = (width - 340) / 2;
        panelY = Math.max(12, (height - 232) / 2);

        keyButton = addDrawableChild(ButtonWidget.builder(activationKeyLabel(), button -> {
            listeningForKey = true;
            button.setMessage(Text.literal("Нажми клавишу..."));
        }).dimensions(panelX + 170, panelY + 123, 152, 22).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("СОХРАНИТЬ И ЗАКРЫТЬ"), button -> {
            OCHConfig.save();
            close();
        }).dimensions(panelX + 18, panelY + 166, 304, 26).build());
    }

    private Text activationKeyLabel() {
        return Text.literal(listeningForKey ? "Нажми клавишу..." :
                OCHClient.activateKey.getBoundKeyLocalizedText().getString());
    }

    @Override
    protected void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        // Screen.render() invokes this exactly once before rendering child widgets.
        // Do not call renderBackground() from render() as well: that applies the
        // world blur twice and can crash on some Minecraft 1.21.x render paths.
        super.renderBackground(context, mouseX, mouseY, delta);

        int x = panelX;
        int y = panelY;
        context.fill(x, y, x + 340, y + 232, 0xF0181D2B);
        context.fill(x, y, x + 340, y + 3, 0xFF55D6BE);
        context.fill(x, y + 229, x + 340, y + 232, 0xFF55D6BE);

        context.drawText(textRenderer, "ORBITAL CANNON HELPER", x + 18, y + 16, 0xFF55D6BE, false);
        context.drawText(textRenderer, "Orbital Dog Cannon", x + 18, y + 42, 0xFFFFFFFF, false);
        context.drawText(textRenderer, "Количество волков", x + 18, y + 78, 0xFF9BAABD, false);
        context.drawText(textRenderer, Integer.toString(OCHConfig.dogCount), x + 300, y + 78, 0xFFFFFFFF, false);

        int sx = x + 20;
        int sy = y + 105;
        context.fill(sx, sy, sx + 300, sy + 4, 0xFF39465A);
        int knob = sx + Math.round((OCHConfig.dogCount - 1) / 99.0f * 300);
        context.fill(sx, sy, knob, sy + 4, 0xFF55D6BE);
        context.fill(knob - 5, sy - 5, knob + 5, sy + 9, 0xFFFFFFFF);

        context.drawText(textRenderer, "Клавиша запуска", x + 18, y + 130, 0xFF9BAABD, false);
        context.drawText(textRenderer, "Смотри на блок перед запуском.", x + 18, y + 207, 0xFF8797AA, false);
        context.drawText(textRenderer, "После настройки нажми кнопку сохранения.", x + 18, y + 218, 0xFF8797AA, false);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        // The superclass renders the background once, then this screen's widgets.
        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (click.button() == 0
                && click.x() >= panelX + 15 && click.x() <= panelX + 325
                && click.y() >= panelY + 96 && click.y() <= panelY + 116) {
            draggingSlider = true;
            updateSlider(click.x());
            return true;
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseDragged(Click click, double deltaX, double deltaY) {
        if (draggingSlider && click.button() == 0) {
            updateSlider(click.x());
            return true;
        }
        return super.mouseDragged(click, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(Click click) {
        draggingSlider = false;
        return super.mouseReleased(click);
    }

    private void updateSlider(double mouseX) {
        float progress = (float) Math.max(0, Math.min(1, (mouseX - (panelX + 20)) / 300.0));
        OCHConfig.dogCount = 1 + Math.round(progress * 99);
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (listeningForKey) {
            if (input.key() == GLFW.GLFW_KEY_ESCAPE) {
                listeningForKey = false;
                keyButton.setMessage(activationKeyLabel());
                return true;
            }
            if (input.key() != GLFW.GLFW_KEY_UNKNOWN) {
                OCHClient.updateActivationKey(input.key());
                listeningForKey = false;
                keyButton.setMessage(activationKeyLabel());
                return true;
            }
        }
        return super.keyPressed(input);
    }

    @Override
    public void close() {
        OCHConfig.save();
        if (parent != null) client.setScreen(parent);
        else super.close();
    }
}

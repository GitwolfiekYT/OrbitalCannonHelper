package dev.wolfiekyt.och.client.gui;

import dev.wolfiekyt.och.client.OCHClient;
import dev.wolfiekyt.och.client.config.OCHConfig;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

public final class OCHScreen extends Screen {
    private int panelX;
    private int panelY;
    private boolean draggingSlider;
    private boolean listeningForKey;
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
        panelY = (height - 210) / 2;
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context, mouseX, mouseY, delta);
        int x = panelX;
        int y = panelY;
        context.fill(x, y, x + 340, y + 210, 0xF0181D2B);
        context.fill(x, y, x + 340, y + 3, 0xFF55D6BE);
        context.drawText(textRenderer, "ORBITAL CANNON HELPER", x + 18, y + 16, 0xFF55D6BE, false);
        context.drawText(textRenderer, "Orbital Dog Cannon", x + 18, y + 42, 0xFFFFFFFF, false);
        context.drawText(textRenderer, "DOG COUNT", x + 18, y + 78, 0xFF9BAABD, false);
        context.drawText(textRenderer, Integer.toString(OCHConfig.dogCount), x + 300, y + 78, 0xFFFFFFFF, false);
        int sx = x + 20;
        int sy = y + 105;
        context.fill(sx, sy, sx + 300, sy + 4, 0xFF39465A);
        int knob = sx + Math.round((OCHConfig.dogCount - 1) / 99.0f * 300);
        context.fill(sx, sy, knob, sy + 4, 0xFF55D6BE);
        context.fill(knob - 5, sy - 5, knob + 5, sy + 9, 0xFFFFFFFF);
        context.drawText(textRenderer, "ACTIVATION KEY", x + 18, y + 130, 0xFF9BAABD, false);
        String keyName = listeningForKey ? "Press any key..." : OCHClient.activateKey.getBoundKeyLocalizedText().getString();
        context.fill(x + 170, y + 123, x + 322, y + 146, listeningForKey ? 0xFF315C63 : 0xFF29364A);
        context.drawCenteredTextWithShadow(textRenderer, keyName, x + 246, y + 130, 0xFFFFFFFF);
        context.fill(x + 18, y + 164, x + 322, y + 194, 0xFF1E9B83);
        context.drawCenteredTextWithShadow(textRenderer, "SAVE & CLOSE", x + 170, y + 174, 0xFFFFFFFF);
        context.drawText(textRenderer, "Aim at a block before pressing the activation key.", x + 18, y + 198, 0xFF8797AA, false);
        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        double mouseX = click.x();
        double mouseY = click.y();
        int button = click.button();
        if (button != 0) return super.mouseClicked(click, doubled);
        if (mouseX >= panelX + 15 && mouseX <= panelX + 325 && mouseY >= panelY + 96 && mouseY <= panelY + 115) {
            draggingSlider = true;
            updateSlider(click.x());
            return true;
        }
        if (mouseX >= panelX + 165 && mouseX <= panelX + 325 && mouseY >= panelY + 120 && mouseY <= panelY + 150) {
            listeningForKey = true;
            return true;
        }
        if (mouseX >= panelX + 18 && mouseX <= panelX + 322 && mouseY >= panelY + 164 && mouseY <= panelY + 194) {
            OCHConfig.save();
            close();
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
                return true;
            }
            if (input.key() != GLFW.GLFW_KEY_UNKNOWN) {
                OCHClient.updateActivationKey(input.key());
                listeningForKey = false;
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

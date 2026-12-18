package dev.silverwall.programmablerobot.client.screen;

import dev.silverwall.programmablerobot.client.StasisPodClient;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Textless horizontal warp transition used when the neural camera switches bodies. */
public final class StasisTransitionScreen extends Screen {
    private final boolean showPodMenu;
    private int age;

    public StasisTransitionScreen(boolean linking, boolean showPodMenu) {
        super(Component.empty());
        this.showPodMenu = showPodMenu;
    }

    @Override
    public void tick() {
        super.tick();
        if (++age >= 20) StasisPodClient.finishTransition(showPodMenu);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        float progress = Math.max(0.0F, Math.min(1.0F, age / 19.0F));
        int alpha = Math.max(0, Math.round((1.0F - progress) * 255.0F));
        graphics.fill(0, 0, width, height, alpha << 24);

        // Horizontal streaks expand from the center as the camera travels to the robot.
        int centerY = height / 2;
        for (int i = 0; i < 28; i++) {
            float band = (i - 13.5F) / 13.5F;
            float spread = 0.12F + Math.abs(band) * 0.88F;
            int y = centerY + Math.round(band * height * (0.08F + progress * 0.44F));
            int streakWidth = Math.max(1, Math.round(width * progress * spread));
            int streakHeight = 1 + (i % 3);
            int x = (width - streakWidth) / 2;
            int streakAlpha = Math.max(0, Math.min(190,
                    Math.round((1.0F - progress) * (80.0F + (i % 4) * 26.0F))));
            int color = (streakAlpha << 24) | ((i % 3 == 0) ? 0x00D8FBFF : 0x00FFFFFF);
            graphics.fill(x, y, x + streakWidth, y + streakHeight, color);
        }

        int edgeWidth = Math.max(0, Math.round(width * (1.0F - progress) * 0.14F));
        if (edgeWidth > 0) {
            graphics.fill(0, 0, edgeWidth, height, 0xAA02060B);
            graphics.fill(width - edgeWidth, 0, width, height, 0xAA02060B);
        }
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (event.isEscape()) return true;
        return super.keyPressed(event);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}

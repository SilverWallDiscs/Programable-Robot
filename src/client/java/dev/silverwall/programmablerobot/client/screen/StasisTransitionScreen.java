package dev.silverwall.programmablerobot.client.screen;

import dev.silverwall.programmablerobot.client.StasisPodClient;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** White-flash neural transition with the camera handoff hidden at the FOV peak. */
public final class StasisTransitionScreen extends Screen {
    private static final int DURATION_TICKS = 24;
    private final boolean showPodMenu;
    private int age;

    public StasisTransitionScreen(boolean linking, boolean showPodMenu) {
        super(Component.empty());
        this.showPodMenu = showPodMenu;
    }

    @Override
    public void tick() {
        super.tick();
        age = Math.min(DURATION_TICKS, age + 1);
        float progress = age / (float) DURATION_TICKS;
        StasisPodClient.advanceTransition(progress);
        if (age >= DURATION_TICKS) {
            StasisPodClient.finishTransition(showPodMenu);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        float progress = StasisPodClient.getTransitionProgress(0.0F);
        float envelope = progress <= 0.5F
                ? smoothstep(progress * 2.0F)
                : smoothstep((1.0F - progress) * 2.0F);
        int alpha = Math.max(0, Math.min(255, Math.round(envelope * 255.0F)));
        if (alpha > 0) {
            graphics.fill(0, 0, width, height, (alpha << 24) | 0x00FFFFFF);
        }
    }

    private static float smoothstep(float value) {
        float t = Math.max(0.0F, Math.min(1.0F, value));
        return t * t * (3.0F - 2.0F * t);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (event.isEscape()) return true;
        return super.keyPressed(event);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}

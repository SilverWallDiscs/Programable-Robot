package dev.silverwall.programmablerobot.client.screen;

import dev.silverwall.programmablerobot.client.StasisPodClient;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Full-screen black fade used while the neural camera switches bodies. */
public final class StasisTransitionScreen extends Screen {
    private final boolean linking;
    private final boolean showPodMenu;
    private int age;

    public StasisTransitionScreen(boolean linking, boolean showPodMenu) {
        super(Component.literal(linking ? "LINK START" : "LINK TERMINATED"));
        this.linking = linking;
        this.showPodMenu = showPodMenu;
    }

    @Override
    public void tick() {
        super.tick();
        if (++age >= 20) StasisPodClient.finishTransition(showPodMenu);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        int alpha = Math.max(0, 255 - age * 14);
        graphics.fill(0, 0, width, height, alpha << 24);
        String title = linking ? "LINK START" : "SYSTEM DISCONNECTED";
        int color = linking ? 0xFF7DECF0 : 0xFFD2E2E8;
        graphics.text(font, title, (width - font.width(title)) / 2, height / 2 - 5, color, false);
        String subtitle = linking ? "NEURAL SYNCHRONIZATION" : "RETURNING TO STASIS POD";
        graphics.text(font, subtitle, (width - font.width(subtitle)) / 2,
                height / 2 + 12, 0xFF8799A7, false);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        // The transition owns the camera swap; ESC must not dismiss it halfway.
        if (event.isEscape()) return true;
        return super.keyPressed(event);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}

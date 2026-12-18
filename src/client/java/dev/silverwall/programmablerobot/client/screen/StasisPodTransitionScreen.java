package dev.silverwall.programmablerobot.client.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

public final class StasisPodTransitionScreen extends Screen {
    private final boolean linking;
    private int age;

    public StasisPodTransitionScreen(boolean linking) {
        super(Component.literal("Neural Link"));
        this.linking = linking;
    }

    @Override
    public void tick() {
        super.tick();
        age++;
        if (age >= 28) Minecraft.getInstance().setScreen(null);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        float fadeIn = Mth.clamp(age / 8.0F, 0.0F, 1.0F);
        float fadeOut = age <= 20 ? 1.0F : Mth.clamp((28.0F - age) / 8.0F, 0.0F, 1.0F);
        int alpha = (int) (255.0F * Math.min(fadeIn, fadeOut));
        graphics.fill(0, 0, width, height, (alpha << 24));

        if (age >= 8 && age <= 22) {
            String message = linking ? "LINK START" : "SYSTEM SHUTDOWN";
            String subtitle = linking ? "ESTABLISHING NEURAL CONNECTION" : "RESTORING OPERATOR";
            int textWidth = font.width(message);
            graphics.text(font, message, (width - textWidth) / 2, height / 2 - 4,
                    0xFFE4FBFF, false);
            graphics.text(font, subtitle, (width - font.width(subtitle)) / 2,
                    height / 2 + 13, 0xFF82BFCB, false);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

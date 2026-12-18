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
        float fade = Math.min(1.0F, age / 10.0F);
        int alpha = (int) (Math.max(0.0F, Math.min(1.0F, fade)) * 255.0F);
        graphics.fill(0, 0, width, height, (alpha << 24));
        if (age > 5 && age < 25) {
            String message = linking ? "LINK START" : "SYSTEM SHUTDOWN";
            int textWidth = font.width(message);
            graphics.text(font, message, (width - textWidth) / 2, height / 2 - 4,
                    0xFFE4FBFF, false);
            String subtitle = linking ? "ESTABLISHING NEURAL CONNECTION" : "RESTORING OPERATOR";
            graphics.text(font, subtitle, (width - font.width(subtitle)) / 2,
                    height / 2 + 13, 0xFF82BFCB, false);
        }
        if (age < 8) {
            int black = (int) ((1.0F - Mth.clamp(age / 8.0F, 0.0F, 1.0F)) * 255.0F);
            graphics.fill(0, 0, width, height, (black << 24));
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

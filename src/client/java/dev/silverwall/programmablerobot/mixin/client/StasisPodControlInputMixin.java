package dev.silverwall.programmablerobot.mixin.client;

import dev.silverwall.programmablerobot.client.StasisPodClient;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keeps vanilla local actions from affecting the pilot body and gives the robot E priority. */
@Mixin(Minecraft.class)
public abstract class StasisPodControlInputMixin {
    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void programmableRobot$cancelLocalAttack(CallbackInfoReturnable<Boolean> cir) {
        if (StasisPodClient.isRemoteControl()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void programmableRobot$cancelLocalMining(boolean leftClick, CallbackInfo ci) {
        if (StasisPodClient.isRemoteControl()) ci.cancel();
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void programmableRobot$cancelLocalUse(CallbackInfo ci) {
        if (StasisPodClient.isRemoteControl()) ci.cancel();
    }

    @Inject(method = "handleKeybinds", at = @At("HEAD"))
    private void programmableRobot$prioritizeRemoteInventory(CallbackInfo ci) {
        Minecraft client = (Minecraft) (Object) this;
        if (!StasisPodClient.isRemoteControl() || client.options == null) return;

        // E remains bound to the ordinary inventory key. Consume that same click
        // here, before Minecraft can open the player's inventory.
        StasisPodClient.consumeRemoteInventoryPriority(client);

        while (client.options.keyDrop.consumeClick()) { }
        while (client.options.keySwapOffhand.consumeClick()) { }
        while (client.options.keyPickItem.consumeClick()) { }
        for (KeyMapping key : client.options.keyHotbarSlots) {
            while (key.consumeClick()) { }
        }
    }
}

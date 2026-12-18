package dev.silverwall.programmablerobot.mixin.client;

import dev.silverwall.programmablerobot.client.StasisPodClient;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keeps vanilla click/key actions from affecting the pilot's body inside the pod. */
@Mixin(Minecraft.class)
public abstract class StasisPodControlInputMixin {
    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void programmableRobot$cancelLocalAttack(CallbackInfoReturnable<Boolean> cir) {
        if (StasisPodClient.isRemoteControl()) {
            // StasisPodClient forwards the held mouse button to the server-controlled robot.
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
    private void programmableRobot$swallowLocalInventoryActions(CallbackInfo ci) {
        Minecraft client = (Minecraft) (Object) this;
        if (!StasisPodClient.isRemoteControl() || client.options == null) return;

        while (client.options.keyDrop.consumeClick()) { }
        while (client.options.keySwapOffhand.consumeClick()) { }
        while (client.options.keyPickItem.consumeClick()) { }
        for (KeyMapping key : client.options.keyHotbarSlots) {
            while (key.consumeClick()) { }
        }
    }
}

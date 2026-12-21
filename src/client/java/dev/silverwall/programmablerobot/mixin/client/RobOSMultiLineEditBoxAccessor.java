package dev.silverwall.programmablerobot.mixin.client;

import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.MultilineTextField;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(MultiLineEditBox.class)
public interface RobOSMultiLineEditBoxAccessor {
    @Accessor("textField")
    MultilineTextField programmableRobot$getTextField();
}

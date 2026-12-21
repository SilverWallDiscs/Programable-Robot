package dev.silverwall.programmablerobot.mixin.client;

import net.minecraft.client.gui.components.MultilineTextField;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(MultilineTextField.class)
public interface RobOSMultilineTextFieldAccessor {
    @Accessor("cursor")
    void programmableRobot$setCursor(int cursor);

    @Accessor("selectCursor")
    int programmableRobot$getSelectCursor();

    @Accessor("selectCursor")
    void programmableRobot$setSelectCursor(int cursor);

    @Accessor("selecting")
    void programmableRobot$setSelecting(boolean selecting);
}

package dev.silverwall.programmablerobot.registry;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;

public final class ModSounds {
    public static final SoundEvent COMPLETED_TASK = register("completed_task");
    public static final SoundEvent ENTER_COMPUTER = register("enter_computer");
    public static final SoundEvent CHARGING = register("charging");
    public static final SoundEvent TASK_ERROR = register("task_error");
    public static final SoundEvent VOICE_1 = register("voice_1");
    public static final SoundEvent VOICE_2 = register("voice_2");
    public static final SoundEvent VOICE_3 = register("voice_3");
    public static final SoundEvent ROBOT_HURT_1 = register("robot_hurt_1");
    public static final SoundEvent ROBOT_HURT_2 = register("robot_hurt_2");
    public static final SoundEvent ROBOT_HURT_3 = register("robot_hurt_3");
    public static final SoundEvent WINDING_THE_RAM = register("winding_the_ram");

    private static SoundEvent register(String path) {
        var id = ProgrammableRobot.id(path);
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }

    public static void register() {}
    private ModSounds() {}
}

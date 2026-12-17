package dev.silverwall.programmablerobot.registry;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;

/**
 * Registers the sound event IDs during mod initialization.
 *
 * Keep registration in the explicit register() call rather than relying on
 * static-field initialization. Minecraft commands and server sound packets
 * need the SoundEvent registry entries to exist before entities are created.
 */
public final class ModSounds {
    public static SoundEvent COMPLETED_TASK;
    public static SoundEvent ENTER_COMPUTER;
    public static SoundEvent CHARGING;
    public static SoundEvent TASK_ERROR;
    public static SoundEvent VOICE_1;
    public static SoundEvent VOICE_2;
    public static SoundEvent VOICE_3;
    public static SoundEvent ROBOT_HURT_1;
    public static SoundEvent ROBOT_HURT_2;
    public static SoundEvent ROBOT_HURT_3;
    public static SoundEvent WINDING_THE_RAM;

    private static boolean registered;

    private static SoundEvent registerSound(String path) {
        var id = ProgrammableRobot.id(path);
        return Registry.register(
                BuiltInRegistries.SOUND_EVENT,
                id,
                SoundEvent.createVariableRangeEvent(id)
        );
    }

    public static synchronized void register() {
        if (registered) return;

        COMPLETED_TASK = registerSound("completed_task");
        ENTER_COMPUTER = registerSound("enter_computer");
        CHARGING = registerSound("charging");
        TASK_ERROR = registerSound("task_error");
        VOICE_1 = registerSound("voice_1");
        VOICE_2 = registerSound("voice_2");
        VOICE_3 = registerSound("voice_3");
        ROBOT_HURT_1 = registerSound("robot_hurt_1");
        ROBOT_HURT_2 = registerSound("robot_hurt_2");
        ROBOT_HURT_3 = registerSound("robot_hurt_3");
        WINDING_THE_RAM = registerSound("winding_the_ram");

        registered = true;
        ProgrammableRobot.LOGGER.info("Registered 11 Programmable Robot sound events.");
    }

    private ModSounds() {}
}

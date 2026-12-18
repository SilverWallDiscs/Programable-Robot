package dev.silverwall.programmablerobot.registry;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import dev.silverwall.programmablerobot.item.RobotItem;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.JukeboxSong;

public final class ModItems {
    public static final Item COMPUTER = Registry.register(
            BuiltInRegistries.ITEM,
            ProgrammableRobot.id("computer"),
            new BlockItem(
                    ModBlocks.COMPUTER,
                    new Item.Properties().setId(ResourceKey.create(Registries.ITEM, ProgrammableRobot.id("computer")))
            )
    );

    public static final RobotItem ROBOT = Registry.register(
            BuiltInRegistries.ITEM,
            ProgrammableRobot.id("robot"),
            new RobotItem(new Item.Properties()
                    .stacksTo(1)
                    .setId(ResourceKey.create(Registries.ITEM, ProgrammableRobot.id("robot"))))
    );

    public static final Item CHARGING_STATION = Registry.register(
            BuiltInRegistries.ITEM,
            ProgrammableRobot.id("charging_station"),
            new BlockItem(ModBlocks.CHARGING_STATION,
                    new Item.Properties().setId(ResourceKey.create(Registries.ITEM, ProgrammableRobot.id("charging_station"))))
    );

    public static final Item STASIS_POD = Registry.register(
            BuiltInRegistries.ITEM,
            ProgrammableRobot.id("stasis_pod"),
            new BlockItem(ModBlocks.STASIS_POD,
                    new Item.Properties().setId(ResourceKey.create(Registries.ITEM,
                            ProgrammableRobot.id("stasis_pod"))))
    );

    public static final ResourceKey<JukeboxSong> WINDING_THE_RAM_KEY =
            ResourceKey.create(Registries.JUKEBOX_SONG, ProgrammableRobot.id("winding_the_ram"));
    public static final Item WINDING_THE_RAM_DISC = Registry.register(
            BuiltInRegistries.ITEM,
            ProgrammableRobot.id("music_disc_winding_the_ram"),
            new Item(new Item.Properties()
                    .stacksTo(1)
                    .jukeboxPlayable(WINDING_THE_RAM_KEY)
                    .setId(ResourceKey.create(Registries.ITEM, ProgrammableRobot.id("music_disc_winding_the_ram"))))
    );

    private ModItems() {}

    public static void register() {
        // Force static initialization.
    }
}

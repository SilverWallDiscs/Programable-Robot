package dev.silverwall.programmablerobot.registry;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import dev.silverwall.programmablerobot.item.RobotItem;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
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

    // Upgrade modules are unstackable: each socket stores exactly one module.
    public static final Item UPGRADE_ANTENNA = registerUpgrade("upgrade_antenna");
    public static final Item UPGRADE_JETPACK = registerUpgrade("upgrade_jetpack");
    public static final Item UPGRADE_EXTENDED_BATTERY = registerUpgrade("upgrade_extended_battery");
    public static final Item UPGRADE_SOLAR_PANEL = registerUpgrade("upgrade_solar_panel");
    public static final Item UPGRADE_TURBO_SERVOS = registerUpgrade("upgrade_turbo_servos");
    public static final Item UPGRADE_SCANNER = registerUpgrade("upgrade_scanner");
    public static final Item UPGRADE_NETWORK_MODULE = registerUpgrade("upgrade_network_module");
    public static final Item UPGRADE_ARMOR_PLATING = registerUpgrade("upgrade_armor_plating");
    public static final Item UPGRADE_MAGNET = registerUpgrade("upgrade_magnet");
    public static final Item UPGRADE_SECURITY_LOCK = registerUpgrade("upgrade_security_lock");
    public static final Item UPGRADE_THERMAL_VISOR = registerUpgrade("upgrade_thermal_visor");
    public static final Item UPGRADE_FARMING_MODULE = registerUpgrade("upgrade_farming_module");
    public static final Item UPGRADE_CHUNK_ANCHOR = registerUpgrade("upgrade_chunk_anchor");
    public static final Item UPGRADE_LONG_ARM = registerUpgrade("upgrade_long_arm");
    public static final Item UPGRADE_HOME_BEACON = registerUpgrade("upgrade_home_beacon");

    private static Item registerUpgrade(String path) {
        Identifier id = ProgrammableRobot.id(path);
        Item item = new Item(new Item.Properties()
                .stacksTo(1)
                .setId(ResourceKey.create(Registries.ITEM, id)));
        return Registry.register(BuiltInRegistries.ITEM, id, item);
    }

    private ModItems() {}

    public static void register() {
        // Force static initialization.
    }
}

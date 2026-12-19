package dev.silverwall.programmablerobot.upgrade;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/** Stable upgrade identifiers and client-sync mask bits shared by entity and renderer. */
public enum RobotUpgrade {
    ANTENNA("antenna"),
    JETPACK("jetpack"),
    EXTENDED_BATTERY("extended_battery"),
    SOLAR_PANEL("solar_panel"),
    TURBO_SERVOS("turbo_servos"),
    SCANNER("scanner"),
    NETWORK_MODULE("network_module"),
    ARMOR_PLATING("armor_plating"),
    MAGNET("magnet"),
    SECURITY_LOCK("security_lock"),
    THERMAL_VISOR("thermal_visor"),
    FARMING_MODULE("farming_module"),
    CHUNK_ANCHOR("chunk_anchor"),
    LONG_ARM("long_arm"),
    HOME_BEACON("home_beacon");

    private final String id;
    RobotUpgrade(String id) { this.id = id; }
    public String id() { return id; }
    public int maskBit() { return 1 << ordinal(); }

    public boolean matches(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        Identifier itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return ProgrammableRobot.MOD_ID.equals(itemId.getNamespace())
                && ("upgrade_" + id).equals(itemId.getPath());
    }

    public static int maskOf(List<ItemStack> slots) {
        int mask = 0;
        if (slots == null || slots.isEmpty()) return mask;
        for (ItemStack stack : slots) {
            for (RobotUpgrade upgrade : values()) {
                if (upgrade.matches(stack)) { mask |= upgrade.maskBit(); break; }
            }
        }
        return mask;
    }

    public static boolean hasUpgrade(List<ItemStack> slots, RobotUpgrade target) {
        if (slots == null || target == null) return false;
        for (ItemStack stack : slots) if (target.matches(stack)) return true;
        return false;
    }

    public static boolean isUpgradeItem(ItemStack stack) {
        for (RobotUpgrade upgrade : values()) if (upgrade.matches(stack)) return true;
        return false;
    }
}

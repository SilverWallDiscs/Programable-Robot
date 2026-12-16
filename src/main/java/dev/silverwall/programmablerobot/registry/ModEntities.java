package dev.silverwall.programmablerobot.registry;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

public final class ModEntities {
    public static final Identifier ROBOT_ID = ProgrammableRobot.id("robot");
    public static final ResourceKey<EntityType<?>> ROBOT_KEY =
            ResourceKey.create(Registries.ENTITY_TYPE, ROBOT_ID);

    public static final EntityType<RobotEntity> ROBOT = Registry.register(
            BuiltInRegistries.ENTITY_TYPE,
            ROBOT_ID,
            EntityType.Builder.<RobotEntity>of(RobotEntity::new, MobCategory.MISC)
                    // The Blockbench model is 29 pixels tall (1.8125 blocks).
                    .sized(0.75F, 1.8125F)
                    .clientTrackingRange(10)
                    .updateInterval(3)
                    .build(ROBOT_KEY)
    );

    private ModEntities() {}

    public static void register() {
        FabricDefaultAttributeRegistry.register(ROBOT, RobotEntity.createAttributes());
    }
}

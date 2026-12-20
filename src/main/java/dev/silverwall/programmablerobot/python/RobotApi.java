package dev.silverwall.programmablerobot.python;

import com.google.gson.Gson;
import dev.silverwall.programmablerobot.ProgrammableRobot;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import dev.silverwall.programmablerobot.registry.ModBlocks;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.graalvm.polyglot.HostAccess;

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class RobotApi {
    private static final Gson GSON = new Gson();

    private final RobotEntity robot;
    private final net.minecraft.server.level.ServerLevel level;
    private final ThreadLocal<Integer> actionTimeoutSeconds = ThreadLocal.withInitial(() -> 300);

    public RobotApi(RobotEntity robot, net.minecraft.server.level.ServerLevel level) {
        this.robot = robot;
        this.level = level;
    }

    @HostAccess.Export
    public boolean move() {
        return move("forward");
    }

    @HostAccess.Export
    public boolean move(String directionName) {
        CompletableFuture<Boolean> action = onServer(() -> {
            Direction direction = parseDirection(directionName);
            if (direction == null || !direction.getAxis().isHorizontal()) {
                return CompletableFuture.completedFuture(false);
            }
            updateFacing(direction);
            return robot.beginWalk(direction);
        });
        return awaitAction(action);
    }

    @HostAccess.Export
    public boolean jetpack(boolean enabled) {
        return onServer(() -> robot.setJetpackEnabled(enabled));
    }

    @HostAccess.Export
    public boolean up() {
        return awaitAction(onServer(() -> robot.beginVerticalMove(1)));
    }

    @HostAccess.Export
    public boolean down() {
        return awaitAction(onServer(() -> robot.beginVerticalMove(-1)));
    }

    @HostAccess.Export
    public boolean walk_force() {
        return walk_force("forward");
    }

    @HostAccess.Export
    public boolean walk_force(String directionName) {
        CompletableFuture<Boolean> action = onServer(() -> {
            Direction direction = parseDirection(directionName);
            if (direction == null || !direction.getAxis().isHorizontal()) {
                return CompletableFuture.completedFuture(false);
            }
            updateFacing(direction);
            return robot.beginWalkForce(direction);
        });
        return awaitAction(action);
    }

    @HostAccess.Export
    public boolean look(String directionName) {
        return look(directionName, 0.0D);
    }

    /**
     * Sets horizontal facing and a vertical angle expressed in the API's
     * intuitive convention: -90 looks straight down, +90 straight up.
     */
    @HostAccess.Export
    public boolean look(String directionName, double verticalAngle) {
        return onServer(() -> {
            Direction direction = parseCardinal(directionName);
            if (direction == null || !direction.getAxis().isHorizontal()) return false;
            updateFacing(direction);
            double clampedAngle = Math.max(-90.0D, Math.min(90.0D, verticalAngle));
            robot.setXRot((float) -clampedAngle);
            return true;
        });
    }

    @HostAccess.Export
    public String looking() {
        return looking(5);
    }

    @HostAccess.Export
    public String looking(int distance) {
        return onServer(() -> {
            int safeDistance = Math.max(1, Math.min(
                    robot.hasUpgrade(dev.silverwall.programmablerobot.upgrade.RobotUpgrade.LONG_ARM) ? 64 : 32,
                    distance));
            LivingEntity target = traceLivingTarget(safeDistance);
            if (target != null) {
                return BuiltInRegistries.ENTITY_TYPE.getKey(target.getType()).toString();
            }
            BlockHitResult hit = traceLooking(safeDistance);
            Vec3 end = robotEyePosition().add(robot.getLookAngle().scale(safeDistance));
            return describe(hit != null ? hit.getBlockPos() : BlockPos.containing(end));
        });
    }

    @HostAccess.Export
    public boolean hit() {
        return onServer(() -> {
            LivingEntity target = traceLivingTarget(robot.hasUpgrade(dev.silverwall.programmablerobot.upgrade.RobotUpgrade.LONG_ARM) ? 10.0D : 5.0D);
            if (target == null) return false;

            FakePlayer fakePlayer = FakePlayer.get(level);
            fakePlayer.setPos(robot.getX(), robot.getY(), robot.getZ());
            fakePlayer.setYRot(robot.getYRot());
            fakePlayer.setXRot(robot.getXRot());
            fakePlayer.setItemInHand(InteractionHand.MAIN_HAND, robot.getRobotHand().copy());
            if (target instanceof RobotEntity targetRobot) targetRobot.markRobotAttackCredit();
            fakePlayer.attack(target);
            robot.setRobotHand(fakePlayer.getItemInHand(InteractionHand.MAIN_HAND).copy());
            return true;
        });
    }

    /** Direct server-thread attack used by the Stasis Pod controller. */
    public boolean remoteAttackEntity() {
        LivingEntity target = traceLivingTarget(robot.hasUpgrade(dev.silverwall.programmablerobot.upgrade.RobotUpgrade.LONG_ARM) ? 10.0D : 5.0D);
        if (target == null) return false;

        FakePlayer fakePlayer = FakePlayer.get(level);
        fakePlayer.setPos(robot.getX(), robot.getY(), robot.getZ());
        fakePlayer.setYRot(robot.getYRot());
        fakePlayer.setXRot(robot.getXRot());
        fakePlayer.setItemInHand(InteractionHand.MAIN_HAND, robot.getRobotHand().copy());
        if (target instanceof RobotEntity targetRobot) targetRobot.markRobotAttackCredit();
        fakePlayer.attack(target);
        robot.setRobotHand(fakePlayer.getItemInHand(InteractionHand.MAIN_HAND).copy());
        return true;
    }

    /** Starts real block mining without scheduling a nested server-thread task. */
    public boolean remoteStartMining() {
        if (robot.isMining()) return true;
        BlockHitResult sight = traceLooking(getMiningReach());
        if (sight == null) return false;

        BlockPos target = sight.getBlockPos();
        BlockState state = level.getBlockState(target);
        if (state.isAir() || state.getDestroySpeed(level, target) < 0.0F) return false;

        FakePlayer fakePlayer = FakePlayer.get(level);
        fakePlayer.setPos(robot.getX(), robot.getY(), robot.getZ());
        fakePlayer.setYRot(robot.getYRot());
        fakePlayer.setXRot(robot.getXRot());
        fakePlayer.setItemInHand(InteractionHand.MAIN_HAND, robot.getRobotHand().copy());

        float progressPerTick = state.getDestroyProgress(fakePlayer, level, target);
        if (progressPerTick <= 0.0F) return false;

        CompletableFuture<Boolean> mining = robot.beginMining(target, progressPerTick, () -> {
            boolean destroyed = level.destroyBlock(target, true, fakePlayer);
            if (destroyed) {
                fakePlayer.getItemInHand(InteractionHand.MAIN_HAND)
                        .mineBlock(level, state, target, fakePlayer);
            }
            robot.setRobotHand(fakePlayer.getItemInHand(InteractionHand.MAIN_HAND).copy());
            return destroyed;
        });
        return !mining.isDone();
    }

    /** Stops a held mouse mining action when the pilot releases the button. */
    public void remoteStopMining() {
        if (robot.isMining()) robot.cancelRobotAction();
    }

    /** Direct right-click interaction for remote control, including BlockItem placement. */
    public String remoteUse() {
        UseOutcome outcome = interactWithTarget(robot.getRobotHand().copy());
        robot.setRobotHand(outcome.remaining().copy());
        return outcome.message();
    }

    @HostAccess.Export
    public boolean break_block() {
        CompletableFuture<Boolean> action = onServer(() -> {
            BlockHitResult sight = traceLooking(getMiningReach());
            if (sight == null) return CompletableFuture.completedFuture(false);
            BlockPos target = sight.getBlockPos();
            BlockState state = level.getBlockState(target);
            if (state.isAir() || state.getDestroySpeed(level, target) < 0.0F) {
                return CompletableFuture.completedFuture(false);
            }

            FakePlayer fakePlayer = FakePlayer.get(level);
            fakePlayer.setPos(robot.getX(), robot.getY(), robot.getZ());
            fakePlayer.setYRot(robot.getYRot());
            fakePlayer.setXRot(robot.getXRot());
            fakePlayer.setItemInHand(InteractionHand.MAIN_HAND, robot.getRobotHand().copy());

            float progressPerTick = state.getDestroyProgress(fakePlayer, level, target);
            if (progressPerTick <= 0.0F) {
                return CompletableFuture.completedFuture(false);
            }

            return robot.beginMining(target, progressPerTick, () -> {
                boolean destroyed = level.destroyBlock(target, true, fakePlayer);
                if (destroyed) {
                    fakePlayer.getItemInHand(InteractionHand.MAIN_HAND)
                            .mineBlock(level, state, target, fakePlayer);
                }
                robot.setRobotHand(fakePlayer.getItemInHand(InteractionHand.MAIN_HAND).copy());
                return destroyed;
            });
        });
        return awaitAction(action);
    }

    /**
     * Interacts with the nearest entity or block using the robot's currently held item.
     * Empty-hand container interaction returns a compact contents summary.
     */
    @HostAccess.Export
    public String use() {
        return onServer(() -> {
            UseOutcome outcome = interactWithTarget(robot.getRobotHand().copy());
            robot.setRobotHand(outcome.remaining().copy());
            return outcome.message();
        });
    }

    /**
     * Uses a matching item from the robot's hand or inventory on the targeted
     * entity/block. The stack stays in its original slot after use.
     *
     * Examples: use("minecraft:bone_meal"), use("bone_meal").
     */
    @HostAccess.Export
    public String use(String itemName) {
        return onServer(() -> {
            if (itemName == null || itemName.isBlank()) return "Choose an item to use";

            ItemStack held = robot.getRobotHand();
            if (matches(held, itemName)) {
                UseOutcome outcome = interactWithTarget(held.copy());
                robot.setRobotHand(outcome.remaining().copy());
                return outcome.message();
            }

            int slot = findRobotItem(itemName);
            if (slot < 0) return "Item not found: " + itemName;

            ItemStack selected = robot.getRobotInventory().get(slot).copy();
            UseOutcome outcome = interactWithTarget(selected);
            robot.getRobotInventory().set(slot, outcome.remaining().copy());
            return outcome.message();
        });
    }

    private UseOutcome interactWithTarget(ItemStack offeredStack) {
        BlockHitResult blockHit = traceLooking(6.0D);
        EntityHitResult entityHit = traceEntityLooking(6.0D);

        Vec3 eye = robotEyePosition();
        double blockDistance = blockHit == null
                ? Double.POSITIVE_INFINITY
                : eye.distanceToSqr(blockHit.getLocation());
        double entityDistance = entityHit == null
                ? Double.POSITIVE_INFINITY
                : eye.distanceToSqr(entityHit.getLocation());

        FakePlayer fakePlayer = FakePlayer.get(level);
        fakePlayer.setPos(robot.getX(), robot.getY(), robot.getZ());
        fakePlayer.setYRot(robot.getYRot());
        fakePlayer.setXRot(robot.getXRot());
        fakePlayer.setItemInHand(InteractionHand.MAIN_HAND, offeredStack.copy());

        // Entity interaction wins only when the entity is actually in front
        // of the first solid block on the robot's sight ray.
        if (entityHit != null && entityDistance <= blockDistance) {
            InteractionResult result = fakePlayer.interactOn(
                    entityHit.getEntity(), InteractionHand.MAIN_HAND, entityHit.getLocation());
            ItemStack remaining = fakePlayer.getItemInHand(InteractionHand.MAIN_HAND).copy();
            return new UseOutcome(
                    result.consumesAction() ? "Entity interaction successful" : "No entity interaction",
                    remaining);
        }

        if (blockHit == null) {
            return new UseOutcome("No target in sight", fakePlayer.getItemInHand(InteractionHand.MAIN_HAND).copy());
        }

        BlockPos target = blockHit.getBlockPos();
        BlockEntity blockEntity = level.getBlockEntity(target);
        if (offeredStack.isEmpty() && blockEntity instanceof Container container) {
            List<String> contents = new ArrayList<>();
            for (int i = 0; i < container.getContainerSize(); i++) {
                ItemStack stack = container.getItem(i);
                if (!stack.isEmpty()) {
                    contents.add(stack.getCount() + "x " +
                            BuiltInRegistries.ITEM.getKey(stack.getItem()));
                }
            }
            String summary = contents.isEmpty() ? "Storage is empty" : String.join(", ", contents);
            return new UseOutcome(summary, fakePlayer.getItemInHand(InteractionHand.MAIN_HAND).copy());
        }

        // Item-specific block use must run first; bone meal implements its
        // behavior in Item.useOn rather than BlockState.useItemOn.
        ItemStack hand = fakePlayer.getItemInHand(InteractionHand.MAIN_HAND);
        InteractionResult itemResult = hand.isEmpty() ? InteractionResult.PASS
                : hand.useOn(new UseOnContext(fakePlayer, InteractionHand.MAIN_HAND, blockHit));
        if (itemResult.consumesAction()) {
            return new UseOutcome("Item used successfully", fakePlayer.getItemInHand(InteractionHand.MAIN_HAND).copy());
        }

        BlockState state = level.getBlockState(target);
        InteractionResult result = state.useItemOn(
                fakePlayer.getItemInHand(InteractionHand.MAIN_HAND),
                level, fakePlayer, InteractionHand.MAIN_HAND, blockHit
        );
        if (result == InteractionResult.TRY_WITH_EMPTY_HAND) {
            result = state.useWithoutItem(level, fakePlayer, blockHit);
        }
        ItemStack remaining = fakePlayer.getItemInHand(InteractionHand.MAIN_HAND).copy();
        return new UseOutcome(
                result.consumesAction() ? "Block interaction successful" : "No block interaction",
                remaining);
    }

    private EntityHitResult traceEntityLooking(double range) {
        Vec3 start = robotEyePosition();
        Vec3 end = start.add(robot.getLookAngle().scale(Math.max(0.1D, range)));
        BlockHitResult blockHit = traceLooking(range);
        double blockDistance = blockHit == null
                ? Double.POSITIVE_INFINITY
                : start.distanceToSqr(blockHit.getLocation());

        EntityHitResult closest = null;
        double closestDistance = range * range + 1.0E-6D;
        AABB searchBox = new AABB(start, end).inflate(0.75D);
        for (Entity candidate : level.getEntitiesOfClass(
                Entity.class, searchBox,
                entity -> entity != robot && !entity.isRemoved() && entity.isPickable())) {
            Optional<Vec3> intersection = candidate.getBoundingBox().inflate(0.3D).clip(start, end);
            if (intersection.isEmpty()) continue;
            double distance = start.distanceToSqr(intersection.get());
            if (distance <= blockDistance + 1.0E-6D && distance < closestDistance) {
                closest = new EntityHitResult(candidate, intersection.get());
                closestDistance = distance;
            }
        }
        return closest;
    }

    /**
     * Places the block item in the robot's hand against the block under its sight ray.
     * Returns false when the hand is empty, the item is not a BlockItem, or placement fails.
     */
    @HostAccess.Export
    public boolean place_block() {
        return onServer(() -> {
            ItemStack held = robot.getRobotHand();
            if (held.isEmpty() || !(held.getItem() instanceof BlockItem)) return false;

            BlockHitResult hit = traceLooking(6.0D);
            if (hit == null) return false;

            FakePlayer fakePlayer = FakePlayer.get(level);
            fakePlayer.setPos(robot.getX(), robot.getY(), robot.getZ());
            fakePlayer.setYRot(robot.getYRot());
            fakePlayer.setXRot(robot.getXRot());
            fakePlayer.setItemInHand(InteractionHand.MAIN_HAND, held.copy());

            ItemStack inHand = fakePlayer.getItemInHand(InteractionHand.MAIN_HAND);
            InteractionResult result = inHand.useOn(
                    new UseOnContext(fakePlayer, InteractionHand.MAIN_HAND, hit)
            );
            robot.setRobotHand(fakePlayer.getItemInHand(InteractionHand.MAIN_HAND).copy());
            return result.consumesAction();
        });
    }

    /**
     * Attempts to center the robot on the block directly below its feet.
     */
    @HostAccess.Export
    public boolean fix_position() {
        return onServer(robot::fixPosition);
    }

    @HostAccess.Export
    public String detect(String directionName) {
        return onServer(() -> {
            Direction direction = parseDirection(directionName);
            return direction == null ? "minecraft:air" : describe(robot.blockPosition().relative(direction));
        });
    }

    @HostAccess.Export
    public String inspectJson(String directionName) {
        return onServer(() -> {
            Direction direction = parseDirection(directionName);
            if (direction == null) direction = robot.getDirection();
            BlockPos pos = robot.blockPosition().relative(direction);
            BlockState state = level.getBlockState(pos);
            Map<String, Object> info = new LinkedHashMap<>();
            info.put("block", describe(pos));
            info.put("x", pos.getX());
            info.put("y", pos.getY());
            info.put("z", pos.getZ());
            info.put("air", state.isAir());
            info.put("solid", !state.getCollisionShape(level, pos).isEmpty());
            info.put("hardness", state.getDestroySpeed(level, pos));
            info.put("fluid", state.getFluidState().isEmpty() ? "none" : state.getFluidState().toString());
            info.put("light", level.getMaxLocalRawBrightness(pos));
            BlockEntity blockEntity = level.getBlockEntity(pos);
            info.put("block_entity", blockEntity == null ? "" : blockEntity.getClass().getSimpleName());
            return new Gson().toJson(info);
        });
    }

    @HostAccess.Export
    public boolean canMove(String directionName) {
        return onServer(() -> {
            Direction direction = parseDirection(directionName);
            return direction != null && direction.getAxis().isHorizontal()
                    && isSafeStandingPosition(robot.blockPosition().relative(direction));
        });
    }

    @HostAccess.Export
    public String scanEntitiesJson(int radius) {
        return onServer(() -> {
            double safeRadius = Math.max(1.0D, Math.min(
                    robot.hasUpgrade(dev.silverwall.programmablerobot.upgrade.RobotUpgrade.SCANNER) ? 64.0D : 32.0D,
                    radius));
            AABB area = robot.getBoundingBox().inflate(safeRadius);
            List<Map<String, Object>> found = new ArrayList<>();
            int maximumResults = robot.hasUpgrade(dev.silverwall.programmablerobot.upgrade.RobotUpgrade.SCANNER) ? 256 : 64;
            for (Entity entity : level.getEntitiesOfClass(Entity.class, area,
                    candidate -> candidate != robot && candidate.isAlive() && !candidate.isRemoved()).stream()
                    .limit(maximumResults).toList()) {
                Map<String, Object> info = new LinkedHashMap<>();
                info.put("type", BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
                info.put("name", entity.getName().getString());
                info.put("x", entity.getX());
                info.put("y", entity.getY());
                info.put("z", entity.getZ());
                info.put("distance", Math.sqrt(robot.distanceToSqr(entity)));
                if (entity instanceof LivingEntity living) {
                    info.put("health", living.getHealth());
                    info.put("max_health", living.getMaxHealth());
                }
                found.add(info);
            }
            return new Gson().toJson(found);
        });
    }

    @HostAccess.Export
    public String scanBlocksJson(String blockId, int radius) {
        return onServer(() -> {
            if (!robot.hasUpgrade(dev.silverwall.programmablerobot.upgrade.RobotUpgrade.SCANNER)
                    || blockId == null || blockId.isBlank()) return "[]";
            String wanted = blockId.strip().toLowerCase(Locale.ROOT);
            if (!wanted.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) return "[]";
            int safeRadius = Math.max(1, Math.min(32, radius));
            List<Map<String, Object>> found = new ArrayList<>();
            BlockPos origin = robot.blockPosition();
            int radiusSquared = safeRadius * safeRadius;
            // Search only loaded chunks and return at most 32 matches to bound server work.
            for (int dx = -safeRadius; dx <= safeRadius && found.size() < 32; dx++) {
                for (int dy = -safeRadius; dy <= safeRadius && found.size() < 32; dy++) {
                    for (int dz = -safeRadius; dz <= safeRadius && found.size() < 32; dz++) {
                        if (dx * dx + dy * dy + dz * dz > radiusSquared) continue;
                        BlockPos pos = origin.offset(dx, dy, dz);
                        if (!level.hasChunkAt(pos)) continue;
                        String foundId = BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).toString();
                        if (!wanted.equals(foundId)) continue;
                        Map<String, Object> entry = new LinkedHashMap<>();
                        entry.put("x", pos.getX());
                        entry.put("y", pos.getY());
                        entry.put("z", pos.getZ());
                        entry.put("distance", Math.sqrt(dx * dx + dy * dy + dz * dz));
                        found.add(entry);
                    }
                }
            }
            return new Gson().toJson(found);
        });
    }

    @HostAccess.Export
    public boolean harvest() {
        if (!robot.hasUpgrade(dev.silverwall.programmablerobot.upgrade.RobotUpgrade.FARMING_MODULE)) return false;
        return onServer(() -> {
            BlockHitResult hit = traceLooking(6.0D);
            if (hit == null) return false;
            BlockPos cropPos = hit.getBlockPos();
            BlockState state = level.getBlockState(cropPos);
            if (!(state.getBlock() instanceof CropBlock crop) || !crop.isMaxAge(state)) return false;

            String seedId = switch (BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString()) {
                case "minecraft:wheat" -> "minecraft:wheat_seeds";
                case "minecraft:carrots" -> "minecraft:carrot";
                case "minecraft:potatoes" -> "minecraft:potato";
                case "minecraft:beetroots" -> "minecraft:beetroot_seeds";
                default -> null;
            };
            FakePlayer fakePlayer = FakePlayer.get(level);
            fakePlayer.setPos(robot.getX(), robot.getY(), robot.getZ());
            fakePlayer.setYRot(robot.getYRot());
            fakePlayer.setXRot(robot.getXRot());
            boolean harvested = level.destroyBlock(cropPos, true, fakePlayer);
            if (!harvested) return false;
            if (seedId != null) tryPlantSeed(cropPos.below(), seedId);
            robot.appendLog("[FARM] Harvested " + BuiltInRegistries.BLOCK.getKey(state.getBlock()));
            return true;
        });
    }

    @HostAccess.Export
    public boolean plant(String itemName) {
        if (!robot.hasUpgrade(dev.silverwall.programmablerobot.upgrade.RobotUpgrade.FARMING_MODULE)
                || itemName == null || itemName.isBlank()) return false;
        return onServer(() -> {
            BlockHitResult hit = traceLooking(6.0D);
            if (hit == null) return false;
            BlockPos target = hit.getBlockPos();
            BlockPos farmland = level.getBlockState(target).is(Blocks.FARMLAND) ? target
                    : (level.getBlockState(target.below()).is(Blocks.FARMLAND) ? target.below() : null);
            return farmland != null && tryPlantSeed(farmland, itemName);
        });
    }

    private boolean tryPlantSeed(BlockPos farmland, String itemName) {
        if (!level.getBlockState(farmland).is(Blocks.FARMLAND)
                || !level.getBlockState(farmland.above()).isAir()) return false;
        boolean fromHand = matches(robot.getRobotHand(), itemName);
        int inventorySlot = fromHand ? -1 : findRobotItem(itemName);
        if (!fromHand && inventorySlot < 0) return false;
        ItemStack source = fromHand ? robot.getRobotHand().copy()
                : robot.getRobotInventory().get(inventorySlot).copy();
        FakePlayer fakePlayer = FakePlayer.get(level);
        fakePlayer.setPos(robot.getX(), robot.getY(), robot.getZ());
        fakePlayer.setYRot(robot.getYRot());
        fakePlayer.setXRot(robot.getXRot());
        fakePlayer.setItemInHand(InteractionHand.MAIN_HAND, source);
        BlockHitResult hit = new BlockHitResult(
                Vec3.atCenterOf(farmland).add(0.0D, 0.5D, 0.0D),
                Direction.UP, farmland, false);
        InteractionResult result = fakePlayer.getItemInHand(InteractionHand.MAIN_HAND)
                .useOn(new UseOnContext(fakePlayer, InteractionHand.MAIN_HAND, hit));
        if (!result.consumesAction()) return false;
        ItemStack remaining = fakePlayer.getItemInHand(InteractionHand.MAIN_HAND).copy();
        if (fromHand) robot.setRobotHand(remaining);
        else robot.getRobotInventory().set(inventorySlot, remaining);
        return true;
    }

    @HostAccess.Export
    public boolean moveTo(int x, int y, int z) {
        return moveTo(x, y, z, actionTimeoutSeconds.get());
    }

    /** Move with a bounded per-step timeout, used by saved routes and Flow nodes. */
    @HostAccess.Export
    public boolean moveTo(int x, int y, int z, int timeoutSeconds) {
        int previousTimeout = actionTimeoutSeconds.get();
        actionTimeoutSeconds.set(Math.max(1, Math.min(60, timeoutSeconds)));
        try {
            BlockPos goal = new BlockPos(x, y, z);
            List<Direction> path = onServer(() -> findSafePath(goal));
            if (path == null) return false;
            for (Direction direction : path) {
                CompletableFuture<Boolean> action = onServer(() -> {
                    updateFacing(direction);
                    return robot.beginWalk(direction);
                });
                if (!awaitAction(action)) return false;
            }
            return true;
        } finally {
            actionTimeoutSeconds.set(previousTimeout);
        }
    }

    @HostAccess.Export
    public boolean home() {
        if (!robot.hasUpgrade(dev.silverwall.programmablerobot.upgrade.RobotUpgrade.HOME_BEACON)) return false;
        BlockPos station = onServer(this::findNearestChargingStation);
        return station != null && moveTo(station.getX(), station.getY(), station.getZ());
    }

    private BlockPos findNearestChargingStation() {
        BlockPos origin = robot.blockPosition();
        BlockPos nearest = null;
        double nearestDistance = Double.POSITIVE_INFINITY;
        for (int dx = -64; dx <= 64; dx++) {
            for (int dz = -64; dz <= 64; dz++) {
                if (dx * dx + dz * dz > 64 * 64) continue;
                BlockPos candidate = origin.offset(dx, 0, dz);
                if (!level.hasChunkAt(candidate)
                        || !level.getBlockState(candidate).is(ModBlocks.CHARGING_STATION)
                        || !isSafeStandingPosition(candidate)) continue;
                double distance = robot.distanceToSqr(Vec3.atCenterOf(candidate));
                if (distance < nearestDistance) {
                    nearest = candidate.immutable();
                    nearestDistance = distance;
                }
            }
        }
        return nearest;
    }

    private List<Direction> findSafePath(BlockPos goal) {
        BlockPos start = robot.blockPosition();
        if (goal.getY() != start.getY() ||
                Math.abs(goal.getX() - start.getX()) > 64 ||
                Math.abs(goal.getZ() - start.getZ()) > 64 ||
                !isSafeStandingPosition(goal)) return null;
        if (start.equals(goal)) return List.of();

        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        Map<BlockPos, BlockPos> previous = new HashMap<>();
        Set<BlockPos> visited = new HashSet<>();
        queue.add(start);
        visited.add(start);
        int[][] offsets = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
        boolean found = false;
        while (!queue.isEmpty() && visited.size() < 4096) {
            BlockPos current = queue.removeFirst();
            for (int[] offset : offsets) {
                BlockPos next = current.offset(offset[0], 0, offset[1]);
                if (!visited.add(next) || !isSafeStandingPosition(next)) continue;
                previous.put(next, current);
                if (next.equals(goal)) {
                    found = true;
                    break;
                }
                queue.addLast(next);
            }
            if (found) break;
        }
        if (!found) return null;

        List<Direction> reversed = new ArrayList<>();
        BlockPos cursor = goal;
        while (!cursor.equals(start)) {
            BlockPos parent = previous.get(cursor);
            if (parent == null) return null;
            int dx = cursor.getX() - parent.getX();
            int dz = cursor.getZ() - parent.getZ();
            if (dx == 1) reversed.add(Direction.EAST);
            else if (dx == -1) reversed.add(Direction.WEST);
            else if (dz == 1) reversed.add(Direction.SOUTH);
            else if (dz == -1) reversed.add(Direction.NORTH);
            cursor = parent;
        }
        java.util.Collections.reverse(reversed);
        return reversed;
    }

    private boolean isSafeStandingPosition(BlockPos feet) {
        if (!level.getFluidState(feet).isEmpty() || !level.getFluidState(feet.above()).isEmpty()) return false;
        BlockPos floor = feet.below();
        if (level.getBlockState(floor).getCollisionShape(level, floor).isEmpty()) return false;
        double dx = feet.getX() + 0.5D - robot.getX();
        double dy = feet.getY() - robot.getY();
        double dz = feet.getZ() + 0.5D - robot.getZ();
        return level.noCollision(robot, robot.getBoundingBox().move(dx, dy, dz));
    }

    @HostAccess.Export
    public int battery() {
        return onServer(robot::getBatteryLevel);
    }

    @HostAccess.Export
    public boolean isCharging() {
        return onServer(robot::isCharging);
    }

    @HostAccess.Export
    public void sit() {
        onServer(() -> { robot.startSitting(); return true; });
    }

    @HostAccess.Export
    public void dance() {
        onServer(() -> { robot.startDancing(); return true; });
    }

    @HostAccess.Export
    public void wander(int seconds) {
        onServer(() -> {
            int duration = seconds <= 0 ? -1 : Math.min(86_400, seconds) * 20;
            robot.setWandering(true, duration);
            return true;
        });
    }

    @HostAccess.Export
    public void stopWander() {
        onServer(() -> { robot.setWandering(false, 0); return true; });
    }

    @HostAccess.Export
    public Map<String, Object> surround() {
        return onServer(() -> {
            BlockPos pos = robot.blockPosition();
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("up", describe(pos.above()));
            view.put("down", describe(pos.below()));
            view.put("north", describe(pos.north()));
            view.put("south", describe(pos.south()));
            view.put("east", describe(pos.east()));
            view.put("west", describe(pos.west()));

            List<String> ahead = new ArrayList<>();
            Direction facing = robot.getDirection();
            for (int distance = 1; distance <= 5; distance++) {
                ahead.add(distance + ": " + describe(pos.relative(facing, distance)));
            }
            view.put("forward", ahead);
            return view;
        });
    }

    @HostAccess.Export
    public boolean jump() {
        return jump("");
    }

    @HostAccess.Export
    public boolean jump(String directionName) {
        CompletableFuture<Boolean> action = onServer(() -> {
            Direction direction = directionName == null || directionName.isBlank()
                    ? null : parseCardinal(directionName);
            if (directionName != null && !directionName.isBlank() &&
                    (direction == null || !direction.getAxis().isHorizontal())) {
                return CompletableFuture.completedFuture(false);
            }
            if (direction != null) updateFacing(direction);
            return robot.beginJump(direction);
        });
        return awaitAction(action);
    }

    @HostAccess.Export
    public Map<String, Object> coords() {
        return onServer(() -> {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("x", robot.getX());
            result.put("y", robot.getY());
            result.put("z", robot.getZ());
            return result;
        });
    }

    @HostAccess.Export
    public List<String> inv() {
        return onServer(robot::inventorySummary);
    }

    @HostAccess.Export
    public int countItem(String itemName) {
        return onServer(() -> {
            if (itemName == null || itemName.isBlank()) return 0;
            int count = matches(robot.getRobotHand(), itemName) ? robot.getRobotHand().getCount() : 0;
            for (ItemStack stack : robot.getRobotInventory()) {
                if (matches(stack, itemName)) count += stack.getCount();
            }
            return count;
        });
    }

    @HostAccess.Export
    public boolean hasItem(String itemName) {
        return countItem(itemName) > 0;
    }

    @HostAccess.Export
    public boolean hasItems() {
        return onServer(() -> !robot.getRobotHand().isEmpty() ||
                robot.getRobotInventory().stream().anyMatch(stack -> !stack.isEmpty()));
    }

    // JSON bridges are intentional: GraalPy receives native dict/list values
    // after json.loads instead of opaque Java ForeignObject instances.
    @HostAccess.Export
    public String coordsJson() {
        return new Gson().toJson(coords());
    }

    @HostAccess.Export
    public String invJson() {
        return new Gson().toJson(inv());
    }

    @HostAccess.Export
    public String surroundJson() {
        return new Gson().toJson(surround());
    }

    @HostAccess.Export
    public String read_file(String path) {
        if (path == null || path.length() > 128 || path.startsWith("/") ||
                path.contains("\\\\")) return null;
        return robot.getProgramFile(path);
    }

    @HostAccess.Export
    public boolean equip(String itemName) {
        return onServer(() -> {
            int selected = findRobotItem(itemName);
            if (selected < 0) return false;
            ItemStack next = robot.getRobotInventory().get(selected);
            ItemStack oldHand = robot.getRobotHand();
            robot.getRobotInventory().set(selected, oldHand);
            robot.setRobotHand(next);
            return true;
        });
    }

    @HostAccess.Export
    public int drop() {
        return onServer(() -> {
            ItemStack hand = robot.getRobotHand();
            if (hand.isEmpty()) return 0;
            int count = hand.getCount();
            spawnDrop(hand.copy());
            robot.setRobotHand(ItemStack.EMPTY);
            return count;
        });
    }

    @HostAccess.Export
    public int drop(String itemName) {
        return drop(itemName, 64);
    }

    @HostAccess.Export
    public int drop(String itemName, int amount) {
        return onServer(() -> {
            int remaining = Math.max(1, Math.min(64, amount));
            int dropped = 0;
            ItemStack hand = robot.getRobotHand();
            if (matches(hand, itemName) && remaining > 0) {
                int count = Math.min(remaining, hand.getCount());
                spawnDrop(hand.split(count));
                remaining -= count;
                dropped += count;
            }
            for (int i = 0; i < robot.getRobotInventory().size() && remaining > 0; i++) {
                ItemStack stack = robot.getRobotInventory().get(i);
                if (!matches(stack, itemName)) continue;
                int count = Math.min(remaining, stack.getCount());
                spawnDrop(stack.split(count));
                remaining -= count;
                dropped += count;
                if (stack.isEmpty()) robot.getRobotInventory().set(i, ItemStack.EMPTY);
            }
            return dropped;
        });
    }

    @HostAccess.Export
    public int transfer(String itemName, String destination) {
        return transfer(itemName, destination, Integer.MAX_VALUE);
    }

    @HostAccess.Export
    public int transfer(String itemName, String destination, int amount) {
        if (amount <= 0) return 0;
        return onServer(() -> {
            BlockEntity blockEntity = level.getBlockEntity(frontBlock());
            if (!(blockEntity instanceof Container container)) return 0;

            String normalized = destination == null ? "" : destination.toLowerCase(Locale.ROOT);
            int remaining = amount;
            int moved = 0;
            if (normalized.equals("r")) {
                for (int slot = 0; slot < container.getContainerSize() && remaining > 0; slot++) {
                    ItemStack fromStorage = container.getItem(slot);
                    if (!matches(fromStorage, itemName)) continue;
                    int requested = Math.min(fromStorage.getCount(), remaining);
                    ItemStack offered = fromStorage.copy();
                    offered.setCount(requested);
                    ItemStack remainder = insertIntoRobot(offered);
                    int accepted = requested - remainder.getCount();
                    if (accepted > 0) {
                        container.removeItem(slot, accepted);
                        moved += accepted;
                        remaining -= accepted;
                    }
                }
            } else if (normalized.equals("s")) {
                for (int slot = 0; slot < robot.getRobotInventory().size() && remaining > 0; slot++) {
                    ItemStack fromRobot = robot.getRobotInventory().get(slot);
                    if (!matches(fromRobot, itemName)) continue;
                    int requested = Math.min(fromRobot.getCount(), remaining);
                    ItemStack offered = fromRobot.copy();
                    offered.setCount(requested);
                    ItemStack remainder = insertIntoContainer(container, offered);
                    int accepted = requested - remainder.getCount();
                    if (accepted > 0) {
                        fromRobot.shrink(accepted);
                        if (fromRobot.isEmpty()) robot.getRobotInventory().set(slot, ItemStack.EMPTY);
                        moved += accepted;
                        remaining -= accepted;
                    }
                }
            } else {
                return 0;
            }
            container.setChanged();
            return moved;
        });
    }

    /**
     * Crafts through the server recipe registry using a simulated 3x3 crafting
     * grid. Ingredients, remainders and output are committed together only when
     * every resulting stack fits in the robot's inventory/hand.
     *
     * @return number of successful crafts (not number of output items)
     */
    @HostAccess.Export
    public int craft(String recipeId, int amount) {
        if (recipeId == null || recipeId.length() > 128
                || !recipeId.matches("[a-z0-9_.-]+:[a-z0-9_./-]+") || amount <= 0) return 0;
        return onServer(() -> {
            RecipeHolder<?> holder = level.getServer().getRecipeManager().getRecipes().stream()
                    .filter(candidate -> candidate.id().toString().equals(recipeId))
                    .findFirst().orElse(null);
            if (holder == null || !(holder.value() instanceof CraftingRecipe recipe)) return 0;

            List<ItemStack> working = copyRobotStorage();
            int crafted = 0;
            int requested = Math.min(16, amount);
            for (int attempt = 0; attempt < requested; attempt++) {
                List<ItemStack> trial = copyStacks(working);
                CraftingInput input = createCraftingInput(recipe, trial);
                if (input == null || !recipe.matches(input, level)) break;

                ItemStack output = recipe.assemble(input);
                if (output.isEmpty()) break;
                for (ItemStack remainder : recipe.getRemainingItems(input)) {
                    if (!remainder.isEmpty() && !insertIntoWorkingInventory(trial, remainder.copy())) {
                        output = ItemStack.EMPTY;
                        break;
                    }
                }
                if (output.isEmpty() || !insertIntoWorkingInventory(trial, output.copy())) break;
                working = trial;
                crafted++;
            }

            if (crafted > 0) {
                for (int slot = 0; slot < robot.getRobotInventory().size(); slot++) {
                    robot.getRobotInventory().set(slot, working.get(slot));
                }
                robot.setRobotHand(working.get(working.size() - 1));
                robot.appendLog("[CRAFT] Crafted " + crafted + " batch(es) of " + recipeId + ".");
            }
            return crafted;
        });
    }

    private CraftingInput createCraftingInput(CraftingRecipe recipe, List<ItemStack> working) {
        PlacementInfo placement = recipe.placementInfo();
        if (placement == null || placement.isImpossibleToPlace()) return null;

        List<ItemStack> grid = new ArrayList<>(Collections.nCopies(9, ItemStack.EMPTY));
        var slotsToIngredients = placement.slotsToIngredientIndex();
        List<Ingredient> ingredients = placement.ingredients();
        for (int slot = 0; slot < Math.min(9, slotsToIngredients.size()); slot++) {
            int ingredientIndex = slotsToIngredients.getInt(slot);
            if (ingredientIndex == PlacementInfo.EMPTY_SLOT) continue;
            if (ingredientIndex < 0 || ingredientIndex >= ingredients.size()) return null;
            Ingredient ingredient = ingredients.get(ingredientIndex);
            int sourceSlot = -1;
            for (int index = 0; index < working.size(); index++) {
                ItemStack candidate = working.get(index);
                if (!candidate.isEmpty() && ingredient.test(candidate)) {
                    sourceSlot = index;
                    break;
                }
            }
            if (sourceSlot < 0) return null;
            ItemStack source = working.get(sourceSlot);
            grid.set(slot, source.copyWithCount(1));
            source.shrink(1);
            if (source.isEmpty()) working.set(sourceSlot, ItemStack.EMPTY);
        }
        return CraftingInput.of(3, 3, grid);
    }

    private List<ItemStack> copyRobotStorage() {
        List<ItemStack> copy = new ArrayList<>(robot.getRobotInventory().size() + 1);
        for (ItemStack stack : robot.getRobotInventory()) copy.add(stack.copy());
        copy.add(robot.getRobotHand().copy());
        return copy;
    }

    private List<ItemStack> copyStacks(List<ItemStack> source) {
        List<ItemStack> copy = new ArrayList<>(source.size());
        for (ItemStack stack : source) copy.add(stack.copy());
        return copy;
    }

    private boolean insertIntoWorkingInventory(List<ItemStack> slots, ItemStack incoming) {
        if (incoming.isEmpty()) return true;
        for (ItemStack existing : slots) {
            if (!existing.isEmpty() && ItemStack.isSameItemSameComponents(existing, incoming)
                    && existing.getCount() < existing.getMaxStackSize()) {
                int moved = Math.min(incoming.getCount(), existing.getMaxStackSize() - existing.getCount());
                existing.grow(moved);
                incoming.shrink(moved);
                if (incoming.isEmpty()) return true;
            }
        }
        for (int index = 0; index < slots.size() && !incoming.isEmpty(); index++) {
            if (slots.get(index).isEmpty()) {
                int moved = Math.min(incoming.getCount(), incoming.getMaxStackSize());
                slots.set(index, incoming.copyWithCount(moved));
                incoming.shrink(moved);
            }
        }
        return incoming.isEmpty();
    }

    @HostAccess.Export
    public boolean retryAction(String action, String argument, int attempts, int timeoutSeconds) {
        if (action == null || action.length() > 24) return false;
        String selected = action.toLowerCase(Locale.ROOT);
        String value = argument == null ? "" : argument.strip();
        if (value.length() > 128) return false;
        int boundedAttempts = Math.max(1, Math.min(5, attempts));
        int boundedTimeout = Math.max(1, Math.min(60, timeoutSeconds));
        int previousTimeout = actionTimeoutSeconds.get();
        actionTimeoutSeconds.set(boundedTimeout);
        try {
            for (int attempt = 1; attempt <= boundedAttempts; attempt++) {
                if (Thread.currentThread().isInterrupted() || robot.isRemoved()) return false;
                boolean succeeded;
                try {
                    succeeded = switch (selected) {
                        case "move" -> value.isEmpty() ? move() : move(value);
                        case "move_to" -> retryMoveTo(value);
                        case "break" -> break_block();
                        case "place" -> place_block();
                        case "harvest" -> harvest();
                        case "home" -> home();
                        case "fix" -> fix_position();
                        case "use" -> {
                            String response = value.isEmpty() ? use() : use(value);
                            yield response.endsWith("successful");
                        }
                        default -> false;
                    };
                } catch (RuntimeException exception) {
                    succeeded = false;
                    String message = exception.getMessage() == null
                            ? exception.getClass().getSimpleName() : exception.getMessage();
                    final String safeMessage = message.substring(0, Math.min(message.length(), 180));
                    level.getServer().execute(() -> {
                        if (!robot.isRemoved()) robot.appendLog("[RETRY] " + safeMessage);
                    });
                }
                if (succeeded) return true;
                if (attempt < boundedAttempts) {
                    try {
                        Thread.sleep(250L);
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                        return false;
                    }
                }
            }
            return false;
        } finally {
            actionTimeoutSeconds.set(previousTimeout);
        }
    }

    private boolean retryMoveTo(String coordinates) {
        String[] parts = coordinates.split(",", -1);
        if (parts.length != 3) return false;
        try {
            return moveTo(Integer.parseInt(parts[0].strip()),
                    Integer.parseInt(parts[1].strip()),
                    Integer.parseInt(parts[2].strip()), actionTimeoutSeconds.get());
        } catch (NumberFormatException exception) {
            return false;
        }
    }

    /** Small, explicit recovery strategies; never accepts arbitrary commands. */
    @HostAccess.Export
    public boolean recover(String strategy) {
        if (strategy == null) return false;
        return switch (strategy.toLowerCase(Locale.ROOT)) {
            case "stop" -> onServer(() -> {
                robot.cancelRobotAction();
                robot.setWandering(false, 0);
                if (robot.isJetpackEnabled()) robot.setJetpackEnabled(false);
                return true;
            });
            case "fix" -> fix_position();
            case "home" -> home();
            default -> false;
        };
    }

    @HostAccess.Export
    public boolean gpsMark(String name) {
        return onServer(() -> {
            RobotNavigationProfile profile = loadNavigationProfile();
            BlockPos pos = robot.blockPosition();
            boolean saved = profile.saveMarker(name, level.dimension().identifier().toString(),
                    pos.getX(), pos.getY(), pos.getZ());
            if (saved) saveNavigationProfile(profile);
            return saved;
        });
    }

    @HostAccess.Export
    public String gpsGetJson(String name) {
        return onServer(() -> {
            RobotNavigationProfile.Position marker = loadNavigationProfile().marker(name);
            return GSON.toJson(marker);
        });
    }

    @HostAccess.Export
    public String gpsListJson() {
        return onServer(() -> GSON.toJson(loadNavigationProfile().markerNames()));
    }

    @HostAccess.Export
    public boolean routeBegin(String name) {
        return onServer(() -> {
            RobotNavigationProfile profile = loadNavigationProfile();
            BlockPos pos = robot.blockPosition();
            boolean saved = profile.beginRoute(name, level.dimension().identifier().toString(),
                    pos.getX(), pos.getY(), pos.getZ());
            if (saved) saveNavigationProfile(profile);
            return saved;
        });
    }

    @HostAccess.Export
    public boolean routeAdd(String name) {
        return onServer(() -> {
            RobotNavigationProfile profile = loadNavigationProfile();
            BlockPos pos = robot.blockPosition();
            boolean saved = profile.appendRoutePoint(name, level.dimension().identifier().toString(),
                    pos.getX(), pos.getY(), pos.getZ());
            if (saved) saveNavigationProfile(profile);
            return saved;
        });
    }

    @HostAccess.Export
    public boolean routeFollow(String name) {
        return routeFollow(name, 30);
    }

    @HostAccess.Export
    public boolean routeFollow(String name, int timeoutSeconds) {
        RobotNavigationProfile.Route route = onServer(() -> loadNavigationProfile().route(name));
        if (route == null || !route.dimension().equals(level.dimension().identifier().toString())) return false;
        int timeout = Math.max(1, Math.min(60, timeoutSeconds));
        List<RobotNavigationProfile.Position> points = route.points();
        for (RobotNavigationProfile.Position point : points) {
            if (!route.dimension().equals(level.dimension().identifier().toString())
                    || !moveTo(point.x(), point.y(), point.z(), timeout)) return false;
        }
        return true;
    }

    @HostAccess.Export
    public boolean routeClear(String name) {
        return onServer(() -> {
            RobotNavigationProfile profile = loadNavigationProfile();
            boolean removed = profile.clearRoute(name);
            if (removed) saveNavigationProfile(profile);
            return removed;
        });
    }

    @HostAccess.Export
    public String routeListJson() {
        return onServer(() -> GSON.toJson(loadNavigationProfile().routeNames()));
    }

    private RobotNavigationProfile loadNavigationProfile() {
        return RobotNavigationProfile.parse(robot.getProgramFile("config/navigation.json"));
    }

    private boolean saveNavigationProfile(RobotNavigationProfile profile) {
        return robot.saveProgramFile("config/navigation.json", profile.toJson());
    }

    @HostAccess.Export
    public void sleep(double seconds) {
        long millis = (long) (Math.max(0.0D, Math.min(30.0D, seconds)) * 1000.0D);
        try {
            Thread.sleep(millis);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Applies the configured delay between user Python source lines.
     * This is called from the dedicated Python worker, not from the server tick.
     */
    @HostAccess.Export
    public void throttleExecutionStep() {
        RobotExecutionConfig.pauseForLine();
    }

    @HostAccess.Export
    public String name() {
        return onServer(robot::getRobotName);
    }

    @HostAccess.Export
    public String name(String newName) {
        return onServer(() -> {
            robot.setRobotName(newName);
            String result = robot.getRobotName();
            robot.appendLog("[NAME] Robot renamed to " + result);
            return result;
        });
    }

    @HostAccess.Export
    public void say(String message) {
        String safe = message == null ? "None" : message.replace('\n', ' ')
                .substring(0, Math.min(message.length(), 500));
        level.getServer().execute(() -> {
            if (robot.isRemoved()) return;
            String line = "[Robot " + robot.getRobotName() + "] " + safe;
            robot.appendLog("[SAY] " + safe);
            ProgrammableRobot.LOGGER.info(line);
            level.getServer().getPlayerList().broadcastSystemMessage(Component.literal(line), false);
        });
    }

    @HostAccess.Export
    public void log(String message) {
        String safe = message == null ? "None" : message.substring(0, Math.min(message.length(), 500));
        level.getServer().execute(() -> {
            if (robot.isRemoved()) return;
            robot.appendLog("[INFO] " + safe);
            ProgrammableRobot.LOGGER.info("[Robot {}] {}", robot.getUUID(), safe);
        });
    }

    private boolean awaitAction(CompletableFuture<Boolean> action) {
        int timeout = Math.max(1, Math.min(300, actionTimeoutSeconds.get()));
        try {
            return action.get(timeout, TimeUnit.SECONDS);
        } catch (TimeoutException exception) {
            level.getServer().execute(robot::cancelRobotAction);
            return false;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            level.getServer().execute(robot::cancelRobotAction);
            return false;
        } catch (Exception exception) {
            level.getServer().execute(robot::cancelRobotAction);
            throw new IllegalStateException("Robot action failed: " + exception.getMessage(), exception);
        }
    }

    /**
     * Use the robot's head-height sight ray, matching the direction represented
     * by its blue look line instead of guessing one block from the body facing.
     */
    private Vec3 robotEyePosition() {
        return robot.position().add(0.0D, Math.max(0.1D, robot.getBbHeight() * 0.82D), 0.0D);
    }

    private double getMiningReach() {
        return robot.hasUpgrade(dev.silverwall.programmablerobot.upgrade.RobotUpgrade.LONG_ARM) ? 12.0D : 6.0D;
    }

    private BlockHitResult traceLooking(double range) {
        Vec3 start = robotEyePosition();
        Vec3 end = start.add(robot.getLookAngle().scale(Math.max(0.1D, range)));
        BlockHitResult hit = level.clip(new ClipContext(
                start, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, robot));
        return hit.getType() == HitResult.Type.BLOCK ? hit : null;
    }

    private LivingEntity traceLivingTarget(double range) {
        Vec3 start = robotEyePosition();
        Vec3 end = start.add(robot.getLookAngle().scale(Math.max(0.1D, range)));
        BlockHitResult blockHit = traceLooking(range);
        double blockDistance = blockHit == null
                ? Double.POSITIVE_INFINITY
                : start.distanceToSqr(blockHit.getLocation());

        LivingEntity closest = null;
        double closestDistance = range * range + 1.0E-6D;
        AABB searchBox = new AABB(start, end).inflate(0.75D);
        for (LivingEntity candidate : level.getEntitiesOfClass(
                LivingEntity.class, searchBox,
                entity -> entity != robot && entity.isAlive() && entity.isPickable())) {
            Optional<Vec3> intersection = candidate.getBoundingBox().inflate(0.3D).clip(start, end);
            if (intersection.isEmpty()) continue;
            double distance = start.distanceToSqr(intersection.get());
            // A solid block stops the ray; entities behind it cannot be seen or hit.
            if (distance <= blockDistance + 1.0E-6D && distance < closestDistance) {
                closest = candidate;
                closestDistance = distance;
            }
        }
        return closest;
    }

    private BlockPos frontBlock() {
        BlockHitResult hit = traceLooking(6.0D);
        if (hit != null) return hit.getBlockPos();
        return BlockPos.containing(robotEyePosition().add(robot.getLookAngle()));
    }

    private String describe(BlockPos pos) {
        return BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).toString();
    }

    private Direction parseDirection(String name) {
        if (name == null) return null;
        return switch (name.toLowerCase(Locale.ROOT)) {
            case "forward", "front", "ahead" -> robot.getDirection();
            case "back", "backward", "behind" -> robot.getDirection().getOpposite();
            case "left" -> robot.getDirection().getCounterClockWise();
            case "right" -> robot.getDirection().getClockWise();
            default -> parseCardinal(name);
        };
    }

    private Direction parseCardinal(String name) {
        if (name == null) return null;
        return switch (name.toLowerCase(Locale.ROOT)) {
            case "north", "n" -> Direction.NORTH;
            case "south", "s" -> Direction.SOUTH;
            case "east", "e" -> Direction.EAST;
            case "west", "w" -> Direction.WEST;
            case "up", "u" -> Direction.UP;
            case "down", "d" -> Direction.DOWN;
            default -> null;
        };
    }

    private void updateFacing(Direction direction) {
        if (direction.getAxis().isHorizontal()) {
            robot.setYRot(direction.toYRot());
            robot.setYHeadRot(direction.toYRot());
            robot.setYBodyRot(direction.toYRot());
        }
    }

    private boolean matches(ItemStack stack, String itemName) {
        if (stack == null || stack.isEmpty()) return false;
        if (itemName == null || itemName.isBlank() || itemName.equalsIgnoreCase("all")) return true;
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        String query = itemName.toLowerCase(Locale.ROOT);
        return id.equals(query) || id.endsWith(":" + query);
    }

    private int findRobotItem(String itemName) {
        for (int i = 0; i < robot.getRobotInventory().size(); i++) {
            if (matches(robot.getRobotInventory().get(i), itemName)) return i;
        }
        return -1;
    }

    private ItemStack insertIntoRobot(ItemStack incoming) {
        for (int i = 0; i < robot.getRobotInventory().size() && !incoming.isEmpty(); i++) {
            ItemStack existing = robot.getRobotInventory().get(i);
            if (existing.isEmpty()) {
                robot.getRobotInventory().set(i, incoming.copy());
                incoming.setCount(0);
                return ItemStack.EMPTY;
            }
            if (ItemStack.isSameItemSameComponents(existing, incoming) &&
                    existing.getCount() < existing.getMaxStackSize()) {
                int amount = Math.min(incoming.getCount(), existing.getMaxStackSize() - existing.getCount());
                existing.grow(amount);
                incoming.shrink(amount);
            }
        }
        return incoming;
    }

    private ItemStack insertIntoContainer(Container container, ItemStack incoming) {
        for (int i = 0; i < container.getContainerSize() && !incoming.isEmpty(); i++) {
            ItemStack existing = container.getItem(i);
            if (existing.isEmpty()) {
                container.setItem(i, incoming.copy());
                incoming.setCount(0);
                return ItemStack.EMPTY;
            }
            if (ItemStack.isSameItemSameComponents(existing, incoming) &&
                    existing.getCount() < existing.getMaxStackSize()) {
                int amount = Math.min(incoming.getCount(), existing.getMaxStackSize() - existing.getCount());
                existing.grow(amount);
                incoming.shrink(amount);
            }
        }
        return incoming;
    }

    private void spawnDrop(ItemStack stack) {
        if (stack.isEmpty()) return;
        Vec3 direction = robot.getLookAngle().normalize();
        Vec3 spawn = robot.position().add(0.0D, 0.35D, 0.0D).add(direction.scale(0.55D));
        ItemEntity dropped = new ItemEntity(level, spawn.x, spawn.y, spawn.z, stack);
        dropped.setPickUpDelay(40);
        dropped.setDeltaMovement(direction.scale(0.28D).add(0.0D, 0.12D, 0.0D));
        level.addFreshEntity(dropped);
    }

    @HostAccess.Export
    public String wget(String url, String path) {
        if (!robot.hasUpgrade(dev.silverwall.programmablerobot.upgrade.RobotUpgrade.NETWORK_MODULE)) {
            return "Network module required";
        }
        return downloadAndSave(url, path);
    }

    @HostAccess.Export
    public String pastebin(String pasteId, String path) {
        if (!robot.hasUpgrade(dev.silverwall.programmablerobot.upgrade.RobotUpgrade.NETWORK_MODULE)) {
            return "Network module required";
        }
        if (pasteId == null || pasteId.isBlank()) return "Pastebin ID is required";
        String id = pasteId.strip();
        try {
            URI input = URI.create(id);
            if (input.getHost() != null) {
                if (!input.getHost().equalsIgnoreCase("pastebin.com") &&
                        !input.getHost().equalsIgnoreCase("www.pastebin.com")) {
                    return "Pastebin only accepts pastebin.com links or IDs";
                }
                String[] parts = input.getPath().split("/");
                id = parts.length == 0 ? "" : parts[parts.length - 1];
            }
        } catch (IllegalArgumentException ignored) { }
        if (!id.matches("[A-Za-z0-9]{4,16}")) return "Invalid Pastebin ID";
        return downloadAndSave("https://pastebin.com/raw/" + id, path);
    }

    private String downloadAndSave(String url, String targetPath) {
        if (url == null || url.isBlank()) return "URL is required";
        String safePath = targetPath == null || targetPath.isBlank() ? "main.py" : targetPath.strip();
        try {
            URI uri = URI.create(url.strip());
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null ||
                    uri.getUserInfo() != null) return "Only public HTTPS URLs are supported";
            for (InetAddress address : InetAddress.getAllByName(uri.getHost())) {
                if (address.isAnyLocalAddress() || address.isLoopbackAddress() ||
                        address.isLinkLocalAddress() || address.isSiteLocalAddress() ||
                        address.isMulticastAddress()) {
                    return "Private or local network addresses are blocked";
                }
            }

            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(5))
                    .followRedirects(HttpClient.Redirect.NEVER)
                    .build();
            HttpRequest request = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofSeconds(10))
                    .header("User-Agent", "ProgrammableRobot/1.0")
                    .header("Accept", "text/plain, text/*, application/octet-stream")
                    .GET()
                    .build();
            HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                try (InputStream ignored = response.body()) { }
                return "Download failed: HTTP " + response.statusCode();
            }
            byte[] bytes;
            try (InputStream input = response.body()) {
                bytes = input.readNBytes(32_769);
            }
            if (bytes.length > 32_768) return "Downloaded file is too large (32 KB maximum)";
            String content = new String(bytes, StandardCharsets.UTF_8);
            if (content.indexOf('\u0000') >= 0) return "Downloaded content is not text";
            boolean saved = onServer(() -> robot.saveProgramFile(safePath, content));
            if (!saved) return "Could not save file: " + safePath;
            robot.appendLog("[DOWNLOAD] Saved " + safePath + " (" + bytes.length + " bytes)");
            return "Downloaded " + bytes.length + " bytes to " + safePath;
        } catch (IllegalArgumentException exception) {
            return "Invalid URL or file path";
        } catch (IOException exception) {
            return "Download failed: " + exception.getMessage();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return "Download interrupted";
        } catch (RuntimeException exception) {
            return "Download failed: " + exception.getMessage();
        }
    }

    private record UseOutcome(String message, ItemStack remaining) {}

    private <T> T onServer(Callable<T> action) {
        CompletableFuture<T> future = new CompletableFuture<>();
        level.getServer().execute(() -> {
            try {
                if (robot.isRemoved()) throw new IllegalStateException("Robot no longer exists");
                future.complete(action.call());
            } catch (Throwable throwable) {
                future.completeExceptionally(throwable);
            }
        });
        try {
            return future.get(10, TimeUnit.SECONDS);
        } catch (Exception exception) {
            throw new IllegalStateException("Robot action failed: " + exception.getMessage(), exception);
        }
    }
}

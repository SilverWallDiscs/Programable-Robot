package dev.silverwall.programmablerobot.python;

import com.google.gson.Gson;
import dev.silverwall.programmablerobot.ProgrammableRobot;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.graalvm.polyglot.HostAccess;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

public final class RobotApi {
    private final RobotEntity robot;
    private final net.minecraft.server.level.ServerLevel level;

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
            int safeDistance = Math.max(1, Math.min(32, distance));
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
            LivingEntity target = traceLivingTarget(5.0D);
            if (target == null) return false;

            FakePlayer fakePlayer = FakePlayer.get(level);
            fakePlayer.setPos(robot.getX(), robot.getY(), robot.getZ());
            fakePlayer.setYRot(robot.getYRot());
            fakePlayer.setXRot(robot.getXRot());
            fakePlayer.setItemInHand(InteractionHand.MAIN_HAND, robot.getRobotHand().copy());
            fakePlayer.attack(target);
            robot.setRobotHand(fakePlayer.getItemInHand(InteractionHand.MAIN_HAND).copy());
            return true;
        });
    }

    @HostAccess.Export
    public boolean break_block() {
        CompletableFuture<Boolean> action = onServer(() -> {
            BlockHitResult sight = traceLooking(6.0D);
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

    @HostAccess.Export
    public void sleep(double seconds) {
        long millis = (long) (Math.max(0.0D, Math.min(30.0D, seconds)) * 1000.0D);
        try {
            Thread.sleep(millis);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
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
            BlockPos linkedPos = robot.getLinkedComputerPos();
            if (linkedPos != null && level.hasChunkAt(linkedPos) &&
                    level.getBlockEntity(linkedPos) instanceof dev.silverwall.programmablerobot.block.ComputerBlockEntity computer) {
                computer.appendLog("[INFO] " + safe);
            }
        });
    }

    private boolean awaitAction(CompletableFuture<Boolean> action) {
        try {
            return action.get(300, TimeUnit.SECONDS);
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
            case "forward" -> robot.getDirection();
            case "back", "backward" -> robot.getDirection().getOpposite();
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
        level.addFreshEntity(new ItemEntity(level, robot.getX(), robot.getY() + 0.35D, robot.getZ(), stack));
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

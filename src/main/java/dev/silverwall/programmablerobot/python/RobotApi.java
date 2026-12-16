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
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.graalvm.polyglot.HostAccess;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
        return onServer(() -> {
            Direction direction = parseCardinal(directionName);
            if (direction == null || !direction.getAxis().isHorizontal()) return false;
            updateFacing(direction);
            return true;
        });
    }

    @HostAccess.Export
    public String looking() {
        return looking(1);
    }

    @HostAccess.Export
    public String looking(int distance) {
        return onServer(() -> {
            int safeDistance = Math.max(1, Math.min(16, distance));
            BlockPos target = robot.blockPosition().relative(robot.getDirection(), safeDistance);
            return describe(target);
        });
    }

    @HostAccess.Export
    public boolean break_block() {
        CompletableFuture<Boolean> action = onServer(() -> {
            BlockPos target = frontBlock();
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

    @HostAccess.Export
    public String use() {
        return onServer(() -> {
            BlockPos target = frontBlock();
            BlockEntity blockEntity = level.getBlockEntity(target);
            if (blockEntity instanceof Container container) {
                List<String> contents = new ArrayList<>();
                for (int i = 0; i < container.getContainerSize(); i++) {
                    ItemStack stack = container.getItem(i);
                    if (!stack.isEmpty()) {
                        contents.add(stack.getCount() + "x " +
                                BuiltInRegistries.ITEM.getKey(stack.getItem()));
                    }
                }
                return contents.isEmpty() ? "Storage is empty" : String.join(", ", contents);
            }

            FakePlayer fakePlayer = FakePlayer.get(level);
            fakePlayer.setPos(robot.getX(), robot.getY(), robot.getZ());
            fakePlayer.setYRot(robot.getYRot());
            fakePlayer.setXRot(robot.getXRot());
            fakePlayer.setItemInHand(InteractionHand.MAIN_HAND, robot.getRobotHand().copy());

            BlockState state = level.getBlockState(target);
            BlockHitResult hit = new BlockHitResult(
                    Vec3.atCenterOf(target), robot.getDirection().getOpposite(), target, false);
            InteractionResult result = state.useItemOn(
                    fakePlayer.getItemInHand(InteractionHand.MAIN_HAND),
                    level, fakePlayer, InteractionHand.MAIN_HAND, hit
            );
            if (result == InteractionResult.TRY_WITH_EMPTY_HAND) {
                result = state.useWithoutItem(level, fakePlayer, hit);
            }
            robot.setRobotHand(fakePlayer.getItemInHand(InteractionHand.MAIN_HAND).copy());
            return result.consumesAction() ? "Interaction successful" : "No interaction";
        });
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
        return onServer(() -> {
            BlockEntity blockEntity = level.getBlockEntity(frontBlock());
            if (!(blockEntity instanceof Container container)) return 0;

            String normalized = destination == null ? "" : destination.toLowerCase(Locale.ROOT);
            int moved = 0;
            if (normalized.equals("r")) {
                for (int slot = 0; slot < container.getContainerSize(); slot++) {
                    ItemStack fromStorage = container.getItem(slot);
                    if (!matches(fromStorage, itemName)) continue;
                    int before = fromStorage.getCount();
                    ItemStack remainder = insertIntoRobot(fromStorage.copy());
                    int accepted = before - remainder.getCount();
                    if (accepted > 0) {
                        container.removeItem(slot, accepted);
                        moved += accepted;
                    }
                }
            } else if (normalized.equals("s")) {
                for (int slot = 0; slot < robot.getRobotInventory().size(); slot++) {
                    ItemStack fromRobot = robot.getRobotInventory().get(slot);
                    if (!matches(fromRobot, itemName)) continue;
                    ItemStack remainder = insertIntoContainer(container, fromRobot.copy());
                    int accepted = fromRobot.getCount() - remainder.getCount();
                    if (accepted > 0) {
                        fromRobot.shrink(accepted);
                        if (fromRobot.isEmpty()) robot.getRobotInventory().set(slot, ItemStack.EMPTY);
                        moved += accepted;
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

    private BlockPos frontBlock() {
        return robot.blockPosition().relative(robot.getDirection());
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

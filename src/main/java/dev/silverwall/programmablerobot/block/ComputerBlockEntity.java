package dev.silverwall.programmablerobot.block;

import dev.silverwall.programmablerobot.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

public final class ComputerBlockEntity extends BlockEntity {
    public static final String DEFAULT_PROGRAM = """
            # Programmable Robot - robot/main.py
            print("Robot connected. System ready.")

            # Available commands: open info.txt in this computer.
            """;

    public static final String INFO_TEXT = """
            PROGRAMMABLE ROBOT // HELP
            ===========================

            FILES
            robot/main.py   Main Python program. Editable, SAVE / RUN / STOP.
            info.txt        This help file. Read-only command reference.
            logs/latest.log Most recent robot output and Python errors. Read-only.

            ROBOT CONTROL
            move()                  Move forward one block.
            move("forward")         Move forward.
            move("back")            Move backward.
            move("left")            Move one block left.
            move("right")           Move one block right.
            move("north")           Move one block north.
            move("south")           Move one block south.
            move("east")            Move one block east.
            move("west")            Move one block west.
            move("up") / move("down") Move vertically if space is clear.

            look("north")           Face north, south, east, or west.
            break_block()           Break the block in front. Alias: mine().
            use()                   Interact with the block in front.
            surround()              Read adjacent blocks and 5 blocks ahead.
            jump()                  Jump up one block.
            jump("east")            Jump up and one block in that direction.
            coords()                Return {"x": ..., "y": ..., "z": ...}.

            INVENTORY
            inv()                   List the robot's inventory and hand.
            equip("minecraft:pickaxe") Equip a matching inventory item.
            drop()                  Drop the stack in the robot's hand.
            drop("minecraft:stone", 8) Drop up to 8 matching items.
            transfer("minecraft:stone", "r") Chest -> robot.
            transfer("minecraft:stone", "s") Robot -> chest.

            IDENTITY & OUTPUT
            name("Rover")           Change the robot's displayed name.
            name()                  Read the current name.
            print("Hello")          Send a message to chat (like /say).
            say("Hello")            Same as print().
            log("message")          Add a line to logs/latest.log and server log.
            sleep(0.2)              Pause the script for 0.2 seconds.

            PYTHON
            This is real Python: imports, variables, functions, if/else,
            for, while, lists, dictionaries, and standard Python syntax work.
            Add sleep(0.1) inside long loops so the worker can be stopped.

            EXAMPLE
            for step in range(3):
                print("Moving", step)
                move("forward")
                sleep(0.2)

            name("Rover")
            print(coords())
            """;

    private String mainPy = DEFAULT_PROGRAM;
    private String logs = "Programmable Robot log started.\n";

    public ComputerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.COMPUTER, pos, state);
    }

    public String getMainPy() {
        return mainPy;
    }

    public String getLogs() {
        return logs;
    }

    public void appendLog(String line) {
        String safeLine = line == null ? "" : line.substring(0, Math.min(line.length(), 2_000));
        String next = logs + safeLine + "\n";
        logs = trimLog(next, 30_000);
        setChanged();
    }

    public void setMainPy(String source) {
        if (source == null) {
            source = "";
        }
        this.mainPy = source.substring(0, Math.min(source.length(), 32_768));
        setChanged();
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    private static String trimLog(String value, int maxLength) {
        if (value.length() <= maxLength) return value;
        int start = value.length() - maxLength;
        int newline = value.indexOf('\n', start);
        return value.substring(newline >= 0 ? newline + 1 : start);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putString("main_py", mainPy);
        output.putString("robot_logs", logs);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        mainPy = input.getStringOr("main_py", DEFAULT_PROGRAM);
        logs = input.getStringOr("robot_logs", "Programmable Robot log started.\n");
    }
}

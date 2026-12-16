# Programmable Robot

A Fabric mod for **Minecraft 26.4** and **Fabric Loader 0.20.1**. It adds a computer block, a persistent robot entity, and an embedded Python runtime.

## Current prototype

- **Computer:** right-click to open a dark terminal-style file explorer/editor with Python line numbers, live syntax checks, and runtime error highlighting.
- **Computer files:** `robot/main.py` (editable), `info.txt` (command reference), and `logs/latest.log` (robot output and Python errors).
- **Robot:** a stationary entity registered as `programmable_robot:robot`. It can be summoned with `/summon programmable_robot:robot`.
- **Code storage:** the computer saves `main.py` in block entity data. A nearby robot receives the saved program; the robot also stores its own copy.
- **Robot item:** sneak + right-click to pick up. The item preserves the Python source, files, log contents, custom name, all 27 inventory slots, and the held item.
- **Equipped item:** the active `equip()` stack is rendered between the robot's right-hand grippers and follows the animated arm.
- **Python:** GraalPy is embedded. Scripts run away from the Minecraft tick thread; world actions are marshalled back to the server thread. Host class lookup, filesystem access, native access, and thread creation are disabled.

## Computer file explorer

Use the left-hand file buttons to select:

| File | Description |
| --- | --- |
| `robot/main.py` | Editable main program. SAVE, RUN and STOP work here. |
| `info.txt` | Built-in help file listing every robot command and examples. |
| `logs/latest.log` | Read-only log file showing Python `print()`, `log()`, and Python runtime errors. |

The robot keeps its recent log in entity data. When it is launched from a computer, messages are also copied to that computer's persistent `logs/latest.log` file. Log data is bounded to avoid unlimited world-save growth.

Python `print("hello")` sends a chat message to all players, similar to the Minecraft `/say` command, and writes the same line to the log. Python syntax is checked after each editor auto-save. Syntax and runtime errors are sent to the open computer editor with their source line highlighted in red; runtime exceptions also appear in the log with their line number.

## Python API

The API is available as global functions and as methods on `robot`:

| Function | Purpose |
| --- | --- |
| `move()` / `move("forward")` | Walk one block smoothly over several game ticks. Also accepts `back`, `left`, `right`, `north`, `south`, `east`, `west`. |
| `look("north")` / `look("north", -15)` | Face a cardinal direction and optionally set vertical aim; -90 looks down, +90 looks up. |
| `looking()` / `looking(3)` | Return the registry ID of the block or living entity along the sight ray, up to 5 blocks by default. |
| `hit()` | Attack the living entity under the sight ray, with a maximum reach of 5 blocks. |
| `break_block()` / `mine()` | Mine the block in front with visible crack stages. Mining time uses the held tool's Minecraft destroy speed. |
| `use()` | Interact with the nearest visible block or entity using the held item. Empty-hand container use returns a contents summary. |
| `use("minecraft:bone_meal")` | Use a matching item from the hand or inventory on the targeted block/entity; the stack remains in its original slot. |
| `fix_position()` | Try to center the robot on the block directly below it; respects collisions and returns whether it reached the center. |
| `place_block()` | Try to place the block item in the robot's hand against the block under its sight ray (up to 6 blocks). Returns whether placement succeeded. |
| `surround()` | Return a map summary for the six adjacent blocks and the five blocks in front. |
| `jump()` / `jump("east")` | Perform a physical jump and land again, optionally moving horizontally while jumping. |
| `coords()` | Return the robot's x/y/z coordinates. |
| `inv()` | Return the robot's inventory contents. |
| `equip("minecraft:iron_pickaxe")` | Move a matching inventory stack into the robot's hand. |
| `drop()` | Drop the stack in the robot's hand. |
| `drop("minecraft:cobblestone", 8)` | Drop up to 8 matching items from hand/inventory. |
| `transfer("minecraft:stone", "r")` | Transfer all matching items from the chest in front into the robot. |
| `transfer("minecraft:stone", "r", 64)` | Transfer up to 64 matching items from the chest into the robot. |
| `transfer("minecraft:stone", "s")` | Transfer all matching items from the robot into the chest in front. |
| `transfer("minecraft:stone", "s", 64)` | Transfer up to 64 matching items from the robot into the chest. |
| `name("Rover")` | Set the robot's visible custom name. |
| `name()` | Read the current robot name. |
| `print("Hello")` / `say("Hello")` | Broadcast a chat message like `/say` and add it to the log. |
| `log("message")` | Write a log entry to `logs/latest.log` and the server log. |
| `sleep(0.2)` | Pause the Python worker for the given seconds (maximum 30 seconds per call). |

Python's `break` is a reserved keyword, so the block-breaking function is called `break_block()` (alias `mine()`). Robot walking and jumping now advance over multiple server ticks instead of changing the entity position instantly. The robot uses collision-aware movement and gravity, and block mining displays the normal progressive crack overlay. The held tool affects the mining rate. `fix_position()` recenters the robot on its supporting block, and `place_block()` places a held block item against the block under its sight ray. `use()` can interact with entities as well as blocks, while `use(item)` temporarily uses a matching item from the robot's inventory without moving it out of its original slot.

Standard Python syntax such as `import math`, functions, `for`, `while`, lists, dictionaries, and conditionals is supported. Add `sleep(0.1)` inside long loops so the worker can be stopped.

Example:

```python
import math

name("Rover")
print("Hello! Starting patrol.")

for step in range(3):
    print("Moving", step)
    move("forward")
    sleep(0.2)

look("north", -15)

# Read the block or entity directly in front of the robot.
if looking() == "minecraft:diamond_ore":
    print("Diamond detected!")
    break_block()
else:
    move("forward")

log(coords())
```

## Build

GitHub Actions builds against Java 25 and Gradle 9.8, packages GraalPy into the distributable jar, and uploads the artifact **Programmable-Robot-Minecraft-26.4**.

For a local build, install Java 25 and Gradle 9.8, then run:

```sh
gradle build
```

The distributable mod jar is created in `build/libs/`.

## Models and animation

The robot uses its Blockbench model with UV offsets corrected for the torso and a right-hand attachment point for equipped items, alongside its animated walking and mining arm animations. See `assets/programmable_robot/blockbench/README.md` for the prepared Blockbench replacement workflow. The robot model layer and texture lookup are kept separate from server-side behaviour and Python runtime.

# Programmable Robot

A Fabric mod for **Minecraft 26.4** and **Fabric Loader 0.20.1**. It adds a computer block, a persistent robot entity, and an embedded Python runtime.

## Current prototype

- **Computer:** right-click to open a dark terminal-style file explorer/editor.
- **Computer files:** `robot/main.py` (editable), `info.txt` (command reference), and `logs/latest.log` (robot output and Python errors).
- **Robot:** a stationary entity registered as `programmable_robot:robot`. It can be summoned with `/summon programmable_robot:robot`.
- **Code storage:** the computer saves `main.py` in block entity data. A nearby robot receives the saved program; the robot also stores its own copy.
- **Robot item:** sneak + right-click to pick up. The item preserves the Python source, log contents, and custom robot name.
- **Python:** GraalPy is embedded. Scripts run away from the Minecraft tick thread; world actions are marshalled back to the server thread. Host class lookup, filesystem access, native access, and thread creation are disabled.

## Computer file explorer

Use the left-hand file buttons to select:

| File | Description |
| --- | --- |
| `robot/main.py` | Editable main program. SAVE, RUN and STOP work here. |
| `info.txt` | Built-in help file listing every robot command and examples. |
| `logs/latest.log` | Read-only log file showing Python `print()`, `log()`, and Python runtime errors. |

The robot keeps its recent log in entity data. When it is launched from a computer, messages are also copied to that computer's persistent `logs/latest.log` file. Log data is bounded to avoid unlimited world-save growth.

Python `print("hello")` sends a chat message to all players, similar to the Minecraft `/say` command, and writes the same line to the log. Python exceptions are saved as `[ERROR]` log entries and reflected in the computer status.

## Python API

The API is available as global functions and as methods on `robot`:

| Function | Purpose |
| --- | --- |
| `move()` / `move("forward")` | Move one block. Also accepts `back`, `left`, `right`, `north`, `south`, `east`, `west`, `up`, `down`. |
| `look("north")` | Face a cardinal direction. |
| `break_block()` / `mine()` | Break the block directly in front and drop its block item. |
| `use()` | Interact with the block in front using the robot's held item. For containers it returns a contents summary. |
| `surround()` | Return a map summary for the six adjacent blocks and the five blocks in front. |
| `jump()` / `jump("east")` | Jump one block up, optionally moving one block in the chosen direction. |
| `coords()` | Return the robot's x/y/z coordinates. |
| `inv()` | Return the robot's inventory contents. |
| `equip("minecraft:iron_pickaxe")` | Move a matching inventory stack into the robot's hand. |
| `drop()` | Drop the stack in the robot's hand. |
| `drop("minecraft:cobblestone", 8)` | Drop up to 8 matching items from hand/inventory. |
| `transfer("minecraft:stone", "r")` | Transfer matching items from the chest in front into the robot. |
| `transfer("minecraft:stone", "s")` | Transfer matching items from the robot into the chest in front. |
| `name("Rover")` | Set the robot's visible custom name. |
| `name()` | Read the current robot name. |
| `print("Hello")` / `say("Hello")` | Broadcast a chat message like `/say` and add it to the log. |
| `log("message")` | Write a log entry to `logs/latest.log` and the server log. |
| `sleep(0.2)` | Pause the Python worker for the given seconds (maximum 30 seconds per call). |

Python's `break` is a reserved keyword, so the block-breaking function is called `break_block()` (alias `mine()`).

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

look("north")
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

The robot and computer use placeholder assets. See `assets/programmable_robot/blockbench/README.md` for the prepared Blockbench replacement workflow. The robot model layer and texture lookup are kept separate from server-side behaviour and Python runtime.

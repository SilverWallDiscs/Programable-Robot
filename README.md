# Programmable Robot

A Fabric mod for **Minecraft 26.4** and **Fabric Loader 0.20.1**. It adds a computer block, a persistent robot entity, and an embedded Python runtime.

## Current prototype

- **Computer:** right-click the block to open a dark terminal-style file explorer/editor. The project tree contains `robot/main.py`.
- **Robot:** a stationary entity registered as `programmable_robot:robot`. It can be summoned with `/summon programmable_robot:robot`.
- **Code storage:** the computer saves `main.py` in its block entity data. A nearby robot receives the saved program; the robot also stores its own copy, so it keeps the program when the computer is removed.
- **Robot item:** sneak + right-click the robot to pick it up. Its `main.py` is copied into the item data. Place it with the item, then right-click the entity to start or stop it.
- **Python:** GraalPy is embedded in the mod. The script runs away from the Minecraft tick thread; every world action is marshalled back to the server thread. The context has no host-class lookup, filesystem access, native access, or thread creation.

## Python API

The API is available as global functions and as methods on `robot`:

| Function | Purpose |
| --- | --- |
| `move("forward")` | Move one block. Also accepts `back`, `left`, `right`, `north`, `south`, `east`, `west`, `up`, `down`. |
| `look("north")` | Face a cardinal direction. |
| `break_block()` / `mine()` | Break the block directly in front and drop its block item. |
| `use()` | Interact with the block in front using the robot's held item. For containers it returns a contents summary. |
| `surround()` | Return a map summary for the six adjacent blocks and the five blocks in front. |
| `jump()` / `jump("east")` | Jump one block up, optionally moving one block in the chosen horizontal direction. |
| `coords()` | Return the robot's x/y/z coordinates. |
| `inv()` | Return the robot's inventory contents. |
| `equip("minecraft:iron_pickaxe")` | Move a matching inventory stack into the robot's hand. |
| `drop()` to drop the held stack, or `drop("minecraft:cobblestone", 8)` to drop a named stack | Drop items from the robot's inventory or hand. |
| `transfer("minecraft:stone", "r")` | Transfer matching items from the chest in front into the robot. |
| `transfer("minecraft:stone", "s")` | Transfer matching items from the robot into the chest in front. |
| `sleep(0.2)` | Pause the Python worker for the given number of seconds (maximum 30 seconds per call). |
| `log("message")` | Write a message to the server log. |

Python's `break` is a reserved keyword, so it cannot be used as a function name. Use `break_block()` or `mine()`.

Standard Python syntax such as `import math`, functions, `for`, `while`, lists, and conditionals is supported by the embedded interpreter. For a loop that should remain responsive, include `sleep(0.1)` or another delay.

Example:

```python
import math

for step in range(3):
    move("forward")
    sleep(0.2)

look("north")
log(coords())
```

## Build

The GitHub Actions workflow builds against Java 25 and Gradle 9.8, packages the mod with its embedded Python runtime, and uploads it as the artifact **Programmable-Robot-Minecraft-26.4**.

For a local build, install Java 25 and Gradle 9.8, then run:

```sh
gradle build
```

The distributable mod jar is created in `build/libs/`.

## Models and animation

The robot and computer use placeholder assets. See `assets/programmable_robot/blockbench/README.md` for the prepared Blockbench replacement workflow. The robot model layer and texture lookup are kept separate from its server-side behaviour and Python runtime.

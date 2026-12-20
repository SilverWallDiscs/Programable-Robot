# Programmable Robot

> **Version 3.7.0 — in development** · [Roadmap](docs/flow/ROADMAP.md) · [Versioning policy](VERSIONING.md) · [Changelog](CHANGELOG.md)

A Fabric mod for **Minecraft 26.4** and **Fabric Loader 0.20.1**. It adds a computer block, a persistent robot entity, and an embedded Python runtime.

## Current prototype

- **Fleet Manager:** named robot groups, battery/upgrade roles and server-validated batch workflow assignment with leases and duplicate-delivery protection.

- **Computer:** right-click to open a dark terminal-style file explorer/editor with Python line numbers, live syntax checks, and runtime error highlighting.
- **Computer:** stores only the built-in `config/info.txt` help file. Robots within 3 blocks appear as separate named folders in the explorer.
- **Robot:** a stationary entity registered as `programmable_robot:robot`. It can be summoned with `/summon programmable_robot:robot` and receives a generated name such as `jfwe-botlin-4923`.
- **Code storage:** every robot owns its own `main.rflow`, `main.py`, `modules/`, `config/`, and `logs/`. Its files remain with the robot when it walks away from a computer.
- **Robot item:** sneak + right-click to pick up. The item preserves the Python source, files, folders, log contents, custom name, all 27 inventory slots, and the held item.
- **Equipped item:** the active `equip()` stack is rendered between the robot's right-hand grippers and follows the animated arm.
- **Python:** GraalPy is embedded. Scripts run away from the Minecraft tick thread; world actions are marshalled back to the server thread. Host class lookup, filesystem access, native access, and thread creation are disabled.

## Computer file explorer

Use the left-hand file buttons to select:

| File | Description |
| --- | --- |
| `config/info.txt` | Built-in, read-only computer help file. |
| `robot-name/main.rflow` | Optional default visual workflow. The main RUN button prefers this file when it exists. |
| `robot-name/main.py` | Independent editable Python program. Use Run Python to execute it explicitly when a main workflow exists. |
| `robot-name/modules/*.rflow` and `modules/*.py` | Reusable Flow subworkflows and Python imports coexist as separate files; neither format overwrites the other. |
| `robot-name/modules/` and `robot-name/config/` | Independent folders belonging to that robot. |
| `robot-name/logs/latest.log` | Read-only log for that specific robot, including Python `print()` output and errors. |

The explorer updates as robots enter or leave the 3-block range. A robot's files and folders are stored on that robot, not on the computer. Multiple robots can therefore be programmed independently. The name returned by `name("Mochi")` also becomes the displayed folder name; the UUID is used internally so renaming never loses a workspace.

Python `print("hello")` writes only to that robot's `logs/latest.log`, not to chat. Use `say("hello")` when a script explicitly needs to broadcast a chat message. Python syntax is checked after each editor auto-save. Syntax and runtime errors are sent to the open computer editor with their source line highlighted in red; runtime exceptions also appear in that robot's log.

## Robot fleet management

See [RobOS Fleet Management](docs/robos/fleet-management.md) for groups, roles, batch workflow assignment and lease behavior. Phase 14 adds crafting, named GPS markers, saved routes and bounded action recovery. See [Expanded Robot Capabilities](docs/robos/expanded-capabilities.md) for API examples and limits.

## RobOS Flow templates

Right-click an empty area inside a robot workspace or folder and choose **New workflow from template…**. Select a patrol, mining, farming, inventory-return, coordinate-route or recharge template, choose a new .rflow filename, and it opens in RobOS Flow after creation. Templates are ordinary editable workflow documents; adjust directions, items, coordinates and upgrade requirements before running them.

Reusable subworkflows are normal editable `.rflow` files under each robot's `modules/` folder. Declare inputs with typed `in_name` variables and outputs with typed `out_name` variables, then call them using the Subworkflow node's exact `moduleName=workflowVariable` bindings. Nested calls are validated on the server before execution.

See [the Flow templates and modules guide](docs/flow/templates.md), [the node catalog](docs/flow/nodes.md), [the event automation guide](docs/flow/automation.md), [the live debugger guide](docs/flow/live-debugging.md), and [the RobOS Flow roadmap](docs/flow/ROADMAP.md).

## Main program: Flow and Python

Each robot keeps an independent main.rflow and main.py. When root-level main.rflow exists, the main Run Flow action launches that graph by default. If it does not exist, Run falls back to main.py. An empty or invalid main.rflow is an error, not a reason to silently fall back.

The Python source is never overwritten by generated Flow code. When both entry points exist, the Computer window offers Run Flow and Run .py so Python can still be launched explicitly. To make a template the default, create it in the robot root with the exact filename main.rflow.

Python imports continue to load modules/name.py; Flow Subworkflow nodes load modules/name.rflow. Both can coexist in the same folder, even with the same base name. The two systems do not rewrite or convert each other's source files. See the [main workflow guide](docs/flow/templates.md#main-program-and-entry-point-policy) and the in-computer Tutorial 10.

A running script or workflow owns the robot. Stasis Pod remote piloting is disabled until the program is stopped, and launching a new program is rejected while manual piloting is active.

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
| `inv("minecraft:stone")` | Return the total count of that item in inventory and hand. Use it in `range(inv("minecraft:stone"))`. |
| `has("minecraft:stone")` / `has_item("minecraft:stone")` | Return `True` when the robot owns at least one matching item. |
| `has_items()` / `has()` | Return `True` when the hand or inventory contains anything. |
| `equip("minecraft:iron_pickaxe")` | Move a matching inventory stack into the robot's hand. |
| `drop()` | Throw the held stack in the direction the robot is facing, with a 2-second pickup delay. |
| `drop("minecraft:cobblestone", 8)` | Throw up to 8 matching items from hand/inventory. |
| `transfer("minecraft:stone", "r")` | Transfer all matching items from the chest in front into the robot. |
| `transfer("minecraft:stone", "r", 64)` | Transfer up to 64 matching items from the chest into the robot. |
| `transfer("minecraft:stone", "s")` | Transfer all matching items from the robot into the chest in front. |
| `transfer("minecraft:stone", "s", 64)` | Transfer up to 64 matching items from the robot into the chest. |
| `craft("minecraft:oak_planks", 4)` | Craft up to four times using the registered 3×3 crafting recipe; inputs and container remainders are preserved if the output cannot fit. |
| `gps_mark("base")` / `gps_get("base")` | Save or read a named block coordinate marker, including its dimension. |
| `route_begin("patrol")` / `route_add("patrol")` | Start a saved route and append the robot’s current position. |
| `route_follow("patrol", 30)` / `route_clear("patrol")` | Follow a same-dimension horizontal route with safe pathfinding and a per-step timeout, or delete it. |
| `retry_action("move", "forward", 3, 10)` | Retry one allowlisted action up to five times with a 1–60 second timeout per attempt. |
| `recover("stop")` / `recover("fix")` / `recover("home")` | Run a restricted robot recovery strategy. |
| `name("Rover")` | Set the robot's visible custom name. |
| `name()` | Read the current robot name. |
| `print("Hello")` | Write Python output to this robot's `logs/latest.log`, not chat. |
| `say("Hello")` | Explicitly broadcast a chat message. |
| `log("message")` | Write an informational entry to this robot's log. |
| `wget(url, "main.py")` | Download a public HTTPS text file into this robot's workspace. |
| `pastebin("PASTE_ID", "main.py")` | Download a Pastebin raw paste into this robot's workspace. |
| `sleep(0.2)` | Pause the Python worker for the given seconds (maximum 30 seconds per call). |

Online downloads are limited to public HTTPS URLs and 32 KB text files; local/private network addresses are blocked. Pastebin accepts a paste ID or a pastebin.com link. Downloads are stored in the target robot's own files.

Python's `break` is a reserved keyword, so the block-breaking function is called `break_block()` (alias `mine()`). Robot walking and jumping now advance over multiple server ticks instead of changing the entity position instantly. The robot uses collision-aware movement and gravity, and block mining displays the normal progressive crack overlay. The held tool affects the mining rate. `fix_position()` recenters the robot on its supporting block, and `place_block()` places a held block item against the block under its sight ray. `use()` can interact with entities as well as blocks, while `use(item)` temporarily uses a matching item from the robot's inventory without moving it out of its original slot.

Standard Python syntax such as `import math`, functions, `for`, `while`, lists, dictionaries, and conditionals is supported. Add `sleep(0.1)` inside long loops so the worker can be stopped.

Example:

```python
import math

name("Rover")
print("Hello! Starting patrol.")
print("Stone available:", inv("minecraft:stone"))
if has("minecraft:bone_meal"):
    print("Bone meal available")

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

Saved navigation data lives in each robot's `config/navigation.json`. Each robot supports up to 16 markers and eight routes; each route contains up to 32 points and stays in one dimension and one Y level. Safe route following stops on the first unreachable segment. The `craft()` API accepts a recipe ID and is limited to 16 craft operations per call; it uses the server's 3×3 crafting recipe data and does not automate furnaces or arbitrary workstation menus. See the RobOS Flow node catalog for Retry Action, Recover, GPS and Route nodes.

`retry_action()` accepts only `move`, `move_to`, `break`, `place`, `harvest`, `home`, `fix` or `use`. Use its Boolean result with an If node to route to a recovery action; Try/Catch remains available for exceptions. Attempt count and timeout are capped by the API, even for Python callers.

## Build

GitHub Actions builds against Java 25 and Gradle 9.8, packages GraalPy into the distributable jar, and uploads the artifact **Programmable-Robot-Minecraft-26.4**.

For a local build, install Java 25 and Gradle 9.8, then run:

```sh
gradle build
```

The distributable mod jar is created in `build/libs/`.

## Models and animation

The robot uses its Blockbench model with UV offsets corrected for the torso and a right-hand attachment point for equipped items, alongside its animated walking and mining arm animations. See `assets/programmable_robot/blockbench/README.md` for the prepared Blockbench replacement workflow. The robot model layer and texture lookup are kept separate from server-side behaviour and Python runtime.

### Controller Station model assets

The full Stasis Pod/Controller Station geometry is stored in
`assets/programmable_robot/blockbench_runtime/` and loaded by its custom block-entity
renderer. It is intentionally kept outside `models/`, because the capsule spans multiple
blocks and its coordinates exceed the bounds accepted by vanilla cuboid models.
The vanilla block models are safe anchors; the inventory model is uniformly fitted
to the normal 0–16 model bounds while retaining the source UVs and rotations.


## Event automation

Each robot has an editable `config/automation.json`. It can launch its saved main program on server-session startup, a repeating timer, a low-battery threshold crossing, charging transitions, redstone edges, or nearby entity/block sensor transitions. Automation is off by default. Per-robot cooldowns, hourly quotas and a four-event coalescing queue prevent event storms; timer deadlines and trigger state persist with the robot. See [the event automation guide](docs/flow/automation.md).


## Advanced Flow debugger

RobOS Flow supports per-workflow breakpoints saved in each robot's config/debug.json, Pause, Resume and Step controls, a bounded variable watch panel and a 24-event execution history. Pausing occurs at a node boundary on the Python worker thread, not on the Minecraft server tick. The watch panel omits variables whose names look like passwords, tokens, secrets or credentials. Debug controls are checked server-side against the selected robot and workflow. See [the live debugger guide](docs/flow/live-debugging.md).

## RobOS Task Manager

Open **Task Manager** from the RobOS desktop or Start menu to inspect accessible robot processes, active workflow/Python files, current node, runtime, battery, queue position, recent logs and errors. Stop, restart or open a robot's current program from the same window.

The runtime uses two workers and a queue for up to 32 pending robot runs. Syntax checks run separately so autosave validation does not consume execution slots. All actions are checked again on the server. See [the Task Manager guide](docs/robos/task-manager.md).

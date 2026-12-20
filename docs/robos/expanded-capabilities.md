# Expanded robot capabilities

Phase 14 adds recipe crafting, per-robot navigation data and bounded action recovery.

## Crafting

The Python API accepts a recipe identifier, not an output item identifier:

```python
crafted = craft("minecraft:oak_planks", 4)
print("Craft operations:", crafted)
```

A call performs at most 16 craft operations. It uses the server's registered 3×3 crafting recipes and takes ingredients from the robot's inventory and hand. Before committing an attempt, RobOS simulates ingredient use, recipe remainders (such as buckets) and output insertion against a copy of the robot's storage. If any resulting stack cannot fit, that attempt is not committed and its ingredients remain untouched.

The existing `transfer(item, "r"|"s", amount)` API continues to pull from or push to the container in front of the robot. Furnace, smoker, blast-furnace, smithing and other custom workstation interfaces are not automated by this phase; those use different processing/input APIs and are not treated as ordinary 3×3 crafting recipes.

## GPS markers

Markers are stored in the robot's own `config/navigation.json` file and contain an absolute block position plus the dimension identifier.

```python
gps_mark("base")
print(gps_get("base"))   # JSON text, or null if missing
print(gps_list())        # list of marker names
```

Each robot can store up to 16 markers. Names are case-sensitive and limited to 1–32 letters, digits, underscores or hyphens. Coordinates are validated before saving. Markers can exist in different dimensions; they are not implicitly followed or teleported to.

## Saved routes

A route captures the robot's current position as its first point. Move the robot to each next waypoint, then append that position:

```python
route_begin("patrol")
move_to(8, 64, 0)
route_add("patrol")
move_to(8, 64, 8)
route_add("patrol")

print(route_list())
success = route_follow("patrol", 30)
if not success:
    recover("fix")
```

There are at most eight named routes per robot, each with up to 32 points. Every point must remain in the route's original dimension and the route must stay on one Y level. Route following uses the existing collision-aware safe-path search for each waypoint; each segment is limited to the existing 64-block movement range and stops at the first unreachable point. Timeout is clamped to 1–60 seconds per movement action. Use `route_clear("patrol")` to delete one route.

## Retry and recovery

Retry accepts only a fixed action allowlist. It does not execute arbitrary Python, shell commands or user-supplied command strings.

```python
ok = retry_action("move", "forward", 3, 10)
if not ok:
    recover("stop")
```

Allowed actions are `move`, `move_to`, `break`, `place`, `harvest`, `home`, `fix` and `use`. The `move_to` argument uses `"x,y,z"`, for example:

```python
ok = retry_action("move_to", "120,64,-32", 3, 20)
```

Attempts are clamped to 1–5 and each action timeout to 1–60 seconds. There is a short pause between attempts. The Boolean result should be connected to an If node or checked in Python so the program can choose a recovery path.

Available recovery strategies:

- `recover("stop")` cancels the current robot action, stops wandering and disables an active jetpack.
- `recover("fix")` attempts to center the robot on its supporting block.
- `recover("home")` uses the existing charging-station search and requires the HOME_BEACON upgrade.

The Flow editor exposes Craft, Retry Action, Recover, GPS Mark, GPS Get, Route Begin, Route Add, Route Follow and Route Clear nodes. Move To and Route Follow also expose bounded timeouts. Results can be stored in workflow variables and used by If nodes.

## Server authority and current limits

These operations run through the existing authorized robot-program execution path; they do not grant additional player permissions or bypass robot access checks. World and inventory changes are performed through the server-side Robot API.

Build-from-blueprint remains deliberately unavailable. It will require a block allowlist, integration with protection/claim systems and a reliable rollback model before any blueprint placement API is exposed.

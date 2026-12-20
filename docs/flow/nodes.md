# RobOS Flow node catalog

> Generated from FlowNodeRegistry. Edit the node definition classes, then run generateFlowNodeDocs.

Built-in action and sensor nodes are bound to methods exposed by RobotApi; required upgrade gates are listed per node.

| ID | Category | Node | Ports | Parameters | Required upgrades | Compiler key |
|---|---|---|---|---|---|---|
|START|Triggers|Start|OUT Next [FLOW]|Label [STRING] default: Program starts|None|legacy.start|
|DOWN|Movement|Move down|IN In [FLOW, required]; OUT Next [FLOW]|Result variable [STRING]|jetpack|api.boolean.down|
|JETPACK|Movement|Jetpack|IN In [FLOW, required]; OUT Next [FLOW]|Enabled [BOOLEAN] required default: true; Result variable [STRING]|jetpack|api.boolean.jetpack|
|JUMP|Movement|Jump|IN In [FLOW, required]; OUT Next [FLOW]|Direction [STRING]; Result variable [STRING]|None|api.boolean.jump|
|MOVE|Movement|Move|IN In [FLOW, required]; OUT Next [FLOW]|Direction [DIRECTION] required default: forward options: forward/backward/left/right/north/south/east/west|None|legacy.move|
|MOVE_TO|Movement|Move to position|IN In [FLOW, required]; OUT Next [FLOW]|X [INTEGER] required default: 0; Y [INTEGER] required default: 64; Z [INTEGER] required default: 0; Timeout (seconds) [INTEGER] required default: 30; Result variable [STRING]|None|api.boolean.move_to|
|ROUTE_ADD|Movement|Add route point|IN In [FLOW, required]; OUT Next [FLOW]|Route name [STRING] required default: patrol; Result variable [STRING]|None|api.boolean.route_add|
|ROUTE_BEGIN|Movement|Start saved route|IN In [FLOW, required]; OUT Next [FLOW]|Route name [STRING] required default: patrol; Result variable [STRING]|None|api.boolean.route_begin|
|ROUTE_CLEAR|Movement|Delete saved route|IN In [FLOW, required]; OUT Next [FLOW]|Route name [STRING] required default: patrol; Result variable [STRING]|None|api.boolean.route_clear|
|ROUTE_FOLLOW|Movement|Follow saved route|IN In [FLOW, required]; OUT Next [FLOW]|Route name [STRING] required default: patrol; Timeout per step (seconds) [INTEGER] required default: 30; Result variable [STRING]|None|api.boolean.route_follow|
|UP|Movement|Move up|IN In [FLOW, required]; OUT Next [FLOW]|Result variable [STRING]|jetpack|api.boolean.up|
|WALK_FORCE|Movement|Force walk|IN In [FLOW, required]; OUT Next [FLOW]|Direction [DIRECTION] required default: forward options: forward/backward/left/right/north/south/east/west; Result variable [STRING]|None|api.boolean.walk_force|
|BREAK|Actions|Break block|IN In [FLOW, required]; OUT Next [FLOW]|None|None|legacy.break_block|
|CRAFT|Actions|Craft recipe|IN In [FLOW, required]; OUT Next [FLOW]|Recipe ID [STRING] required default: minecraft:oak_planks; Crafts [INTEGER] required default: 1; Result variable [STRING]|None|api.integer.craft|
|DANCE|Actions|Dance|IN In [FLOW, required]; OUT Next [FLOW]|None|None|api.void.dance|
|DROP|Actions|Drop items|IN In [FLOW, required]; OUT Next [FLOW]|Item [ITEM_ID]; Amount [INTEGER] required default: 64; Result variable [STRING]|None|api.integer.drop|
|EQUIP|Actions|Equip item|IN In [FLOW, required]; OUT Next [FLOW]|Item [ITEM_ID] required default: minecraft:stone; Result variable [STRING]|None|api.boolean.equip|
|FIX_POSITION|Actions|Fix position|IN In [FLOW, required]; OUT Next [FLOW]|Result variable [STRING]|None|api.boolean.fix_position|
|HARVEST|Actions|Harvest crop|IN In [FLOW, required]; OUT Next [FLOW]|Result variable [STRING]|farming_module|api.boolean.harvest|
|HIT|Actions|Hit entity|IN In [FLOW, required]; OUT Next [FLOW]|Result variable [STRING]|None|api.boolean.hit|
|HOME|Actions|Return to charging station|IN In [FLOW, required]; OUT Next [FLOW]|Result variable [STRING]|home_beacon|api.boolean.home|
|LOOK|Actions|Look|IN In [FLOW, required]; OUT Next [FLOW]|Direction [DIRECTION] required default: north options: north/east/south/west|None|legacy.look|
|PLACE_BLOCK|Actions|Place block|IN In [FLOW, required]; OUT Next [FLOW]|Result variable [STRING]|None|api.boolean.place_block|
|PLANT|Actions|Plant seed|IN In [FLOW, required]; OUT Next [FLOW]|Seed item [ITEM_ID] required default: minecraft:wheat_seeds; Result variable [STRING]|farming_module|api.boolean.plant|
|RECOVER|Actions|Recover robot|IN In [FLOW, required]; OUT Next [FLOW]|Strategy [ENUM] required default: stop options: stop/fix/home; Result variable [STRING]|None|api.boolean.recover|
|RETRY_ACTION|Actions|Retry action|IN In [FLOW, required]; OUT Next [FLOW]|Action [ENUM] required default: move options: move/move_to/break/place/harvest/home/fix/use; Argument [STRING]; Maximum attempts [INTEGER] required default: 3; Timeout per attempt (seconds) [INTEGER] required default: 10; Result variable [STRING]|None|api.boolean.retry_action|
|SIT|Actions|Sit|IN In [FLOW, required]; OUT Next [FLOW]|None|None|api.void.sit|
|STOP_WANDER|Actions|Stop wandering|IN In [FLOW, required]; OUT Next [FLOW]|None|None|api.void.stop_wander|
|TRANSFER|Actions|Transfer items|IN In [FLOW, required]; OUT Next [FLOW]|Item [ITEM_ID] required default: minecraft:cobblestone; Direction [ENUM] required default: r options: r/s; Amount [INTEGER] required default: 64; Result variable [STRING]|None|api.integer.transfer|
|USE|Actions|Use|IN In [FLOW, required]; OUT Next [FLOW]|None|None|legacy.use|
|USE_ITEM|Actions|Use inventory item|IN In [FLOW, required]; OUT Next [FLOW]|Item [ITEM_ID] required default: minecraft:bone_meal; Result variable [STRING]|None|api.string.use_item|
|WANDER|Actions|Wander|IN In [FLOW, required]; OUT Next [FLOW]|Seconds [INTEGER] required default: 0|None|api.void.wander|
|BATTERY|Sensors|Read battery|IN In [FLOW, required]; OUT Next [FLOW]|Result variable [STRING]|None|api.integer.battery|
|CAN_MOVE|Sensors|Can move|IN In [FLOW, required]; OUT Next [FLOW]|Direction [DIRECTION] required default: forward options: forward/backward/left/right/north/south/east/west; Result variable [STRING]|None|api.boolean.can_move|
|COORDS|Sensors|Read coordinates|IN In [FLOW, required]; OUT Next [FLOW]|Result variable [STRING]|None|api.dict.coords|
|COUNT_ITEM|Sensors|Count item|IN In [FLOW, required]; OUT Next [FLOW]|Item [ITEM_ID] required default: minecraft:cobblestone; Result variable [STRING]|None|api.integer.count_item|
|DETECT|Sensors|Detect block|IN In [FLOW, required]; OUT Next [FLOW]|Direction [DIRECTION] required default: front options: front/back/left/right/up/down/north/south/east/west; Result variable [STRING]|None|api.string.detect|
|GPS_GET|Sensors|Read GPS marker|IN In [FLOW, required]; OUT Next [FLOW]|Marker name [STRING] required default: base; Result variable [STRING]|None|api.string.gps_get|
|GPS_MARK|Sensors|Save GPS marker|IN In [FLOW, required]; OUT Next [FLOW]|Marker name [STRING] required default: base; Result variable [STRING]|None|api.boolean.gps_mark|
|HAS_ITEM|Sensors|Has item|IN In [FLOW, required]; OUT Next [FLOW]|Item [ITEM_ID] required default: minecraft:cobblestone; Result variable [STRING]|None|api.boolean.has_item|
|HAS_ITEMS|Sensors|Has any items|IN In [FLOW, required]; OUT Next [FLOW]|Result variable [STRING]|None|api.boolean.has_items|
|INSPECT|Sensors|Inspect block|IN In [FLOW, required]; OUT Next [FLOW]|Direction [DIRECTION] required default: front options: front/back/left/right/up/down/north/south/east/west; Result variable [STRING]|None|api.dict.inspect|
|INVENTORY|Sensors|Read inventory|IN In [FLOW, required]; OUT Next [FLOW]|Result variable [STRING]|None|api.list.inventory|
|IS_CHARGING|Sensors|Is charging|IN In [FLOW, required]; OUT Next [FLOW]|Result variable [STRING]|None|api.boolean.is_charging|
|LOOKING|Sensors|Look at target|IN In [FLOW, required]; OUT Next [FLOW]|Distance [INTEGER] required default: 5; Result variable [STRING]|None|api.string.looking|
|SCAN_BLOCKS|Sensors|Scan blocks|IN In [FLOW, required]; OUT Next [FLOW]|Block ID [BLOCK_ID] required default: minecraft:stone; Radius [INTEGER] required default: 16; Result variable [STRING]|scanner|api.list.scan_blocks|
|SCAN_ENTITIES|Sensors|Scan entities|IN In [FLOW, required]; OUT Next [FLOW]|Radius [INTEGER] required default: 16; Result variable [STRING]|None|api.list.scan_entities|
|SURROUND|Sensors|Read surroundings|IN In [FLOW, required]; OUT Next [FLOW]|Result variable [STRING]|None|api.dict.surround|
|FOR|Flow control|Repeat|IN In [FLOW, required]; IN Continue [FLOW]; OUT Body [FLOW]; OUT Done [FLOW]|Iterations [INTEGER] required default: 10|None|control.for|
|IF|Flow control|If / else|IN In [FLOW, required]; OUT True [FLOW]; OUT False [FLOW]|Condition [STRING] required default: True|None|control.if|
|IF_MERGE|Flow control|Merge branches|IN True [FLOW, required]; IN False [FLOW]; OUT Next [FLOW]|None|None|control.if_merge|
|LOOP_END|Flow control|Loop end|IN In [FLOW, required]; OUT Continue [FLOW]|None|None|control.loop_end|
|SUBWORKFLOW|Flow control|Subworkflow|IN In [FLOW, required]; OUT Next [FLOW]|Module path [STRING] required default: modules/example.rflow; Input bindings [STRING]; Output bindings [STRING]|None|module.call|
|TRY|Flow control|Try / catch|IN In [FLOW, required]; OUT Try [FLOW]; OUT Catch [FLOW]; OUT Finally [FLOW]|None|None|control.try|
|TRY_MERGE|Flow control|Merge try paths|IN Try [FLOW, required]; IN Catch [FLOW]; IN Finally [FLOW]; OUT Next [FLOW]|None|None|control.try_merge|
|WAIT|Flow control|Wait|IN In [FLOW, required]; OUT Next [FLOW]|Seconds [DURATION_SECONDS] required default: 1.0|None|legacy.wait|
|WHILE|Flow control|While|IN In [FLOW, required]; IN Continue [FLOW]; OUT Body [FLOW]; OUT Done [FLOW]|Condition [STRING] required default: False|None|control.while|
|SET|Data|Set variable|IN In [FLOW, required]; OUT Next [FLOW]|Variable [STRING] required default: counter; Value [STRING] required default: 0|None|data.set_variable|
|LOG|System|Write log|IN In [FLOW, required]; OUT Next [FLOW]|Message [STRING] required default: RobOS log entry|None|api.void.log|
|PASTEBIN|System|Import Pastebin|IN In [FLOW, required]; OUT Next [FLOW]|Paste ID [STRING] required default: abc123; Destination path [STRING] required default: main.py; Result variable [STRING]|network_module|api.string.pastebin|
|RENAME|System|Rename robot|IN In [FLOW, required]; OUT Next [FLOW]|New name [STRING] required default: Robot; Result variable [STRING]|None|api.string.rename|
|SAY|System|Say|IN In [FLOW, required]; OUT Next [FLOW]|Message [STRING] required default: Hello from RobOS!|None|legacy.say|
|WGET|System|Download file|IN In [FLOW, required]; OUT Next [FLOW]|URL [STRING] required default: https://example.com/main.py; Destination path [STRING] required default: main.py; Result variable [STRING]|network_module|api.string.wget|

## Node descriptions

### START — Start

Entry point for a workflow.

**Tooltip:** Begins the workflow when its trigger fires.

**Icon key:** play

### DOWN — Move down

Requires the JETPACK upgrade and an enabled jetpack.

**Tooltip:** Uses down() after the Jetpack node has enabled vertical movement.

**Icon key:** arrow-down

### JETPACK — Jetpack

Enables or disables the robot jetpack.

**Tooltip:** Requires the JETPACK upgrade. The result is false if the action cannot be enabled.

**Icon key:** rocket

### JUMP — Jump

Makes the robot jump, optionally toward a cardinal direction.

**Tooltip:** Leave Direction empty to jump in place; otherwise use north, east, south or west.

**Icon key:** arrow-up-from-line

### MOVE — Move

Moves the robot one step in a horizontal direction.

**Tooltip:** The robot faces and walks in the selected relative or cardinal direction.

**Icon key:** move

### MOVE_TO — Move to position

Finds a safe path to integer world coordinates.

**Tooltip:** Uses move_to(x, y, z, timeout). Movement actions are cancelled when a step exceeds the configured 1–60 second timeout.

**Icon key:** map-pin

### ROUTE_ADD — Add route point

Appends the robot's current position to a saved route.

**Tooltip:** Route points must remain in the same dimension and horizontal Y level; consecutive duplicates are ignored.

**Icon key:** map-pin-plus

### ROUTE_BEGIN — Start saved route

Creates or replaces a route at the robot's current position.

**Tooltip:** Up to eight named routes can be stored per robot, each with up to 32 points.

**Icon key:** route

### ROUTE_CLEAR — Delete saved route

Deletes a saved route without deleting named GPS markers.

**Tooltip:** Returns false when the named route does not exist.

**Icon key:** route-off

### ROUTE_FOLLOW — Follow saved route

Follows a saved route with collision-aware movement.

**Tooltip:** The robot must be in the route's dimension; each path segment is subject to the existing 64-block safe-path limit and the configured timeout.

**Icon key:** route

### UP — Move up

Requires the JETPACK upgrade and an enabled jetpack.

**Tooltip:** Uses up() after the Jetpack node has enabled vertical movement.

**Icon key:** arrow-up

### WALK_FORCE — Force walk

Moves the robot with its forced walking action.

**Tooltip:** Uses walk_force(direction). Valid horizontal directions match Move.

**Icon key:** footprints

### BREAK — Break block

Starts mining the block in front of the robot.

**Tooltip:** Uses break_block() from the Robot API. Mining reach can depend on the LONG_ARM upgrade.

**Icon key:** pickaxe

### CRAFT — Craft recipe

Crafts a registered vanilla or datapack 3×3 crafting recipe from robot inventory and hand.

**Tooltip:** The node executes at most 16 craft operations. Inputs, container remainders and output are committed atomically only when all resulting stacks fit.

**Icon key:** hammer

### DANCE — Dance

Makes the robot dance.

**Tooltip:** Uses dance() to start the robot's dancing animation.

**Icon key:** music

### DROP — Drop items

Drops a matching item from the robot hand or inventory.

**Tooltip:** Leave Item empty to drop the entire held stack. Otherwise drops up to Amount matching items.

**Icon key:** package-open

### EQUIP — Equip item

Moves a matching item from inventory into the robot hand.

**Tooltip:** Uses equip(item). The previous hand stack is moved back into the selected inventory slot.

**Icon key:** hand

### FIX_POSITION — Fix position

Centers the robot on the block below its feet.

**Tooltip:** Uses fix_position() to correct small positional drift.

**Icon key:** locate-fixed

### HARVEST — Harvest crop

Harvests a mature crop in front of the robot.

**Tooltip:** Requires FARMING_MODULE. The API may replant a seed automatically after a successful harvest.

**Icon key:** wheat

### HIT — Hit entity

Attacks the living entity in front of the robot.

**Tooltip:** Uses hit(). LONG_ARM increases attack reach when installed; the upgrade is not required for the basic action.

**Icon key:** swords

### HOME — Return to charging station

Finds the nearest charging station and navigates to it.

**Tooltip:** Requires HOME_BEACON. Returns false when no reachable charging station is found.

**Icon key:** house

### LOOK — Look

Turns the robot to face a cardinal direction.

**Tooltip:** Accepts north, east, south or west and calls look(direction).

**Icon key:** compass

### PLACE_BLOCK — Place block

Places the block item currently held by the robot.

**Tooltip:** Uses place_block() and returns false when the hand is empty or placement fails.

**Icon key:** blocks

### PLANT — Plant seed

Plants a seed item on farmland in front of the robot.

**Tooltip:** Requires FARMING_MODULE and the selected seed item in the robot hand or inventory.

**Icon key:** sprout

### RECOVER — Recover robot

Runs one of the built-in stop, fix-position or return-home recovery strategies.

**Tooltip:** This node accepts only allowlisted strategies and does not execute arbitrary commands. Use it after a failed Retry Action or in a Try/Catch path.

**Icon key:** life-buoy

### RETRY_ACTION — Retry action

Retries one allowlisted robot action with bounded attempts and a per-attempt timeout.

**Tooltip:** Attempts are limited to 1–5 and timeout to 1–60 seconds. Store the Boolean result and branch to a recovery path with If when all attempts fail.

**Icon key:** repeat

### SIT — Sit

Makes the robot sit.

**Tooltip:** Uses sit() to start the robot's sitting animation.

**Icon key:** armchair

### STOP_WANDER — Stop wandering

Stops autonomous wandering.

**Tooltip:** Uses stop_wander() and does not require an upgrade.

**Icon key:** octagon-x

### TRANSFER — Transfer items

Moves matching items between robot inventory and the container in front.

**Tooltip:** Direction R pulls from storage into the robot; S pushes from robot inventory into storage.

**Icon key:** arrow-left-right

### USE — Use

Uses the item in the robot's hand on its current target.

**Tooltip:** Calls use() and returns to the next flow node after the interaction completes.

**Icon key:** hand

### USE_ITEM — Use inventory item

Uses a matching item from the hand or inventory on the current target.

**Tooltip:** Uses the overload use(item). The item stays in its original slot after the interaction.

**Icon key:** hand

### WANDER — Wander

Starts autonomous wandering for a duration.

**Tooltip:** Set Seconds to 0 for indefinite wandering; positive values are capped at one day by RobotApi.

**Icon key:** route

### BATTERY — Read battery

Reads the robot's current battery percentage.

**Tooltip:** Uses battery() and returns a number.

**Icon key:** battery

### CAN_MOVE — Can move

Checks whether the next position in a horizontal direction is safe.

**Tooltip:** Uses can_move(direction). Only horizontal movement directions are accepted.

**Icon key:** footprints

### COORDS — Read coordinates

Reads the robot's current world coordinates.

**Tooltip:** Uses coords() and returns a dictionary with x, y and z values.

**Icon key:** map-pin

### COUNT_ITEM — Count item

Counts matching items in the robot hand and inventory.

**Tooltip:** Uses inv(item) and returns the total stack count.

**Icon key:** hash

### DETECT — Detect block

Reads the block identifier adjacent to the robot in a direction.

**Tooltip:** Uses detect(direction). Invalid directions return minecraft:air.

**Icon key:** scan

### GPS_GET — Read GPS marker

Reads a named marker as JSON text containing its dimension and block coordinates.

**Tooltip:** An unknown marker returns null. Marker names are case-sensitive.

**Icon key:** map-pinned

### GPS_MARK — Save GPS marker

Stores the robot's current block position under a name.

**Tooltip:** Up to 16 markers are stored per robot in config/navigation.json; markers may belong to different dimensions.

**Icon key:** map-pin

### HAS_ITEM — Has item

Checks whether the robot holds at least one matching item.

**Tooltip:** Uses has(item) and returns a boolean.

**Icon key:** package-check

### HAS_ITEMS — Has any items

Checks whether the robot hand or inventory contains any items.

**Tooltip:** Uses has() and returns a boolean.

**Icon key:** package-search

### INSPECT — Inspect block

Reads structured details about an adjacent block.

**Tooltip:** Uses inspect(direction) and stores a Python dictionary containing the inspected block information.

**Icon key:** clipboard-list

### INVENTORY — Read inventory

Returns a summary of items in the robot inventory and hand.

**Tooltip:** Uses inv() and returns a list of item stack summaries.

**Icon key:** package

### IS_CHARGING — Is charging

Checks whether the robot is currently charging.

**Tooltip:** Uses ischarging() and returns a boolean.

**Icon key:** battery-charging

### LOOKING — Look at target

Reads the entity or block identifier in the robot's line of sight.

**Tooltip:** Uses looking(distance). LONG_ARM raises the maximum reach from 32 to 64; the base sensor works without it.

**Icon key:** scan-eye

### SCAN_BLOCKS — Scan blocks

Searches loaded chunks for a specific block identifier.

**Tooltip:** Requires SCANNER. The API searches a radius up to 32 blocks and returns at most 32 matches.

**Icon key:** search

### SCAN_ENTITIES — Scan entities

Returns nearby entities and their available details.

**Tooltip:** Uses scan_entities(radius). SCANNER increases maximum radius and result count, but is not required for a basic scan.

**Icon key:** radar

### SURROUND — Read surroundings

Reads adjacent blocks and a short line ahead of the robot.

**Tooltip:** Uses surround() and returns a dictionary containing up/down/cardinal and forward readings.

**Icon key:** scan

### FOR — Repeat

Repeats its body a fixed number of times.

**Tooltip:** The body must finish at a Loop End node connected back to this node's Continue input.

**Icon key:** repeat

### IF — If / else

Runs one of two paths based on a boolean expression.

**Tooltip:** Expressions can use declared workflow variables, literals, comparisons and boolean operators.

**Icon key:** git-branch

### IF_MERGE — Merge branches

Joins the true and false paths of an If node.

**Tooltip:** Connect each completed branch to its matching input. The next output resumes after the conditional.

**Icon key:** git-merge

### LOOP_END — Loop end

Marks the end of a Repeat or While body.

**Tooltip:** Connect Continue back to the matching Repeat or While node. This is the only permitted graph back-edge.

**Icon key:** corner-down-left

### SUBWORKFLOW — Subworkflow

Runs a reusable .rflow module from the robot's modules folder.

**Tooltip:** Input and output bindings are checked against the module's typed in_ and out_ variables.

**Icon key:** workflow

### TRY — Try / catch

Runs a protected path and optionally handles errors and cleanup.

**Tooltip:** Connect Try and at least one of Catch or Finally. All connected paths must join at Try Merge.

**Icon key:** shield-alert

### TRY_MERGE — Merge try paths

Joins the Try, Catch and Finally paths.

**Tooltip:** Every connected path must reach this merge before normal execution resumes.

**Icon key:** git-merge

### WAIT — Wait

Pauses the current workflow for a duration.

**Tooltip:** Wait duration is expressed in seconds and is limited to 30 seconds by the legacy node.

**Icon key:** timer

### WHILE — While

Repeats its body while a safe boolean expression remains true.

**Tooltip:** A global per-run iteration budget prevents a workflow from looping forever.

**Icon key:** repeat-2

### SET — Set variable

Assigns a safe expression to a declared workflow variable.

**Tooltip:** The target must be a workflow variable. Values may use existing variables, literals and safe operators.

**Icon key:** variable

### LOG — Write log

Writes an informational message to the robot log.

**Tooltip:** Uses log(message). Messages are limited to 500 characters by RobotApi.

**Icon key:** file-text

### PASTEBIN — Import Pastebin

Downloads a Pastebin paste into robot program storage.

**Tooltip:** Requires NETWORK_MODULE. Uses pastebin(paste_id, path) and returns the API status message.

**Icon key:** file-down

### RENAME — Rename robot

Changes the robot's persistent display name.

**Tooltip:** Uses name(new_name) and returns the resulting name.

**Icon key:** pencil

### SAY — Say

Broadcasts a short message from the robot.

**Tooltip:** Calls say(message). Message text is capped by the Robot API.

**Icon key:** message-square

### WGET — Download file

Downloads a file into the robot program storage.

**Tooltip:** Requires NETWORK_MODULE. Uses wget(url, path) and returns the API status message.

**Icon key:** download

## Extending the registry

Create one class implementing FlowNodeDefinition and return a FlowNodeType descriptor, then add one registry.register(new YourNode()) line to BuiltInFlowNodes.registerAll. The descriptor declares ports, typed parameters, upgrade IDs and a stable compiler key. FlowCompiler dispatches registered keys to the structured Python compiler; unknown keys are rejected.

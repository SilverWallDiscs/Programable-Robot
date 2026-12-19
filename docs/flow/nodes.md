# RobOS Flow node catalog

> Generated from FlowNodeRegistry. Edit the node definition classes, then run generateFlowNodeDocs.

This catalog describes the node SDK currently registered in the mod. The Robot API catalog expands in Phase 4.

| ID | Category | Node | Ports | Parameters | Required upgrades | Compiler key |
|---|---|---|---|---|---|---|
|START|Triggers|Start|OUT Next [FLOW]|None|None|legacy.start|
|MOVE|Movement|Move|IN In [FLOW, required]; OUT Next [FLOW]|Direction [DIRECTION] required default: forward options: forward/backward/left/right/north/south/east/west|None|legacy.move|
|BREAK|Actions|Break block|IN In [FLOW, required]; OUT Next [FLOW]|None|None|legacy.break_block|
|LOOK|Actions|Look|IN In [FLOW, required]; OUT Next [FLOW]|Direction [DIRECTION] required default: north options: north/east/south/west|None|legacy.look|
|USE|Actions|Use|IN In [FLOW, required]; OUT Next [FLOW]|None|None|legacy.use|
|WAIT|Flow control|Wait|IN In [FLOW, required]; OUT Next [FLOW]|Seconds [DURATION_SECONDS] required default: 1.0|None|legacy.wait|
|SAY|System|Say|IN In [FLOW, required]; OUT Next [FLOW]|Message [STRING] required default: Hello from RobOS!|None|legacy.say|

## Node descriptions

### START — Start

Entry point for a workflow.

**Tooltip:** Begins the workflow when its trigger fires.

**Icon key:** play

### MOVE — Move

Moves the robot one step in a horizontal direction.

**Tooltip:** The robot faces and walks in the selected relative or cardinal direction.

**Icon key:** move

### BREAK — Break block

Starts mining the block in front of the robot.

**Tooltip:** Uses break_block() from the Robot API. Mining reach can depend on the LONG_ARM upgrade.

**Icon key:** pickaxe

### LOOK — Look

Turns the robot to face a cardinal direction.

**Tooltip:** Accepts north, east, south or west and calls look(direction).

**Icon key:** compass

### USE — Use

Uses the item in the robot's hand on its current target.

**Tooltip:** Calls use() and returns to the next flow node after the interaction completes.

**Icon key:** hand

### WAIT — Wait

Pauses the current workflow for a duration.

**Tooltip:** Wait duration is expressed in seconds and is limited to 30 seconds by the legacy node.

**Icon key:** timer

### SAY — Say

Broadcasts a short message from the robot.

**Tooltip:** Calls say(message). Message text is capped by the Robot API.

**Icon key:** message-square

## Extending the registry

Create one class implementing FlowNodeDefinition, return a FlowNodeType descriptor, then add one registry.register(new YourNode()) line to BuiltInFlowNodes.registerAll. The descriptor declares ports, typed parameters, upgrade IDs and a stable compiler key. The compiler key is connected to executable code in Phase 3; this phase registers metadata only.

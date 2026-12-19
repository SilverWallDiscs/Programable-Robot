# RobOS Flow node catalog

> Generated from FlowNodeRegistry. Edit the node definition classes, then run generateFlowNodeDocs.

This catalog describes the node SDK currently registered in the mod. The Robot API catalog expands in Phase 4.

| ID | Category | Node | Ports | Parameters | Required upgrades | Compiler key |
|---|---|---|---|---|---|---|
|START|Triggers|Start|OUT Next [FLOW]|Label [STRING] default: Program starts|None|legacy.start|
|MOVE|Movement|Move|IN In [FLOW, required]; OUT Next [FLOW]|Direction [DIRECTION] required default: forward options: forward/backward/left/right/north/south/east/west|None|legacy.move|
|BREAK|Actions|Break block|IN In [FLOW, required]; OUT Next [FLOW]|None|None|legacy.break_block|
|LOOK|Actions|Look|IN In [FLOW, required]; OUT Next [FLOW]|Direction [DIRECTION] required default: north options: north/east/south/west|None|legacy.look|
|USE|Actions|Use|IN In [FLOW, required]; OUT Next [FLOW]|None|None|legacy.use|
|FOR|Flow control|Repeat|IN In [FLOW, required]; IN Continue [FLOW]; OUT Body [FLOW]; OUT Done [FLOW]|Iterations [INTEGER] required default: 10|None|control.for|
|IF|Flow control|If / else|IN In [FLOW, required]; OUT True [FLOW]; OUT False [FLOW]|Condition [STRING] required default: True|None|control.if|
|IF_MERGE|Flow control|Merge branches|IN True [FLOW, required]; IN False [FLOW]; OUT Next [FLOW]|None|None|control.if_merge|
|LOOP_END|Flow control|Loop end|IN In [FLOW, required]; OUT Continue [FLOW]|None|None|control.loop_end|
|TRY|Flow control|Try / catch|IN In [FLOW, required]; OUT Try [FLOW]; OUT Catch [FLOW]; OUT Finally [FLOW]|None|None|control.try|
|TRY_MERGE|Flow control|Merge try paths|IN Try [FLOW, required]; IN Catch [FLOW]; IN Finally [FLOW]; OUT Next [FLOW]|None|None|control.try_merge|
|WAIT|Flow control|Wait|IN In [FLOW, required]; OUT Next [FLOW]|Seconds [DURATION_SECONDS] required default: 1.0|None|legacy.wait|
|WHILE|Flow control|While|IN In [FLOW, required]; IN Continue [FLOW]; OUT Body [FLOW]; OUT Done [FLOW]|Condition [STRING] required default: False|None|control.while|
|SET|Data|Set variable|IN In [FLOW, required]; OUT Next [FLOW]|Variable [STRING] required default: counter; Value [STRING] required default: 0|None|data.set_variable|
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

### SAY — Say

Broadcasts a short message from the robot.

**Tooltip:** Calls say(message). Message text is capped by the Robot API.

**Icon key:** message-square

## Extending the registry

Create one class implementing FlowNodeDefinition and return a FlowNodeType descriptor, then add one registry.register(new YourNode()) line to BuiltInFlowNodes.registerAll. The descriptor declares ports, typed parameters, upgrade IDs and a stable compiler key. FlowCompiler dispatches registered keys to the structured Python compiler; unknown keys are rejected.

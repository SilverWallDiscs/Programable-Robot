# RobOS Flow live debugging

RobOS Flow uses the generated Python line-to-node source map from the server-side compiler. The runtime's GraalPy line trace reports a node transition only when execution enters a different mapped node.

## Visual states

- **RUNNING:** the active node has a blue border and a RUNNING label.
- **Traversed wire:** the connection from the previously active node into the current node is drawn blue.
- **FAILED:** a node that caused a runtime exception or a node-specific server validation error has a red border and FAILED label. The editor selects it and centers it in the canvas.
- **Cause and suggestion:** the inspector shows the error text and a small deterministic repair hint for common errors such as missing upgrades, incompatible ports, undefined variables, type errors and loop-budget exhaustion.

The trace payload includes the workflow file, current/previous node IDs, state, generated source line, error and suggestion. It is sent only to nearby players who can access the robot's Security Lock.

Trace transitions are rate-limited to about 30 updates per second. The Python line-delay setting is independent: the debugger still works when `execution_delay_seconds=0`.

## Error coverage

Runtime exceptions are mapped through the compiler source map. Server validation/compilation errors are also linked when the validator supplies a node ID. Errors that occur before a graph can be deserialized cannot be tied to a node; those remain general workflow errors.

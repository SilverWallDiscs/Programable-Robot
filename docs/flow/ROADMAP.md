# RobOS Flow roadmap

## Phase 0 — Audit
- [x] Inspect the graph, RobOS UI, runtime, API, networking and computer file handling.
- [x] Confirm GraalPy remains the only execution engine.
- [x] Record server-authority and file-size risks.

## Phase 1 — Shared v2 model
- [x] Shared model in src/main/.../flow/model, independent of Minecraft.
- [x] Typed flow/data ports, named connections, variables, comments and frames with member-node tracking.
- [x] Versioned ROBOS_FLOW|2 line format and v1 migration.
- [x] Bounded GZIP + Base64 storage for large .rflow files.
- [x] Larger .rflow limits while preserving the Python file limit.
- [x] Unit tests for model round-trip, v1 migration, types and decompression limits.
- [x] Confirm GitHub Actions build and tests.

## Phase 2 — Node SDK and registry
- [x] Add FlowNodeType, FlowNodeRegistry, typed parameters and upgrade metadata.
- [x] Register the seven legacy node types through one definition class and one registration line each.
- [x] Add a compiler dispatch key to every node definition.
- [x] Generate docs/flow/nodes.md from the registry and verify it during Gradle check.

## Phase 3 — Validator and compiler
- [x] Validate node schemas, required ports, parameters, data types, duplicate connections, orphan nodes and graph cycles.
- [x] Allow only explicit Repeat/While back-edges; reject arbitrary cycles.
- [x] Compile legacy actions and structured If/else, Repeat, While and Try/Catch/Finally blocks.
- [x] Compile typed workflow variable initializers, safe variable-based conditions and type-checked variable assignments.
- [x] Generate a one-based Python line-to-node source map.
- [x] Add a configurable shared loop-iteration budget and retain configurable per-line execution pacing.
- [x] Add golden tests for branches, loops, try/catch, escaping, diagnostics and source maps.
- [x] Verify generated node documentation and the full GitHub Actions build.

## Phase 4 — Robot API node catalog
- [x] Add 38 movement, action, sensor and system nodes backed by RobotApi methods.
- [x] Verify compiler aliases and parameters against RobotApi and the Python runtime prelude.
- [x] Declare actual required upgrade IDs and typed optional result variables; branch on boolean results with existing If nodes.
- [x] Add catalog, registry, result-type and full API compiler tests.

## Phase 5 — Visual editor
- [ ] Extract FlowEditorWidget, FlowCanvas, FlowPalette and inspector.
- [ ] Add zoom, pan, grid, minimap, culling, palette search and typed bezier wires.
- [ ] Add selection, copy/paste, undo/redo, frames, comments and validation display.
- [ ] Preserve RobOSTheme, GUI scale and the Python editor.

## Phase 6 — Server-authoritative execution
- [ ] Send the graph instead of generated Python.
- [ ] Validate and compile on the server before calling RobotPythonRuntime.
- [ ] Enforce server-side node, payload, depth and source limits.
- [ ] Apply robot access checks before file access and execution.

## Phase 7 — Live debugging
- [ ] Connect runtime trace events to the source map.
- [ ] Report active nodes and diagnostics to the client.
- [ ] Display active nodes, failed nodes and inexpensive output values.

## Phase 8 — Templates and subworkflows
- [ ] Add patrol, mining, farming, inventory-return, route and recharge templates.
- [ ] Add reusable modules and explicit Python export.

## Phase 9 — Main workflow integration
- [ ] Define main.rflow and main.py relationship.
- [ ] Pause/resume workflows around manual remote control.
- [ ] Add Flow help pages and examples.

## Phase 10 — Final tests and polish
- [ ] Test the complete workflow through server execution.
- [ ] Finalize configurable limits, localized diagnostics and tutorial.
- [ ] Update README and Flow documentation.

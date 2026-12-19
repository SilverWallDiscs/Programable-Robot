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
- [x] Drive the RobOS Flow canvas from the shared v2 Workflow model and all registered node schemas.
- [x] Add category-based node palette, text search, typed parameter inspector and required-upgrade hints.
- [x] Add zoom, pan, grid, minimap, viewport culling and typed bezier connections.
- [x] Add multi-selection, marquee selection, group dragging, duplicate, undo/redo, frames and comment cards.
- [x] Add graph validation feedback and generated-Python preview; preserve save/run/stop actions.
- [x] Preserve RobOSTheme, GUI scale, workspace windows and the existing Python editor.
- [x] Extract FlowEditorWidget, FlowCanvas, FlowPalette and inspector into separate UI classes.
- [x] Add clipboard copy/cut/paste, keyboard shortcuts, and editable/deletable frame and comment tools.
- [x] Add reversible Python export/import actions using an embedded RobOS Flow graph marker; ordinary external Python remains read-only for graph import.

## Phase 6 — Server-authoritative execution
- [x] Send the serialized .rflow graph instead of generated Python.
- [x] Deserialize, validate and compile on the server before calling RobotPythonRuntime.
- [x] Enforce configurable server-side node, payload, decompression, nesting and generated-source limits.
- [x] Apply robot access checks while resolving the robot, before file reads, writes or execution.
- [x] Persist the exact validated graph document that the server compiled and launched.
- [x] Add pipeline tests for graph compilation, Python-payload rejection and configured resource limits.

## Phase 7 — Live debugging
- [x] Connect GraalPy line-trace events to the compiler's one-based node source map.
- [x] Stream active-node transitions and the traversed incoming wire to the matching RobOS Flow window.
- [x] Mark the active node and wire in blue with a RUNNING label; mark the failed node in red with a FAILED label.
- [x] Link runtime exceptions and server validation errors to their node IDs, with a cause and actionable repair suggestion.
- [x] Keep trace packets bounded and rate-limited so tight loops cannot flood the client.
- [x] Add unit tests for source-map transitions and diagnostic suggestions.
- [x] Add Delete file/folder to the RobOS workspace context menu and keep the in-world simulation running while RobOS is open.

## Phase 8 — Templates and subworkflows
- [ ] Add patrol, mining, farming, inventory-return, route and recharge templates.
- [ ] Add reusable modules and subworkflow references.

## Phase 9 — Main workflow integration
- [ ] Define main.rflow and main.py relationship.
- [ ] Pause/resume workflows around manual remote control.
- [ ] Add Flow help pages and examples.

## Phase 10 — Final tests and polish
- [ ] Test the complete workflow through server execution.
- [ ] Finalize configurable limits, localized diagnostics and tutorial.
- [ ] Update README and Flow documentation.

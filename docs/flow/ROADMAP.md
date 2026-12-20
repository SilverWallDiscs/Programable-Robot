# RobOS Flow roadmap

**Current version:** `3.7.0` (in development)  
**Version branch:** `v3.7.0`  
**Version policy:** [VERSIONING.md](../../VERSIONING.md)  
**Release status:** Not published; a matching Git tag is required to trigger the release workflow.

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
- [x] Add the Robot API movement, action, sensor and system node catalog.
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
- [x] Add a New from Template flow for patrol, mining, farming, inventory-return, route and recharge examples.
- [x] Store templates as real versioned .rflow documents that open and remain editable in the visual editor.
- [x] Add a template catalog, strict template IDs and compile/validation checks before a template is written to a robot workspace.
- [x] Add tests that load, validate and compile every bundled template.
- [x] Add reusable modules and a Subworkflow node with typed inputs and outputs.
- [x] Resolve module paths from the authorized robot workspace; confine them to modules/ and enforce per-file/aggregate byte limits.
- [x] Validate dependency depth, recursion and aggregate node/source limits on the server before execution.
- [x] Add tests for missing modules, circular references, nested calls, traversal attempts and module interface type mismatches.

## Phase 9 — Main workflow integration
- [x] Define the relationship between main.rflow and main.py: root main.rflow is the default when present, otherwise main.py; both files remain independent.
- [x] Make main.rflow the server-selected default entry point and retain an explicit Run .py action when both files exist.
- [x] Keep Python imports (.py) and Flow Subworkflow modules (.rflow) separate while allowing matching base names in modules/.
- [x] Make program execution and manual remote piloting mutually exclusive; reject conflicting requests instead of stopping a running program.
- [x] Add Tutorial 10, template-based main.rflow setup, and end-to-end documentation.

## Phase 10 — Event-driven automation
- [x] Add event definitions for startup, interval/timer, low battery, charging state, redstone input and nearby entity/block sensor conditions.
- [x] Persist event subscriptions, trigger baselines and timer schedules per robot across chunk unloads and server restarts.
- [x] Add server-side debounce, cooldown, bounded event coalescing and per-robot hourly execution quotas.
- [x] Prevent duplicate event launches and define busy-robot behavior with a four-entry distinct-event queue.
- [x] Expose the last automatic event and run outcome in Robot Hub and robot logs.
- [x] Test configuration validation, transition edges, queue bounds and persisted-state sanitization.
- [x] Document the per-robot automation.json schema and safe setup workflow.

## Phase 11 — Advanced live debugger
- [x] Add per-workflow breakpoints in the robot-local config/debug.json profile, independent of workflow documents.
- [x] Add Pause-at-next-node, Resume and single-step execution with a thread-safe debugger state machine.
- [x] Add a bounded watch panel for primitive workflow variables and typed sensor values, excluding secret-like variable names.
- [x] Add a bounded 24-entry execution history with timestamps, node IDs and outcomes.
- [x] Ensure Stop, player disconnect, entity/chunk unload and server shutdown release runtime contexts and wake paused workers.
- [x] Keep debug controls server-authoritative and permission-checked against the exact robot and workflow.
- [x] Add unit tests for breakpoint profiles, pause/resume/step transitions, worker release, redaction and history bounds.

## Phase 12 — Robot Task Manager
- [x] Add a RobOS app that lists robot processes, active workflow, state, runtime and battery.
- [x] Show current node, recent logs and last error for each accessible robot.
- [x] Add permission-checked stop/restart/open-workflow actions.
- [x] Display queue/admission status and explain when a run is waiting for runtime capacity.
- [x] Keep all monitoring data bounded and refresh only when values change.
- [x] Separate syntax validation from robot execution capacity and test bounded queue admission.

## Phase 13 — Robot fleet management
- [x] Add named groups and saved roles for accessible robots.
- [x] Support assigning the same validated workflow to multiple selected robots.
- [x] Add task assignment policies based on availability, battery, upgrades and permissions.
- [x] Add coordination primitives with explicit ownership/lease and timeout semantics.
- [x] Prevent two workflows from issuing conflicting actions to one robot.
- [x] Test partial failure, offline robots, duplicate task delivery and server restart recovery.

## Phase 14 — Expanded robot capabilities
- [x] Add bounded 3×3 crafting through the server recipe registry and retain transactional item handling for crafting remainders/output; keep existing container transfer operations server-authoritative.
- [x] Add persistent named GPS markers and saved routes with dimension-aware coordinates, route/point limits and safe-path validation.
- [x] Add retry actions with a 1–5 attempt bound, per-attempt timeout (1–60 seconds), plus explicit stop/fix/home recovery strategies.
- [x] Add per-action timeout controls to Move To and route following.
- [ ] Build-from-blueprint remains deferred until a block whitelist, protection integration and rollback behavior can be proven together; no blueprint mutation API is exposed.
- [x] Publish new capabilities through RobotApi, Flow nodes, generated node documentation, unit tests and the existing authorized robot execution path.

## Phase 15 — Model Context Protocol (MCP) integration
- [ ] Define RobOS MCP as an optional integration for external AI clients; keep it separate from GraalPy and the visual editor.
- [ ] Run an architecture spike comparing an in-process server with a companion MCP service; prefer isolation from the Minecraft tick thread and Fabric classloader.
- [ ] Use the official MCP Java SDK and target the current 2026-07-28 protocol revision, with compatibility tests for supported older clients.
- [ ] Implement MCP Tools for listing robots, reading status/inventory/logs, listing and reading permitted program files, validating saved workflows, checking run status, running a saved .rflow and stopping a run.
- [ ] Expose read-only Resources for robot status, permitted logs/program metadata and RobOS node/API documentation.
- [ ] Add Prompts for common tasks such as patrol, farming, mining, storage transfer and safe return-to-charge.
- [ ] Use Streamable HTTP for remote connections and stdio only where a local companion process is launched by the MCP host.
- [ ] Keep MCP disabled by default; bind local endpoints to loopback and require explicit administrator opt-in for remote access.
- [ ] Authenticate every request and map credentials to explicit scopes and robot UUID allowlists; never treat a robot display name or MCP client identity as Minecraft permission.
- [ ] Enforce existing Security Lock / robot access rules again on the Minecraft server thread for every read or mutation.
- [ ] Require explicit policy/approval for mutating tools; ship read-only access as the default.
- [ ] Never expose arbitrary Python execution, shell commands, unrestricted filesystem access or direct world mutation through generic tools.
- [ ] Validate Origin and Host, reject DNS-rebinding attempts, require TLS for remote use, and add request-size limits, timeouts, rate limits and audit logs.
- [ ] Dispatch world/entity operations onto the server thread; MCP/network worker threads must never touch live Minecraft state directly.
- [ ] Make long-running workflow runs return a run handle and expose bounded status/progress for later polling instead of blocking an HTTP request.
- [ ] Add protocol conformance, authentication, permission-boundary, origin-validation, rate-limit, restart and multi-client integration tests.
- [ ] Document setup for local MCP hosts and remote dedicated servers, credential rotation/revocation and safe tool permissions.

## Phase 16 — Final tests and polish
- [ ] Test the complete Python and Flow lifecycle through server execution, save, restart and chunk unload/reload.
- [ ] Finalize configurable limits, localized diagnostics, tutorials and administrator guidance.
- [ ] Update README, release notes and all RobOS / Flow / MCP documentation.
- [ ] Run compatibility and regression tests on the supported Minecraft, Fabric and Java matrix.

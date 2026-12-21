# Changelog

All notable changes to Programmable Robot are documented here.

## [3.9.0] — Unreleased

This MINOR version targets Minecraft 26.4 and consolidates the RobOS desktop, computer workstation, Robot Fleet and in-process MCP development line.

### Added

- Client-only Minesweeper and Snake desktop apps with difficulty/board-size presets, timed play, flags, keyboard movement, scoring, collision handling and resize-aware rendering.
- Computer-owned desktop files and directories with bounded storage, persistence in the computer block entity, and desktop context menus.
- A dedicated Python editor with syntax highlighting, indentation, smart Enter, selection-aware editing and Robot API completion.
- RobOS window resizing, Flow zoom/Fit to View, and client-only Settings for theme, accent, density and UI scale.
- An offline Documentation Browser with a searchable 38-page catalog, tutorials, examples, cross-references and generated Robot API/Flow node reference sections.
- A two-block RobOS computer workstation with directional models, separate body/display textures and an animated display.
- Robot Fleet groups and roles, server-side eligibility checks, transactional workflow delivery, bounded idempotency history, coordination leases and per-target status reporting.
- The official MCP Java SDK 2.2.1 embedded in the Fabric server, with a Streamable HTTP endpoint, scoped bearer tokens and in-process server-thread dispatch.

### Changed

- Keep computer-owned desktop files separate from robot workspace files and bundled read-only documentation.
- Keep the default root entry point policy explicit: the default Run action uses root main.rflow when present, while the explicit Run Python action executes root main.py.
- Preserve server authority for robot permissions, Security Lock, filesystem actions, Fleet assignment and program execution.
- Package the MCP SDK and GraalPy/regex runtime dependencies into the shaded mod JAR with relocated MCP packages and the required multi-release manifest.

### Security and reliability

- Keep MCP disabled by default and bind it only to IPv4 loopback.
- Require per-token scopes, player UUIDs, robot UUID allowlists and explicit opt-ins for workflow runs/stops.
- Bound desktop storage, network payloads, task queues, Fleet delivery history and run handles.
- Preserve rollback and retry behavior when a Fleet target fails to save or admit a workflow.

### Release readiness

- Add a checked-in validation matrix mapping automated regression coverage to manual in-game acceptance gates.
- Keep CI success, generated artifacts and final in-game acceptance as separate release conditions. The 3.9.0 line remains unreleased until the manual gates and Phase 7 dependency are resolved.

## [3.8.1] — Unreleased

This development line adds the first complete scoped MCP integration using an automatically bundled companion process.

### Added

- Per-agent MCP credentials stored as SHA-256 token hashes, with explicit Minecraft player UUIDs, robot UUID allowlists and read/execute scopes.
- Loopback-only Fabric bridge with bearer authentication, bridge-secret authentication, request/response size limits and per-principal rate limiting.
- MCP Tools for robot listing/status/inventory/logs, program file listing/reading, Flow validation, saved workflow execution, owner-scoped run status and stop.
- Read-only MCP Resources for authorized robots and Flow documentation, plus planning Prompts for patrol, mining, farming, storage transfer and return-to-charge.
- Bounded in-memory run handles with per-credential ownership and six-hour expiry.
- Bundled companion packaging, automatic extraction, STDIO and Streamable HTTP launch modes, and dedicated companion startup CI checks.

### Security

- Preserve the existing robot Security Lock and re-check scopes, UUID allowlists and run ownership in server-side operations.
- Require explicit server opt-in, token scope, confirmation and an audit reason for workflow runs and stops.
- Reject arbitrary Python execution, shell commands, unrestricted filesystem access and generic world editing through MCP.

## [3.6.0] — Unreleased

This MINOR version adds RobOS fleet management for grouping robots and coordinating batch workflow assignments.

### Added

- Per-computer persisted fleet groups and saved roles with bounded, versioned JSON storage.
- RobOS Task Manager Fleet view for selecting robots, saving group membership, managing roles and assigning an open .rflow workflow.
- Server-side workflow validation for every target robot, including that robot's available modules before execution.
- Eligibility policies for current access permissions, robot availability, battery percentage, required upgrades and idle-action requirements.
- Per-robot exclusive task leases with 200-tick expiry, runtime renewal and cleanup on disconnect/server shutdown.
- Persistent at-most-once delivery markers for the most recent 64 robot assignments per computer, preventing repeated packets from launching the same task again after a restart.
- Partial assignment summaries for started, skipped, duplicate and failed robot targets.
- Unit tests for group/role validation, bounded delivery history, idempotency, lease ownership, duplicate claims, expiry and restart recovery.

## [3.5.0] — Unreleased

This MINOR version adds the RobOS Task Manager and bounded robot runtime admission.

### Added

- RobOS Task Manager app with live process state, active program/workflow, elapsed runtime, battery and charging details.
- Current Flow node, recent output, last recorded error and automation outcome for each accessible robot.
- Server-checked Stop, Restart and Open actions using the robot UUID, access lock and computer proximity rules.
- Two runtime workers with a bounded queue of 32 pending robot runs; overflow is rejected with a visible status and log entry.
- A separate bounded syntax-validation executor so editor checks do not consume robot execution capacity.
- Changed-only, size-bounded Task Manager snapshots and scheduler admission tests.
- Task Manager usage and runtime queue documentation.

## [3.4.1] — Unreleased

This PATCH release fixes a RobOS action packet encoding limit and empty robot-hand persistence.

### Fixed

- Raise the computer action identifier limit so the 17-character `debug_breakpoints` action can be sent and decoded.
- Skip writing the robot main-hand ItemStack when it is empty; loading already defaults a missing hand entry to empty.

## [3.4.0] — Unreleased

This MINOR version adds a server-authoritative, node-aware debugger for RobOS Flow.

### Added

- Per-workflow breakpoints stored independently in each robot's config/debug.json.
- Pause at the next node boundary, Resume and single-step to the next node transition.
- A bounded watch panel for primitive workflow variables and typed values, with secret-name redaction.
- A bounded 24-entry execution history containing timestamps, node IDs and outcomes.
- Permission-checked debugger controls that cannot target a different robot or workflow.
- Cleanup of active and paused runtime contexts on Stop, player disconnect, entity/chunk unload and server shutdown.
- Debugger state-machine/profile tests and an updated live-debugging guide.

## [3.3.0] — Unreleased

This MINOR version adds persistent per-robot event automation with bounded scheduling and execution.

### Added

- Per-robot `config/automation.json` settings for startup, interval, low-battery, charging, redstone and nearby sensor events.
- Persisted timer schedules and event baselines that survive chunk unloads and server restarts.
- Bounded event coalescing, a per-robot cooldown and hourly launch quota.
- Automatic main-entry execution with the same main.rflow/main.py selection and server-side Flow validation as manual runs.
- Last event and outcome in Robot Hub, plus queue, quota and execution diagnostics in robot logs.
- Event automation guide and tests for configuration limits, transition edges and queue bounds.

## [3.2.0] — Unreleased

This MINOR version integrates a per-robot default Flow entry point while preserving the separate Python program and its import modules.

### Added

- Prefer `main.rflow` for the robot's default RUN action; fall back to `main.py` only when no main workflow file exists.
- Keep `main.py` editable and executable through an explicit Run Python action; never replace it with generated Flow source.
- Treat Python `.py` imports and Flow `.rflow` subworkflows as separate, coexisting module formats.
- Reject Stasis Pod remote control while a program is running rather than silently stopping that program.
- Added Tutorial 10 and an end-to-end guide for creating main.rflow from a template.

## [3.1.0] — Unreleased

This MINOR version adds backward-compatible RobOS Flow capabilities on top of the 3.0.0 development baseline.

### Added

- RobOS Flow template library with six editable .rflow templates and workspace context-menu creation.
- Template documents are deserialized, validated and compiled before being copied into a robot workspace.

## [3.0.0] — Unreleased

This is the new RobOS development line for Minecraft 26.4. The version is set in Gradle, but the release is not published until the matching `v3.0.0` tag is created and the release workflow succeeds.

### Added

- RobOS desktop foundation with managed windows, desktop icons, taskbar and Robot Hub.
- Per-robot workspaces and file management, including Python editor, logs and terminal-style tools.
- RobOS Flow v2 graph model with typed ports, variables, comments, frames and versioned serialization.
- Visual Flow editor with node palette, inspector, canvas navigation, multi-selection, clipboard and undo/redo.
- Built-in Flow node catalog for robot movement, actions, perception, inventory and system operations.
- Server-authoritative Flow validation and compilation before execution.
- Live Flow tracing with active/failed node highlighting, causes and repair suggestions.
- Python/Flow export-import metadata and stress-test example workflows.
- Project versioning policy and version-aware GitHub Actions artifacts/releases.

### Security and reliability

- Server-side workflow limits for payloads, decompression, node count, nesting and generated source.
- Robot access and Security Lock checks around program operations.
- Bounded/rate-limited Flow debug updates.
- GraalPy execution remains isolated from arbitrary host class lookup, filesystem I/O, native access and thread creation.

### Planned, not yet implemented

- MCP is documented as a future optional integration in [the MCP design](docs/robos/mcp-integration.md) and [the roadmap](docs/flow/ROADMAP.md). This version does **not** include an active MCP server or MCP tools.
- Subworkflows, event-driven automation, advanced breakpoints, Task Manager and robot fleet orchestration remain roadmap work.


## 3.1.0 — Subworkflows

- Added reusable \`.rflow\` modules stored under each robot's \`modules/\` directory.
- Added a Subworkflow node with exact, typed input/output bindings.
- Compiled nested modules into the same server-generated Python program and source map as the calling workflow.
- Added traversal protection, cycle detection, dependency depth/count limits, aggregate node and file-byte limits.
- Added tests for nested calls, missing modules, cyclic dependencies and interface type mismatches.

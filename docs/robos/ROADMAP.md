# RobOS roadmap

**Target branch:** `v3.9.0`  
**Status:** In development  
**Scope:** RobOS desktop, computer block, Python editor, applications, documentation and Robot Fleet reliability.

This roadmap tracks the next integrated RobOS improvement cycle. The existing RobOS Flow development roadmap is complete and is not continued here; Flow-specific changes in this roadmap are limited to the listed editor usability improvements and regression coverage.

## Development principles

- Work directly on `v3.9.0`; do not merge into `main` as part of this work.
- Complete and verify each phase before starting dependent work.
- Preserve server authority for robot access, files, fleet assignments and program execution.
- Keep computer-owned desktop files separate from robot-owned workspaces.
- Prefer shared UI components and registries over duplicated implementations.
- Add regression tests for every fixed bug and bounded behavior for client/server payloads and persisted data.
- Do not remove old resources or formats until their replacement has been verified and any required migration is complete.

## Phase 1 — Critical fixes and reliability

**Goal:** Fix existing behavior before expanding the desktop.

- [x] Fix the explicit Run action for root `main.py` so it executes Python and never silently runs the default `main.rflow`.
- [x] Keep the default entry-point policy explicit: root `main.rflow` may remain the automatic default, while an explicit Python run bypasses that default.
- [x] Fix initial RobOS discovery so the opening player sees all robots they are authorized to access, including their own robots protected by Security Lock.
- [x] Pass the opening player's UUID into the initial computer-open explorer snapshot; do not require a manual refresh to populate authorized robot icons.
- [x] Audit Robot Fleet end to end: saved groups and roles, candidate selection and authorization, transactional task assignment, runtime admission, exact coordination leases, live status, batch partial failure and recovery. A new live Fabric GameTest exercises one rejected target (workflow and marker rollback), one foreign Security-Lock target, one unloaded target and one accepted target in the same saved group; it verifies no delivery markers for skipped/rejected robots, lease release/retention, and Task Manager running/stopped status (CI run [50713357046](https://github.com/SilverWallDiscs/Programable-Robot/actions/runs/50713357046)).
- [x] Connect the existing Fleet lease-renewal method to every robot's authoritative server tick so active assignments keep their lease alive.
- [x] Fix Fleet robot-list scrolling to use its compact row height and scroll viewport instead of the Task Manager process-card layout.
- [x] Prevent Fleet assignment from racing an unsaved workflow: require a successful save acknowledgement before the user can submit the assignment.
- [x] Return explicit save-failure responses so RobOS can keep unsaved Flow changes dirty and show why saving failed.
- [x] Show per-robot Fleet skip/failure reasons in the robot logs so Task Manager can explain why an assignment was not started.
- [x] Allow the Fleet role editor to accept a complete six-upgrade requirement list and test the six-slot limit.
- [x] Floor actual battery percentage during Fleet role checks so a below-threshold robot cannot qualify through rounding; test values below and at the threshold.
- [ ] Fix any remaining Fleet operations found during in-game verification and add tests for their expected behavior.
- [x] Add unit regression tests for explicit Python-versus-Flow entry-point selection.
- [x] Extract and test the Security Lock owner-access rule for unlocked, unclaimed and owner-claimed robots.
- [x] Centralize the alive, Security Lock access and 3/35-block discovery rule across the explorer, Task Manager and Fleet file routing; test boundaries and invalid distances.
- [x] Add a payload-budget regression test ensuring one robot's large file list cannot hide later authorized robot entries.
- [x] Add server integration tests for the initial explorer payload and permission-filtered robot visibility: live Fabric GameTest creates owned, unclaimed, foreign-locked, unlocked, normal-range and antenna-range robots, then validates viewer-specific snapshots and the actual `ComputerOpenPayload.CODEC` encode/decode round-trip for owner and stranger payloads (six required GameTests passed in CI [50710415066](https://github.com/SilverWallDiscs/Programable-Robot/actions/runs/50710415066)).
- [x] Extract the registered client `computer_open` receiver's screen-routing decisions into `ComputerOpenPayloadRoute` and use that policy in the real receiver; JUnit covers first-open creation, an unrelated active computer window, existing RobOS precedence, matching legacy-window updates and stale-file suppression (five route-policy tests passed in CI [50710415066](https://github.com/SilverWallDiscs/Programable-Robot/actions/runs/50710415066)).
- [x] Test the live server-built `computer_open` payload with viewer-filtered explorer entries and verify the same clientbound codec preserves position, initial help file/content, status and owner/stranger visibility through a complete encode/decode round-trip; CI also confirms the real `RobotInteractions` callback sends that factory output to the player (CI [50710415066](https://github.com/SilverWallDiscs/Programable-Robot/actions/runs/50710415066)).
- [x] Add and execute a Fabric server GameTest for live ComputerBlockEntity discovery with Security Lock, normal range and antenna range (verified passing in CI run [50700943283](https://github.com/SilverWallDiscs/Programable-Robot/actions/runs/50700943283)).
- [x] Add a live Fabric GameTest that starts a Python runtime under an exact Fleet lease, proves the authoritative `RobotEntity` tick renews it beyond the original 200-tick expiry, and verifies a new owner can claim the lease after that runtime stops (all four live GameTests passed in CI run [50703169021](https://github.com/SilverWallDiscs/Programable-Robot/actions/runs/50703169021)).
- [x] Roll back a persisted Fleet delivery marker when runtime admission rejects a task; test retries and preservation of the full 64-entry history.
- [x] Bind Fleet lease renewal to the exact admitted runtime owner/task identity; test cancellation, dead-robot cleanup and stale-tick isolation.
- [x] Make each Fleet target delivery transactional: persist the idempotency marker before modifying the target workflow, then restore both the previous robot file and marker history on workflow-save or runtime-admission failure; test isolated partial failures.
- [x] Add cross-component Fleet lifecycle regression tests for delivery markers, lease acquisition/renewal, cancellation, retry and duplicate suppression.
- [x] Extract the per-target `RobotFleetAssignmentService` so Fleet assignment ordering can be tested independently of Minecraft packet code.
- [x] Add focused service tests for accepted/queued admission, duplicate delivery and duplicate-lease preservation, eligibility skips, busy leases, candidate-evaluation exceptions, workflow-save failure, runtime-rejection rollback and critical rollback reporting (JUnit and live GameTests passed in CI run [50704871431](https://github.com/SilverWallDiscs/Programable-Robot/actions/runs/50704871431)).
- [x] Route the production Fleet packet handler through `RobotFleetAssignmentService`; its extracted `RobotFleetMinecraftTargetAdapter` preserves profile persistence, exact coordinator lease identity, live eligibility checks, workflow preparation/migration, runtime admission, per-robot logging and critical rollback-failure reporting (verified by CI run [50704871431](https://github.com/SilverWallDiscs/Programable-Robot/actions/runs/50704871431)).
- [x] Exercise that exact production Minecraft target adapter in a live Fabric GameTest: compile and prepare a real `.rflow`, reject and roll back a runtime admission before retrying successfully, preserve idempotency on duplicate delivery, retain the busy lease, and reject Security-Lock unauthorized and unloaded targets (CI run [50704871431](https://github.com/SilverWallDiscs/Programable-Robot/actions/runs/50704871431)).
- [x] Extract the production per-group Fleet batch loop into `RobotFleetBatchAssignmentService` and route the real packet handler through it; preserve duplicate-before-visibility behavior, isolate malformed IDs and per-target exceptions, continue after assignment or critical rollback failure, retain per-robot logs and report accurate aggregate counts. JUnit covers mixed success, skip, duplicate, failed and rollback-failed targets, resolver exceptions and empty groups (CI run [50708407432](https://github.com/SilverWallDiscs/Programable-Robot/actions/runs/50708407432)).
- [x] Extract Task Manager snapshot construction into a shared production builder and exercise it against a live server level: verify saved Fleet groups and roles, live queued/starting/running and stopped process states, authorized robot rows and viewer-specific Security Lock filtering (six required Fabric GameTests passed in CI run [50707335109](https://github.com/SilverWallDiscs/Programable-Robot/actions/runs/50707335109)).

**Acceptance criteria**
- Running root `main.py` never dispatches its paired `.rflow` file when the user explicitly selects Python.
- Desktop robot icons are correct on the first open and remain permission-filtered.
- Fleet operations work with online, offline, busy, low-battery and partially failing robots.

## Phase 2 — Desktop filesystem and context menus

**Goal:** Make the RobOS desktop a usable workspace, not just a launcher for robot files.

- [x] Introduce a computer-owned desktop filesystem with persistent files and directories. ComputerDesktopFileSystem is owned by the PC's ComputerBlockEntity; files and folders are serialized into its NBT and restored through bounded, sanitized snapshots.
- [x] Keep desktop files separate from each robot's workspace and from bundled read-only documentation resources. Computer files use the dedicated desktop/ namespace; they are never resolved through a robot's @UUID/ program route.
- [x] Add a desktop-background right-click menu with New File, New Folder, Refresh and relevant desktop actions, plus a My Files desktop app.
- [x] Support creating, opening, renaming, editing, moving and deleting desktop files and folders where appropriate. Text, Python, JSON and Markdown files open in the normal RobOS editor; desktop editors expose Save but never run files as robot programs.
- [x] Extend context menus to work consistently on desktop icons, empty desktop space, workspace folders and workspace files.
- [x] Ensure right-clicking a file or folder selects the intended target before showing its actions.
- [x] Add safe path normalization, name validation, storage limits and server-side authorization for persisted computer files. Limits are 32 files, 16 directories, 32,768 characters per file, 131,072 total file characters and 96 characters per path; packet actions also require a nearby, loaded Computer block.
- [x] Preserve existing robot workspace operations and their permission checks; non-desktop paths keep using the original robot file routing.
- [x] Add JUnit coverage for nested create/edit/restore, recursive move/delete, traversal and namespace rejection, per-file and aggregate storage limits, invalid destinations and sanitized restore; add a live Fabric GameTest confirming desktop entries appear in the PC explorer but never in the robot workspace (CI run [50716615363](https://github.com/SilverWallDiscs/Programable-Robot/actions/runs/50716615363)).

**Implementation status:** The filesystem, server actions, NBT persistence, desktop icons, My Files window, editor routing and context menus compile and pass the automated tests. The in-game visual acceptance check is still pending.

**Acceptance criteria**
- Players can create and manage files and folders on the desktop without selecting a robot.
- Computer-owned files persist across closing/reopening RobOS and server restarts.
- Desktop files cannot be mistaken for robot program files or bypass robot access checks.

## Phase 3 — Python editor improvements

**Goal:** Make editing Python comfortable and predictable.

- [x] Extract a dedicated, Minecraft-UI-independent `RobOSCodeEditor` component for Python tokenization, completion, indentation and smart Enter.
- [x] Add Python syntax highlighting for keywords, strings (including prefixed and triple-quoted strings), comments, numbers, operators, built-ins and the Robot API names exposed by the runtime.
- [x] Implement Tab indentation and Shift+Tab dedentation for selected lines and the current line.
- [x] Implement smart Enter: preserve indentation and add one four-space level after block headers such as `if`, `for`, `while`, `def`, `class`, `try` and `with`; preserve LF/CRLF line endings.
- [x] Map cursor and selection offsets through multi-line indent/dedent edits, with JUnit regression coverage for forward/reverse selections, current-line edits and mixed indentation.
- [x] Add deterministic Tab completion for recognized keywords and built-ins, including `whi` → `while` and `pri` → `print`.
- [x] Provide Robot API completions with signatures based on the runtime's exposed names.
- [x] Define predictable completion input: Ctrl+Space activates suggestion selection, Up/Down changes the highlighted item, Tab accepts it; otherwise Tab indents selected lines or accepts the best prefix match, and indents normally when no completion applies.
- [x] Preserve the existing MultiLineEditBox edit model, cursor, selection, scroll, Save, autosave and Run behavior; Python highlighting tokenizes on edits and renders only visible wrapped lines.

**Implementation status:** The dedicated editor logic, syntax highlighting, Tab/Shift+Tab indentation, smart Enter and keyword/builtin/Robot API completion are implemented. JUnit regression coverage and the full Gradle build (including Fabric GameTests), MCP packaging verification and GraalPy/regex smoke test all passed in CI run [50721915183](https://github.com/SilverWallDiscs/Programable-Robot/actions/runs/50721915183). In-game visual and keyboard acceptance remains pending user validation with the generated JAR.

**Acceptance criteria**
- Indentation works for nested blocks and selected lines.
- Completion does not unexpectedly replace text or steal normal editor input.
- Highlighting and completion are driven by a shared, maintainable Python token/API definition.

## Phase 4 — Window manager, Flow zoom and Settings app

**Goal:** Give RobOS consistent window management and user-configurable presentation.

### Window manager
- [x] Add resize hit regions for all four window edges and corners, with combined edge flags for diagonal resizing.
- [x] Support horizontal, vertical and diagonal resizing with the pointer edge remaining anchored.
- [x] Enforce per-window minimum dimensions, clamp resizing to the desktop work area and keep title bars reachable after viewport changes.
- [x] Preserve maximize/restore state, minimize/focus ordering and editor widget position, dimensions and scrolling as windows resize.
- [x] Give window resizing its own drag lifecycle, separate from text selection, Flow canvas panning, wire dragging and node movement.

### Flow editor usability
- [x] Expand Flow zoom to a 20% overview minimum and 350% detail maximum, including zoom-aware node rendering and hit-testing transforms.
- [x] Anchor scroll zoom to the world coordinate under the cursor and retain middle-button/empty-canvas pan behavior.
- [x] Add FIT to the Flow toolbar; frame bounds include nodes, comments and frames and center the graph in the current canvas.
- [ ] Verify node hit-testing, selection, wires, minimap and inspector behavior at extreme zoom levels.

### Settings application
- [x] Add a Settings desktop shortcut and Start-menu entry with a dedicated managed Settings window.
- [x] Add Midnight, Graphite and Ocean themes plus Cyan, Blue, Purple, Green, Orange and Pink accents through the shared `RobOSTheme` palette.
- [x] Add a validated 80–120% UI scale preference and recalculate desktop coordinates, icons, windows and controls when it changes.
- [x] Add Compact, Balanced and Roomy density presets; use them for new windows and resize existing/restore bounds when the preference changes.
- [x] Apply palette changes immediately to all open windows and apply density/scale changes to existing windows and future window creation.
- [x] Persist theme, accent, UI scale and density in `config/programmable-robot-robos.json` on the client only; never write these preferences to robot/computer files.
- [x] Validate theme/accent/density enums and clamp/round UI scale; recover malformed config to safe defaults and provide Reset Defaults.

**Implementation status:** Window-edge/corner resize, minimum sizing and reachability, editor-widget relayout, Flow zoom and Fit to View, and the client-only Settings app are implemented. JUnit geometry/zoom regression tests, the full Gradle build including Fabric GameTests, in-process MCP verification and the GraalPy/regex smoke test all passed in CI run [50725331346](https://github.com/SilverWallDiscs/Programable-Robot/actions/runs/50725331346). Manual in-game verification remains pending for resize feel at all edges/corners, Flow hit-testing/wires/minimap/inspector at extreme zoom, and settings persistence after a client restart.

**Acceptance criteria**
- Windows can be resized from edges and corners without breaking their contents.
- Flow graphs remain usable at both overview and detail zoom levels.
- Settings survive a client restart and do not affect server-side robot execution.

## Phase 5 — Computer model, collision and interaction

**Goal:** Replace the simplified computer block with the complete RobOS workstation model and make its physical and interactive footprint match what players see.

- [x] Migrate the supplied `robos_pc.bbmodel` and both texture atlases into permanent Blockbench/resource locations.
- [x] Point the blockstate, full item model and section-local block models at permanent model and texture resources.
- [x] Split the 32-block-tall visual into lower and upper 16-block section-local models so rendering stays inside each chunk section; preserve the complete model for the held/inventory item.
- [x] Map the workstation body and animated display to separate texture sprites. The 32×576 display atlas is packaged as 18 vertical 32×32 frames (frametime 6); the monitor keeps its centered UV crop `[2, 4, 14, 12]`, sampling the intended 24×16 image region within each frame.
- [x] Keep render-layer selection per assigned texture sprite. Minecraft 26.1+ selects the terrain layer automatically for each quad from the sprite's alpha properties, so the two-texture model deliberately avoids a block-wide render-layer override ([Fabric 26.1 rendering changes](https://fabricmc.net/2026/03/14/261.html)).
- [x] Add north/east/south/west blockstate variants and rotate the paired model together.
- [x] Remove the temporary staged model and texture files; the permanent Blockbench project is the retained editable source.
- [x] Replace the oversized simplified collision/selection geometry with a full lower workstation footprint and an upper monitor/rear-chassis footprint rotated for each facing.
- [x] Apply the same intended shape to collision and selection on both halves, leaving the front screen/keyboard approach clear where the model has no upper-half geometry.
- [x] Normalize clicks on either block half to the lower-half Block Entity, preserving the existing RobOS open-payload route and single computer-owned filesystem.
- [x] Preserve paired placement, matching-half/facing neighbor validation, pair removal and single-drop handling when either half is broken.
- [x] Add JUnit regressions for all four upper-half shapes, lower footprint, placement facing, click-to-Block-Entity position, model variants, local model bounds, textures, the 18-frame 32×32 display atlas and its centered monitor UV crop.
- [x] Add the following in-game acceptance checklist for the remaining visual/world lifecycle checks.

**Manual in-game verification — pending**

- [ ] Place the computer in all four horizontal orientations and confirm the monitor faces the player and both halves align with no gap or seam.
- [ ] Walk against the lower case and upper monitor; confirm collision follows the visible workstation while selection reaches the keyboard, body and monitor surfaces.
- [ ] Right-click the keyboard/body and the monitor; confirm both open the same RobOS instance and retain the same computer files/Fleet profile.
- [ ] Break the upper half, then repeat with the lower half in a separate placement; confirm no orphan half remains and the computer drops exactly once.
- [ ] Unload and reload the containing chunk; confirm both halves, facing, Block Entity data and RobOS access are restored.

**Acceptance criteria**

- The workstation uses only permanent model/texture resource locations, with no remaining temporary staging paths in the project.
- All four horizontal facings render from matching two-half models; the sprite layer choice is per texture.
- The lower and upper halves have matching collision/selection bounds and both intended surfaces route to one Block Entity.
- Breaking either half cannot leave an invalid or inaccessible workstation.

**Implementation status:** Code, resources, geometry/interaction regressions, the 18-frame 32×32 display animation and centered monitor UV crop, full Gradle build, Fabric GameTests, shaded JAR packaging, in-process MCP verification and embedded GraalPy/regex smoke tests passed in CI [run 50732968990](https://github.com/SilverWallDiscs/Programable-Robot/actions/runs/50732968990). Manual world/render verification above remains pending; the phase is not considered fully accepted until those checks are exercised in-game.


## Phase 6 — Interactive Documentation Browser

**Goal:** Replace the RTF help experience with a searchable, navigable documentation app inside RobOS.

- [ ] Convert the existing Documentation desktop app into a fake in-world web browser/documentation viewer; no external internet connection is required.
- [ ] Build a browser-like layout with a top navigation/header area, page title or address field, category sidebar, search field and scrollable content area.
- [ ] Support internal page navigation, back/forward where practical, category indexes, search results and clickable cross-references.
- [ ] Render readable headings, paragraphs, code examples, tables, callouts and copy-code actions.
- [ ] Document the Python Robot API, including function signatures, parameters, return values, required upgrades, behavior and examples (for example `name()`, `move()`, `look()`, `break()` and `use()`).
- [ ] Include documentation for sensors, movement, world interaction, inventory, files, automation, upgrades, Robot Fleet, RobOS Flow, MCP setup and administration.
- [ ] Migrate the useful information from all existing RTF help pages, tutorials and examples before removing their old references.
- [ ] Generate or validate API reference sections from the actual Robot API/registry definitions where possible, avoiding a manually duplicated API catalog.
- [ ] Reuse the Flow node registry for node documentation and keep generated documentation checks in the build.
- [ ] Include beginner tutorials, complete examples, troubleshooting and permission/Security Lock explanations.
- [ ] Keep bundled documentation read-only and versioned with the mod.

**Acceptance criteria**
- Documentation opens from the desktop and works fully offline inside RobOS.
- Users can search for a function and navigate to its reference and examples.
- Documented APIs, parameters and Flow nodes match the implementation.

## Phase 7 — Small RobOS applications and games

**Goal:** Add lightweight apps that make the desktop feel like a complete operating environment.

### Minesweeper
- [x] Add a Minesweeper app with configurable board sizes/difficulty.
- [x] Implement mine placement, adjacent-mine counts, reveal, flood reveal, flags, win/loss states and restart.
- [x] Add a timer and mine counter.
- [x] Keep the game responsive to window resizing and UI scale changes.

### Snake
- [x] Add a Snake app with keyboard controls, food spawning, collision, score and restart.
- [x] Add difficulty/speed progression and a game-over state.
- [x] Keep movement on a controlled tick/update interval rather than per-frame unbounded work.
- [x] Keep both games client-side; they must not consume robot runtime workers or create unnecessary server traffic.
- [x] Integrate both apps with normal window focus, minimize, restore, close and resize behavior.
- [x] Keep best-score persistence optional; current scores remain session-local so the games do not write computer, robot or server data.

**Implementation status:** Minesweeper and Snake are integrated into desktop icons, Start menu, managed windows, input routing and the client tick loop. The JUnit suites cover game rules, bounded updates, score/speed progression, collision, desktop routing and absence of server packets. Manual visual/gameplay acceptance against the generated JAR is still required before the phase can be considered fully accepted.

**Acceptance criteria**
- Both games launch from desktop icons and behave correctly while other RobOS windows are open.
- Game updates remain bounded and independent of server-side robot execution.

## Phase 8 — Integration, regression and release readiness

**Goal:** Verify the complete RobOS experience as one system.

- [ ] Test opening RobOS with multiple authorized robots, including Security Lock cases, without manual refresh.
- [ ] Test Python files, Flow files, paired `.py`/`.rflow` files, explicit Run actions, save and stop.
- [ ] Test desktop file creation, editing, moving, deletion and persistence across client/server restarts.
- [ ] Test Python syntax highlighting, indentation, completion, selection and large-file behavior.
- [ ] Test resizing, maximizing, minimizing, UI scales, themes and all Settings preferences.
- [ ] Test Flow zoom, panning, node hit-testing, wires, minimap and debugging visuals.
- [ ] Test the new computer model, all collision/selection surfaces, both block halves, drops and chunk reload.
- [ ] Test Documentation Browser search, navigation, examples and API accuracy.
- [ ] Test Minesweeper and Snake at different window sizes and while other apps are active.
- [x] Run layered Robot Fleet regression coverage: live Fabric GameTests cover production target-adapter delivery, rollback/retry, duplicate suppression, lease renewal/retention/release, unloaded and Security-Lock targets, and an integrated saved-group batch with rejected, inaccessible, offline and accepted robots plus Task Manager state transitions; JUnit covers low-battery policy, production batch orchestration, per-robot partial failure and critical rollback recovery (CI run [50713357046](https://github.com/SilverWallDiscs/Programable-Robot/actions/runs/50713357046)).
- [x] Run the full Gradle test/build pipeline and confirm GitHub Actions passes (CI run [50713357046](https://github.com/SilverWallDiscs/Programable-Robot/actions/runs/50713357046): all required live Fabric GameTests, JUnit regressions, production Fleet adapter and batch integration, Task Manager snapshot integration, shaded JAR, MCP distribution checks and embedded GraalPy/regex smoke tests passed; installable 3.9.0 JAR uploaded as artifact `Programmable-Robot-3.9.0-Minecraft-26.4`).
- [ ] Review logs for client exceptions, server exceptions, malformed packets, data migration failures and resource-loading errors.
- [x] Publish a complete project README and consolidate the 3.9.0 changelog/version notes; link the Fleet and MCP administrator guides from the project entry point.
- [x] Add `docs/robos/release-validation.md`, mapping the Phase 8 areas to existing JUnit/Fabric GameTests/CI checks and separating automated evidence from manual client/server gates.
- [ ] Execute the release matrix against the exact candidate JAR in a live Minecraft 26.4 client/server, review both logs and record the artifact SHA-256. Phase 7 game-app checks remain blocked until Minesweeper and Snake exist.

## Recommended execution order

1. Phase 1 — Critical fixes and reliability.
2. Phase 2 — Desktop filesystem and context menus.
3. Phase 3 — Python editor improvements.
4. Phase 4 — Window manager, Flow zoom and Settings app.
5. Phase 5 — Computer model, collision and interaction.
6. Phase 6 — Interactive Documentation Browser.
7. Phase 7 — Small RobOS applications and games.
8. Phase 8 — Integration, regression and release readiness.

## Definition of done

A phase is complete only when its implementation, relevant automated tests and in-game verification are finished, its acceptance criteria pass, and this file is updated. A feature that merely compiles is not considered complete.

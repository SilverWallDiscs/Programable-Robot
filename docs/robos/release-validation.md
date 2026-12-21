# RobOS release validation matrix

**Target:** branch `v3.9.0`, Minecraft 26.4, Fabric Loader 0.20.1+, Fabric API 0.169.4+26.4, Java 25.

**Purpose:** keep automated regression evidence separate from checks that require a running client, a real world and a server restart. A green CI run proves the listed automated gates only; it does not sign off rendered UI or input behavior.

## Automated coverage

| Area | Automated evidence in this branch | What it proves (and what it does not) |
|---|---|---|
| Robot discovery and Security Lock | `RobOSExplorerGameTests#explorerSnapshotFiltersOwnedSecurityLockedRobots`, `ComputerExplorerSnapshotTest`, `RobotAccessPolicyTest`, `RobotDiscoveryPolicyTest`, `ComputerOpenPayloadRouteTest` | Viewer-filtered discovery, first-open payload routing and codec behavior. It does not prove a player's complete visual desktop session. |
| Computer-owned desktop files | `ComputerDesktopFileSystemTest` | Create, edit, restore snapshots, move/delete, namespace isolation and storage limits. A real server stop/restart round-trip remains a manual gate. |
| Python and Flow entry points | `RobotMainProgramPolicyTest`, `FlowCompilerTest`, `FlowExecutionServiceTest`, plus the embedded-runtime CI smoke test | Selection and compilation rules, including explicit Python execution when both root entry files exist. It does not replace running a user's saved programs in a world. |
| Python editor | `RobOSCodeEditorTest` | Tokenization, indentation, smart Enter, selection and completion logic. It does not prove Minecraft screen focus, mouse hitboxes or OS keyboard input delivery. |
| Window manager and Flow zoom | `RobOSWindowGeometryTest`, `RobOSFlowZoomTest` | Resize constraints, reachability, cursor-anchored zoom and fit transforms. Node/wire/minimap hit-testing still needs visual client validation. |
| Computer model and collision | `ComputerModelAssetsTest`, `ComputerBlockGeometryTest`, CI Blockbench/resource verification | Resource structure, geometry metadata and expected hit/collision shapes. It does not prove that every rendered orientation looks correct in a live world. |
| Documentation | `RobOSDocumentationTest`, `DocumentationBrowserLayoutTest`, `verifyRobOSDocumentation` | Bundled offline pages, internal references, generated API/Flow documentation and browser layout logic. It does not prove keyboard typing or scrolling in the live screen. |
| Robot Fleet | Fleet policy/service/lifecycle/batch JUnit tests and the live `fleetBatchAssignmentIntegratesSavedProfileLiveAdaptersAndRecovery` GameTest | Server-side delivery, skip/failure isolation, rollback, duplicates, leases and Task Manager state transitions. |
| MCP and packaged runtime | MCP config/security/rate-limit/run-handle tests, `Verify in-process MCP distribution`, `Smoke-test embedded GraalPy and regex language` | Shaded SDK distribution, authentication/security regressions and embedded runtime startup. It does not authorize exposing the endpoint beyond loopback. |
| Desktop games | `RobOSMinesweeperTest`, `RobOSSnakeTest`, `RobOSGamesIntegrationTest` | Mine generation/flood fill/flags/win-loss/timer, fixed-tick snake movement/food/score/collision/pause, desktop routing, client-only execution and resize-aware cell sizing. |

CI runs the full Gradle test/check/build pipeline, including live Fabric GameTests, documentation verification, shaded JAR creation, in-process MCP packaging checks, embedded GraalPy/regex smoke tests and artifact upload.

## Manual in-game release gates

Run these against the exact JAR produced by the candidate CI run. Use a disposable test world first, then a copy of an existing world for upgrade/persistence checks.

- [ ] Install on a clean Minecraft 26.4 Fabric client and dedicated server with Java 25. Confirm both start without mod-loading errors.
- [ ] Open RobOS with several nearby robots: an owner-locked robot, an unclaimed locked robot, an unlocked robot, a foreign-locked robot and an antenna-range robot. Confirm the first desktop snapshot is correct without pressing Refresh.
- [ ] Open and save a Python file and a `.rflow` file. With both `main.py` and `main.rflow` present, test the default Run action and the explicit Run Python action separately. Stop each active program and confirm its final state/log.
- [ ] Create, edit, rename/move and delete computer-owned desktop files and folders. Close/reopen RobOS, then stop and restart the server and confirm the remaining files persist and stay separate from robot workspaces.
- [ ] Open a representative Python file and test highlighting, Tab/Shift+Tab, smart Enter, selected-line indentation, Ctrl+Space completion, selection, a large file and ordinary typing/paste.
- [ ] Resize windows from all edges and corners; maximize, minimize and restore. Change all themes, accents, density presets and UI scales. Restart the client and confirm preferences persist.
- [ ] In Flow, test 20% and 350% zoom, cursor-anchored zoom, panning, FIT, node selection/dragging, wire creation, comments/frames, minimap and inspector hit-testing.
- [ ] Place the computer facing north, east, south and west. Inspect the full two-block model, animated display, screen/keyboard access, rear/side geometry, collision/selection, breaking either half and chunk unload/reload.
- [ ] Open Documentation. Type into Search (including backspace, select-all and paste), open a result, navigate between categories/pages, use a cross-reference, scroll long content and copy a code example. Confirm the input is visibly editable and actually receives keyboard text.
- [ ] Play Minesweeper on Beginner, Classic and Expert boards; verify safe first reveal, number counts, flood reveal, right-click flags, win/loss, timer and reset. Resize the window and change UI scale while the board is open.
- [ ] Play Snake using WASD and arrow keys; verify food, score, speed increase, pause/resume, wall/self collision and restart. Keep another RobOS window active and confirm visible games update without sending server packets; minimize and restore each game.
- [ ] Exercise Fleet with mixed eligible, locked, unloaded, busy and rejected targets. Confirm per-target summaries/logs, retry behavior and that one failure does not alter another robot's workflow.
- [ ] Review client and server logs after the session for exceptions, malformed packets, resource-loading failures, persistence/migration warnings and repeated errors. Record the exact artifact SHA-256 and CI run.

### Phase 7 dependency: desktop games

Minesweeper and Snake are now implemented as client-only RobOS applications. Their final visual and multi-window acceptance steps are included in the manual release gates above and remain subject to in-game verification.

### Explicitly unverified client behavior

The automated documentation tests verify search-query logic and layout, not the native Minecraft input event pipeline. The latest native search-widget wiring must still pass the live typing/paste/navigation check above. The same distinction applies to rendered textures, mouse hit-testing, Flow canvas interaction and settings persistence.

## Sign-off record

Do not publish a version tag until all applicable manual gates pass. Record:

- Candidate commit SHA and GitHub Actions run URL.
- Downloaded JAR SHA-256 and Minecraft/Fabric/Java versions.
- Test world type (new world or upgraded copy) and server restart performed.
- Any client/server warnings or exceptions, with the relevant log excerpts.
- The owner and date of the manual acceptance pass.

CI artifact upload alone is not a release and does not close Phase 8.

# Programmable Robot

Programmable Robot is a Fabric mod that adds programmable robots, an in-world RobOS computer, Python and visual Flow programming, automation, and optional local MCP integration.

**Development line:** 3.9.0 for Minecraft 26.4. This branch is still unreleased; a successful CI artifact is a development build, not a published release.

## Requirements

- Minecraft 26.4.
- Fabric Loader 0.20.1 or newer.
- Fabric API 0.169.4+26.4.
- Java 25 or newer for the game server and client.

Install the mod JAR on the dedicated server and on each client that needs the RobOS interface. Keep the Fabric API version compatible with Minecraft 26.4.

## Install

1. Install Fabric Loader for Minecraft 26.4 and Java 25.
2. Install the matching Fabric API build.
3. Place the Programmable Robot JAR in the `mods` folder on the server and the participating clients.
4. Start the server and client. Check the game logs for mod-loading errors before opening a world.
5. Place a Computer block and interact with it to open the RobOS desktop.

RobOS includes an offline Documentation app with the quick-start guide, Python API reference, tutorials, examples, Flow nodes, administration and troubleshooting pages.

## Main systems

- **Programmable robots:** Python programs with the embedded GraalPy runtime, robot upgrades, files, logs, inventory and world-interaction APIs.
- **RobOS Flow:** a visual workflow editor with typed nodes, validation, compilation, templates and debugging.
- **RobOS desktop:** computer-owned files, context menus, a Python editor, Task Manager, Fleet management, Settings, the offline Documentation Browser, Minesweeper and Snake.
- **Computer workstation:** a two-block model with directional variants, an animated display and matching interaction/collision geometry.
- **Robot Fleet:** saved groups and roles, server-side eligibility checks, bounded task delivery, rollback and per-robot coordination leases.
- **Optional MCP server:** runs inside the Minecraft server process, is disabled by default and binds only to `127.0.0.1`.

## Documentation

- [RobOS quick-start and in-game documentation catalog](src/main/resources/assets/programmable_robot/computer/docs/catalog.json)
- [RobOS roadmap](docs/robos/ROADMAP.md)
- [RobOS release validation matrix](docs/robos/release-validation.md)
- [Fleet Management](docs/robos/fleet-management.md)
- [Task Manager](docs/robos/task-manager.md)
- [MCP integration and administrator setup](docs/robos/mcp-integration.md)
- [Expanded robot capabilities](docs/robos/expanded-capabilities.md)
- [Flow editor controls](docs/flow/editor-controls.md)
- [Flow node reference](docs/flow/nodes.md)
- [Versioning policy](VERSIONING.md)
- [Changelog](CHANGELOG.md)

### MCP security defaults

MCP is optional and disabled by default. It does not expose a LAN or Internet listener. Enable it only after configuring individual bearer-token credentials and scopes; workflow run and stop permissions require additional server-side opt-ins. Follow the [MCP administrator guide](docs/robos/mcp-integration.md) and do not forward the port directly to the public Internet.

## Build from source

Use Java 25 and Gradle 9.8. On Windows run `gradlew.bat build`; on Linux or macOS run `./gradlew build`.

Useful verification tasks:

~~~shell
./gradlew test
./gradlew verifyFlowNodeDocs verifyRobOSDocumentation
./gradlew runGameTest
./gradlew build
~~~

The GitHub Actions build also verifies supplied Blockbench assets, runs the regression/GameTest pipeline, checks the shaded MCP distribution, smoke-tests embedded GraalPy and regex, and uploads the installable mod JAR as a workflow artifact.

## Development and release status

The `v3.9.0` branch is an active development line. Phase 8 is an integration/release-readiness pass: CI results and the manual in-game acceptance matrix are tracked separately. Do not treat a green build as proof that rendered UI, keyboard focus, block interactions or restart behavior have been manually accepted. A release tag is created only after the documented checks pass.

## License

Released under the MIT License. See [LICENSE](LICENSE).

# RobOS Model Context Protocol (MCP) integration

**Status:** planned roadmap item. This document describes the target design; no MCP endpoint or MCP tools are implemented yet.

## Goal

Allow compatible AI clients to inspect and operate permitted RobOS robots through the Model Context Protocol (MCP), without giving the model unrestricted access to the Minecraft server, Python runtime or filesystem.

MCP is an integration surface over existing server-side RobOS capabilities. It is not a replacement for the RobOS desktop, RobOS Flow, RobotApi or GraalPy.

## Proposed architecture

Prefer an optional `robos-mcp` companion module/process that implements MCP and talks to the Fabric mod through a narrow authenticated local bridge. This keeps protocol libraries and HTTP lifecycle concerns away from the Minecraft tick thread and reduces the chance of Fabric classloader conflicts.

The architecture spike must compare this approach with embedding the MCP Java SDK directly in the server. The final choice must preserve the security and threading constraints below.

- **Minecraft mod:** remains the sole authority for robot state, access checks, workflow validation and world actions.
- **Local bridge:** loopback-only, authenticated, typed operations; no arbitrary code evaluation. It queues reads/mutations onto the Minecraft server thread and returns bounded results.
- **MCP companion:** implements MCP protocol discovery, tools, resources and prompts. It may expose local stdio for MCP hosts that launch it, and Streamable HTTP for remote clients.
- **MCP host:** the AI application or agent that connects to the companion. Its confirmation UI is an additional safeguard, not a substitute for server-side permissions.

## Initial tools

### Read-only tools (default profile)

| Tool | Purpose |
|---|---|
| `robots_list` | List only robots visible to the credential's robot allowlist. |
| `robot_status` | Read name, dimension, position, battery, charging and running state. |
| `robot_inventory` | Read permitted robot inventory and held item. |
| `robot_inspect` | Read bounded nearby block/entity information using existing RobotApi semantics. |
| `robot_logs_read` | Read a bounded tail of a robot log. |
| `robot_files_list` | List files/directories allowed by RobOS file policy. |
| `robot_file_read` | Read one permitted text file within existing size limits. |
| `workflow_validate` | Deserialize and validate a saved .rflow file without running it. |
| `workflow_run_status` | Read state, active node, last error and bounded execution history for an existing run. |

### Mutating tools (disabled unless explicitly enabled)

| Tool | Purpose | Safety gate |
|---|---|---|
| `workflow_run_saved` | Run a saved .rflow file by robot UUID and relative path. | Explicit server config scope; server validates and compiles the saved graph; never accepts generated Python or inline code. |
| `workflow_stop` | Stop a currently running workflow. | Explicit server config scope and robot access check. |

No generic `python_exec`, shell, unrestricted file write/delete, command execution or arbitrary world-edit tool is exposed in the initial release. New mutating tools require an explicit threat review, permission scope and audit tests.

Long-running workflow calls return a run handle quickly. The client then polls `workflow_run_status` or reads a run resource. Tool calls do not block an HTTP request while the robot performs a long task.

## Resources

Expose controlled, read-only context through stable URIs, for example:

- `robos://robots/{robotUuid}/status`
- `robos://robots/{robotUuid}/inventory`
- `robos://robots/{robotUuid}/logs/latest`
- `robos://robots/{robotUuid}/programs`
- `robos://docs/flow/nodes`
- `robos://docs/robot-api`

Each resource resolves the credential scope and robot allowlist again. Logs, inventory, file contents and coordinates must be bounded and omitted when the caller lacks permission.

## Prompts

Provide task templates that help a model plan using the existing RobOS API and workflow catalog:

- `create_patrol_workflow`
- `create_mining_workflow`
- `create_farming_workflow`
- `create_storage_transfer_workflow`
- `create_return_to_charge_workflow`

Prompts provide schemas, constraints and documentation; they do not execute a workflow. Execution remains a separate explicitly permitted tool call.

## Transport and authentication

Target the current Model Context Protocol specification revision `2026-07-28` using the official Java SDK. Verify interoperability with older MCP clients before claiming compatibility.

- Local companion connections may use MCP stdio when the MCP host launches the companion process.
- Remote connections use Streamable HTTP. Bind local-only mode to `127.0.0.1`.
- Keep MCP disabled by default. Remote binding requires explicit administrator opt-in.
- Authenticate every request. Map each credential to a stable principal, explicit read/write scopes and an allowlist of robot UUIDs.
- Remote Streamable HTTP requires TLS, Origin and Host validation, DNS-rebinding protection and rate/request limits.
- Credential issue, rotation and revocation must be available to the server administrator. Never write raw tokens to normal logs.
- The bridge itself remains loopback-only and authenticated even when the MCP companion is remotely reachable.

The MCP host's user-confirmation experience is useful but not trusted as the only authorization layer. Server-side policy decides whether a mutating tool is allowed.

## Threading and execution safety

MCP transport threads must never access live Minecraft objects or world state directly. All world/entity reads and mutations are scheduled on the authoritative server thread and return immutable bounded snapshots.

Workflow execution must go through the existing server-authoritative Flow pipeline:

1. Resolve the robot by UUID and check the credential's robot allowlist.
2. Recheck the existing robot access / Security Lock policy.
3. Resolve a safe relative path under that robot's program directory.
4. Load the saved `.rflow` file from the server.
5. Deserialize, validate, compile and enforce the configured Flow limits.
6. Start through the existing RobotPythonRuntime lifecycle.
7. Return a run handle and expose bounded progress through status resources/tools.

MCP must not bypass loop budgets, per-line pacing, runtime concurrency limits, workflow save rules or robot upgrades.

## Audit and observability

Every mutating operation records the credential principal, tool, robot UUID, timestamp, result and a short reason. Do not log bearer tokens, full workflow contents or sensitive file data.

All tools must have strict input schemas, response-size limits, timeouts, rate limits and concurrency quotas. Tool descriptions must identify side effects accurately so MCP hosts can present appropriate confirmation.

## Acceptance criteria

- MCP conformance tests pass for the targeted specification revision.
- A supported MCP desktop client can discover tools, resources and prompts.
- Local stdio mode starts and stops cleanly when launched by an MCP host.
- Streamable HTTP works with authentication and rejects invalid Origin/Host requests.
- Unauthenticated, read-only and write-scoped credentials behave differently as configured.
- A credential cannot access a robot outside its UUID allowlist or bypass Security Lock.
- Workflow execution always uses the server-side .rflow validator/compiler/runtime pipeline.
- No MCP request blocks the Minecraft tick thread or holds a request open for an entire robot workflow.
- Flooding, oversized payloads, server restart and companion disconnect tests do not crash or stall Minecraft.
- Documentation explains installation, client configuration, scopes, token rotation and safe remote deployment.

## Reference specifications and SDK

- [MCP specification overview](https://modelcontextprotocol.io/specification/2026-07-28/basic)
- [Streamable HTTP transport and security requirements](https://modelcontextprotocol.io/specification/2026-07-28/basic/transports/streamable-http)
- [MCP server tools](https://modelcontextprotocol.io/specification/2026-07-28/server/tools)
- [Official MCP Java SDK](https://github.com/modelcontextprotocol/java-sdk)
- [Java SDK server documentation](https://java.sdk.modelcontextprotocol.io/latest/server/)

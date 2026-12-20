# RobOS Model Context Protocol (MCP)

**Status:** integrated directly into the Programable Robot Fabric server, optional and disabled by default. MCP clients connect to the mod's HTTP endpoint; no companion JVM, extracted companion JAR, external bridge or separately installed MCP server is required.

## Architecture

```text
Minecraft Server
└── Programable Robot
    └── RobOS MCP Server
        ├── Official MCP Java SDK 2.2.1
        ├── Streamable HTTP adapter (JDK HttpServer)
        ├── Bearer-token authentication
        ├── Per-token scopes and robot UUID allowlists
        ├── MCP Tools, Resources and Prompts
        ├── Existing RobotMcpService
        └── Bounded Minecraft server-thread task queue
```

The official MCP Java SDK is shaded into the mod JAR and its packages are relocated to avoid classpath collisions with Minecraft and other Fabric mods. HTTP and protocol handling run on bounded daemon workers. Operations that read live robots, inventories, logs, files, positions or workflows are dispatched to the authoritative Minecraft server thread and re-check permissions in RobotMcpService.

The endpoint implements the modern stateless MCP protocol revision `2026-07-28` over Streamable HTTP at `/mcp`. It binds only to IPv4 loopback (`127.0.0.1`).

## 1. Enable MCP

Start the Minecraft server once with Programable Robot installed. The mod creates:

- `config/programmable_robot/mcp/mcp.json`

Default configuration:

```json
{
  "enabled": false,
  "httpPort": 39371,
  "requestsPerMinute": 60,
  "allowWorkflowRuns": false,
  "allowWorkflowStops": false,
  "tokens": []
}
```

Set `enabled` to `true` after adding one or more credentials to the `tokens` array, then restart the Minecraft server. Workflow runs and stops remain disabled unless the administrator separately enables them.

The local endpoint is:

`http://127.0.0.1:39371/mcp`

Set `httpPort` to an unused port between 1024 and 65535 if needed. This setting does not expose MCP to the LAN or Internet.

### Existing 3.8.x configuration

To avoid breaking existing servers, the former JSON property `bridgePort` is accepted as an alias for `httpPort`. Existing token entries, token hashes, Minecraft UUIDs, robot allowlists and scopes remain valid. The old companion bridge secret and extracted companion JAR are no longer used; after stopping the Minecraft server, you can remove `config/programmable_robot/mcp/bridge.secret` and `config/programmable_robot/mcp/robos-mcp-companion.jar`.

## 2. Create an agent token

Use the repository helper. Supply the Minecraft player UUID used by the robot's Security Lock and one or more explicit robot UUIDs. There is no wildcard robot permission.

```bash
python tools/create_mcp_token.py \
  --id local-assistant \
  --minecraft-player 00000000-0000-0000-0000-000000000001 \
  --robot 00000000-0000-0000-0000-000000000002 \
  --scope robots.list \
  --scope robots.status \
  --scope robot.inventory \
  --scope robot.logs \
  --scope program.list \
  --scope program.read \
  --scope flow.validate
```

The helper prints the plaintext token once and a JSON entry. Paste only the JSON entry into the `tokens` array in `mcp.json`. The config stores the SHA-256 hash, not the plaintext token. Store the plaintext token in the MCP client's secure credential/header configuration.

To rotate or revoke a credential, remove its entry from `mcp.json`, restart the Minecraft server, and replace the token in the client. Use separate tokens for different agents.

Available scopes:

| Scope | Permission |
|---|---|
| `robots.list` | List loaded robots in this credential's UUID allowlist. |
| `robots.status` | Read status, dimension, position, battery, upgrades and process state. |
| `robot.inventory` | Read item IDs, counts and the held stack. |
| `robot.logs` | Read a bounded tail of robot logs. |
| `program.list` | List permitted Python and Flow source files. |
| `program.read` | Read permitted `.py` and `.rflow` files. Config, tokens, secrets and log files are not exposed. |
| `flow.validate` | Validate and compile a saved `.rflow` file without executing it. |
| `workflow.run` | Request execution of a saved `.rflow`, only when the server also enables runs. |
| `workflow.status` | Poll a run handle created by the same credential. |
| `workflow.stop` | Stop a run handle created by the same credential, only when the server also enables stops. |

The Minecraft player UUID is checked against the robot's existing Security Lock on every robot operation. A robot display name or MCP client identity is never used as authorization.

## 3. Connect an MCP client

Configure the client to use Streamable HTTP:

- URL: `http://127.0.0.1:39371/mcp`
- Header: `Authorization: Bearer YOUR_TOKEN`
- Protocol revision: `2026-07-28`

The client must support the modern stateless MCP revision and custom bearer Authorization headers. Requests include the MCP method and protocol-version headers; named primitive requests also include `Mcp-Name`. A client that requires the legacy `initialize` handshake is not compatible with this endpoint.

Do not configure a local stdio command or launch a companion JAR. The server already runs inside Minecraft.

## 4. Connect from another machine

The mod deliberately has no remote listener. To use a remote MCP client, establish an SSH local port forward to the Minecraft host:

```bash
ssh -N -L 39371:127.0.0.1:39371 user@minecraft-host
```

Then configure the remote MCP client to connect to `http://127.0.0.1:39371/mcp` on its own machine and add the same bearer header. SSH encrypts the remote connection while the Minecraft server still receives a loopback connection. Do not expose port 39371 directly to the Internet or bind the mod to `0.0.0.0`.

## 5. Tools

Read-only tools:

- `list_robots`
- `get_robot_status`
- `get_robot_inventory`
- `get_robot_logs`
- `list_program_files`
- `read_program_file`
- `validate_workflow`

Workflow-control tools:

- `run_saved_workflow`: accepts only a saved `.rflow` path. Requires `allowWorkflowRuns=true`, the `workflow.run` scope, `confirm=true` and a reason of at least eight characters. It returns a run handle immediately.
- `get_workflow_status`: polls queued/running/finished state using the robot UUID and a run handle owned by the same credential.
- `stop_workflow`: requires `allowWorkflowStops=true`, the `workflow.stop` scope, `confirm=true`, an audit reason and a run handle owned by that exact credential.

Run handles are held in memory, capped at 128 and expire after six hours. They are not persistent job IDs and are lost on a server restart. Workflow execution is asynchronous from the MCP request's perspective; clients poll the handle for progress.

## 6. Resources and Prompts

Read-only Resources include:

- `robos://docs/flow/nodes`
- `robos://robots`
- Per-robot `status`, `inventory`, `logs` and permitted program-file metadata resources, filtered by token scopes.

Prompts include `safe_patrol_plan`, `safe_mining_plan`, `safe_farming_plan`, `safe_return_to_charge` and `safe_storage_transfer_plan`. Prompts are planning templates; they do not execute actions.

## 7. Security and limits

- MCP is disabled by default. Workflow runs and stops are separately disabled by default.
- The HTTP listener binds only to `127.0.0.1`; non-loopback peer addresses are rejected.
- Every request requires a valid bearer token. Tokens are stored as SHA-256 hashes and map to a fixed Minecraft player UUID, explicit robot UUID allowlist and explicit scopes.
- Every tool re-checks its required scope, robot UUID allowlist and existing Minecraft Security Lock in `RobotMcpService` on the server thread.
- Host and Origin are checked against loopback addresses and the configured port to mitigate DNS rebinding.
- Request bodies are limited to 64 KiB, responses to 512 KiB, and concurrent requests are bounded. The configured per-principal rolling-window rate limit is also enforced.
- The endpoint validates MCP protocol/method/name headers and applies a short request deadline. The server-thread task queue has its own bounded timeout.
- Program reads exclude `config/`, hidden paths, `logs/latest.log`, and names containing `secret` or `token`. File contents are capped at 256 KiB.
- Tool calls are audited without logging bearer tokens or program contents.
- MCP does not expose arbitrary Python execution, shell/console commands, host filesystem access, generic file writes/deletes, direct inventory mutation or generic world editing.
- Workflow runs are the only MCP operations that can indirectly cause in-world changes. They accept only saved and server-validated `.rflow` files and require server-wide opt-in, credential scope and explicit confirmation.

## 8. Verification status

GitHub Actions verifies Java compilation, the shaded mod JAR, the in-process MCP SDK distribution, the existing GraalPy/regex smoke test and the unit suite. A real MCP client connection, dedicated-server restart, simultaneous-client behavior and workflow run/stop still require in-game acceptance testing.

## References

- [MCP Streamable HTTP specification (2026-07-28)](https://modelcontextprotocol.io/specification/2026-07-28/basic/transports/streamable-http)
- [Official MCP Java SDK](https://github.com/modelcontextprotocol/java-sdk)
- [MCP server tools](https://modelcontextprotocol.io/specification/2026-07-28/server/tools)
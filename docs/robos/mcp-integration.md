# RobOS Model Context Protocol integration

RobOS exposes an optional Model Context Protocol (MCP) integration for external AI clients. The MCP SDK runs in a standalone companion JVM; it is not loaded into the Fabric mod's classloader and never runs on the Minecraft tick thread.

This integration is disabled by default. Its Fabric-side bridge binds only to `127.0.0.1`; remote access is provided by the companion's Streamable HTTP transport and requires TLS, an exact allowed Host and a bearer token. The companion is bundled inside `programmable-robot-*.jar` and automatically extracted on server startup; a separate companion download is not required.

## Architecture

```text
MCP host / AI client
        |
        | STDIO or Streamable HTTP (MCP 2026-07-28)
        v
RobOS MCP companion (separate Java process, SDK 2.2.1)
        |
        | authenticated loopback POST, bounded JSON
        v
Fabric mod bridge (127.0.0.1:39371)
        |
        | dispatch on Minecraft server thread
        v
Robot UUID allowlist + Minecraft Security Lock + Robot API
```

The companion uses the official Java SDK `io.modelcontextprotocol.sdk:mcp:2.2.1` and the stateless 2026-07-28 Streamable HTTP transport. The Fabric mod has no dependency on the MCP SDK or Jetty. The internal bridge accepts only loopback POST requests, rejects any `Origin` header, validates `Host`, checks a separate bridge secret, and limits request/response sizes. The companion validates HTTP bearer tokens before forwarding a request. All world/entity reads and actions are dispatched to the Minecraft server thread and checked again there.

## 1. Enable the local bridge

Start the Minecraft server once with RobOS installed. The mod creates:

- `config/programmable_robot/mcp/mcp.json`
- `config/programmable_robot/mcp/bridge.secret`
- `config/programmable_robot/mcp/robos-mcp-companion.jar` (extracted from the installed mod JAR and refreshed when the bundled companion changes)

The default config is intentionally disabled:

```json
{
  "enabled": false,
  "bridgePort": 39371,
  "requestsPerMinute": 60,
  "allowWorkflowRuns": false,
  "allowWorkflowStops": false,
  "tokens": []
}
```

The bridge secret is generated randomly once and is never printed in the server log. On POSIX filesystems the mod attempts owner-read/write permissions; on Windows it inherits the config directory's ACL. Keep both files private and do not upload them to source control or share the secret with another server.

Set `enabled` to `true` after creating one or more tokens. Keep `allowWorkflowRuns` and `allowWorkflowStops` false for read-only use.

## 2. Generate a per-agent access token

Use the helper included in the repository. Supply the Minecraft player UUID used by the Security Lock and one or more explicit robot UUIDs. There is no wildcard robot permission.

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

The script prints the plaintext token once and a JSON entry. Paste only the JSON entry into the `tokens` array in `mcp.json`. The config stores the SHA-256 hash, not the plaintext token. Put the plaintext value in the MCP host's environment as `ROBOS_MCP_ACCESS_TOKEN`. To rotate or revoke a credential, remove its entry from `mcp.json`, restart the Minecraft server, and replace the token in the MCP host.

Available scopes:

| Scope | Permission |
|---|---|
| `robots.list` | List loaded robots in this credential's UUID allowlist. |
| `robots.status` | Read robot status, dimension, position, battery, upgrades and process state. |
| `robot.inventory` | Read item IDs, counts and the held stack. |
| `robot.logs` | Read a bounded tail of robot logs. |
| `program.list` | List allowed Python and Flow source files. |
| `program.read` | Read allowed `.py` and `.rflow` files. Config, token, secret and log files are not exposed by this scope. |
| `flow.validate` | Validate and compile a saved `.rflow` file without running it. |
| `workflow.run` | Request execution of a saved `.rflow` file, only when the server also enables runs. |
| `workflow.status` | Poll a run handle created by the same credential. |
| `workflow.stop` | Stop a run handle created by the same credential, only when the server also enables stops. |

Use separate tokens for separate agents or administrators. Scopes are applied when listing MCP tools and checked again by the Fabric bridge. The Minecraft player UUID is checked with the robot's existing Security Lock on every robot operation; an MCP client name or robot display name is never treated as Minecraft permission.

## 3. Connect a local MCP host over STDIO

Point your MCP host to the companion JAR that RobOS extracted automatically when the server started. No separate download or manual extraction is needed. Example host configuration:

```json
{
  "mcpServers": {
    "robos": {
      "command": "java",
      "args": [
        "-jar",
        "C:/Minecraft/config/programmable_robot/mcp/robos-mcp-companion.jar",
        "--bridge-port",
        "39371",
        "--bridge-secret-file",
        "C:/Minecraft/config/programmable_robot/mcp/bridge.secret"
      ],
      "env": {
        "ROBOS_MCP_ACCESS_TOKEN": "PASTE_THE_TOKEN_PRINTED_BY_THE_HELPER"
      }
    }
  }
}
```

The MCP host and companion must run on the same machine as the Minecraft server-side bridge. STDIO is intended for a local process started by an MCP host; MCP messages use stdin/stdout, so the companion writes diagnostics to stderr only.

## 4. Streamable HTTP

To expose the companion over HTTP on the server machine:

```bash
java -jar robos-mcp-companion-3.8.0.jar \
  --http \
  --bind 127.0.0.1 \
  --port 39372 \
  --bridge-port 39371 \
  --bridge-secret-file ./config/programmable_robot/mcp/bridge.secret
```

The default is loopback-only HTTP. It uses a stateless Streamable HTTP endpoint at `/mcp`; legacy GET/DELETE session streams are not used.

For remote clients, bind only when you have a valid TLS keystore. Also set the exact public Host and, if a browser-based client needs it, an explicit Origin:

```bash
ROBOS_MCP_KEYSTORE_PASSWORD="strong-keystore-password" \
ROBOS_MCP_ACCESS_TOKEN="your-token" \
java -jar robos-mcp-companion-3.8.0.jar \
  --http \
  --bind 0.0.0.0 \
  --port 39372 \
  --allowed-host mcp.example.net:39372 \
  --allowed-origin https://client.example.net \
  --keystore ./mcp-server.p12 \
  --bridge-port 39371 \
  --bridge-secret-file ./config/programmable_robot/mcp/bridge.secret
```

Non-loopback binding is rejected unless a keystore/password and an exact `--allowed-host` are supplied. Do not expose the Fabric bridge port. Expose only the companion's HTTPS `/mcp` endpoint through your firewall or reverse proxy. Keep `bridge.secret` on the same machine as the Fabric server and companion.

## Tools

Read-only tools:

- `list_robots`, `get_robot_status`, `get_robot_inventory`, `get_robot_logs`
- `list_program_files`, `read_program_file`
- `validate_workflow`

Workflow control tools (not exposed unless the token has the matching scope):

- `run_saved_workflow`: only saved `.rflow` files; requires `allowWorkflowRuns=true`, `confirm=true`, an eight-character reason, and the `workflow.run` scope. It returns a run handle immediately.
- `get_workflow_status`: polls queue/running/finished state using the robot UUID and run handle. Handles are held in memory, capped at 128, and expire after six hours.
- `stop_workflow`: requires `allowWorkflowStops=true`, `confirm=true`, an audit reason, the `workflow.stop` scope and a run handle owned by that exact credential. It cannot stop a workflow launched by a player or by a different MCP token.

A run handle is not a persistent job ID; it is lost when the server restarts or when it expires. Workflow execution is asynchronous from the MCP request's perspective: the tool returns after runtime admission and subsequent status calls poll progress.

## Resources and prompts

Read-only resources include:

- `robos://robots` plus per-robot `status`, `inventory`, `logs` and permitted program-file metadata resources, filtered by token scopes.
- `robos://docs/flow/nodes`, the bundled Flow node catalog.

Prompts include safe patrol, mining, farming, storage-transfer and return-to-charge planning. Prompts are planning templates; they do not execute actions.

## Limits and safety boundary

- MCP is off by default. Runs/stops are separately disabled by default.
- The local bridge binds to loopback only. It rejects Origin headers and unexpected Host values.
- Access tokens are stored as SHA-256 hashes; each token has a fixed Minecraft player UUID, an explicit robot UUID allowlist and explicit scopes.
- Rate limiting is per principal (default 60 requests/minute; config clamped to 1–600), bridge JSON bodies are capped at 64 KiB, responses at 512 KiB, and Minecraft-thread dispatch waits at most four seconds.
- Program reads exclude `config/`, `logs/latest.log`, hidden paths, and paths containing `secret` or `token`. File contents are capped at 256 KiB.
- The companion's public HTTP listener defaults to loopback. Non-loopback binding requires TLS and exact Host validation. Browser Origins are rejected unless explicitly allowlisted.
- Every robot access is rechecked against its explicit UUID allowlist and existing Security Lock. World/entity operations never run on the HTTP worker thread.
- There is no arbitrary Python execution, shell/command tool, generic filesystem access, direct inventory mutation, generic block placement or blueprint builder through MCP.
- Running a saved workflow is the only exposed operation that can indirectly cause in-world changes, and it requires both a server-wide opt-in and a credential-specific scope plus explicit confirmation and audit reason.

The MCP bridge and companion do not replace the in-game permissions or Task Manager. Use the normal RobOS UI for editing files, installing upgrades, or managing server policy.

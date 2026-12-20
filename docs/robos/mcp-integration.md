# RobOS Model Context Protocol (MCP)

**Status:** integrated, optional, and disabled by default. The first implementation phase provides authenticated, read-only tools over an in-process Streamable HTTP endpoint. Workflow execution tools, the RobOS settings UI, resources/prompts, and direct remote binding remain future work.

## Architecture

The MCP server runs inside the Programable Robot Fabric mod. No companion process, external bridge, or separately installed MCP server is required.

```text
Minecraft Server
└── Programable Robot
    └── RobOS MCP
        ├── Official MCP Java SDK (protocol and tools)
        ├── JDK HttpServer (Streamable HTTP adapter)
        ├── Token authentication and request limits
        ├── UUID allowlist and Security Lock checks
        ├── Read-only tool repository
        └── Minecraft server-thread task queue
```

The adapter binds only to 127.0.0.1. HTTP workers parse requests and run MCP dispatch; any live entity, inventory, log, position, or robot-workspace access is marshalled onto the authoritative Minecraft server thread. Responses are bounded snapshots, not live Minecraft objects.

The official Java SDK is shaded and relocated inside the mod to reduce conflicts with other Fabric mods. The HTTP adapter uses the JDK server rather than requiring an embedded Servlet/Jetty container.

## Current tools

| Tool | Current behavior |
|---|---|
| `list_robots` | Lists loaded robots that are both allowlisted and accessible to the configured principal. |
| `get_robot_status` | Reads UUID, name, dimension, position, battery, charging, remote-control and process state. |
| `get_robot_inventory` | Reads inventory slots, installed upgrades and held item identifiers/counts; does not expose item NBT. |
| `get_robot_logs` | Reads a bounded tail of up to 100 log lines. |
| `list_robot_files` | Lists the robot's virtual workspace files and directories. |
| `read_robot_file` | Reads one permitted virtual-workspace file, up to 64 KiB. |
| `validate_workflow` | Validates and compiles a saved `.rflow` with the existing Flow pipeline; it does not save or execute it. |
| `get_run_status` | Reads current execution state, workflow path, elapsed time, queue position and active node. |

Only loaded entities whose UUID appears in the allowlist are visible. A display name is never used for authorization.

## Not implemented yet

- `run_workflow` and `stop_robot` are not registered in this phase. The `execute_enabled` setting is reserved for a later phase and does not enable execution today.
- MCP Resources, Prompts, run handles for long-running operations, and a RobOS settings app are not implemented yet.
- The server does not expose arbitrary Python execution, shell/console commands, host filesystem paths, generic file writes/deletes, or arbitrary world mutation.
- The server does not bind to a LAN/public interface and does not provide direct remote HTTP/TLS access. Use a secure tunnel for a remote client.

## Enable local MCP

1. Start the Minecraft server once. The mod creates `config/programmable_robot_mcp.properties` and `config/programmable_robot_mcp.token`.
2. Open the properties file and set `enabled=true`.
3. Add robot entity UUIDs to `allowed_robot_uuids`, separated by commas. An empty allowlist grants access to no robots.
4. Keep `read_enabled=true` for read-only tools. Leave `execute_enabled=false`; execution tools are not available in this phase.
5. Restart the Minecraft server. Configuration is loaded at server start; changing the properties file while running does not hot-reload the listener.
6. Copy the token from `config/programmable_robot_mcp.token` into the MCP client's Authorization header. Never paste it into public logs, chat, issue trackers, or screenshots.

Default settings:

```properties
enabled=false
port=8765
read_enabled=true
execute_enabled=false
principal_uuid=<generated UUID>
allowed_robot_uuids=
max_requests_per_minute=120
max_in_flight=8
max_request_bytes=65536
request_timeout_ms=5000
```

The listener URL is `http://127.0.0.1:8765/mcp` unless you change the port. The mod binds IPv4 loopback only. The JDK HTTP server does not serve this endpoint on the LAN.

### Principal and Security Lock

`principal_uuid` is the Minecraft UUID used when the mod evaluates the robot's existing `canBeAccessedBy(UUID)` Security Lock rule. For a Security-Locked robot with an owner, set this property to that owner's exact UUID. Do not use the robot's name or an MCP client's self-declared identity. Robots without a Security Lock (or without an assigned owner) still require an allowlisted robot UUID.

### Token rotation and revocation

The raw bearer token is stored separately from the properties file. The server keeps only its SHA-256 digest in memory and does not log the token. To rotate it, stop the Minecraft server, remove `config/programmable_robot_mcp.token`, start the server to generate a new token, then update every client using the old token. To revoke MCP access completely, set `enabled=false` and restart the server.

On POSIX systems the token file is restricted to owner read/write permissions where supported. On Windows, protect the server's config directory with normal filesystem account permissions.

## Connect an MCP client

Configure the client for Streamable HTTP at:

`http://127.0.0.1:8765/mcp`

Add this request header:

`Authorization: Bearer YOUR_TOKEN`

The client must support the modern MCP revision `2026-07-28` and send the required `MCP-Protocol-Version`, `Mcp-Method`, and, for named primitives such as `tools/call`, `Mcp-Name` headers. Older clients that only implement the legacy `initialize` handshake are not compatible with this modern endpoint.

### Claude Desktop

Use Settings → Connectors → Add custom connector (wording may vary by client version), enter the HTTP URL above, and add the Authorization bearer header if the connector UI offers custom request headers. Do not configure this as a local stdio command: this server already runs inside Minecraft.

### Claude Code

With Claude Code, add an HTTP MCP server and provide the token as a header:

```sh
claude mcp add --transport http robos http://127.0.0.1:8765/mcp --header 'Authorization: Bearer YOUR_TOKEN'
```

Replace `YOUR_TOKEN` with the token file contents. Other MCP clients should use their equivalent Streamable HTTP transport and custom-header configuration.

## Remote client access

The mod intentionally has no remote listener in this phase. For a client running on another machine, establish an authenticated SSH local port forward to the Minecraft host, for example:

```sh
ssh -N -L 8765:127.0.0.1:8765 user@minecraft-host
```

Then connect the MCP client to `http://127.0.0.1:8765/mcp` on the client machine and use the same bearer header. Do not expose port 8765 directly to the Internet or bind it to `0.0.0.0`. Remote listener support, TLS termination guidance, and additional remote threat testing are not part of this phase.

## Security and limits

- MCP is disabled by default and listens only on IPv4 loopback.
- Every request requires a bearer token. Token comparison is performed using SHA-256 digests and a constant-time comparison.
- Every robot operation checks the exact robot UUID against the allowlist and re-checks the existing Security Lock rule on the Minecraft server thread.
- Host and Origin are restricted to local loopback names and the configured port to mitigate DNS rebinding. Requests from non-loopback peer addresses are rejected.
- Request bodies are bounded (default 64 KiB, configurable up to 256 KiB); file reads are capped at 64 KiB; logs are capped at 100 lines.
- A fixed-window rate limit, bounded HTTP worker pool, concurrent-request semaphore, and per-operation server-thread timeout protect the endpoint.
- Tool output contains only selected fields; inventory NBT and arbitrary filesystem data are not returned.
- Authentication failures and tool calls are audited without logging bearer tokens or file contents.
- `execute_enabled` is deliberately not wired to any mutating tool yet. Future execution must check explicit execution permission again on the server thread and use `FlowExecutionService` plus `RobotPythonRuntime` rather than a parallel execution path.

## Tests and verification

The initial unit tests cover Host/Origin rejection, required Accept media types, bearer-token digest comparison, and fixed-window rate limiting. CI is responsible for validating Java compilation, shaded dependency integration, and the existing test suite. An in-game dedicated-server test is still required to verify actual client interoperability, server restart behavior, and the HTTP listener lifecycle.

## References

- [MCP Streamable HTTP specification (2026-07-28)](https://modelcontextprotocol.io/specification/2026-07-28/basic/transports/streamable-http)
- [Official MCP Java SDK](https://github.com/modelcontextprotocol/java-sdk)
- [MCP server tools](https://modelcontextprotocol.io/specification/2026-07-28/server/tools)
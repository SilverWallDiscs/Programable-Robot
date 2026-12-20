#!/usr/bin/env python3
"""Generate a single-use RobOS MCP access token entry.

The plaintext token is printed once to stdout. Only its SHA-256 hash is written
into mcp.json, together with the explicit Minecraft identity, UUID allowlist,
and requested scopes.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import secrets
import sys
import uuid

SCOPES = {
    "robots.list", "robots.status", "robot.inventory", "robot.logs",
    "program.list", "program.read", "flow.validate",
    "workflow.run", "workflow.status", "workflow.stop",
}


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--id", required=True, help="Credential label (letters, digits, _ or -; max 32)")
    parser.add_argument("--minecraft-player", required=True, help="Minecraft player UUID used for Security Lock checks")
    parser.add_argument("--robot", action="append", required=True, help="Allowed robot UUID; repeat per robot")
    parser.add_argument("--scope", action="append", required=True, choices=sorted(SCOPES),
                        help="Permission scope; repeat for each permission")
    args = parser.parse_args()

    if not args.id or len(args.id) > 32 or not all(c.isalnum() or c in "_-" for c in args.id):
        parser.error("--id must contain 1–32 ASCII letters, digits, underscores or hyphens")
    try:
        player = str(uuid.UUID(args.minecraft_player))
        robots = list(dict.fromkeys(str(uuid.UUID(value)) for value in args.robot))
    except ValueError as exc:
        parser.error(f"invalid UUID: {exc}")
    if len(robots) > 24:
        parser.error("at most 24 robot UUIDs may be assigned to one credential")

    token = secrets.token_urlsafe(32)
    token_hash = hashlib.sha256(token.encode("utf-8")).hexdigest()
    entry = {
        "id": args.id,
        "tokenHash": token_hash,
        "minecraftPlayerUuid": player,
        "robots": robots,
        "scopes": sorted(set(args.scope)),
    }
    print("ACCESS TOKEN (copy to ROBOS_MCP_ACCESS_TOKEN; it cannot be recovered):")
    print(token)
    print("\nAdd this object to config/programmable_robot/mcp/mcp.json -> tokens:")
    print(json.dumps(entry, indent=2))
    print("\nDo not share the plaintext token or bridge.secret.", file=sys.stderr)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

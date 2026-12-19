#!/usr/bin/env python3
"""Pack a Blockbench modded-entity .bbmodel into Programmable Robot runtime resources.

Usage:
  python tools/pack_robot_model.py industrial_service_robot_vivos.bbmodel

The script extracts geometry, hierarchy, UV offsets and keyframes, gzip-compresses
the data deterministically, writes 8,000-character base64 resource chunks, and
copies the embedded texture to the mod's entity texture path.
"""
from __future__ import annotations

import argparse
import base64
import gzip
import json
import re
from pathlib import Path
from typing import Any

CHUNK_SIZE = 8_000
DEFAULT_OUTPUT = Path("src/main/resources/assets/programmable_robot")


def compact_element(element: dict[str, Any]) -> dict[str, Any]:
    allowed = ("uuid", "name", "type", "from", "to", "uv_offset", "faces", "export")
    compacted = {key: element[key] for key in allowed if key in element}

    # Minecraft's CubeListBuilder expects the unfolded box UV origin.
    # Blockbench stores the north-face rectangle instead when uv_offset is
    # absent, so restore the box origin by subtracting the cube's Z depth.
    if "uv_offset" not in compacted and "faces" in element and "north" in element["faces"]:
        depth = element["to"][2] - element["from"][2]
        north_uv = element["faces"]["north"]["uv"]
        compacted["uv_offset"] = [north_uv[0] - depth, north_uv[1] - depth]

    return compacted


def compact_group(group: dict[str, Any]) -> dict[str, Any]:
    allowed = ("uuid", "name", "origin", "rotation")
    return {key: group[key] for key in allowed if key in group}


def compact_animation(animation: dict[str, Any]) -> dict[str, Any]:
    animators: dict[str, Any] = {}
    for uuid, animator in animation.get("animators", {}).items():
        keyframes = []
        for keyframe in animator.get("keyframes", []):
            if keyframe.get("channel") not in ("rotation", "position"):
                continue
            keyframes.append({
                "channel": keyframe["channel"],
                "time": keyframe["time"],
                "interpolation": keyframe.get("interpolation", "linear"),
                "data_points": keyframe.get("data_points", []),
            })
        animators[uuid] = {"keyframes": keyframes}
    return {
        "name": animation["name"],
        "loop": animation.get("loop", "loop"),
        "length": animation["length"],
        "animators": animators,
    }


def extract_texture(model: dict[str, Any], output: Path) -> None:
    textures = model.get("textures") or []
    if not textures:
        raise ValueError("The Blockbench project contains no embedded texture.")
    source = textures[0].get("source", "")
    match = re.fullmatch(r"data:image/[^;]+;base64,(.+)", source, flags=re.DOTALL)
    if not match:
        raise ValueError("The first Blockbench texture is not an embedded base64 image.")
    raw = base64.b64decode(match.group(1), validate=True)
    texture_path = output / "textures" / "entity" / "robot" / "industrial_service_robot.png"
    texture_path.parent.mkdir(parents=True, exist_ok=True)
    texture_path.write_bytes(raw)
    print(f"Texture: {texture_path} ({len(raw)} bytes)")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("model", type=Path, help="Blockbench .bbmodel file")
    parser.add_argument("--output", type=Path, default=DEFAULT_OUTPUT,
                        help=f"Mod assets directory (default: {DEFAULT_OUTPUT})")
    args = parser.parse_args()

    model_path = args.model.resolve()
    if not model_path.is_file():
        raise SystemExit(f"Model file not found: {model_path}")

    model = json.loads(model_path.read_text(encoding="utf-8"))
    if model.get("meta", {}).get("model_format") != "modded_entity":
        raise SystemExit("Expected a Blockbench 'modded_entity' project.")

    data = {
        "resolution": model["resolution"],
        "elements": [compact_element(item) for item in model.get("elements", [])],
        "groups": [compact_group(item) for item in model.get("groups", [])],
        "outliner": model["outliner"],
        "animations": [compact_animation(item) for item in model.get("animations", [])],
    }
    required = {
        "body", "head", "left_arm", "right_arm", "left_leg", "right_leg"
    }
    names = {group["name"] for group in data["groups"]}
    missing = sorted(required - names)
    if missing:
        raise SystemExit("Missing required robot groups: " + ", ".join(missing))

    animation_names = {item["name"] for item in data["animations"]}
    expected = {
        "animation.robot.idle", "animation.robot.walk",
        "animation.robot.jump", "animation.robot.mine",
        "animation.robot.use", "animation.robot.slash",
        "animation.robot.sit_idle", "animation.robot.dance",
    }
    if not expected.issubset(animation_names):
        raise SystemExit("Missing animation clips: " + ", ".join(sorted(expected - animation_names)))

    output = args.output
    output.mkdir(parents=True, exist_ok=True)
    packed = json.dumps(data, separators=(",", ":"), ensure_ascii=False).encode("utf-8")
    compressed = gzip.compress(packed, compresslevel=9, mtime=0)
    encoded = base64.b64encode(compressed).decode("ascii")

    for old in output.glob("robot_model_data_*.b64"):
        old.unlink()
    chunks = [encoded[i:i + CHUNK_SIZE] for i in range(0, len(encoded), CHUNK_SIZE)]
    for index, chunk in enumerate(chunks):
        path = output / f"robot_model_data_{index}.b64"
        path.write_text(chunk + "\n", encoding="ascii")
        print(f"Model data: {path} ({len(chunk)} base64 characters)")

    extract_texture(model, output)
    if "right_tool" not in names:
        print("Warning: model has no 'right_tool' attachment; tools will fall back to 'right_item'.")

    print(
        f"Packed {len(data['elements'])} cubes, {len(data['groups'])} groups, "
        f"{len(data['animations'])} clips, {sum(len(a['animators']) for a in data['animations'])} animator tracks."
    )


if __name__ == "__main__":
    main()

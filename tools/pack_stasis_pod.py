#!/usr/bin/env python3
"""Pack the Stasis Pod Blockbench model, textures and dedicated Controller Station item model."""
from __future__ import annotations

import base64
import gzip
import json
import math
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/programmable_robot"


def read_chunks(prefix: str) -> str:
    paths = sorted(ROOT.glob(prefix + "_*.b64"),
                   key=lambda path: int(path.stem.rsplit("_", 1)[1]))
    if not paths:
        raise SystemExit(f"Missing {prefix} data chunks")
    indexes = [int(path.stem.rsplit("_", 1)[1]) for path in paths]
    if indexes != list(range(len(paths))):
        raise SystemExit(f"Non-contiguous {prefix} chunks: {indexes}")
    return "".join(path.read_text(encoding="ascii").strip() for path in paths)


def rotate(vector, rotation):
    x, y, z = vector
    rx, ry, rz = (math.radians(float(value)) for value in rotation)
    if abs(rx) > 1e-7:
        c, s = math.cos(rx), math.sin(rx)
        y, z = y * c - z * s, y * s + z * c
    if abs(ry) > 1e-7:
        c, s = math.cos(ry), math.sin(ry)
        x, z = x * c + z * s, -x * s + z * c
    if abs(rz) > 1e-7:
        c, s = math.cos(rz), math.sin(rz)
        x, y = x * c - y * s, x * s + y * c
    return x, y, z


def transform(point, chain):
    for origin, rotation in reversed(chain):
        relative = tuple(point[index] - origin[index] for index in range(3))
        rotated = rotate(relative, rotation)
        point = tuple(rotated[index] + origin[index] for index in range(3))
    return point


NORMALS = {
    "north": (0, 0, -1), "south": (0, 0, 1),
    "east": (1, 0, 0), "west": (-1, 0, 0),
    "up": (0, 1, 0), "down": (0, -1, 0),
}
FACE_BY_NORMAL = {value: key for key, value in NORMALS.items()}


def build_model(source: dict, closed: bool) -> dict:
    groups = {group["uuid"]: group for group in source["groups"]}
    elements = {element["uuid"]: element for element in source["elements"]}
    output = []

    def walk(node, chain, names):
        if isinstance(node, dict):
            group = groups.get(node["uuid"])
            if not group:
                return
            name = group["name"]
            # The actual player is rendered at Steve_Position by Minecraft.
            if name == "Steve_Position":
                return
            # Glass is only part of the closed animation endpoint.
            if name == "Glass" and not closed:
                return
            chain = chain + [(group.get("origin", [0, 0, 0]),
                              group.get("rotation", [0, 0, 0]))]
            names = names + (name,)
            for child in node.get("children", []):
                walk(child, chain, names)
            return

        element = elements.get(node)
        if not element or element.get("type", "cube") != "cube" or element.get("export", True) is False:
            return

        corners = [
            transform((x, y, z), chain)
            for x in (element["from"][0], element["to"][0])
            for y in (element["from"][1], element["to"][1])
            for z in (element["from"][2], element["to"][2])
        ]
        minimum = [min(point[i] for point in corners) for i in range(3)]
        maximum = [max(point[i] for point in corners) for i in range(3)]

        # The Close clip lowers the headset by 6.75 px onto the player's face.
        if closed and "VR_Headset" in names:
            minimum[1] -= 6.75
            maximum[1] -= 6.75

        # Blockbench origin is the center of the pod; Minecraft block models use
        # block-local coordinates, so center X/Z at 8 px.
        minimum = [minimum[0] + 8, minimum[1], minimum[2] + 8]
        maximum = [maximum[0] + 8, maximum[1], maximum[2] + 8]

        total_rotation = [
            sum(float(item[1][i]) for item in chain) for i in range(3)
        ]
        faces = {}
        for face, info in element.get("faces", {}).items():
            if not info or info.get("texture") is None:
                continue
            normal = NORMALS.get(face)
            if normal is None:
                continue
            turned = tuple(int(round(value)) for value in rotate(normal, total_rotation))
            target = FACE_BY_NORMAL.get(turned, face)
            uv = info.get("uv", [0, 0, 256, 256])
            face_data = {
                "uv": [round(float(value) / 16.0, 4) for value in uv],
                "texture": "#glass" if info.get("texture", 0) == 1 else "#pod",
            }
            if info.get("rotation") in (0, 90, 180, 270):
                face_data["rotation"] = info["rotation"]
            faces[target] = face_data

        north = element.get("faces", {}).get("north") or next(
            (face for face in element.get("faces", {}).values() if face), {}
        )
        depth = float(element["to"][2]) - float(element["from"][2])
        north_uv = north.get("uv", [0, 0, 256, 256])
        uv_offset = [
            round(float(north_uv[0]) - depth, 4),
            round(float(north_uv[1]) - depth, 4),
        ]
        output.append({
            "from": [round(value, 4) for value in minimum],
            "to": [round(value, 4) for value in maximum],
            "uv_offset": uv_offset,
            "faces": faces,
        })

    for root in source["outliner"]:
        walk(root, [], ())

    model = {
        "parent": "minecraft:block/block",
        "render_type": "translucent",
        "textures": {
            "pod": "programmable_robot:block/stasis_pod",
            "glass": "programmable_robot:block/stasis_pod_glass",
        },
        "elements": output,
    }
    return model


def main():
    packed = base64.b64decode(read_chunks("stasis_pod_data"))
    source = json.loads(gzip.decompress(packed))
    if len(source.get("elements", [])) != 133 or len(source.get("groups", [])) != 15:
        raise SystemExit("Unexpected Stasis Pod Blockbench geometry")
    group_names = {group["name"] for group in source["groups"]}
    if "Steve_Position" not in group_names or "VR_Headset" not in group_names:
        raise SystemExit("Stasis Pod model is missing the Steve_Position or VR_Headset group")

    output = ROOT / "models/block"
    output.mkdir(parents=True, exist_ok=True)
    for suffix, closed in (("open", False), ("closed", True)):
        model = build_model(source, closed)
        path = output / f"stasis_pod_{suffix}.json"
        path.write_text(json.dumps(model, separators=(",", ":")), encoding="utf-8")
        print(f"STASIS_POD_MODEL_OK state={suffix} cubes={len(model['elements'])}")

    # A dedicated item model contains its own closed-state geometry and both
    # texture references. It no longer relies on the block model as a parent,
    # which keeps the Blockbench UV atlas attached to the Controller Station.
    item_model = build_model(source, closed=True)
    item_model["gui_light"] = "front"
    item_model["display"] = {
        "gui": {
            "rotation": [25, 225, 0],
            "translation": [0, 0, 0],
            "scale": [0.22, 0.22, 0.22]
        },
        "ground": {
            "rotation": [0, 0, 0],
            "translation": [0, 2, 0],
            "scale": [0.14, 0.14, 0.14]
        },
        "fixed": {
            "rotation": [0, 0, 0],
            "translation": [0, 0, 0],
            "scale": [0.18, 0.18, 0.18]
        },
        "thirdperson_righthand": {
            "rotation": [75, 45, 0],
            "translation": [0, 2.5, 0],
            "scale": [0.16, 0.16, 0.16]
        },
        "firstperson_righthand": {
            "rotation": [0, 45, 0],
            "translation": [0, 0, 0],
            "scale": [0.16, 0.16, 0.16]
        }
    }
    if not any(face.get("texture") == "#pod"
               for element in item_model["elements"]
               for face in element["faces"].values()):
        raise SystemExit("Controller Station item model contains no pod-textured faces")
    if not any(face.get("texture") == "#glass"
               for element in item_model["elements"]
               for face in element["faces"].values()):
        raise SystemExit("Controller Station item model contains no glass-textured faces")
    item_output = ROOT / "models/item"
    item_output.mkdir(parents=True, exist_ok=True)
    (item_output / "stasis_pod.json").write_text(
        json.dumps(item_model, separators=(",", ":")), encoding="utf-8"
    )
    print(f"CONTROLLER_STATION_ITEM_OK cubes={len(item_model['elements'])} textures=pod+glass")

    texture_dir = ROOT / "textures/block"
    texture_dir.mkdir(parents=True, exist_ok=True)
    for index, name in ((0, "stasis_pod.png"), (1, "stasis_pod_glass.png")):
        raw = base64.b64decode(read_chunks(f"stasis_pod_texture_{index}"))
        if not raw.startswith(b"\x89PNG\r\n\x1a\n"):
            raise SystemExit(f"Invalid Stasis Pod texture {index}")
        (texture_dir / name).write_bytes(raw)
        print(f"STASIS_POD_TEXTURE_OK file={name} bytes={len(raw)}")


if __name__ == "__main__":
    main()

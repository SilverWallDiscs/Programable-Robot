#!/usr/bin/env python3
"""Pack the original Blockbench Stasis Pod geometry, UVs, rotations and textures."""
from __future__ import annotations

import base64
import gzip
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/programmable_robot"
POD_TEXTURE = "programmable_robot:block/stasis_pod"
GLASS_TEXTURE = "programmable_robot:block/stasis_pod_glass"


def read_chunks(prefix: str) -> str:
    paths = sorted(
        ROOT.glob(prefix + "_*.b64"),
        key=lambda path: int(path.stem.rsplit("_", 1)[1]),
    )
    if not paths:
        raise SystemExit(f"Missing {prefix} data chunks")
    indexes = [int(path.stem.rsplit("_", 1)[1]) for path in paths]
    if indexes != list(range(len(paths))):
        raise SystemExit(f"Non-contiguous {prefix} chunks: {indexes}")
    return "".join(path.read_text(encoding="ascii").strip() for path in paths)


def is_rotated(rotation) -> bool:
    return rotation is not None and any(abs(float(value)) > 1e-6 for value in rotation)


def model_rotation(rotation, origin, y_offset: float = 0.0):
    """Keep Blockbench's complete pivot and XYZ rotation for Minecraft 26.4."""
    if not is_rotated(rotation):
        return None
    return {
        "origin": [
            round(float(origin[0]) + 8.0, 4),
            round(float(origin[1]) + y_offset, 4),
            round(float(origin[2]) + 8.0, 4),
        ],
        "x": round(float(rotation[0]), 4),
        "y": round(float(rotation[1]), 4),
        "z": round(float(rotation[2]), 4),
    }


def build_model(source: dict, closed: bool) -> dict:
    groups = {group["uuid"]: group for group in source["groups"]}
    elements = {element["uuid"]: element for element in source["elements"]}
    output = []

    def walk(node, current_group=None):
        if isinstance(node, dict):
            group = groups.get(node["uuid"])
            if group is None:
                return
            if group["name"] == "Steve_Position":
                # This is a locator, not pod geometry. The live player occupies it.
                return
            for child in node.get("children", []):
                walk(child, group)
            return

        element = elements.get(node)
        if element is None or element.get("type", "cube") != "cube":
            return
        if element.get("export", True) is False:
            return
        if current_group is None:
            raise SystemExit(f"Blockbench element {element.get('name')} has no parent group")

        group_rotation = current_group.get("rotation", [0, 0, 0])
        element_rotation = element.get("rotation")
        if is_rotated(group_rotation) and is_rotated(element_rotation):
            raise SystemExit(
                f"Element {element.get('name')} has both group and element rotations; "
                "the packer requires a combined pivot transform for this model."
            )

        headset_offset = -6.75 if closed and current_group["name"] == "VR_Headset" else 0.0
        rotation = element_rotation if is_rotated(element_rotation) else group_rotation
        pivot = (
            element.get("origin", [0, 0, 0])
            if is_rotated(element_rotation)
            else current_group.get("origin", [0, 0, 0])
        )

        faces = {}
        for direction, definition in element.get("faces", {}).items():
            if not definition or definition.get("texture") is None:
                continue
            texture_id = int(definition["texture"])
            if texture_id == 0:
                texture = "#pod"
            elif texture_id == 1:
                texture = "#glass"
            else:
                raise SystemExit(
                    f"Unknown Blockbench texture id {texture_id} on {element.get('name')}"
                )

            uv = definition.get("uv")
            if uv is None or len(uv) != 4:
                raise SystemExit(f"Missing/invalid UV rectangle on {element.get('name')}:{direction}")
            face = {
                "uv": [round(float(value) / 16.0, 4) for value in uv],
                "texture": texture,
            }
            face_rotation = int(definition.get("rotation", 0))
            if face_rotation:
                face["rotation"] = face_rotation
            faces[direction] = face

        if not faces:
            return

        from_pos = [
            round(float(element["from"][0]) + 8.0, 4),
            round(float(element["from"][1]) + headset_offset, 4),
            round(float(element["from"][2]) + 8.0, 4),
        ]
        to_pos = [
            round(float(element["to"][0]) + 8.0, 4),
            round(float(element["to"][1]) + headset_offset, 4),
            round(float(element["to"][2]) + 8.0, 4),
        ]

        baked = {
            "from": from_pos,
            "to": to_pos,
            "faces": faces,
        }
        rotation_json = model_rotation(rotation, pivot, headset_offset)
        if rotation_json is not None:
            baked["rotation"] = rotation_json
        output.append(baked)

    for root in source["outliner"]:
        walk(root)

    return {
        "parent": "minecraft:block/block",
        "render_type": "translucent",
        "textures": {
            "pod": POD_TEXTURE,
            "glass": GLASS_TEXTURE,
            "particle": POD_TEXTURE,
        },
        "elements": output,
    }


def verify_rotations(source: dict, model: dict, suffix: str):
    """Fail the build if any authored rotated parts were flattened into AABBs."""
    source_by_name = {element["name"]: element for element in source["elements"]}
    packed_by_name = {element["name"]: element for element in model["elements"] if "name" in element}
    rotated_source = [
        element for element in source["elements"]
        if is_rotated(element.get("rotation"))
    ]
    if not rotated_source:
        raise SystemExit("Blockbench source has no rotated elements; expected the supplied pod model")

    rotation_count = sum("rotation" in element for element in model["elements"])
    if rotation_count < 30:
        raise SystemExit(
            f"{suffix} model lost Blockbench rotation data: only {rotation_count} pivots survived"
        )
    if not any(
        element.get("rotation", {}).get("y") == 45.0
        for element in model["elements"]
    ):
        raise SystemExit(f"{suffix} model is missing the authored 45-degree geometry")
    if not any(
        element.get("rotation", {}).get("y") == 315.0
        for element in model["elements"]
    ):
        raise SystemExit(f"{suffix} model is missing the authored 315-degree geometry")
    if not any(
        element.get("rotation", {}).get("y") == -90.0
        for element in model["elements"]
    ):
        raise SystemExit(f"{suffix} model is missing the rotated neural cradle/headset groups")
    return rotation_count


def main():
    packed = base64.b64decode(read_chunks("stasis_pod_data"))
    source = json.loads(gzip.decompress(packed))
    if len(source.get("elements", [])) != 133 or len(source.get("groups", [])) != 15:
        raise SystemExit("Unexpected Stasis Pod Blockbench geometry")

    groups = {group["name"]: group for group in source["groups"]}
    if not {"Steve_Position", "VR_Headset", "Glass", "Base", "Top_Cap", "Pillar"} <= groups.keys():
        raise SystemExit("Stasis Pod is missing a required Blockbench group/locator")
    if groups["Steve_Position"]["origin"] != [-3.5, 11, 0]:
        raise SystemExit("The Steve_Position locator moved; collision and player placement need review")

    output = ROOT / "models/block"
    output.mkdir(parents=True, exist_ok=True)
    for suffix, closed in (("open", False), ("closed", True)):
        model = build_model(source, closed)
        rotation_count = verify_rotations(source, model, suffix)
        path = output / f"stasis_pod_{suffix}.json"
        path.write_text(json.dumps(model, separators=(",", ":")), encoding="utf-8")
        print(
            f"STASIS_POD_MODEL_OK state={suffix} cubes={len(model['elements'])} "
            f"rotated_elements={rotation_count}"
        )

    # The Controller Station is a real 3D item model, not an untextured anchor
    # or a flattened approximation. Keep all Blockbench face UVs and pivots.
    item_model = build_model(source, closed=True)
    item_model["gui_light"] = "side"
    item_model["display"] = {
        "gui": {
            "rotation": [25, 225, 0],
            "translation": [0, 0, 0],
            "scale": [0.22, 0.22, 0.22],
        },
        "ground": {
            "rotation": [0, 0, 0],
            "translation": [0, 2, 0],
            "scale": [0.14, 0.14, 0.14],
        },
        "fixed": {
            "rotation": [0, 0, 0],
            "translation": [0, 0, 0],
            "scale": [0.18, 0.18, 0.18],
        },
        "thirdperson_righthand": {
            "rotation": [75, 45, 0],
            "translation": [0, 2.5, 0],
            "scale": [0.16, 0.16, 0.16],
        },
        "firstperson_righthand": {
            "rotation": [0, 45, 0],
            "translation": [0, 0, 0],
            "scale": [0.16, 0.16, 0.16],
        },
    }
    item_rotation_count = verify_rotations(source, item_model, "item")
    item_faces = [
        face
        for element in item_model["elements"]
        for face in element["faces"].values()
    ]
    if not any(face["texture"] == "#pod" for face in item_faces):
        raise SystemExit("Controller Station item has no pod-texture faces")
    if not any(face["texture"] == "#glass" for face in item_faces):
        raise SystemExit("Controller Station item has no glass-texture faces")
    item_output = ROOT / "models/item"
    item_output.mkdir(parents=True, exist_ok=True)
    (item_output / "stasis_pod.json").write_text(
        json.dumps(item_model, separators=(",", ":")), encoding="utf-8"
    )
    print(
        f"CONTROLLER_STATION_ITEM_OK cubes={len(item_model['elements'])} "
        f"rotated_elements={item_rotation_count} textures=pod+glass"
    )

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

#!/usr/bin/env python3
"""Pack the original Blockbench Stasis Pod geometry, UVs, rotations and textures."""
from __future__ import annotations

import base64
import gzip
import json
import math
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


def rotate_model_point(point, rotation):
    """Apply the same XYZ pivot rotation used by StasisPodRenderer."""
    origin = rotation["origin"]
    x, y, z = (float(point[i]) - float(origin[i]) for i in range(3))
    rx = float(rotation.get("x", 0.0))
    ry = float(rotation.get("y", 0.0))
    rz = float(rotation.get("z", 0.0))

    if abs(rx) > 1e-6:
        radians = math.radians(rx)
        cosine, sine = math.cos(radians), math.sin(radians)
        y, z = y * cosine - z * sine, y * sine + z * cosine
    if abs(ry) > 1e-6:
        radians = math.radians(ry)
        cosine, sine = math.cos(radians), math.sin(radians)
        x, z = x * cosine + z * sine, -x * sine + z * cosine
    if abs(rz) > 1e-6:
        radians = math.radians(rz)
        cosine, sine = math.cos(radians), math.sin(radians)
        x, y = x * cosine - y * sine, x * sine + y * cosine

    return [
        x + float(origin[0]),
        y + float(origin[1]),
        z + float(origin[2]),
    ]


def build_collision_boxes(model: dict) -> list[list[float]]:
    """
    Build one solid AABB per actual Blockbench cube. Rotated cubes are enclosed
    by their transformed eight-corner bounds because VoxelShape cannot represent
    arbitrary-angle boxes. X/Z receive +8 pixels to match the BER's initial
    translate(0.5, 0, 0.5); facing rotation is applied later around (8, 8).
    """
    boxes = []
    for element in model["elements"]:
        low = element["from"]
        high = element["to"]
        corners = [
            [low[0] if x == 0 else high[0],
             low[1] if y == 0 else high[1],
             low[2] if z == 0 else high[2]]
            for x in range(2) for y in range(2) for z in range(2)
        ]
        rotation = element.get("rotation")
        if rotation is not None:
            corners = [rotate_model_point(point, rotation) for point in corners]

        minimum = [min(point[axis] for point in corners) for axis in range(3)]
        maximum = [max(point[axis] for point in corners) for axis in range(3)]
        minimum[0] += 8.0
        maximum[0] += 8.0
        minimum[2] += 8.0
        maximum[2] += 8.0

        # Some Blockbench parts are rendered as zero-thickness planes. A
        # VoxelShape cannot represent a zero-volume AABB, so give only those
        # axes a tiny 0.25-pixel thickness without changing visible geometry.
        for axis in range(3):
            if maximum[axis] - minimum[axis] < 0.25:
                center = (minimum[axis] + maximum[axis]) * 0.5
                minimum[axis] = center - 0.125
                maximum[axis] = center + 0.125

        boxes.append([
            round(minimum[0], 4), round(minimum[1], 4), round(minimum[2], 4),
            round(maximum[0], 4), round(maximum[1], 4), round(maximum[2], 4),
        ])
    return boxes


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
            if group["name"] == "Glass" and not closed:
                # The eight glass panels are raised out of the open pod.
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
    """Verify all rotation pivots present in this packed Blockbench source survive."""
    source_element_rotations = sum(
        is_rotated(element.get("rotation")) for element in source["elements"]
    )
    source_group_rotations = sum(
        is_rotated(group.get("rotation")) for group in source["groups"]
    )
    rotation_count = sum("rotation" in element for element in model["elements"])
    if source_element_rotations > 0 and rotation_count < source_element_rotations:
        raise SystemExit(
            f"{suffix} model lost element rotations: "
            f"source={source_element_rotations}, packed={rotation_count}"
        )
    if source_group_rotations > 0 and rotation_count == 0:
        raise SystemExit(f"{suffix} model lost all rotated Blockbench group pivots")
    print(
        f"STASIS_POD_ROTATION_DATA state={suffix} "
        f"source_elements={source_element_rotations} "
        f"source_groups={source_group_rotations} packed_pivots={rotation_count}"
    )
    return rotation_count



def fit_item_model(model: dict) -> dict:
    """Uniformly fit the full pod into vanilla's 0..16 item-model bounds."""
    coordinates = []
    for element in model["elements"]:
        coordinates.extend(element["from"])
        coordinates.extend(element["to"])
        if "rotation" in element:
            coordinates.extend(element["rotation"]["origin"])

    minimum = [min(coordinates[axis::3]) for axis in range(3)]
    maximum = [max(coordinates[axis::3]) for axis in range(3)]
    span = max(maximum[i] - minimum[i] for i in range(3))
    if span <= 0:
        raise SystemExit("Controller Station item model has no usable geometry")

    scale = 14.0 / span
    offset = [
        8.0 - (minimum[i] + maximum[i]) * 0.5 * scale
        for i in range(3)
    ]

    def transform(point):
        return [round(float(point[i]) * scale + offset[i], 4) for i in range(3)]

    for element in model["elements"]:
        element["from"] = transform(element["from"])
        element["to"] = transform(element["to"])
        if "rotation" in element:
            element["rotation"]["origin"] = transform(element["rotation"]["origin"])

    for element in model["elements"]:
        for label in ("from", "to"):
            if any(value < 0.0 or value > 16.0 for value in element[label]):
                raise SystemExit(f"Controller Station item {label} remains outside 0..16: {element[label]}")
    return model



def main():
    packed = base64.b64decode(read_chunks("stasis_pod_data"))
    source = json.loads(gzip.decompress(packed))
    if len(source.get("elements", [])) != 133 or len(source.get("groups", [])) != 15:
        raise SystemExit("Unexpected Stasis Pod Blockbench geometry")

    groups = {group["name"]: group for group in source["groups"]}
    if not {"Steve_Position", "VR_Headset", "Glass", "Base", "Top_Cap", "Pillar"} <= groups.keys():
        raise SystemExit("Stasis Pod is missing a required Blockbench group/locator")
    rotated_groups = [(group["name"], group.get("rotation")) for group in source["groups"]
                      if is_rotated(group.get("rotation"))]
    print(f"STASIS_POD_SOURCE_GROUP_ROTATIONS {rotated_groups}")
    if groups["Steve_Position"]["origin"] != [-3.5, 11, 0]:
        raise SystemExit("The Steve_Position locator moved; collision and player placement need review")

    # Full multi-block geometry is consumed by StasisPodRenderer directly.
    # Keep it outside assets/<namespace>/models so vanilla's model loader does
    # not reject the intentionally oversized coordinates.
    runtime_dir = ROOT / "blockbench_runtime"
    runtime_dir.mkdir(parents=True, exist_ok=True)
    block_models = ROOT / "models/block"
    block_models.mkdir(parents=True, exist_ok=True)
    safe_block_model = {
        "parent": "programmable_robot:block/stasis_pod_anchor",
    }

    for suffix, closed in (("open", False), ("closed", True)):
        model = build_model(source, closed)
        rotation_count = verify_rotations(source, model, suffix)
        path = runtime_dir / f"stasis_pod_{suffix}.json"
        path.write_text(json.dumps(model, separators=(",", ":")), encoding="utf-8")
        collision_path = runtime_dir / f"stasis_pod_collision_{suffix}.json"
        collision_boxes = build_collision_boxes(model)
        collision_path.write_text(
            json.dumps(collision_boxes, separators=(",", ":")), encoding="utf-8"
        )
        print(
            f"STASIS_POD_COLLISION_GEOMETRY_OK state={suffix} "
            f"boxes={len(collision_boxes)} from_model_cubes={len(model['elements'])}"
        )
        (block_models / f"stasis_pod_{suffix}.json").write_text(
            json.dumps(safe_block_model, separators=(",", ":")), encoding="utf-8"
        )
        print(
            f"STASIS_POD_RUNTIME_GEOMETRY_OK state={suffix} cubes={len(model['elements'])} "
            f"rotated_elements={rotation_count} vanilla_model=bounded_anchor"
        )

    # Inventory/hand rendering still uses vanilla's model loader, so its
    # closed 3D preview is uniformly fitted into the legal 0..16 cube.
    item_model = build_model(source, closed=True)
    item_model["gui_light"] = "side"
    item_model = fit_item_model(item_model)
    item_model["display"] = {
        "gui": {
            "rotation": [25, 225, 0],
            "translation": [0, 0, 0],
            "scale": [0.9, 0.9, 0.9],
        },
        "ground": {
            "rotation": [0, 0, 0],
            "translation": [0, 2, 0],
            "scale": [0.65, 0.65, 0.65],
        },
        "fixed": {
            "rotation": [0, 0, 0],
            "translation": [0, 0, 0],
            "scale": [0.8, 0.8, 0.8],
        },
        "thirdperson_righthand": {
            "rotation": [75, 45, 0],
            "translation": [0, 2.5, 0],
            "scale": [0.65, 0.65, 0.65],
        },
        "firstperson_righthand": {
            "rotation": [0, 45, 0],
            "translation": [0, 0, 0],
            "scale": [0.65, 0.65, 0.65],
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
        f"rotated_elements={item_rotation_count} textures=pod+glass "
        "bounds=0..16"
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

# Blockbench source and animations

The runtime robot is loaded from the supplied `industrial_service_robot_vivos.bbmodel`.
Its 51 cubes, 20 bone groups, 64x64 texture and four animation clips are packed into the
runtime model-data resources. The editable source model remains a normal Blockbench project.

Keep the six main group names unchanged:
`body`, `head`, `left_arm`, `right_arm`, `left_leg`, `right_leg`.
Nested groups for antennas, elbows, wrists, hands, knees and feet are also used as
animation bones. The animation clips are loaded from the project data:
- `animation.robot.idle`
- `animation.robot.walk`
- `animation.robot.jump`
- `animation.robot.mine`

The renderer evaluates Blockbench Catmull-Rom keyframes in-game. To edit the actual clips:

1. Open the `.bbmodel` in Blockbench and edit the four animation timelines.
2. Save the updated project.
3. From the mod repository root, run:
   `python tools/pack_robot_model.py path/to/your_updated_model.bbmodel`
4. Rebuild the mod with `gradle clean build`.

The packer extracts the model hierarchy, cube UVs, animation keyframes and embedded texture.
It recreates the four `robot_model_data_*.b64` runtime resources and `textures/entity/robot.png`.
Minecraft does not load a raw `.bbmodel` directly; these generated resources are what the renderer uses.

The entity's in-game look ray starts near the head and follows the robot's current look vector.
Python `looking()`, `break_block()` and `use()` use that same ray instead of assuming a block at
the body-facing direction.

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

The renderer evaluates Blockbench Catmull-Rom keyframes in-game. To change animation timing
or motion, edit the corresponding clip in Blockbench, export/save the .bbmodel, then rebuild
the compressed runtime model data in `src/main/resources/assets/programmable_robot/`.
Minecraft does not load a raw .bbmodel directly.

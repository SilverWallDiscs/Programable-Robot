# Blockbench workflow

The current robot is rendered by the vanilla placeholder model in Java:
`src/client/java/dev/silverwall/programmablerobot/client/RobotModel.java`.

When the final Blockbench model is ready:

1. Keep the entity id `programmable_robot:robot` stable so existing worlds and commands keep working.
2. Export the model as a Java Entity Model and replace the placeholder geometry in `RobotModel.java`.
3. Keep the model layer id in `ProgrammableRobotClient` stable, or update the renderer registration together with it.
4. Put the final texture in `assets/programmable_robot/textures/entity/robot.png` and update `RobotRenderer`.
5. Put animation source/export files in `assets/programmable_robot/animations/`. The first release deliberately has no GeckoLib dependency; animation playback can be added later without changing the robot's Python API or NBT layout.

Do not put a raw `.bbmodel` file in the runtime texture/model path and expect Minecraft to load it automatically. Keep the editable Blockbench project here for source control, then export the runtime model/texture/animation format chosen by the implementation.

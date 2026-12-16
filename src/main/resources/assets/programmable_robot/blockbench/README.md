# Blockbench workflow

The runtime robot model is converted from the supplied industrial_service_robot.bbmodel into
src/client/java/dev/silverwall/programmablerobot/client/RobotModel.java. The matching
64x64 texture is installed at assets/programmable_robot/textures/entity/robot.png.

The conversion retains the six required top-level parts (body, head,
left_arm, right_arm, left_leg, and right_leg) and the nested pivots for
antennas, elbows, wrists, hands, knees, and feet.

When editing the model in Blockbench, keep those six group names unchanged.
Group origins define the animation pivots. The model currently uses box UVs and
has no authored Blockbench animation tracks; walking, jumping, mining, and idle
motion are driven by RobotModel.setupAnim.

Keep the original .bbmodel in your Blockbench workspace for future edits. Minecraft
loads the converted Java model and PNG texture, not the .bbmodel directly.

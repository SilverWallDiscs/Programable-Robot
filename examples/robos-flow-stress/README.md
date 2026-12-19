# RobOS Flow live-debugger stress test

## Main test

1. Make sure the robot has the Network Module.
2. In the Python editor, run:
   ```python
   wget("https://raw.githubusercontent.com/SilverWallDiscs/Programable-Robot/feature/robos-mini-os/examples/robos-flow-stress/main.rflow", "main.rflow")
   ```
3. Refresh the robot file explorer and open `main.rflow` with RobOS Flow.
4. Press **Run**.

The main workflow contains 18 nodes and 19 connections. It runs a 20-iteration Repeat containing logging, short waits, battery and collision sensors, then runs both branches of a True/False IF graph (only the True path executes), reads coordinates and charging state, logs completion and sends one final chat message.

It does not move the robot and does not require optional upgrades. It intentionally produces repeated node transitions to test blue RUNNING borders and highlighted connections.

## Intentional failure test

To test the red FAILED state and the diagnostic inspector, download the second file:

```python
wget("https://raw.githubusercontent.com/SilverWallDiscs/Programable-Robot/feature/robos-mini-os/examples/robos-flow-stress/debug-failure.rflow", "debug-failure.rflow")
```

Open it in RobOS Flow and press **Run**. Its SET node deliberately evaluates `1 / 0`. The workflow should stop at that SET node, show a red FAILED border and display the runtime cause plus a repair hint. This file is only for testing error handling.

Both downloads require the robot's Network Module. They can be fetched with the WGET node too.

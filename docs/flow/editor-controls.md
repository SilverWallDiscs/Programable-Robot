# RobOS Flow editor controls

## Canvas navigation

- Drag with the middle mouse button to pan anywhere on the canvas.
- Drag with the left mouse button on an empty canvas area to pan.
- Use the mouse wheel over the canvas to zoom around the cursor.
- Click the minimap to recenter the graph.
- Opening the **NODES** palette does not capture clicks outside the palette panel; the canvas remains pannable and interactive.

## Adding and connecting nodes

Open **NODES**, choose a category, optionally search, then click a node entry to add it near the center of the canvas.

Each node displays input and output ports on its left and right sides. Port colors identify data types.

To connect two ports, either drag from one port and release on a compatible port, or click the first port and then click the compatible destination port. The second method is useful when you do not want to drag across the canvas. Ports can be connected in either direction; the editor normalizes the connection to output-to-input. A highlighted socket and status hint show when a connection is armed.

The editor rejects connections with incompatible data types or occupied single-input flow sockets. A failed connection is discarded rather than saved.

## Editing

- Shift-click nodes to add or remove them from the current selection.
- Shift-drag on empty space to select a group by rectangle.
- Drag selected nodes to move the group.
- Use the inspector to edit the selected node's parameters.
- Right-click an empty canvas area for comments, groups, validation, clipboard, undo/redo, and Python export.
- Right-click a node for node editing, duplicate, disconnect, and delete actions.
- Use Ctrl+C, Ctrl+X, Ctrl+V, Ctrl+Z, Ctrl+Y, and Ctrl+A for common editing commands. Delete removes the selected nodes.

For reversible Python export and import, see [Python export and import](python-export.md).

## Live execution

When **RUN** is pressed, the server streams the active node back to this editor. The running node receives a blue border and a **RUNNING** label; the connection just traversed is blue as well. When a runtime or server validation error can be mapped to a node, that node is selected and shown with a red border and a **FAILED** label. Its inspector displays the cause and a repair suggestion. Trace updates are limited to about 30 per second to keep fast loops from flooding the UI.

RobOS is a non-pausing in-world terminal. The Minecraft world and robot continue ticking while its screen is open.

## RobOS file deletion

Right-click a file or folder in the robot workspace and choose **Delete file** or **Delete folder**. The root `main.py` and `logs/latest.log` remain protected from deletion.

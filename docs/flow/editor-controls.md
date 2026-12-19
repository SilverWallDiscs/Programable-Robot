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

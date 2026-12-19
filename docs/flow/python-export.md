# Python export and import

RobOS Flow can export a workflow to an ordinary `.py` file while keeping the graph editable.

## Export

Open a `.rflow` workflow, right-click an empty area of its canvas, and choose **Export Python...**. Enter a new filename. RobOS saves the generated Python program and appends one metadata comment:

```python
# ROBOS_FLOW_EXPORT_V1:<URL-safe Base64 workflow document>
```

The comment is ignored by Python, so the exported file remains executable as normal source. The original `.rflow` file is not overwritten. The embedded graph metadata is authoritative: edits made directly to the Python code do not change the stored visual graph.

The export uses the same 32 KiB limit as ordinary Python files. Large workflows should remain in `.rflow` format.

## Import

In the robot file explorer, right-click an exported `.py` file and choose **Import to RobOS Flow**. RobOS validates and restores the embedded workflow and creates a new sibling file with an `.imported.rflow` suffix. When that name already exists, it uses a numbered suffix instead. The source `.py` file remains unchanged.

The importer only restores files that contain the RobOS Flow export marker. It does not attempt to reverse-engineer arbitrary Python code into nodes: many valid Python programs do not have a unique visual graph representation. External `.py` files without the marker remain openable in the Python editor, but cannot be imported as editable Flow graphs.

## Round-trip guarantee

The metadata stores the versioned `.rflow` document, not a second interpretation of the generated Python. This preserves node IDs and types, positions, typed ports, parameter values, connections, variables, comments, and groups across export/import. To keep manual Python edits, continue editing/running the `.py` file in the Python editor; use the `.rflow` file for visual edits and export again when needed.

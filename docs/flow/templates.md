# RobOS Flow templates

RobOS ships six editable templates as real .rflow documents in src/main/resources/flows/templates. The workspace context menu copies the selected document into the robot's own program files, then opens it in RobOS Flow.

## Create a workflow from a template

1. Open a robot's Files window.
2. Right-click an empty area or a folder.
3. Choose **New workflow from template…**.
4. Select a template and enter a new .rflow filename.
5. The file is created without overwriting existing content and opened in RobOS Flow.

After creation, templates behave exactly like workflows created from scratch: save, validate, preview, edit and run.

## Included templates

| ID | Purpose | Preparation |
|---|---|---|
| patrol | Turns north and repeats a short forward sweep. | Keep the path clear; change the direction and iteration count. |
| mining | Faces north, equips an iron pickaxe and mines the visible target. | Put an iron pickaxe in the robot inventory and aim at a suitable block. |
| farming | Faces north, harvests and attempts to plant wheat seeds. | Requires FARMING_MODULE, farmland/crops and wheat seeds. |
| inventory-return | Deposits up to 64 cobblestone into the container in front. | Face a container and keep cobblestone in robot inventory. |
| route | Moves to a sample coordinate and waits. | Edit MOVE_TO coordinates before running. |
| recharge | Reads battery and asks the robot to return to a charging station. | Requires HOME_BEACON and a reachable Charging Station. |

Templates are starting points, not guarantees that the environment satisfies each action. API actions that return false may continue to the next node; inspect the robot log and debugger result when testing.

## Maintainer notes

- Add a stable ID and resource entry to FlowTemplateCatalog.
- Keep each resource as a valid ROBOS_FLOW|2 document.
- Add the template to FlowTemplateCatalogTest; all bundled templates are compiled in CI.
- Never construct a resource path directly from untrusted client input. The catalog whitelist owns the resource lookup.


## Reusable subworkflows

A subworkflow is a normal editable \`.rflow\` file stored under the robot workspace's \`modules/\` folder, for example \`modules/increment.rflow\`.

Declare its public inputs and outputs with workflow variables:

- \`in_<name>\` is an input. Its variable type is the required input type.
- \`out_<name>\` is an output. Its variable type is the returned output type.
- Interface variables must use concrete types; \`ANY\` is not accepted for a module interface.
- Other variables remain private to that module.

Add a **Subworkflow** node to the calling graph. Set **Module path** to the relative path under \`modules/\`. Bind inputs and outputs with comma-separated \`moduleName=workflowVariable\` pairs:

- Inputs: \`value=count\`
- Outputs: \`result=total\`

The bindings must match every declared module input/output exactly and have the same data type. Nested modules are supported. The server rejects missing files, traversal paths, circular dependencies and dependency graphs that exceed the configured hard limits before any robot action starts.

Module source is loaded from the already-authorized robot workspace. It is not fetched from arbitrary URLs or client-provided filesystem paths.


## Main program and entry-point policy

Each robot keeps two independent root files:

- main.rflow is the default entry point when it exists. The server deserializes, validates and compiles it on each Run Flow launch, including all of its Flow subworkflow dependencies.
- main.py remains an ordinary editable Python program. It is not generated from, replaced by or migrated into main.rflow.

To choose the default visual workflow, create a workflow at the robot workspace root and name it exactly main.rflow. The normal Run Flow action prefers it whenever that file exists. If the file is absent, the normal Run action falls back to main.py. If main.rflow exists but is empty or invalid, the server reports the Flow error; it does not silently run the older Python source.

When both files exist, the main.py editor exposes Run Flow and an explicit Run .py action. Saving main.py never changes main.rflow. Removing main.rflow restores the Python fallback; the main.py content is preserved.

## Python imports and Flow modules

The two module systems share the robot's modules/ folder but stay separate by extension:

- Python's existing import loader reads modules/name.py (or root-level name.py).
- A Flow Subworkflow node reads modules/name.rflow, validates its typed in_name / out_name interface and compiles it into the calling program.

Both modules/routes.py and modules/routes.rflow may exist together. Python import statements never read or rewrite a Flow document; Flow Subworkflow nodes never rewrite or import a Python module. No generated Python is saved over either source file.

## Example: make a template the default program

1. In the robot root, choose New workflow from template….
2. Select patrol and enter main.rflow as the new filename.
3. Open main.rflow in RobOS Flow and change the repeat count, direction and wait duration.
4. Save, then return to main.py in the Computer window.
5. Click Run Flow. The server validates the root graph and every referenced Flow module, then starts the compiled workflow.
6. Click Run .py only when you deliberately want to run the separate Python main.py instead.

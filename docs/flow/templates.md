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

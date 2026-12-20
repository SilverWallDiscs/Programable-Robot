# RobOS Flow advanced live debugger

RobOS Flow maps generated Python lines back to visual node IDs. The debugger runs inside the isolated Python worker. It never waits on Minecraft's server tick.

## Breakpoints

Right-click a Flow node and select **Set breakpoint**. The node receives a red marker. Right-click it again and select **Remove breakpoint** to clear it.

Breakpoints are saved per robot and per workflow in config/debug.json. The profile does not modify the .rflow document, so it stays local to that robot and can be changed without marking the workflow dirty. Up to 32 breakpoints are stored for each workflow.

## Execution controls

- **Pause** requests a pause at the next node boundary. A node already in progress is allowed to finish.
- **Resume** releases a paused worker and continues the same execution.
- **Step** runs the current node and pauses again when the next different node is entered. A breakpoint on that next node also pauses normally.
- **Stop** terminates the execution and releases a worker even when it is waiting at a breakpoint.

A pause is not an immediate interruption in the middle of a movement or world action. This avoids leaving a robot action half-issued. Controls are checked on the server against the exact robot and .rflow file that is running; a different workflow or robot cannot be controlled by changing the packet path.

## Watch panel and execution history

The bottom debugger panel displays the latest primitive workflow locals with their simple type (str, num, bool or null) and value. Complex objects are omitted. Variables whose names contain password, secret, token, api_key, authorization or credential are redacted by omission.

The execution history keeps at most 24 recent entries. Each entry contains a timestamp, node ID and outcome such as ENTER, BREAKPOINT, PAUSED, STEP, RESUMED, FINISHED, FAILED or STOPPED. Watch values are limited to 12 names and shortened; history and watch snapshots are bounded before being sent to the client.

## Cleanup and permissions

The server is authoritative for every debug command. The robot must be accessible from the linked computer under its normal access/Security Lock rules, and the command must name the same workflow that the active execution is running.

Stop, player disconnect, robot entity unload (including chunk unload) and server shutdown release the GraalPy context and wake any worker waiting at a breakpoint. A program explicitly launched by a player is stopped when that player disconnects; server-automation runs are not owned by a player session.

The existing live trace remains available when there are no breakpoints and when automatic Python line pacing is disabled. See [the Flow node catalog](nodes.md) and [the automation guide](automation.md) for related execution behavior.

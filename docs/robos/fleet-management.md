# RobOS Fleet Management

RobOS Fleet Management extends the Task Manager with saved robot groups, eligibility roles and server-authoritative batch workflow assignments.

## Open the Fleet view

1. Open the RobOS desktop on a computer.
2. Open **Task Manager**.
3. Select **FLEET** in the Task Manager header.
4. Use the robot list to select the members of a group. The list contains robots currently accessible from this computer.

The computer stores its fleet groups and roles in its own block-entity data. Each group can contain up to 24 robot UUIDs. A computer can store up to 16 groups and 16 roles. Display names are never used as robot identity.

## Create and edit groups

Select the desired robots in **AVAILABLE ROBOTS**, then choose **NEW GROUP** and enter a 1–32 character name. The selected robot UUIDs are saved into that group.

Select an existing group to restore its membership into the selection. Toggle robot rows to change the selection, then choose **SAVE MEMBERS** to replace the group membership. **DEL GROUP** removes the selected group.

The server rechecks every submitted robot UUID against the viewer's access permissions and the computer's antenna/range rules. A robot that is no longer loaded, accessible or in range is not added.

## Create eligibility roles

Choose **NEW ROLE** and enter:

`RoleName|minimumBattery|upgrade1,upgrade2`

Examples:

- `Scout|35|scanner`
- `Miner|60|scanner,long_arm`
- `General|0|`

Battery is a percentage from 0 to 100. Eligibility floors the actual battery percentage rather than rounding it up; a robot displayed as 50% can still be below a strict 50% role threshold. Upgrade identifiers must match registered RobotUpgrade IDs, such as `scanner`, `long_arm`, `jetpack` or `extended_battery`. Current Fleet UI roles require the robot to be idle before assignment. A role can require up to six upgrades.

Select a role before assigning a workflow. **DEL ROLE** removes the selected role.

## Assign a workflow to a group

1. Open a RobOS Flow `.rflow` file in the normal Flow editor.
2. Save it, then return to Task Manager → **FLEET**.
3. Select the target group and eligibility role.
4. Choose **ASSIGN FLOW**. If the selected Flow has unsaved changes, the first click requests a save and does not assign anything. After the successful save acknowledgement arrives, choose **ASSIGN FLOW** again.

The assignment uses the most recently focused open Flow window with a saved `.rflow` path. The server loads that robot's saved workflow, validates and compiles it independently for each eligible target, and saves the normalized document to the target robot before starting it.

The server reports totals for **STARTED**, **SKIPPED**, **DUPLICATE** and **FAILED** targets. Unloaded or out-of-range robots are skipped. Robots that fail battery, upgrade, permission, manual-control or availability checks are not started. A module dependency missing from a target robot causes that target's validation to fail without blocking other eligible robots. For loaded, accessible targets, the reason for a skip or failure is also appended to that robot's `logs/latest.log`; unloaded or out-of-range robots cannot receive an individual log entry.

## Coordination and recovery

- Every accepted robot task receives an exclusive lease scoped to that robot UUID, the requesting player UUID and a task UUID derived from the assignment request. The runtime process retains that exact owner/task identity.
- Leases expire after 200 server ticks (10 seconds at 20 TPS) unless the matching Fleet process remains active; an unrelated or cancelled run cannot keep an old Fleet lease alive.
- Competing assignments cannot claim the same robot while a lease is active. The runtime's existing per-robot running guard also prevents a manual or automated run from starting over an active program.
- The computer persists the most recent 64 task-delivery IDs per fleet profile. Replaying the same assignment request cannot start the same robot task twice, including after a server restart while that delivery marker is retained. Fleet delivery is transactional per target: the marker is persisted before the target workflow is changed, and a failed workflow save or runtime admission restores both the previous workflow file and marker history. If the target had no workflow file before the assignment, a failed start removes the newly created file. One target's failure does not change another target's delivery state.
- Active leases are deliberately transient. They are cleared during server shutdown, and the in-memory lease registry starts empty after restart. A stale lease therefore cannot permanently lock a robot. Automated lifecycle tests cover a rejected start followed by retry, a queued/accepted task cancelled later, and an obsolete task attempting to touch a replacement lease.
- If a server stops after recording a delivery but before the runtime starts, the same request is still treated as delivered. Submit a new assignment to create a new request ID.

Task ownership follows the initiating player. As with other manually started programs, the runtime stops that player's runs when they disconnect. Existing Security Lock ownership and computer proximity checks remain authoritative.

## Limits

- 16 saved groups and 16 saved roles per computer.
- 24 robot UUIDs per group and up to 24 accessible robots in a live Task Manager snapshot.
- 64 retained delivery IDs per computer.
- Fleet profile JSON is bounded and versioned; malformed or oversized profiles are ignored/reset safely.
- Fleet assignment operates within one Minecraft server level and one computer's current robot access range. It does not load chunks or teleport robots.

The Fleet view is available from the RobOS Task Manager. No chat commands or external service are required.

# RobOS Task Manager

The Task Manager is a desktop application inside the RobOS computer UI. It displays up to 24 nearby robots that the current player is permitted to access.

## Open the app

Open **Task Manager** from the desktop icon or the RobOS Start menu. The window requests a fresh server snapshot when opened and polls every second while it remains open. The server sends another snapshot only when its contents have changed, unless the player presses **Refresh**.

## Process information

Each robot row can show:

- Current process state, such as `RUNNING`, `PAUSED`, `QUEUED`, `STARTING`, `FINISHED`, `STOPPED` or an error status.
- The running program/workflow file, current Flow node and elapsed execution time.
- Battery percentage and charging state.
- Queue position when waiting for a runtime worker.
- The latest log line and most recent recorded error.
- The latest automation event and outcome when no newer output is available.

The scheduler has two execution workers and a bounded queue for up to 32 pending robot runs. A queued run is admitted only when capacity exists. If the queue is full, a new run is rejected with a visible runtime status and a scheduler log entry. Python syntax checks use a separate bounded worker/queue and do not consume robot execution slots.

## Controls

**Stop** cancels a queued run or stops the active Python/Flow execution. Robots under Stasis Pod manual control cannot be stopped through the Task Manager.

**Restart** cancels the current run and starts the selected workflow again when the process is a `.rflow` workflow. Otherwise it starts the robot's configured main entry point (`main.rflow` when present, else `main.py`). The server validates and compiles a Flow document again before launch.

**Open** opens the selected process file in RobOS. For a Flow document, the existing Flow editor and debugger profile are restored.

Every request is checked again by the server against the robot UUID, the player's robot access/Security Lock permission, and the computer's supported proximity/antenna range. The client snapshot is informational and is not an authorization token.

## Limits

The server snapshot is capped at 32 KiB and includes at most 24 robots. The client also caps the parsed list at 24. The server keeps a bounded cache per player/computer and sends updates only when the serialized snapshot changes. Runtime queue capacity and robot count are fixed server-side in this version.


## Fleet view

The **Fleet** view adds saved groups and eligibility roles, plus batch assignment of a saved `.rflow` workflow. See [RobOS Fleet Management](fleet-management.md) for the complete workflow, limits and recovery behavior.

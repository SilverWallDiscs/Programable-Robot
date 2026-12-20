# Robot event automation

Each robot stores its own event settings in \`config/automation.json\`. Open that file from the computer's robot workspace, edit it, and save it. It is independent of \`main.py\`, \`main.rflow\` and their modules.

Automation is disabled by default. Set \`enabled\` to \`true\` before enabling individual triggers. Every trigger launches the robot's saved main entry point using the same rule as the Run button: root \`main.rflow\` takes priority when present; otherwise \`main.py\` runs.

## Configuration

\`\`\`json
{
  "version": 1,
  "enabled": true,
  "on_startup": true,
  "interval_seconds": 300,
  "low_battery_percent": 20,
  "on_charging_start": false,
  "on_charging_stop": true,
  "redstone": "rising",
  "sensor": {
    "interval_seconds": 5,
    "radius": 4,
    "entity_id": "minecraft:zombie",
    "block_id": "",
    "mode": "enter"
  },
  "cooldown_seconds": 10,
  "max_runs_per_hour": 12
}
\`\`\`

| Setting | Meaning |
| --- | --- |
| \`enabled\` | Master switch. Defaults to \`false\`. |
| \`on_startup\` | Run once when this robot is first ticked during a server session. Chunk reloads do not repeat it. |
| \`interval_seconds\` | Repeating timer. Set to \`0\` to disable. |
| \`low_battery_percent\` | Trigger when battery crosses down to this percentage. Set to \`0\` to disable. |
| \`on_charging_start\` / \`on_charging_stop\` | Trigger on charging-state transitions. |
| \`redstone\` | \`off\`, \`rising\` or \`falling\`. The occupied block and support block are checked. |
| \`sensor.entity_id\` | Optional exact entity ID to detect, such as \`minecraft:zombie\`. |
| \`sensor.block_id\` | Optional exact block ID to detect, such as \`minecraft:diamond_ore\`. |
| \`sensor.radius\` | Scan radius, clamped to 1–8 blocks. |
| \`sensor.interval_seconds\` | Sensor scan interval, clamped to 5–300 seconds. |
| \`sensor.mode\` | \`enter\` fires when a configured target appears; \`exit\` fires when it disappears. When both target IDs are set, either target satisfies the condition. |
| \`cooldown_seconds\` | Minimum delay between automatic launches, clamped to 1–3600 seconds. |
| \`max_runs_per_hour\` | Per-robot launch quota, clamped to 1–60 per game hour. |

## Execution and recovery rules

- A timer stores its next due game tick on the robot. After a chunk unload or restart, one overdue timer event may run; missed intervals are not replayed as a burst.
- Startup is tracked by robot UUID for the current server session, so loading the same chunk again does not retrigger it.
- Battery, charging and redstone triggers are edge-based. Changing the low-battery threshold establishes a new baseline.
- Sensor scans are bounded and periodic. Their first scan establishes a baseline and does not fire an immediate enter/exit event.
- A robot runs only one program at a time. Events arriving during a program or remote piloting are coalesced into a queue of at most four distinct event types.
- A cooldown and hourly quota are enforced per robot. When the quota is reached, one pending event waits until the next quota window; excess queue events are dropped and logged.
- Invalid JSON disables automation rather than partially applying settings. The robot log records the parse error.
- The last event, outcome and queue/quota decisions are written to \`logs/latest.log\` and summarized in Robot Hub.

For safe first use, keep \`max_runs_per_hour\` low and test the selected program manually before enabling automatic triggers.

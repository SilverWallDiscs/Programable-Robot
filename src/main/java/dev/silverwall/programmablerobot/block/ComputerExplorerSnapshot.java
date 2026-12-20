package dev.silverwall.programmablerobot.block;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds a bounded, permission-filtered RobOS explorer snapshot.
 *
 * Robot directory metadata is reserved before file entries are appended so a
 * robot with a large workspace cannot hide every robot that follows it.
 */
public final class ComputerExplorerSnapshot {
    public static final int MAX_CHARACTERS = 7_900;

    public record RobotEntry(String root, String name, String color, boolean running,
                             int batteryPercent, boolean charging, String lastEvent,
                             String lastOutcome, String programEntries) {
        public RobotEntry {
            root = clean(root, 40);
            name = clean(name, 32);
            color = clean(color, 16);
            lastEvent = clean(lastEvent, 48);
            lastOutcome = clean(lastOutcome, 120);
            programEntries = programEntries == null ? "" : programEntries;
        }
    }

    private ComputerExplorerSnapshot() {}

    public static String build(String baseEntries, List<RobotEntry> robots) {
        String base = baseEntries == null ? "" : baseEntries;
        StringBuilder result = new StringBuilder(base.length() + 512);
        if (base.length() > MAX_CHARACTERS) {
            int end = base.lastIndexOf('\n', MAX_CHARACTERS - 1);
            result.append(base, 0, end >= 0 ? end + 1 : MAX_CHARACTERS);
            return result.toString();
        }
        result.append(base);

        List<List<String>> filesByRobot = new ArrayList<>();
        if (robots != null) {
            for (RobotEntry robot : robots) {
                if (robot == null) continue;
                String metadata = metadataLine(robot);
                if (result.length() + metadata.length() > MAX_CHARACTERS) break;
                result.append(metadata);
                filesByRobot.add(robot.programEntries().lines()
                        .filter(line -> !line.isBlank())
                        .map(line -> line + "\n")
                        .toList());
            }
        }

        // Round-robin file entries so a large workspace cannot starve later robots.
        int[] cursors = new int[filesByRobot.size()];
        boolean pending;
        do {
            pending = false;
            for (int i = 0; i < filesByRobot.size(); i++) {
                List<String> files = filesByRobot.get(i);
                if (cursors[i] >= files.size()) continue;
                pending = true;
                String line = files.get(cursors[i]++);
                if (result.length() + line.length() <= MAX_CHARACTERS) {
                    result.append(line);
                }
            }
        } while (pending && result.length() < MAX_CHARACTERS);

        return result.toString();
    }

    private static String metadataLine(RobotEntry robot) {
        return "D|" + robot.root()
                + "|" + robot.name()
                + "|" + robot.color()
                + "|" + (robot.running() ? "1" : "0")
                + "|" + Math.max(0, Math.min(100, robot.batteryPercent()))
                + "|" + (robot.charging() ? "1" : "0")
                + "|" + robot.lastEvent()
                + "|" + robot.lastOutcome()
                + "\n";
    }

    private static String clean(String value, int maxLength) {
        if (value == null) return "";
        String safe = value.replace('|', '/').replace('\r', ' ').replace('\n', ' ').strip();
        return safe.substring(0, Math.min(maxLength, safe.length()));
    }
}

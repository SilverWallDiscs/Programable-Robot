package dev.silverwall.programmablerobot.block;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class ComputerExplorerSnapshotTest {
    @Test
    void largeWorkspaceDoesNotHideLaterRobotDirectoriesOrTheirFirstFiles() {
        String firstId = UUID.randomUUID().toString();
        String secondId = UUID.randomUUID().toString();
        String firstFiles = IntStream.range(0, 500)
                .mapToObj(index -> "F|@" + firstId + "/modules/" + index + "-".repeat(70) + ".py\n")
                .collect(Collectors.joining());
        String secondFiles = "D|@" + secondId + "/modules\nF|@" + secondId + "/main.py\n";

        String snapshot = ComputerExplorerSnapshot.build("", List.of(
                robot(firstId, "Alpha", firstFiles),
                robot(secondId, "Beta", secondFiles)));

        assertTrue(snapshot.contains("D|@" + firstId + "|Alpha|"));
        assertTrue(snapshot.contains("D|@" + secondId + "|Beta|"));
        assertTrue(snapshot.contains("F|@" + secondId + "/main.py\n"));
        assertTrue(snapshot.length() <= ComputerExplorerSnapshot.MAX_CHARACTERS);
    }

    @Test
    void preservesBaseEntriesAndSanitizesMetadataDelimiters() {
        String id = UUID.randomUUID().toString();
        String snapshot = ComputerExplorerSnapshot.build("D|help\nF|help/info.rtf\n",
                List.of(new ComputerExplorerSnapshot.RobotEntry(
                        "@" + id, "bad|name\nD|injected", "blue|evil", false,
                        140, false, "event|forged\nnext", "done\nD|fake",
                        "F|@" + id + "/main.py\n")));

        assertTrue(snapshot.startsWith("D|help\nF|help/info.rtf\n"));
        assertTrue(snapshot.contains("D|@" + id + "|bad/name D/injected|blue/evil|0|100|0|event/forged next|done D/fake\n"));
        assertEquals(2, snapshot.lines().filter(line -> line.startsWith("D|")).count());
    }

    private static ComputerExplorerSnapshot.RobotEntry robot(String id, String name, String files) {
        return new ComputerExplorerSnapshot.RobotEntry(
                "@" + id, name, "blue", false, 100, false, "", "", files);
    }
}

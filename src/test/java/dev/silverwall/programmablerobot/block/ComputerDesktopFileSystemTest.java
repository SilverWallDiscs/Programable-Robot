package dev.silverwall.programmablerobot.block;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

final class ComputerDesktopFileSystemTest {
    @Test
    void createsEditsAndRestoresComputerOwnedFilesWithoutRobotPaths() {
        ComputerDesktopFileSystem filesystem = new ComputerDesktopFileSystem();
        assertTrue(filesystem.createDirectory("desktop/projects"));
        assertTrue(filesystem.createDirectory("desktop/projects/notes"));
        assertTrue(filesystem.createFile("desktop/projects/notes/readme.txt"));
        assertTrue(filesystem.saveFile("desktop/projects/notes/readme.txt", "RobOS desktop storage"));

        ComputerDesktopFileSystem restored = new ComputerDesktopFileSystem();
        restored.restore(filesystem.filesSnapshot(), filesystem.directoriesSnapshot());

        assertEquals("RobOS desktop storage",
                restored.readFile("desktop/projects/notes/readme.txt"));
        assertTrue(restored.isDirectory("desktop/projects"));
        assertTrue(restored.explorerEntries().contains("D|desktop/projects/notes\n"));
        assertTrue(restored.explorerEntries().contains("F|desktop/projects/notes/readme.txt\n"));
        assertFalse(restored.contains("@00000000-0000-0000-0000-000000000000/main.py"));
    }

    @Test
    void movesAndDeletesFoldersRecursively() {
        ComputerDesktopFileSystem filesystem = new ComputerDesktopFileSystem();
        assertTrue(filesystem.createDirectory("desktop/archive"));
        assertTrue(filesystem.createDirectory("desktop/archive/old"));
        assertTrue(filesystem.createFile("desktop/archive/old/log.txt"));
        assertTrue(filesystem.saveFile("desktop/archive/old/log.txt", "history"));

        assertTrue(filesystem.movePath("desktop/archive", "desktop/backup"));
        assertTrue(filesystem.isDirectory("desktop/backup/old"));
        assertEquals("history", filesystem.readFile("desktop/backup/old/log.txt"));
        assertNull(filesystem.readFile("desktop/archive/old/log.txt"));

        assertTrue(filesystem.deletePath("desktop/backup"));
        assertFalse(filesystem.contains("desktop/backup"));
        assertFalse(filesystem.contains("desktop/backup/old/log.txt"));
    }

    @Test
    void rejectsTraversalCrossNamespaceAndMissingParents() {
        ComputerDesktopFileSystem filesystem = new ComputerDesktopFileSystem();
        assertFalse(filesystem.createFile("../robot/main.py"));
        assertFalse(filesystem.createFile("desktop/../robot/main.py"));
        assertFalse(filesystem.createFile("desktop\\robot\\main.py"));
        assertFalse(filesystem.createFile("@00000000-0000-0000-0000-000000000000/main.py"));
        assertFalse(filesystem.createFile("desktop/missing/file.txt"));
        assertFalse(filesystem.createDirectory("desktop/../escape"));
        assertFalse(filesystem.deletePath("desktop"));
    }

    @Test
    void enforcesPerFileAndAggregateContentLimits() {
        ComputerDesktopFileSystem filesystem = new ComputerDesktopFileSystem();
        assertTrue(filesystem.createFile("desktop/large.txt"));
        assertFalse(filesystem.saveFile("desktop/large.txt",
                "x".repeat(ComputerDesktopFileSystem.MAX_FILE_CHARACTERS + 1)));
        assertTrue(filesystem.saveFile("desktop/large.txt",
                "x".repeat(ComputerDesktopFileSystem.MAX_FILE_CHARACTERS)));

        assertTrue(filesystem.createFile("desktop/second.txt"));
        assertFalse(filesystem.saveFile("desktop/second.txt",
                "y".repeat(ComputerDesktopFileSystem.MAX_TOTAL_FILE_CHARACTERS
                        - ComputerDesktopFileSystem.MAX_FILE_CHARACTERS + 1)));
        assertTrue(filesystem.saveFile("desktop/second.txt",
                "y".repeat(ComputerDesktopFileSystem.MAX_TOTAL_FILE_CHARACTERS
                        - ComputerDesktopFileSystem.MAX_FILE_CHARACTERS)));
    }

    @Test
    void refusesMovesIntoItselfAndExistingDestinations() {
        ComputerDesktopFileSystem filesystem = new ComputerDesktopFileSystem();
        assertTrue(filesystem.createDirectory("desktop/folder"));
        assertTrue(filesystem.createDirectory("desktop/folder/child"));
        assertTrue(filesystem.createDirectory("desktop/other"));
        assertFalse(filesystem.movePath("desktop/folder", "desktop/folder/child/moved"));
        assertFalse(filesystem.movePath("desktop/folder", "desktop/other"));
        assertTrue(filesystem.movePath("desktop/folder", "desktop/renamed"));
        assertTrue(filesystem.isDirectory("desktop/renamed/child"));
    }

    @Test
    void restoreIgnoresMalformedOrOverLimitSnapshotEntries() {
        ComputerDesktopFileSystem filesystem = new ComputerDesktopFileSystem();
        filesystem.restore(
                Map.of("safe.txt", "ok", "../escape.txt", "bad", "missing/file.txt", "bad"),
                Set.of("valid", "../escape", "missing/child"));
        assertEquals("ok", filesystem.readFile("desktop/safe.txt"));
        assertNull(filesystem.readFile("desktop/../escape.txt"));
        assertFalse(filesystem.contains("desktop/missing/child"));
    }
}

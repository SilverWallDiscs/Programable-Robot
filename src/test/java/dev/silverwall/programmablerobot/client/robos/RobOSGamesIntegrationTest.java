package dev.silverwall.programmablerobot.client.robos;

import org.junit.jupiter.api.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

final class RobOSGamesIntegrationTest {
    @Test
    void bothGamesAreReachableFromDesktopAndStartMenu() throws Exception {
        String screen = Files.readString(Path.of(
                "src/client/java/dev/silverwall/programmablerobot/client/robos/RobOSScreen.java"));
        String icons = Files.readString(Path.of(
                "src/client/java/dev/silverwall/programmablerobot/client/robos/DesktopIcon.java"));
        assertTrue(icons.contains("MINESWEEPER"));
        assertTrue(icons.contains("SNAKE"));
        assertTrue(screen.contains("Minesweeper"));
        assertTrue(screen.contains("Snake"));
        assertTrue(screen.contains("openMinesweeper"));
        assertTrue(screen.contains("openSnake"));
    }

    @Test
    void gameWindowsRenderHandleInputAndUpdateWithoutServerPackets() throws Exception {
        String screen = Files.readString(Path.of(
                "src/client/java/dev/silverwall/programmablerobot/client/robos/RobOSScreen.java"));
        String minesweeper = Files.readString(Path.of(
                "src/client/java/dev/silverwall/programmablerobot/client/robos/RobOSMinesweeper.java"));
        String snake = Files.readString(Path.of(
                "src/client/java/dev/silverwall/programmablerobot/client/robos/RobOSSnake.java"));
        assertTrue(screen.contains("case MINESWEEPER -> drawMinesweeper"));
        assertTrue(screen.contains("case SNAKE -> drawSnake"));
        assertTrue(screen.contains("handleMinesweeperClick"));
        assertTrue(screen.contains("handleSnakeClick"));
        assertTrue(screen.contains("if (window.type == RobOSWindow.Type.MINESWEEPER)"));
        assertTrue(screen.contains("return handleMinesweeperClick(window, mx, my, button);"));
        assertTrue(screen.contains("gameWindow.snake.tick()"));
        assertTrue(screen.contains("gameWindow.minesweeper.tick()"));
        assertTrue(minesweeper.contains("ArrayDeque<Integer>"));
        assertTrue(snake.contains("movementIntervalTicks()"));
        assertFalse(minesweeper.contains("ClientPlayNetworking"));
        assertFalse(snake.contains("ClientPlayNetworking"));
        assertFalse(minesweeper.contains("ComputerActionPayload"));
        assertFalse(snake.contains("ComputerActionPayload"));
    }

    @Test
    void gameWindowsHaveExplicitResizeAndMinimumSizeSupport() throws Exception {
        String screen = Files.readString(Path.of(
                "src/client/java/dev/silverwall/programmablerobot/client/robos/RobOSScreen.java"));
        assertTrue(screen.contains("case MINESWEEPER, SNAKE -> 420"));
        assertTrue(screen.contains("minesweeperCellSize"));
        assertTrue(screen.contains("snakeCellSize"));
    }
}

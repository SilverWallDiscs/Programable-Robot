package dev.silverwall.programmablerobot.client.robos;

import org.junit.jupiter.api.Test;
import java.util.Random;
import static org.junit.jupiter.api.Assertions.*;

final class RobOSMinesweeperTest {
    @Test
    void firstRevealIsAlwaysSafeAndMinePlacementIsExact() {
        RobOSMinesweeper game = new RobOSMinesweeper(new Random(41));
        assertTrue(game.reveal(4, 4));
        assertFalse(game.isMine(4, 4));
        assertTrue(game.isGenerated());
        int mines = 0;
        for (int y = 0; y < game.rows(); y++) {
            for (int x = 0; x < game.columns(); x++) if (game.isMine(y, x)) mines++;
        }
        assertEquals(game.mineCount(), mines);
    }

    @Test
    void flagsAreBoundedToHiddenCellsAndUpdateRemainingCounter() {
        RobOSMinesweeper game = new RobOSMinesweeper(new Random(5));
        assertTrue(game.toggleFlag(0, 0));
        assertEquals(9, game.remainingMines());
        assertFalse(game.reveal(0, 0));
        assertTrue(game.toggleFlag(0, 0));
        assertEquals(10, game.remainingMines());
        assertTrue(game.reveal(4, 4));
        int hiddenRow = -1, hiddenColumn = -1;
        for (int row = 0; row < game.rows() && hiddenRow < 0; row++) {
            for (int column = 0; column < game.columns(); column++) {
                if (game.cellState(row, column) == RobOSMinesweeper.CellState.HIDDEN) {
                    hiddenRow = row;
                    hiddenColumn = column;
                    break;
                }
            }
        }
        assertTrue(hiddenRow >= 0, "The board should still contain hidden cells after the first reveal.");
        assertTrue(game.toggleFlag(hiddenRow, hiddenColumn));
        assertFalse(game.toggleFlag(4, 4));
        assertEquals(9, game.remainingMines());
    }

    @Test
    void zeroCellsExpandSafelyAndRevealingAllSafeCellsWins() {
        RobOSMinesweeper game = new RobOSMinesweeper(new Random(17));
        assertTrue(game.reveal(4, 4));
        for (int row = 0; row < game.rows(); row++) {
            for (int column = 0; column < game.columns(); column++) {
                if (!game.isMine(row, column)) game.reveal(row, column);
            }
        }
        assertTrue(game.isWon());
        assertTrue(game.isFinished());
        assertFalse(game.isGameOver());
        assertFalse(game.reveal(0, 0));
        assertEquals(game.rows() * game.columns() - game.mineCount(), game.revealedSafeCells());
    }

    @Test
    void mineHitEndsTheGameAndFreezesTheTimer() {
        RobOSMinesweeper game = new RobOSMinesweeper(new Random(92));
        assertTrue(game.reveal(4, 4));
        for (int i = 0; i < 45; i++) game.tick();
        assertEquals(2, game.elapsedSeconds());
        int mineRow = -1, mineColumn = -1;
        for (int row = 0; row < game.rows() && mineRow < 0; row++) {
            for (int column = 0; column < game.columns(); column++) {
                if (game.isMine(row, column)) {
                    mineRow = row;
                    mineColumn = column;
                    break;
                }
            }
        }
        assertTrue(game.reveal(mineRow, mineColumn));
        assertTrue(game.isGameOver());
        assertEquals(RobOSMinesweeper.CellState.EXPLODED, game.cellState(mineRow, mineColumn));
        int seconds = game.elapsedSeconds();
        for (int i = 0; i < 40; i++) game.tick();
        assertEquals(seconds, game.elapsedSeconds());
        assertFalse(game.toggleFlag(0, 0));
    }

    @Test
    void difficultyChangesBoardDimensionsAndRestartClearsTheState() {
        RobOSMinesweeper game = new RobOSMinesweeper(new Random(6));
        game.restart(RobOSMinesweeper.Difficulty.EXPERT);
        assertEquals(24, game.columns());
        assertEquals(16, game.rows());
        assertEquals(60, game.mineCount());
        assertTrue(game.reveal(0, 0));
        game.restart();
        assertEquals(RobOSMinesweeper.Difficulty.EXPERT, game.difficulty());
        assertFalse(game.isGenerated());
        assertEquals(60, game.remainingMines());
        assertEquals(0, game.elapsedSeconds());
    }
}

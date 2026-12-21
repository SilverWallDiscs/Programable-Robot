package dev.silverwall.programmablerobot.client.robos;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Client-only Minesweeper rules. It has no world, network or robot-runtime dependencies. */
final class RobOSMinesweeper {
    enum Difficulty {
        BEGINNER("Beginner", 9, 9, 10),
        CLASSIC("Classic", 16, 16, 40),
        EXPERT("Expert", 24, 16, 60);

        private final String label;
        private final int columns;
        private final int rows;
        private final int mines;

        Difficulty(String label, int columns, int rows, int mines) {
            this.label = label;
            this.columns = columns;
            this.rows = rows;
            this.mines = mines;
        }

        String label() { return label; }
        int columns() { return columns; }
        int rows() { return rows; }
        int mines() { return mines; }
    }

    enum CellState { HIDDEN, FLAGGED, REVEALED, MINE, EXPLODED }

    private final Random random;
    private Difficulty difficulty;
    private boolean[][] mines;
    private boolean[][] revealed;
    private boolean[][] flagged;
    private boolean[][] exploded;
    private int[][] adjacent;
    private int revealedSafeCells;
    private int flagsPlaced;
    private int elapsedTicks;
    private boolean generated;
    private boolean gameOver;
    private boolean won;

    RobOSMinesweeper() { this(new Random()); }

    RobOSMinesweeper(Random random) {
        this.random = random == null ? new Random() : random;
        restart(Difficulty.BEGINNER);
    }

    void restart() { restart(difficulty); }

    void restart(Difficulty nextDifficulty) {
        difficulty = nextDifficulty == null ? Difficulty.BEGINNER : nextDifficulty;
        mines = new boolean[difficulty.rows()][difficulty.columns()];
        revealed = new boolean[difficulty.rows()][difficulty.columns()];
        flagged = new boolean[difficulty.rows()][difficulty.columns()];
        exploded = new boolean[difficulty.rows()][difficulty.columns()];
        adjacent = new int[difficulty.rows()][difficulty.columns()];
        revealedSafeCells = 0;
        flagsPlaced = 0;
        elapsedTicks = 0;
        generated = false;
        gameOver = false;
        won = false;
    }

    boolean reveal(int row, int column) {
        if (!inside(row, column) || gameOver || won || revealed[row][column] || flagged[row][column]) return false;
        if (!generated) generateMines(row, column);
        if (mines[row][column]) {
            exploded[row][column] = true;
            gameOver = true;
            return true;
        }
        revealRegion(row, column);
        if (revealedSafeCells >= difficulty.rows() * difficulty.columns() - difficulty.mines()) won = true;
        return true;
    }

    boolean toggleFlag(int row, int column) {
        if (!inside(row, column) || gameOver || won || revealed[row][column]) return false;
        flagged[row][column] = !flagged[row][column];
        flagsPlaced += flagged[row][column] ? 1 : -1;
        return true;
    }

    void tick() {
        if (generated && !gameOver && !won) elapsedTicks++;
    }

    private void generateMines(int safeRow, int safeColumn) {
        // Shuffle the finite set of eligible cells so placement work has a strict
        // upper bound and the first reveal is always safe.
        List<Integer> candidates = new ArrayList<>(difficulty.rows() * difficulty.columns() - 1);
        for (int row = 0; row < difficulty.rows(); row++) {
            for (int column = 0; column < difficulty.columns(); column++) {
                if (row != safeRow || column != safeColumn) {
                    candidates.add(row * difficulty.columns() + column);
                }
            }
        }
        for (int index = candidates.size() - 1; index > 0; index--) {
            int other = random.nextInt(index + 1);
            int value = candidates.get(index);
            candidates.set(index, candidates.get(other));
            candidates.set(other, value);
        }
        for (int index = 0; index < difficulty.mines(); index++) {
            int cell = candidates.get(index);
            mines[cell / difficulty.columns()][cell % difficulty.columns()] = true;
        }
        for (int row = 0; row < difficulty.rows(); row++) {
            for (int column = 0; column < difficulty.columns(); column++) {
                if (!mines[row][column]) continue;
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int nextRow = row + dy, nextColumn = column + dx;
                        if (inside(nextRow, nextColumn)) adjacent[nextRow][nextColumn]++;
                    }
                }
            }
        }
        generated = true;
    }

    private void revealRegion(int firstRow, int firstColumn) {
        ArrayDeque<Integer> pending = new ArrayDeque<>();
        boolean[][] queued = new boolean[difficulty.rows()][difficulty.columns()];
        pending.add(firstRow * difficulty.columns() + firstColumn);
        queued[firstRow][firstColumn] = true;
        while (!pending.isEmpty()) {
            int cell = pending.removeFirst();
            int row = cell / difficulty.columns(), column = cell % difficulty.columns();
            if (!inside(row, column) || revealed[row][column] || flagged[row][column] || mines[row][column]) continue;
            revealed[row][column] = true;
            revealedSafeCells++;
            if (adjacent[row][column] != 0) continue;
            for (int dy = -1; dy <= 1; dy++) {
                for (int dx = -1; dx <= 1; dx++) {
                    if (dx == 0 && dy == 0) continue;
                    int nextRow = row + dy, nextColumn = column + dx;
                    if (inside(nextRow, nextColumn) && !queued[nextRow][nextColumn]
                            && !revealed[nextRow][nextColumn] && !flagged[nextRow][nextColumn]
                            && !mines[nextRow][nextColumn]) {
                        queued[nextRow][nextColumn] = true;
                        pending.addLast(nextRow * difficulty.columns() + nextColumn);
                    }
                }
            }
        }
    }

    CellState cellState(int row, int column) {
        if (!inside(row, column)) return CellState.HIDDEN;
        if (exploded[row][column]) return CellState.EXPLODED;
        if (flagged[row][column]) return CellState.FLAGGED;
        if (revealed[row][column]) return mines[row][column] ? CellState.MINE : CellState.REVEALED;
        if (gameOver && mines[row][column]) return CellState.MINE;
        return CellState.HIDDEN;
    }

    int adjacentMines(int row, int column) { return inside(row, column) ? adjacent[row][column] : 0; }
    boolean isMine(int row, int column) { return inside(row, column) && mines[row][column]; }
    boolean isGenerated() { return generated; }
    boolean isGameOver() { return gameOver; }
    boolean isWon() { return won; }
    boolean isFinished() { return gameOver || won; }
    int columns() { return difficulty.columns(); }
    int rows() { return difficulty.rows(); }
    int mineCount() { return difficulty.mines(); }
    int flagsPlaced() { return flagsPlaced; }
    int remainingMines() { return difficulty.mines() - flagsPlaced; }
    int elapsedSeconds() { return elapsedTicks / 20; }
    Difficulty difficulty() { return difficulty; }
    int revealedSafeCells() { return revealedSafeCells; }

    private boolean inside(int row, int column) {
        return row >= 0 && row < difficulty.rows() && column >= 0 && column < difficulty.columns();
    }
}

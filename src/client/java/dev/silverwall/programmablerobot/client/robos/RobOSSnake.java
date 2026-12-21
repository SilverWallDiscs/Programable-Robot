package dev.silverwall.programmablerobot.client.robos;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Random;

/** Client-only Snake simulation. Updates are fixed-tick and never schedule robot work. */
final class RobOSSnake {
    static final int GRID_WIDTH = 24;
    static final int GRID_HEIGHT = 16;
    static final int POINTS_PER_FOOD = 10;

    enum Direction {
        UP(0, -1), RIGHT(1, 0), DOWN(0, 1), LEFT(-1, 0);
        private final int dx;
        private final int dy;
        Direction(int dx, int dy) { this.dx = dx; this.dy = dy; }
        int dx() { return dx; }
        int dy() { return dy; }
        boolean isOpposite(Direction other) {
            return other != null && dx + other.dx == 0 && dy + other.dy == 0;
        }
    }

    record Cell(int x, int y) { }

    private final Random random;
    private final ArrayDeque<Cell> body = new ArrayDeque<>();
    private Direction direction = Direction.RIGHT;
    private Direction queuedDirection = Direction.RIGHT;
    private Cell food;
    private int score;
    private int elapsedTicks;
    private int movementTicks;
    private boolean paused;
    private boolean gameOver;
    private boolean won;

    RobOSSnake() { this(new Random()); }

    RobOSSnake(Random random) {
        this.random = random == null ? new Random() : random;
        restart();
    }

    void restart() {
        body.clear();
        int centerX = GRID_WIDTH / 2, centerY = GRID_HEIGHT / 2;
        body.addFirst(new Cell(centerX, centerY));
        body.addLast(new Cell(centerX - 1, centerY));
        body.addLast(new Cell(centerX - 2, centerY));
        direction = Direction.RIGHT;
        queuedDirection = Direction.RIGHT;
        score = 0;
        elapsedTicks = 0;
        movementTicks = 0;
        paused = false;
        gameOver = false;
        won = false;
        spawnFood();
    }

    boolean changeDirection(Direction next) {
        if (next == null || gameOver || won || next.isOpposite(direction)) return false;
        queuedDirection = next;
        return true;
    }

    void togglePaused() {
        if (!gameOver && !won) paused = !paused;
    }

    void tick() {
        if (paused || gameOver || won) return;
        elapsedTicks++;
        movementTicks++;
        if (movementTicks >= movementIntervalTicks()) {
            movementTicks = 0;
            advance();
        }
    }

    private void advance() {
        direction = queuedDirection;
        Cell head = body.peekFirst();
        Cell next = new Cell(head.x() + direction.dx(), head.y() + direction.dy());
        if (next.x() < 0 || next.x() >= GRID_WIDTH || next.y() < 0 || next.y() >= GRID_HEIGHT) {
            gameOver = true;
            return;
        }
        boolean eating = next.equals(food);
        Cell tail = body.peekLast();
        if (body.contains(next) && (eating || !next.equals(tail))) {
            gameOver = true;
            return;
        }
        body.addFirst(next);
        if (eating) {
            score += POINTS_PER_FOOD;
            if (body.size() >= GRID_WIDTH * GRID_HEIGHT) {
                won = true;
                food = null;
            } else {
                spawnFood();
            }
        } else {
            body.removeLast();
        }
    }

    private void spawnFood() {
        for (int attempt = 0; attempt < GRID_WIDTH * GRID_HEIGHT * 2; attempt++) {
            Cell candidate = new Cell(random.nextInt(GRID_WIDTH), random.nextInt(GRID_HEIGHT));
            if (!body.contains(candidate)) {
                food = candidate;
                return;
            }
        }
        for (int y = 0; y < GRID_HEIGHT; y++) {
            for (int x = 0; x < GRID_WIDTH; x++) {
                Cell candidate = new Cell(x, y);
                if (!body.contains(candidate)) {
                    food = candidate;
                    return;
                }
            }
        }
        food = null;
        won = true;
    }

    List<Cell> body() { return List.copyOf(body); }
    Cell head() { return body.peekFirst(); }
    Cell food() { return food; }
    Direction direction() { return direction; }
    int score() { return score; }
    int elapsedSeconds() { return elapsedTicks / 20; }
    int speedLevel() { return 1 + score / 50; }
    int movementIntervalTicks() { return Math.max(3, 8 - score / 50); }
    boolean isPaused() { return paused; }
    boolean isGameOver() { return gameOver; }
    boolean isWon() { return won; }
    boolean isFinished() { return gameOver || won; }
}

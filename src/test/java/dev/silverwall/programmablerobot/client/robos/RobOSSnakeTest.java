package dev.silverwall.programmablerobot.client.robos;

import org.junit.jupiter.api.Test;
import java.util.Random;
import static org.junit.jupiter.api.Assertions.*;

final class RobOSSnakeTest {
    private static final class SequenceRandom extends Random {
        private final int[] values = {13, 8, 14, 8, 15, 8, 16, 8, 17, 8, 18, 8};
        private int index;
        @Override
        public int nextInt(int bound) {
            return Math.floorMod(values[Math.min(index++, values.length - 1)], bound);
        }
    }

    @Test
    void startsWithThreeSegmentsAndFoodOutsideTheBody() {
        RobOSSnake game = new RobOSSnake(new Random(1));
        assertEquals(3, game.body().size());
        assertEquals(new RobOSSnake.Cell(12, 8), game.head());
        assertFalse(game.body().contains(game.food()));
        assertEquals(RobOSSnake.Direction.RIGHT, game.direction());
    }

    @Test
    void rejectsReverseTurnsAndMovesOnlyOnBoundedFixedTicks() {
        RobOSSnake game = new RobOSSnake(new Random(2));
        assertFalse(game.changeDirection(RobOSSnake.Direction.LEFT));
        assertTrue(game.changeDirection(RobOSSnake.Direction.UP));
        assertFalse(game.changeDirection(RobOSSnake.Direction.LEFT));
        assertEquals(new RobOSSnake.Cell(12, 8), game.head());
        for (int i = 0; i < game.movementIntervalTicks() - 1; i++) game.tick();
        assertEquals(new RobOSSnake.Cell(12, 8), game.head());
        game.tick();
        assertEquals(new RobOSSnake.Cell(12, 7), game.head());
    }

    @Test
    void eatingFoodIncreasesScoreAndProgressivelyRaisesSpeed() {
        RobOSSnake game = new RobOSSnake(new SequenceRandom());
        assertEquals(new RobOSSnake.Cell(13, 8), game.food());
        for (int food = 0; food < 5; food++) {
            int interval = game.movementIntervalTicks();
            for (int tick = 0; tick < interval; tick++) game.tick();
        }
        assertEquals(50, game.score());
        assertEquals(8, game.body().size());
        assertEquals(2, game.speedLevel());
        assertEquals(7, game.movementIntervalTicks());
        assertFalse(game.body().contains(game.food()));
    }


    @Test
    void selfCollisionEndsTheGameAfterGrowingAroundATurn() {
        Random pathRandom = new Random() {
            private final int[] positions = {13, 8, 13, 7, 12, 7, 14, 7};
            private int position;
            @Override
            public int nextInt(int bound) {
                return Math.floorMod(positions[Math.min(position++, positions.length - 1)], bound);
            }
        };
        RobOSSnake game = new RobOSSnake(pathRandom);
        for (int i = 0; i < game.movementIntervalTicks(); i++) game.tick();
        assertTrue(game.changeDirection(RobOSSnake.Direction.UP));
        for (int i = 0; i < game.movementIntervalTicks(); i++) game.tick();
        assertTrue(game.changeDirection(RobOSSnake.Direction.LEFT));
        for (int i = 0; i < game.movementIntervalTicks(); i++) game.tick();
        assertTrue(game.changeDirection(RobOSSnake.Direction.DOWN));
        for (int i = 0; i < game.movementIntervalTicks(); i++) game.tick();
        assertTrue(game.isGameOver());
    }

    @Test
    void pauseFreezesMovementAndRestartResetsTheRun() {
        RobOSSnake game = new RobOSSnake(new Random(3));
        game.togglePaused();
        RobOSSnake.Cell head = game.head();
        for (int i = 0; i < 80; i++) game.tick();
        assertEquals(head, game.head());
        assertEquals(0, game.elapsedSeconds());
        game.togglePaused();
        game.restart();
        assertEquals(0, game.score());
        assertEquals(3, game.body().size());
        assertFalse(game.isPaused());
        assertFalse(game.isFinished());
    }

    @Test
    void wallCollisionStopsTheGameAndFreezesTheSimulation() {
        RobOSSnake game = new RobOSSnake(new Random(4));
        for (int i = 0; i < 200 && !game.isFinished(); i++) game.tick();
        assertTrue(game.isGameOver());
        RobOSSnake.Cell head = game.head();
        for (int i = 0; i < 40; i++) game.tick();
        assertEquals(head, game.head());
    }
}

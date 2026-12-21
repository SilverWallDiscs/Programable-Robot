package dev.silverwall.programmablerobot.robos;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RobOSWindowGeometryTest {
    @Test
    void resizesRightAndBottomEdgesIndependently() {
        var initial = new RobOSWindowGeometry.Bounds(100, 80, 400, 260);
        var resized = RobOSWindowGeometry.resize(initial, 120, 90,
                RobOSWindowGeometry.RIGHT | RobOSWindowGeometry.BOTTOM,
                900, 700, 28, 240, 180);

        assertEquals(new RobOSWindowGeometry.Bounds(100, 80, 520, 350), resized);
    }

    @Test
    void resizingLeftAndTopKeepsOppositeEdgesFixed() {
        var initial = new RobOSWindowGeometry.Bounds(100, 80, 400, 260);
        var resized = RobOSWindowGeometry.resize(initial, -40, -20,
                RobOSWindowGeometry.LEFT | RobOSWindowGeometry.TOP,
                900, 700, 28, 240, 180);

        assertEquals(new RobOSWindowGeometry.Bounds(60, 60, 440, 280), resized);
        assertEquals(initial.right(), resized.right());
        assertEquals(initial.bottom(), resized.bottom());
    }

    @Test
    void resizeClampsToMinimumDimensionsAndDesktopWorkArea() {
        var initial = new RobOSWindowGeometry.Bounds(100, 80, 400, 260);
        var tooSmall = RobOSWindowGeometry.resize(initial, 900, 900,
                RobOSWindowGeometry.LEFT | RobOSWindowGeometry.TOP,
                900, 700, 28, 240, 180);

        assertEquals(240, tooSmall.width());
        assertEquals(180, tooSmall.height());
        assertTrue(tooSmall.x() >= 0);
        assertTrue(tooSmall.y() >= 0);
        assertTrue(tooSmall.right() <= 900);
        assertTrue(tooSmall.bottom() <= 672);
    }

    @Test
    void resizedWindowCanReachRightAndBottomLimits() {
        var initial = new RobOSWindowGeometry.Bounds(100, 80, 400, 260);
        var resized = RobOSWindowGeometry.resize(initial, 1000, 1000,
                RobOSWindowGeometry.RIGHT | RobOSWindowGeometry.BOTTOM,
                900, 700, 28, 240, 180);

        assertEquals(900, resized.right());
        assertEquals(672, resized.bottom());
    }

    @Test
    void clampsWindowToKeepTitleAndMinimumWidthReachableAfterViewportShrink() {
        var original = new RobOSWindowGeometry.Bounds(780, 610, 500, 400);
        var reachable = RobOSWindowGeometry.keepReachable(original, 900, 700, 28, 80, 22);

        assertTrue(reachable.x() < 900);
        assertTrue(reachable.right() >= 820);
        assertTrue(reachable.y() <= 650);
        assertTrue(reachable.bottom() <= 672);
    }
}

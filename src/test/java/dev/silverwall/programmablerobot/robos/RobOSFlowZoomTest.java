package dev.silverwall.programmablerobot.robos;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RobOSFlowZoomTest {
    @Test
    void zoomKeepsWorldPointUnderCursorFixed() {
        double zoom = 1.0D;
        double panX = 120.0D;
        double panY = -40.0D;
        double cursorX = 420.0D;
        double cursorY = 260.0D;
        double viewportX = 20.0D;
        double viewportY = 80.0D;
        double worldX = (cursorX - viewportX) / zoom - panX;
        double worldY = (cursorY - viewportY) / zoom - panY;

        var next = RobOSFlowZoom.zoomAt(zoom, panX, panY, cursorX, cursorY,
                viewportX, viewportY, 1.5D);

        assertEquals(worldX, (cursorX - viewportX) / next.zoom() - next.panX(), 1.0E-9D);
        assertEquals(worldY, (cursorY - viewportY) / next.zoom() - next.panY(), 1.0E-9D);
    }

    @Test
    void zoomIsClampedToSupportedOverviewAndDetailLimits() {
        var overview = RobOSFlowZoom.zoomAt(0.5D, 0, 0, 0, 0, 0, 0, 0.001D);
        var detail = RobOSFlowZoom.zoomAt(2.5D, 0, 0, 0, 0, 0, 0, 100.0D);

        assertEquals(RobOSFlowZoom.MIN_ZOOM, overview.zoom());
        assertEquals(RobOSFlowZoom.MAX_ZOOM, detail.zoom());
    }

    @Test
    void fitCentersTheContentAndChoosesTheLargestSafeZoom() {
        var view = RobOSFlowZoom.fit(100, 50, 500, 250, 800, 500, 40);
        double centerWorldX = 300.0D;
        double centerWorldY = 150.0D;

        assertEquals(1.8D, view.zoom(), 1.0E-9D);
        assertEquals(400.0D, (centerWorldX + view.panX()) * view.zoom(), 1.0E-9D);
        assertEquals(250.0D, (centerWorldY + view.panY()) * view.zoom(), 1.0E-9D);
    }

    @Test
    void emptyOrInvalidContentProducesSafeFiniteViewport() {
        var view = RobOSFlowZoom.fit(0, 0, 0, 0, 0, 0, 20);

        assertTrue(Double.isFinite(view.zoom()));
        assertTrue(view.zoom() >= RobOSFlowZoom.MIN_ZOOM);
        assertTrue(Double.isFinite(view.panX()));
        assertTrue(Double.isFinite(view.panY()));
    }
}

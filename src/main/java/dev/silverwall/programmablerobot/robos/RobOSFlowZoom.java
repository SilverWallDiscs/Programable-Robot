package dev.silverwall.programmablerobot.robos;

/** Cursor-anchored zoom and fit-to-content transforms for the RobOS Flow canvas. */
public final class RobOSFlowZoom {
    public static final double MIN_ZOOM = 0.20D;
    public static final double MAX_ZOOM = 3.50D;

    public record View(double zoom, double panX, double panY) {}

    private RobOSFlowZoom() {}

    public static View zoomAt(double currentZoom, double panX, double panY,
                              double cursorX, double cursorY,
                              double viewportX, double viewportY, double multiplier) {
        double oldZoom = clamp(currentZoom, MIN_ZOOM, MAX_ZOOM);
        double requested = oldZoom * (Double.isFinite(multiplier) ? multiplier : 1.0D);
        double nextZoom = clamp(requested, MIN_ZOOM, MAX_ZOOM);
        double worldX = (cursorX - viewportX) / oldZoom - panX;
        double worldY = (cursorY - viewportY) / oldZoom - panY;
        return new View(nextZoom,
                (cursorX - viewportX) / nextZoom - worldX,
                (cursorY - viewportY) / nextZoom - worldY);
    }

    public static View fit(double minX, double minY, double maxX, double maxY,
                           double viewportWidth, double viewportHeight, double padding) {
        double spanX = Math.max(1.0D, maxX - minX);
        double spanY = Math.max(1.0D, maxY - minY);
        double availableWidth = Math.max(1.0D, viewportWidth - Math.max(0.0D, padding) * 2.0D);
        double availableHeight = Math.max(1.0D, viewportHeight - Math.max(0.0D, padding) * 2.0D);
        double zoom = clamp(Math.min(availableWidth / spanX, availableHeight / spanY),
                MIN_ZOOM, MAX_ZOOM);
        double centerX = (minX + maxX) / 2.0D;
        double centerY = (minY + maxY) / 2.0D;
        return new View(zoom, viewportWidth / (2.0D * zoom) - centerX,
                viewportHeight / (2.0D * zoom) - centerY);
    }

    private static double clamp(double value, double minimum, double maximum) {
        if (!Double.isFinite(value)) return 1.0D;
        return Math.max(minimum, Math.min(maximum, value));
    }
}

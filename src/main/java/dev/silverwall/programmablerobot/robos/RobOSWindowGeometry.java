package dev.silverwall.programmablerobot.robos;

/** Pure geometry rules for resizing and keeping RobOS windows reachable. */
public final class RobOSWindowGeometry {
    public static final int LEFT = 1;
    public static final int RIGHT = 1 << 1;
    public static final int TOP = 1 << 2;
    public static final int BOTTOM = 1 << 3;

    public record Bounds(int x, int y, int width, int height) {
        public Bounds {
            if (width < 1 || height < 1) throw new IllegalArgumentException("Window dimensions must be positive");
        }
        public int right() { return x + width; }
        public int bottom() { return y + height; }
    }

    private RobOSWindowGeometry() {}

    public static Bounds resize(Bounds initial, int deltaX, int deltaY, int edges,
                                int viewportWidth, int viewportHeight, int taskbarHeight,
                                int minimumWidth, int minimumHeight) {
        int maxX = Math.max(1, viewportWidth);
        int maxY = Math.max(1, viewportHeight - Math.max(0, taskbarHeight));
        int minWidth = Math.max(1, Math.min(minimumWidth, maxX));
        int minHeight = Math.max(1, Math.min(minimumHeight, maxY));

        int left = clamp(initial.x(), 0, maxX - minWidth);
        int top = clamp(initial.y(), 0, maxY - minHeight);
        int right = clamp(initial.right(), left + minWidth, maxX);
        int bottom = clamp(initial.bottom(), top + minHeight, maxY);

        if ((edges & LEFT) != 0) left = clamp(initial.x() + deltaX, 0, right - minWidth);
        if ((edges & RIGHT) != 0) right = clamp(initial.right() + deltaX, left + minWidth, maxX);
        if ((edges & TOP) != 0) top = clamp(initial.y() + deltaY, 0, bottom - minHeight);
        if ((edges & BOTTOM) != 0) bottom = clamp(initial.bottom() + deltaY, top + minHeight, maxY);

        return new Bounds(left, top, right - left, bottom - top);
    }

    /** Keeps the title bar reachable even when the viewport shrinks after a GUI-scale change. */
    public static Bounds keepReachable(Bounds value, int viewportWidth, int viewportHeight,
                                       int taskbarHeight, int minimumVisibleWidth, int titleHeight) {
        int maxX = Math.max(1, viewportWidth);
        int maxY = Math.max(1, viewportHeight - Math.max(0, taskbarHeight));
        int width = clamp(value.width(), 1, maxX);
        int height = clamp(value.height(), 1, maxY);
        int visibleWidth = Math.max(1, Math.min(minimumVisibleWidth, width));
        int visibleTitle = Math.max(1, Math.min(titleHeight, height));
        int x = width <= maxX
                ? clamp(value.x(), 0, maxX - width)
                : clamp(value.x(), visibleWidth - width, maxX - visibleWidth);
        int y = height <= maxY
                ? clamp(value.y(), 0, maxY - height)
                : clamp(value.y(), 0, maxY - visibleTitle);
        return new Bounds(x, y, width, height);
    }

    private static int clamp(int value, int minimum, int maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }
}

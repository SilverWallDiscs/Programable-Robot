package dev.silverwall.programmablerobot.client.robos;

/**
 * Single source of truth for the documentation app's window-relative geometry.
 * All rectangles use GUI coordinates and right/bottom exclusive bounds.
 */
final class DocumentationBrowserLayout {
    static final int HEADER_HEIGHT = 34;
    static final int SIDEBAR_WIDTH = 146;
    static final int TOC_WIDTH = 120;

    record Rect(int left, int top, int right, int bottom) {
        int width() { return Math.max(0, right - left); }
        int height() { return Math.max(0, bottom - top); }
        boolean isEmpty() { return right <= left || bottom <= top; }
        boolean contains(double x, double y) {
            return x >= left && x < right && y >= top && y < bottom;
        }
        boolean contains(Rect other) {
            return other.left >= left && other.top >= top
                    && other.right <= right && other.bottom <= bottom;
        }
        Rect intersect(Rect other) {
            return new Rect(Math.max(left, other.left), Math.max(top, other.top),
                    Math.min(right, other.right), Math.min(bottom, other.bottom));
        }
    }

    record Layout(
            Rect windowClip,
            Rect browser,
            Rect header,
            Rect sidebar,
            Rect sidebarViewport,
            Rect content,
            Rect contentViewport,
            Rect toc,
            Rect tocViewport,
            Rect search,
            Rect searchResultsClip
    ) { }

    private DocumentationBrowserLayout() { }

    static Layout calculate(RobOSWindow window) {
        int x = window.x + 8;
        int y = window.y + 31;
        int width = Math.max(1, window.width - 16);
        int height = Math.max(1, window.height - 39);
        int bodyY = y + HEADER_HEIGHT;
        int bodyHeight = Math.max(1, height - HEADER_HEIGHT);
        int sidebarWidth = Math.min(SIDEBAR_WIDTH, Math.max(112, width / 4));
        int tocWidth = width >= 720 ? TOC_WIDTH : 0;
        int contentX = x + sidebarWidth + 1;
        int contentWidth = Math.max(1, width - sidebarWidth - tocWidth - 2);
        int tocX = contentX + contentWidth + 1;
        int searchWidth = Math.min(212, Math.max(144, width / 3));
        int searchX = x + width - searchWidth - 8;

        Rect windowClip = new Rect(window.x + 1, window.y + 28,
                window.x + window.width - 1, window.y + window.height - 1);
        Rect browser = new Rect(x, y, x + width, y + height);
        Rect header = new Rect(x, y, x + width, y + HEADER_HEIGHT);
        Rect sidebar = new Rect(x, bodyY, x + sidebarWidth, bodyY + bodyHeight);
        Rect sidebarViewport = new Rect(x + 2, bodyY + 26,
                x + sidebarWidth - 2, bodyY + bodyHeight - 2);
        Rect content = new Rect(contentX, bodyY, contentX + contentWidth, bodyY + bodyHeight);
        Rect contentViewport = new Rect(contentX + 1, bodyY + 1,
                contentX + contentWidth - 1, bodyY + bodyHeight - 1);
        Rect toc = tocWidth == 0 ? new Rect(0, 0, 0, 0)
                : new Rect(tocX, bodyY, tocX + tocWidth, bodyY + bodyHeight);
        Rect tocViewport = tocWidth == 0 ? new Rect(0, 0, 0, 0)
                : new Rect(tocX + 2, bodyY + 30, tocX + tocWidth - 2, bodyY + bodyHeight - 2);
        Rect search = new Rect(searchX, y + 5, searchX + searchWidth, y + 28);
        return new Layout(windowClip, browser, header, sidebar, sidebarViewport,
                content, contentViewport, toc, tocViewport, search, windowClip);
    }

    static int maxScroll(int contentHeight, int viewportHeight) {
        return Math.max(0, contentHeight - Math.max(0, viewportHeight));
    }

    /** Positive wheel delta means scroll up; negative means scroll down. */
    static int scrollBy(int current, double wheelDelta, int pixelsPerNotch, int maxScroll) {
        int delta = (int) Math.round(wheelDelta * pixelsPerNotch);
        return Math.max(0, Math.min(Math.max(0, maxScroll), current - delta));
    }

    static Rect clip(Rect bounds, Rect viewport) {
        return bounds.intersect(viewport);
    }
}

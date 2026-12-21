package dev.silverwall.programmablerobot.client.robos;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class DocumentationBrowserLayoutTest {
    private int countOccurrences(String source, String needle) {
        int count = 0;
        for (int index = 0; (index = source.indexOf(needle, index)) >= 0; index += needle.length()) count++;
        return count;
    }

    private RobOSWindow window(int x, int y) {
        return new RobOSWindow("docs", RobOSWindow.Type.DOCUMENTATION,
                "Documentation", x, y, 820, 520, 1, "desktop");
    }

    @Test
    void everyDocumentationPanelIsAnchoredToItsWindowAndMovesWithIt() {
        DocumentationBrowserLayout.Layout first =
                DocumentationBrowserLayout.calculate(window(40, 55));
        DocumentationBrowserLayout.Layout moved =
                DocumentationBrowserLayout.calculate(window(190, 115));

        assertTrue(first.windowClip().contains(first.header()));
        assertTrue(first.windowClip().contains(first.sidebar()));
        assertTrue(first.windowClip().contains(first.content()));
        assertTrue(first.windowClip().contains(first.toc()));
        assertTrue(first.windowClip().contains(first.search()));

        assertEquals(150, moved.browser().left() - first.browser().left());
        assertEquals(60, moved.browser().top() - first.browser().top());
        assertEquals(150, moved.contentViewport().left() - first.contentViewport().left());
        assertEquals(60, moved.contentViewport().top() - first.contentViewport().top());
        assertEquals(150, moved.search().left() - first.search().left());
        assertEquals(60, moved.search().top() - first.search().top());
    }

    @Test
    void scrollRangeUsesTheActualScrollableContentAndClampsBothDirections() {
        int max = DocumentationBrowserLayout.maxScroll(1_600, 420);
        assertEquals(1_180, max);
        assertEquals(36, DocumentationBrowserLayout.scrollBy(0, -1.0, 36, max));
        assertEquals(0, DocumentationBrowserLayout.scrollBy(36, 1.0, 36, max));
        assertEquals(max, DocumentationBrowserLayout.scrollBy(max, -100.0, 36, max));
        assertEquals(0, DocumentationBrowserLayout.scrollBy(0, 100.0, 36, max));
        assertEquals(0, DocumentationBrowserLayout.maxScroll(300, 420));
    }

    @Test
    void partiallyVisibleHitTargetsAreClippedToTheCurrentViewport() {
        DocumentationBrowserLayout.Rect viewport =
                new DocumentationBrowserLayout.Rect(100, 140, 500, 440);
        DocumentationBrowserLayout.Rect target =
                new DocumentationBrowserLayout.Rect(80, 420, 160, 460);
        DocumentationBrowserLayout.Rect clipped =
                DocumentationBrowserLayout.clip(target, viewport);

        assertEquals(new DocumentationBrowserLayout.Rect(100, 420, 160, 440), clipped);
        assertTrue(viewport.contains(clipped));
        assertFalse(clipped.contains(99, 430));
        assertTrue(clipped.contains(120, 430));
    }

    @Test
    void documentationSearchAcceptsTextAndCapsItWithoutSplittingUnicode() {
        RobOSWindow window = new RobOSWindow("docs", RobOSWindow.Type.DOCUMENTATION,
                "Documentation", 12, 20, 640, 400, 1, "desktop");
        window.docsSearchFocused = true;
        DocumentationBrowser.appendSearchText(window, "move_to ");
        DocumentationBrowser.appendSearchText(window, "café");
        assertEquals("move_to café", window.docsSearchQuery);

        DocumentationBrowser.appendSearchText(window, "x".repeat(100));
        assertEquals(80, window.docsSearchQuery.codePointCount(0, window.docsSearchQuery.length()));
        assertTrue(window.docsSearchQuery.startsWith("move_to café"));
    }

    @Test
    void typingInTheActiveDocumentationWindowAutomaticallyFeedsSearch() {
        RobOSWindow window = window(90, 70);
        window.docsSearchFocused = false;

        assertTrue(DocumentationBrowser.receiveSearchText(window, "robot"));
        assertTrue(window.docsSearchFocused);
        assertEquals("robot", window.docsSearchQuery);
        assertFalse(dev.silverwall.programmablerobot.robos.docs.RobOSDocumentation
                .search(window.docsSearchQuery).isEmpty());

        assertTrue(DocumentationBrowser.receiveSearchText(window, " movement"));
        assertEquals("robot movement", window.docsSearchQuery);
    }

    @Test
    void nonPrintableInputDoesNotStealDocumentationSearchFocus() {
        RobOSWindow window = window(90, 70);
        assertFalse(DocumentationBrowser.receiveSearchText(window, String.valueOf((char) 1)));
        assertFalse(window.docsSearchFocused);
        assertEquals("", window.docsSearchQuery);
    }

    @Test
    void searchFieldFocusUsesCurrentWindowGeometryAndClearHitbox() {
        RobOSWindow window = window(90, 70);
        DocumentationBrowserLayout.Rect search =
                DocumentationBrowserLayout.calculate(window).search();
        window.docsSearchQuery = "robot movement";

        assertTrue(DocumentationBrowser.focusSearchAt(window,
                search.left() + 10, search.top() + 8));
        assertTrue(window.docsSearchFocused);
        assertEquals("robot movement", window.docsSearchQuery);

        assertTrue(DocumentationBrowser.focusSearchAt(window,
                search.right() - 8, search.top() + 8));
        assertTrue(window.docsSearchFocused);
        assertEquals("", window.docsSearchQuery);
        assertFalse(DocumentationBrowser.focusSearchAt(window,
                search.left() - 1, search.top() + 8));
    }

    @Test
    void documentationDoesNotDependOnExtractorScissorForArticleText() throws Exception {
        String source = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/client/java/dev/silverwall/programmablerobot/client/robos/DocumentationBrowser.java"));
        assertEquals(0, countOccurrences(source, "enableScissor("));
        assertEquals(0, countOccurrences(source, "disableScissor("));
        assertTrue(source.contains("fullyVisible(clip, blockStart, blockHeight)"));
    }

    @Test
    void clickingSidebarEntryChangesArticleAndSearchKeepsAcceptingTypedText() {
        RobOSWindow window = window(90, 70);
        window.docsPageId = "overview";
        window.docsContentScroll = 240;
        window.docsHitTargets.add(new DocumentationBrowser.HitTarget(
                250, 180, 120, 18, "page", "quick-start"));

        assertTrue(DocumentationBrowser.mouseClicked(window, 270, 188));
        assertEquals("quick-start", window.docsPageId);
        assertEquals(0, window.docsContentScroll);

        var search = DocumentationBrowserLayout.calculate(window).search();
        assertTrue(DocumentationBrowser.mouseClicked(window, search.left() + 12, search.top() + 8));
        assertTrue(window.docsSearchFocused);
        DocumentationBrowser.appendSearchText(window, "move_to");
        assertEquals("move_to", window.docsSearchQuery);
    }

    @Test
    void pythonDocumentationBlocksUseTheSharedRobosTokenizer() {
        assertTrue(DocumentationBrowser.isPythonCodeLanguage("python"));
        assertTrue(DocumentationBrowser.isPythonCodeLanguage("py"));
        assertTrue(DocumentationBrowser.isPythonCodeLanguage(" PYTHON3 "));
        assertFalse(DocumentationBrowser.isPythonCodeLanguage("json"));
        assertEquals(RobOSTheme.CYAN, DocumentationBrowser.pythonTokenColor(
                dev.silverwall.programmablerobot.python.RobOSCodeEditor.TokenKind.ROBOT_API));
        assertNotEquals(DocumentationBrowser.pythonTokenColor(
                        dev.silverwall.programmablerobot.python.RobOSCodeEditor.TokenKind.KEYWORD),
                DocumentationBrowser.pythonTokenColor(
                        dev.silverwall.programmablerobot.python.RobOSCodeEditor.TokenKind.STRING));
        var tokens = dev.silverwall.programmablerobot.python.RobOSCodeEditor.tokenize(
                "def main():\n    move('forward')  # go ahead");
        assertTrue(tokens.stream().anyMatch(token -> token.kind()
                == dev.silverwall.programmablerobot.python.RobOSCodeEditor.TokenKind.KEYWORD));
        assertTrue(tokens.stream().anyMatch(token -> token.kind()
                == dev.silverwall.programmablerobot.python.RobOSCodeEditor.TokenKind.ROBOT_API));
        assertTrue(tokens.stream().anyMatch(token -> token.kind()
                == dev.silverwall.programmablerobot.python.RobOSCodeEditor.TokenKind.STRING));
        assertTrue(tokens.stream().anyMatch(token -> token.kind()
                == dev.silverwall.programmablerobot.python.RobOSCodeEditor.TokenKind.COMMENT));
    }

    @Test
    void narrowWindowsDoNotCreateAnOffWindowTocColumn() {
        RobOSWindow narrow = new RobOSWindow("docs", RobOSWindow.Type.DOCUMENTATION,
                "Documentation", 12, 20, 640, 400, 1, "desktop");
        DocumentationBrowserLayout.Layout layout = DocumentationBrowserLayout.calculate(narrow);
        assertTrue(layout.toc().isEmpty());
        assertTrue(layout.windowClip().contains(layout.content()));
    }
}

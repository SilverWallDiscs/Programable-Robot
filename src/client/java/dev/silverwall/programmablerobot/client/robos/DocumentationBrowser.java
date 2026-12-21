package dev.silverwall.programmablerobot.client.robos;

import dev.silverwall.programmablerobot.robos.docs.RobOSDocumentation;
import dev.silverwall.programmablerobot.python.RobOSCodeEditor;
import dev.silverwall.programmablerobot.robos.docs.RobOSDocumentation.Page;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import com.mojang.blaze3d.platform.InputConstants;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Browser-like offline documentation app rendered entirely inside the RobOS desktop. */
final class DocumentationBrowser {
    record HitTarget(int x, int y, int width, int height, String action, String value) { }
    private record Block(String kind, String text, String extra, int level, List<String> rows) { }
    private record Segment(String text, String link) { }

    private static final Pattern LINK = Pattern.compile("\\[([^\\]]+)]\\(([a-z0-9-]+)(?:#[^)]+)?\\)");
    private static final int ROW = 17;
    private static final int SIDEBAR_WIDTH = 146;
    private static final int TOC_WIDTH = 120;

    private DocumentationBrowser() { }

    static void open(RobOSWindow window) {
        if (RobOSDocumentation.find(window.docsPageId) == null) window.docsPageId = "overview";
        if (window.docsHistory.isEmpty()) {
            window.docsHistory.add(window.docsPageId);
            window.docsHistoryCursor = 0;
        }
        window.docsSearchFocused = false;
        window.docsSearchQuery = "";
    }

    static void draw(GuiGraphicsExtractor graphics, Font font, RobOSWindow window) {
        Page page = currentPage(window);
        DocumentationBrowserLayout.Layout layout = DocumentationBrowserLayout.calculate(window);
        int x = layout.browser().left();
        int y = layout.browser().top();
        int w = layout.browser().width();
        int headerH = DocumentationBrowserLayout.HEADER_HEIGHT;
        DocumentationBrowserLayout.Rect search = layout.search();

        window.docsHitTargets.clear();
        window.docsHeadingOffsets.clear();
        window.docsPageContentHeight = 0;

        // Do not rely on GuiGraphicsExtractor's scissor stack here: this screen uses
        // a transformed desktop coordinate space. Each pane culls its own rows/blocks.
        graphics.fill(x, y, x + w, y + layout.browser().height(), 0xFF0E1114);
        graphics.fill(x, y, x + w, y + headerH, 0xFF202631);
        graphics.fill(x, y + headerH - 1, x + w, y + headerH, RobOSTheme.BORDER);

        graphics.text(font, "●", x + 9, y + 9, RobOSTheme.CYAN, false);
        graphics.text(font, "RobOS Docs", x + 21, y + 8, RobOSTheme.TEXT, false);

        int backX = x + 102;
        navButton(graphics, font, window, backX, y + 6, "‹", "back", "", canGoBack(window));
        navButton(graphics, font, window, backX + 23, y + 6, "›", "forward", "", canGoForward(window));
        int addressX = backX + 51;
        int addressW = Math.max(70, search.left() - addressX - 10);
        graphics.fill(addressX, y + 5, addressX + addressW, y + 28, 0xFF111820);
        graphics.text(font, "robos://docs/" + page.id(), addressX + 7, y + 12,
                RobOSTheme.MUTED, false);

        graphics.fill(search.left(), search.top(), search.right(), search.bottom(),
                window.docsSearchFocused ? 0xFF263847 : 0xFF111820);
        graphics.text(font, "⌕", search.left() + 7, search.top() + 7, RobOSTheme.CYAN, false);
        String query = window.docsSearchQuery.isBlank()
                ? "Search documentation…" : window.docsSearchQuery;
        int queryWidth = Math.max(24, search.width() - (window.docsSearchQuery.isBlank() ? 48 : 62));
        String shownQuery = shorten(font, query, queryWidth);
        graphics.text(font, shownQuery + (window.docsSearchFocused ? "▏" : ""),
                search.left() + 24, search.top() + 7,
                window.docsSearchQuery.isBlank() ? RobOSTheme.MUTED : RobOSTheme.TEXT, false);
        graphics.text(font, "Ctrl K", search.right() - 38, search.top() + 7, RobOSTheme.MUTED, false);
        if (!window.docsSearchQuery.isBlank()) {
            graphics.fill(search.right() - 18, search.top() + 4,
                    search.right() - 4, search.bottom() - 4, 0xFF34434C);
            graphics.text(font, "×", search.right() - 14, search.top() + 6, RobOSTheme.TEXT, false);
            addHitTarget(window, search, search.right() - 20, search.top() + 2,
                    18, search.height() - 4, "search-clear", "");
        }

        addHitTarget(window, layout.header(), backX, y + 4, 21, 25, "back", "");
        addHitTarget(window, layout.header(), backX + 23, y + 4, 21, 25, "forward", "");
        int focusWidth = window.docsSearchQuery.isBlank() ? search.width() : search.width() - 22;
        addHitTarget(window, layout.header(), search.left(), search.top(), focusWidth,
                search.height(), "search-focus", "");

        drawSidebar(graphics, font, window, layout);
        drawContent(graphics, font, window, page, layout);
        if (!layout.toc().isEmpty()) drawToc(graphics, font, window, page, layout);

        if (window.docsSearchFocused) {
            drawSearchResults(graphics, font, window, layout);
        }
    }

    private static Page currentPage(RobOSWindow window) {
        Page page = RobOSDocumentation.find(window.docsPageId);
        if (page == null) {
            page = RobOSDocumentation.find("overview");
            window.docsPageId = page.id();
        }
        return page;
    }

    private static void navButton(GuiGraphicsExtractor graphics, Font font, RobOSWindow window,
                                  int x, int y, String label, String action, String value, boolean enabled) {
        int background = enabled ? 0xFF2B3946 : 0xFF1B222A;
        graphics.fill(x, y, x + 20, y + 22, background);
        graphics.text(font, label, x + 7, y + 7, enabled ? RobOSTheme.TEXT : RobOSTheme.MUTED, false);
    }

    private static void drawSidebar(GuiGraphicsExtractor graphics, Font font, RobOSWindow window,
                                    DocumentationBrowserLayout.Layout layout) {
        DocumentationBrowserLayout.Rect panel = layout.sidebar();
        DocumentationBrowserLayout.Rect clip = layout.sidebarViewport();
        int x = panel.left();
        int y = panel.top();
        int width = panel.width();
        int height = panel.height();

        graphics.text(font, "GUIDES", x + 10, y + 10, RobOSTheme.MUTED, false);
        List<NavigationRow> rows = navigationRows();
        window.docsSidebarMaxScroll = DocumentationBrowserLayout.maxScroll(rows.size() * ROW,
                clip.height());
        window.docsSidebarScroll = clamp(window.docsSidebarScroll, 0, window.docsSidebarMaxScroll);
        int startY = y + 28 - window.docsSidebarScroll;

        for (int index = 0; index < rows.size(); index++) {
            NavigationRow row = rows.get(index);
            int rowY = startY + index * ROW;
            if (rowY + 16 <= clip.top() || rowY >= clip.bottom()) continue;
            if (row.page() == null) {
                graphics.text(font, shorten(font, row.label().toUpperCase(Locale.ROOT), width - 20),
                        x + 10, rowY + 4, RobOSTheme.MUTED, false);
            } else {
                boolean selected = row.page().id().equals(window.docsPageId);
                if (selected) {
                    graphics.fill(x + 5, rowY, x + width - 6, rowY + 16, 0xFF24423F);
                    graphics.fill(x + 5, rowY, x + 7, rowY + 16, RobOSTheme.CYAN);
                }
                graphics.text(font, shorten(font, row.label(), width - 23), x + 13, rowY + 4,
                        selected ? RobOSTheme.CYAN : RobOSTheme.TEXT, false);
                addHitTarget(window, clip, x + 4, rowY, width - 8, 16,
                        "page", row.page().id());
            }
        }
    }

    private record NavigationRow(String label, Page page) { }

    private static List<NavigationRow> navigationRows() {
        List<NavigationRow> rows = new ArrayList<>();
        Map<String, List<Page>> categories = new LinkedHashMap<>();
        for (Page page : RobOSDocumentation.all()) categories.computeIfAbsent(page.category(), ignored -> new ArrayList<>()).add(page);
        for (Map.Entry<String, List<Page>> entry : categories.entrySet()) {
            rows.add(new NavigationRow(entry.getKey(), null));
            for (Page page : entry.getValue()) rows.add(new NavigationRow(page.title(), page));
        }
        return rows;
    }

    private static void drawContent(GuiGraphicsExtractor graphics, Font font, RobOSWindow window,
                                    Page page, DocumentationBrowserLayout.Layout layout) {
        DocumentationBrowserLayout.Rect panel = layout.content();
        DocumentationBrowserLayout.Rect clip = layout.contentViewport();
        int x = panel.left();
        int y = panel.top();
        int width = panel.width();
        int pad = 18;
        int innerX = x + pad;
        int innerW = Math.max(1, width - pad * 2);
        List<Block> blocks = parseBlocks(page.content());

        window.docsPageContentHeight = measurePageHeight(font, page, blocks, innerW);
        int maxScroll = DocumentationBrowserLayout.maxScroll(window.docsPageContentHeight, clip.height());
        window.docsContentScroll = clamp(window.docsContentScroll, 0, maxScroll);
        int scroll = window.docsContentScroll;

        int categoryY = y + 14 - scroll;
        if (fullyVisible(clip, categoryY, 10)) {
            graphics.text(font, page.category().toUpperCase(Locale.ROOT), innerX,
                    categoryY, RobOSTheme.CYAN, false);
        }

        int cursorY = y + 34 - scroll;
        if (fullyVisible(clip, cursorY, 11)) {
            graphics.text(font, shorten(font, page.title(), innerW), innerX, cursorY,
                    RobOSTheme.TEXT, false);
        }
        cursorY += 23;

        int summaryHeight = wrap(font, page.summary(), innerW).size() * 11;
        if (fullyVisible(clip, cursorY, summaryHeight)) {
            drawWrappedText(graphics, font, page.summary(), innerX, cursorY,
                    innerW, RobOSTheme.MUTED, 11, null, window);
        }
        cursorY += summaryHeight + 10;

        for (Block block : blocks) {
            int blockStart = cursorY;
            if (block.kind().equals("heading")) {
                String headingText = cleanInline(block.text());
                window.docsHeadingOffsets.put(headingText,
                        Math.max(0, blockStart - y + scroll));
            }

            int blockHeight = measureBlockHeight(font, block, innerW);
            if (!fullyVisible(clip, blockStart, blockHeight)) {
                cursorY += blockHeight;
                continue;
            }

            if (block.kind().equals("heading")) {
                String headingText = cleanInline(block.text());
                int size = block.level() == 2 ? 16 : 13;
                graphics.text(font, shorten(font, headingText, innerW), innerX, cursorY,
                        block.level() == 2 ? RobOSTheme.TEXT : RobOSTheme.CYAN, false);
                cursorY += size + 8;
            } else if (block.kind().equals("code")) {
                int lineCount = block.text().split("\\R", -1).length;
                int codeHeight = Math.max(46, lineCount * 10 + 29);
                graphics.fill(innerX, cursorY, innerX + innerW, cursorY + codeHeight, 0xFF09110F);
                graphics.fill(innerX, cursorY, innerX + innerW, cursorY + 19, 0xFF202A28);
                String language = block.extra().isBlank() ? "code" : block.extra();
                graphics.text(font, language, innerX + 8, cursorY + 6, RobOSTheme.MUTED, false);
                int copyX = innerX + innerW - 43;
                graphics.fill(copyX, cursorY + 2, copyX + 37, cursorY + 17, 0xFF30423D);
                graphics.text(font, "COPY", copyX + 7, cursorY + 6, RobOSTheme.CYAN, false);
                addHitTarget(window, clip, copyX, cursorY + 1, 39, 18, "copy", block.text());
                int codeY = cursorY + 25;
                drawCodeLines(graphics, font, block.text(), language,
                        innerX + 8, codeY, innerW - 16);
                cursorY += codeHeight + 11;
            } else if (block.kind().equals("table")) {
                cursorY = drawTable(graphics, font, block.rows(), innerX, cursorY, innerW);
                cursorY += 10;
            } else if (block.kind().equals("callout")) {
                int lineCount = Math.max(1, wrap(font, block.extra(), innerW - 24).size());
                int calloutH = 30 + lineCount * 11;
                int accent = calloutColor(block.text());
                graphics.fill(innerX, cursorY, innerX + innerW, cursorY + calloutH, 0xFF17242A);
                graphics.fill(innerX, cursorY, innerX + 3, cursorY + calloutH, accent);
                graphics.text(font, block.text().toUpperCase(Locale.ROOT), innerX + 11,
                        cursorY + 7, accent, false);
                drawWrappedText(graphics, font, block.extra(), innerX + 11, cursorY + 20,
                        innerW - 24, RobOSTheme.TEXT, 11, null, window);
                cursorY += calloutH + 10;
            } else if (block.kind().equals("list")) {
                String text = cleanInline(block.text());
                cursorY += drawWrappedText(graphics, font, "• " + text, innerX + 2, cursorY,
                        innerW - 4, RobOSTheme.TEXT, 10, null, window) + 3;
            } else if (block.kind().equals("rule")) {
                graphics.fill(innerX, cursorY + 2, innerX + innerW, cursorY + 3, RobOSTheme.BORDER);
                cursorY += 14;
            } else {
                cursorY += drawWrappedMarkdown(graphics, font, block.text(), innerX, cursorY,
                        innerW, window, clip) + 7;
            }
        }
        drawContentScrollbar(graphics, window, clip);
    }

    private static boolean fullyVisible(DocumentationBrowserLayout.Rect viewport, int top, int height) {
        return height >= 0 && top >= viewport.top() && top + height <= viewport.bottom();
    }

    private static void drawContentScrollbar(GuiGraphicsExtractor graphics, RobOSWindow window,
                                             DocumentationBrowserLayout.Rect viewport) {
        int maxScroll = DocumentationBrowserLayout.maxScroll(
                window.docsPageContentHeight, viewport.height());
        if (maxScroll <= 0 || viewport.height() <= 0) return;
        int trackLeft = viewport.right() - 4;
        int trackTop = viewport.top() + 5;
        int trackBottom = viewport.bottom() - 5;
        int trackHeight = Math.max(1, trackBottom - trackTop);
        int thumbHeight = Math.max(18, (int) Math.round(
                (double) trackHeight * viewport.height() / window.docsPageContentHeight));
        thumbHeight = Math.min(trackHeight, thumbHeight);
        int travel = Math.max(0, trackHeight - thumbHeight);
        int thumbTop = trackTop + (int) Math.round(
                (double) travel * window.docsContentScroll / maxScroll);
        graphics.fill(trackLeft, trackTop, trackLeft + 2, trackBottom, 0xFF27333A);
        graphics.fill(trackLeft, thumbTop, trackLeft + 2, thumbTop + thumbHeight, RobOSTheme.CYAN_DIM);
    }

    private static void drawCodeLines(GuiGraphicsExtractor graphics, Font font, String source,
                                      String language, int x, int y, int maxWidth) {
        String[] lines = source.split("\\R", -1);
        if (!isPythonCodeLanguage(language)) {
            for (String line : lines) {
                graphics.text(font, shorten(font, line, maxWidth), x, y, 0xFFBFDCCF, false);
                y += 10;
            }
            return;
        }

        List<RobOSCodeEditor.Token> tokens = RobOSCodeEditor.tokenize(source);
        int offset = 0;
        for (String line : lines) {
            int lineEnd = Math.min(source.length(), offset + line.length());
            drawPythonCodeLine(graphics, font, source, tokens, offset, lineEnd, x, y);
            offset = lineEnd;
            if (offset < source.length() && source.charAt(offset) == '\r') offset++;
            if (offset < source.length() && source.charAt(offset) == '\n') offset++;
            y += 10;
        }
    }

    static boolean isPythonCodeLanguage(String language) {
        if (language == null) return false;
        String normalized = language.strip().toLowerCase(Locale.ROOT);
        return normalized.equals("py") || normalized.equals("python") || normalized.equals("python3");
    }

    private static void drawPythonCodeLine(GuiGraphicsExtractor graphics, Font font, String source,
                                           List<RobOSCodeEditor.Token> tokens,
                                           int start, int end, int x, int y) {
        int cursor = start;
        for (RobOSCodeEditor.Token token : tokens) {
            if (token.end() <= start) continue;
            if (token.start() >= end) break;
            int partStart = Math.max(start, token.start());
            int partEnd = Math.min(end, token.end());
            if (partStart > cursor) {
                String plain = source.substring(cursor, partStart);
                graphics.text(font, plain, x, y, RobOSTheme.TEXT, false);
                x += font.width(plain);
            }
            if (partEnd > Math.max(cursor, partStart)) {
                int visibleStart = Math.max(cursor, partStart);
                String part = source.substring(visibleStart, partEnd);
                graphics.text(font, part, x, y, pythonTokenColor(token.kind()), false);
                x += font.width(part);
                cursor = partEnd;
            }
        }
        if (cursor < end) {
            graphics.text(font, source.substring(cursor, end), x, y, RobOSTheme.TEXT, false);
        }
    }

    static int pythonTokenColor(RobOSCodeEditor.TokenKind kind) {
        return switch (kind) {
            case KEYWORD -> 0xFFC792EA;
            case STRING -> RobOSTheme.AMBER;
            case COMMENT -> 0xFF71909D;
            case NUMBER -> 0xFFF78C6C;
            case OPERATOR -> 0xFF89DDFF;
            case BUILTIN -> 0xFF82AAFF;
            case ROBOT_API -> RobOSTheme.CYAN;
            case IDENTIFIER -> RobOSTheme.TEXT;
        };
    }

    private static int measurePageHeight(Font font, Page page, List<Block> blocks, int width) {
        int height = 67 + wrap(font, page.summary(), width).size() * 11 + 12;
        for (Block block : blocks) height += measureBlockHeight(font, block, width);
        return height;
    }

    private static int measureBlockHeight(Font font, Block block, int width) {
        return switch (block.kind()) {
            case "heading" -> block.level() == 2 ? 24 : 21;
            case "code" -> Math.max(46, block.text().split("\\R", -1).length * 10 + 29) + 11;
            case "table" -> block.rows().size() * 22 + 10;
            case "callout" -> 40 + Math.max(1, wrap(font, block.extra(), width - 24).size()) * 11;
            case "list" -> Math.max(1, wrap(font, "• " + cleanInline(block.text()), width - 4).size()) * 10 + 3;
            case "rule" -> 14;
            default -> wrapMarkdown(font, block.text(), width).size() * 11 + 7;
        };
    }

    private static int drawTable(GuiGraphicsExtractor graphics, Font font, List<String> rows,
                                 int x, int y, int width) {
        if (rows.isEmpty()) return y;
        List<List<String>> cells = rows.stream().map(DocumentationBrowser::tableCells).toList();
        int columns = cells.stream().mapToInt(List::size).max().orElse(1);
        int columnWidth = Math.max(36, width / Math.max(1, columns));
        int rowHeight = 22;
        for (int r = 0; r < cells.size(); r++) {
            List<String> row = cells.get(r);
            int rowY = y + r * rowHeight;
            graphics.fill(x, rowY, x + width, rowY + rowHeight,
                    r == 0 ? 0xFF202B32 : (r % 2 == 0 ? 0xFF151D22 : 0xFF11171C));
            for (int c = 0; c < Math.min(columns, row.size()); c++) {
                String cell = cleanInline(row.get(c));
                graphics.text(font, shorten(font, cell, columnWidth - 10),
                        x + c * columnWidth + 5, rowY + 7,
                        r == 0 ? RobOSTheme.CYAN : RobOSTheme.TEXT, false);
            }
            graphics.fill(x, rowY + rowHeight - 1, x + width, rowY + rowHeight,
                    RobOSTheme.BORDER);
        }
        return y + cells.size() * rowHeight;
    }

    private static List<String> tableCells(String line) {
        String value = line.strip();
        if (value.startsWith("|")) value = value.substring(1);
        if (value.endsWith("|")) value = value.substring(0, value.length() - 1);
        List<String> cells = List.of(value.split("\\|", -1));
        if (cells.stream().allMatch(cell -> cell.strip().matches(":?-{2,}:?"))) return List.of();
        return cells.stream().map(String::strip).toList();
    }

    private static int drawWrappedMarkdown(GuiGraphicsExtractor graphics, Font font, String markdown,
                                           int x, int y, int width, RobOSWindow window,
                                           DocumentationBrowserLayout.Rect clip) {
        List<List<Segment>> lines = wrapMarkdown(font, markdown, width);
        for (int row = 0; row < lines.size(); row++) {
            int cursorX = x;
            int cursorY = y + row * 11;
            for (Segment segment : lines.get(row)) {
                int tokenWidth = font.width(segment.text());
                graphics.text(font, segment.text(), cursorX, cursorY,
                        segment.link() == null ? RobOSTheme.TEXT : RobOSTheme.CYAN, false);
                if (segment.link() != null) {
                    addHitTarget(window, clip, cursorX, cursorY - 2,
                            Math.max(4, tokenWidth), 14, "page", segment.link());
                }
                cursorX += tokenWidth;
            }
        }
        return lines.size() * 11;
    }

    private static List<List<Segment>> wrapMarkdown(Font font, String markdown, int width) {
        List<List<Segment>> lines = new ArrayList<>();
        List<Segment> current = new ArrayList<>();
        int lineWidth = 0;
        for (Segment segment : parseSegments(markdown)) {
            for (String word : segment.text().split("\\s+")) {
                if (word.isEmpty()) continue;
                String token = word + " ";
                int tokenWidth = font.width(token);
                if (lineWidth > 0 && lineWidth + tokenWidth > width) {
                    lines.add(List.copyOf(current));
                    current.clear();
                    lineWidth = 0;
                }
                current.add(new Segment(token, segment.link()));
                lineWidth += tokenWidth;
            }
        }
        if (!current.isEmpty()) lines.add(List.copyOf(current));
        if (lines.isEmpty()) lines.add(List.of(new Segment("", null)));
        return List.copyOf(lines);
    }

    private static void addHitTarget(RobOSWindow window, DocumentationBrowserLayout.Rect clip,
                                     int x, int y, int width, int height,
                                     String action, String value) {
        DocumentationBrowserLayout.Rect clipped = DocumentationBrowserLayout.clip(
                new DocumentationBrowserLayout.Rect(x, y, x + width, y + height), clip);
        if (!clipped.isEmpty()) {
            window.docsHitTargets.add(new HitTarget(clipped.left(), clipped.top(),
                    clipped.width(), clipped.height(), action, value));
        }
    }

    private static int drawWrappedText(GuiGraphicsExtractor graphics, Font font, String value,
                                       int x, int y, int width, int color, int lineHeight,
                                       String link, RobOSWindow window) {
        List<String> lines = wrap(font, value, width);
        for (int i = 0; i < lines.size(); i++) {
            graphics.text(font, lines.get(i), x, y + i * lineHeight, color, false);
            if (link != null) {
                window.docsHitTargets.add(new HitTarget(x, y + i * lineHeight - 2,
                        Math.min(width, font.width(lines.get(i))), lineHeight + 3, "page", link));
            }
        }
        return lines.size() * lineHeight;
    }

    private static List<Segment> parseSegments(String markdown) {
        List<Segment> result = new ArrayList<>();
        Matcher matcher = LINK.matcher(markdown);
        int cursor = 0;
        while (matcher.find()) {
            if (matcher.start() > cursor) {
                result.add(new Segment(cleanInline(markdown.substring(cursor, matcher.start())), null));
            }
            result.add(new Segment(matcher.group(1), matcher.group(2)));
            cursor = matcher.end();
        }
        if (cursor < markdown.length()) result.add(new Segment(cleanInline(markdown.substring(cursor)), null));
        return result;
    }

    private static List<String> wrap(Font font, String raw, int width) {
        String cleaned = cleanInline(raw);
        if (cleaned.isBlank()) return List.of("");
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : cleaned.split("\\s+")) {
            String candidate = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && font.width(candidate) > width) {
                lines.add(line.toString());
                line.setLength(0);
                line.append(word);
            } else {
                if (!line.isEmpty()) line.append(' ');
                line.append(word);
            }
        }
        if (!line.isEmpty()) lines.add(line.toString());
        return lines;
    }

    private static String cleanInline(String value) {
        return value.replace("**", "").replace("__", "").replace("~~", "")
                .replace("`", "").replace("*", "").strip();
    }

    private static List<Block> parseBlocks(String markdown) {
        String[] lines = markdown.split("\\R", -1);
        List<Block> blocks = new ArrayList<>();
        for (int i = 0; i < lines.length;) {
            String line = lines[i].stripTrailing();
            if (line.isBlank()) { i++; continue; }
            if (line.startsWith("```")) {
                String language = line.substring(3).strip();
                StringBuilder code = new StringBuilder();
                i++;
                while (i < lines.length && !lines[i].strip().startsWith("```")) {
                    if (!code.isEmpty()) code.append('\n');
                    code.append(lines[i++]);
                }
                if (i < lines.length) i++;
                blocks.add(new Block("code", code.toString(), language, 0, List.of()));
                continue;
            }
            if (line.matches("#{1,6}\\s+.*")) {
                int level = 0;
                while (level < line.length() && line.charAt(level) == '#') level++;
                blocks.add(new Block("heading", line.substring(level).strip(), "", level, List.of()));
                i++;
                continue;
            }
            if (line.equals("---") || line.equals("***")) {
                blocks.add(new Block("rule", "", "", 0, List.of()));
                i++;
                continue;
            }
            if (line.startsWith("> [!")) {
                String kind = line.substring(4, Math.max(4, line.indexOf(']'))).replace("]", "");
                String text = line.contains("]") ? line.substring(line.indexOf(']') + 1).strip() : "";
                i++;
                StringBuilder description = new StringBuilder(text);
                while (i < lines.length && lines[i].strip().startsWith(">")) {
                    if (!description.isEmpty()) description.append(' ');
                    description.append(lines[i++].strip().replaceFirst("^>\\s?", ""));
                }
                blocks.add(new Block("callout", kind, description.toString(), 0, List.of()));
                continue;
            }
            if (line.startsWith("|")) {
                List<String> rows = new ArrayList<>();
                while (i < lines.length && lines[i].strip().startsWith("|")) rows.add(lines[i++].strip());
                rows.removeIf(row -> tableCells(row).isEmpty());
                blocks.add(new Block("table", "", "", 0, rows));
                continue;
            }
            if (line.startsWith("- ") || line.startsWith("* ")) {
                blocks.add(new Block("list", line.substring(2).strip(), "", 0, List.of()));
                i++;
                continue;
            }
            StringBuilder paragraph = new StringBuilder(line);
            i++;
            while (i < lines.length) {
                String next = lines[i].stripTrailing();
                if (next.isBlank() || next.startsWith("```") || next.startsWith("#")
                        || next.startsWith("|") || next.startsWith("- ") || next.startsWith("* ")
                        || next.startsWith("> [!") || next.equals("---")) break;
                paragraph.append(' ').append(next.strip());
                i++;
            }
            blocks.add(new Block("paragraph", paragraph.toString(), "", 0, List.of()));
        }
        return blocks;
    }

    private static void drawToc(GuiGraphicsExtractor graphics, Font font, RobOSWindow window,
                                Page page, DocumentationBrowserLayout.Layout layout) {
        DocumentationBrowserLayout.Rect panel = layout.toc();
        DocumentationBrowserLayout.Rect clip = layout.tocViewport();
        graphics.fill(panel.left(), panel.top(), panel.left() + 1, panel.bottom(), RobOSTheme.BORDER);
        graphics.text(font, "ON THIS PAGE", panel.left() + 9, panel.top() + 10,
                RobOSTheme.MUTED, false);
        List<String> headings = parseBlocks(page.content()).stream()
                .filter(block -> block.kind().equals("heading") && block.level() >= 2)
                .map(block -> cleanInline(block.text())).toList();
        int visibleRows = Math.max(1, (clip.height() - 4) / 19);
        int maxScroll = Math.max(0, headings.size() - visibleRows);
        window.docsTocScroll = clamp(window.docsTocScroll, 0, maxScroll);

        for (int i = window.docsTocScroll; i < headings.size(); i++) {
            String heading = headings.get(i);
            int rowY = panel.top() + 34 + (i - window.docsTocScroll) * 19;
            if (rowY + 14 <= clip.top() || rowY >= clip.bottom()) continue;
            graphics.fill(panel.left() + 7, rowY - 1, panel.left() + 9, rowY + 13, 0xFF394C51);
            graphics.text(font, shorten(font, heading, panel.width() - 23),
                    panel.left() + 14, rowY + 2, RobOSTheme.TEXT, false);
            addHitTarget(window, clip, panel.left() + 7, rowY - 2,
                    panel.width() - 12, 17, "toc", heading);
        }
    }

    private static void drawSearchResults(GuiGraphicsExtractor graphics, Font font, RobOSWindow window,
                                          DocumentationBrowserLayout.Layout layout) {
        List<Page> results = RobOSDocumentation.search(window.docsSearchQuery);
        DocumentationBrowserLayout.Rect search = layout.search();
        DocumentationBrowserLayout.Rect clip = layout.searchResultsClip();
        int x = search.left();
        int y = layout.header().bottom() - 1;
        int width = search.width();

        int rows = Math.min(8, results.size());
        int boxHeight = Math.max(38, rows * 31 + 8);
        DocumentationBrowserLayout.Rect popup = DocumentationBrowserLayout.clip(
                new DocumentationBrowserLayout.Rect(x, y + 2, x + width, y + boxHeight), clip);
        if (window.docsSearchQuery.isBlank()) {
            graphics.fill(popup.left(), popup.top(), popup.right(), popup.bottom(), 0xFF1E2A33);
            graphics.text(font, "Type to search the offline handbook",
                    popup.left() + 10, popup.top() + 13, RobOSTheme.MUTED, false);
            return;
        }

        graphics.fill(popup.left(), popup.top(), popup.right(), popup.bottom(), 0xFF1E2A33);
        graphics.fill(popup.left(), popup.top(), popup.right(), popup.top() + 1, RobOSTheme.CYAN);
        if (results.isEmpty()) {
            graphics.text(font, "No matching pages", popup.left() + 10, popup.top() + 14,
                    RobOSTheme.MUTED, false);
            return;
        }

        window.docsSearchSelection = clamp(window.docsSearchSelection, 0, results.size() - 1);
        for (int i = 0; i < rows; i++) {
            Page result = results.get(i);
            int rowY = y + 8 + i * 31;
            if (i == window.docsSearchSelection) {
                graphics.fill(x + 4, rowY - 2, x + width - 4, rowY + 27, 0xFF29413E);
            }
            graphics.text(font, shorten(font, result.title(), width - 20),
                    x + 10, rowY + 1, RobOSTheme.TEXT, false);
            graphics.text(font, shorten(font, result.category() + " · " + result.summary(), width - 20),
                    x + 10, rowY + 14, RobOSTheme.MUTED, false);
            addHitTarget(window, clip, x + 4, rowY - 2, width - 8, 29,
                    "search-result", result.id());
        }
    }

    static boolean focusSearchAt(RobOSWindow window, double mouseX, double mouseY) {
        DocumentationBrowserLayout.Rect search =
                DocumentationBrowserLayout.calculate(window).search();
        if (!search.contains(mouseX, mouseY)) return false;
        if (!window.docsSearchQuery.isBlank() && mouseX >= search.right() - 22) {
            window.docsSearchQuery = "";
        }
        window.docsSearchFocused = true;
        window.docsSearchSelection = 0;
        return true;
    }

    static boolean mouseClicked(RobOSWindow window, double mouseX, double mouseY) {
        if (focusSearchAt(window, mouseX, mouseY)) return true;
        for (int i = window.docsHitTargets.size() - 1; i >= 0; i--) {
            HitTarget target = window.docsHitTargets.get(i);
            if (mouseX < target.x() || mouseY < target.y()
                    || mouseX >= target.x() + target.width()
                    || mouseY >= target.y() + target.height()) continue;
            switch (target.action()) {
                case "back" -> goBack(window);
                case "forward" -> goForward(window);
                case "page", "search-result" -> navigate(window, target.value(), true);
                case "search-focus" -> {
                    window.docsSearchFocused = true;
                    window.docsSearchSelection = 0;
                }
                case "search-clear" -> {
                    window.docsSearchQuery = "";
                    window.docsSearchFocused = true;
                    window.docsSearchSelection = 0;
                }
                case "copy" -> Minecraft.getInstance().keyboardHandler.setClipboard(target.value());
                case "toc" -> {
                    DocumentationBrowserLayout.Layout layout = DocumentationBrowserLayout.calculate(window);
                    int max = DocumentationBrowserLayout.maxScroll(
                            window.docsPageContentHeight, layout.contentViewport().height());
                    int offset = window.docsHeadingOffsets.getOrDefault(target.value(), 0);
                    window.docsContentScroll = clamp(offset - 8, 0, max);
                    window.docsSearchFocused = false;
                }
                default -> { }
            }
            return true;
        }
        window.docsSearchFocused = false;
        return true;
    }

    static boolean mouseScrolled(RobOSWindow window, double mouseX, double mouseY, double deltaY) {
        DocumentationBrowserLayout.Layout layout = DocumentationBrowserLayout.calculate(window);
        if (!layout.browser().contains(mouseX, mouseY)) return false;

        if (layout.sidebar().contains(mouseX, mouseY)) {
            if (layout.sidebarViewport().contains(mouseX, mouseY)) {
                window.docsSidebarScroll = DocumentationBrowserLayout.scrollBy(
                        window.docsSidebarScroll, deltaY, ROW * 3, window.docsSidebarMaxScroll);
            }
            return true;
        }
        if (!layout.toc().isEmpty() && layout.toc().contains(mouseX, mouseY)) {
            if (layout.tocViewport().contains(mouseX, mouseY)) {
                int visibleRows = Math.max(1, (layout.tocViewport().height() - 4) / 19);
                int headingCount = (int) parseBlocks(currentPage(window).content()).stream()
                        .filter(block -> block.kind().equals("heading") && block.level() >= 2).count();
                int max = Math.max(0, headingCount - visibleRows);
                window.docsTocScroll = DocumentationBrowserLayout.scrollBy(
                        window.docsTocScroll, deltaY, 2, max);
            }
            return true;
        }
        // Treat the whole article column, including its padding, as scrollable.
        if (mouseY >= layout.header().bottom()) {
            int max = DocumentationBrowserLayout.maxScroll(
                    window.docsPageContentHeight, layout.contentViewport().height());
            window.docsContentScroll = DocumentationBrowserLayout.scrollBy(
                    window.docsContentScroll, deltaY, 36, max);
        }
        return true;
    }

    static boolean keyPressed(RobOSWindow window, KeyEvent event) {
        if (event.hasControlDown()
                && (event.key() == InputConstants.KEY_K || event.key() == InputConstants.KEY_F)) {
            window.docsSearchFocused = true;
            window.docsSearchSelection = 0;
            return true;
        }

        if (window.docsSearchFocused) {
            if (event.isEscape()) {
                window.docsSearchFocused = false;
                return true;
            }
            if (event.hasControlDown() && event.key() == InputConstants.KEY_A) {
                window.docsSearchQuery = "";
                window.docsSearchSelection = 0;
                return true;
            }
            if (event.hasControlDown() && event.key() == InputConstants.KEY_V) {
                String clipboard = Minecraft.getInstance().keyboardHandler.getClipboard();
                if (clipboard != null && !clipboard.isEmpty()) {
                    String paste = clipboard.replaceAll("[\\p{Cntrl}&&[^\\n\\t]]", " ")
                            .replaceAll("[\\r\\n\\t]+", " ").strip();
                    window.docsSearchQuery = (window.docsSearchQuery + paste);
                    if (window.docsSearchQuery.length() > 80) {
                        window.docsSearchQuery = window.docsSearchQuery.substring(0, 80);
                    }
                    window.docsSearchSelection = 0;
                }
                return true;
            }
            if (event.key() == InputConstants.KEY_BACKSPACE) {
                if (!window.docsSearchQuery.isEmpty()) {
                    int last = window.docsSearchQuery.offsetByCodePoints(
                            window.docsSearchQuery.length(), -1);
                    window.docsSearchQuery = window.docsSearchQuery.substring(0, last);
                }
                window.docsSearchSelection = 0;
                return true;
            }
            if (event.key() == InputConstants.KEY_DELETE) {
                window.docsSearchQuery = "";
                window.docsSearchSelection = 0;
                return true;
            }
            if (event.key() == InputConstants.KEY_UP) {
                window.docsSearchSelection = Math.max(0, window.docsSearchSelection - 1);
                return true;
            }
            if (event.key() == InputConstants.KEY_DOWN) {
                int count = RobOSDocumentation.search(window.docsSearchQuery).size();
                window.docsSearchSelection = Math.min(Math.max(0, count - 1),
                        window.docsSearchSelection + 1);
                return true;
            }
            if (event.key() == InputConstants.KEY_RETURN) {
                List<Page> results = RobOSDocumentation.search(window.docsSearchQuery);
                if (!results.isEmpty()) {
                    int selected = clamp(window.docsSearchSelection, 0, results.size() - 1);
                    navigate(window, results.get(selected).id(), true);
                }
                return true;
            }
        }

        if (event.hasAltDown() && event.key() == InputConstants.KEY_LEFT) {
            goBack(window);
            return true;
        }
        if (event.hasAltDown() && event.key() == InputConstants.KEY_RIGHT) {
            goForward(window);
            return true;
        }
        if (!window.docsSearchFocused) {
            DocumentationBrowserLayout.Layout layout = DocumentationBrowserLayout.calculate(window);
            int max = DocumentationBrowserLayout.maxScroll(
                    window.docsPageContentHeight, layout.contentViewport().height());
            if (event.key() == InputConstants.KEY_HOME) {
                window.docsContentScroll = 0;
                return true;
            }
            if (event.key() == InputConstants.KEY_END) {
                window.docsContentScroll = max;
                return true;
            }
        }
        return false;
    }

    static boolean charTyped(RobOSWindow window, CharacterEvent event) {
        return receiveSearchText(window, event.codepointAsString());
    }

    /**
     * Documentation is a read-only surface, so printable input while its window is active
     * belongs to the search field. This also makes typing work even if a native Screen widget
     * has temporarily stolen focus from the custom-drawn search box.
     */
    static boolean receiveSearchText(RobOSWindow window, String value) {
        if (window == null || value == null || value.isEmpty()
                || value.codePoints().noneMatch(codePoint -> !Character.isISOControl(codePoint))) {
            return false;
        }
        window.docsSearchFocused = true;
        appendSearchText(window, value);
        return true;
    }

    static void appendSearchText(RobOSWindow window, String value) {
        if (!window.docsSearchFocused || value == null || value.isEmpty()) return;
        StringBuilder accepted = new StringBuilder(window.docsSearchQuery);
        for (int offset = 0; offset < value.length();) {
            int codePoint = value.codePointAt(offset);
            offset += Character.charCount(codePoint);
            if (Character.isISOControl(codePoint)) continue;
            if (accepted.codePointCount(0, accepted.length()) >= 80) break;
            accepted.appendCodePoint(codePoint);
        }
        window.docsSearchQuery = accepted.toString();
        window.docsSearchSelection = 0;
    }

    private static void navigate(RobOSWindow window, String id, boolean recordHistory) {
        Page page = RobOSDocumentation.find(id);
        if (page == null) return;
        window.docsPageId = id;
        window.docsContentScroll = 0;
        window.docsTocScroll = 0;
        window.docsSearchFocused = false;
        if (recordHistory) {
            while (window.docsHistory.size() > window.docsHistoryCursor + 1) {
                window.docsHistory.remove(window.docsHistory.size() - 1);
            }
            if (window.docsHistory.isEmpty() || !window.docsHistory.get(window.docsHistory.size() - 1).equals(id)) {
                window.docsHistory.add(id);
                if (window.docsHistory.size() > 32) window.docsHistory.remove(0);
            }
            window.docsHistoryCursor = window.docsHistory.size() - 1;
        }
    }

    private static void goBack(RobOSWindow window) {
        if (!canGoBack(window)) return;
        window.docsHistoryCursor--;
        navigate(window, window.docsHistory.get(window.docsHistoryCursor), false);
    }

    private static void goForward(RobOSWindow window) {
        if (!canGoForward(window)) return;
        window.docsHistoryCursor++;
        navigate(window, window.docsHistory.get(window.docsHistoryCursor), false);
    }

    private static boolean canGoBack(RobOSWindow window) {
        return window.docsHistoryCursor > 0;
    }

    private static boolean canGoForward(RobOSWindow window) {
        return window.docsHistoryCursor >= 0
                && window.docsHistoryCursor + 1 < window.docsHistory.size();
    }

    private static int calloutColor(String kind) {
        return switch (kind.toUpperCase(Locale.ROOT)) {
            case "WARNING", "CAUTION" -> RobOSTheme.AMBER;
            case "DANGER" -> RobOSTheme.RED;
            case "SUCCESS" -> RobOSTheme.GREEN;
            default -> RobOSTheme.CYAN;
        };
    }

    private static String slug(String heading) {
        return heading.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-|-$)", "");
    }

    private static String shorten(Font font, String value, int width) {
        String result = value == null ? "" : value;
        while (result.length() > 1 && font.width(result) > width) {
            result = result.substring(0, result.length() - 2) + "…";
        }
        return result;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}

package dev.silverwall.programmablerobot.client.robos;

import dev.silverwall.programmablerobot.robos.docs.RobOSDocumentation;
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
        int x = window.x + 8;
        int y = window.y + 31;
        int w = Math.max(1, window.width - 16);
        int h = Math.max(1, window.height - 39);
        int headerH = 34;
        int sidebarX = x;
        int sidebarY = y + headerH;
        int sidebarW = Math.min(SIDEBAR_WIDTH, Math.max(112, w / 4));
        int tocW = w >= 720 ? TOC_WIDTH : 0;
        int contentX = sidebarX + sidebarW + 1;
        int contentW = Math.max(1, w - sidebarW - tocW - 2);
        int tocX = contentX + contentW + 1;
        int bodyY = sidebarY;
        int bodyH = Math.max(1, h - headerH);

        window.docsHitTargets.clear();
        window.docsHeadingOffsets.clear();
        window.docsPageContentHeight = 0;
        window.docsSidebarMaxScroll = Math.max(0, navigationRows().size() * ROW - bodyH + 20);

        // Browser header.
        graphics.fill(x, y, x + w, y + headerH, 0xFF202631);
        graphics.fill(x, y + headerH - 1, x + w, y + headerH, RobOSTheme.BORDER);
        graphics.text(font, "●", x + 9, y + 9, RobOSTheme.CYAN, false);
        graphics.text(font, "RobOS Docs", x + 21, y + 8, RobOSTheme.TEXT, false);
        int backX = x + 102;
        navButton(graphics, font, window, backX, y + 6, "‹", "back", "", canGoBack(window));
        navButton(graphics, font, window, backX + 23, y + 6, "›", "forward", "", canGoForward(window));
        int addressX = backX + 51;
        int searchW = Math.min(212, Math.max(144, w / 3));
        int addressW = Math.max(70, w - (addressX - x) - searchW - 18);
        graphics.fill(addressX, y + 5, addressX + addressW, y + 28, 0xFF111820);
        graphics.text(font, "robos://docs/" + page.id(), addressX + 7, y + 12,
                RobOSTheme.MUTED, false);
        int searchX = x + w - searchW - 8;
        graphics.fill(searchX, y + 5, searchX + searchW, y + 28,
                window.docsSearchFocused ? 0xFF263847 : 0xFF111820);
        graphics.text(font, "⌕", searchX + 7, y + 10, RobOSTheme.CYAN, false);
        String query = window.docsSearchQuery.isBlank() ? "Search documentation…"
                : window.docsSearchQuery;
        graphics.text(font, shorten(font, query, searchW - 46), searchX + 24, y + 12,
                window.docsSearchQuery.isBlank() ? RobOSTheme.MUTED : RobOSTheme.TEXT, false);
        graphics.text(font, "Ctrl K", searchX + searchW - 35, y + 12, RobOSTheme.MUTED, false);
        window.docsHitTargets.add(new HitTarget(backX, y + 4, 21, 25, "back", ""));
        window.docsHitTargets.add(new HitTarget(backX + 23, y + 4, 21, 25, "forward", ""));
        window.docsHitTargets.add(new HitTarget(searchX, y + 4, searchW, 25, "search-focus", ""));

        // Main columns.
        graphics.fill(sidebarX, sidebarY, sidebarX + sidebarW, sidebarY + bodyH, 0xFF191E25);
        graphics.fill(contentX, bodyY, contentX + contentW, bodyY + bodyH, 0xFF0E1114);
        if (tocW > 0) graphics.fill(tocX, bodyY, tocX + tocW, bodyY + bodyH, 0xFF191E25);
        drawSidebar(graphics, font, window, sidebarX, sidebarY, sidebarW, bodyH);
        drawContent(graphics, font, window, page, contentX, bodyY, contentW, bodyH);
        if (tocW > 0) drawToc(graphics, font, window, tocX, bodyY, tocW, bodyH);

        if (window.docsSearchFocused) {
            drawSearchResults(graphics, font, window, searchX, y + headerH - 1,
                    Math.max(128, Math.min(searchW, x + w - searchX - 8)), bodyH);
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
                                    int x, int y, int width, int height) {
        graphics.text(font, "GUIDES", x + 10, y + 10, RobOSTheme.MUTED, false);
        List<Page> pages = RobOSDocumentation.all();
        Map<String, List<Page>> categories = new LinkedHashMap<>();
        for (Page page : pages) categories.computeIfAbsent(page.category(), ignored -> new ArrayList<>()).add(page);
        List<NavigationRow> rows = new ArrayList<>();
        for (Map.Entry<String, List<Page>> entry : categories.entrySet()) {
            rows.add(new NavigationRow(entry.getKey(), null));
            for (Page page : entry.getValue()) rows.add(new NavigationRow(page.title(), page));
        }
        window.docsSidebarMaxScroll = Math.max(0, rows.size() * ROW - (height - 34));
        int startY = y + 28 - window.docsSidebarScroll;
        graphics.enableScissor(x + 2, y + 26, x + width - 2, y + height - 2);
        int index = 0;
        for (NavigationRow row : rows) {
            int rowY = startY + index * ROW;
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
                window.docsHitTargets.add(new HitTarget(x + 4, rowY, width - 8, 16,
                        "page", row.page().id()));
            }
            index++;
        }
        graphics.disableScissor();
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
                                    Page page, int x, int y, int width, int height) {
        int pad = 18;
        int innerX = x + pad;
        int innerW = Math.max(1, width - pad * 2);
        List<Block> blocks = parseBlocks(page.content());
        int totalHeight = 0;
        for (Block block : blocks) totalHeight += estimatedHeight(font, block, innerW);
        window.docsPageContentHeight = totalHeight + 28;
        int maxScroll = Math.max(0, window.docsPageContentHeight - height);
        window.docsContentScroll = clamp(window.docsContentScroll, 0, maxScroll);

        graphics.enableScissor(x + 1, y + 1, x + width - 1, y + height - 1);
        graphics.text(font, page.category().toUpperCase(Locale.ROOT), innerX,
                y + 14 - window.docsContentScroll, RobOSTheme.CYAN, false);
        int cursorY = y + 34 - window.docsContentScroll;
        graphics.text(font, shorten(font, page.title(), innerW), innerX, cursorY,
                RobOSTheme.TEXT, false);
        cursorY += 23;
        cursorY = drawWrappedText(graphics, font, page.summary(), innerX, cursorY,
                innerW, RobOSTheme.MUTED, 11, null, window);
        cursorY += 10;

        for (Block block : blocks) {
            int blockStart = cursorY;
            if (block.kind().equals("heading")) {
                String headingText = cleanInline(block.text());
                String slug = slug(headingText);
                window.docsHeadingOffsets.put(headingText, Math.max(0, blockStart - y + window.docsContentScroll));
                int size = block.level() == 2 ? 16 : 13;
                graphics.text(font, shorten(font, headingText, innerW), innerX, cursorY,
                        block.level() == 2 ? RobOSTheme.TEXT : RobOSTheme.CYAN, false);
                cursorY += size + 8;
            } else if (block.kind().equals("code")) {
                int codeHeight = Math.max(46, block.text().split("\\R", -1).length * 10 + 29);
                graphics.fill(innerX, cursorY, innerX + innerW, cursorY + codeHeight, 0xFF09110F);
                graphics.fill(innerX, cursorY, innerX + innerW, cursorY + 19, 0xFF202A28);
                String language = block.extra().isBlank() ? "code" : block.extra();
                graphics.text(font, language, innerX + 8, cursorY + 6, RobOSTheme.MUTED, false);
                int copyX = innerX + innerW - 43;
                graphics.fill(copyX, cursorY + 2, copyX + 37, cursorY + 17, 0xFF30423D);
                graphics.text(font, "COPY", copyX + 7, cursorY + 6, RobOSTheme.CYAN, false);
                window.docsHitTargets.add(new HitTarget(copyX, cursorY + 1, 39, 18, "copy", block.text()));
                int codeY = cursorY + 25;
                String[] codeLines = block.text().split("\\R", -1);
                for (String codeLine : codeLines) {
                    graphics.text(font, shorten(font, codeLine, innerW - 16),
                            innerX + 8, codeY, 0xFFBFDCCF, false);
                    codeY += 10;
                }
                cursorY += codeHeight + 11;
            } else if (block.kind().equals("table")) {
                cursorY = drawTable(graphics, font, block.rows(), innerX, cursorY, innerW);
                cursorY += 10;
            } else if (block.kind().equals("callout")) {
                int lineCount = Math.max(1, wrap(font, block.extra(), innerW - 28).size());
                int calloutH = 30 + lineCount * 11;
                int accent = calloutColor(block.text());
                graphics.fill(innerX, cursorY, innerX + innerW, cursorY + calloutH, 0xFF17242A);
                graphics.fill(innerX, cursorY, innerX + 3, cursorY + calloutH, accent);
                graphics.text(font, block.text().toUpperCase(Locale.ROOT), innerX + 11,
                        cursorY + 7, accent, false);
                drawWrappedText(graphics, font, block.extra(), innerX + 11, cursorY + 20,
                        innerW - 24, RobOSTheme.TEXT, 10, null, window);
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
                        innerW, window) + 7;
            }
        }
        graphics.disableScissor();
    }

    private static int estimatedHeight(Font font, Block block, int width) {
        return switch (block.kind()) {
            case "heading" -> block.level() == 2 ? 24 : 22;
            case "code" -> Math.max(57, block.text().split("\\R", -1).length * 10 + 40);
            case "table" -> Math.max(25, block.rows().size() * 21 + 8);
            case "callout" -> 55 + wrap(font, block.extra(), width - 28).size() * 11;
            case "list" -> Math.max(15, wrap(font, cleanInline(block.text()), width - 22).size() * 10 + 4);
            case "rule" -> 14;
            default -> Math.max(15, wrap(font, cleanInline(block.text()), width).size() * 11 + 7);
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
                                           int x, int y, int width, RobOSWindow window) {
        List<Segment> segments = parseSegments(markdown);
        int cursorX = x;
        int cursorY = y;
        int lineHeight = 11;
        for (Segment segment : segments) {
            for (String word : segment.text().split("\\s+")) {
                if (word.isEmpty()) continue;
                String token = word + " ";
                int tokenWidth = font.width(token);
                if (cursorX > x && cursorX + tokenWidth > x + width) {
                    cursorX = x;
                    cursorY += lineHeight;
                }
                graphics.text(font, token, cursorX, cursorY,
                        segment.link() == null ? RobOSTheme.TEXT : RobOSTheme.CYAN, false);
                if (segment.link() != null) {
                    window.docsHitTargets.add(new HitTarget(cursorX, cursorY - 2,
                            Math.max(4, tokenWidth), lineHeight + 3, "page", segment.link()));
                }
                cursorX += tokenWidth;
            }
        }
        return cursorY - y + lineHeight;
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
                                int x, int y, int width, int height) {
        graphics.fill(x, y, x + 1, y + height, RobOSTheme.BORDER);
        graphics.text(font, "ON THIS PAGE", x + 9, y + 10, RobOSTheme.MUTED, false);
        Page page = currentPage(window);
        List<String> headings = parseBlocks(page.content()).stream()
                .filter(block -> block.kind().equals("heading") && block.level() >= 2)
                .map(block -> cleanInline(block.text())).toList();
        int maxScroll = Math.max(0, headings.size() - Math.max(1, (height - 36) / 19));
        window.docsTocScroll = clamp(window.docsTocScroll, 0, maxScroll);
        graphics.enableScissor(x + 2, y + 30, x + width - 2, y + height - 2);
        for (int i = window.docsTocScroll; i < headings.size(); i++) {
            String heading = headings.get(i);
            int rowY = y + 34 + (i - window.docsTocScroll) * 19;
            graphics.fill(x + 7, rowY - 1, x + 9, rowY + 13, 0xFF394C51);
            graphics.text(font, shorten(font, heading, width - 23), x + 14, rowY + 2,
                    RobOSTheme.TEXT, false);
            window.docsHitTargets.add(new HitTarget(x + 7, rowY - 2, width - 12, 17,
                    "toc", heading));
        }
        graphics.disableScissor();
    }

    private static void drawSearchResults(GuiGraphicsExtractor graphics, Font font, RobOSWindow window,
                                          int x, int y, int width, int height) {
        List<Page> results = RobOSDocumentation.search(window.docsSearchQuery);
        if (window.docsSearchQuery.isBlank()) {
            graphics.fill(x, y + 2, x + width, y + 40, 0xFF1E2A33);
            graphics.text(font, "Type to search the offline handbook", x + 10, y + 15,
                    RobOSTheme.MUTED, false);
            return;
        }
        int rows = Math.min(8, results.size());
        int boxHeight = Math.max(34, rows * 31 + 8);
        graphics.fill(x, y + 2, x + width, y + boxHeight, 0xFF1E2A33);
        graphics.fill(x, y + 2, x + width, y + 3, RobOSTheme.CYAN);
        if (results.isEmpty()) {
            graphics.text(font, "No matching pages", x + 10, y + 16, RobOSTheme.MUTED, false);
            return;
        }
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
            window.docsHitTargets.add(new HitTarget(x + 4, rowY - 2, width - 8, 29,
                    "search-result", result.id()));
        }
    }

    static boolean mouseClicked(RobOSWindow window, double mouseX, double mouseY) {
        for (int i = window.docsHitTargets.size() - 1; i >= 0; i--) {
            HitTarget target = window.docsHitTargets.get(i);
            if (mouseX < target.x() || mouseY < target.y()
                    || mouseX >= target.x() + target.width() || mouseY >= target.y() + target.height()) continue;
            switch (target.action()) {
                case "back" -> goBack(window);
                case "forward" -> goForward(window);
                case "page", "search-result" -> navigate(window, target.value(), true);
                case "search-focus" -> {
                    window.docsSearchFocused = true;
                    window.docsSearchSelection = 0;
                }
                case "copy" -> {
                    Minecraft.getInstance().keyboardHandler.setClipboard(target.value());
                }
                case "toc" -> {
                    int offset = window.docsHeadingOffsets.getOrDefault(target.value(), 0);
                    window.docsContentScroll = Math.max(0, offset - 34);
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
        int x = window.x + 8;
        int y = window.y + 31;
        int h = window.height - 39;
        int w = window.width - 16;
        int sidebarW = Math.min(SIDEBAR_WIDTH, Math.max(112, w / 4));
        int bodyY = y + 34;
        int tocW = w >= 720 ? TOC_WIDTH : 0;
        int contentX = x + sidebarW + 1;
        int contentW = Math.max(1, w - sidebarW - tocW - 2);
        int tocX = contentX + contentW + 1;
        if (mouseY >= bodyY && mouseY <= y + h) {
            if (mouseX <= x + sidebarW) {
                window.docsSidebarScroll = clamp(window.docsSidebarScroll
                        - (int) Math.signum(deltaY) * ROW * 3, 0, window.docsSidebarMaxScroll);
            } else if (tocW > 0 && mouseX >= tocX) {
                window.docsTocScroll = Math.max(0, window.docsTocScroll - (int) Math.signum(deltaY) * 2);
            } else {
                int max = Math.max(0, window.docsPageContentHeight - (h - 34));
                window.docsContentScroll = clamp(window.docsContentScroll
                        - (int) Math.signum(deltaY) * 36, 0, max);
            }
        }
        return true;
    }

    static boolean keyPressed(RobOSWindow window, KeyEvent event) {
        if (event.hasControlDown() && event.key() == InputConstants.KEY_K) {
            window.docsSearchFocused = true;
            window.docsSearchSelection = 0;
            return true;
        }
        if (window.docsSearchFocused) {
            if (event.isEscape()) {
                window.docsSearchFocused = false;
                return true;
            }
            if (event.key() == InputConstants.KEY_BACKSPACE) {
                if (!window.docsSearchQuery.isEmpty()) {
                    window.docsSearchQuery = window.docsSearchQuery.substring(0, window.docsSearchQuery.length() - 1);
                }
                window.docsSearchSelection = 0;
                return true;
            }
            if (event.key() == InputConstants.KEY_UP) {
                window.docsSearchSelection = Math.max(0, window.docsSearchSelection - 1);
                return true;
            }
            if (event.key() == InputConstants.KEY_DOWN) {
                window.docsSearchSelection = Math.min(23, window.docsSearchSelection + 1);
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
        return false;
    }

    static boolean charTyped(RobOSWindow window, CharacterEvent event) {
        if (!window.docsSearchFocused) return false;
        String value = event.codepointAsString();
        if (value.isEmpty() || window.docsSearchQuery.length() >= 80) return true;
        int codePoint = value.codePointAt(0);
        if (!Character.isISOControl(codePoint)) {
            window.docsSearchQuery += value;
            window.docsSearchSelection = 0;
        }
        return true;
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

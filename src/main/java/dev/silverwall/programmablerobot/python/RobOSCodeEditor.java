package dev.silverwall.programmablerobot.python;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Pure Python editor support shared by the RobOS editor and its regression tests.
 * It deliberately does not depend on Minecraft GUI classes.
 */
public final class RobOSCodeEditor {
    public enum TokenKind { KEYWORD, STRING, COMMENT, NUMBER, OPERATOR, BUILTIN, ROBOT_API, IDENTIFIER }
    public enum CompletionKind { KEYWORD, BUILTIN, ROBOT_API }

    public record Token(TokenKind kind, int start, int end) {
        public Token {
            if (kind == null || start < 0 || end < start) throw new IllegalArgumentException("Invalid Python token range");
        }
    }

    public record Completion(String name, String signature, CompletionKind kind) {
        public Completion {
            if (name == null || name.isBlank() || signature == null || kind == null) {
                throw new IllegalArgumentException("Invalid completion entry");
            }
        }
    }

    public record CompletionMatch(String prefix, int replacementStart, int replacementEnd,
                                  List<Completion> suggestions) {
        public CompletionMatch {
            prefix = prefix == null ? "" : prefix;
            suggestions = List.copyOf(suggestions == null ? List.of() : suggestions);
        }
        public boolean isEmpty() { return suggestions.isEmpty(); }
    }

    public record Edit(String text, int cursor, int anchor) {
        public Edit {
            text = text == null ? "" : text;
            cursor = clamp(cursor, 0, text.length());
            anchor = clamp(anchor, 0, text.length());
        }
        public boolean hasSelection() { return cursor != anchor; }
    }

    private record TextEdit(int start, int end, String replacement) {
        int delta() { return replacement.length() - (end - start); }
    }

    private static final Set<String> KEYWORDS = Set.of(
            "False", "None", "True", "and", "as", "assert", "async", "await", "break",
            "class", "continue", "def", "del", "elif", "else", "except", "finally",
            "for", "from", "global", "if", "import", "in", "is", "lambda", "nonlocal",
            "not", "or", "pass", "raise", "return", "try", "while", "with", "yield",
            "match", "case"
    );

    private static final Map<String, String> BUILTINS = Map.ofEntries(
            Map.entry("abs", "abs(x)"), Map.entry("all", "all(iterable)"),
            Map.entry("any", "any(iterable)"), Map.entry("bool", "bool(value=False)"),
            Map.entry("dict", "dict(**kwargs)"), Map.entry("enumerate", "enumerate(iterable, start=0)"),
            Map.entry("float", "float(value=0)"), Map.entry("int", "int(value=0)"),
            Map.entry("len", "len(object)"), Map.entry("list", "list(iterable=())"),
            Map.entry("max", "max(iterable, *, key=None)"), Map.entry("min", "min(iterable, *, key=None)"),
            Map.entry("print", "print(*objects, sep=' ', end='\\n')"),
            Map.entry("range", "range(start, stop, step)"), Map.entry("round", "round(number, ndigits=None)"),
            Map.entry("set", "set(iterable=())"), Map.entry("sorted", "sorted(iterable, *, key=None, reverse=False)"),
            Map.entry("str", "str(object='')"), Map.entry("sum", "sum(iterable, start=0)"),
            Map.entry("tuple", "tuple(iterable=())"), Map.entry("type", "type(object)")
    );

    /** Names injected into the robot program namespace by RobotPythonRuntime.PRELUDE. */
    private static final Map<String, String> ROBOT_API = Map.ofEntries(
            Map.entry("battery", "battery() -> int"),
            Map.entry("break_block", "break_block() -> bool"),
            Map.entry("can_move", "can_move(direction) -> bool"),
            Map.entry("coords", "coords() -> dict"),
            Map.entry("craft", "craft(recipe_id, amount=1) -> int"),
            Map.entry("dance", "dance() -> None"),
            Map.entry("down", "down() -> bool"),
            Map.entry("detect", "detect(direction) -> str"),
            Map.entry("drop", "drop(item_name=None, amount=None) -> int"),
            Map.entry("equip", "equip(item_name) -> bool"),
            Map.entry("fix_position", "fix_position() -> bool"),
            Map.entry("follow_path", "follow_path(points) -> bool"),
            Map.entry("gps_get", "gps_get(name) -> dict"),
            Map.entry("gps_list", "gps_list() -> list"),
            Map.entry("gps_mark", "gps_mark(name) -> bool"),
            Map.entry("harvest", "harvest() -> bool"),
            Map.entry("has", "has(item=None) -> bool"),
            Map.entry("has_item", "has_item(item) -> bool"),
            Map.entry("has_items", "has_items() -> bool"),
            Map.entry("hit", "hit() -> bool"),
            Map.entry("home", "home() -> bool"),
            Map.entry("inspect", "inspect(direction='front') -> dict"),
            Map.entry("inv", "inv(item=None) -> list | int"),
            Map.entry("ischarging", "ischarging() -> bool"),
            Map.entry("jetpack", "jetpack(enabled) -> bool"),
            Map.entry("jump", "jump(direction=None) -> bool"),
            Map.entry("log", "log(message) -> None"),
            Map.entry("look", "look(direction, vertical_angle=None) -> bool"),
            Map.entry("looking", "looking(distance=None) -> str"),
            Map.entry("mine", "mine() -> bool"),
            Map.entry("move", "move(direction=None) -> bool"),
            Map.entry("move_to", "move_to(x, y, z, timeout=30) -> bool"),
            Map.entry("name", "name(new_name=None) -> str"),
            Map.entry("pastebin", "pastebin(code, path='main.py') -> str"),
            Map.entry("place_block", "place_block() -> bool"),
            Map.entry("plant", "plant(item_name) -> bool"),
            Map.entry("read_file", "read_file(path) -> str"),
            Map.entry("recover", "recover(strategy) -> bool"),
            Map.entry("retry_action", "retry_action(action, argument, attempts, timeout) -> bool"),
            Map.entry("route_add", "route_add(name) -> bool"),
            Map.entry("route_begin", "route_begin(name) -> bool"),
            Map.entry("route_clear", "route_clear(name) -> bool"),
            Map.entry("route_follow", "route_follow(name, timeout=None) -> bool"),
            Map.entry("route_list", "route_list() -> list"),
            Map.entry("say", "say(message) -> None"),
            Map.entry("scan_blocks", "scan_blocks(block_id, radius=32) -> list"),
            Map.entry("scan_entities", "scan_entities(radius=5) -> list"),
            Map.entry("sit", "sit() -> None"),
            Map.entry("sleep", "sleep(seconds) -> None"),
            Map.entry("stop_wander", "stop_wander() -> None"),
            Map.entry("surround", "surround() -> dict"),
            Map.entry("transfer", "transfer(item_name, destination, amount=None) -> int"),
            Map.entry("up", "up() -> bool"),
            Map.entry("use", "use(item_name=None) -> str"),
            Map.entry("wander", "wander(seconds=0) -> None"),
            Map.entry("walk_force", "walk_force(direction=None) -> bool"),
            Map.entry("wget", "wget(url, path='main.py') -> str")
    );

    private static final Pattern BLOCK_HEADER = Pattern.compile(
            "^(?:async\\s+)?(?:if|elif|else|for|while|def|class|try|except|finally|with|match|case)\\b.*:$"
    );
    private static final String[] OPERATORS = {
            "**=", "//=", ">>=", "<<=", ":=", "==", "!=", "<=", ">=", "->",
            "+=", "-=", "*=", "/=", "%=", "&=", "|=", "^=", ">>", "<<",
            "**", "//", "+", "-", "*", "/", "%", "@", "&", "|", "^", "~",
            "<", ">", "=", ":", ".", ",", ";", "(", ")", "[", "]", "{", "}"
    };

    private RobOSCodeEditor() {}

    public static Set<String> keywords() { return KEYWORDS; }
    public static Map<String, String> builtins() { return BUILTINS; }
    public static Map<String, String> robotApi() { return ROBOT_API; }

    /** Tokenizes Python source without evaluating it. Offsets are UTF-16 indices. */
    public static List<Token> tokenize(String source) {
        String text = source == null ? "" : source;
        List<Token> tokens = new ArrayList<>();
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c)) { i++; continue; }
            if (c == '#') {
                int end = i;
                while (end < text.length() && text.charAt(end) != '\n' && text.charAt(end) != '\r') end++;
                tokens.add(new Token(TokenKind.COMMENT, i, end));
                i = end;
                continue;
            }
            int stringStart = stringStart(text, i);
            if (stringStart >= 0) {
                int quoteAt = stringStart;
                char quote = text.charAt(quoteAt);
                boolean triple = quoteAt + 2 < text.length()
                        && text.charAt(quoteAt + 1) == quote && text.charAt(quoteAt + 2) == quote;
                int cursor = quoteAt + (triple ? 3 : 1);
                while (cursor < text.length()) {
                    char current = text.charAt(cursor);
                    if (current == '\\') { cursor = Math.min(text.length(), cursor + 2); continue; }
                    if (triple) {
                        if (current == quote && cursor + 2 < text.length()
                                && text.charAt(cursor + 1) == quote && text.charAt(cursor + 2) == quote) {
                            cursor += 3;
                            break;
                        }
                    } else if (current == quote) {
                        cursor++;
                        break;
                    } else if (current == '\n' || current == '\r') break;
                    cursor++;
                }
                tokens.add(new Token(TokenKind.STRING, i, cursor));
                i = cursor;
                continue;
            }
            if (Character.isDigit(c) || (c == '.' && i + 1 < text.length()
                    && Character.isDigit(text.charAt(i + 1)))) {
                int end = scanNumber(text, i);
                tokens.add(new Token(TokenKind.NUMBER, i, end));
                i = end;
                continue;
            }
            if (Character.isUnicodeIdentifierStart(c) || c == '_') {
                int end = i + 1;
                while (end < text.length() &&
                        (Character.isUnicodeIdentifierPart(text.charAt(end)) || text.charAt(end) == '_')) end++;
                String word = text.substring(i, end);
                TokenKind kind = KEYWORDS.contains(word) ? TokenKind.KEYWORD
                        : BUILTINS.containsKey(word) ? TokenKind.BUILTIN
                        : ROBOT_API.containsKey(word) ? TokenKind.ROBOT_API : TokenKind.IDENTIFIER;
                tokens.add(new Token(kind, i, end));
                i = end;
                continue;
            }
            String operator = operatorAt(text, i);
            if (operator != null) {
                tokens.add(new Token(TokenKind.OPERATOR, i, i + operator.length()));
                i += operator.length();
                continue;
            }
            i++;
        }
        return List.copyOf(tokens);
    }

    /** Finds completions for the identifier at the caret; suggestions are stable and prefix-only. */
    public static CompletionMatch completionAt(String source, int requestedCursor) {
        String text = source == null ? "" : source;
        int cursor = clamp(requestedCursor, 0, text.length());
        int start = cursor;
        int end = cursor;
        while (start > 0 && isIdentifierPart(text.charAt(start - 1))) start--;
        while (end < text.length() && isIdentifierPart(text.charAt(end))) end++;
        String prefix = text.substring(start, cursor);
        if (prefix.isEmpty()) return new CompletionMatch("", start, end, List.of());

        Map<String, Completion> entries = new LinkedHashMap<>();
        KEYWORDS.stream().sorted().forEach(name ->
                entries.put(name, new Completion(name, name, CompletionKind.KEYWORD)));
        BUILTINS.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry ->
                entries.put(entry.getKey(), new Completion(entry.getKey(), entry.getValue(), CompletionKind.BUILTIN)));
        ROBOT_API.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry ->
                entries.put(entry.getKey(), new Completion(entry.getKey(), entry.getValue(), CompletionKind.ROBOT_API)));

        String existingIdentifier = text.substring(start, end);
        List<Completion> matches = entries.values().stream()
                .filter(item -> item.name().startsWith(prefix))
                .filter(item -> !item.name().equals(existingIdentifier))
                .sorted(Comparator.comparingInt((Completion item) -> item.name().length())
                        .thenComparing(Completion::name))
                .toList();
        return new CompletionMatch(prefix, start, end, matches);
    }

    /** Applies one completion and places the caret immediately after the inserted identifier. */
    public static Edit applyCompletion(String source, CompletionMatch match, int suggestionIndex) {
        String text = source == null ? "" : source;
        if (match == null || match.isEmpty() || suggestionIndex < 0
                || suggestionIndex >= match.suggestions().size()) return new Edit(text, 0, 0);
        int start = clamp(match.replacementStart(), 0, text.length());
        int end = clamp(match.replacementEnd(), start, text.length());
        String name = match.suggestions().get(suggestionIndex).name();
        String updated = text.substring(0, start) + name + text.substring(end);
        int caret = start + name.length();
        return new Edit(updated, caret, caret);
    }

    /** Indents or dedents every logical line touched by the selection. */
    public static Edit indent(String source, int cursor, int anchor, boolean dedent) {
        String text = source == null ? "" : source;
        int safeCursor = clamp(cursor, 0, text.length());
        int safeAnchor = clamp(anchor, 0, text.length());
        int selectionStart = Math.min(safeCursor, safeAnchor);
        int selectionEnd = Math.max(safeCursor, safeAnchor);
        int firstLine = lineStart(text, selectionStart);
        int lastProbe = selectionEnd;
        if (selectionEnd > selectionStart && selectionEnd == lineStart(text, selectionEnd)) {
            lastProbe = Math.max(selectionStart, selectionEnd - 1);
        }
        int lastLine = lineStart(text, lastProbe);

        List<TextEdit> edits = new ArrayList<>();
        for (int line = firstLine; ; ) {
            if (dedent) {
                if (line < text.length() && text.charAt(line) == '\t') {
                    edits.add(new TextEdit(line, line + 1, ""));
                } else {
                    int spaces = 0;
                    while (spaces < 4 && line + spaces < text.length()
                            && text.charAt(line + spaces) == ' ') spaces++;
                    if (spaces > 0) edits.add(new TextEdit(line, line + spaces, ""));
                }
            } else {
                edits.add(new TextEdit(line, line, "    "));
            }
            if (line == lastLine) break;
            int newline = text.indexOf('\n', line);
            if (newline < 0 || newline + 1 > lastLine) break;
            line = newline + 1;
        }

        if (edits.isEmpty()) return new Edit(text, safeCursor, safeAnchor);
        String updated = text;
        for (int i = edits.size() - 1; i >= 0; i--) {
            TextEdit edit = edits.get(i);
            updated = updated.substring(0, edit.start()) + edit.replacement() + updated.substring(edit.end());
        }
        return new Edit(updated, mapOffset(safeCursor, edits), mapOffset(safeAnchor, edits));
    }

    /** Inserts a newline, keeps the current indentation and opens one level after block headers. */
    public static Edit smartEnter(String source, int cursor, int anchor) {
        String text = source == null ? "" : source;
        int safeCursor = clamp(cursor, 0, text.length());
        int safeAnchor = clamp(anchor, 0, text.length());
        int selectionStart = Math.min(safeCursor, safeAnchor);
        int selectionEnd = Math.max(safeCursor, safeAnchor);
        int currentLineStart = lineStart(text, safeCursor);
        int lineEnd = text.indexOf('\n', currentLineStart);
        if (lineEnd < 0) lineEnd = text.length();
        int beforeEnd = Math.min(safeCursor, lineEnd);
        String beforeCaret = text.substring(currentLineStart, beforeEnd);
        String lineRemainder = text.substring(beforeEnd, lineEnd);
        String indent = leadingIndent(beforeCaret);
        String codeBeforeCaret = stripTrailingComment(beforeCaret).stripTrailing();
        boolean blankLine = beforeCaret.strip().isEmpty() && lineRemainder.strip().isEmpty();
        if (blankLine && !indent.isEmpty()) indent = removeOneIndentLevel(indent);
        String nextIndent = indent;
        if (isBlockHeader(codeBeforeCaret)) nextIndent += "    ";
        String newline = text.contains("\r\n") ? "\r\n" : "\n";
        String updated = text.substring(0, selectionStart) + newline + nextIndent + text.substring(selectionEnd);
        int caret = selectionStart + newline.length() + nextIndent.length();
        return new Edit(updated, caret, caret);
    }

    private static boolean isBlockHeader(String code) {
        if (code == null || code.isBlank()) return false;
        return BLOCK_HEADER.matcher(stripTrailingComment(code).strip()).matches();
    }

    private static String stripTrailingComment(String line) {
        boolean single = false, dual = false, escaped = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (escaped) { escaped = false; continue; }
            if ((single || dual) && c == '\\') { escaped = true; continue; }
            if (!dual && c == '\'') single = !single;
            else if (!single && c == '"') dual = !dual;
            else if (!single && !dual && c == '#') return line.substring(0, i);
        }
        return line;
    }

    private static String leadingIndent(String line) {
        int end = 0;
        while (end < line.length() && (line.charAt(end) == ' ' || line.charAt(end) == '\t')) end++;
        return line.substring(0, end);
    }

    private static String removeOneIndentLevel(String indent) {
        if (indent.endsWith("\t")) return indent.substring(0, indent.length() - 1);
        int spaces = 0;
        for (int i = indent.length() - 1; i >= 0 && indent.charAt(i) == ' ' && spaces < 4; i--) spaces++;
        return spaces == 0 ? indent : indent.substring(0, indent.length() - spaces);
    }

    private static int lineStart(String text, int index) {
        int safe = clamp(index, 0, text.length());
        int newline = text.lastIndexOf('\n', safe - 1);
        return newline < 0 ? 0 : newline + 1;
    }

    private static int mapOffset(int offset, List<TextEdit> edits) {
        int shift = 0;
        for (TextEdit edit : edits) {
            if (offset < edit.start()) break;
            if (offset <= edit.end()) return edit.start() + shift + edit.replacement().length();
            shift += edit.delta();
        }
        return offset + shift;
    }

    private static int stringStart(String text, int index) {
        char c = text.charAt(index);
        if (c == '\'' || c == '"') return index;
        if (index > 0 && (Character.isUnicodeIdentifierPart(text.charAt(index - 1)) || text.charAt(index - 1) == '_')) {
            return -1;
        }
        int cursor = index;
        while (cursor < text.length() && cursor - index < 2) {
            char prefix = Character.toLowerCase(text.charAt(cursor));
            if (prefix != 'r' && prefix != 'b' && prefix != 'u' && prefix != 'f') break;
            cursor++;
        }
        return cursor > index && cursor < text.length()
                && (text.charAt(cursor) == '\'' || text.charAt(cursor) == '"') ? cursor : -1;
    }

    private static int scanNumber(String text, int start) {
        int i = start;
        if (text.charAt(i) == '0' && i + 1 < text.length()) {
            char next = Character.toLowerCase(text.charAt(i + 1));
            if (next == 'x' || next == 'o' || next == 'b') {
                i += 2;
                while (i < text.length() && (Character.isLetterOrDigit(text.charAt(i)) || text.charAt(i) == '_')) i++;
                return i;
            }
        }
        boolean dot = false;
        if (text.charAt(i) == '.') { dot = true; i++; }
        while (i < text.length() && (Character.isDigit(text.charAt(i)) || text.charAt(i) == '_')) i++;
        if (!dot && i < text.length() && text.charAt(i) == '.') {
            i++;
            while (i < text.length() && (Character.isDigit(text.charAt(i)) || text.charAt(i) == '_')) i++;
        }
        if (i < text.length() && (text.charAt(i) == 'e' || text.charAt(i) == 'E')) {
            int exponent = i + 1;
            if (exponent < text.length() && (text.charAt(exponent) == '+' || text.charAt(exponent) == '-')) exponent++;
            int digits = exponent;
            while (exponent < text.length() && (Character.isDigit(text.charAt(exponent)) || text.charAt(exponent) == '_')) exponent++;
            if (exponent > digits) i = exponent;
        }
        if (i < text.length() && (text.charAt(i) == 'j' || text.charAt(i) == 'J')) i++;
        return Math.max(start + 1, i);
    }

    private static String operatorAt(String text, int index) {
        for (String operator : OPERATORS) if (text.startsWith(operator, index)) return operator;
        return null;
    }

    private static boolean isIdentifierPart(char c) {
        return Character.isUnicodeIdentifierPart(c) || c == '_';
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}

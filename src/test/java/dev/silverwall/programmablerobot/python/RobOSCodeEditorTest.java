package dev.silverwall.programmablerobot.python;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RobOSCodeEditorTest {
    @Test
    void tokenizesPythonAndRobotApiUsingSharedDefinitions() {
        String source = "if battery() >= 50:\n    print(\"ok\") # ready\n    x = 1_000";
        List<RobOSCodeEditor.Token> tokens = RobOSCodeEditor.tokenize(source);

        assertTrue(tokens.stream().anyMatch(t -> t.kind() == RobOSCodeEditor.TokenKind.KEYWORD
                && source.substring(t.start(), t.end()).equals("if")));
        assertTrue(tokens.stream().anyMatch(t -> t.kind() == RobOSCodeEditor.TokenKind.ROBOT_API
                && source.substring(t.start(), t.end()).equals("battery")));
        assertTrue(tokens.stream().anyMatch(t -> t.kind() == RobOSCodeEditor.TokenKind.BUILTIN
                && source.substring(t.start(), t.end()).equals("print")));
        assertTrue(tokens.stream().anyMatch(t -> t.kind() == RobOSCodeEditor.TokenKind.STRING));
        assertTrue(tokens.stream().anyMatch(t -> t.kind() == RobOSCodeEditor.TokenKind.COMMENT));
        assertTrue(tokens.stream().anyMatch(t -> t.kind() == RobOSCodeEditor.TokenKind.NUMBER));
        assertTrue(tokens.stream().anyMatch(t -> t.kind() == RobOSCodeEditor.TokenKind.OPERATOR));
    }

    @Test
    void tokenizesEscapedAndTripleQuotedStringsAsSingleTokens() {
        String source = "message = f\"hello # {name}\"\ntext = '''line one\nline two'''";
        List<RobOSCodeEditor.Token> tokens = RobOSCodeEditor.tokenize(source);
        List<String> strings = tokens.stream()
                .filter(token -> token.kind() == RobOSCodeEditor.TokenKind.STRING)
                .map(token -> source.substring(token.start(), token.end()))
                .toList();

        assertEquals(List.of("f\"hello # {name}\"", "'''line one\nline two'''"), strings);
    }

    @Test
    void tabCompletionOffersPredictableKeywordAndBuiltinMatches() {
        String whileSource = "whi";
        RobOSCodeEditor.CompletionMatch whileMatch =
                RobOSCodeEditor.completionAt(whileSource, whileSource.length());
        assertEquals("while", whileMatch.suggestions().get(0).name());

        String printSource = "pri";
        RobOSCodeEditor.CompletionMatch printMatch =
                RobOSCodeEditor.completionAt(printSource, printSource.length());
        assertEquals("print", printMatch.suggestions().get(0).name());

        RobOSCodeEditor.Edit completion = RobOSCodeEditor.applyCompletion(printSource, printMatch, 0);
        assertEquals("print", completion.text());
        assertEquals(5, completion.cursor());
        assertEquals(completion.cursor(), completion.anchor());
    }

    @Test
    void offersRobotApiCompletionWithSignature() {
        String source = "move_";
        RobOSCodeEditor.CompletionMatch match =
                RobOSCodeEditor.completionAt(source, source.length());

        assertFalse(match.isEmpty());
        assertEquals("move_to", match.suggestions().get(0).name());
        assertEquals("move_to(x, y, z, timeout=30) -> bool", match.suggestions().get(0).signature());
        assertEquals(RobOSCodeEditor.CompletionKind.ROBOT_API, match.suggestions().get(0).kind());
    }

    @Test
    void indentAndDedentSelectedLinesWithoutLosingSelectionDirection() {
        String source = "alpha\nbeta\ngamma";
        RobOSCodeEditor.Edit indented = RobOSCodeEditor.indent(source, 11, 0, false);

        assertEquals("    alpha\n    beta\ngamma", indented.text());
        assertEquals(19, indented.cursor());
        assertEquals(4, indented.anchor());

        RobOSCodeEditor.Edit dedented = RobOSCodeEditor.indent(indented.text(),
                indented.cursor(), indented.anchor(), true);
        assertEquals(source, dedented.text());
        assertEquals(11, dedented.cursor());
        assertEquals(0, dedented.anchor());
    }

    @Test
    void tabOnCollapsedSelectionIndentsOnlyTheCurrentLine() {
        String source = "first\nsecond\nthird";
        RobOSCodeEditor.Edit edit = RobOSCodeEditor.indent(source, 8, 8, false);

        assertEquals("first\n    second\nthird", edit.text());
        assertEquals(12, edit.cursor());
        assertEquals(12, edit.anchor());
    }

    @Test
    void shiftTabDedentsSelectedLinesWithoutRemovingMoreThanOneLevel() {
        String source = "        first\n  second\nthird";
        RobOSCodeEditor.Edit edit = RobOSCodeEditor.indent(source, source.length(), 0, true);

        assertEquals("    first\nsecond\nthird", edit.text());
        assertEquals(22, edit.cursor());
        assertEquals(0, edit.anchor());
    }

    @Test
    void smartEnterPreservesIndentAndAddsOneLevelAfterNestedBlockHeaders() {
        String source = "def main():\n    if battery() > 10:";
        RobOSCodeEditor.Edit edit = RobOSCodeEditor.smartEnter(source, source.length(), source.length());

        assertEquals(source + "\n        ", edit.text());
        assertEquals(edit.text().length(), edit.cursor());
        assertEquals(edit.cursor(), edit.anchor());
    }

    @Test
    void smartEnterDedentsAnEmptyIndentedLineAndPreservesCrLf() {
        String source = "if battery():\r\n    ";
        RobOSCodeEditor.Edit edit = RobOSCodeEditor.smartEnter(source, source.length(), source.length());

        assertEquals("if battery():\r\n    \r\n", edit.text());
        assertEquals(edit.text().length(), edit.cursor());
    }

    @Test
    void smartEnterReplacesSelectionAndKeepsExistingLineEndings() {
        String source = "print(123)";
        RobOSCodeEditor.Edit edit = RobOSCodeEditor.smartEnter(source, 9, 6);

        assertEquals("print(\n)", edit.text());
        assertEquals(7, edit.cursor());
        assertEquals(edit.cursor(), edit.anchor());
    }

    @Test
    void completionIsEmptyWithoutAnIdentifierPrefix() {
        assertTrue(RobOSCodeEditor.completionAt("print()", 0).isEmpty());
        assertTrue(RobOSCodeEditor.completionAt("print()", 5).isEmpty());
    }
}

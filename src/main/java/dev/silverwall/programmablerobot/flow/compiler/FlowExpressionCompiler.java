package dev.silverwall.programmablerobot.flow.compiler;

import dev.silverwall.programmablerobot.flow.model.FlowDataType;
import dev.silverwall.programmablerobot.flow.model.Variable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Restricted expressions for conditions and assignments; arbitrary Python is never embedded. */
public final class FlowExpressionCompiler {
    private FlowExpressionCompiler() {}

    /** Conditions must evaluate to BOOL. */
    public static String compile(String expression, List<Variable> variables) {
        Expr parsed = parse(expression, variables);
        if (parsed.type != FlowDataType.BOOL) {
            throw new IllegalArgumentException("condition must evaluate to a boolean");
        }
        return parsed.code;
    }

    /** Type-checks a value expression before assigning it to a workflow variable. */
    public static String compileAssignment(String expression, List<Variable> variables, FlowDataType targetType) {
        if (targetType == null || targetType == FlowDataType.FLOW) {
            throw new IllegalArgumentException("target variable has an unsupported data type");
        }
        Expr parsed = parse(expression, variables);
        if (targetType != FlowDataType.ANY && parsed.type != FlowDataType.ANY && targetType != parsed.type
                && !(targetType == FlowDataType.STRING && targetType.accepts(parsed.type))
                && !(isStringLike(targetType) && parsed.type == FlowDataType.STRING)) {
            throw new IllegalArgumentException("expression has type " + parsed.type + " but target requires " + targetType);
        }
        return targetType == FlowDataType.STRING && parsed.type != FlowDataType.STRING
                ? "str(" + parsed.code + ")" : parsed.code;
    }

    public static String pythonLiteral(FlowDataType type, String rawValue) {
        if (type == null) throw new IllegalArgumentException("variable type is missing");
        String value = rawValue == null ? "" : rawValue.trim();
        try {
            return switch (type) {
                case NUMBER -> {
                    double number = Double.parseDouble(value);
                    if (!Double.isFinite(number)) throw new IllegalArgumentException("number must be finite");
                    yield Double.toString(number);
                }
                case BOOL -> {
                    if (value.equalsIgnoreCase("true")) yield "True";
                    if (value.equalsIgnoreCase("false")) yield "False";
                    throw new IllegalArgumentException("expected true or false");
                }
                case POS -> {
                    String[] coordinates = value.split(",", -1);
                    if (coordinates.length != 3) throw new IllegalArgumentException("expected x,y,z coordinates");
                    double[] parsed = new double[3];
                    for (int index = 0; index < 3; index++) {
                        parsed[index] = Double.parseDouble(coordinates[index].trim());
                        if (!Double.isFinite(parsed[index])) throw new IllegalArgumentException("coordinates must be finite");
                    }
                    yield "(" + Double.toString(parsed[0]) + ", " + Double.toString(parsed[1]) + ", "
                            + Double.toString(parsed[2]) + ")";
                }
                case LIST -> {
                    if (!value.isEmpty() && !"[]".equals(value)) throw new IllegalArgumentException("only an empty list initializer is supported in this phase");
                    yield "[]";
                }
                case DICT -> {
                    if (!value.isEmpty() && !"{}".equals(value)) throw new IllegalArgumentException("only an empty dictionary initializer is supported in this phase");
                    yield "{}";
                }
                case FLOW -> throw new IllegalArgumentException("FLOW is not a variable data type");
                case STRING, DIRECTION, ITEM_ID, BLOCK_ID, ANY -> pythonString(rawValue == null ? "" : rawValue);
            };
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(type == FlowDataType.POS
                    ? "coordinates must be numbers" : "expected a valid " + type.name().toLowerCase() + " value");
        }
    }

    public static String pythonString(String value) {
        StringBuilder out = new StringBuilder("'");
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            switch (ch) {
                case '\\' -> out.append("\\\\");
                case '\'' -> out.append("\\'");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (ch < 0x20) out.append(String.format("\\x%02x", (int) ch));
                    else out.append(ch);
                }
            }
        }
        return out.append('\'').toString();
    }

    private static Expr parse(String source, List<Variable> variables) {
        if (source == null || source.isBlank()) throw new IllegalArgumentException("expression cannot be empty");
        if (source.length() > 512) throw new IllegalArgumentException("expression exceeds 512 characters");
        Map<String, Variable> byName = new HashMap<>();
        if (variables != null) {
            for (Variable variable : variables) {
                if (byName.putIfAbsent(variable.name(), variable) != null) {
                    throw new IllegalArgumentException("duplicate variable name '" + variable.name() + "'");
                }
            }
        }
        return new Parser(source, byName).parse();
    }

    private record Expr(String code, FlowDataType type) {}

    private static boolean isStringLike(FlowDataType type) {
        return type == FlowDataType.STRING || type == FlowDataType.DIRECTION
                || type == FlowDataType.ITEM_ID || type == FlowDataType.BLOCK_ID;
    }

    private static final class Parser {
        private final List<Token> tokens;
        private final Map<String, Variable> variables;
        private int position;

        private Parser(String source, Map<String, Variable> variables) {
            tokens = tokenize(source);
            this.variables = variables;
        }

        private Expr parse() {
            Expr result = parseOr();
            if (position != tokens.size()) throw error("unexpected token '" + peek().text + "'");
            return result;
        }

        private Expr parseOr() {
            Expr left = parseAnd();
            while (accept("or")) {
                requireBool(left, "left side of 'or'");
                Expr right = parseAnd();
                requireBool(right, "right side of 'or'");
                left = new Expr("(" + left.code + " or " + right.code + ")", FlowDataType.BOOL);
            }
            return left;
        }

        private Expr parseAnd() {
            Expr left = parseNot();
            while (accept("and")) {
                requireBool(left, "left side of 'and'");
                Expr right = parseNot();
                requireBool(right, "right side of 'and'");
                left = new Expr("(" + left.code + " and " + right.code + ")", FlowDataType.BOOL);
            }
            return left;
        }

        private Expr parseNot() {
            if (accept("not")) {
                Expr value = parseNot();
                requireBool(value, "operand of 'not'");
                return new Expr("(not " + value.code + ")", FlowDataType.BOOL);
            }
            return parseComparison();
        }

        private Expr parseComparison() {
            Expr left = parseAdditive();
            while (hasNext() && isComparison(peek().text)) {
                String operator = take().text;
                Expr right = parseAdditive();
                if (!comparable(left.type, right.type, operator)) {
                    throw error("cannot compare " + left.type + " with " + right.type);
                }
                left = new Expr("(" + left.code + " " + operator + " " + right.code + ")", FlowDataType.BOOL);
            }
            return left;
        }

        private Expr parseAdditive() {
            Expr left = parseMultiplicative();
            while (hasNext() && ("+".equals(peek().text) || "-".equals(peek().text))) {
                String operator = take().text;
                Expr right = parseMultiplicative();
                if ("+".equals(operator) && isStringLike(left.type) && isStringLike(right.type)) {
                    left = new Expr("(" + left.code + " + " + right.code + ")", FlowDataType.STRING);
                } else {
                    requireNumber(left, "left side of '" + operator + "'");
                    requireNumber(right, "right side of '" + operator + "'");
                    left = new Expr("(" + left.code + " " + operator + " " + right.code + ")", FlowDataType.NUMBER);
                }
            }
            return left;
        }

        private Expr parseMultiplicative() {
            Expr left = parseUnary();
            while (hasNext() && ("*".equals(peek().text) || "/".equals(peek().text)
                    || "//".equals(peek().text) || "%".equals(peek().text))) {
                String operator = take().text;
                Expr right = parseUnary();
                requireNumber(left, "left side of '" + operator + "'");
                requireNumber(right, "right side of '" + operator + "'");
                left = new Expr("(" + left.code + " " + operator + " " + right.code + ")", FlowDataType.NUMBER);
            }
            return left;
        }

        private Expr parseUnary() {
            if (accept("+")) {
                Expr value = parseUnary();
                requireNumber(value, "operand of unary '+'");
                return new Expr("(+" + value.code + ")", FlowDataType.NUMBER);
            }
            if (accept("-")) {
                Expr value = parseUnary();
                requireNumber(value, "operand of unary '-'");
                return new Expr("(-" + value.code + ")", FlowDataType.NUMBER);
            }
            return parsePrimary();
        }

        private Expr parsePrimary() {
            if (accept("(")) {
                Expr value = parseOr();
                require(")");
                return new Expr("(" + value.code + ")", value.type);
            }
            if (!hasNext()) throw error("expected a value");
            Token token = take();
            return switch (token.kind) {
                case NUMBER -> new Expr(token.text, FlowDataType.NUMBER);
                case STRING -> new Expr(token.text, FlowDataType.STRING);
                case IDENTIFIER -> identifier(token.text);
                case OPERATOR -> throw error("unexpected operator '" + token.text + "'");
            };
        }

        private Expr identifier(String name) {
            if ("true".equalsIgnoreCase(name)) return new Expr("True", FlowDataType.BOOL);
            if ("false".equalsIgnoreCase(name)) return new Expr("False", FlowDataType.BOOL);
            Variable variable = variables.get(name);
            if (variable == null) throw error("unknown variable '" + name + "'");
            return new Expr("_flow_vars[" + pythonString(variable.id()) + "]", variable.dataType());
        }

        private void requireBool(Expr value, String role) {
            if (value.type != FlowDataType.BOOL && value.type != FlowDataType.ANY) {
                throw error(role + " must be boolean");
            }
        }

        private void requireNumber(Expr value, String role) {
            if (value.type != FlowDataType.NUMBER && value.type != FlowDataType.ANY) {
                throw error(role + " must be numeric");
            }
        }

        private boolean comparable(FlowDataType left, FlowDataType right, String operator) {
            if (left == FlowDataType.ANY || right == FlowDataType.ANY || left == right) return true;
            if (isStringLike(left) && isStringLike(right)) return true;
            return ("==".equals(operator) || "!=".equals(operator))
                    && (left.accepts(right) || right.accepts(left));
        }

        private void require(String value) {
            if (!accept(value)) throw error("expected '" + value + "'");
        }

        private boolean accept(String value) {
            if (hasNext() && value.equals(peek().text)) {
                position++;
                return true;
            }
            return false;
        }

        private boolean hasNext() { return position < tokens.size(); }
        private Token peek() { return tokens.get(position); }
        private Token take() { return tokens.get(position++); }

        private IllegalArgumentException error(String message) {
            return new IllegalArgumentException(message + " at expression token " + (position + 1));
        }

        private static boolean isComparison(String value) {
            return "==".equals(value) || "!=".equals(value) || "<".equals(value) || ">".equals(value)
                    || "<=".equals(value) || ">=".equals(value);
        }

        private static List<Token> tokenize(String source) {
            java.util.ArrayList<Token> result = new java.util.ArrayList<>();
            int index = 0;
            while (index < source.length()) {
                char current = source.charAt(index);
                if (Character.isWhitespace(current)) { index++; continue; }

                if (current == '\'' || current == '"') {
                    char quote = current;
                    int start = index++;
                    boolean closed = false;
                    while (index < source.length()) {
                        char ch = source.charAt(index++);
                        if (ch == '\\') {
                            if (index >= source.length()) throw new IllegalArgumentException("incomplete string escape");
                            char escaped = source.charAt(index++);
                            if (escaped == '\n' || escaped == '\r') throw new IllegalArgumentException("multi-line strings are not supported");
                        } else if (ch == quote) {
                            closed = true;
                            break;
                        } else if (ch == '\n' || ch == '\r') {
                            throw new IllegalArgumentException("multi-line strings are not supported");
                        }
                    }
                    if (!closed) throw new IllegalArgumentException("unterminated string literal");
                    result.add(new Token(source.substring(start, index), Kind.STRING));
                } else if (Character.isDigit(current) || (current == '.' && index + 1 < source.length()
                        && Character.isDigit(source.charAt(index + 1)))) {
                    int start = index++;
                    while (index < source.length()) {
                        char ch = source.charAt(index);
                        if (Character.isLetterOrDigit(ch) || ch == '.') {
                            index++;
                        } else if ((ch == '+' || ch == '-') && index > start
                                && (source.charAt(index - 1) == 'e' || source.charAt(index - 1) == 'E')) {
                            index++;
                        } else break;
                    }
                    String number = source.substring(start, index);
                    try {
                        if (!Double.isFinite(Double.parseDouble(number))) throw new IllegalArgumentException("number must be finite");
                    } catch (NumberFormatException exception) {
                        throw new IllegalArgumentException("invalid number '" + number + "'");
                    }
                    result.add(new Token(number, Kind.NUMBER));
                } else if (Character.isLetter(current) || current == '_') {
                    int start = index++;
                    while (index < source.length() && (Character.isLetterOrDigit(source.charAt(index))
                            || source.charAt(index) == '_')) index++;
                    String name = source.substring(start, index);
                    result.add(new Token(name, ("and".equals(name) || "or".equals(name) || "not".equals(name))
                            ? Kind.OPERATOR : Kind.IDENTIFIER));
                } else {
                    String two = index + 1 < source.length() ? source.substring(index, index + 2) : "";
                    if (List.of("==", "!=", "<=", ">=", "//").contains(two)) {
                        result.add(new Token(two, Kind.OPERATOR));
                        index += 2;
                    } else if ("+-*/%<>()".indexOf(current) >= 0) {
                        result.add(new Token(String.valueOf(current), Kind.OPERATOR));
                        index++;
                    } else {
                        throw new IllegalArgumentException("character '" + current + "' is not allowed");
                    }
                }
                if (result.size() > 256) throw new IllegalArgumentException("expression contains too many tokens");
            }
            return List.copyOf(result);
        }
    }

    private enum Kind { NUMBER, STRING, IDENTIFIER, OPERATOR }
    private record Token(String text, Kind kind) {}
}

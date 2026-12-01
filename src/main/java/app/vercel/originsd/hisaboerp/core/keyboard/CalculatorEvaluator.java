package app.vercel.originsd.hisaboerp.core.keyboard;

import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Pure-Java BigDecimal arithmetic expression evaluator for the Ctrl+N Tally Calculator console.
 * Supports +, -, *, /, parentheses, and unary minus without external scripting engines.
 */
public final class CalculatorEvaluator {

    private CalculatorEvaluator() {
    }

    public static BigDecimal evaluate(String expression) {
        if (expression == null || expression.isBlank()) {
            throw new IllegalArgumentException("Expression must not be blank");
        }
        String sanitized = expression.replace(",", "").trim();
        Parser parser = new Parser(sanitized);
        BigDecimal result = parser.parseExpression();
        if (parser.hasRemaining()) {
            throw new IllegalArgumentException("Unexpected character at position " + parser.pos + ": '" + parser.peek() + "'");
        }
        return result.stripTrailingZeros().scale() < 0
                ? result.setScale(0, RoundingMode.HALF_UP)
                : result;
    }

    private static final class Parser {
        private final String input;
        private int pos = 0;

        Parser(String input) {
            this.input = input;
        }

        boolean hasRemaining() {
            skipWhitespace();
            return pos < input.length();
        }

        char peek() {
            return input.charAt(pos);
        }

        void skipWhitespace() {
            while (pos < input.length() && Character.isWhitespace(input.charAt(pos))) {
                pos++;
            }
        }

        BigDecimal parseExpression() {
            Deque<BigDecimal> values = new ArrayDeque<>();
            BigDecimal current = parseTerm();
            values.push(current);

            while (true) {
                skipWhitespace();
                if (pos >= input.length()) {
                    break;
                }
                char op = peek();
                if (op == '+') {
                    pos++;
                    values.push(values.pop().add(parseTerm()));
                } else if (op == '-') {
                    pos++;
                    values.push(values.pop().subtract(parseTerm()));
                } else {
                    break;
                }
            }
            return values.pop();
        }

        BigDecimal parseTerm() {
            BigDecimal left = parseFactor();
            while (true) {
                skipWhitespace();
                if (pos >= input.length()) {
                    break;
                }
                char op = peek();
                if (op == '*') {
                    pos++;
                    left = left.multiply(parseFactor());
                } else if (op == '/') {
                    pos++;
                    BigDecimal divisor = parseFactor();
                    if (divisor.compareTo(BigDecimal.ZERO) == 0) {
                        throw new ArithmeticException("Division by zero");
                    }
                    left = left.divide(divisor, MoneyUtils.INTERNAL_SCALE, MoneyUtils.ROUNDING_MODE);
                } else {
                    break;
                }
            }
            return left;
        }

        BigDecimal parseFactor() {
            skipWhitespace();
            if (pos >= input.length()) {
                throw new IllegalArgumentException("Unexpected end of expression");
            }
            char ch = peek();
            if (ch == '+') {
                pos++;
                return parseFactor();
            }
            if (ch == '-') {
                pos++;
                return parseFactor().negate();
            }
            if (ch == '(') {
                pos++;
                BigDecimal inner = parseExpression();
                skipWhitespace();
                if (pos >= input.length() || peek() != ')') {
                    throw new IllegalArgumentException("Missing closing parenthesis ')'");
                }
                pos++;
                return inner;
            }
            int start = pos;
            while (pos < input.length() && (Character.isDigit(input.charAt(pos)) || input.charAt(pos) == '.')) {
                pos++;
            }
            if (start == pos) {
                throw new IllegalArgumentException("Expected number at position " + pos);
            }
            return new BigDecimal(input.substring(start, pos));
        }
    }
}

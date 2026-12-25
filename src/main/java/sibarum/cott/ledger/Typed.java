package sibarum.cott.ledger;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Reads a typed line and writes it to a ledger, as it is typed. Names become unknowns, and {@code + - * / ^} become entries.
 *
 * <p>A space, or nothing at all, between two things multiplies them just as {@code *} does, so {@code 2 x y} is {@code 2*x*y}, while
 * {@code xy} is one name. Products and quotients go from the left, powers from the right, and {@code -x^2} is {@code -(x^2)}.
 */
final class Typed {

    /** The line cannot be read. */
    static final class Unreadable extends RuntimeException {
        private static final long serialVersionUID = 1L;

        Unreadable(String why) {
            super(why);
        }
    }

    /** The sides between the {@code =} signs, by entry, and whether the line asks. */
    record Line(List<Integer> sides, boolean asks) {}

    private record Token(char kind, String text, int at) {}

    /** Deeper brackets than this are not read. */
    private static final int MAX_DEPTH = 200;

    private static final char NAME = 'a';
    private static final char NUMBER = '0';
    private static final char END = '.';

    private final Ledger ledger;
    private final Map<String, Integer> names;
    private final List<Token> tokens;
    private int next;
    private int depth;

    private Typed(String text, Ledger ledger, Map<String, Integer> names) {
        this.ledger = ledger;
        this.names = names;
        this.tokens = tokens(text);
    }

    /** Every name not in {@code names} yet is added to it. */
    static Line read(String text, Ledger ledger, Map<String, Integer> names) {
        return new Typed(text, ledger, names).line();
    }

    private static List<Token> tokens(String text) {
        List<Token> out = new ArrayList<>();
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            int from = i;
            if (Character.isWhitespace(c)) {
                i++;
            } else if (Character.isLetter(c)) {
                while (i < text.length() && (Character.isLetterOrDigit(text.charAt(i)) || text.charAt(i) == '_')) {
                    i++;
                }
                out.add(new Token(NAME, text.substring(from, i), from));
            } else if (isDigit(c) || c == '.') {
                while (i < text.length() && (isDigit(text.charAt(i)) || text.charAt(i) == '.')) {
                    i++;
                }
                String number = text.substring(from, i);
                if (!number.matches("[0-9]+(\\.[0-9]+)?|\\.[0-9]+")) {
                    throw new Unreadable("'" + number + "' is not a number");
                }
                out.add(new Token(NUMBER, number, from));
            } else if ("+-*/^=()?".indexOf(c) >= 0) {
                out.add(new Token(c, String.valueOf(c), from));
                i++;
            } else {
                throw new Unreadable("'" + c + "' at place " + (from + 1) + " means nothing here");
            }
        }
        out.add(new Token(END, "the end", text.length()));
        return out;
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private Line line() {
        List<Integer> sides = new ArrayList<>(List.of(sum()));
        while (take('=')) {
            sides.add(sum());
        }
        boolean asks = take('?');
        if (kind() != END) {
            throw unexpected();
        }
        return new Line(List.copyOf(sides), asks);
    }

    private int sum() {
        int out = product();
        while (true) {
            if (take('+')) {
                out = ledger.add(out, product());
            } else if (take('-')) {
                out = ledger.subtract(out, product());
            } else {
                return out;
            }
        }
    }

    private int product() {
        int out = signed();
        while (true) {
            if (take('*')) {
                out = ledger.multiply(out, signed());
            } else if (take('/')) {
                out = ledger.divide(out, signed());
            } else if (kind() == NAME || kind() == NUMBER || kind() == '(') {
                out = ledger.multiply(out, power());
            } else {
                return out;
            }
        }
    }

    private int signed() {
        if (!take('-')) {
            return power();
        }
        deeper();
        // A number with a sign is one number, unless the sign is for a power of it.
        int out;
        if (kind() == NUMBER && !tokens.get(next).text().contains(".") && tokens.get(next + 1).kind() != '^') {
            out = ledger.whole(new BigInteger(tokens.get(next++).text()).negate());
        } else {
            out = ledger.subtract(ledger.whole(0), signed());
        }
        depth--;
        return out;
    }

    private int power() {
        int base = one();
        if (!take('^')) {
            return base;
        }
        deeper();
        int out = ledger.power(base, signed());
        depth--;
        return out;
    }

    private int one() {
        Token t = tokens.get(next);
        switch (t.kind()) {
            case NAME -> {
                next++;
                return names.computeIfAbsent(t.text(), _ -> ledger.unknown());
            }
            case NUMBER -> {
                next++;
                int dot = t.text().indexOf('.');
                if (dot < 0) {
                    return ledger.whole(new BigInteger(t.text()));
                }
                String digits = t.text().replace(".", "");
                return ledger.divide(ledger.whole(new BigInteger(digits)),
                        ledger.whole(BigInteger.TEN.pow(t.text().length() - dot - 1)));
            }
            case '(' -> {
                next++;
                deeper();
                int out = sum();
                depth--;
                if (!take(')')) {
                    throw kind() == END ? new Unreadable("a ')' is missing") : unexpected();
                }
                return out;
            }
            default -> throw unexpected();
        }
    }

    private void deeper() {
        if (++depth > MAX_DEPTH) {
            throw new Unreadable("it is nested too deeply");
        }
    }

    private char kind() {
        return tokens.get(next).kind();
    }

    private boolean take(char kind) {
        if (kind() != kind) {
            return false;
        }
        next++;
        return true;
    }

    private Unreadable unexpected() {
        Token t = tokens.get(next);
        return new Unreadable(t.kind() == END ? "something is missing at the end"
                : "'" + t.text() + "' is not expected at place " + (t.at() + 1));
    }
}

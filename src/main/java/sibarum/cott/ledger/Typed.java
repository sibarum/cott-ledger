package sibarum.cott.ledger;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads a typed line and writes it to a ledger, as it is typed. Names become unknowns, and {@code + - * / ^} become entries.
 *
 * <p>A space, or nothing at all, between two things multiplies them just as {@code *} does, so {@code 2 x y} is {@code 2*x*y}, while
 * {@code xy} is one name. Products and quotients go from the left, powers from the right, and {@code -x^2} is {@code -(x^2)}.
 *
 * <p>Commas put several things on one line. A macro is a name for such a line, as {@code $C(a = i, b = -a): a + b = 0, a b = 1}. What it is
 * called with are expressions, and one that is left out is its default, which may mention those before it. Any other name in a macro is the
 * same as outside it.
 */
final class Typed {

    /** The line cannot be read. */
    static final class Unreadable extends RuntimeException {
        private static final long serialVersionUID = 1L;

        Unreadable(String why) {
            super(why);
        }
    }

    /**
     * The sides between the {@code =} signs, by entry, or both sides of one {@code !=}, and how it was typed. If a macro says it, that is with what it was called with in place
     * of its parameters. It asks if it has {@code =?} or {@code !=?}, or if there is a {@code ?} after the macro.
     */
    record Item(List<Integer> sides, boolean differs, boolean asks, String text, boolean byMacro) {}

    /** What a parameter is: its entry, and how that was typed. */
    private record Given(int entry, String text) {}

    /** What stands between the commas. If it defines a macro there is nothing else in it. */
    record Line(List<Item> items, boolean defines) {}

    /** What a parameter is if nothing is given for it, or {@code null} if something has to be. */
    private record Parameter(String name, List<Token> otherwise) {}

    record Macro(String text, List<Parameter> parameters, List<Token> body) {}

    private record Token(char kind, String text, int at) {}

    /** Deeper brackets than this are not read. */
    private static final int MAX_DEPTH = 200;

    /** More things than this in one line, with every macro written out, are not read. */
    private static final int MAX_ITEMS = 1000;

    private static final char MACRO = '$';
    private static final char DIFFERS = '!';
    private static final char ASK_SAME = '~';
    private static final char ASK_DIFFERS = '#';
    private static final char NAME = 'a';
    private static final char NUMBER = '0';
    private static final char END = '.';

    private final Ledger ledger;
    private final Map<String, Integer> names;
    private final Map<String, Macro> macros;
    /** What the parameters are, inside a macro. */
    private final Map<String, Given> given;
    /** The zeros written for a sign alone, since {@code -x} is written as {@code 0 - x}. */
    private final Set<Integer> signs;
    private final Turns turns;
    private final boolean byMacro;
    private final String text;
    private final List<Token> tokens;
    /** How many things were read so far, here and in every macro. */
    private final int[] count;
    private int next;
    private int depth;

    private Typed(String text, List<Token> tokens, Ledger ledger, Map<String, Integer> names, Map<String, Macro> macros,
            Map<String, Given> given, Set<Integer> signs, Turns turns, boolean byMacro, int[] count) {
        this.text = text;
        this.tokens = tokens;
        this.ledger = ledger;
        this.names = names;
        this.macros = macros;
        this.given = given;
        this.signs = signs;
        this.turns = turns;
        this.byMacro = byMacro;
        this.count = count;
    }

    /**
     * Every name not in {@code names} yet is added to it, and so is a macro to {@code macros}, and to {@code signs} the zeros that were not
     * typed but stand for a sign.
     */
    static Line read(String text, Ledger ledger, Map<String, Integer> names, Map<String, Macro> macros, Set<Integer> signs,
            Turns turns) {
        return new Typed(text, tokens(text), ledger, names, macros, Map.of(), signs, turns, false, new int[1]).line();
    }

    /** The same place, reading a part of a macro. */
    private Typed inside(Macro macro, List<Token> part, Map<String, Given> given) {
        return new Typed(macro.text(), part, ledger, names, macros, given, signs, turns, true, count);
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
            } else if (c == MACRO) {
                i++;
                while (i < text.length() && (Character.isLetterOrDigit(text.charAt(i)) || text.charAt(i) == '_')) {
                    i++;
                }
                if (i == from + 1) {
                    throw new Unreadable("a macro needs a name after the $");
                }
                out.add(new Token(MACRO, text.substring(from, i), from));
            } else if (text.startsWith("=?", i)) {
                out.add(new Token(ASK_SAME, "=?", from));
                i += 2;
            } else if (text.startsWith("!=?", i)) {
                out.add(new Token(ASK_DIFFERS, "!=?", from));
                i += 3;
            } else if (text.startsWith("!=", i)) {
                out.add(new Token(DIFFERS, "!=", from));
                i += 2;
            } else if ("+-*/^=()?,:".indexOf(c) >= 0) {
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
        if (defines()) {
            define();
            return new Line(List.of(), true);
        }
        List<Item> items = items();
        end();
        return new Line(items, false);
    }

    private void end() {
        if (kind() != END) {
            throw unexpected();
        }
    }

    private List<Item> items() {
        List<Item> out = new ArrayList<>();
        do {
            if (++count[0] > MAX_ITEMS) {
                throw new Unreadable("it says more than " + MAX_ITEMS + " things");
            }
            if (kind() == MACRO) {
                List<Item> said = call();
                boolean asks = take('?');
                said.forEach(i -> out.add(asks ? new Item(i.sides(), i.differs(), true, i.text(), true) : i));
            } else {
                int from = next;
                List<Integer> sides = new ArrayList<>(List.of(sum()));
                char sign = kind();
                boolean differs = sign == DIFFERS || sign == ASK_DIFFERS;
                boolean asks = sign == ASK_SAME || sign == ASK_DIFFERS;
                if (differs || asks || sign == '=') {
                    while (take(sign)) {
                        sides.add(sum());
                    }
                }
                if (differs && sides.size() > 2 || isSign(kind())) {
                    throw new Unreadable(differs || kind() == DIFFERS || kind() == ASK_DIFFERS
                            ? "a " + (asks || kind() == ASK_DIFFERS ? "!=?" : "!=") + " stands between two things only; use commas for more"
                            : "= says and =? asks; use a comma to do both kinds of thing apart");
                }
                out.add(new Item(List.copyOf(sides), differs, asks, written(from), byMacro));
            }
        } while (take(','));
        return out;
    }

    private static boolean isSign(char kind) {
        return kind == '=' || kind == DIFFERS || kind == ASK_SAME || kind == ASK_DIFFERS;
    }

    /** What was typed from this token up to here, with what the parameters are in their place. */
    private String written(int from) {
        StringBuilder out = new StringBuilder();
        for (int k = from; k < next; k++) {
            Token t = tokens.get(k);
            int end = t.at() + t.text().length();
            Given is = t.kind() == NAME ? given.get(t.text()) : null;
            if (is == null) {
                out.append(t.text());
            } else {
                // Beside a number, another would run into it.
                boolean beside = k > from && tokens.get(k - 1).kind() == NUMBER && t.at() == tokens.get(k - 1).at() + tokens.get(k - 1).text().length();
                boolean one = is.text().matches("[\\p{L}][\\p{L}\\p{Nd}_]*") || is.text().matches("[0-9.]+") && !beside;
                out.append(one ? is.text() : "(" + is.text() + ")");
            }
            out.append(text, end, tokens.get(k + 1).at());
        }
        return out.toString().strip();
    }

    // ---- macros ----

    /** Whether a {@code :} comes after a macro and its brackets. */
    private boolean defines() {
        if (kind() != MACRO) {
            return false;
        }
        int open = 0;
        for (Token t : tokens.subList(1, tokens.size())) {
            open += t.kind() == '(' ? 1 : t.kind() == ')' ? -1 : 0;
            if (open <= 0 && t.kind() != ')') {
                return t.kind() == ':';
            }
        }
        return false;
    }

    private void define() {
        String name = tokens.get(next++).text();
        if (macros.containsKey(name)) {
            throw new Unreadable(name + " is already defined");
        }
        List<Parameter> parameters = new ArrayList<>();
        if (take('(') && !take(')')) {
            do {
                Token t = tokens.get(next);
                if (t.kind() != NAME) {
                    throw unexpected();
                }
                next++;
                if (parameters.stream().anyMatch(p -> p.name().equals(t.text()))) {
                    throw new Unreadable(name + " has two parameters called " + t.text());
                }
                parameters.add(new Parameter(t.text(), take('=') ? otherwise() : null));
            } while (take(','));
            close();
        }
        if (!take(':')) {
            throw unexpected();
        }
        Macro macro = new Macro(text.strip(), List.copyOf(parameters), List.copyOf(tokens.subList(next, tokens.size())));
        // It is tried where it leaves nothing behind. It is not in the list yet, so it cannot call itself.
        Ledger aside = new Ledger();
        Map<String, Given> given = new HashMap<>();
        for (Parameter p : parameters) {
            if (p.otherwise() != null) {
                new Typed(text, p.otherwise(), aside, new HashMap<>(), macros, given, new HashSet<>(), new Turns(aside), true, count).whole();
            }
            given.put(p.name(), new Given(aside.unknown(), p.name()));
        }
        Typed body = new Typed(text, macro.body(), aside, new HashMap<>(), macros, given, new HashSet<>(), new Turns(aside), true, count);
        List<Item> items = body.items();
        if (items.stream().anyMatch(i -> i.sides().size() == 1)) {
            throw new Unreadable("everything in a macro has to have an = or !=");
        }
        if (items.stream().anyMatch(Item::asks)) {
            throw new Unreadable("a macro says things and cannot ask; put the ? after it where it is used");
        }
        body.end();
        macros.put(name, macro);
    }

    /** The tokens up to the next comma or bracket that is not inside others. */
    private List<Token> otherwise() {
        int from = next;
        int open = 0;
        while (kind() != END && (open > 0 || kind() != ',' && kind() != ')')) {
            open += kind() == '(' ? 1 : kind() == ')' ? -1 : 0;
            next++;
        }
        List<Token> out = new ArrayList<>(tokens.subList(from, next));
        out.add(new Token(END, "the end", tokens.get(next).at()));
        return List.copyOf(out);
    }

    private List<Item> call() {
        String name = tokens.get(next++).text();
        Macro macro = macros.get(name);
        if (macro == null) {
            throw new Unreadable("there is no " + name + "; :macros lists those there are");
        }
        List<Given> arguments = new ArrayList<>();
        if (take('(') && !take(')')) {
            do {
                int from = next;
                int entry = sum();
                arguments.add(new Given(entry, written(from)));
            } while (take(','));
            close();
        }
        if (arguments.size() > macro.parameters().size()) {
            throw new Unreadable(name + " takes no more than " + macro.parameters().size());
        }
        Map<String, Given> with = new HashMap<>();
        for (int k = 0; k < macro.parameters().size(); k++) {
            Parameter p = macro.parameters().get(k);
            if (k >= arguments.size() && p.otherwise() == null) {
                throw new Unreadable(name + " needs something for " + p.name());
            }
            with.put(p.name(), k < arguments.size() ? arguments.get(k) : inside(macro, p.otherwise(), with).whole());
        }
        return inside(macro, macro.body(), with).items();
    }

    /** One expression and nothing more. */
    private Given whole() {
        int out = sum();
        end();
        return new Given(out, written(0));
    }

    private void close() {
        if (!take(')')) {
            throw kind() == END ? new Unreadable("a ')' is missing") : unexpected();
        }
    }

    // ---- expressions ----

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
            int sign = ledger.whole(0);
            signs.add(sign);
            out = ledger.subtract(sign, signed());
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
        int out = turns.power(base, signed());
        depth--;
        return out;
    }

    private int one() {
        Token t = tokens.get(next);
        switch (t.kind()) {
            case NAME -> {
                next++;
                Given known = given.get(t.text());
                return known != null ? known.entry() : names.computeIfAbsent(t.text(), _ -> ledger.unknown());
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
                close();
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
        if (t.kind() == '?') {
            return new Unreadable("to ask, write =? or !=? between two things, or ? right after a macro");
        }
        return new Unreadable(t.kind() == END ? "something is missing at the end"
                : "'" + t.text() + "' is not expected at place " + (t.at() + 1));
    }
}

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
 * {@code xy} is one name. But a name with a bracket right after it calls a function, so {@code f(x)} is never a product and {@code f (x)} always is. Products and quotients go from the left, powers from the right, and {@code -x^2} is {@code -(x^2)}.
 *
 * <p>Commas put several things on one line. A macro is a name for such a line, as {@code $C(a = i, b = -a): a + b = 0, a b = 1}. What it is
 * called with are expressions, and one that is left out is its default, which may mention those before it. Any other name in a macro is its own,
 * and new every time it is used, so it has nothing to do with the same name outside.
 *
 * <p>A function is a name for a value, as {@code f(x, y): x^2 + y}, whatever {@code x} and {@code y} are. It is written out wherever it is
 * called, with all its parameters filled in at once. No name from outside can be in it but that of another function.
 *
 * <p>A function can be given to another or to a macro by its name alone, as in {@code h(f)}. That {@code h} needs one is found from how it uses
 * its parameter ({@link Shape}), and is checked where {@code h} is called.
 *
 * <p>A scope is a name for all that can be made from some things ({@link Scopes}), as {@code F is made from x, r}. {@code x^2 in F} says that
 * something is in it, and {@code n is whole} that something is of a type ({@link Members}). {@code !in} and {@code !is} say that it is not, and a {@code ?}
 * right after any of these asks. The words are only read like this between two things, and are names anywhere else.
 *
 * <p>{@code for any a, whole b with b > 0: a b = b a} is about every {@code a} and {@code b} of these types for which what comes after {@code with} is so.
 * A type holds for the names after it up to the next one. These names have nothing to do with the same names outside, and any other is the one outside.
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
     * The sides, by entry and as typed ({@code texts}), what stands between each two of them, and how it was typed. A {@code !=} is the only sign in its item. If a macro
     * says it, that is with what it was called with in place of its parameters. It asks if its signs end in {@code ?}, or if there is a
     * {@code ?} after the macro. If it is about whether its one side is in a scope or of a type, that is {@code member}, and otherwise {@code member} is
     * {@code null}.
     */
    record Item(List<Integer> sides, List<String> texts, List<Sign> signs, boolean asks, String text, boolean byMacro, Member member) {

        /** Whether it neither says nor asks whether anything is so. */
        boolean isAlone() {
            return sides.size() == 1 && member == null;
        }
    }

    /** That something is in the scope {@code name}, or of that {@code type} if this is not {@code null}, or that it is not if this is not {@code is}. */
    record Member(String name, Members.Type type, boolean is) {

        @Override
        public String toString() {
            return (is ? "" : "not ") + (type == null ? "in " : "") + name;
        }
    }

    /** What is said of two sides. */
    enum Sign {
        SAME, DIFFERS, BELOW, AT_MOST, ABOVE, AT_LEAST, TOGETHER, NOT_TOGETHER;

        /** Whether it is about which way the two face. */
        boolean isFacing() {
            return this == TOGETHER || this == NOT_TOGETHER;
        }

        /** Whether it stands between two things only, since it says nothing of the first and the third. */
        boolean isAlone() {
            return this == DIFFERS || isFacing();
        }

        boolean isUp() {
            return this == BELOW || this == AT_MOST;
        }

        boolean isDown() {
            return this == ABOVE || this == AT_LEAST;
        }

        boolean isStrict() {
            return this == BELOW || this == ABOVE;
        }
    }

    /**
     * What a parameter is: its entry, or the name of a {@code function}, and how that was typed. While something is being defined its parameters
     * could be either, and then there is an entry and the shape is open.
     */
    private record Given(int entry, String text, String function, Shape shape) {

        static Given value(int entry, String text) {
            return new Given(entry, text, null, Shape.VALUE);
        }
    }

    /** What stands between the commas. If it defines a macro, a function or a scope there is nothing else in it. Without a {@code for}, {@code head} is {@code null}. */
    record Line(List<Item> items, boolean defines, Head head) {}

    /** What a {@code for} is about, and what has to be so for that. */
    record Head(List<Variable> variables, List<Item> with) {}

    /** A name in the head of a {@code for}, with an unknown of its own. */
    record Variable(String name, Members.Type type, int entry) {}

    /** What a parameter is if nothing is given for it, or {@code null} if something has to be. */
    private record Parameter(String name, List<Token> otherwise) {}

    /** A function is kept as a macro is. Only the name of a macro starts with {@code $}, so the two are never mixed up. */
    record Macro(String text, List<Parameter> parameters, List<Token> body, boolean isFunction, List<Shape> shapes) {}

    private record Token(char kind, String text, int at) {}

    /** Deeper brackets than this are not read. */
    private static final int MAX_DEPTH = 200;

    /** More things than this in one line, with every macro written out, are not read. */
    private static final int MAX_ITEMS = 1000;

    private static final java.util.regex.Pattern ONE_NAME = java.util.regex.Pattern.compile("[\\p{L}][\\p{L}\\p{Nd}_]*");
    private static final java.util.regex.Pattern DIGITS = java.util.regex.Pattern.compile("[0-9.]+");
    private static final java.util.regex.Pattern IS_NUMBER = java.util.regex.Pattern.compile("[0-9]+(\\.[0-9]+)?|\\.[0-9]+");

    private static final char MACRO = '$';
    private static final char DIFFERS = '!';
    private static final char ASK_SAME = '~';
    private static final char ASK_DIFFERS = '#';
    /** Any of {@code < <= > >=}, saying or asking. */
    private static final char ORDER = '<';
    /** {@code &} or {@code !&}, saying or asking. */
    private static final char FACES = '&';
    /** {@code !is} or {@code !in}. Without the {@code !} they are names, until it is seen where they stand. */
    private static final char NOT_MEMBER = '|';
    private static final char NAME = 'a';
    private static final char NUMBER = '0';
    private static final char END = '.';

    private final Ledger ledger;
    /** The names here. Those in a macro are its own, but for its parameters. */
    private final Map<String, Integer> names;
    /** Every name there is, where one that is a macro's own has the name of the macro before it. */
    private final Map<String, Integer> all;
    /** The macro this is in, or {@code null}. */
    private final String owner;
    private final Map<String, Macro> macros;
    private final Map<String, Scopes.Scope> scopes;
    /** What the parameters are, inside a macro. */
    private final Map<String, Given> given;
    /** The zeros written for a sign alone, since {@code -x} is written as {@code 0 - x}. */
    private final Set<Integer> signs;
    private final Turns turns;
    private final boolean byMacro;
    /** Whether this is the body of a function, where only its parameters have a meaning. */
    private final boolean isFunction;
    private final String text;
    private final List<Token> tokens;
    /** How many things were read so far, here and in every macro. */
    private final int[] count;
    private int next;
    private int depth;
    private Map<String, Integer> values = Map.of();

    private Typed(String text, List<Token> tokens, Ledger ledger, Map<String, Integer> names, Map<String, Integer> all, String owner, Map<String, Macro> macros,
            Map<String, Scopes.Scope> scopes, Map<String, Given> given, Set<Integer> signs, Turns turns, boolean byMacro, boolean isFunction, int[] count) {
        this.text = text;
        this.tokens = tokens;
        this.ledger = ledger;
        this.names = names;
        this.all = all;
        this.owner = owner;
        this.macros = macros;
        this.scopes = scopes;
        this.given = given;
        this.signs = signs;
        this.turns = turns;
        this.byMacro = byMacro;
        this.isFunction = isFunction;
        this.count = count;
    }

    /**
     * Every name not in {@code names} yet is added to it, and so is a macro to {@code macros}, a scope to {@code scopes}, and to {@code signs}
     * the zeros that were not typed but stand for a sign.
     */
    static Line read(String text, Ledger ledger, Map<String, Integer> names, Map<String, Macro> macros, Map<String, Scopes.Scope> scopes,
            Set<Integer> signs, Turns turns) {
        return read(text, ledger, names, macros, scopes, signs, turns, Map.of());
    }

    /** The same, but with these entries for names in the head of a {@code for}, in place of unknowns. */
    static Line read(String text, Ledger ledger, Map<String, Integer> names, Map<String, Macro> macros, Map<String, Scopes.Scope> scopes,
            Set<Integer> signs, Turns turns, Map<String, Integer> values) {
        Typed typed = new Typed(text, tokens(text), ledger, names, names, null, macros, scopes, Map.of(), signs, turns, false, false, new int[1]);
        typed.values = values;
        return typed.line();
    }

    /** The same place, reading a part of a macro. If that is {@code its} own, it starts with no names but {@code given}. */
    private Typed inside(Macro macro, List<Token> part, Map<String, Given> given, String its) {
        return new Typed(macro.text(), part, ledger, its == null ? names : new HashMap<>(), all, its == null ? owner : its, macros, scopes, given, signs, turns, true, macro.isFunction(), count);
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
                if (!IS_NUMBER.matcher(number).matches()) {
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
            } else if (c == '&' && !text.startsWith("&&", i) || text.startsWith("!&", i) && !text.startsWith("!&&", i)) {
                i += c == '&' ? 1 : 2;
                i += text.startsWith("?", i) ? 1 : 0;
                out.add(new Token(FACES, text.substring(from, i), from));
            } else if ((text.startsWith("!is", i) || text.startsWith("!in", i))
                    && (i + 3 == text.length() || !Character.isLetterOrDigit(text.charAt(i + 3)) && text.charAt(i + 3) != '_')) {
                i += 3;
                out.add(new Token(NOT_MEMBER, text.substring(from, i), from));
            } else if (c == '<' || c == '>') {
                i += text.startsWith("=", i + 1) ? 2 : 1;
                i += text.startsWith("?", i) ? 1 : 0;
                out.add(new Token(ORDER, text.substring(from, i), from));
            } else if ("+-*/%^=()?,:".indexOf(c) >= 0) {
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
            return new Line(List.of(), true, null);
        }
        if (isName(0) && isWord(1, "is") && isWord(2, "made") && isWord(3, "from")) {
            scope();
            return new Line(List.of(), true, null);
        }
        if (isFor()) {
            return forEvery();
        }
        List<Item> items = items();
        end();
        return new Line(items, false, null);
    }

    // ---- for ----

    /** Whether the line starts with a {@code for} that is not a name. It is not one if a {@code :} comes later, or a type and a name if it was not used as one before. */
    private boolean isFor() {
        return isWord(0, "for") && isName(1)
                && (tokens.stream().anyMatch(t -> t.kind() == ':') || isType(1) && !names.containsKey("for"));
    }

    /** Whether a type is there with a name after it. Without one it is a name itself. */
    private boolean isType(int ahead) {
        return isName(ahead) && isName(ahead + 1) && !isWord(ahead + 1, "with") && Members.Type.of(tokens.get(next + ahead).text()) != null;
    }

    private Line forEvery() {
        next++;
        List<Variable> variables = new ArrayList<>();
        Map<String, Given> its = new HashMap<>();
        Members.Type type = null;
        do {
            if (isType(0)) {
                type = Members.Type.of(tokens.get(next++).text());
            }
            Token t = tokens.get(next);
            if (t.kind() != NAME) {
                throw unexpected();
            }
            next++;
            if (kind() == NAME && !isWord(0, "with")) {
                throw new Unreadable(t.text() + " is not a type; those are " + Members.Type.all());
            }
            if (type == null) {
                throw new Unreadable("say of what type " + t.text() + " is, as in for any " + t.text());
            }
            if (its.containsKey(t.text())) {
                throw new Unreadable(t.text() + " is there twice before the :");
            }
            Integer value = values.get(t.text());
            int entry = value == null ? ledger.unknown() : value;
            variables.add(new Variable(t.text(), type, entry));
            its.put(t.text(), Given.value(entry, t.text()));
        } while (take(','));
        Typed rest = new Typed(text, tokens, ledger, names, all, owner, macros, scopes, its, signs, turns, byMacro, isFunction, count);
        rest.next = next;
        List<Item> with = List.of();
        if (rest.isWord(0, "with")) {
            rest.next++;
            with = rest.items();
            if (with.stream().anyMatch(Item::isAlone)) {
                throw new Unreadable("everything after with has to have an =, !=, < or is; what it is for comes before with");
            }
            if (with.stream().anyMatch(Item::asks)) {
                throw new Unreadable("what comes after with is a condition and cannot ask; put the ? after the :");
            }
        }
        if (!rest.take(':')) {
            throw rest.kind() == END ? new Unreadable("a : is missing, with what is so after it") : rest.unexpected();
        }
        List<Item> items = rest.items();
        rest.end();
        if (items.stream().anyMatch(Item::isAlone)) {
            throw new Unreadable("everything after the : has to have an =, !=, < or is");
        }
        long asks = items.stream().filter(Item::asks).count();
        if (asks > 0 && asks < items.size()) {
            throw new Unreadable("some of it asks and some of it says");
        }
        return new Line(items, false, new Head(List.copyOf(variables), List.copyOf(with)));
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
                String name = tokens.get(next).text();
                long before = own();
                List<Item> said = call();
                boolean asks = take('?');
                if (asks && own() > before) {
                    throw new Unreadable(name + " has names of its own, which are new every time, so it cannot be asked about");
                }
                said.forEach(i -> out.add(asks ? new Item(i.sides(), i.texts(), i.signs(), true, i.text(), true, i.member()) : i));
            } else {
                int from = next;
                List<Integer> sides = new ArrayList<>(List.of(sum()));
                List<String> texts = new ArrayList<>(List.of(written(from)));
                List<Sign> signs = new ArrayList<>();
                boolean asks = false;
                if (isMember()) {
                    asks = tokens.get(next + 1).kind() == '?';
                    Member member = member();
                    out.add(new Item(List.copyOf(sides), List.copyOf(texts), List.of(), asks, written(from), byMacro, member));
                    continue;
                }
                while (isSign(kind())) {
                    Token t = tokens.get(next++);
                    Sign sign = sign(t);
                    boolean ask = t.text().endsWith("?");
                    if (!signs.isEmpty()) {
                        Sign alone = sign.isAlone() ? sign : signs.stream().filter(Sign::isAlone).findFirst().orElse(null);
                        if (alone != null) {
                            String its = alone == Sign.DIFFERS ? "a !=" : alone == Sign.TOGETHER ? "an &" : "a !&";
                            throw new Unreadable(its + (asks || ask ? "?" : "") + " stands between two things only; use commas for more");
                        }
                        if (ask != asks) {
                            throw new Unreadable("= says and =? asks; use a comma to do both kinds of thing apart");
                        }
                        if (sign.isUp() && signs.stream().anyMatch(Sign::isDown) || sign.isDown() && signs.stream().anyMatch(Sign::isUp)) {
                            throw new Unreadable("< and > cannot both be in one row; use commas for more");
                        }
                    }
                    asks = ask;
                    signs.add(sign);
                    int side = next;
                    sides.add(sum());
                    texts.add(written(side));
                }
                out.add(new Item(List.copyOf(sides), List.copyOf(texts), List.copyOf(signs), asks, written(from), byMacro, null));
                if (isMember()) {
                    throw new Unreadable("only one thing can be in a scope or of a type; use commas for more");
                }
            }
        } while (take(','));
        return out;
    }

    // ---- scopes and types ----

    private boolean isName(int ahead) {
        return next + ahead < tokens.size() && tokens.get(next + ahead).kind() == NAME;
    }

    private boolean isWord(int ahead, String word) {
        return isName(ahead) && tokens.get(next + ahead).text().equals(word);
    }

    /**
     * Whether {@code is} or {@code in} is next and not a name. It is not if a {@code ?} comes after it, or a type or a scope and nothing more but a {@code ,} or a {@code :}. If neither
     * is known by that name it is still not one, unless it was used as one before.
     */
    private boolean isMember() {
        if (kind() == NOT_MEMBER) {
            return true;
        }
        boolean is = isWord(0, "is");
        if (!is && !isWord(0, "in")) {
            return false;
        }
        if (tokens.get(next + 1).kind() == '?') {
            return true;
        }
        if (!isName(1) || "?,:".indexOf(tokens.get(next + 2).kind()) < 0 && tokens.get(next + 2).kind() != END) {
            return false;
        }
        String word = tokens.get(next).text();
        String name = tokens.get(next + 1).text();
        return scopes.containsKey(name) || is && Members.Type.of(name) != null || !names.containsKey(word) && !given.containsKey(word);
    }

    /** What something is said or asked to be in, or to be. */
    private Member member() {
        Token word = tokens.get(next++);
        boolean isType = word.text().endsWith("is");
        String example = isType ? "n " + word.text() + "? whole" : "x " + word.text() + "? F";
        take('?');
        if (kind() != NAME) {
            throw new Unreadable("after " + word.text() + (isType ? " comes a type: " + Members.Type.all() : " comes the name of a scope"));
        }
        String name = tokens.get(next++).text();
        if (kind() == '?') {
            throw new Unreadable("to ask, write the ? right after " + word.text() + ", as in " + example);
        }
        Members.Type type = isType ? Members.Type.of(name) : null;
        if (isType && type == null) {
            throw new Unreadable(scopes.containsKey(name) ? name + " is a scope and not a type; write in for is" : name + " is not a type; those are " + Members.Type.all());
        }
        if (!isType && !scopes.containsKey(name)) {
            throw new Unreadable(Members.Type.of(name) != null ? name + " is a type and not a scope; write is for in"
                    : name + " is not a scope; to make one, write " + name + " is made from and the things, with commas between them");
        }
        return new Member(name, type, word.kind() == NAME);
    }

    private void scope() {
        String name = tokens.get(next).text();
        if (scopes.containsKey(name) || macros.containsKey(name)) {
            throw new Unreadable(name + " is already defined");
        }
        if (names.containsKey(name)) {
            throw new Unreadable(name + " is already a value, so it cannot be a scope too");
        }
        next += 4;
        List<Integer> from = new ArrayList<>();
        // It is in the list first, so that it is not taken for a value in what it is made from.
        scopes.put(name, new Scopes.Scope(text.strip(), List.of()));
        do {
            from.add(sum());
        } while (take(','));
        end();
        scopes.put(name, new Scopes.Scope(text.strip(), List.copyOf(from)));
    }

    /** How many names there are that are a macro's own. */
    private long own() {
        return all.keySet().stream().filter(n -> n.charAt(0) == MACRO).count();
    }

    private static boolean isSign(char kind) {
        return kind == '=' || kind == DIFFERS || kind == ASK_SAME || kind == ASK_DIFFERS || kind == ORDER || kind == FACES;
    }

    private static Sign sign(Token t) {
        return switch (t.text().replace("?", "")) {
            case "=" -> Sign.SAME;
            case "!=" -> Sign.DIFFERS;
            case "<" -> Sign.BELOW;
            case "<=" -> Sign.AT_MOST;
            case ">" -> Sign.ABOVE;
            case "&" -> Sign.TOGETHER;
            case "!&" -> Sign.NOT_TOGETHER;
            default -> Sign.AT_LEAST;
        };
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
                boolean one = ONE_NAME.matcher(is.text()).matches() || DIGITS.matcher(is.text()).matches() && !beside;
                out.append(one ? is.text() : "(" + is.text() + ")");
            }
            out.append(text, end, tokens.get(k + 1).at());
        }
        return out.toString().strip();
    }

    // ---- macros ----

    /** Whether a {@code :} comes after a macro or a function and its brackets. */
    private boolean defines() {
        if (kind() != MACRO && !calls()) {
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
        boolean function = kind() == NAME;
        String name = tokens.get(next++).text();
        if (macros.containsKey(name) || scopes.containsKey(name)) {
            throw new Unreadable(name + " is already defined");
        }
        if (function && names.containsKey(name)) {
            throw new Unreadable(name + " is already a value, so it cannot be a function too");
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
                parameters.add(new Parameter(t.text(), !function && take('=') ? otherwise() : null));
            } while (take(','));
            close();
        }
        if (!take(':')) {
            throw unexpected();
        }
        if (function && parameters.isEmpty()) {
            throw new Unreadable("a function needs a parameter, as in " + name + "(x): x^2");
        }
        List<Shape> shapes = new ArrayList<>();
        Macro macro = new Macro(text.strip(), List.copyOf(parameters), List.copyOf(tokens.subList(next, tokens.size())), function, shapes);
        // It is tried where it leaves nothing behind. It is not in the list yet, so it cannot call itself.
        Ledger aside = new Ledger();
        Map<String, Given> given = new HashMap<>();
        for (Parameter p : parameters) {
            Shape shape = new Shape.Open();
            if (p.otherwise() != null) {
                shape = new Typed(text, p.otherwise(), aside, new HashMap<>(), new HashMap<>(), name, macros, scopes, given, new HashSet<>(), new Turns(aside), true, false, count)
                        .whole().shape();
            }
            shapes.add(shape);
            given.put(p.name(), new Given(aside.unknown(), p.name(), null, shape));
        }
        Typed body = new Typed(text, macro.body(), aside, new HashMap<>(), new HashMap<>(), name, macros, scopes, given, new HashSet<>(), new Turns(aside), true, function, count);
        if (function) {
            body.sum();
            if (isSign(body.kind()) || body.isMember()) {
                throw new Unreadable("a function is a value and says nothing; a name with a $ is for what says something");
            }
            body.end();
            macros.put(name, macro);
            return;
        }
        List<Item> items = body.items();
        if (items.stream().anyMatch(Item::asks)) {
            throw new Unreadable("a macro says things and cannot ask; put the ? after it where it is used");
        }
        if (items.stream().anyMatch(Item::isAlone)) {
            throw new Unreadable("everything in a macro has to have an =, != or <");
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
                arguments.add(argument());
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
            if (k >= arguments.size()) {
                // It was tried with what those before it could be, so check them first.
                fits(name, macro, arguments);
                // Any other name in a default is one where the macro is used.
                Map<String, Given> here = new HashMap<>(given);
                here.putAll(with);
                arguments.add(inside(macro, p.otherwise(), here, null).whole());
            }
            with.put(p.name(), arguments.get(k));
        }
        fits(name, macro, arguments);
        return inside(macro, macro.body(), with, name).items();
    }

    /** Whether there is a name here with a bracket right after it, and no space between them. */
    private boolean calls() {
        Token t = tokens.get(next);
        return t.kind() == NAME && tokens.get(next + 1).kind() == '(' && tokens.get(next + 1).at() == t.at() + t.text().length();
    }

    /** Something to call with. A name alone may be that of a function. */
    private Given argument() {
        int from = next;
        Token t = tokens.get(next);
        char after = t.kind() == NAME ? tokens.get(next + 1).kind() : END;
        // In a default there is nothing after it.
        if (t.kind() == NAME && (after == ',' || after == ')' || after == END)) {
            Given known = given.get(t.text());
            if (known != null) {
                next++;
                return new Given(known.entry(), written(from), known.function(), known.shape());
            }
            if (macros.containsKey(t.text())) {
                next++;
                return new Given(-1, t.text(), t.text(), new Shape.Function(Shape.copy(macros.get(t.text()).shapes())));
            }
        }
        int entry = sum();
        return Given.value(entry, written(from));
    }

    /** Checks that what a macro or a function is called with, as far as there is any, can be used as its parameters are. */
    private static void fits(String name, Macro macro, List<Given> arguments) {
        List<Shape> needs = Shape.copy(macro.shapes());
        for (int k = 0; k < arguments.size(); k++) {
            Given is = arguments.get(k);
            Shape need = needs.get(k).found();
            Shape has = is.shape().found();
            if (joins(is.text(), need, has)) {
                continue;
            }
            String why = name + " needs ";
            String place = " for " + macro.parameters().get(k).name() + ", and " + is.text();
            if (need instanceof Shape.Function f && has instanceof Shape.Function g && f.takes().size() == g.takes().size()) {
                why += "a " + need.text() + place + " is a " + has.text();
            } else if (need instanceof Shape.Function f) {
                why += "a function of " + many(f.takes().size()) + place + (has instanceof Shape.Function g ? " takes " + g.takes().size() : " is not a function");
            } else {
                why += "a value" + place + " is a function";
            }
            throw new Unreadable(why);
        }
    }

    private static boolean joins(String name, Shape a, Shape b) {
        try {
            return Shape.join(a, b);
        } catch (Shape.Endless e) {
            throw new Unreadable(name + " would have to take itself, and that never ends");
        }
    }

    private static String many(int n) {
        return n == 1 ? "1 argument" : n + " arguments";
    }

    /** What a parameter gives, while it is not known which function it is. This says that it is one. */
    private int calledOpen(String name, Given is, List<Given> arguments) {
        Shape before = is.shape().found();
        if (!joins(name, before, new Shape.Function(arguments.stream().map(Given::shape).toList()))) {
            if (!(before instanceof Shape.Function f)) {
                throw new Unreadable(name + " is used both as a function and as a value");
            }
            throw new Unreadable(f.takes().size() == arguments.size() ? name + " is called with a value and with a function in the same place, or with functions that take different things"
                    : name + " is called with " + many(f.takes().size()) + " and with " + arguments.size());
        }
        return ledger.unknown();
    }

    /** What a function comes to, written out. Its name was just read, and a bracket is next. */
    private int called(String name) {
        Given is = given.get(name);
        Macro function = macros.get(is == null ? name : is.function());
        if (function == null && is == null) {
            throw new Unreadable(isFunction ? name + " is not a function yet; a function can only use those defined before it, and not itself"
                    : name + " is not a function; to multiply, put a space before the bracket, and to make a function, write " + name + "(x): and what it is");
        }
        take('(');
        if (++count[0] > MAX_ITEMS) {
            throw new Unreadable("it calls functions more than " + MAX_ITEMS + " times");
        }
        deeper();
        List<Given> arguments = new ArrayList<>();
        if (kind() != ')') {
            do {
                arguments.add(argument());
            } while (take(','));
        }
        close();
        depth--;
        if (function == null) {
            return calledOpen(name, is, arguments);
        }
        int needs = function.parameters().size();
        if (arguments.size() != needs) {
            throw new Unreadable(name + " takes " + needs + " and was given " + arguments.size());
        }
        fits(name, function, arguments);
        Map<String, Given> with = new HashMap<>();
        for (int k = 0; k < needs; k++) {
            with.put(function.parameters().get(k).name(), arguments.get(k));
        }
        Typed body = inside(function, function.body(), with, name);
        int out = body.sum();
        body.end();
        return out;
    }

    /** One thing to call with and nothing more. */
    private Given whole() {
        Given out = argument();
        end();
        return out;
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
            } else if (take('%')) {
                int side = signed();
                if (turns.fraction(side).filter(b -> b.signum() <= 0).isPresent()) {
                    throw new Unreadable("what is left over is only known for what is above zero, as in 7 % 2");
                }
                out = turns.rest(out, side);
            } else if (isMember()) {
                return out;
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
                boolean calls = calls();
                next++;
                if (calls) {
                    return called(t.text());
                }
                Given known = given.get(t.text());
                if (known != null) {
                    if (!Shape.join(known.shape(), Shape.VALUE)) {
                        throw new Unreadable(t.text() + " is used both as a function and as a value");
                    }
                    return known.entry();
                }
                if (macros.containsKey(t.text())) {
                    throw new Unreadable(t.text() + " is a function and means nothing by itself yet; give it something, as in " + t.text() + "("
                            + String.join(", ", macros.get(t.text()).parameters().stream().map(Parameter::name).toList())
                            + "), with no space, or give it to something that takes a function");
                }
                if (scopes.containsKey(t.text())) {
                    throw new Unreadable(t.text() + " is a scope and not a value; to ask whether something is in it, write x in? " + t.text());
                }
                if (isFunction) {
                    throw new Unreadable(t.text() + " is not a parameter, and a function can only use its parameters and functions defined before it");
                }
                Integer id = names.get(t.text());
                if (id == null) {
                    id = ledger.unknown();
                    names.put(t.text(), id);
                    if (names != all) {
                        String shown = owner + "." + t.text();
                        while (all.containsKey(shown)) {
                            shown += "'";
                        }
                        all.put(shown, id);
                    }
                }
                return id;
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
            return new Unreadable("to ask, write =?, !=? or <? between two things, is? or in? before a type or a scope, or ? right after a macro");
        }
        return new Unreadable(t.kind() == END ? "something is missing at the end"
                : "'" + t.text() + "' is not expected at place " + (t.at() + 1));
    }
}

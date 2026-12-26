package sibarum.cott.ledger;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * A calculator on the command line. A line with {@code =} says that things are the same, and one without asks what something comes to.
 * {@code =?} asks whether they are the same. {@code !=} says that things differ, and {@code !=?} asks.
 *
 * <p>What was said is kept as typed and written to a new ledger for every line, so a question leaves nothing behind.
 */
public final class Calculator {

    static final String HELP = """
            x = 2 - y          says that two things are the same
            (x + y)^2          asks what something comes to
            x + y =? 2         asks whether two things are the same
            x != 0             says that two things differ, and !=? asks
            2 x y              is 2*x*y, while xy is one name
            x = 1, y = 2       says both
            $C()               says what the macro stands for; $C(j) says it of j
            $C()?              asks whether all of that is so
            $P(a, b = -a): a + b = 0, a b = 1
                               makes a macro, where b is -a if left out

            :list              what was said so far, and what each macro said
            :macros            every macro and what it says
            :undo              takes back the last thing said
            :clear             takes back everything
            :nolaws            uses no laws, only the lines as written; again to go back
            :quit              leaves""";

    static final List<String> BUILT_IN = List.of("$C(a = i, b = -a): a + b = 0, a b = 1",
            "$H(a = i, b = j, c = k): a^2 = -1, b^2 = -1, a b = c, b a = -c",
            "$D(a = e): a^2 = 0, a != 0", "$S(a = h): a^2 = 1, a != 1, a != -1",
            "$I(x = x, D = D, J = J, v = v): D x - x D = 1, D J = 1, J D x = x, D v = 0, v != 0");

    private final List<String> said = new ArrayList<>();
    private boolean laws = true;

    /** A ledger with everything that was said, and what each name is in it. */
    private static final class Book {
        final Ledger ledger = new Ledger();
        final Map<String, Integer> names = new LinkedHashMap<>();
        final Map<String, Typed.Macro> macros = new LinkedHashMap<>();
        final Ordinary ordinary = new Ordinary(ledger, this::name);
        final NoLaws noLaws = new NoLaws(ledger, this::name);
        /** Zeros that stand for a sign. */
        final Set<Integer> signs = new HashSet<>();
        final Turns turns = new Turns(ledger);
        final Readings readings = new Readings(ledger, this::name, signs);

        String name(int id) {
            return names.entrySet().stream().filter(e -> e.getValue() == id).map(Map.Entry::getKey).findFirst().orElse("#" + id);
        }

        Book() {
            BUILT_IN.forEach(this::read);
        }

        Typed.Line read(String text) {
            return Typed.read(text, ledger, names, macros, signs, turns);
        }

        void say(Typed.Line line) {
            for (Typed.Item item : line.items()) {
                if (item.differs()) {
                    ledger.differ(item.sides().getFirst(), item.sides().getLast());
                    continue;
                }
                for (int k = 1; k < item.sides().size(); k++) {
                    ledger.equate(item.sides().get(k - 1), item.sides().get(k));
                }
            }
        }

        /** The names that are not ordinary, in this way. */
        Set<String> notOrdinary(Ordinary.Kind kind) {
            Set<String> out = new LinkedHashSet<>();
            names.forEach((name, id) -> {
                if (ordinary.read(id).kind() == kind) {
                    out.add(name);
                }
            });
            return out;
        }
    }

    private Book book() {
        Book book = new Book();
        said.forEach(s -> book.say(book.read(s)));
        return book;
    }

    /** What to print for a line, which may be nothing. */
    public String enter(String text) {
        String line = text.strip();
        if (line.isEmpty()) {
            return "";
        }
        if (line.startsWith(":")) {
            return command(line);
        }
        try {
            Book book = book();
            Set<String> newBefore = laws ? book.notOrdinary(Ordinary.Kind.NEW) : Set.of();
            Set<String> orderedBefore = laws ? book.notOrdinary(Ordinary.Kind.ORDERED) : Set.of();
            Typed.Line typed = book.read(line);
            if (typed.defines()) {
                said.add(line);
                return "";
            }
            long alone = typed.items().stream().filter(i -> i.sides().size() == 1).count();
            if (alone == typed.items().size()) {
                return String.join("\n", typed.items().stream().map(i -> read(book, i)).toList());
            }
            if (alone > 0) {
                return "cannot read that: some of it has an = or != and some has not";
            }
            long asks = typed.items().stream().filter(Typed.Item::asks).count();
            if (asks > 0 && asks < typed.items().size()) {
                return "cannot read that: some of it asks and some of it says";
            }
            return asks > 0 ? ask(book, typed) : say(book, typed, line, newBefore, orderedBefore);
        } catch (Typed.Unreadable e) {
            return "cannot read that: " + e.getMessage();
        }
    }

    private String command(String line) {
        switch (line) {
            case ":help" -> {
                return HELP;
            }
            case ":list" -> {
                return said.isEmpty() ? "nothing yet" : list();
            }
            case ":macros" -> {
                return String.join("\n", book().macros.values().stream().map(Typed.Macro::text).toList());
            }
            case ":undo" -> {
                return said.isEmpty() ? "nothing to take back" : "took back " + said.removeLast();
            }
            case ":clear" -> {
                said.clear();
                return "";
            }
            case ":nolaws" -> {
                laws = !laws;
                return laws ? "laws hold for ordinary values" : "no laws: only the lines as written";
            }
            default -> {
                return "no such command; :help lists them";
            }
        }
    }

    /** Every line as typed, and under it what the macros in it say. */
    private String list() {
        Book book = new Book();
        List<String> out = new ArrayList<>();
        for (String line : said) {
            out.add(line);
            book.read(line).items().stream().filter(Typed.Item::byMacro).forEach(i -> out.add("  " + i.text()));
        }
        return String.join("\n", out);
    }

    private String say(Book book, Typed.Line typed, String line, Set<String> newBefore, Set<String> orderedBefore) {
        book.say(typed);
        // Lines that make two numbers one do so with or without laws, but laws can find more of them.
        String clash = laws ? book.ordinary.clash() : book.noLaws.clash();
        if (clash != null) {
            return "nothing fits, so this was left out: with what was said before, " + clash;
        }
        said.add(line);
        if (!laws) {
            return "";
        }
        Set<String> isNew = book.notOrdinary(Ordinary.Kind.NEW);
        isNew.removeAll(newBefore);
        Set<String> ordered = book.notOrdinary(Ordinary.Kind.ORDERED);
        ordered.removeAll(orderedBefore);
        List<String> out = new ArrayList<>();
        if (!ordered.isEmpty()) {
            out.add("no ordinary value fits " + String.join(", ", ordered) + ", so the order of * may matter there");
        }
        if (!isNew.isEmpty()) {
            out.add("no ordinary value fits " + String.join(", ", isNew) + ", so the laws are not used there");
        }
        return String.join("\n", out);
    }

    private String ask(Book book, Typed.Line typed) {
        // With a != in it, it is asked whether all of that is so.
        boolean plain = typed.items().stream().noneMatch(Typed.Item::differs);
        boolean depends = false;
        Set<String> when = new LinkedHashSet<>();
        record Pair(int a, int b, boolean same) {}
        List<Pair> pairs = new ArrayList<>();
        for (Typed.Item item : typed.items()) {
            for (int k = 1; k < item.sides().size(); k++) {
                pairs.add(new Pair(item.sides().get(k - 1), item.sides().get(k), !item.differs()));
            }
        }
        for (Pair pair : pairs) {
            int a = pair.a();
            int b = pair.b();
            Answer<Boolean> same = laws ? book.turns.same(a, b).map(s -> Answer.of(Set.of(s))).orElseGet(() -> book.ordinary.same(a, b))
                    : book.noLaws.same(a, b);
            if (same.nothingFits()) {
                return "nothing fits";
            }
            if (same.isSettled() && !same.possible().contains(pair.same())) {
                List<String> only = laws ? book.ordinary.when(a, b) : List.of();
                return (plain ? "different" : "no") + (only.isEmpty() ? "" : ", if " + String.join(" and ", only));
            }
            if (same.unsettled() != null) {
                return "not settled: " + same.unsettled();
            }
            depends |= !same.isSettled();
            if (laws) {
                when.addAll(book.ordinary.when(a, b));
            }
        }
        return depends ? "not settled: they can be the same or different"
                : (plain ? "same" : "yes") + (when.isEmpty() ? "" : ", if " + String.join(" and ", when));
    }

    private String read(Book book, Typed.Item item) {
        if (laws) {
            return read(book, item.sides().getFirst());
        }
        // With no laws, what nothing is said of is only what was typed.
        String shown = book.noLaws.show(item.sides().getFirst());
        return shown.endsWith("has no definition yet") ? item.text() : shown;
    }

    /**
     * A number is read exactly and as a decimal ({@link Readings}). What is said by names is read by {@link Ordinary}, unless that would lose a
     * zero, and so is everything whose order matters.
     */
    private static String read(Book book, int x) {
        Optional<String> turned = book.turns.show(x, book.readings);
        if (turned.isPresent()) {
            return turned.get();
        }
        Ordinary.Found found = book.ordinary.solve(x);
        String when = found.when().isEmpty() ? "" : ", if " + String.join(" and ", found.when());
        boolean byNames = found.kind() == Ordinary.Kind.TERMS && book.readings.isPlain(x);
        if (!byNames && found.kind() != Ordinary.Kind.ORDERED && found.kind() != Ordinary.Kind.NOTHING) {
            Answer<Readings.Reading> read = book.readings.read(x);
            if (read.unsettled() == null && !read.nothingFits()
                    && !(found.kind() == Ordinary.Kind.NUMBERS && book.readings.isNamed(x))) {
                return book.readings.show(x) + when;
            }
        }
        if (found.kind() == Ordinary.Kind.NUMBERS && found.values().size() == 1 && found.values().getFirst().matches("-?\\d+/\\d+")) {
            String[] parts = found.values().getFirst().split("/");
            return Readings.number(new Rational(new BigInteger(parts[0]), new BigInteger(parts[1]))) + when;
        }
        return found.toString();
    }

    public static void main(String[] args) throws IOException {
        Calculator calculator = new Calculator();
        if (args.length > 0) {
            // Each argument is a line, so what is said in one is known to the next.
            for (String line : args) {
                print(calculator.enter(line));
            }
            return;
        }
        boolean person = System.console() != null && System.console().isTerminal();
        if (person) {
            System.out.println("Type an expression, or :help");
        }
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, System.getProperty("stdin.encoding") == null
                ? java.nio.charset.Charset.defaultCharset() : java.nio.charset.Charset.forName(System.getProperty("stdin.encoding"))));
        while (true) {
            if (person) {
                System.out.print("> ");
                System.out.flush();
            }
            String line = in.readLine();
            if (line == null || line.strip().equals(":quit")) {
                return;
            }
            print(calculator.enter(line));
        }
    }

    private static void print(String text) {
        if (!text.isEmpty()) {
            System.out.println(text);
        }
    }
}

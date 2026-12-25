package sibarum.cott.ledger;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A calculator on the command line. A line with {@code =} says that things are the same, and one without asks what something comes to. With
 * {@code ?} at the end, {@code =} asks too.
 *
 * <p>What was said is kept as typed and written to a new ledger for every line, so a question leaves nothing behind.
 */
public final class Calculator {

    static final String HELP = """
            x = 2 - y          says that two things are the same
            (x + y)^2          asks what something comes to
            x + y = 2 ?        asks whether two things are the same
            2 x y              is 2*x*y, while xy is one name

            :list              what was said so far
            :undo              takes back the last thing said
            :clear             takes back everything
            :nolaws            uses no laws, only the lines as written; again to go back
            :quit              leaves""";

    private final List<String> said = new ArrayList<>();
    private boolean laws = true;

    /** A ledger with everything that was said, and what each name is in it. */
    private static final class Book {
        final Ledger ledger = new Ledger();
        final Map<String, Integer> names = new LinkedHashMap<>();
        final Ordinary ordinary = new Ordinary(ledger, this::name);
        final NoLaws noLaws = new NoLaws(ledger, this::name);

        String name(int id) {
            return names.entrySet().stream().filter(e -> e.getValue() == id).map(Map.Entry::getKey).findFirst().orElse("#" + id);
        }

        void say(Typed.Line line) {
            for (int k = 1; k < line.sides().size(); k++) {
                ledger.equate(line.sides().get(k - 1), line.sides().get(k));
            }
        }

        Set<String> notOrdinary() {
            Set<String> out = new LinkedHashSet<>();
            names.forEach((name, id) -> {
                if (ordinary.read(id).kind() == Ordinary.Kind.NEW) {
                    out.add(name);
                }
            });
            return out;
        }
    }

    private Book book() {
        Book book = new Book();
        said.forEach(s -> book.say(Typed.read(s, book.ledger, book.names)));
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
            Set<String> before = laws ? book.notOrdinary() : Set.of();
            Typed.Line typed = Typed.read(line, book.ledger, book.names);
            if (typed.sides().size() == 1) {
                return laws ? book.ordinary.read(typed.sides().getFirst()).toString() : read(book, typed.sides().getFirst(), line);
            }
            return typed.asks() ? ask(book, typed) : say(book, typed, line, before);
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
                return said.isEmpty() ? "nothing yet" : String.join("\n", said);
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

    private String say(Book book, Typed.Line typed, String line, Set<String> before) {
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
        Set<String> now = book.notOrdinary();
        now.removeAll(before);
        return now.isEmpty() ? "" : "no ordinary value fits " + String.join(", ", now) + ", so the laws are not used there";
    }

    private String ask(Book book, Typed.Line typed) {
        boolean depends = false;
        Set<String> when = new LinkedHashSet<>();
        for (int k = 1; k < typed.sides().size(); k++) {
            int a = typed.sides().get(k - 1);
            int b = typed.sides().get(k);
            Answer<Boolean> same = laws ? book.ordinary.same(a, b) : book.noLaws.same(a, b);
            if (same.nothingFits()) {
                return "nothing fits";
            }
            if (same.isSettled() && !same.possible().contains(true)) {
                List<String> only = laws ? book.ordinary.when(a, b) : List.of();
                return "different" + (only.isEmpty() ? "" : ", if " + String.join(" and ", only));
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
                : "same" + (when.isEmpty() ? "" : ", if " + String.join(" and ", when));
    }

    /** With no laws, what nothing is said of is only what was typed. */
    private static String read(Book book, int id, String line) {
        String shown = book.noLaws.show(id);
        return shown.endsWith("has no definition yet") ? line.replaceAll("\\s*\\?$", "") : shown;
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

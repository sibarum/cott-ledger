package sibarum.cott.ledger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Types a session into the calculator and has {@link Z3} try to break every answer that is about ordinary values. An answer holds if the lines before it cannot
 * be so together with the opposite of the answer. If Z3 finds numbers for both, the answer is wrong.
 *
 * <p>Once the calculator says that no ordinary value fits, only that is checked. What it says later in the session is about other things than numbers.
 */
final class Audit {

    enum Verdict {
        /** No numbers go against the answer. */
        HOLDS,
        /** Numbers were found that go against the answer. */
        WRONG,
        /** Numbers go against the answer, but only where it has 0/0 in it, which can be any number. */
        ZERO_OVER_ZERO,
        /** Lines were taken as if numbers fit them, and none do. */
        MISSED,
        /** The calculator could not settle it, and Z3 can. */
        COULD_SETTLE,
        /** Z3 did not find out in time. */
        UNKNOWN,
        /** Something in it cannot be written for Z3, and what is left does not show that it holds. */
        LOOSE,
        /** Nothing that is asked about has a value, so nothing can go against any answer. */
        EMPTY,
        /** The answer is not of a kind that is checked, or was not understood. */
        SKIPPED
    }

    record Finding(Verdict verdict, List<String> before, String line, String answer, String claim) {

        @Override
        public String toString() {
            return verdict + "  " + claim + "\n    after  " + before + "\n    typed  " + line + "\n    said   " + answer.replace("\n", " | ");
        }
    }

    private static final Pattern NONE_FITS = Pattern.compile("no ordinary value fits (.+), so .*");
    private static final Pattern ONLY_ZERO = Pattern.compile("no ordinary value but 0 fits (.+), so (?:it is|they are) 0;.*");
    private static final Pattern DECIMAL = Pattern.compile("(-?)(\\d+)(?:\\.(\\d+))?(\\.\\.\\.)?");
    private static final List<Pattern> CONDITIONS = List.of(Pattern.compile("(.+?) is not 0(?: and |$)"), Pattern.compile("(.+?) is a real number(?: and |$)"),
            Pattern.compile("(.+?) are real numbers(?: and |$)"), Pattern.compile("(.+?) (?:is|are) ordinary(?: and |$)"));

    private final Z3 z3;
    private final UnaryOperator<String> twist;
    private final List<Finding> findings = new ArrayList<>();
    /** What Z3 said of some lines alone. */
    private final Map<List<Object>, Z3.Told> fits = new HashMap<>();
    /** Once areas are measured ({@link Measured}), the names that the calculator said no ordinary value fits, and {@code null} before. */
    private Set<String> notOrdinary;

    Audit(Z3 z3) {
        this(z3, a -> a);
    }

    /** {@code twist} changes the answers before they are checked, to see whether wrong ones are found. */
    Audit(Z3 z3, UnaryOperator<String> twist) {
        this.z3 = z3;
        this.twist = twist;
    }

    private final Map<List<Object>, Boolean> hasValue = new HashMap<>();

    /** One line of a session that was taken, whether numbers were still in question after it, and the names that it left without one. */
    private record Said(String line, boolean ordinary, Set<String> without) {}

    List<Finding> session(List<String> lines) {
        findings.clear();
        Calculator calculator = new Calculator();
        List<Said> said = new ArrayList<>();
        boolean laws = true;
        for (String typed : lines) {
            String line = typed.strip();
            String answer = calculator.enter(line);
            switch (line) {
                case ":undo" -> {
                    if (!said.isEmpty()) {
                        said.removeLast();
                    }
                    continue;
                }
                case ":clear" -> {
                    said.clear();
                    continue;
                }
                case ":nolaws" -> {
                    laws = !laws;
                    continue;
                }
                default -> {
                    if (line.isEmpty() || line.startsWith(":") || answer.startsWith("cannot ")) {
                        continue;
                    }
                }
            }
            notOrdinary = null;
            List<String> before = said.stream().map(Said::line).toList();
            boolean ordinary = laws && (said.isEmpty() || said.getLast().ordinary());
            Lines read = new Lines(before, line);
            boolean says = read.typed.defines() || read.typed.head() == null && read.typed.items().stream().noneMatch(i -> i.asks() || i.isAlone())
                    || read.typed.head() != null && !read.typed.items().getFirst().asks();
            // What a macro has for itself is not reported if no numbers fit it, as in $Pi().
            boolean taken = says && !answer.startsWith(Calculator.REJECTED);
            List<String> with = new ArrayList<>(before);
            with.add(line);
            boolean hidden = ordinary && taken && !read.typed.defines() && read.typed.head() == null && read.hasOwn() && fits(with) != Z3.Told.POSSIBLE;
            boolean none = answer.lines().anyMatch(a -> NONE_FITS.matcher(a).matches());
            if (taken) {
                said.add(new Said(line, ordinary && !none && !hidden, without(answer)));
            }
            if (read.typed.defines() || says && read.typed.head() != null) {
                continue;
            }
            if (laws && (!ordinary || hidden)) {
                notOrdinary = new HashSet<>();
                said.forEach(s -> notOrdinary.addAll(s.without()));
                if (new Lines(taken ? with : before, null).measured.isEmpty()) {
                    notOrdinary = null;
                }
            }
            if (notOrdinary != null) {
                measured(before, line, answer, says, taken, none);
            } else if (!ordinary || hidden) {
                add(Verdict.SKIPPED, before, line, answer, hidden ? "names that a macro has for itself" : laws ? "about more than numbers" : "without the laws");
            } else if (says) {
                said(before, line, answer, taken, none);
            } else {
                asked(before, line, twist.apply(answer));
            }
        }
        return List.copyOf(findings);
    }

    private static Set<String> without(String answer) {
        Set<String> out = new HashSet<>();
        for (String a : answer.lines().toList()) {
            Matcher m = NONE_FITS.matcher(a);
            if (m.matches()) {
                out.addAll(List.of(m.group(1).split("\\W+")));
            }
        }
        return out;
    }

    /** After lines that no numbers fit, but which say what areas are. What is about numbers is checked, with bounds for each area. */
    private void measured(List<String> before, String line, String answer, boolean says, boolean taken, boolean none) {
        Lines read = new Lines(before, line);
        if (!says) {
            asked(before, line, twist.apply(answer));
        } else if (none || read.typed.items().stream().noneMatch(read::isNumbers)) {
            add(Verdict.SKIPPED, before, line, answer, "about more than numbers");
        } else {
            said(before, line, answer, taken, false);
        }
    }

    private void add(Verdict v, List<String> before, String line, String answer, String claim) {
        findings.add(new Finding(v, before, line, answer, claim));
    }

    // ---- lines that say something ----

    private void said(List<String> before, String line, String answer, boolean taken, boolean none) {
        List<String> with = new ArrayList<>(before);
        with.add(line);
        if (!taken || none) {
            check(before, line, answer, taken ? "no numbers fit" : "it does not fit", lines -> "true", true);
            return;
        }
        Z3.Told told = fits(with);
        Lines read = new Lines(with, null);
        read.write();
        add(told == Z3.Told.IMPOSSIBLE ? Verdict.MISSED : told == Z3.Told.UNKNOWN ? Verdict.UNKNOWN : read.smt.isLoose() ? Verdict.LOOSE : Verdict.HOLDS,
                before, line, answer, "numbers fit it");
        for (String a : answer.lines().toList()) {
            Matcher m = ONLY_ZERO.matcher(a);
            if (m.matches()) {
                for (String name : m.group(1).split(", ")) {
                    check(with, null, answer, name + " is 0", lines -> Smt.not(lines.smt.same(lines.value(name), lines.value("0"))), true);
                }
            }
        }
    }

    // ---- questions ----

    private void asked(List<String> before, String line, String answer) {
        Lines read = new Lines(before, line);
        if (read.typed.items().stream().allMatch(Typed.Item::isAlone)) {
            List<String> answers = answer.lines().toList();
            if (answers.size() != read.typed.items().size()) {
                add(Verdict.SKIPPED, before, line, answer, "not one answer for each");
                return;
            }
            for (int k = 0; k < answers.size(); k++) {
                value(before, line, answers.get(k), k);
            }
            return;
        }
        String is = answer.contains(", if ") ? answer.substring(0, answer.indexOf(", if ")) : answer;
        String when = answer.contains(", if ") ? answer.substring(answer.indexOf(", if ") + 5) : "";
        if (is.startsWith("no, as with ")) {
            // The names at the head of the for, and what each of them is.
            List<String> values = List.of(is.substring("no, as with ".length()).split(", (?=\\w+ = )"));
            witness(before, line, answer, values);
        } else if (is.equals("same") || is.equals("yes") || is.startsWith("yes, by induction")) {
            check(before, line, answer, "it is so", lines -> Smt.and(lines.when(when), Smt.not(lines.asked())), true);
        } else if (is.equals("different") || is.equals("no") || is.startsWith("no order")) {
            check(before, line, answer, "it is not so", lines -> Smt.and(lines.when(when), lines.asked()), true);
        } else if (is.equals("nothing fits")) {
            check(before, line, answer, "nothing fits", lines -> {
                lines.asked();
                return "true";
            }, true);
        } else if (is.startsWith("not settled")) {
            Verdict so = check(before, line, answer, "it could say yes", lines -> Smt.not(lines.asked()), false);
            Verdict not = so == Verdict.HOLDS ? null : check(before, line, answer, "it could say no", Lines::asked, false);
            if (so != Verdict.HOLDS && not != Verdict.HOLDS) {
                boolean unknown = so == Verdict.UNKNOWN || not == Verdict.UNKNOWN;
                add(so == Verdict.SKIPPED ? Verdict.SKIPPED : unknown ? Verdict.UNKNOWN : so == Verdict.LOOSE || not == Verdict.LOOSE ? Verdict.LOOSE : Verdict.HOLDS,
                        before, line, answer, "it is open");
            }
        } else {
            add(Verdict.SKIPPED, before, line, answer, "answer not understood");
        }
    }

    /** That the thing in this place comes to one of the numbers given for it, and that each is about what decimal is given for it. */
    private void value(List<String> before, String line, String answer, int place) {
        int at = answer.indexOf(", if ");
        String when = at < 0 ? "" : answer.substring(at + 5);
        String is = at < 0 ? answer : answer.substring(0, at);
        if (is.startsWith("not settled") || is.startsWith("any")) {
            add(Verdict.SKIPPED, before, line, answer, "no value given");
            return;
        }
        if (is.equals("nothing fits")) {
            check(before, line, answer, "nothing fits", lines -> {
                lines.of(lines.typed.items().get(place).sides().getFirst());
                return "true";
            }, true);
            return;
        }
        // An unknown can stand there by its name with every number that fits it.
        Map<String, List<String>> values = new LinkedHashMap<>();
        for (String one : is.split(" or ")) {
            String[] parts = one.split(" {2}~ {2}");
            values.computeIfAbsent(parts[0], _ -> new ArrayList<>()).add(parts.length > 1 ? parts[1] : "");
        }
        check(before, line, answer, "it is one of these", lines -> {
            Smt.Two a = lines.of(lines.typed.items().get(place).sides().getFirst());
            List<String> parts = new ArrayList<>(List.of(lines.when(when)));
            values.keySet().forEach(v -> parts.add(Smt.not(lines.smt.same(a, lines.value(v)))));
            return Smt.and(parts.toArray(String[]::new));
        }, true);
        values.forEach((v, about) -> {
            if (about.stream().allMatch(d -> DECIMAL.matcher(d).matches())) {
                check(before, line, answer, v + " is about " + String.join(" or ", about), lines -> {
                    Smt.Two a = lines.value(v);
                    List<String> parts = new ArrayList<>(List.of(lines.when(when)));
                    for (String d : about) {
                        Matcher m = DECIMAL.matcher(d);
                        m.matches();
                        parts.add(Smt.not(about(lines.smt, a, m)));
                    }
                    return Smt.and(parts.toArray(String[]::new));
                }, true);
            }
        });
    }

    private static String about(Smt smt, Smt.Two a, Matcher m) {
        String digits = m.group(3) == null ? "" : m.group(3);
        Rational unit = Rational.ONE.over(new Rational(java.math.BigInteger.TEN.pow(digits.length()), java.math.BigInteger.ONE));
        Rational low = new Rational(new java.math.BigInteger(m.group(2) + digits), java.math.BigInteger.ONE).times(unit);
        String size = m.group(1).isEmpty() ? a.re() : "(- " + a.re() + ")";
        // Without dots after it, it is exact.
        String near = m.group(4) == null ? "(= " + size + " " + Smt.text(low) + ")"
                : "(and (>= " + size + " " + Smt.text(low) + ") (<= " + size + " " + Smt.text(low.plus(unit)) + "))";
        return Smt.and(smt.isReal(a), near);
    }

    // ---- Z3 ----

    /** What there is to say against an answer. It is only called once everything said before is written. */
    private interface Against {
        String write(Lines lines);
    }

    /** Whether the lines before go together with what is said against the answer. With {@code add} that is kept as a finding, and without it only if it is not possible. */
    private Verdict check(List<String> before, String line, String answer, String claim, Against against, boolean add) {
        Verdict v;
        try {
            Lines lines = new Lines(before, line);
            boolean says = line != null && lines.typed.items().stream().noneMatch(i -> i.asks() || i.isAlone());
            lines.write();
            if (says) {
                lines.say(lines.typed.items());
            }
            lines.smt.say(against.write(lines));
            Z3.Told told = z3.ask(lines.smt);
            v = told == Z3.Told.UNKNOWN ? Verdict.UNKNOWN : told == Z3.Told.IMPOSSIBLE ? Verdict.HOLDS : lines.smt.isLoose() ? Verdict.LOOSE : Verdict.WRONG;
            if (v == Verdict.WRONG && lines.smt.areas() > 0 && !isWrong(before, line, says, against, lines.smt)) {
                v = Verdict.LOOSE;
            }
            if (v == Verdict.WRONG) {
                lines.smt.divideByNoZero();
                Z3.Told then = z3.ask(lines.smt);
                v = then == Z3.Told.IMPOSSIBLE ? Verdict.ZERO_OVER_ZERO : v;
            } else if (v == Verdict.HOLDS && line != null && !says && !claim.equals("nothing fits") && !hasValue(before, line)) {
                v = Verdict.EMPTY;
            }
            if (v == Verdict.HOLDS && fits(before) != Z3.Told.POSSIBLE) {
                claim += " (not known that numbers fit the lines before)";
            }
        } catch (Typed.Unreadable e) {
            v = Verdict.SKIPPED;
            claim += " (" + e.getMessage() + ")";
        }
        if (add) {
            add(v, before, line == null ? before.getLast() : line, answer, claim);
        } else if (v == Verdict.HOLDS) {
            // Nothing is settled by lines that nothing fits.
            add(fits(before) == Z3.Told.IMPOSSIBLE ? Verdict.SKIPPED : Verdict.COULD_SETTLE, before, line, answer, claim);
        }
        return v;
    }

    /**
     * Whether an answer is wrong wherever the areas are between their bounds. If the answer is that something does not fit, numbers for it have to be found with
     * the one area at either end.
     */
    private boolean isWrong(List<String> before, String line, boolean says, Against against, Smt found) {
        Lines lines = new Lines(before, line);
        lines.write();
        if (says) {
            lines.say(lines.typed.items());
        }
        String opposite = against.write(lines);
        if (opposite.equals("true")) {
            return found.areas() == 1 && z3.ask(found.text() + "(assert " + found.end(true) + ")\n") == Z3.Told.POSSIBLE
                    && z3.ask(found.text() + "(assert " + found.end(false) + ")\n") == Z3.Told.POSSIBLE;
        }
        lines.smt.say(Smt.not(opposite));
        return z3.ask(lines.smt) == Z3.Told.IMPOSSIBLE && fits(before) == Z3.Told.POSSIBLE;
    }

    /** That it is not so for some values. */
    private void witness(List<String> before, String line, String answer, List<String> values) {
        try {
            Lines lines = new Lines(before, line);
            lines.write();
            for (String v : values) {
                String[] parts = v.split(" = ", 2);
                Integer it = lines.typed.head().variables().stream().filter(x -> x.name().equals(parts[0])).map(Typed.Variable::entry).findFirst().orElse(null);
                if (it == null || parts.length < 2) {
                    add(Verdict.SKIPPED, before, line, answer, "answer not understood");
                    return;
                }
                lines.smt.say(lines.smt.same(lines.smt.of(it), lines.value(parts[1])));
            }
            lines.smt.say(Smt.not(lines.asked()));
            Z3.Told told = z3.ask(lines.smt);
            add(told == Z3.Told.UNKNOWN ? Verdict.UNKNOWN : told == Z3.Told.IMPOSSIBLE ? Verdict.WRONG : lines.smt.isLoose() ? Verdict.LOOSE : Verdict.HOLDS,
                    before, line, answer, "it fails there");
        } catch (Typed.Unreadable e) {
            add(Verdict.SKIPPED, before, line, answer, e.getMessage());
        }
    }

    /** Whether there are numbers for everything in a question at once. */
    private boolean hasValue(List<String> before, String line) {
        return hasValue.computeIfAbsent(List.of(before, line, notOrdinary != null), _ -> {
            Lines lines = new Lines(before, line);
            lines.write();
            lines.typed.items().forEach(i -> i.sides().forEach(lines::of));
            return z3.ask(lines.smt) != Z3.Told.IMPOSSIBLE;
        });
    }

    private Z3.Told fits(List<String> said) {
        return fits.computeIfAbsent(List.of(List.copyOf(said), notOrdinary != null), _ -> {
            Lines lines = new Lines(said, null);
            lines.write();
            return z3.ask(lines.smt);
        });
    }

    /** Lines read into a ledger that is only for this, and the last one, which was not said yet. */
    private final class Lines {

        final Ledger ledger = new Ledger();
        final Typed.Line typed;
        final Smt smt;
        /** {@code null} while there are only numbers. */
        final Measured measured;
        private final Map<String, Integer> names = new LinkedHashMap<>();
        private final Map<String, Typed.Macro> macros = new LinkedHashMap<>();
        private final Map<String, Scopes.Scope> scopes = new LinkedHashMap<>();
        private final Turns turns = new Turns(ledger);
        private final List<Typed.Item> said = new ArrayList<>();

        Lines(List<String> before, String line) {
            Calculator.BUILT_IN.forEach(this::read);
            before.forEach(s -> said.addAll(read(s).items()));
            typed = line == null ? null : read(line);
            Set<Integer> real = new HashSet<>();
            List<Typed.Item> all = new ArrayList<>(said);
            if (typed != null && typed.head() != null) {
                all.addAll(typed.head().with());
                typed.head().variables().stream().filter(v -> v.type() == Members.Type.WHOLE || v.type() == Members.Type.FRACTION).forEach(v -> real.add(v.entry()));
            }
            for (Typed.Item item : all) {
                if (item.signs().stream().anyMatch(s -> s.isUp() || s.isDown())
                        || item.member() != null && item.member().is() && (item.member().type() == Members.Type.WHOLE || item.member().type() == Members.Type.FRACTION)) {
                    real.addAll(item.sides());
                }
            }
            Set<Integer> whole = new HashSet<>();
            if (typed != null && typed.head() != null) {
                typed.head().variables().stream().filter(v -> v.type() == Members.Type.WHOLE).forEach(v -> whole.add(v.entry()));
            }
            for (Typed.Item item : all) {
                if (item.member() != null && item.member().is() && item.member().type() == Members.Type.WHOLE) {
                    whole.add(item.sides().getFirst());
                }
                for (int k = 1; k < item.sides().size(); k++) {
                    if (item.signs().get(k - 1) == Typed.Sign.SAME) {
                        leavesWhole(item.sides().get(k - 1), item.sides().get(k), whole);
                        leavesWhole(item.sides().get(k), item.sides().get(k - 1), whole);
                    }
                }
            }
            List<Typed.Item> about = new ArrayList<>(said);
            if (typed != null && typed.head() == null) {
                typed.items().stream().filter(i -> !i.asks() && !i.isAlone()).forEach(about::add);
            }
            measured = notOrdinary == null ? null : new Measured(ledger, about, names.entrySet().stream().filter(n -> notOrdinary.contains(n.getKey()))
                    .map(Map.Entry::getValue).collect(Collectors.toSet()));
            smt = new Smt(ledger, real, whole, measured, z3);
        }

        Smt.Two of(int id) {
            isNumber(id);
            return smt.of(id);
        }

        private void isNumber(int id) {
            if (measured != null && !measured.isNumber(id)) {
                throw new Typed.Unreadable("about more than numbers");
            }
        }

        boolean isNumbers(Typed.Item item) {
            return measured == null || item.sides().stream().allMatch(measured::isNumber);
        }

        /** If a whole number is left after taking away a whole number so often, it was whole. */
        private void leavesWhole(int rest, int number, Set<Integer> whole) {
            ledger.rests().stream().filter(r -> r.rest() == rest && isWhole(r.side()) && isWhole(number)).forEach(r -> whole.add(r.total()));
        }

        private boolean isWhole(int id) {
            return ledger.entry(id) instanceof Entry.Whole;
        }

        /** Whether a macro has names for itself here. */
        boolean hasOwn() {
            return names.keySet().stream().anyMatch(n -> n.contains("."));
        }

        private Typed.Line read(String text) {
            return Typed.read(text, ledger, names, macros, scopes, new HashSet<>(), turns);
        }

        /** Everything said before, and what comes before the {@code :} of a {@code for}. */
        void write() {
            // Nothing is said of the names in the others anywhere, so what is left out is not missed.
            say(said.stream().filter(this::isNumbers).toList());
            if (typed != null && typed.head() != null) {
                for (Typed.Variable v : typed.head().variables()) {
                    Smt.Two it = smt.of(v.entry());
                    if (v.type() == Members.Type.WHOLE) {
                        smt.say(smt.isWhole(it));
                    } else if (v.type() == Members.Type.FRACTION) {
                        smt.loosen();
                    }
                }
                say(typed.head().with());
            }
        }

        void say(List<Typed.Item> items) {
            items.forEach(i -> smt.say(formula(i)));
        }

        String asked() {
            return Smt.and(typed.items().stream().map(this::formula).toArray(String[]::new));
        }

        private String formula(Typed.Item item) {
            item.sides().forEach(this::isNumber);
            List<String> all = new ArrayList<>();
            if (item.member() != null) {
                Smt.Two it = smt.of(item.sides().getFirst());
                Members.Type type = item.member().type();
                if (type == Members.Type.WHOLE) {
                    all.add(item.member().is() ? smt.isWhole(it) : Smt.not(smt.isWhole(it)));
                } else if (type == Members.Type.ANY || type == Members.Type.ORDINARY) {
                    // Every number is.
                    if (item.asks()) {
                        throw new Typed.Unreadable("not a question for Z3");
                    }
                    all.add(item.member().is() ? "true" : "false");
                } else if (item.asks()) {
                    throw new Typed.Unreadable("not a question for Z3");
                } else {
                    smt.loosen();
                    all.add(type == Members.Type.FRACTION && item.member().is() ? smt.isReal(it) : "true");
                }
            }
            for (int k = 1; k < item.sides().size(); k++) {
                all.add(smt.sign(item.sides().get(k - 1), item.sides().get(k), item.signs().get(k - 1)));
            }
            return Smt.and(all.toArray(String[]::new));
        }

        /** What an answer says, where a name is the one in the head of a {@code for} if there is one. */
        Smt.Two value(String text) {
            Map<String, Integer> known = new HashMap<>(names);
            if (typed != null && typed.head() != null) {
                typed.head().variables().forEach(v -> known.put(v.name(), v.entry()));
            }
            int before = known.size();
            int from = ledger.size();
            Typed.Line line = Typed.read(text, ledger, known, macros, scopes, new HashSet<>(), turns);
            if (known.size() != before || line.defines() || line.items().size() != 1 || !line.items().getFirst().isAlone()) {
                throw new Typed.Unreadable("'" + text + "' is no value");
            }
            // An answer such as a/b shows by itself that b is not 0.
            for (int id = from; id < ledger.size(); id++) {
                if (ledger.entry(id) instanceof Entry.Completed c && c.op() == Op.MUL && !(ledger.entry(c.side()) instanceof Entry.Whole)) {
                    smt.say(Smt.not(smt.same(of(c.side()), smt.of(ledger.whole(0)))));
                }
            }
            return of(line.items().getFirst().sides().getFirst());
        }

        /** What comes after the {@code if} of an answer. */
        String when(String text) {
            List<String> all = new ArrayList<>();
            String rest = text;
            while (!rest.isEmpty()) {
                int kind = -1;
                int end = Integer.MAX_VALUE;
                String of = null;
                for (int k = 0; k < CONDITIONS.size(); k++) {
                    Matcher m = CONDITIONS.get(k).matcher(rest);
                    if (m.lookingAt() && m.end() < end) {
                        kind = k;
                        end = m.end();
                        of = m.group(1);
                    }
                }
                if (kind < 0) {
                    throw new Typed.Unreadable("'" + rest + "' is no condition");
                }
                if (kind == 0) {
                    all.add(Smt.not(smt.same(value(of), value("0"))));
                } else if (kind < 3) {
                    for (String one : kind == 1 ? List.of(of) : List.of(of.split(", | and "))) {
                        all.add(smt.isReal(value(one)));
                    }
                }
                rest = rest.substring(end);
            }
            return Smt.and(all.toArray(String[]::new));
        }
    }
}

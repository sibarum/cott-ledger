package sibarum.cott.ledger;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/**
 * A calculator on the command line. A line with {@code =} says that things are the same, and one without asks what something comes to.
 * {@code =?} asks whether they are the same. {@code !=} says that things differ, and {@code !=?} asks. {@code <}, {@code <=}, {@code >} and
 * {@code >=} say what is below or above what, and ask with a {@code ?} after them.
 *
 * <p>What was said is kept as typed and written to a new ledger for every line, so a question leaves nothing behind.
 */
public final class Calculator {

    static final String HELP = """
            x = 2 - y          says that two things are the same
            (x + y)^2          asks what something comes to
            x + y =? 2         asks whether two things are the same
            x != 0             says that two things differ, and !=? asks
            0 < x <= 1         says what is below what, and x <? 1 asks
            2 x y              is 2*x*y, while xy is one name
            x (y + 1)          multiplies, while x(y + 1) calls a function x
            2^x 2^y            is 2^(x + y); an exponent can be anything
            7 % 2              is what is left over, so x % 2 = 0 says that x
                               is even, and x % 1 = 0 that it is whole
            x & y              says that two things face the same general way, less than
                               a quarter turn apart: for real numbers, that they
                               have the same sign; !& says not, and &? and !&? ask
            x = 1, y = 2       says both
            $C()               says what the macro stands for; $C(j) says it of j
            $C()?              asks whether all of that is so
            $Pi()              brings in pi, and $Pi(q) calls it q; :macros
                               lists the others, such as $Phi()
            $K(a, b = -a): a + b = 0, a b = 1
                               makes a macro, where b is -a if left out;
                               other names in it are its own

            for any a, b: a b =? b a
                               asks whether it is so for every a and b; names have
                               a type, and conditions come after with, as in
                               for whole n with n >= 0: 2^n is? whole
            for any a, b: a b = b a
                               says it, as a rule that is used after :nolaws
            f(x, y): x^2 + y   makes a function, and f(3, 4) is then 13
            h(g): g(3)         takes a function, as in h(f)
            F is made from x, r
                               makes a scope: numbers, x, r, and what they add,
                               subtract and multiply to
            y in F             says that something is in it, and in? asks
            n is whole         says of what type something is: whole, fraction,
                               ordinary or any; is? asks
            n !is whole        says that it is not, and !is? asks; so do !in and !in?

            :list              what was said so far, and what each macro said
            :macros            every macro and what it says
            :functions         every function
            :scopes            every scope
            :undo              takes back the last thing said
            :clear             takes back everything
            :nolaws            uses no laws, only the lines as written; again to go back
            :quit              leaves""";

    /** Before the reason why a line that says something was not taken. */
    private static final java.util.regex.Pattern POWER_OF_ZERO = java.util.regex.Pattern.compile("(?<![\\d.])0\\^");

    static final String REJECTED = "Rejected! Reason: ";

    static final List<String> BUILT_IN = List.of("$C(a = i, b = -a): a + b = 0, a b = 1",
            "$H(a = i, b = j, c = k): a^2 = -1, b^2 = -1, a b = c, b a = -c",
            "$Dual(a = eps): a^2 = 0, a != 0", "$Split(a = h): a^2 = 1, a != 1, a != -1",
            "$Phi(p = phi): p^2 = p + 1, p > 0", "$Psi(p = psi): p^2 = p + 1, p < 0",
            "$Slope(m = m, h = h): m (-1)^(1/2) ((-1)^(2h) + 1) = (-1)^(2h) - 1, 0 <= h < 1",
            "$Polar(x = x, y = y, r = r, h = h): r = (x^2 + y^2)^(1/2), x + y (-1)^(1/2) = r (-1)^h, 0 <= h < 2",
            "$Calculus(x = x, D = D, J = J, v = v): D x - x D = 1, D J = 1, J D x = x, D v = 0, v != 0",
            "$Pi(p = pi): $Calculus(), r (1 + x^2) = 1, (1 + x^2) r = 1, r x = x r, u x = u, u v = 1, p = 4 u J r v");

    /** What those come to. They say nothing until they are used, so every book can have the same. */
    private static final Map<String, Typed.Macro> BUILT_IN_READ = new LinkedHashMap<>();

    static {
        Ledger aside = new Ledger();
        BUILT_IN.forEach(text -> Typed.read(text, aside, new HashMap<>(), BUILT_IN_READ, new HashMap<>(), new HashSet<>(), new Turns(aside)));
    }

    private final List<String> said = new ArrayList<>();
    /** Those of the lines said that are rules, and maybe some that were taken back. */
    private final Set<String> rules = new HashSet<>();
    private boolean laws = true;

    /** A ledger with everything that was said, and what each name is in it. */
    private static final class Book {
        final Ledger ledger = new Ledger();
        final Map<String, Integer> names = new LinkedHashMap<>();
        final Map<String, Typed.Macro> macros = new LinkedHashMap<>();
        final Map<String, Scopes.Scope> scopes = new LinkedHashMap<>();
        final Ordinary ordinary = new Ordinary(ledger, this::name);
        final Above above = new Above(ledger, ordinary);
        final Scopes within = new Scopes(ledger, ordinary);
        final NoLaws noLaws = new NoLaws(ledger, this::name);
        /** The names in the head of a {@code for}. */
        final Map<Integer, String> its = new LinkedHashMap<>();
        /** Zeros that stand for a sign. */
        final Set<Integer> signs = new HashSet<>();
        final Turns turns = new Turns(ledger);
        final Members members = new Members(ledger, ordinary, above, within, noLaws);
        final Always always = new Always(ledger, noLaws, members, new Turns(ledger), scopes, this::read);
        final Readings readings = new Readings(ledger, this::name, signs);

        String name(int id) {
            Optional<Ledger.Rest> rest = ledger.rests().stream().filter(r -> r.rest() == id).findFirst();
            if (rest.isPresent()) {
                return ordinary.nameOf(rest.get());
            }
            if (its.containsKey(id)) {
                return its.get(id);
            }
            return names.entrySet().stream().filter(e -> e.getValue() == id).map(Map.Entry::getKey).findFirst().orElse("#" + id);
        }

        Book() {
            macros.putAll(BUILT_IN_READ);
        }

        Typed.Line read(String text) {
            return read(text, Map.of());
        }

        /** With these values for names in the head of a {@code for}. */
        Typed.Line read(String text, Map<String, Integer> values) {
            return Typed.read(text, ledger, names, macros, scopes, signs, turns, values);
        }

        /** Adds a rule. Says whether it can ever be used. */
        boolean always(String text) {
            // It is read aside, so that nothing is said of the names in its head.
            Ledger aside = new Ledger();
            Map<String, Integer> there = new LinkedHashMap<>();
            names.keySet().forEach(n -> there.put(n, aside.unknown()));
            Typed.Line line = Typed.read(text, aside, there, macros, scopes, new HashSet<>(), new Turns(aside));
            Map<Integer, Integer> outside = new LinkedHashMap<>();
            there.forEach((n, id) -> {
                if (!n.startsWith("$")) {
                    outside.put(id, names.computeIfAbsent(n, _ -> ledger.unknown()));
                }
            });
            return always.add(text, aside, line, outside);
        }

        void say(int it, String text, Typed.Member member) {
            members.say(it, text, member);
            if (member.type() == Members.Type.WHOLE && member.is()) {
                ledger.equate(turns.rest(it, ledger.whole(1)), ledger.whole(0));
            }
            if (member.type() == Members.Type.FRACTION && member.is()) {
                // It is a real number.
                ledger.bound(it, it, false);
            }
        }

        void say(List<Typed.Item> items) {
            for (Typed.Item item : items) {
                if (item.member() != null) {
                    say(item.sides().getFirst(), item.text(), item.member());
                }
                for (int k = 1; k < item.sides().size(); k++) {
                    int a = item.sides().get(k - 1);
                    int b = item.sides().get(k);
                    Typed.Sign sign = item.signs().get(k - 1);
                    switch (sign) {
                        case SAME -> ledger.equate(a, b);
                        case DIFFERS -> ledger.differ(a, b);
                        case BELOW, AT_MOST -> ledger.bound(a, b, sign.isStrict());
                        case ABOVE, AT_LEAST -> ledger.bound(b, a, sign.isStrict());
                        case TOGETHER, NOT_TOGETHER -> ledger.face(a, b, sign == Typed.Sign.TOGETHER);
                    }
                }
            }
        }

        /** The names that are not ordinary, in this way. */
        Set<String> notOrdinary(Ordinary.Kind kind) {
            Set<String> out = new LinkedHashSet<>();
            names.forEach((name, id) -> {
                // A name that is a macro's own is not known outside it.
                if (!name.startsWith("$") && ordinary.read(id).kind() == kind) {
                    out.add(name);
                }
            });
            return out;
        }

        /** Whether an entry is ordinary and can only be 0. */
        boolean isZero(int id) {
            if (!ordinary.isOrdinary(id)) {
                return false;
            }
            Ordinary.Found found = ordinary.read(id);
            return found.values().equals(List.of("0")) && found.when().isEmpty();
        }

        /** The names that are ordinary and can only be 0. */
        Set<String> zeros() {
            Set<String> out = new LinkedHashSet<>();
            names.forEach((name, id) -> {
                if (!name.startsWith("$") && isZero(id)) {
                    out.add(name);
                }
            });
            return out;
        }
    }

    private Book book() {
        Book book = new Book();
        said.forEach(s -> say(book, s));
        return book;
    }

    /** Says a line again that was said before. */
    private void say(Book book, String line) {
        if (rules.contains(line)) {
            book.always(line);
        } else {
            book.say(book.read(line).items());
        }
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
            Typed.Line typed = book.read(line);
            if (typed.defines()) {
                said.add(line);
                return "";
            }
            if (typed.head() != null) {
                return typed.items().getFirst().asks() ? askEvery(typed, line) : sayAlways(typed, line);
            }
            long alone = typed.items().stream().filter(Typed.Item::isAlone).count();
            if (alone == typed.items().size() || typed.items().getFirst().asks()) {
                String why = laws ? null : used(book, () -> asked(line));
                if (why != null) {
                    return "nothing fits: " + why;
                }
            }
            if (alone == typed.items().size()) {
                return String.join("\n", typed.items().stream().map(i -> read(book, i)).toList());
            }
            if (alone > 0) {
                return "cannot read that: some of it has an =, !=, < or & and some has not";
            }
            long asks = typed.items().stream().filter(Typed.Item::asks).count();
            if (asks > 0 && asks < typed.items().size()) {
                return "cannot read that: some of it asks and some of it says";
            }
            return asks > 0 ? further(book, ask(book, typed.items(), () -> asked(line)), typed.items()) : say(book, typed, line);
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
                return String.join("\n", book().macros.values().stream().filter(m -> !m.isFunction()).map(Typed.Macro::text).toList());
            }
            case ":functions" -> {
                List<String> all = book().macros.values().stream().filter(Typed.Macro::isFunction).map(Typed.Macro::text).toList();
                return all.isEmpty() ? "nothing yet" : String.join("\n", all);
            }
            case ":scopes" -> {
                List<String> all = book().scopes.values().stream().map(Scopes.Scope::text).toList();
                return all.isEmpty() ? "nothing yet" : String.join("\n", all);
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
            if (rules.contains(line)) {
                continue;
            }
            book.read(line).items().stream().filter(Typed.Item::byMacro).forEach(i -> out.add("  " + i.text()));
        }
        return String.join("\n", out);
    }

    private String say(Book book, Typed.Line typed, String line) {
        book.say(typed.items());
        // Lines that make two numbers one do so with or without laws, but laws can find more of them.
        String clash = laws ? book.ordinary.clash() : book.noLaws.clash();
        if (clash == null && laws) {
            clash = book.above.clash();
        }
        if (clash == null && !laws) {
            clash = used(book, () -> {
                Book again = book();
                again.say(again.read(line).items());
                return again;
            });
        }
        if (clash == null) {
            clash = book.members.clash((x, m, without) -> isMember(book, x, m, without, () -> {
                Book again = book();
                again.say(again.read(line).items());
                return again;
            }));
        }
        if (clash != null) {
            return REJECTED + reason(line, clash);
        }
        if (!laws) {
            said.add(line);
            return "";
        }
        Book before = book();
        said.add(line);
        Set<String> isNew = book.notOrdinary(Ordinary.Kind.NEW);
        isNew.removeAll(before.notOrdinary(Ordinary.Kind.NEW));
        Set<String> ordered = book.notOrdinary(Ordinary.Kind.ORDERED);
        ordered.removeAll(before.notOrdinary(Ordinary.Kind.ORDERED));
        List<String> out = new ArrayList<>();
        if (!ordered.isEmpty()) {
            out.add("no ordinary value fits " + String.join(", ", ordered) + ", so the order of * may matter there");
        }
        if (!isNew.isEmpty()) {
            out.add("no ordinary value fits " + String.join(", ", isNew) + ", so the laws are not used there");
        }
        String none = onlyZero(book, line);
        if (none != null) {
            out.add(none);
        }
        return String.join("\n", out);
    }

    /** Which names the line just said makes 0 without saying so, or {@code null} if there are none. */
    private String onlyZero(Book book, String line) {
        Set<String> zeros = book.zeros();
        if (zeros.isEmpty()) {
            return null;
        }
        Book before = new Book();
        said.subList(0, said.size() - 1).forEach(s -> say(before, s));
        zeros.removeAll(before.zeros());
        // What is said to be the same as numbers that come to 0, as in x = 5 - 5, is no news.
        for (Typed.Item item : before.read(line).items()) {
            for (int k = 0; k < item.sides().size() && item.signs().stream().allMatch(s -> s == Typed.Sign.SAME); k++) {
                if (item.texts().get(k).chars().noneMatch(Character::isLetter) && before.isZero(item.sides().get(k))) {
                    item.sides().forEach(id -> zeros.remove(before.name(id)));
                }
            }
        }
        if (zeros.isEmpty()) {
            return null;
        }
        // Whether it can be said that one is not 0 is not looked into here, as that can take very long to work out.
        return "no ordinary value but 0 fits " + String.join(", ", zeros) + ", so " + (zeros.size() == 1 ? "it is 0" : "they are 0")
                + "; if not meant, try " + zeros.iterator().next() + " != 0";
    }

    /** What is wrong with a line that does not fit: the first thing in it that is not so by what was said before, if there is one. */
    private String reason(String line, String clash) {
        Book before = book();
        for (Typed.Item item : before.read(line).items()) {
            if (item.member() != null) {
                Scopes.Told told = isMember(before, item.sides().getFirst(), item.member(), null, () -> asked(line));
                if (told.isIn().isSettled() && told.when().isEmpty() && !told.isIn().possible().contains(item.member().is())) {
                    Typed.Member m = item.member();
                    return item.texts().getFirst() + " is " + new Typed.Member(m.name(), m.type(), !m.is());
                }
            }
            for (int k = 1; k < item.sides().size() && laws; k++) {
                Typed.Sign sign = item.signs().get(k - 1);
                if (sign == Typed.Sign.SAME && clash.endsWith("the same") || !isWrong(before, item.sides().get(k - 1), item.sides().get(k), sign)) {
                    continue;
                }
                String a = item.texts().get(k - 1);
                String b = item.texts().get(k);
                String none = sign.isUp() || sign.isDown() ? before.above.noOrder(item.sides().get(k - 1), item.sides().get(k), a, b) : null;
                if (none != null) {
                    return a + " and " + b + " have no order, since " + none;
                }
                return switch (sign) {
                    case SAME -> a + " is not " + b;
                    case DIFFERS -> a + " and " + b + " are the same";
                    case BELOW -> a + " is not below " + b + toAsk(a, "<?", b);
                    case AT_MOST -> a + " is not at most " + b + toAsk(a, "<=?", b);
                    case ABOVE -> a + " is not above " + b + toAsk(a, ">?", b);
                    case AT_LEAST -> a + " is not at least " + b + toAsk(a, ">=?", b);
                    case TOGETHER -> a + " and " + b + " do not face the same way" + toAsk(a, "&?", b);
                    case NOT_TOGETHER -> a + " and " + b + " face the same way" + toAsk(a, "!&?", b);
                };
            }
        }
        return clash;
    }

    private static String toAsk(String a, String sign, String b) {
        return " (to ask, write " + a + " " + sign + " " + b + ")";
    }

    /** Whether this is certainly not so, with no condition. */
    private static boolean isWrong(Book book, int a, int b, Typed.Sign sign) {
        if (!book.ordinary.when(a, b).isEmpty()) {
            return false;
        }
        Answer<Boolean> is;
        if (sign.isUp() || sign.isDown() || sign.isFacing()) {
            Above.Told told = told(book, a, b, sign);
            is = told.real().isEmpty() ? told.answer() : Answer.of(Set.of(true, false));
            return is.isSettled() && is.possible().contains(false);
        }
        is = same(book, a, b);
        return is.isSettled() && is.possible().contains(sign != Typed.Sign.SAME);
    }

    /** What {@link Above} says of a sign that it reads. */
    private static Above.Told told(Book book, int a, int b, Typed.Sign sign) {
        return sign.isFacing() ? book.above.isTogether(a, b, sign == Typed.Sign.TOGETHER)
                : book.above.isBelow(sign.isUp() ? a : b, sign.isUp() ? b : a, sign.isStrict());
    }

    /** Whether two entries are the same by the laws. */
    private static Answer<Boolean> same(Book book, int a, int b) {
        Answer<Boolean> same = book.turns.same(a, b).map(s -> Answer.of(Set.of(s))).orElseGet(() -> book.ordinary.same(a, b));
        return same.unsettled() == null && same.possible().size() == 2 ? book.above.same(a, b) : same;
    }

    /** Everything that was said, and a line that was read after it but not said. */
    private Book asked(String line) {
        Book book = book();
        book.read(line);
        return book;
    }

    /**
     * Whether something is of a type or in a scope, whatever {@code member} says of that, leaving out what {@code without} says. {@code again} makes the
     * same book again, to try something in.
     */
    private Scopes.Told isMember(Book book, int x, Typed.Member member, Members.Claim without, Supplier<Book> again) {
        if (member.type() == null) {
            return book.members.isIn(x, member.name(), book.scopes.get(member.name()), laws, without);
        }
        Scopes.Told told = book.members.is(x, member.type(), laws, without);
        if (told.isIn().isSettled() && told.when().isEmpty() || !laws) {
            return told;
        }
        Scopes.Told other = member.type() == Members.Type.ORDINARY
                ? isMember(book, x, new Typed.Member("fraction", Members.Type.FRACTION, true), without, again)
                : member.type() == Members.Type.WHOLE ? isWhole(again.get(), x) : isFraction(again.get(), x);
        // What is not of a smaller type may still be of this one.
        boolean tells = other.isIn().isSettled() && (member.type() == Members.Type.WHOLE || other.isIn().possible().contains(true));
        return tells && (!told.isIn().isSettled() || other.when().isEmpty()) ? other : told;
    }

    /** Whether what is left over when ones are taken away is a fraction, so that all of it is. The book is of no use after this. */
    private static Scopes.Told isFraction(Book aside, int x) {
        Above.Told real = aside.above.isBelow(x, x, false);
        int rest = aside.turns.rest(x, aside.ledger.whole(1));
        if (!real.answer().possible().equals(Set.of(true)) || aside.ordinary.clash() != null || aside.above.clash() != null) {
            return new Scopes.Told(Answer.of(Set.of(true, false)), List.of());
        }
        Scopes.Told told = aside.members.is(rest, Members.Type.FRACTION, true, null);
        Set<String> when = new LinkedHashSet<>(told.when());
        when.addAll(real.real());
        return new Scopes.Told(told.isIn(), List.copyOf(when));
    }

    /** Whether nothing is left over when ones are taken away, by the laws. The book is of no use after this. */
    private static Scopes.Told isWhole(Book aside, int x) {
        Above.Told real = aside.above.isBelow(x, x, false);
        int zero = aside.ledger.whole(0);
        int rest = aside.turns.rest(x, aside.ledger.whole(1));
        // To ask for what is left over says that it is a real number, which may not fit.
        if (aside.ordinary.clash() != null || aside.above.clash() != null) {
            return new Scopes.Told(Answer.of(Set.of(false)), List.of());
        }
        Answer<Boolean> same = same(aside, rest, zero);
        if (same.unsettled() == null && same.isSettled() && !same.possible().contains(true)) {
            return new Scopes.Told(same, aside.ordinary.when(rest, zero));
        }
        if (same.unsettled() == null && same.isSettled() && real.answer().possible().equals(Set.of(true))) {
            // That it is real must not come only from asking.
            Set<String> when = new LinkedHashSet<>(aside.ordinary.when(rest, zero));
            when.addAll(real.real());
            return new Scopes.Told(same, List.copyOf(when));
        }
        aside.ledger.equate(rest, zero);
        boolean fits = aside.ordinary.clash() == null && aside.above.clash() == null;
        return new Scopes.Told(Answer.of(fits ? Set.of(true, false) : Set.of(false)), List.of());
    }

    private String ask(Book book, List<Typed.Item> items, Supplier<Book> again) {
        // With anything but = in it, it is asked whether all of that is so.
        boolean plain = items.stream().allMatch(i -> i.member() == null && i.signs().stream().allMatch(s -> s == Typed.Sign.SAME));
        boolean depends = false;
        boolean unordered = false;
        Set<String> when = new LinkedHashSet<>();
        record Pair(int a, int b, Typed.Sign sign, String first, String second) {}
        List<Pair> pairs = new ArrayList<>();
        for (Typed.Item item : items) {
            for (int k = 1; k < item.sides().size(); k++) {
                pairs.add(new Pair(item.sides().get(k - 1), item.sides().get(k), item.signs().get(k - 1), item.texts().get(k - 1), item.texts().get(k)));
            }
        }
        for (Pair pair : pairs) {
            int a = pair.a();
            int b = pair.b();
            if (pair.sign().isUp() || pair.sign().isDown() || pair.sign().isFacing()) {
                if (!laws) {
                    return pair.sign().isFacing() ? "not settled: which way things face needs the laws" : "not settled: what is above what needs the laws";
                }
                Above.Told told = told(book, a, b, pair.sign());
                if (told.answer().nothingFits()) {
                    return "nothing fits";
                }
                if (told.answer().unsettled() != null) {
                    return "not settled: " + told.answer().unsettled();
                }
                Set<String> only = new LinkedHashSet<>(book.ordinary.when(a, b));
                only.addAll(told.real());
                if (!told.answer().possible().contains(true)) {
                    String none = pair.sign().isFacing() || !only.isEmpty() ? null : book.above.noOrder(a, b, pair.first(), pair.second());
                    if (none != null) {
                        return "no order: " + none;
                    }
                    return "no" + (only.isEmpty() ? "" : ", if " + String.join(" and ", only));
                }
                unordered |= !told.answer().isSettled();
                when.addAll(only);
                continue;
            }
            Answer<Boolean> same = laws ? same(book, a, b) : book.noLaws.same(a, b);
            if (same.nothingFits()) {
                return "nothing fits";
            }
            if (same.isSettled() && !same.possible().contains(pair.sign() == Typed.Sign.SAME)) {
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
        String open = null;
        for (Typed.Item item : items) {
            if (item.member() != null) {
                Typed.Member member = item.member();
                Scopes.Told told = isMember(book, item.sides().getFirst(), member, null, again);
                if (!told.isIn().possible().contains(member.is())) {
                    return "no" + (told.when().isEmpty() ? "" : ", if " + String.join(" and ", told.when()));
                }
                if (open == null && !told.isIn().isSettled()) {
                    String it = item.texts().getFirst();
                    open = member.type() == null ? "not settled: nothing found so far puts " + it + " in " + member.name()
                            : laws && member.type() == Members.Type.ORDINARY ? "not settled, but " + it + " is taken to be ordinary"
                            : "not settled: nothing found so far says whether " + it + " is " + member.name();
                }
                when.addAll(told.when());
            }
        }
        if (open != null) {
            return open;
        }
        return unordered ? "not settled: it can be so or not" : depends ? "not settled: they can be the same or different"
                : (plain ? "same" : "yes") + (when.isEmpty() ? "" : ", if " + String.join(" and ", when));
    }

    // ---- for ----

    /** What is tried for a name in the head of a {@code for}, to see whether something fails. */
    private static final List<String> WHOLES = List.of("1", "2", "0", "-1", "3", "-2", "4", "5", "-3", "6", "7", "-4", "8", "10", "-5", "12", "-10", "16", "30", "100");
    private static final List<String> FRACTIONS = List.of("1", "2", "0", "-1", "3", "-2", "1/2", "-1/2", "1/3", "4", "5", "-3", "2/3", "3/2", "-3/2", "1/4", "10", "-1/3",
            "5/2", "100");
    private static final List<String> OTHERS = List.of("1", "2", "0", "-1", "3", "-2", "1/2", "-1/2", "1/3", "2^(1/2)", "(-1)^(1/2)", "4", "5", "-3", "2/3", "3/2", "-3/2",
            "10", "(-1)^(1/3)", "100");
    private static final int MAX_TRIED = 120;

    /**
     * What is tried for one name: the fractions that fit it, if only so many numbers do, then those above that do not go against what comes after {@code with}, and
     * then some near the numbers it is compared with, there or in what is asked.
     */
    private List<String> tried(Typed.Variable v, String line) {
        Book book = every(line);
        Typed.Line typed = book().read(line);
        Set<Rational> near = new java.util.TreeSet<>();
        List<Typed.Item> compared = new ArrayList<>(typed.head().with());
        compared.addAll(typed.items());
        for (Typed.Item item : compared) {
            if (item.sides().contains(v.entry())) {
                item.sides().forEach(s -> book.turns.fraction(s).ifPresent(near::add));
            }
        }
        Set<String> out = new LinkedHashSet<>();
        if (laws) {
            book.ordinary.fractions(v.entry()).forEach(r -> out.add(r.toString()));
        }
        out.addAll(v.type() == Members.Type.WHOLE ? WHOLES : v.type() == Members.Type.FRACTION ? FRACTIONS : OTHERS);
        Rational last = null;
        for (Rational r : near) {
            Rational down = new Rational(r.num().subtract(r.num().mod(r.den())).divide(r.den()), BigInteger.ONE);
            for (int k : new int[] {0, 1, 2, -1, -2}) {
                out.add(down.plus(Rational.of(k)).toString());
            }
            out.add(r.toString());
            if (last != null) {
                out.add(r.plus(last).times(Rational.of(1, 2)).toString());
            }
            last = r;
        }
        return out.stream().filter(t -> v.type() != Members.Type.WHOLE || !t.contains("/"))
                .filter(t -> t.contains("^") || typed.head().with().stream().allMatch(i -> mayBe(book, i, v.entry(), fraction(t)))).toList();
    }

    /** Whether a number for this name does not go against a condition that compares it with a number. */
    private static boolean mayBe(Book book, Typed.Item item, int name, Rational is) {
        for (int k = 1; k < item.sides().size(); k++) {
            int a = item.sides().get(k - 1);
            int b = item.sides().get(k);
            Optional<Rational> x = a == name ? Optional.of(is) : book.turns.fraction(a);
            Optional<Rational> y = b == name ? Optional.of(is) : book.turns.fraction(b);
            if (a != name && b != name || x.isEmpty() || y.isEmpty()) {
                continue;
            }
            int order = x.get().minus(y.get()).signum();
            boolean fits = switch (item.signs().get(k - 1)) {
                case SAME -> order == 0;
                case DIFFERS -> order != 0;
                case BELOW -> order < 0;
                case AT_MOST -> order <= 0;
                case ABOVE -> order > 0;
                case AT_LEAST -> order >= 0;
                case TOGETHER -> x.get().signum() * y.get().signum() > 0;
                case NOT_TOGETHER -> x.get().signum() * y.get().signum() <= 0;
            };
            if (!fits) {
                return false;
            }
        }
        return true;
    }

    /** Uses the rules. If something does not fit then, they are used again one by one to say what, which takes longer. */
    private static String used(Book book, Supplier<Book> again) {
        String all = book.always.use(false, Always.MAX_USES);
        if (all == null) {
            return null;
        }
        String one = again.get().always.use(true, Always.MAX_USES);
        return one == null ? all : one;
    }

    /** The rules may have been used too often to say that something does not follow. */
    private String further(Book book, String told, List<Typed.Item> items) {
        // Two whole numbers stay different.
        boolean isSure = told.startsWith("same") || told.startsWith("yes") || told.equals("different")
                && items.stream().anyMatch(i -> i.sides().stream().map(book.noLaws::wholeOf).filter(java.util.Objects::nonNull).distinct().count() > 1);
        return laws || !book.always.hasMore() || isSure ? told
                : "not settled: the rules were used " + Always.MAX_USES + " times, and could be used on more";
    }

    private String sayAlways(Typed.Line typed, String line) {
        if (laws) {
            return "cannot say that with the laws yet: rules are only used after :nolaws";
        }
        if (typed.items().stream().anyMatch(i -> i.member() != null || i.signs().stream().anyMatch(s -> s != Typed.Sign.SAME))) {
            return "cannot say that yet: after the : a rule can only have =";
        }
        String fails = fails(typed.head(), line);
        if (fails != null) {
            return REJECTED + "it does not hold for " + fails;
        }
        String forgotten = notInHead(typed, line);
        Book book = book();
        if (!book.always(line)) {
            return "cannot use that: one side has to have every name in it that comes before the :, and be more than a name";
        }
        String clash = used(book, () -> {
            Book again = book();
            again.always(line);
            return again;
        });
        if (clash != null) {
            return REJECTED + clash;
        }
        rules.add(line);
        said.add(line);
        return forgotten.strip();
    }

    /** A book in which the names in the head of a {@code for} are unknowns of their type, and what comes after {@code with} was said. */
    private Book every(String line) {
        Book book = book();
        Typed.Head head = book.read(line).head();
        for (Typed.Variable v : head.variables()) {
            book.its.put(v.entry(), v.name());
            if (v.type() != Members.Type.ANY) {
                book.say(v.entry(), v.name() + " is " + v.type(), new Typed.Member(v.type().toString(), v.type(), true));
            }
        }
        book.say(head.with());
        return book;
    }

    /** Whether it is so for everything that the head of the {@code for} is about. */
    private String askEvery(Typed.Line typed, String line) {
        // The same line gives the same entries every time.
        Book book = every(line);
        String clash = laws ? book.ordinary.clash() : book.noLaws.clash();
        if (clash == null && laws) {
            clash = book.above.clash();
        }
        if (clash == null && !laws) {
            clash = book.always.use(false, Always.MAX_USES);
        }
        if (clash == null) {
            clash = book.members.clash((x, m, without) -> isMember(book, x, m, without, () -> every(line)));
        }
        if (clash != null) {
            return "nothing fits what comes before the :";
        }
        String told = ask(book, typed.items(), () -> every(line));
        boolean always = told.startsWith("same") || told.startsWith("yes");
        List<String> when = new ArrayList<>(told.contains(", if ") ? List.of(told.substring(told.indexOf(", if ") + 5)) : List.of());
        String out;
        if (always && when.isEmpty()) {
            out = "yes";
        } else {
            String fails = fails(typed.head(), line);
            if (fails != null) {
                return "no, as with " + fails + notInHead(typed, line);
            }
            String by = always ? null : byInduction(typed, line);
            if (!always && by == null) {
                return (told.equals("nothing fits") || told.startsWith("no order") || laws && (told.equals("no") || told.equals("different")) ? told.replace("different", "no")
                        : !laws && told.contains("needs the laws") ? told
                        : laws ? "not settled: it was not shown, and nothing was found for which it fails"
                        : further(book, "not settled: it does not follow from the lines", List.of())) + notInHead(typed, line);
            }
            out = always ? "yes" : "yes, by induction on " + by;
            if (!always) {
                when.clear();
            }
        }
        if (laws) {
            String ordinary = assumed(book, typed, String.join(" ", when));
            if (ordinary != null) {
                when.add(ordinary);
            }
        }
        return out + (when.isEmpty() ? "" : ", if " + String.join(" and ", when)) + notInHead(typed, line);
    }

    // ---- induction ----

    /** A book for one part of a proof, and what is to be shown in it. */
    private record Part(Book book, List<Typed.Item> shows) {}

    /**
     * The whole number for which it can be shown step by step, or {@code null}. A whole number is reached from any other by adding or taking away ones. So it is shown
     * for one of them, then for {@code n + 1} if it is so for {@code n}, and for {@code n} if it is so for {@code n + 1}. If the conditions say where to start or to stop, one
     * way is enough. All other names stay as they are.
     */
    private String byInduction(Typed.Line typed, String line) {
        List<Typed.Variable> variables = typed.head().variables();
        // The same line gives the same entries.
        Book book = book();
        book.read(line);
        for (int at = 0; at < variables.size(); at++) {
            if (variables.get(at).type() != Members.Type.WHOLE) {
                continue;
            }
            Range range = range(book, typed.head(), at);
            if (range == null) {
                continue;
            }
            int n = at;
            BigInteger from = range.low() != null ? range.low() : range.high() != null ? range.high() : BigInteger.ZERO;
            boolean up = range.low() != null || range.high() == null;
            boolean down = range.low() == null;
            if (isShown(() -> first(line, n, from)) && (!up || isShown(() -> step(line, n, true))) && (!down || isShown(() -> step(line, n, false)))) {
                return variables.get(at).name();
            }
        }
        return null;
    }

    /** The least and the greatest whole number that conditions allow, each {@code null} if there is none. */
    private record Range(BigInteger low, BigInteger high) {}

    /** What the conditions leave for a name, or {@code null} if one of them says more of it than where it starts or stops. */
    private static Range range(Book book, Typed.Head head, int at) {
        Typed.Variable v = head.variables().get(at);
        BigInteger low = null;
        BigInteger high = null;
        for (Typed.Item item : head.with()) {
            if (item.sides().stream().noneMatch(s -> rests(book, s, v.entry()))) {
                continue;
            }
            for (int k = 0; k < item.sides().size(); k++) {
                if (item.member() != null || item.sides().get(k) != v.entry() && number(item.texts().get(k)) == null) {
                    return null;
                }
            }
            for (int k = 1; k < item.sides().size(); k++) {
                Typed.Sign sign = item.signs().get(k - 1);
                if (!sign.isUp() && !sign.isDown()) {
                    return null;
                }
                boolean first = item.sides().get(k - 1) == v.entry();
                Rational bound = number(item.texts().get(first ? k : k - 1));
                if (bound == null) {
                    return null;
                }
                if (!first && item.sides().get(k) != v.entry()) {
                    continue;
                }
                BigInteger floor = bound.num().subtract(bound.num().mod(bound.den())).divide(bound.den());
                boolean isWhole = bound.den().equals(BigInteger.ONE);
                if (first == sign.isDown()) {
                    BigInteger least = isWhole && !sign.isStrict() ? floor : floor.add(BigInteger.ONE);
                    low = low == null ? least : low.max(least);
                } else {
                    BigInteger most = isWhole && sign.isStrict() ? floor.subtract(BigInteger.ONE) : floor;
                    high = high == null ? most : high.min(most);
                }
            }
        }
        return new Range(low, high);
    }

    /** A number as typed, or {@code null}. */
    private static Rational number(String text) {
        return text.matches("-?\\d+(/0*[1-9]\\d*)?") ? fraction(text) : null;
    }

    private boolean isShown(Supplier<Part> again) {
        Part part = again.get();
        Book book = part.book();
        // If it does not fit it may be that nothing is left to show, but that is not looked into.
        if (laws ? book.ordinary.clash() != null || book.above.clash() != null
                : book.noLaws.clash() != null || book.always.use(false, Always.MAX_USES) != null) {
            return false;
        }
        return List.of("yes", "same").contains(ask(book, part.shows(), () -> again.get().book()));
    }

    /** Entries for all names in a head but one, which are unknowns of their types. */
    private static Map<String, Integer> others(Book book, Typed.Head head, int but) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (int k = 0; k < head.variables().size(); k++) {
            if (k != but) {
                out.put(head.variables().get(k).name(), unknown(book, head.variables().get(k)));
            }
        }
        return out;
    }

    private static int unknown(Book book, Typed.Variable v) {
        int id = book.ledger.unknown();
        book.its.put(id, v.name());
        if (v.type() != Members.Type.ANY) {
            book.say(id, v.name() + " is " + v.type(), new Typed.Member(v.type().toString(), v.type(), true));
        }
        return id;
    }

    private Part first(String line, int at, BigInteger from) {
        Typed.Head head = book().read(line).head();
        Book book = book();
        Map<String, Integer> values = others(book, head, at);
        values.put(head.variables().get(at).name(), book.ledger.whole(from));
        Typed.Line typed = book.read(line, values);
        book.say(typed.head().with());
        return new Part(book, typed.items());
    }

    private Part step(String line, int at, boolean up) {
        Typed.Head head = book().read(line).head();
        Book book = book();
        Map<String, Integer> values = others(book, head, at);
        String name = head.variables().get(at).name();
        int n = unknown(book, head.variables().get(at));
        values.put(name, n);
        Typed.Line one = book.read(line, values);
        values.put(name, book.ledger.add(n, book.ledger.whole(1)));
        Typed.Line next = book.read(line, values);
        book.say(one.head().with());
        book.say(next.head().with());
        book.say((up ? one : next).items());
        return new Part(book, (up ? next : one).items());
    }

    /**
     * That the names of type {@code any} are ordinary, or real where something is left over from them, if that was used and was not said. Otherwise {@code null}. What
     * the laws find is no reason, since they hold only if it is so.
     */
    private String assumed(Book book, Typed.Line typed, String when) {
        if (typed.items().stream().allMatch(i -> i.member() == null && i.signs().stream().allMatch(s -> s == Typed.Sign.SAME))) {
            boolean without = true;
            for (Typed.Item item : typed.items()) {
                for (int k = 1; k < item.sides().size(); k++) {
                    Answer<Boolean> same = book.noLaws.same(item.sides().get(k - 1), item.sides().get(k));
                    without &= same.unsettled() == null && same.possible().equals(Set.of(true));
                }
            }
            if (without) {
                return null;
            }
        }
        Set<Integer> used = new HashSet<>();
        List<Integer> todo = new ArrayList<>();
        typed.items().forEach(i -> todo.addAll(i.sides()));
        while (!todo.isEmpty()) {
            int id = todo.removeLast();
            if (used.add(id)) {
                todo.addAll(book.ledger.mentions(id));
                book.ledger.rests().stream().filter(r -> r.rest() == id).forEach(r -> todo.addAll(List.of(r.total(), r.side())));
            }
        }
        List<String> names = new ArrayList<>();
        List<String> reals = new ArrayList<>();
        for (Typed.Variable v : typed.head().variables()) {
            if (v.type() != Members.Type.ANY || !used.contains(v.entry()) || when.contains(v.name() + " is a real number")) {
                continue;
            }
            boolean isReal = typed.head().with().stream()
                    .anyMatch(i -> i.sides().contains(v.entry()) && i.signs().stream().anyMatch(s -> s.isUp() || s.isDown()));
            if (isReal || book.members.is(v.entry(), Members.Type.ORDINARY, false, null).isIn().possible().equals(Set.of(true))) {
                continue;
            }
            boolean isLeft = book.ledger.rests().stream().anyMatch(r -> used.contains(r.rest()) && (rests(book, r.total(), v.entry()) || rests(book, r.side(), v.entry())));
            (isLeft ? reals : names).add(v.name());
        }
        List<String> out = new ArrayList<>();
        if (!names.isEmpty()) {
            out.add(names.size() == 1 ? names.getFirst() + " is ordinary" : list(names) + " are ordinary");
        }
        if (!reals.isEmpty()) {
            out.add(reals.size() == 1 ? reals.getFirst() + " is a real number" : list(reals) + " are real numbers");
        }
        return out.isEmpty() ? null : String.join(" and ", out);
    }

    private static String list(List<String> names) {
        return String.join(", ", names.subList(0, names.size() - 1)) + " and " + names.getLast();
    }

    /** Whether {@code on} is in how {@code id} is written. */
    private static boolean rests(Book book, int id, int on) {
        return id == on || book.ledger.mentions(id).stream().anyMatch(m -> m < id && rests(book, m, on));
    }

    /** Values of these types for which all that comes after {@code with} is certainly so and what is asked is certainly not, or {@code null} if none was found. */
    private String fails(Typed.Head head, String line) {
        // Read again, since the entries are those of a book of its own.
        List<List<String>> tried = book().read(line).head().variables().stream().map(v -> tried(v, line)).toList();
        int most = tried.stream().mapToInt(t -> t.size() - 1).sum();
        int[] left = {MAX_TRIED};
        for (int sum = 0; sum <= most && left[0] > 0; sum++) {
            String out = fails(head, line, tried, new int[tried.size()], 0, sum, left);
            if (out != null) {
                return out;
            }
        }
        return null;
    }

    /** With those first that are early in the list for every name. */
    private String fails(Typed.Head head, String line, List<List<String>> tried, int[] at, int k, int sum, int[] left) {
        if (k == at.length) {
            return sum > 0 || left[0]-- <= 0 ? null : failsFor(head, line, tried, at);
        }
        for (int i = Math.min(sum, tried.get(k).size() - 1); i >= 0; i--) {
            at[k] = i;
            String out = fails(head, line, tried, at, k + 1, sum - i, left);
            if (out != null) {
                return out;
            }
        }
        return null;
    }

    private String failsFor(Typed.Head head, String line, List<List<String>> tried, int[] at) {
        Supplier<Map.Entry<Book, Typed.Line>> with = () -> {
            Book book = book();
            Map<String, Integer> values = new LinkedHashMap<>();
            for (int k = 0; k < at.length; k++) {
                values.put(head.variables().get(k).name(), book.read(tried.get(k).get(at[k])).items().getFirst().sides().getFirst());
            }
            return Map.entry(book, book.read(line, values));
        };
        Map.Entry<Book, Typed.Line> made;
        try {
            made = with.get();
        } catch (Typed.Unreadable e) {
            // As in x % 0.
            return null;
        }
        Book book = made.getKey();
        Typed.Line typed = made.getValue();
        Supplier<Book> again = () -> with.get().getKey();
        if (laws && book.ordinary.clash() != null) {
            return null;
        }
        List<Typed.Item> conditions = typed.head().with();
        if (!conditions.isEmpty() && !(laws ? List.of("yes", "same").contains(ask(book, conditions, again)) : conditions.stream().allMatch(book.always::isCertain))) {
            return null;
        }
        if (!laws && book.always.use(false, Always.MAX_TRIED) != null) {
            return null;
        }
        boolean fails;
        if (laws) {
            fails = List.of("no", "different").contains(ask(book, typed.items(), again));
        } else {
            // What is not said to be the same is only not known to be, unless two whole numbers would be one if it were.
            for (Typed.Item item : typed.items()) {
                for (int k = 1; k < item.sides().size(); k++) {
                    if (item.signs().get(k - 1) == Typed.Sign.SAME) {
                        book.ledger.equate(item.sides().get(k - 1), item.sides().get(k));
                    }
                }
            }
            fails = book.noLaws.clash() != null;
        }
        List<String> out = new ArrayList<>();
        for (int k = 0; k < at.length; k++) {
            out.add(head.variables().get(k).name() + " = " + tried.get(k).get(at[k]));
        }
        return fails ? String.join(", ", out) : null;
    }

    /** Names that were never used before and are not in the head, which may have been forgotten there. */
    private String notInHead(Typed.Line typed, String line) {
        Set<String> before = book().names.keySet();
        Book after = book();
        after.read(line);
        List<String> names = after.names.keySet().stream().filter(n -> !n.startsWith("$") && !before.contains(n)).toList();
        return names.isEmpty() ? "" : "\n" + String.join(", ", names) + (names.size() == 1 ? " is" : " are") + " not named before the :, so this is only about the "
                + String.join(", ", names) + " outside";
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
        Ordinary.Found all = book.ordinary.solve(x);
        if (all.kind() == Ordinary.Kind.TERMS) {
            Ordinary.Found number = book.above.number(x, all.values().getFirst());
            if (number != null && number.kind() == Ordinary.Kind.TERMS) {
                return number.toString();
            }
            if (number != null) {
                String when = number.when().isEmpty() ? "" : ", if " + String.join(" and ", number.when());
                return number.values().size() == 1 ? Readings.number(fraction(number.values().getFirst())) + when : number.toString();
            }
        }
        Ordinary.Found found = book.above.narrow(x, all);
        if (found != all && found.values().size() == 1 && found.values().getFirst().contains(".")) {
            Optional<String> root = root(book, x, all, found);
            if (root.isPresent()) {
                return root.get();
            }
        }
        String when = found.when().isEmpty() ? "" : ", if " + String.join(" and ", found.when());
        boolean byNames = found.kind() == Ordinary.Kind.TERMS && book.readings.isPlain(x);
        if (found != all && found.values().stream().noneMatch(v -> v.endsWith("real"))) {
            Optional<String> shown = book.readings.show(x, all.values().stream().filter(v -> !v.endsWith("real")).toList(), found.values());
            if (shown.isPresent()) {
                return shown.get() + when;
            }
        }
        if (found == all && !byNames && found.kind() != Ordinary.Kind.ORDERED && found.kind() != Ordinary.Kind.NOTHING) {
            Answer<Readings.Reading> read = book.readings.read(x);
            if (read.unsettled() == null && !read.nothingFits()
                    && !(found.kind() == Ordinary.Kind.NUMBERS && book.readings.isNamed(x))) {
                boolean one = found.kind() == Ordinary.Kind.NUMBERS && found.values().size() == 1 && found.values().getFirst().matches("-?\\d+(/\\d+)?");
                if (one && (POWER_OF_ZERO.matcher(book.readings.show(x)).find() || book.readings.show(x).contains("(-1)^"))) {
                    // How often a zero was multiplied changes no value, and parts of a turn can come to a number together.
                    return Readings.number(fraction(found.values().getFirst())) + when;
                }
                return book.readings.show(x) + when;
            }
        }
        // What is not ordinary can be written like a fraction too, as 1/0, but is not one.
        if (found.kind() != Ordinary.Kind.NEW && found.values().size() == 1 && found.where() == null && found.values().getFirst().matches("-?\\d+/\\d+")) {
            return Readings.number(fraction(found.values().getFirst())) + when;
        }
        String about = found.values().size() == 1 && (found.kind() == Ordinary.Kind.TERMS || found.kind() == Ordinary.Kind.ORDERED)
                ? book.above.about(x) : null;
        if (about == null && found.kind() == Ordinary.Kind.TERMS && found.values().size() == 1) {
            about = book.ordinary.about(x);
        }
        if (about != null && book.names.containsValue(x) && found.values().getFirst().contains("$")) {
            // What is a macro's own is not known outside it.
            return book.name(x) + "  ~  " + about + when;
        }
        if (found.kind() == Ordinary.Kind.TERMS && found.values().size() == 1 && found.where() == null) {
            return alone(found.values().getFirst()) + (about == null ? "" : "  ~  " + about) + when;
        }
        return about == null ? found.toString() : found.values().getFirst() + "  ~  " + about + when;
    }

    /** The one zero of a polynomial that something is, written with roots if it can be, though what it is made of is not. */
    private static Optional<String> root(Book book, int x, Ordinary.Found all, Ordinary.Found found) {
        Poly least = book.ordinary.least(x);
        if (least == null || least.degree(0) < 2) {
            return Optional.empty();
        }
        Ledger ledger = new Ledger();
        int z = ledger.unknown();
        int sum = ledger.whole(0);
        for (int k = least.degree(0); k >= 0; k--) {
            Poly part = least.part(0, k);
            Rational c = part.isZero() ? Rational.ZERO : part.number().times(least.whole());
            sum = ledger.add(ledger.multiply(sum, z), ledger.whole(c.num()));
        }
        ledger.equate(sum, ledger.whole(0));
        List<String> real = all.values().stream().filter(v -> v.contains(".")).toList();
        return new Readings(ledger).show(z, real, found.values()).filter(s -> !s.contains("root of")).map(s -> s + (found.when().isEmpty() ? "" : ", if " + String.join(" and ", found.when())));
    }

    /** What is left over is written in brackets inside of others, but not alone. */
    private static String alone(String text) {
        int depth = 0;
        for (int k = 0; k < text.length(); k++) {
            depth += text.charAt(k) == '(' ? 1 : text.charAt(k) == ')' ? -1 : 0;
            if (depth == 0 && k < text.length() - 1) {
                return text;
            }
        }
        return text.contains(" % ") && text.startsWith("(") ? text.substring(1, text.length() - 1) : text;
    }

    private static Rational fraction(String text) {
        String[] parts = text.split("/");
        return new Rational(new BigInteger(parts[0]), parts.length == 1 ? BigInteger.ONE : new BigInteger(parts[1]));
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

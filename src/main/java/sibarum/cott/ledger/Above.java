package sibarum.cott.ledger;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * What follows from lines that put one value below another. {@code a <= b} says that both are real numbers and that {@code b - a} is not
 * below zero.
 *
 * <p>What is not below zero may be added up, multiplied by a fraction above zero, and multiplied by another, and a square of a real number
 * is one of these too. If some sum of them comes to a number below zero, then nothing fits. So a question is answered by taking the opposite,
 * and looking for such a sum exactly ({@link #cancel}). Only products of two are tried, or of three if there is little to multiply, so what
 * needs more is "not settled".
 *
 * <p>What an entry comes to is left to {@link Ordinary}. Order need not matter for what is compared: {@code u J r v} can be a real number
 * though none of its letters is.
 */
final class Above {

    /** What was found, and what has to be a real number for it. */
    record Told(Answer<Boolean> answer, List<String> real) {}

    /** {@code low} is below {@code high}, or may also be the same if this is not {@code strict}. */
    private record Claim(Words low, Words high, boolean strict) {

        Fact fact() {
            return new Fact(high.minus(low), strict);
        }
    }

    /** What is not below zero, and not zero either if {@code strict}. */
    private record Fact(Words over, boolean strict) {}

    /** Where no one line can be named. */
    static final String CLASH = "this cannot hold together with what was said before";

    private static final Set<Boolean> EITHER = Set.of(true, false);
    /** Past these, products are not tried. */
    private static final int MAX_FACTS = 24;
    private static final int MAX_IN_THREES = 6;
    private static final int MAX_ATOMS = 8;
    private static final int MAX_MADE = 400;
    private static final int MAX_LETTERS = 12;
    private static final int MAX_TURNS = 2000;

    private final Ledger ledger;
    private final Ordinary ordinary;

    Above(Ledger ledger, Ordinary ordinary) {
        this.ledger = ledger;
        this.ordinary = ordinary;
        ordinary.isNotZero(this::isNotZero);
    }

    private boolean nothingSaid() {
        return ledger.bounds().isEmpty() && !ordinary.mayHaveAreas();
    }

    /** The decimal of an entry that is made of areas, or {@code null} if it is not. */
    String about(int x) {
        try {
            Known known = new Known(x);
            Interval is = known.of(x) == null || known.areas.isEmpty() ? null : known.areas.value(known.of(x));
            return is == null ? null : Readings.between(end(is.low(), is), end(is.high(), is));
        } catch (Algebra.TooLarge e) {
            return null;
        }
    }

    private static Rational end(BigInteger n, Interval of) {
        return new Rational(n, BigInteger.ONE.shiftLeft(of.bits()));
    }

    /** Whether the lines put {@code p} above zero or below it. */
    private boolean isNotZero(Poly p) {
        if (nothingSaid()) {
            return false;
        }
        try {
            Known known = new Known();
            Words w = known.rules.reduce(Words.of(p));
            return known.isReal(w, Set.of()) && (known.clashesWith(new Claim(w, Words.ZERO, false), Set.of())
                    || known.clashesWith(new Claim(Words.ZERO, w, false), Set.of()));
        } catch (Algebra.TooLarge e) {
            return false;
        }
    }

    /** Why the lines cannot all hold, or {@code null} if nothing shows that. */
    String clash() {
        if (nothingSaid() || ordinary.clash() != null) {
            return null;
        }
        try {
            Known known = new Known();
            return known.isOff() || known.news || known.clashes(known.claims, Set.of()) ? CLASH : null;
        } catch (Algebra.TooLarge e) {
            return null;
        }
    }

    /** Whether {@code low} is below {@code high}, or no higher if this is not {@code strict}. */
    Told isBelow(int low, int high, boolean strict) {
        if (ordinary.clash() != null) {
            return new Told(Answer.of(Set.of()), List.of());
        }
        try {
            Known known = new Known(low, high);
            for (int id : new int[] {low, high}) {
                if (known.of(id) == null) {
                    String open = ordinary.open(id);
                    // What no number fits is not above or below anything.
                    return new Told(open != null ? Answer.unsettled(EITHER, open) : Answer.of(Set.of(false)), List.of());
                }
            }
            Answer<Boolean> out = known.isBelow(low, high, strict, Set.of());
            if (!out.possible().contains(true) && known.clashes(known.claims, Set.of())) {
                // Lines said without the laws may not fit with them.
                return new Told(Answer.of(Set.of()), List.of());
            }
            if (out.isSettled()) {
                return new Told(out, List.of());
            }
            Set<Integer> maybe = known.maybeReal(low, high);
            if (!maybe.isEmpty() && !known.clashes(known.claims, maybe)) {
                Answer<Boolean> then = known.isBelow(low, high, strict, maybe);
                if (then.isSettled()) {
                    return new Told(then, maybe.stream().map(id -> ordinary.nameOf(id) + " is a real number").toList());
                }
            }
            return new Told(out, List.of());
        } catch (Algebra.TooLarge e) {
            return new Told(Answer.unsettled(EITHER, e.getMessage()), List.of());
        }
    }

    /** Whether two entries are the same because neither is above the other, or differ because one is. */
    Answer<Boolean> same(int x, int y) {
        Told up = isBelow(x, y, false);
        Told down = isBelow(y, x, false);
        if (!up.real().isEmpty() || !down.real().isEmpty() || !up.answer().isSettled() && !down.answer().isSettled()) {
            return Answer.of(EITHER);
        }
        boolean isUp = up.answer().possible().contains(true);
        boolean isDown = down.answer().possible().contains(true);
        // That one is not at most the other says that they differ, whether or not they are real.
        return isUp && isDown ? Answer.of(Set.of(true)) : isUp && down.answer().isSettled() || isDown && up.answer().isSettled()
                || !isUp && !isDown ? differ(x, y) : Answer.of(EITHER);
    }

    /** Two that are not real numbers may still be the same. */
    private Answer<Boolean> differ(int x, int y) {
        return isBelow(x, x, false).answer().possible().equals(Set.of(true)) || isBelow(y, y, false).answer().possible().equals(Set.of(true))
                ? Answer.of(Set.of(false)) : Answer.of(EITHER);
    }

    /** Without the numbers that are too high or too low. */
    Ordinary.Found narrow(int x, Ordinary.Found found) {
        if (nothingSaid() || found.kind() != Ordinary.Kind.NUMBERS || found.values().size() < 2) {
            return found;
        }
        try {
            Known known = new Known(x);
            Words it = known.of(x);
            if (it == null) {
                return found;
            }
            List<String> values = new ArrayList<>(found.values());
            if (known.isReal(it, Set.of())) {
                values.removeIf(v -> v.endsWith("real"));
            }
            List<String> out = new ArrayList<>();
            boolean done = false;
            for (int k = 0; k < values.size() && !done; k++) {
                out.add(values.get(k));
                if (k + 1 == values.size() || values.get(k + 1).endsWith("real") || !known.isReal(it, Set.of())) {
                    continue;
                }
                // They go down from the greatest.
                Words between = Words.of(Poly.of(number(values.get(k)).plus(number(values.get(k + 1))).times(Rational.of(1, 2))));
                if (known.clashesWith(new Claim(between, it, false), Set.of())) {
                    out.clear();
                }
                done = known.clashesWith(new Claim(it, between, false), Set.of());
            }
            return out.isEmpty() || out.size() == found.values().size() ? found
                    : new Ordinary.Found(found.kind(), out, found.where(), found.when());
        } catch (Algebra.TooLarge e) {
            return found;
        }
    }

    private static Rational number(String text) {
        String[] parts = text.split("/");
        if (parts.length == 2) {
            return new Rational(new BigInteger(parts[0]), new BigInteger(parts[1]));
        }
        BigDecimal d = new BigDecimal(text);
        return d.scale() <= 0 ? new Rational(d.toBigIntegerExact(), BigInteger.ONE) : new Rational(d.unscaledValue(), BigInteger.TEN.pow(d.scale()));
    }

    /** Everything that was said, as far as it can be compared. */
    private final class Known {

        private final Map<Integer, Words> words = new HashMap<>();
        private final Rules rules;
        private final Map<Integer, Poly> under;
        private final Map<Integer, Ordinary.Fits> fits;
        final List<Claim> claims = new ArrayList<>();
        final Areas areas;
        /** Whether something that no number fits was said to be above or below another. */
        boolean news;

        Known(int... asked) {
            Set<Integer> ids = new LinkedHashSet<>();
            for (int id : asked) {
                ids.add(id);
            }
            ledger.bounds().forEach(b -> ids.addAll(List.of(b.low(), b.high())));
            Map<Integer, Interval> found = ordinary.areas();
            ids.addAll(found.keySet());
            Ordinary.Shapes shapes = ordinary.shapes(ids);
            words.putAll(shapes.words());
            rules = shapes.rules();
            under = shapes.under();
            fits = shapes.fits();
            areas = new Areas(rules, numbers(found));
            found.forEach((id, is) -> {
                if (of(id) != null) {
                    between(of(id), is);
                }
            });
            for (int id : asked) {
                Set<Words.Term> terms = of(id) == null || areas.isEmpty() ? Set.of() : of(id).terms().keySet();
                for (Words.Term t : terms) {
                    // One that has no name, such as u J r v.
                    Words word = new Words(Map.of(new Words.Term(Map.of(), t.word()), Rational.ONE));
                    Interval is = t.word().isEmpty() ? null : areas.value(word);
                    if (is != null) {
                        between(word, is);
                    }
                }
            }
            for (Ledger.Bound b : ledger.bounds()) {
                if (of(b.low()) != null && of(b.high()) != null) {
                    claims.add(claim(b.low(), b.high(), b.strict()));
                } else {
                    news |= isNew(b.low()) || isNew(b.high());
                }
            }
        }

        Words of(int id) {
            return words.get(id);
        }

        /** Whether a line says that something is zero that is not, by the areas in it. */
        boolean isOff() {
            return !areas.isEmpty() && rules.said().stream().map(areas::value).anyMatch(is -> is != null && is.low().signum() * is.high().signum() > 0);
        }

        private void between(Words w, Interval is) {
            claims.add(new Claim(Words.of(Poly.of(end(is.low(), is))), w, false));
            claims.add(new Claim(w, Words.of(Poly.of(end(is.high(), is))), false));
        }

        /** The unknowns that are one real number and no other, and names for one over what is made of them. */
        private Map<Integer, Interval> numbers(Map<Integer, Interval> found) {
            Map<Integer, Interval> out = new TreeMap<>(found);
            fits.forEach((id, f) -> {
                if (f.allReal() && f.numbers().size() == 1) {
                    out.putIfAbsent(id, Areas.interval(f.numbers().getFirst()[0], f.numbers().getFirst()[1]));
                }
            });
            under.forEach((id, p) -> {
                Interval is = new Areas(Rules.NONE, out).value(Words.of(p));
                if (is != null && is.low().signum() * is.high().signum() > 0) {
                    out.put(id, Areas.interval(Rational.ONE.over(end(is.high(), is)), Rational.ONE.over(end(is.low(), is))));
                }
            });
            return out;
        }

        private boolean isNew(int id) {
            return of(id) == null && ordinary.open(id) == null;
        }

        private Claim claim(int low, int high, boolean strict) {
            Answer<Boolean> same = strict ? null : ordinary.same(low, high);
            return new Claim(of(low), of(high), strict || same.isSettled() && !same.possible().contains(true));
        }

        Answer<Boolean> isBelow(int low, int high, boolean strict, Set<Integer> real) {
            if (clashesWith(claim(low, high, strict), real)) {
                return Answer.of(Set.of(false));
            }
            boolean both = isReal(of(low), real) && isReal(of(high), real);
            return both && clashesWith(claim(high, low, !strict), real) ? Answer.of(Set.of(true)) : Answer.of(EITHER);
        }

        boolean clashesWith(Claim more, Set<Integer> real) {
            List<Claim> all = new ArrayList<>(List.of(more));
            all.addAll(claims);
            return clashes(all, real);
        }

        /** The unknowns in these that nothing says are real numbers. */
        Set<Integer> maybeReal(int... ids) {
            Set<Integer> known = reals(claims, Set.of());
            Set<Integer> out = new TreeSet<>();
            for (int id : ids) {
                for (int v : of(id).unknowns()) {
                    out.addAll(v >= 0 ? Set.of(v) : under.get(v).variables());
                }
            }
            out.removeAll(known);
            out.removeIf(v -> v < 0 || !(ledger.entry(v) instanceof Entry.Unknown));
            return out;
        }

        // ---- which are real ----

        boolean isReal(Words w, Set<Integer> real) {
            return isReal(w, reals(claims, real), sides(claims));
        }

        /** The sides of what was said, and products of two where order matters. */
        private List<Words> sides(List<Claim> claims) {
            Set<Words> out = new LinkedHashSet<>();
            claims.forEach(c -> out.addAll(List.of(c.low(), c.high())));
            out.removeIf(Words::isNumber);
            List<Words> mixed = out.stream().filter(w -> !w.isOrdinary()).limit(MAX_ATOMS / 2).toList();
            for (Words a : mixed) {
                for (Words b : mixed) {
                    Words p = product(a, b);
                    if (p != null) {
                        out.add(p);
                    }
                }
            }
            return List.copyOf(out);
        }

        private Set<Integer> reals(List<Claim> claims, Set<Integer> more) {
            Set<Integer> out = new TreeSet<>(more);
            fits.forEach((id, f) -> {
                if (f.allReal()) {
                    out.add(id);
                }
            });
            List<Words> sides = sides(claims);
            Set<Integer> all = new TreeSet<>(under.keySet());
            sides.forEach(w -> all.addAll(w.unknowns()));
            for (boolean changed = true; changed;) {
                changed = false;
                for (int id : all) {
                    if (!out.contains(id) && (id < 0 && under.containsKey(id) && out.containsAll(under.get(id).variables())
                            || isReal(Words.of(Poly.variable(id)), out, sides))) {
                        changed |= out.add(id);
                    }
                }
            }
            return out;
        }

        /** Whether it is made by adding up {@code sides} and products of {@code reals}. */
        private boolean isReal(Words w, Set<Integer> reals, List<Words> sides) {
            Words left = without(w, reals);
            Map<Words.Term, Words> rows = new HashMap<>();
            for (Words side : sides) {
                Words row = without(side, reals).reduced(rows);
                if (!row.isZero()) {
                    rows.put(row.lead(), row);
                }
            }
            return left.reduced(rows).isZero();
        }

        private static Words without(Words w, Set<Integer> reals) {
            Map<Words.Term, Rational> out = new HashMap<>(w.terms());
            out.keySet().removeIf(t -> t.word().isEmpty() && reals.containsAll(t.ordinary().keySet()));
            return new Words(out);
        }


        // ---- whether they can all be so ----

        boolean clashes(List<Claim> claims, Set<Integer> more) {
            Set<Integer> reals = reals(claims, more);
            List<Fact> facts = new ArrayList<>(claims.stream().map(Claim::fact).toList());
            int said = facts.size();
            for (int id : reals) {
                Ordinary.Fits f = fits.get(id);
                if (f != null && !bounds(id, f, facts.subList(0, said), facts)) {
                    return true;
                }
            }
            if (cancel(facts)) {
                return true;
            }
            List<Fact> made = products(claims, facts, reals);
            return cancel(made) || threes(facts, made) && cancel(made);
        }

        /** The least and the greatest number that fits an unknown, of those that the facts leave. Says whether there is one. */
        private static boolean bounds(int id, Ordinary.Fits fits, List<Fact> said, List<Fact> out) {
            List<Rational[]> left = new ArrayList<>(fits.numbers());
            Words.Term it = new Words.Term(Map.of(id, 1), List.of());
            for (Fact f : said) {
                Rational c = f.over().terms().get(it);
                if (c != null && f.over().minus(new Words(Map.of(it, c))).isNumber()) {
                    Rational least = f.over().terms().getOrDefault(Words.Term.ONE, Rational.ZERO).negate().over(c);
                    left.removeIf(n -> {
                        int sign = c.signum() > 0 ? n[1].compareTo(least) : least.compareTo(n[0]);
                        return sign < 0 || sign == 0 && f.strict();
                    });
                }
            }
            if (left.isEmpty()) {
                return false;
            }
            Words x = Words.of(Poly.variable(id));
            out.add(new Fact(x.minus(Words.of(Poly.of(left.stream().map(n -> n[0]).min(Rational::compareTo).orElseThrow()))), false));
            out.add(new Fact(Words.of(Poly.of(left.stream().map(n -> n[1]).max(Rational::compareTo).orElseThrow())).minus(x), false));
            return true;
        }

        /** The facts, with what two of them make, and squares. */
        private List<Fact> products(List<Claim> claims, List<Fact> facts, Set<Integer> reals) {
            List<Fact> out = new ArrayList<>(facts);
            // What bears on the question comes first.
            int n = Math.min(facts.size(), MAX_FACTS);
            for (int i = 0; i < n; i++) {
                for (int j = i; j < n; j++) {
                    Fact a = facts.get(i);
                    Fact b = facts.get(j);
                    Words p = product(a.over(), b.over());
                    if (p != null) {
                        out.add(new Fact(p, a.strict() && b.strict()));
                        both(out, p, a.over(), b.over());
                    }
                }
            }
            Set<Words> atoms = new LinkedHashSet<>();
            for (Claim c : claims) {
                for (Words side : List.of(c.low(), c.high())) {
                    if (side.isOrdinary()) {
                        side.unknowns().stream().filter(reals::contains).forEach(v -> atoms.add(Words.of(Poly.variable(v))));
                    } else {
                        atoms.add(side.minus(Words.of(Poly.of(side.terms().getOrDefault(Words.Term.ONE, Rational.ZERO)))));
                    }
                }
            }
            List<Words> some = new ArrayList<>(List.of(Words.ONE));
            atoms.stream().limit(MAX_ATOMS).forEach(some::add);
            for (int i = 1; i < some.size(); i++) {
                square(out, some.get(i));
                for (int j = 0; j < i; j++) {
                    square(out, some.get(i).plus(some.get(j)));
                    square(out, some.get(i).minus(some.get(j)));
                }
            }
            for (Fact f : facts.subList(0, n)) {
                squares(f.over(), reals).forEach(s -> square(out, s));
            }
            return out;
        }

        /** Adds what three of the facts make, if they are few and ordinary. Says whether it did. */
        private boolean threes(List<Fact> facts, List<Fact> out) {
            int before = out.size();
            List<Fact> some = facts.stream().filter(f -> f.over().isOrdinary()).toList();
            for (int i = 0; i < some.size() && some.size() <= MAX_IN_THREES; i++) {
                for (int j = i; j < some.size(); j++) {
                    Words two = product(some.get(i).over(), some.get(j).over());
                    for (int k = j; k < some.size() && two != null; k++) {
                        Words p = product(two, some.get(k).over());
                        if (p != null) {
                            out.add(new Fact(p, some.get(i).strict() && some.get(j).strict() && some.get(k).strict()));
                        }
                    }
                }
            }
            return out.size() > before;
        }

        private void square(List<Fact> out, Words w) {
            Words p = product(w, w);
            if (p != null && out.size() < MAX_MADE) {
                out.add(new Fact(p, false));
            }
        }

        /** Real numbers go past each other, whatever they are made of. */
        private void both(List<Fact> out, Words p, Words a, Words b) {
            if (!a.isOrdinary() && !b.isOrdinary()) {
                Words other = product(b, a);
                if (other != null && !other.equals(p)) {
                    out.add(new Fact(p.minus(other), false));
                    out.add(new Fact(other.minus(p), false));
                }
            }
        }

        /** {@code null} if it is too long to be worth it. */
        private Words product(Words a, Words b) {
            if (length(a) + length(b) > MAX_LETTERS || a.terms().size() * b.terms().size() > MAX_MADE) {
                return null;
            }
            try {
                return rules.reduce(a.times(b));
            } catch (Algebra.TooLarge e) {
                return null;
            }
        }

        private static int length(Words w) {
            return w.terms().keySet().stream().mapToInt(t -> t.word().size()).max().orElse(0);
        }

        /** What is squared if a polynomial of the second degree is written as squares, as {@code x + 1/2} is for {@code x^2 + x + 1}. */
        private static List<Words> squares(Words w, Set<Integer> reals) {
            List<Words> out = new ArrayList<>();
            if (!w.isOrdinary() || !reals.containsAll(w.unknowns())) {
                return out;
            }
            Poly left = w.ordinary();
            for (int id : w.unknowns()) {
                if (left.degree(id) == 2 && left.part(id, 2).isNumber()) {
                    Rational c = left.part(id, 2).number();
                    Poly root = Poly.variable(id).plus(left.part(id, 1).scale(Rational.ONE.over(c.times(Rational.of(2)))));
                    out.add(Words.of(root));
                    left = left.minus(root.times(root).scale(c));
                }
            }
            return out;
        }
    }

    // ---- sums that cancel ----

    /**
     * Whether some of these, each taken some number of times that is not below zero, add up to zero though one that is above zero is among them.
     * Then they cannot all be so. {@code 1} is always one of them.
     */
    private static boolean cancel(Collection<Fact> all) {
        List<Fact> facts = new ArrayList<>(new LinkedHashSet<>(all));
        facts.add(new Fact(Words.ONE, true));
        if (facts.stream().anyMatch(f -> f.strict() && f.over().isZero())) {
            return true;
        }
        facts.removeIf(f -> f.over().isZero());
        // A product that is in some of them, but never with both signs, cannot cancel.
        for (boolean changed = true; changed;) {
            Map<Words.Term, Integer> signs = new HashMap<>();
            facts.forEach(f -> f.over().terms().forEach((t, c) -> signs.merge(t, c.signum() > 0 ? 1 : 2, (a, b) -> a | b)));
            changed = facts.removeIf(f -> f.over().terms().keySet().stream().anyMatch(t -> signs.get(t) != 3));
        }
        return facts.stream().anyMatch(Fact::strict) && fits(facts);
    }

    /** By the simplex method, exactly, always taking the first column and row that will do, so that it ends. */
    private static boolean fits(List<Fact> facts) {
        Map<Words.Term, Integer> rows = new HashMap<>();
        facts.forEach(f -> f.over().terms().keySet().forEach(t -> rows.putIfAbsent(t, rows.size())));
        int n = facts.size();
        int m = rows.size() + 1;
        // The last row says that what is above zero is taken once in all, and one more below them is what is still missing.
        Rational[][] table = new Rational[m + 1][n + 1];
        for (Rational[] row : table) {
            java.util.Arrays.fill(row, Rational.ZERO);
        }
        for (int j = 0; j < n; j++) {
            int column = j;
            facts.get(j).over().terms().forEach((t, c) -> table[rows.get(t)][column] = c);
            table[m - 1][j] = facts.get(j).strict() ? Rational.ONE : Rational.ZERO;
        }
        table[m - 1][n] = Rational.ONE;
        for (int j = 0; j <= n; j++) {
            for (int i = 0; i < m; i++) {
                table[m][j] = table[m][j].plus(table[i][j]);
            }
        }
        int[] basis = new int[m];
        for (int i = 0; i < m; i++) {
            basis[i] = n + i;
        }
        for (int turn = 0; !table[m][n].isZero(); turn++) {
            if (turn > MAX_TURNS) {
                throw new Algebra.TooLarge("there is too much to compare");
            }
            int in = 0;
            while (in < n && table[m][in].signum() <= 0) {
                in++;
            }
            if (in == n) {
                return false;
            }
            int out = -1;
            Rational least = null;
            for (int i = 0; i < m; i++) {
                if (table[i][in].signum() > 0) {
                    Rational r = table[i][n].over(table[i][in]);
                    int c = least == null ? -1 : r.compareTo(least);
                    if (c < 0 || c == 0 && basis[i] < basis[out]) {
                        out = i;
                        least = r;
                    }
                }
            }
            // What is missing cannot fall for ever, so there is always a row.
            Rational by = table[out][in];
            for (int j = 0; j <= n; j++) {
                table[out][j] = table[out][j].over(by);
            }
            for (int i = 0; i <= m; i++) {
                Rational c = table[i][in];
                if (i != out && !c.isZero()) {
                    for (int j = 0; j <= n; j++) {
                        if (!table[out][j].isZero()) {
                            table[i][j] = table[i][j].minus(table[out][j].times(c));
                        }
                    }
                }
            }
            basis[out] = in;
        }
        return true;
    }
}

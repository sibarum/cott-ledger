package sibarum.cott.ledger;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * What can be made from a few things. In the scope of {@code x} and {@code r} are whole numbers and fractions, {@code x} and {@code r}, and
 * whatever comes of adding, subtracting and multiplying those. One over {@code x} is not, unless it can be made without dividing.
 *
 * <p>An entry is in it if it is written so, if it was said to be the same as one that is, or if it comes to such a sum by the laws. It is not in it
 * if nothing fits once it is said to be ({@link #cannotBe}). Otherwise it is not settled, since a line could still say either.
 */
final class Scopes {

    /** A scope as typed, and the entries it is made from. */
    record Scope(String text, List<Integer> from) {}

    /** Whether it is in the scope, and what has to be so for that. */
    record Told(Answer<Boolean> isIn, List<String> when) {}

    private static final Told NOT_SETTLED = new Told(Answer.of(Set.of(true, false)), List.of());

    /** Products of more than this many of what a scope is made from are not tried, nor more of them than this. */
    private static final int MAX_FACTORS = 6;
    private static final int MAX_MADE = 200;
    /** No more letters than this are tried for what goes past everything in a scope. */
    private static final int MAX_PAST = 8;

    private final Ledger ledger;
    private final Ordinary ordinary;

    Scopes(Ledger ledger, Ordinary ordinary) {
        this.ledger = ledger;
        this.ordinary = ordinary;
    }

    /** Without {@code laws}, only by how it is written and by what was said to be the same. */
    Told isIn(int x, Scope scope, boolean laws) {
        boolean[] in = written(scope.from(), false);
        if (in[x]) {
            return new Told(Answer.of(Set.of(true)), List.of());
        }
        if (!laws) {
            return NOT_SETTLED;
        }
        try {
            return byLaws(x, scope, in);
        } catch (Algebra.TooLarge e) {
            return NOT_SETTLED;
        }
    }

    // ---- as written ----

    /** What is made from these as it is written. If {@code whole}, fractions are not among the numbers, but for those that are whole. */
    boolean[] written(List<Integer> from, boolean whole) {
        boolean[] in = new boolean[ledger.size()];
        from.forEach(id -> in[id] = true);
        for (boolean changed = true; changed;) {
            boolean[] before = in.clone();
            for (int id = 0; id < in.length; id++) {
                in[id] |= isMade(id, in, whole);
            }
            for (Ledger.Equation e : ledger.equations()) {
                boolean either = in[e.left()] || in[e.right()];
                in[e.left()] = either;
                in[e.right()] = either;
            }
            changed = !Arrays.equals(before, in);
        }
        return in;
    }

    private boolean isMade(int id, boolean[] in, boolean whole) {
        return switch (ledger.entry(id)) {
            case Entry.Whole _ -> true;
            case Entry.Closed c -> in[c.left()] && in[c.right()];
            case Entry.Completed c -> c.op() == Op.ADD ? in[c.total()] && in[c.side()]
                    : whole(c.total()) != null && whole(c.side()) != null && whole(c.side()).signum() != 0
                            && (!whole || whole(c.total()).mod(whole(c.side()).abs()).signum() == 0);
            case Entry.Acted a -> in[a.value()] && (a.join() == Op.ADD ? in[a.number()]
                    : whole(a.number()) != null && whole(a.number()).signum() >= 0);
            case Entry.Opened _ -> false;
            case Entry.Unknown _ -> ledger.definition(id).isPresent() && in[ledger.definition(id).getAsInt()];
        };
    }

    private BigInteger whole(int id) {
        return ledger.entry(id) instanceof Entry.Whole w ? w.value() : null;
    }

    // ---- by the laws ----

    private Told byLaws(int x, Scope scope, boolean[] in) {
        TreeSet<Integer> from = new TreeSet<>(scope.from());
        for (int id = 0; id < in.length; id++) {
            if (in[id] && ledger.entry(id) instanceof Entry.Unknown) {
                from.add(id);
            }
        }
        List<Integer> ids = new ArrayList<>(from);
        ids.add(x);
        Ordinary.Shapes shapes = ordinary.shapes(ids);
        Words it = shapes.words().get(x);
        if (it == null) {
            return NOT_SETTLED;
        }
        List<Words> parts = from.stream().map(shapes.words()::get).filter(w -> w != null && !w.isNumber()).distinct().toList();
        Products products = products(parts, shapes.rules());
        Map<Words.Term, Words> rows = products.rows();
        // There may be more factors in it than were tried, but if every letter in it is in the scope then so is all of it.
        if (it.reduced(rows).isZero() || it.unknowns().stream().allMatch(v -> Words.of(Poly.variable(v)).reduced(rows).isZero())
                && it.letters().stream().allMatch(v -> Words.letter(v).reduced(rows).isZero())) {
            return new Told(Answer.of(Set.of(true)), ordinary.when(x));
        }
        // What is made from something with no value could be anything.
        if (scope.from().stream().allMatch(id -> shapes.words().get(id) != null) && cannotBe(it, parts, products, shapes.rules())) {
            Set<String> when = new LinkedHashSet<>(ordinary.when(x));
            scope.from().forEach(id -> when.addAll(ordinary.when(id)));
            return new Told(Answer.of(Set.of(false)), List.copyOf(when));
        }
        return NOT_SETTLED;
    }

    /**
     * Whether nothing fits once {@code it} is said to be in the scope. Then it goes past whatever goes past all that the scope is made from. And if
     * the products are all there are, it is so many of each of them, where how many is a fraction.
     */
    private boolean cannotBe(Words it, List<Words> parts, Products products, Rules rules) {
        List<Words> then = new ArrayList<>();
        List<Words> past = new ArrayList<>(parts);
        rules.letters().forEach(v -> past.add(Words.letter(v)));
        past.stream().distinct().filter(w -> parts.stream().allMatch(p -> rules.reduce(apart(w, p)).isZero())).limit(MAX_PAST)
                .forEach(w -> then.add(apart(w, it)));
        List<Integer> many = new ArrayList<>();
        if (products.isAll()) {
            Words sum = Words.ZERO;
            for (Words made : products.made()) {
                // No entry has these ids.
                many.add(ledger.size() + many.size());
                sum = sum.plus(Words.of(Poly.variable(many.getLast())).times(made));
            }
            then.add(sum.minus(it));
        }
        Rules all = rules.with(then.toArray(Words[]::new));
        if (all.clashes()) {
            return true;
        }
        List<Poly> zero = all.ordinary();
        return many.stream().anyMatch(id -> Ordinary.only(zero, id).filter(p -> Ordinary.fractions(p, id).isEmpty()).isPresent());
    }

    private static Words apart(Words a, Words b) {
        return a.times(b).minus(b.times(a));
    }

    /**
     * Products of what a scope is made from, none a sum of the others, and the same with the ones before each taken out of it as far as they are in
     * it, by their greatest term. If {@code isAll}, every other product is a sum of these.
     */
    private record Products(List<Words> made, Map<Words.Term, Words> rows, boolean isAll) {}

    private static Products products(List<Words> parts, Rules rules) {
        List<Words> all = new ArrayList<>(List.of(Words.ONE));
        boolean dropped = false;
        Map<Words.Term, Words> rows = new HashMap<>();
        rows.put(Words.Term.ONE, Words.ONE);
        List<Words> last = List.of(Words.ONE);
        for (int n = 0; n < MAX_FACTORS && !last.isEmpty(); n++) {
            List<Words> next = new ArrayList<>();
            for (Words a : last) {
                for (Words b : parts) {
                    if (rows.size() >= MAX_MADE) {
                        return new Products(all, rows, false);
                    }
                    try {
                        Words made = rules.reduce(a.times(b));
                        Words row = made.reduced(rows);
                        // What is a sum of others gives nothing new when multiplied further either.
                        if (!row.isZero()) {
                            rows.put(row.lead(), row);
                            next.add(made);
                            all.add(made);
                        }
                    } catch (Algebra.TooLarge e) {
                        // It is left out, and less is found.
                        dropped = true;
                    }
                }
            }
            last = next;
        }
        return new Products(all, rows, last.isEmpty() && !dropped);
    }
}

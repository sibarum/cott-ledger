package sibarum.cott.ledger;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;

/**
 * What sums of words that are all zero make together, as rules that replace the first product in each by the rest. It is {@link Basis} where
 * order matters.
 *
 * <p>Such rules can go on for ever, so finding them stops after so much work. Every rule found holds all the same. So two things that come to
 * the same are the same, and what makes {@code 1} zero cannot be, but where neither is found nothing follows.
 *
 * <p>Some words may be said not to be zero. Rules that make one of them zero cannot be either.
 */
final class Rules {

    /** More terms than this written down in finding rules, or longer words, and it stops. */
    private static final int MAX_STEPS = 20_000;
    private static final int MAX_WORD = 10;
    private static final int MAX_POWERS = 8;
    private static final int MAX_WORDS = 64;

    /** A letter that no ledger has, for what undoes something. */
    private static final int SPARE = Integer.MAX_VALUE;

    /** {@code lead} may be replaced by {@code rest}. */
    private record Rule(Words.Term lead, Words rest) {

        Words zero() {
            return new Words(Map.of(lead, Rational.ONE)).minus(rest);
        }
    }

    /** Everything that the rules found depend on. */
    private record Asked(List<Words> from, List<Words> notZero, Integer solving) {}

    /** What was found. */
    private record Found(List<Rule> rules, boolean clashes) {}

    /** How many are kept, those asked for last. */
    private static final int MAX_KEPT = 512;

    /** What was found before. A session is worked out again for every line, and mostly comes to the same rules. */
    private static final Map<Asked, Found> KEPT = new LinkedHashMap<>(16, 0.75f, true) {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(Map.Entry<Asked, Found> eldest) {
            return size() > MAX_KEPT;
        }
    };

    static final Rules NONE = new Rules(List.of(), List.of());

    private final List<Words> from;
    private final List<Words> notZero;
    /** Of two products the greater is replaced. */
    private final Comparator<Words.Term> order;
    private final Integer solving;
    private final List<Rule> rules = new ArrayList<>();
    private boolean clashes;
    private int steps;

    Rules(Collection<Words> zero, Collection<Words> notZero) {
        this(zero, notZero, null);
    }

    /** {@code solving} is the letter that everything is to be said without, or {@code null}. */
    private Rules(Collection<Words> zero, Collection<Words> notZero, Integer solving) {
        this.solving = solving;
        this.order = solving == null ? Words.ORDER : Comparator.<Words.Term>comparingInt(t -> java.util.Collections.frequency(t.word(), solving))
                .thenComparing(Words.ORDER);
        this.from = List.copyOf(zero);
        this.notZero = List.copyOf(notZero);
        Asked asked = new Asked(this.from, this.notZero, solving);
        Found before;
        synchronized (KEPT) {
            before = KEPT.get(asked);
        }
        if (before != null) {
            rules.addAll(before.rules());
            clashes = before.clashes();
            return;
        }
        find();
        clashes |= this.notZero.stream().anyMatch(this::isZero);
        synchronized (KEPT) {
            KEPT.put(asked, new Found(List.copyOf(rules), clashes));
        }
    }

    private boolean hasSolving(Words w) {
        return w.terms().keySet().stream().anyMatch(t -> t.word().contains(solving));
    }

    private Words.Term lead(Words w) {
        Words.Term out = null;
        for (Words.Term t : w.terms().keySet()) {
            if (out == null || order.compare(t, out) > 0) {
                out = t;
            }
        }
        return java.util.Objects.requireNonNull(out);
    }

    private boolean isZero(Words w) {
        try {
            return reduce(w).isZero();
        } catch (Algebra.TooLarge e) {
            return false;
        }
    }

    /** Whether they make {@code 1} zero, or anything that was said not to be. */
    boolean clashes() {
        return clashes;
    }

    Rules with(Words... more) {
        List<Words> all = new ArrayList<>(from);
        all.addAll(List.of(more));
        return new Rules(all, notZero, solving);
    }

    /**
     * {@code w} said without {@code letter}, as far as the rules get. They would put a letter for what it is made of, since that is longer. So they
     * are made again, with a product that has the letter in it more often greater than any that has it less often, however long. What is then
     * left is worked out once more by all that was said without the letter, as the others may have stopped early.
     */
    Words without(int letter, Words w) {
        Words out = new Rules(from, notZero, letter).reduce(w);
        return new Rules(from.stream().filter(z -> !z.letters().contains(letter)).toList(), List.of()).reduce(out);
    }

    List<Words> said() {
        return from;
    }

    /** Every letter in what was said. */
    TreeSet<Integer> letters() {
        TreeSet<Integer> out = new TreeSet<>();
        from.forEach(w -> out.addAll(w.letters()));
        return out;
    }

    /** What the rules say of ordinary unknowns alone. */
    List<Poly> ordinary() {
        return rules.stream().map(Rule::zero).filter(Words::isOrdinary).map(Words::ordinary).toList();
    }

    Words reduce(Words w) {
        Words rest = w;
        Words out = Words.ZERO;
        int work = 0;
        while (!rest.isZero()) {
            Words.Term lead = lead(rest);
            Words first = new Words(Map.of(lead, rest.terms().get(lead)));
            rest = rest.minus(first);
            Words by = replaced(lead);
            if (by == null) {
                out = out.plus(first);
            } else {
                rest = rest.plus(by.scale(first.terms().get(lead)));
                work += by.terms().size() + rest.terms().size();
                if (work > MAX_STEPS) {
                    throw new Algebra.TooLarge("what the lines make together is too large to work out");
                }
            }
        }
        steps += work;
        return out;
    }

    /** What undoes {@code w} from either side, if the rules say what it is. */
    Optional<Words> reciprocal(Words w) {
        Words t = Words.letter(SPARE);
        Words out = undoing(w).reduce(t);
        return !out.letters().contains(SPARE) && reduce(out.times(w)).equals(Words.ONE) && reduce(w.times(out)).equals(Words.ONE)
                ? Optional.of(out) : Optional.empty();
    }

    /** {@code top} over {@code bottom}, which is ordinary and has to be other than zero. */
    record Over(Words top, Poly bottom) {}

    /**
     * What undoes {@code w} wherever something ordinary is not zero. If the powers of {@code w} up to some {@code n} are not independent, as
     * in {@code a + b * w + c * w^2 = 0}, then {@code w} times {@code -(b + c * w)} is {@code a}, from either side.
     */
    Optional<Over> reciprocalIf(Words w) {
        try {
            List<Map<List<Integer>, Poly>> rows = new ArrayList<>();
            List<List<Integer>> pivots = new ArrayList<>();
            List<List<Poly>> made = new ArrayList<>();
            List<Words> powers = new ArrayList<>();
            Words power = Words.ONE;
            for (int n = 0; n <= MAX_POWERS; n++) {
                powers.add(power);
                Map<List<Integer>, Poly> row = byWord(power);
                List<Poly> by = new ArrayList<>(java.util.Collections.nCopies(MAX_POWERS + 1, Poly.ZERO));
                by.set(n, Poly.ONE);
                for (int k = 0; k < rows.size(); k++) {
                    Poly here = row.get(pivots.get(k));
                    if (here != null) {
                        Poly there = rows.get(k).get(pivots.get(k));
                        Map<List<Integer>, Poly> next = new HashMap<>();
                        row.forEach((word, p) -> next.put(word, p.times(there)));
                        rows.get(k).forEach((word, p) -> next.merge(word, p.times(here).scale(Rational.of(-1)), Poly::plus));
                        next.values().removeIf(Poly::isZero);
                        row = next;
                        for (int j = 0; j <= n; j++) {
                            by.set(j, by.get(j).times(there).minus(made.get(k).get(j).times(here)));
                        }
                        if (row.values().stream().anyMatch(Rules::isLong) || by.stream().anyMatch(Rules::isLong)) {
                            return Optional.empty();
                        }
                        Poly shared = shared(row.values(), shared(by, Poly.ZERO));
                        row.replaceAll((_, p) -> Basis.divide(p, shared));
                        by.replaceAll(p -> Basis.divide(p, shared));
                    }
                }
                if (row.isEmpty()) {
                    return over(w, powers, by);
                }
                if (row.size() > MAX_WORDS) {
                    return Optional.empty();
                }
                Map<List<Integer>, Poly> found = row;
                // A number is best to go by, as it is never zero.
                pivots.add(row.keySet().stream().min(java.util.Comparator.<List<Integer>>comparingInt(t -> found.get(t).terms().size())
                        .thenComparing(t -> !found.get(t).isNumber()).thenComparing(Object::toString)).orElseThrow());
                // Otherwise the numbers in front get twice as long with every row.
                Rational size = row.get(pivots.getLast()).whole();
                row.replaceAll((_, p) -> p.scale(size));
                by.replaceAll(p -> p.scale(size));
                rows.add(row);
                made.add(by);
                power = reduce(power.times(w));
            }
        } catch (Algebra.TooLarge e) {
            // Nothing is claimed then.
        }
        return Optional.empty();
    }

    private static boolean isLong(Poly p) {
        return p.terms().size() > MAX_WORDS;
    }

    private Optional<Over> over(Words w, List<Words> powers, List<Poly> by) {
        Words top = Words.ZERO;
        for (int k = 1; k < powers.size(); k++) {
            top = top.minus(Words.of(by.get(k)).times(powers.get(k - 1)));
        }
        Over out = lowest(reduce(top), by.getFirst());
        Words bottom = Words.of(out.bottom());
        return !reduce(bottom).isZero() && reduce(out.top().times(w).minus(bottom)).isZero()
                && reduce(w.times(out.top()).minus(bottom)).isZero() ? Optional.of(out) : Optional.empty();
    }

    /** The same fraction, with nothing in both parts, and whole numbers below, the first of them above zero. */
    static Over lowest(Words top, Poly bottom) {
        if (bottom.isZero()) {
            return new Over(top, bottom);
        }
        Map<List<Integer>, Poly> parts = byWord(top);
        Poly shared = shared(parts.values(), bottom);
        Poly below = Basis.divide(bottom, shared);
        Rational by = below.whole();
        Words sign = Words.of(below);
        if (sign.terms().get(sign.lead()).signum() < 0) {
            by = by.negate();
        }
        Words out = Words.ZERO;
        for (var e : parts.entrySet()) {
            Words word = new Words(Map.of(new Words.Term(Map.of(), e.getKey()), by));
            out = out.plus(Words.of(Basis.divide(e.getValue(), shared)).times(word));
        }
        return new Over(out, below.scale(by));
    }

    private static Map<List<Integer>, Poly> byWord(Words w) {
        Map<List<Integer>, Poly> out = new HashMap<>();
        w.terms().forEach((t, c) -> out.merge(t.word(), new Poly(Map.of(t.ordinary(), c)), Poly::plus));
        return out;
    }

    /** What goes into all of these and {@code with}, where zero says nothing. */
    private static Poly shared(Collection<Poly> polys, Poly with) {
        Poly out = with;
        for (Poly p : polys) {
            if (out.isNumber() && !out.isZero()) {
                return Poly.ONE;
            }
            out = p.isZero() ? out : out.isZero() ? p : Basis.gcd(out, p);
            // The numbers in front say nothing, and would only get longer.
            out = out.scale(out.whole());
        }
        return out.isNumber() ? Poly.ONE : out;
    }

    /** Whether nothing can undo {@code w}. */
    boolean cannotBeUndone(Words w) {
        return undoing(w).clashes();
    }

    private Rules undoing(Words w) {
        Words t = Words.letter(SPARE);
        return with(t.times(w).minus(Words.ONE), w.times(t).minus(Words.ONE));
    }

    /** The term after one rule, or {@code null} if none fits it. */
    private Words replaced(Words.Term t) {
        for (Rule r : rules) {
            if (divides(r.lead().ordinary(), t.ordinary())) {
                int at = java.util.Collections.indexOfSubList(t.word(), r.lead().word());
                if (at >= 0) {
                    return around(t.word().subList(0, at), over(t.ordinary(), r.lead().ordinary()), r.rest(),
                            t.word().subList(at + r.lead().word().size(), t.word().size()));
                }
            }
        }
        return null;
    }

    private void find() {
        List<Words> todo = new ArrayList<>(from);
        Map<Words, Words.Term> leads = new IdentityHashMap<>();
        boolean turn = false;
        try {
            while (!todo.isEmpty() && steps < MAX_STEPS) {
                // The shortest first, whichever is replaced. Those without the letter to solve for may never end, so every other time it is
                // the shortest of those with it.
                turn = !turn;
                boolean its = turn && solving != null && todo.stream().anyMatch(this::hasSolving);
                Words next = null;
                for (Words w : todo) {
                    if (w.isZero()) {
                        next = w;
                        break;
                    }
                    if ((!its || hasSolving(w)) && (next == null || Words.ORDER.compare(
                            leads.computeIfAbsent(w, this::lead), leads.computeIfAbsent(next, this::lead)) < 0)) {
                        next = w;
                    }
                }
                todo.remove(next);
                leads.remove(next);
                steps++;
                next = reduce(next);
                if (next.isZero()) {
                    continue;
                }
                if (next.isNumber()) {
                    clashes = true;
                    return;
                }
                Words.Term lead = lead(next);
                Words zero = next.scale(Rational.ONE.over(next.terms().get(lead)));
                Rule rule = new Rule(lead, new Words(Map.of(lead, Rational.ONE)).minus(zero));
                // A rule whose product the new one also replaces is worked out again.
                for (Rule r : List.copyOf(rules)) {
                    if (divides(lead.ordinary(), r.lead().ordinary())
                            && java.util.Collections.indexOfSubList(r.lead().word(), lead.word()) >= 0) {
                        rules.remove(r);
                        todo.add(r.zero());
                    }
                }
                rules.add(rule);
                for (Rule r : rules) {
                    meet(rule, r, todo);
                    if (r != rule) {
                        meet(r, rule, todo);
                    }
                }
            }
        } catch (Algebra.TooLarge e) {
            // What was found so far still holds.
            steps = MAX_STEPS;
        }
        if (!clashes && !todo.isEmpty()) {
            asSaid();
        }
    }

    /** Finding rules stopped early, and may not have come to all that was said. Each of those is a rule too, though what it makes with others is not looked for. */
    private void asSaid() {
        for (Words w : from) {
            try {
                Words next = reduce(w);
                if (next.isZero()) {
                    continue;
                }
                if (next.isNumber()) {
                    clashes = true;
                    return;
                }
                Words.Term lead = lead(next);
                Words zero = next.scale(Rational.ONE.over(next.terms().get(lead)));
                rules.add(new Rule(lead, new Words(Map.of(lead, Rational.ONE)).minus(zero)));
            } catch (Algebra.TooLarge e) {
                // Then this one is left out, as it was.
            }
        }
    }

    /** Every word that ends as {@code a} does and starts as {@code b} does, or has {@code b} inside {@code a}, comes out in two ways. */
    private static void meet(Rule a, Rule b, List<Words> todo) {
        List<Integer> x = a.lead().word();
        List<Integer> y = b.lead().word();
        Map<Integer, Integer> all = new HashMap<>(a.lead().ordinary());
        b.lead().ordinary().forEach((v, n) -> all.merge(v, n, Math::max));
        Map<Integer, Integer> forA = over(all, a.lead().ordinary());
        Map<Integer, Integer> forB = over(all, b.lead().ordinary());
        for (int k = 1; k < Math.min(x.size(), y.size()); k++) {
            if (x.size() + y.size() - k <= MAX_WORD && x.subList(x.size() - k, x.size()).equals(y.subList(0, k))) {
                todo.add(around(List.of(), forA, a.rest(), y.subList(k, y.size()))
                        .minus(around(x.subList(0, x.size() - k), forB, b.rest(), List.of())));
            }
        }
        if (a != b && y.size() <= x.size()) {
            for (int at = 0; at + y.size() <= x.size(); at++) {
                if (x.subList(at, at + y.size()).equals(y)) {
                    todo.add(around(List.of(), forA, a.rest(), List.of())
                            .minus(around(x.subList(0, at), forB, b.rest(), x.subList(at + y.size(), x.size()))));
                    if (y.isEmpty()) {
                        return;
                    }
                }
            }
        }
    }

    private static Words around(List<Integer> before, Map<Integer, Integer> beside, Words w, List<Integer> after) {
        Words left = new Words(Map.of(new Words.Term(beside, List.copyOf(before)), Rational.ONE));
        return left.times(w).times(new Words(Map.of(new Words.Term(Map.of(), List.copyOf(after)), Rational.ONE)));
    }

    private static boolean divides(Map<Integer, Integer> a, Map<Integer, Integer> b) {
        for (var e : a.entrySet()) {
            if (b.getOrDefault(e.getKey(), 0) < e.getValue()) {
                return false;
            }
        }
        return true;
    }

    private static Map<Integer, Integer> over(Map<Integer, Integer> a, Map<Integer, Integer> b) {
        Map<Integer, Integer> out = new HashMap<>();
        a.forEach((v, n) -> {
            if (n > b.getOrDefault(v, 0)) {
                out.put(v, n - b.getOrDefault(v, 0));
            }
        });
        return Map.copyOf(out);
    }
}

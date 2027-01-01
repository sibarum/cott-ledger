package sibarum.cott.ledger;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.TreeSet;

/**
 * A Gröbner basis of polynomials that are all zero: everything they make, written so that it can be read. Found by Buchberger's method.
 *
 * <p>The variables are in blocks. What can be said without the first blocks is said without them, so putting a variable first solves for it, and
 * putting everything else first asks what is known about one alone.
 */
final class Basis {

    /** A variable that no ledger has, for asking whether something can be other than zero. */
    static final int SPARE = -1;

    /** More terms than this written down in finding a basis is not worked out. */
    private static final int MAX_STEPS = 100_000;

    /** A polynomial, and the product that comes first in it. */
    private record Led(Poly poly, Map<Integer, Integer> lead) {}

    /** Two that share something in front. {@code at} is when they were found, and of two that come equally early the older is first. */
    private record Two(Led a, Led b, Map<Integer, Integer> both, int at) {}

    /** Everything that a basis depends on. The order of the polynomials only decides how much work it takes. */
    private record Asked(List<Poly> polys, List<List<Integer>> first) {}

    /** What was found, and how much was written down for it, which counts towards what may still be. */
    private record Found(List<Led> all, int steps) {}

    /** How many are kept, those asked for last. */
    private static final int MAX_KEPT = 512;

    /** What was found before, as in {@link Rules}. What is too large to work out is not kept. */
    private static final Map<Asked, Found> KEPT = new LinkedHashMap<>(16, 0.75f, true) {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(Map.Entry<Asked, Found> eldest) {
            return size() > MAX_KEPT;
        }
    };

    private final Comparator<Map<Integer, Integer>> order;
    private List<Led> all = new ArrayList<>();
    private int steps;
    private int pairs;

    Basis(Collection<Poly> polys, List<List<Integer>> first) {
        List<List<Integer>> blocks = new ArrayList<>(first);
        TreeSet<Integer> rest = new TreeSet<>();
        polys.forEach(p -> rest.addAll(p.variables()));
        first.forEach(rest::removeAll);
        blocks.add(List.copyOf(rest));
        this.order = order(blocks);
        Asked asked = new Asked(List.copyOf(polys), first.stream().map(List::copyOf).toList());
        Found before;
        synchronized (KEPT) {
            before = KEPT.get(asked);
        }
        if (before != null) {
            all = before.all();
            steps = before.steps();
            return;
        }
        find(polys);
        all = List.copyOf(all);
        synchronized (KEPT) {
            KEPT.put(asked, new Found(all, steps));
        }
    }

    Basis(Collection<Poly> polys) {
        this(polys, List.of());
    }

    List<Poly> polys() {
        return all.stream().map(Led::poly).toList();
    }

    /** Whether they make {@code 1}, so that nothing fits them all. */
    boolean clashes() {
        return all.size() == 1 && all.getFirst().poly().isNumber();
    }

    Poly reduce(Poly p) {
        Poly rest = p;
        Map<Map<Integer, Integer>, Rational> out = new HashMap<>();
        while (!rest.isZero()) {
            Map<Integer, Integer> lead = lead(rest);
            Rational c = rest.terms().get(lead);
            Led by = null;
            for (Led l : all) {
                if (divides(l.lead(), lead)) {
                    by = l;
                    break;
                }
            }
            if (by == null) {
                out.put(lead, c);
                rest = rest.minus(new Poly(Map.of(lead, c)));
            } else {
                step(rest.terms().size() + by.poly().terms().size());
                rest = rest.minus(by.poly().times(over(lead, by.lead()), c));
            }
        }
        return new Poly(out);
    }

    // ---- questions ----

    /** Whether {@code p} is zero wherever these are. */
    static boolean vanishes(Poly p, List<Poly> zero) {
        if (p.isNumber() || zero.isEmpty()) {
            return p.isZero();
        }
        return new Basis(with(zero, other(p))).clashes();
    }

    /** Whether {@code p} is zero nowhere that these are. */
    static boolean never(Poly p, List<Poly> zero) {
        return p.isNumber() ? !p.isZero() : !zero.isEmpty() && new Basis(with(zero, p)).clashes();
    }

    /** What is left to say once the places where {@code p} is zero are left out. */
    static List<Poly> without(List<Poly> zero, Poly p) {
        if (p.isNumber()) {
            return p.isZero() ? List.of(Poly.ONE) : zero;
        }
        if (zero.isEmpty()) {
            return zero;
        }
        return new Basis(with(zero, other(p)), List.of(List.of(SPARE))).polys().stream()
                .filter(q -> q.degree(SPARE) == 0).toList();
    }

    /** What {@code p} is multiplied by to give {@code 1}, if these make that a polynomial. */
    static Optional<Poly> reciprocal(Poly p, List<Poly> zero, List<List<Integer>> first) {
        if (p.isNumber()) {
            return p.isZero() ? Optional.empty() : Optional.of(Poly.of(Rational.ONE.over(p.number())));
        }
        if (zero.isEmpty()) {
            return Optional.empty();
        }
        List<List<Integer>> blocks = new ArrayList<>(List.of(List.of(SPARE)));
        blocks.addAll(first);
        for (Poly q : new Basis(with(zero, other(p)), blocks).polys()) {
            Poly front = q.part(SPARE, 1);
            if (q.degree(SPARE) == 1 && front.isNumber()) {
                return Optional.of(q.part(SPARE, 0).scale(Rational.of(-1).over(front.number())));
            }
        }
        return Optional.empty();
    }

    /** The greatest common divisor, through the least that both divide. */
    static Poly gcd(Poly a, Poly b) {
        if (a.isNumber() || b.isNumber()) {
            return Poly.ONE;
        }
        Poly t = Poly.variable(SPARE);
        for (Poly q : new Basis(List.of(t.times(a), Poly.ONE.minus(t).times(b)), List.of(List.of(SPARE))).polys()) {
            if (q.degree(SPARE) == 0) {
                return divide(a.times(b), q);
            }
        }
        throw new IllegalStateException("two polynomials always divide their product");
    }

    /** {@code a} divided by {@code b}, which goes into it. */
    static Poly divide(Poly a, Poly b) {
        if (b.isNumber()) {
            return a.scale(Rational.ONE.over(b.number()));
        }
        Comparator<Map<Integer, Integer>> order = order(List.of(List.copyOf(union(a, b))));
        Map<Integer, Integer> front = b.terms().keySet().stream().max(order).orElseThrow();
        Rational size = b.terms().get(front);
        Poly rest = a;
        Map<Map<Integer, Integer>, Rational> out = new HashMap<>();
        while (!rest.isZero()) {
            Map<Integer, Integer> lead = rest.terms().keySet().stream().max(order).orElseThrow();
            Rational c = rest.terms().get(lead).over(size);
            if (!divides(front, lead)) {
                throw new ArithmeticException("it does not go into it");
            }
            Map<Integer, Integer> m = over(lead, front);
            out.put(m, c);
            rest = rest.minus(b.times(m, c));
        }
        return new Poly(out);
    }

    private static TreeSet<Integer> union(Poly a, Poly b) {
        TreeSet<Integer> out = a.variables();
        out.addAll(b.variables());
        return out;
    }

    /** Zero only where {@code p} is not. */
    private static Poly other(Poly p) {
        return Poly.ONE.minus(Poly.variable(SPARE).times(p));
    }

    private static List<Poly> with(List<Poly> zero, Poly p) {
        List<Poly> out = new ArrayList<>(zero);
        out.add(p);
        return out;
    }

    // ---- finding it ----

    private void find(Collection<Poly> polys) {
        PriorityQueue<Two> todo = new PriorityQueue<>((x, y) -> {
            int c = order.compare(x.both(), y.both());
            return c != 0 ? c : Integer.compare(x.at(), y.at());
        });
        for (Poly p : polys) {
            add(reduce(p), todo);
        }
        while (!todo.isEmpty() && !clashes()) {
            Two next = todo.remove();
            Poly a = next.a().poly().times(over(next.both(), next.a().lead()), Rational.ONE);
            Poly b = next.b().poly().times(over(next.both(), next.b().lead()), Rational.ONE);
            step(a.terms().size() + b.terms().size());
            add(reduce(a.minus(b)), todo);
        }
        tidy();
    }

    private void add(Poly p, PriorityQueue<Two> todo) {
        if (p.isZero() || clashes()) {
            return;
        }
        if (p.isNumber()) {
            all = new ArrayList<>(List.of(new Led(Poly.ONE, Map.of())));
            return;
        }
        Led l = led(p);
        for (Led o : all) {
            // Two that share nothing in front make nothing new.
            if (l.lead().keySet().stream().anyMatch(o.lead()::containsKey)) {
                Map<Integer, Integer> both = new HashMap<>(l.lead());
                o.lead().forEach((v, n) -> both.merge(v, n, Math::max));
                todo.add(new Two(l, o, Map.copyOf(both), pairs++));
            }
        }
        all.add(l);
    }

    /** Leaves out what the others already say, and reduces each by the others. */
    private void tidy() {
        List<Led> kept = new ArrayList<>();
        all.sort((x, y) -> order.compare(x.lead(), y.lead()));
        for (Led l : all) {
            if (kept.stream().noneMatch(k -> divides(k.lead(), l.lead()))) {
                kept.add(l);
            }
        }
        for (int i = 0; i < kept.size(); i++) {
            Led l = kept.get(i);
            all = new ArrayList<>(kept);
            all.remove(i);
            kept.set(i, led(reduce(l.poly())));
        }
        all = kept;
    }

    private Led led(Poly p) {
        Map<Integer, Integer> lead = lead(p);
        return new Led(p.scale(Rational.ONE.over(p.terms().get(lead))), lead);
    }

    private Map<Integer, Integer> lead(Poly p) {
        Map<Integer, Integer> out = null;
        for (Map<Integer, Integer> m : p.terms().keySet()) {
            if (out == null || order.compare(m, out) > 0) {
                out = m;
            }
        }
        return java.util.Objects.requireNonNull(out);
    }

    private void step(int terms) {
        steps += terms;
        if (steps > MAX_STEPS) {
            throw new Algebra.TooLarge("what the lines make together is too large to work out");
        }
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
            int left = n - b.getOrDefault(v, 0);
            if (left > 0) {
                out.put(v, left);
            }
        });
        return Map.copyOf(out);
    }

    /** By how much of the first block there is, then by its variables in turn, then the next block. */
    private static Comparator<Map<Integer, Integer>> order(List<List<Integer>> blocks) {
        return (x, y) -> {
            for (List<Integer> block : blocks) {
                int total = 0;
                for (int v : block) {
                    total += x.getOrDefault(v, 0) - y.getOrDefault(v, 0);
                }
                if (total != 0) {
                    return total;
                }
                for (int v : block) {
                    int c = x.getOrDefault(v, 0) - y.getOrDefault(v, 0);
                    if (c != 0) {
                        return c;
                    }
                }
            }
            return 0;
        };
    }
}

package sibarum.cott.ledger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Unknowns defined through each other where no one of them is on every loop, as in {@code x = x * x - y} with {@code y = y * y - x}.
 * See {@code Mutual.lean}.
 *
 * <p>Each definition is followed round until it comes back to the unknowns, and cleared of what it divides by. Then it says that a
 * polynomial in all of them is zero. A Gröbner basis of those polynomials, found by Buchberger's method, is all that they make, written so
 * that it can be read.
 * <ul>
 * <li>If it holds a number, they make {@code 1}, and nothing fits ({@code clash}).
 * <li>If it says that every unknown but one is a polynomial in that one, and that one a zero of a polynomial of its own, that one is kept like
 * any entry that mentions itself and the others are worked out from it ({@code mutual_kept}). Each unknown is tried as that one, in the order
 * they were written, and the first that will do is used.
 * <li>Otherwise it is not settled.
 * </ul>
 */
final class Mutual {

    /** More steps than this in finding a basis is reported as not settled. */
    private static final int MAX_STEPS = 20_000;

    /** Exponents, one for each unknown, to what is in front. A zero is never kept in front. */
    private record Poly(Map<List<Integer>, Form> terms) {

        boolean isZero() {
            return terms.isEmpty();
        }
    }

    private record Fraction(Poly top, Poly bottom) {}

    /** A division met on the way, by the tops of its two parts. */
    private record Division(Poly total, Poly side) {}

    private final Algebra algebra;
    private final Ledger ledger;
    private final List<Integer> unknowns;
    private final int n;
    private int steps;

    Mutual(Algebra algebra, Ledger ledger, List<Integer> unknowns) {
        this.algebra = algebra;
        this.ledger = ledger;
        this.unknowns = List.copyOf(unknowns);
        this.n = unknowns.size();
    }

    /** What each of the unknowns comes to. They come out together, so all are settled or none is. */
    Map<Integer, Meaning> solve() {
        try {
            List<Division> divisions = new ArrayList<>();
            List<Poly> missing = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                Fraction f = follow(ledger.definition(unknowns.get(i)).orElseThrow(), divisions);
                missing.add(minus(times(variable(i), f.bottom()), f.top()));
            }
            for (int last = 0; last < n; last++) {
                Comparator<List<Integer>> order = order(last);
                List<Poly> basis = basis(missing, order);
                if (basis.size() == 1 && isNumber(basis.getFirst())) {
                    return all(new Meaning.Nothing());
                }
                Optional<Map<Integer, Meaning>> read = read(basis, last, order, divisions);
                if (read.isPresent()) {
                    return read.get();
                }
            }
            return all(new Meaning.Unsettled("no one of " + names() + " says what the others are"));
        } catch (Algebra.CannotSolve e) {
            return all(e.meaning);
        } catch (Algebra.TooLarge e) {
            return all(new Meaning.Unsettled(e.getMessage()));
        }
    }

    private Map<Integer, Meaning> all(Meaning m) {
        Map<Integer, Meaning> out = new LinkedHashMap<>();
        unknowns.forEach(u -> out.put(u, m));
        return out;
    }

    private String names() {
        return String.join(", ", unknowns.stream().map(u -> "#" + u).toList());
    }

    // ---- following the definitions round ----

    private boolean mentionsAny(int id) {
        return unknowns.stream().anyMatch(u -> algebra.mentions(id, u, new HashSet<>()));
    }

    /** The entry as a fraction in the unknowns. Every division that mentions them is added to {@code divisions}, inner ones first. */
    private Fraction follow(int id, List<Division> divisions) throws Algebra.CannotSolve {
        int at = unknowns.indexOf(id);
        if (at >= 0) {
            return new Fraction(variable(at), constant(Form.ONE));
        }
        if (!mentionsAny(id)) {
            Meaning m = algebra.meaning(id);
            if (m instanceof Meaning.Exact e) {
                return new Fraction(constant(e.form()), constant(Form.ONE));
            }
            throw new Algebra.CannotSolve(m instanceof Meaning.Anything
                    ? new Meaning.Unsettled("it uses an entry that could be anything") : m);
        }
        return switch (ledger.entry(id)) {
            case Entry.Closed c -> {
                Fraction l = follow(c.left(), divisions);
                Fraction r = follow(c.right(), divisions);
                yield c.op() == Op.ADD
                        ? new Fraction(plus(times(l.top(), r.bottom()), times(r.top(), l.bottom())), times(l.bottom(), r.bottom()))
                        : new Fraction(times(l.top(), r.top()), times(l.bottom(), r.bottom()));
            }
            case Entry.Completed c -> {
                Fraction t = follow(c.total(), divisions);
                Fraction s = follow(c.side(), divisions);
                if (c.op() == Op.ADD) {
                    yield new Fraction(minus(times(t.top(), s.bottom()), times(s.top(), t.bottom())), times(t.bottom(), s.bottom()));
                }
                yield over(t, s, divisions);
            }
            case Entry.Acted a when a.join() == Op.ADD -> {
                Fraction k = follow(a.number(), divisions);
                Fraction v = follow(a.value(), divisions);
                yield new Fraction(times(k.top(), v.top()), times(k.bottom(), v.bottom()));
            }
            case Entry.Acted a when !mentionsAny(a.number()) -> power(a, divisions);
            case Entry.Acted _ -> throw new Algebra.CannotSolve(new Meaning.Unsettled("a power by one of " + names() + " needs a logarithm"));
            default -> throw new Algebra.CannotSolve(new Meaning.Unsettled(names() + " run through an opened pair"));
        };
    }

    private Fraction power(Entry.Acted a, List<Division> divisions) throws Algebra.CannotSolve {
        Meaning number = algebra.meaning(a.number());
        if (number instanceof Meaning.Nothing) {
            throw new Algebra.CannotSolve(number);
        }
        Rational k = number instanceof Meaning.Exact e && e.form().isRational() ? e.form().constant() : null;
        if (k == null || !k.den().equals(java.math.BigInteger.ONE) || k.abs().compareTo(Rational.of(Algebra.MAX_POWER)) > 0) {
            throw new Algebra.CannotSolve(new Meaning.Unsettled("only whole powers up to " + Algebra.MAX_POWER + " are multiplied out"));
        }
        Fraction base = follow(a.value(), divisions);
        Fraction one = new Fraction(constant(Form.ONE), constant(Form.ONE));
        Fraction out = one;
        for (int i = k.abs().num().intValue(); i > 0; i--) {
            out = new Fraction(times(out.top(), base.top()), times(out.bottom(), base.bottom()));
            if (degree(out.top()) > Algebra.MAX_POWER || degree(out.bottom()) > Algebra.MAX_POWER) {
                throw new Algebra.CannotSolve(new Meaning.Unsettled("its degree is over " + Algebra.MAX_POWER));
            }
        }
        return k.signum() < 0 ? over(one, out, divisions) : out;
    }

    private Fraction over(Fraction total, Fraction side, List<Division> divisions) throws Algebra.CannotSolve {
        if (side.top().isZero()) {
            throw new Algebra.CannotSolve(isNumber(total.top()) && algebra.inverse(total.top().terms().get(zeros())).isPresent()
                    ? new Meaning.Nothing() : new Meaning.Unsettled("zero divides something that may be zero"));
        }
        divisions.add(new Division(total.top(), side.top()));
        return new Fraction(times(total.top(), side.bottom()), times(total.bottom(), side.top()));
    }

    // ---- reading a basis ----

    /**
     * A basis is read if it says that every unknown but {@code last} is a polynomial in {@code last}, and {@code last} a zero of a polynomial
     * of its own. A reduced basis says so in as many polynomials as there are unknowns.
     */
    private Optional<Map<Integer, Meaning>> read(List<Poly> basis, int last, Comparator<List<Integer>> order, List<Division> divisions)
            throws Algebra.CannotSolve {
        if (basis.size() != n) {
            return Optional.empty();
        }
        List<Form> own = null;
        Map<Integer, Poly> rest = new HashMap<>();
        for (Poly g : basis) {
            List<Integer> lead = lead(g, order);
            if (onlyIn(g, last)) {
                own = new ArrayList<>(Collections.nCopies(lead.get(last) + 1, Form.ZERO));
                for (var t : g.terms().entrySet()) {
                    own.set(t.getKey().get(last), t.getValue());
                }
                continue;
            }
            int v = single(lead);
            if (v < 0 || v == last) {
                return Optional.empty();
            }
            Map<List<Integer>, Form> tail = new HashMap<>(g.terms());
            tail.remove(lead);
            if (!onlyIn(new Poly(tail), last)) {
                return Optional.empty();
            }
            rest.put(v, new Poly(tail));
        }
        if (own == null || rest.size() != n - 1) {
            return Optional.empty();
        }
        int degree = own.size() - 1;
        if (degree > Algebra.MAX_WAYS) {
            throw new Algebra.CannotSolve(new Meaning.Unsettled("it has degree " + degree + "; the limit is " + Algebra.MAX_WAYS));
        }
        // The basis is reduced, so its polynomials have 1 in front.
        List<Form> less = own.subList(0, degree).stream().map(Form::negate).toList();
        Form[] values = new Form[n];
        values[last] = degree == 1 ? less.getFirst() : algebra.kept(unknowns.get(last), less);
        for (var e : rest.entrySet()) {
            values[e.getKey()] = at(e.getValue(), values).negate();
        }
        // Inner divisions come first, so a total is known to have a value before its side is asked about.
        for (Division d : divisions) {
            Form side = at(d.side(), values);
            if (algebra.inverse(side).isEmpty()) {
                return Optional.of(all(side.isZero() && algebra.inverse(at(d.total(), values)).isPresent() ? new Meaning.Nothing()
                        : new Meaning.Unsettled("what fits may divide by zero")));
            }
        }
        Map<Integer, Meaning> out = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            out.put(unknowns.get(i), new Meaning.Exact(values[i]));
        }
        return Optional.of(out);
    }

    /** Whether no unknown but {@code last} is in it. */
    private boolean onlyIn(Poly p, int last) {
        for (List<Integer> m : p.terms().keySet()) {
            for (int i = 0; i < n; i++) {
                if (i != last && m.get(i) != 0) {
                    return false;
                }
            }
        }
        return true;
    }

    /** The unknown that is the whole of this product, or {@code -1}. */
    private int single(List<Integer> m) {
        int out = -1;
        for (int i = 0; i < n; i++) {
            if (m.get(i) > 1 || m.get(i) == 1 && out >= 0) {
                return -1;
            }
            if (m.get(i) == 1) {
                out = i;
            }
        }
        return out;
    }

    private Form at(Poly p, Form[] values) {
        Form out = Form.ZERO;
        for (var t : p.terms().entrySet()) {
            Form term = t.getValue();
            for (int i = 0; i < n; i++) {
                for (int k = t.getKey().get(i); k > 0; k--) {
                    term = algebra.times(term, values[i]);
                }
            }
            out = out.plus(term);
        }
        return out;
    }

    // ---- Buchberger ----

    /** Every unknown before {@code last}, in the order written, and then {@code last}: a product with more of an earlier one is higher. */
    private Comparator<List<Integer>> order(int last) {
        return (a, b) -> {
            for (int i = 0; i < n; i++) {
                if (i != last && !a.get(i).equals(b.get(i))) {
                    return Integer.compare(a.get(i), b.get(i));
                }
            }
            return Integer.compare(a.get(last), b.get(last));
        };
    }

    /** The reduced Gröbner basis of what these make. A number in it is {@code 1}, alone. */
    private List<Poly> basis(List<Poly> input, Comparator<List<Integer>> order) throws Algebra.CannotSolve {
        List<Poly> g = new ArrayList<>();
        for (Poly p : input) {
            if (!p.isZero()) {
                g.add(monic(p, order));
            }
        }
        List<int[]> pairs = new ArrayList<>();
        for (int j = 0; j < g.size(); j++) {
            for (int i = 0; i < j; i++) {
                pairs.add(new int[] {i, j});
            }
        }
        while (!pairs.isEmpty()) {
            if (g.stream().anyMatch(Mutual::isNumber)) {
                return List.of(constant(Form.ONE));
            }
            int[] pair = pairs.removeLast();
            Poly f = g.get(pair[0]);
            Poly h = g.get(pair[1]);
            List<Integer> lf = lead(f, order);
            List<Integer> lh = lead(h, order);
            // Buchberger's first criterion: products that share no unknown leave nothing.
            if (coprime(lf, lh)) {
                continue;
            }
            List<Integer> lcm = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                lcm.add(Math.max(lf.get(i), lh.get(i)));
            }
            Poly s = minus(shift(f, Form.ONE, less(lcm, lf)), shift(h, Form.ONE, less(lcm, lh)));
            Poly r = reduce(s, g, order);
            if (!r.isZero()) {
                g.add(monic(r, order));
                for (int i = 0; i < g.size() - 1; i++) {
                    pairs.add(new int[] {i, g.size() - 1});
                }
            }
        }
        if (g.stream().anyMatch(Mutual::isNumber)) {
            return List.of(constant(Form.ONE));
        }
        // Leave out what another's leading product divides, then take each of the rest as far down by the others as it goes.
        List<Poly> least = new ArrayList<>();
        for (int i = 0; i < g.size(); i++) {
            List<Integer> li = lead(g.get(i), order);
            boolean covered = false;
            for (int j = 0; j < g.size() && !covered; j++) {
                List<Integer> lj = lead(g.get(j), order);
                covered = j != i && divides(lj, li) && (!lj.equals(li) || j < i);
            }
            if (!covered) {
                least.add(g.get(i));
            }
        }
        List<Poly> out = new ArrayList<>();
        for (int i = 0; i < least.size(); i++) {
            List<Poly> others = new ArrayList<>(least);
            others.remove(i);
            out.add(reduce(least.get(i), others, order));
        }
        return out;
    }

    /** What is left of {@code p} once nothing in it is divided by a leading product of {@code by}, each with 1 in front. */
    private Poly reduce(Poly p, List<Poly> by, Comparator<List<Integer>> order) {
        Map<List<Integer>, Form> left = new HashMap<>(p.terms());
        Map<List<Integer>, Form> out = new HashMap<>();
        while (!left.isEmpty()) {
            if (++steps > MAX_STEPS) {
                throw new Algebra.TooLarge("finding what " + names() + " make takes over " + MAX_STEPS + " steps");
            }
            List<Integer> m = lead(new Poly(left), order);
            Form c = left.get(m);
            Poly divisor = null;
            for (Poly g : by) {
                if (divides(lead(g, order), m)) {
                    divisor = g;
                    break;
                }
            }
            if (divisor == null) {
                out.put(m, c);
                left.remove(m);
            } else {
                left = new HashMap<>(minus(new Poly(left), shift(divisor, c, less(m, lead(divisor, order)))).terms());
                left.remove(m);
            }
        }
        return new Poly(out);
    }

    private Poly monic(Poly p, Comparator<List<Integer>> order) throws Algebra.CannotSolve {
        Form front = p.terms().get(lead(p, order));
        if (front.equals(Form.ONE)) {
            return p;
        }
        Form by = front.isRational() ? Form.of(Rational.ONE.over(front.constant()))
                : algebra.inverse(front).orElseThrow(() -> new Algebra.CannotSolve(new Meaning.Unsettled("a leading part may be zero")));
        return shift(p, by, zeros());
    }

    // ---- polynomials ----

    private List<Integer> zeros() {
        return Collections.nCopies(n, 0);
    }

    private Poly constant(Form c) {
        return c.isZero() ? new Poly(Map.of()) : new Poly(Map.of(zeros(), c));
    }

    private Poly variable(int i) {
        List<Integer> m = new ArrayList<>(zeros());
        m.set(i, 1);
        return new Poly(Map.of(List.copyOf(m), Form.ONE));
    }

    private static boolean isNumber(Poly p) {
        return p.terms().size() == 1 && p.terms().keySet().iterator().next().stream().allMatch(e -> e == 0);
    }

    private static List<Integer> lead(Poly p, Comparator<List<Integer>> order) {
        return Collections.max(p.terms().keySet(), order);
    }

    private static int degree(Poly p) {
        return p.terms().keySet().stream().mapToInt(m -> m.stream().mapToInt(Integer::intValue).sum()).max().orElse(0);
    }

    private static boolean divides(List<Integer> a, List<Integer> b) {
        for (int i = 0; i < a.size(); i++) {
            if (a.get(i) > b.get(i)) {
                return false;
            }
        }
        return true;
    }

    private static boolean coprime(List<Integer> a, List<Integer> b) {
        for (int i = 0; i < a.size(); i++) {
            if (a.get(i) > 0 && b.get(i) > 0) {
                return false;
            }
        }
        return true;
    }

    private static List<Integer> less(List<Integer> a, List<Integer> b) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < a.size(); i++) {
            out.add(a.get(i) - b.get(i));
        }
        return List.copyOf(out);
    }

    private static Poly plus(Poly a, Poly b) {
        Map<List<Integer>, Form> out = new HashMap<>(a.terms());
        b.terms().forEach((m, c) -> out.merge(m, c, Form::plus));
        out.values().removeIf(Form::isZero);
        return new Poly(out);
    }

    private static Poly minus(Poly a, Poly b) {
        Map<List<Integer>, Form> negated = new HashMap<>();
        b.terms().forEach((m, c) -> negated.put(m, c.negate()));
        return plus(a, new Poly(negated));
    }

    /** {@code p} times {@code c} and the product {@code m}. */
    private Poly shift(Poly p, Form c, List<Integer> m) {
        Map<List<Integer>, Form> out = new HashMap<>();
        for (var t : p.terms().entrySet()) {
            Form front = algebra.times(t.getValue(), c);
            if (!front.isZero()) {
                List<Integer> k = new ArrayList<>();
                for (int i = 0; i < n; i++) {
                    k.add(t.getKey().get(i) + m.get(i));
                }
                out.merge(List.copyOf(k), front, Form::plus);
            }
        }
        out.values().removeIf(Form::isZero);
        return new Poly(out);
    }

    private Poly times(Poly a, Poly b) {
        Poly out = new Poly(Map.of());
        for (var t : b.terms().entrySet()) {
            out = plus(out, shift(a, t.getValue(), t.getKey()));
        }
        return out;
    }
}

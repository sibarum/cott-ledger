package sibarum.cott.ledger;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Exact arithmetic with opened pairs. One rule does all the work: a side {@code a} of a pair with sum {@code s} and
 * product {@code p} has {@code a * a = s * a - p}. No pair is treated specially and none has a name.
 *
 * <p>An entry that mentions itself is kept the same way, whatever its degree: its highest power is so much of the lower ones. A
 * pair is the case of degree two. {@code Kept.lean} shows that this disturbs nothing and says no more than the definition.
 */
final class Algebra {

    /** More independent pairs than this in one question is reported as not settled. Work grows as a power of 2^n. */
    static final int MAX_PAIRS = 5;

    /** The same limit where there are loops: a pair can come out in two ways, and a loop in as many as its degree. */
    static final int MAX_WAYS = 1 << MAX_PAIRS;

    /** Larger powers than this are not multiplied out. */
    static final int MAX_POWER = 256;

    /** Thrown inside the algebra when a question involves too many pairs, and turned into an unsettled answer. */
    static final class TooLarge extends RuntimeException {
        private static final long serialVersionUID = 1L;

        TooLarge(String why) {
            super(why);
        }
    }

    /**
     * A pair or a loop in use, by the id of the side or the unknown that stands for it. {@code rank} puts what it depends on
     * before it. Its highest power is {@code less.get(0) + less.get(1) * itself + ...}, and what comes before each lower power is
     * known.
     */
    record Generator(int rank, List<Form> less) {

        int degree() {
            return less.size();
        }

        boolean isPair() {
            return degree() == 2;
        }

        /** What the two sides of a pair close to. */
        Form sum() {
            return less.get(1);
        }

        Form product() {
            return less.get(0).negate();
        }

        /** The polynomial it is a zero of, lowest power first. */
        List<Form> polynomial() {
            List<Form> out = new ArrayList<>(less.stream().map(Form::negate).toList());
            out.add(Form.ONE);
            return out;
        }
    }

    private record Power(int id, int times) {}

    /** Powers too high to keep, in terms of lower ones. */
    private final Map<Power, Form> powers = new HashMap<>();

    private final Ledger ledger;
    private final Map<Integer, Generator> generators = new LinkedHashMap<>();
    private final Map<Integer, Meaning> known = new HashMap<>();
    private final Set<Integer> inProgress = new HashSet<>();

    Algebra(Ledger ledger) {
        this.ledger = ledger;
    }

    Generator generator(int id) {
        return generators.get(id);
    }

    // ---- what an entry comes to ----

    Meaning meaning(int id) {
        Meaning m = known.get(id);
        if (m != null) {
            return m;
        }
        if (!inProgress.add(id)) {
            return new Meaning.Unsettled("#" + id + " is defined through other entries that depend on it");
        }
        try {
            m = work(id);
        } catch (TooLarge e) {
            m = new Meaning.Unsettled(e.getMessage());
        } finally {
            inProgress.remove(id);
        }
        // An unsettled result may only reflect where the walk came from, or a definition still to be written.
        if (!(m instanceof Meaning.Unsettled)) {
            known.put(id, m);
        }
        return m;
    }

    private Meaning work(int id) {
        return switch (ledger.entry(id)) {
            case Entry.Whole w -> exact(Form.of(new Rational(w.value(), java.math.BigInteger.ONE)));
            case Entry.Closed c -> both(meaning(c.left()), meaning(c.right()),
                    (l, r) -> exact(c.op() == Op.ADD ? l.plus(r) : times(l, r)));
            case Entry.Completed c -> {
                Meaning total = meaning(c.total());
                Meaning side = meaning(c.side());
                if (c.op() == Op.ADD) {
                    if (c.total() == c.side() && total instanceof Meaning.Anything) {
                        yield exact(Form.ZERO);
                    }
                    yield both(total, side, (t, s) -> exact(t.minus(s)));
                }
                yield both(total, side, this::quotient);
            }
case Entry.Acted a -> both(meaning(a.number()), meaning(a.value()),
        (n, v) -> a.join() == Op.ADD ? exact(times(n, v)) : power(v, n));
case Entry.Opened o -> both(meaning(o.sum()), meaning(o.product()), (s, p) -> {
                Form first = opened(o.pair(), s, p);
                return exact(o.first() ? first : s.minus(first));
            });
            case Entry.Unknown _ -> unknown(id);
        };
    }

    private interface Step {
        Meaning apply(Form left, Form right);
    }

    private static Meaning both(Meaning left, Meaning right, Step step) {
        if (left instanceof Meaning.Nothing || right instanceof Meaning.Nothing) {
            return new Meaning.Nothing();
        }
        if (left instanceof Meaning.Unsettled u) {
            return u;
        }
        if (right instanceof Meaning.Unsettled u) {
            return u;
        }
        if (left instanceof Meaning.Exact l && right instanceof Meaning.Exact r) {
            return step.apply(l.form(), r.form());
        }
        return new Meaning.Unsettled("it uses an entry that could be anything");
    }

    private static Meaning exact(Form f) {
        return new Meaning.Exact(f);
    }

    private Form opened(int id, Form sum, Form product) {
        return kept(id, List.of(product.negate(), sum));
    }

    /** Keeps {@code id} as a zero of its highest power less {@code less}, and gives the side that stands for it. */
    Form kept(int id, List<Form> less) {
        generators.computeIfAbsent(id, _ -> new Generator(generators.size(), less));
        return Form.side(id);
    }

/** Worked out by repeated {@code *}, so only for whole exponents, and not for large ones. */
private Meaning power(Form base, Form exponent) {
    Rational n = exponent.constant();
    if (!exponent.isRational() || !n.den().equals(java.math.BigInteger.ONE)
            || n.abs().compareTo(Rational.of(MAX_POWER)) > 0) {
        return new Meaning.Unsettled("only whole powers up to " + MAX_POWER + " are multiplied out");
    }
    Form out = Form.ONE;
    for (int i = n.abs().num().intValue(); i > 0; i--) {
        out = times(out, base);
    }
    return n.signum() < 0 ? quotient(Form.ONE, out) : exact(out);
}

/** What completes {@code side} to {@code total} by {@code *}. */
    private Meaning quotient(Form total, Form side) {
        if (side.isZero()) {
            if (total.isZero()) {
                return new Meaning.Anything();
            }
            return inverse(total).isPresent() ? new Meaning.Nothing()
                    : new Meaning.Unsettled("zero divides something that may be zero");
        }
        return inverse(side).<Meaning>map(i -> exact(times(total, i)))
                .orElseGet(() -> new Meaning.Unsettled("it divides by something that may be zero"));
    }

    // ---- entries that mention themselves ----

    /** What has been worked out for unknowns defined through each other, by the first of them. */
    private final Map<Integer, Map<Integer, Meaning>> together = new HashMap<>();

    /**
     * An unknown, and the others defined through it. If one of them is on every loop, it is kept like any entry that mentions itself, and
     * the others are what their definitions come to. Which one does not matter, so it is the first that will do. If none will do, they
     * are worked out together ({@link Mutual}).
     */
    private Meaning unknown(int id) {
        OptionalInt definition = ledger.definition(id);
        if (definition.isEmpty()) {
            return new Meaning.Unsettled("#" + id + " has no definition yet");
        }
        List<Integer> group = group(id);
        if (group.size() == 1) {
            return solve(id, definition.getAsInt());
        }
        for (int through : group) {
            if (acyclic(group, through)) {
                return through == id ? solve(id, definition.getAsInt()) : meaning(definition.getAsInt());
            }
        }
        Map<Integer, Meaning> all = together.get(group.getFirst());
        if (all == null) {
            all = new Mutual(this, ledger, group).solve();
            if (all.values().stream().noneMatch(Meaning.Unsettled.class::isInstance)) {
                together.put(group.getFirst(), all);
            }
        }
        return all.get(id);
    }

    /** The unknowns that the definition of this one reaches before it reaches any other unknown. */
    private Set<Integer> next(int unknown) {
        Set<Integer> out = new HashSet<>();
        Set<Integer> seen = new HashSet<>();
        List<Integer> todo = new ArrayList<>(ledger.mentions(unknown));
        while (!todo.isEmpty()) {
            int id = todo.removeLast();
            if (!seen.add(id)) {
                continue;
            }
            if (ledger.entry(id) instanceof Entry.Unknown) {
                out.add(id);
            } else {
                todo.addAll(ledger.mentions(id));
            }
        }
        return out;
    }

    /** The unknowns reached from this one through definitions, once or more. */
    private Set<Integer> reached(int unknown) {
        Set<Integer> out = new HashSet<>();
        List<Integer> todo = new ArrayList<>(next(unknown));
        while (!todo.isEmpty()) {
            int id = todo.removeLast();
            if (out.add(id)) {
                todo.addAll(next(id));
            }
        }
        return out;
    }

    /** This unknown and every other that it reaches and that reaches it, in the order they were written. */
    private List<Integer> group(int unknown) {
        List<Integer> out = new ArrayList<>(List.of(unknown));
        for (int other : reached(unknown)) {
            if (other != unknown && reached(other).contains(unknown)) {
                out.add(other);
            }
        }
        Collections.sort(out);
        return out;
    }

    /** Whether no loop is left in the group once {@code through} is taken out. */
    private boolean acyclic(List<Integer> group, int through) {
        Map<Integer, Boolean> done = new HashMap<>();
        for (int start : group) {
            if (start != through && !acyclic(start, group, through, done)) {
                return false;
            }
        }
        return true;
    }

    /** {@code done} holds {@code false} for an unknown still being walked, and {@code true} once nothing from it comes back. */
    private boolean acyclic(int id, List<Integer> group, int through, Map<Integer, Boolean> done) {
        Boolean state = done.get(id);
        if (state != null) {
            return state;
        }
        done.put(id, false);
        for (int n : next(id)) {
            if (n != through && group.contains(n) && !acyclic(n, group, through, done)) {
                return false;
            }
        }
        done.put(id, true);
        return true;
    }

    /** A fraction whose parts are polynomials in the unknown, lowest power first. */
    record Fraction(List<Form> top, List<Form> bottom) {}

    /** A division met on the way, by the tops of its two parts. Clearing it away does not make a zero side good. */
    private record Division(List<Form> total, List<Form> side) {}

    static final class CannotSolve extends Exception {
        private static final long serialVersionUID = 1L;
        final transient Meaning meaning;

        CannotSolve(Meaning meaning) {
            this.meaning = meaning;
        }
    }

    /**
     * {@code x = f(x)} is cleared to a polynomial that must be zero. Of degree two it is a pair, opened like any other, and of a
     * higher degree it is kept like one. Of degree one it is a value, and of degree zero either nothing fits or everything does.
     * What is found must not make any division on the way one by zero, even a division that clearing turned over.
     */
    private Meaning solve(int x, int definition) {
        try {
            List<Division> divisions = new ArrayList<>();
            Fraction f = fraction(definition, x, divisions, new HashSet<>());
            List<Form> poly = trim(minus(times(List.of(Form.ZERO, Form.ONE), f.bottom()), f.top()));
            Form root;
            switch (poly.size()) {
                case 0 -> {
                    return divisions.stream().allMatch(d -> neverZero(d.side())) ? new Meaning.Anything()
                            : new Meaning.Unsettled("everything fits except where it divides by zero");
                }
                case 1 -> {
                    return inverse(poly.getFirst()).isPresent() ? new Meaning.Nothing()
                            : new Meaning.Unsettled("it fits only if something is zero, which is not settled");
                }
                default -> {
                    Optional<List<Form>> sound = sound(poly, divisions);
                    if (sound.isEmpty()) {
                        return new Meaning.Unsettled("where it divides by zero it may still fit, by 0/0");
                    }
                    poly = sound.get();
                    if (poly.size() == 1) {
                        return new Meaning.Nothing();
                    }
                    if (poly.size() - 1 > MAX_WAYS) {
                        return new Meaning.Unsettled("it has degree " + (poly.size() - 1) + "; the limit is " + MAX_WAYS);
                    }
                    Optional<Form> lead = inverse(poly.getLast());
                    if (lead.isEmpty()) {
                        return new Meaning.Unsettled("the leading part may be zero");
                    }
                    List<Form> less = new ArrayList<>();
                    for (Form c : poly.subList(0, poly.size() - 1)) {
                        less.add(times(c, lead.get()).negate());
                    }
                    root = less.size() == 1 ? less.getFirst() : kept(x, List.copyOf(less));
                }
            }
            // Inner divisions come first, so a total is known to have a value before its side is asked about.
            for (Division d : divisions) {
                Form side = at(d.side(), root);
                if (inverse(side).isEmpty()) {
                    return side.isZero() && inverse(at(d.total(), root)).isPresent() ? new Meaning.Nothing()
                            : new Meaning.Unsettled("what fits may divide by zero");
                }
            }
            return exact(root);
        } catch (CannotSolve e) {
            return e.meaning;
        }
    }

    /**
     * What is left of the polynomial once all it shares with what the loop divides by is taken out ({@code strip} in {@code Divided.lean}).
     * Nothing is factored: common divisors find it. What is taken out are places where some division has a side of zero. Divisions are
     * taken inner ones first, so at those places every division before it was good. If the total is not zero there either, the place asks
     * for a number over zero, and nothing fits there. If it may be zero, the place asks for {@code 0/0}, which rules nothing out, and the
     * answer is empty. Where what is in front cannot be undone, nothing is taken out, and the check on each division afterwards decides.
     */
    private Optional<List<Form>> sound(List<Form> poly, List<Division> divisions) {
        List<Form> out = poly;
        try {
            for (Division d : divisions) {
                for (List<Form> shared = gcd(out, d.side()); shared.size() > 1; shared = gcd(out, d.side())) {
                    if (gcd(shared, d.total()).size() > 1) {
                        return Optional.empty();
                    }
                    out = divide(out, shared).getFirst();
                }
            }
            return Optional.of(out);
        } catch (CannotSolve e) {
            return Optional.of(poly);
        }
    }

    /** {@code a} divided by {@code b}: what goes into it, and what is left. */
    private List<List<Form>> divide(List<Form> a, List<Form> b) throws CannotSolve {
        List<Form> rest = new ArrayList<>(trim(a));
        List<Form> by = trim(b);
        Form front = reciprocal(by.getLast());
        int shift = rest.size() - by.size();
        List<Form> quotient = new ArrayList<>(Collections.nCopies(Math.max(shift + 1, 0), Form.ZERO));
        for (int k = shift; k >= 0; k--) {
            Form c = times(rest.get(k + by.size() - 1), front);
            quotient.set(k, c);
            for (int i = 0; i < by.size(); i++) {
                rest.set(k + i, rest.get(k + i).minus(times(c, by.get(i))));
            }
        }
        return List.of(List.copyOf(trim(quotient)), List.copyOf(trim(rest)));
    }

    /** The greatest common divisor, with {@code 1} in front. Of {@code a} and nothing it is {@code a}. */
    private List<Form> gcd(List<Form> a, List<Form> b) throws CannotSolve {
        List<Form> x = trim(a);
        List<Form> y = trim(b);
        while (!y.isEmpty()) {
            List<Form> r = divide(x, y).get(1);
            x = y;
            y = r;
        }
        if (x.isEmpty()) {
            return x;
        }
        Form front = reciprocal(x.getLast());
        return x.stream().map(c -> times(c, front)).toList();
    }

    private Form reciprocal(Form f) throws CannotSolve {
        if (f.isRational()) {
            return Form.of(Rational.ONE.over(f.constant()));
        }
        Optional<Form> out = inverse(f);
        if (out.isEmpty()) {
            throw new CannotSolve(new Meaning.Unsettled("the leading part may be zero"));
        }
        return out.get();
    }

    /** Whether a polynomial is one value for every unknown, and that value is not zero. */
    private boolean neverZero(List<Form> poly) {
        List<Form> p = trim(poly);
        return p.size() == 1 && inverse(p.getFirst()).isPresent();
    }

    private Form at(List<Form> poly, Form x) {
        Form out = Form.ZERO;
        for (Form c : poly.reversed()) {
            out = times(out, x).plus(c);
        }
        return out;
    }

    /** The entry as a fraction in {@code x}, whatever {@code x} comes to. It may share factors above and below. */
    Fraction fraction(int id, int x) throws CannotSolve {
        Fraction f = fraction(id, x, new ArrayList<>(), new HashSet<>());
        return new Fraction(trim(f.top()), trim(f.bottom()));
    }

    /**
     * Adds every division that mentions {@code x} to {@code divisions}, inner ones first. Another unknown on the way is followed through
     * its definition. {@code following} holds those being followed, so one that comes round again without passing {@code x} stops it.
     */
    private Fraction fraction(int id, int x, List<Division> divisions, Set<Integer> following) throws CannotSolve {
        if (id == x) {
            return new Fraction(List.of(Form.ZERO, Form.ONE), List.of(Form.ONE));
        }
        if (!mentions(id, x, new HashSet<>())) {
            Meaning m = meaning(id);
            if (m instanceof Meaning.Exact e) {
                return new Fraction(List.of(e.form()), List.of(Form.ONE));
            }
            throw new CannotSolve(m instanceof Meaning.Anything
                    ? new Meaning.Unsettled("it uses an entry that could be anything") : m);
        }
        return switch (ledger.entry(id)) {
            case Entry.Closed c -> {
                Fraction l = fraction(c.left(), x, divisions, following);
                Fraction r = fraction(c.right(), x, divisions, following);
                yield c.op() == Op.ADD
                        ? new Fraction(plus(times(l.top(), r.bottom()), times(r.top(), l.bottom())),
                                times(l.bottom(), r.bottom()))
                        : new Fraction(times(l.top(), r.top()), times(l.bottom(), r.bottom()));
            }
            case Entry.Completed c -> {
                Fraction t = fraction(c.total(), x, divisions, following);
                Fraction s = fraction(c.side(), x, divisions, following);
                if (c.op() == Op.ADD) {
                    yield new Fraction(minus(times(t.top(), s.bottom()), times(s.top(), t.bottom())),
                            times(t.bottom(), s.bottom()));
                }
                yield over(t, s, divisions);
            }
            case Entry.Acted a when a.join() == Op.ADD -> {
                Fraction n = fraction(a.number(), x, divisions, following);
                Fraction v = fraction(a.value(), x, divisions, following);
                yield new Fraction(times(n.top(), v.top()), times(n.bottom(), v.bottom()));
            }
            case Entry.Acted a when !mentions(a.number(), x, new HashSet<>()) -> {
                Fraction base = fraction(a.value(), x, divisions, following);
                Meaning number = meaning(a.number());
                if (number instanceof Meaning.Nothing) {
                    throw new CannotSolve(number);
                }
                Rational n = number instanceof Meaning.Exact e && e.form().isRational() ? e.form().constant() : null;
                if (n == null || !n.den().equals(java.math.BigInteger.ONE) || n.abs().compareTo(Rational.of(MAX_POWER)) > 0) {
                    throw new CannotSolve(new Meaning.Unsettled("only whole powers up to " + MAX_POWER + " are multiplied out"));
                }
                Fraction one = new Fraction(List.of(Form.ONE), List.of(Form.ONE));
                Fraction out = one;
                for (int i = n.abs().num().intValue(); i > 0; i--) {
                    out = new Fraction(trim(times(out.top(), base.top())), trim(times(out.bottom(), base.bottom())));
                    if (Math.max(out.top().size(), out.bottom().size()) > MAX_POWER + 1) {
                        throw new CannotSolve(new Meaning.Unsettled("its degree is over " + MAX_POWER));
                    }
                }
                yield n.signum() < 0 ? over(one, out, divisions) : out;
            }
            case Entry.Unknown _ when ledger.definition(id).isPresent() -> {
                if (!following.add(id)) {
                    throw new CannotSolve(new Meaning.Unsettled("#" + id + " goes round without passing #" + x));
                }
                Fraction out = fraction(ledger.definition(id).getAsInt(), x, divisions, following);
                following.remove(id);
                yield out;
            }
            default -> throw new CannotSolve(new Meaning.Unsettled("#" + x + " runs through an opened pair"));
        };
    }

    private Fraction over(Fraction total, Fraction side, List<Division> divisions) throws CannotSolve {
        if (trim(side.top()).isEmpty()) {
            throw new CannotSolve(neverZero(total.top()) ? new Meaning.Nothing()
                    : new Meaning.Unsettled("zero divides something that may be zero"));
        }
        divisions.add(new Division(total.top(), side.top()));
        return new Fraction(times(total.top(), side.bottom()), times(total.bottom(), side.top()));
    }

    boolean mentions(int id, int x, Set<Integer> seen) {
        if (id == x) {
            return true;
        }
        if (!seen.add(id)) {
            return false;
        }
        return switch (ledger.entry(id)) {
            case Entry.Whole _ -> false;
            case Entry.Closed c -> mentions(c.left(), x, seen) || mentions(c.right(), x, seen);
            case Entry.Completed c -> mentions(c.total(), x, seen) || mentions(c.side(), x, seen);
            case Entry.Acted a -> mentions(a.number(), x, seen) || mentions(a.value(), x, seen);
            case Entry.Opened o -> mentions(o.sum(), x, seen) || mentions(o.product(), x, seen);
            case Entry.Unknown _ -> {
                OptionalInt d = ledger.definition(id);
                yield d.isPresent() && mentions(d.getAsInt(), x, seen);
            }
        };
    }

    private static List<Form> trim(List<Form> p) {
        int n = p.size();
        while (n > 0 && p.get(n - 1).isZero()) {
            n--;
        }
        return p.subList(0, n);
    }

    private static List<Form> plus(List<Form> a, List<Form> b) {
        List<Form> out = new ArrayList<>();
        for (int i = 0; i < Math.max(a.size(), b.size()); i++) {
            out.add((i < a.size() ? a.get(i) : Form.ZERO).plus(i < b.size() ? b.get(i) : Form.ZERO));
        }
        return out;
    }

    private static List<Form> minus(List<Form> a, List<Form> b) {
        return plus(a, b.stream().map(Form::negate).toList());
    }

    private List<Form> times(List<Form> a, List<Form> b) {
        if (a.isEmpty() || b.isEmpty()) {
            return List.of();
        }
        List<Form> out = new ArrayList<>();
        for (int i = 0; i < a.size() + b.size() - 1; i++) {
            out.add(Form.ZERO);
        }
        for (int i = 0; i < a.size(); i++) {
            for (int j = 0; j < b.size(); j++) {
                out.set(i + j, out.get(i + j).plus(times(a.get(i), b.get(j))));
            }
        }
        return out;
    }

    // ---- products ----

    Form times(Form a, Form b) {
        Map<List<Integer>, Rational> out = new HashMap<>();
        for (var x : a.terms().entrySet()) {
            for (var y : b.terms().entrySet()) {
                Rational c = x.getValue().times(y.getValue());
                product(x.getKey(), y.getKey()).terms().forEach((k, v) -> out.merge(k, v.times(c), Rational::plus));
            }
        }
        return new Form(out);
    }

    private Form product(List<Integer> a, List<Integer> b) {
        List<Integer> all = new ArrayList<>(a);
        all.addAll(b);
        Collections.sort(all);
        Integer high = null;
        for (Integer id : new HashSet<>(a)) {
            if (b.contains(id) && Collections.frequency(all, id) >= generators.get(id).degree()
                    && (high == null || generators.get(id).rank() > generators.get(high).rank())) {
                high = id;
            }
        }
        if (high == null) {
            return new Form(Map.of(List.copyOf(all), Rational.ONE));
        }
        // What is left may still be too high in something else.
        return times(product(without(a, high), without(b, high)), power(high, Collections.frequency(all, high)));
    }

    private static List<Integer> without(List<Integer> ids, Integer id) {
        return ids.stream().filter(i -> !i.equals(id)).toList();
    }

    /** A power of a pair's side or a loop, at least its degree, in terms of lower ones. */
    private Form power(int id, int times) {
        Power key = new Power(id, times);
        Form out = powers.get(key);
        if (out == null) {
            List<Form> less = generators.get(id).less();
            out = Form.ZERO;
            if (times == less.size()) {
                for (int k = 0; k < less.size(); k++) {
                    out = out.plus(times(less.get(k), new Form(Map.of(Collections.nCopies(k, id), Rational.ONE))));
                }
            } else {
                out = times(power(id, times - 1), Form.side(id));
            }
            powers.put(key, out);
        }
        return out;
    }

    // ---- questions about one form, over all choices of side at once ----

    /** The pairs these ids rest on, each after what it depends on. */
    List<Integer> support(Collection<Integer> ids) {
        Set<Integer> all = new HashSet<>();
        List<Integer> todo = new ArrayList<>(ids);
        while (!todo.isEmpty()) {
            Integer id = todo.removeLast();
            if (all.add(id)) {
                generators.get(id).less().forEach(f -> todo.addAll(f.sides()));
            }
        }
        long ways = 1;
        for (Integer id : all) {
            ways = Math.min(ways * generators.get(id).degree(), Integer.MAX_VALUE);
        }
        if (ways > MAX_WAYS) {
            throw new TooLarge(all.stream().allMatch(id -> generators.get(id).isPair())
                    ? all.size() + " independent pairs in one question; the limit is " + MAX_PAIRS
                    : "pairs and loops that can come out in " + ways + " ways in one question; the limit is " + MAX_WAYS);
        }
        return all.stream().sorted(java.util.Comparator.comparingInt(i -> generators.get(i).rank())).toList();
    }

    /** Multiplying by {@code f}, as a square table over every product of the sides involved. */
    private Rational[][] table(Form f) {
        List<List<Integer>> basis = new ArrayList<>();
        basis.add(List.of());
        for (Integer id : support(f.sides())) {
            List<List<Integer>> before = List.copyOf(basis);
            for (int times = 1; times < generators.get(id).degree(); times++) {
                for (List<Integer> b : before) {
                    List<Integer> with = new ArrayList<>(b);
                    with.addAll(Collections.nCopies(times, id));
                    Collections.sort(with);
                    basis.add(List.copyOf(with));
                }
            }
        }
        int n = basis.size();
        Rational[][] t = new Rational[n][n];
        for (int j = 0; j < n; j++) {
            Form column = times(f, new Form(Map.of(basis.get(j), Rational.ONE)));
            for (int i = 0; i < n; i++) {
                t[i][j] = column.terms().getOrDefault(basis.get(i), Rational.ZERO);
            }
        }
        return t;
    }

    /**
     * The coefficients, lowest first, of the polynomial whose roots are the values of {@code f} under every choice of
     * sides. By Faddeev and LeVerrier.
     */
    Rational[] values(Form f) {
        Rational[][] a = table(f);
        int n = a.length;
        Rational[] c = new Rational[n + 1];
        c[n] = Rational.ONE;
        Rational[][] m = new Rational[n][n];
        for (Rational[] row : m) {
            java.util.Arrays.fill(row, Rational.ZERO);
        }
        for (int k = 1; k <= n; k++) {
            m = multiply(a, m);
            for (int i = 0; i < n; i++) {
                m[i][i] = m[i][i].plus(c[n - k + 1]);
            }
            Rational trace = Rational.ZERO;
            for (int i = 0; i < n; i++) {
                for (int j = 0; j < n; j++) {
                    trace = trace.plus(a[i][j].times(m[j][i]));
                }
            }
            c[n - k] = trace.over(Rational.of(-k));
        }
        return c;
    }

    private static Rational[][] multiply(Rational[][] a, Rational[][] b) {
        int n = a.length;
        Rational[][] out = new Rational[n][n];
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                Rational sum = Rational.ZERO;
                for (int k = 0; k < n; k++) {
                    if (!a[i][k].isZero() && !b[k][j].isZero()) {
                        sum = sum.plus(a[i][k].times(b[k][j]));
                    }
                }
                out[i][j] = sum;
            }
        }
        return out;
    }

    /** The product of the values of {@code f} under every choice of sides. It does not depend on which side is which. */
    Rational size(Form f) {
        Rational[] c = values(f);
        return (c.length - 1) % 2 == 0 ? c[0] : c[0].negate();
    }

    /** The reciprocal, if {@code f} is zero under no choice of sides. */
    Optional<Form> inverse(Form f) {
        if (f.isZero()) {
            return Optional.empty();
        }
        if (f.isRational()) {
            return Optional.of(Form.of(Rational.ONE.over(f.constant())));
        }
        // f satisfies its own polynomial: f * (c1 + c2 f + ...) = -c0.
        Rational[] c = values(f);
        if (c[0].isZero()) {
            return Optional.empty();
        }
        Form rest = Form.ZERO;
        for (int k = c.length - 1; k >= 1; k--) {
            rest = times(rest, f).plus(Form.of(c[k]));
        }
        return Optional.of(rest.scale(Rational.of(-1).over(c[0])));
    }
}

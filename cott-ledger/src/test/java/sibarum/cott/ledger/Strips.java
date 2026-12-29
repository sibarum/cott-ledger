package sibarum.cott.ledger;

import java.math.BigInteger;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Bounds on the area under one polynomial over another, with {@link Z3} to vouch for them. It shares nothing with {@link Areas}.
 *
 * <p>In each strip a polynomial is guessed that runs close to the function. Z3 shows that the function is nowhere further from it than some small number, and has a
 * value everywhere. The area under a polynomial is an exact fraction, and so are the bounds. A bad guess gives no bounds and never wrong ones.
 */
final class Strips {

    /** Polynomials by the powers of {@code x}, with the last not 0. */
    record Under(List<Rational> top, List<Rational> bottom, Rational from, Rational to) {}

    record Bounds(Rational low, Rational high) {}

    private static final int TERMS = 48;
    private static final int BITS = 220;
    private static final int MAX_STRIPS = 200;
    private static final Rational HALF = Rational.of(1, 2);
    /** What was found once holds for every session. */
    private static final Map<Under, Bounds> FOUND = new ConcurrentHashMap<>();

    private Strips() {}

    /** {@code null} if none are found, as where the function has no bounds itself. {@code from} is below {@code to}. */
    static Bounds bounds(Under f, Z3 z3) {
        Bounds known = FOUND.get(f);
        if (known == null) {
            known = find(f, z3);
            if (known != null) {
                FOUND.put(f, known);
            }
        }
        return known;
    }

    private static Bounds find(Under f, Z3 z3) {
        if (f.bottom().size() == 1) {
            Rational all = Rational.ZERO;
            for (int k = 0; k < f.top().size(); k++) {
                Rational c = f.top().get(k).over(f.bottom().getFirst()).over(Rational.of(k + 1));
                all = all.plus(c.times(power(f.to(), k + 1).minus(power(f.from(), k + 1))));
            }
            return new Bounds(all, all);
        }
        Rational low = Rational.ZERO;
        Rational high = Rational.ZERO;
        Deque<Rational[]> todo = new ArrayDeque<>();
        todo.push(new Rational[] {f.from(), f.to()});
        for (int n = 0; !todo.isEmpty(); n++) {
            if (n > MAX_STRIPS) {
                return null;
            }
            Rational[] strip = todo.pop();
            Rational m = strip[0].plus(strip[1]).times(HALF);
            Rational h = strip[1].minus(strip[0]).times(HALF);
            Guess g = guess(moved(f.top(), m, h), moved(f.bottom(), m, h));
            if (g == null) {
                todo.push(new Rational[] {m, strip[1]});
                todo.push(new Rational[] {strip[0], m});
                continue;
            }
            if (z3.ask(against(f, g, m, h)) != Z3.Told.IMPOSSIBLE) {
                return null;
            }
            Rational area = Rational.ZERO;
            for (int k = 0; k < g.near().size(); k += 2) {
                area = area.plus(g.near().get(k).times(Rational.of(2, k + 1)));
            }
            Rational off = g.off().times(Rational.of(2));
            low = low.plus(area.minus(off).times(h));
            high = high.plus(area.plus(off).times(h));
        }
        return new Bounds(low, high);
    }

    /** By the powers of {@code t}, which goes from -1 to 1 in a strip, and how far the function is from it at most. */
    record Guess(List<Rational> near, Rational off) {}

    /** {@code null} if the strip is too wide. */
    private static Guess guess(List<Rational> top, List<Rational> bottom) {
        Rational first = bottom.getFirst();
        Rational rest = bottom.stream().skip(1).map(Rational::abs).reduce(Rational.ZERO, Rational::plus);
        if (first.isZero() || rest.times(Rational.of(16)).compareTo(first.abs()) > 0) {
            return null;
        }
        List<Rational> left = new ArrayList<>(top);
        List<Rational> near = new ArrayList<>();
        for (int n = 0; n < TERMS; n++) {
            while (left.size() < bottom.size()) {
                left.add(Rational.ZERO);
            }
            Rational q = rounded(left.removeFirst().over(first));
            for (int i = 1; i < bottom.size(); i++) {
                left.set(i - 1, rounded(left.get(i - 1).minus(q.times(bottom.get(i)))));
            }
            near.add(q);
        }
        Rational size = left.stream().map(Rational::abs).reduce(Rational.ZERO, Rational::plus).over(first.abs().minus(rest));
        Rational most = near.stream().map(Rational::abs).reduce(Rational.ONE, Rational::plus);
        // With room for what was rounded away.
        return new Guess(near, up(size.times(Rational.of(2)).plus(most.times(new Rational(BigInteger.valueOf(TERMS * 8L), BigInteger.ONE.shiftLeft(BITS))))));
    }

    /** That somewhere in the strip the function has no value, or is further off than was guessed. */
    static String against(Under f, Guess g, Rational m, Rational h) {
        Rational middle = at(f.bottom(), m);
        String b = middle.signum() < 0 ? "(- b)" : "b";
        String a = middle.signum() < 0 ? "(- a)" : "a";
        return "(set-logic QF_NRA)\n(declare-const t Real)\n(assert (and (<= (- 1.0) t) (<= t 1.0)))\n"
                + "(define-fun x () Real (+ " + Smt.text(m) + " (* " + Smt.text(h) + " t)))\n"
                + "(define-fun a () Real " + written(f.top(), "x") + ")\n(define-fun b () Real " + written(f.bottom(), "x") + ")\n"
                + "(define-fun p () Real " + written(g.near(), "t") + ")\n(define-fun e () Real " + Smt.text(g.off()) + ")\n"
                + "(assert (or (<= " + b + " 0.0) (> " + a + " (* (+ p e) " + b + ")) (< " + a + " (* (- p e) " + b + "))))\n";
    }

    private static String written(List<Rational> p, String x) {
        String out = "0.0";
        for (Rational c : p.reversed()) {
            out = "(+ " + Smt.text(c) + " (* " + x + " " + out + "))";
        }
        return out;
    }

    static Rational at(List<Rational> p, Rational x) {
        Rational out = Rational.ZERO;
        for (Rational c : p.reversed()) {
            out = out.times(x).plus(c);
        }
        return out;
    }

    private static Rational power(Rational x, int n) {
        Rational out = Rational.ONE;
        for (int k = 0; k < n; k++) {
            out = out.times(x);
        }
        return out;
    }

    /** The same by the powers of {@code t}, where {@code x} is {@code m + h t}. */
    private static List<Rational> moved(List<Rational> p, Rational m, Rational h) {
        List<Rational> out = new ArrayList<>(List.of(Rational.ZERO));
        for (Rational c : p.reversed()) {
            List<Rational> next = new ArrayList<>();
            for (int k = 0; k <= out.size(); k++) {
                next.add((k < out.size() ? out.get(k).times(m) : Rational.ZERO).plus(k > 0 ? out.get(k - 1).times(h) : Rational.ZERO));
            }
            next.set(0, next.getFirst().plus(c));
            out = next;
        }
        return out;
    }

    private static Rational rounded(Rational r) {
        return new Rational(r.num().shiftLeft(BITS).divide(r.den()), BigInteger.ONE.shiftLeft(BITS));
    }

    private static Rational up(Rational r) {
        return new Rational(r.num().shiftLeft(BITS).divide(r.den()).add(BigInteger.ONE), BigInteger.ONE.shiftLeft(BITS));
    }
}

package sibarum.cott.ledger;

import java.math.BigInteger;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeSet;

/**
 * A sum of products of variables, with fractions in front. A variable is known by its id, and a product is how often each is in it.
 * A zero is never kept in front.
 */
record Poly(Map<Map<Integer, Integer>, Rational> terms) {

    /** More terms than this are not worked out. */
    static final int MAX_TERMS = 2000;

    static final Poly ZERO = new Poly(Map.of());
    static final Poly ONE = of(Rational.ONE);

    Poly {
        if (terms.size() > MAX_TERMS) {
            throw new Algebra.TooLarge("it has more than " + MAX_TERMS + " terms");
        }
        terms = Map.copyOf(terms);
    }

    static Poly of(Rational r) {
        return r.isZero() ? ZERO : new Poly(Map.of(Map.of(), r));
    }

    static Poly variable(int id) {
        return new Poly(Map.of(Map.of(id, 1), Rational.ONE));
    }

    boolean isZero() {
        return terms.isEmpty();
    }

    boolean isNumber() {
        return isZero() || terms.size() == 1 && terms.containsKey(Map.<Integer, Integer>of());
    }

    Rational number() {
        return terms.getOrDefault(Map.<Integer, Integer>of(), Rational.ZERO);
    }

    TreeSet<Integer> variables() {
        TreeSet<Integer> out = new TreeSet<>();
        terms.keySet().forEach(m -> out.addAll(m.keySet()));
        return out;
    }

    int degree(int variable) {
        return terms.keySet().stream().mapToInt(m -> m.getOrDefault(variable, 0)).max().orElse(0);
    }

    Poly plus(Poly o) {
        Map<Map<Integer, Integer>, Rational> out = new HashMap<>(terms);
        o.terms.forEach((m, c) -> add(out, m, c));
        return new Poly(out);
    }

    Poly minus(Poly o) {
        Map<Map<Integer, Integer>, Rational> out = new HashMap<>(terms);
        o.terms.forEach((m, c) -> add(out, m, c.negate()));
        return new Poly(out);
    }

    Poly scale(Rational r) {
        return times(Map.of(), r);
    }

    Poly times(Map<Integer, Integer> product, Rational r) {
        if (r.isZero()) {
            return ZERO;
        }
        Map<Map<Integer, Integer>, Rational> out = new HashMap<>();
        terms.forEach((m, c) -> out.put(join(m, product), c.times(r)));
        return new Poly(out);
    }

    Poly times(Poly o) {
        Map<Map<Integer, Integer>, Rational> out = new HashMap<>();
        for (var x : terms.entrySet()) {
            for (var y : o.terms.entrySet()) {
                add(out, join(x.getKey(), y.getKey()), x.getValue().times(y.getValue()));
            }
            if (out.size() > 2 * MAX_TERMS) {
                break;
            }
        }
        return new Poly(out);
    }

    Poly power(int n) {
        Poly out = ONE;
        for (int i = 0; i < n; i++) {
            out = out.times(this);
        }
        return out;
    }

    /** What stands in front of each power of a variable, taking that power's part only. */
    Poly part(int variable, int power) {
        Map<Map<Integer, Integer>, Rational> out = new HashMap<>();
        terms.forEach((m, c) -> {
            if (m.getOrDefault(variable, 0) == power) {
                Map<Integer, Integer> rest = new HashMap<>(m);
                rest.remove(variable);
                out.put(Map.copyOf(rest), c);
            }
        });
        return new Poly(out);
    }

    /** What makes every number in front whole, with nothing shared between them. */
    Rational whole() {
        BigInteger den = BigInteger.ONE;
        BigInteger num = BigInteger.ZERO;
        for (Rational c : terms.values()) {
            den = den.multiply(c.den()).divide(den.gcd(c.den()));
            num = num.gcd(c.num());
        }
        return num.signum() == 0 ? Rational.ONE : new Rational(den, num);
    }

    static void add(Map<Map<Integer, Integer>, Rational> to, Map<Integer, Integer> m, Rational c) {
        Rational sum = to.getOrDefault(m, Rational.ZERO).plus(c);
        if (sum.isZero()) {
            to.remove(m);
        } else {
            to.put(m, sum);
        }
    }

    static Map<Integer, Integer> join(Map<Integer, Integer> a, Map<Integer, Integer> b) {
        if (a.isEmpty()) {
            return b;
        }
        if (b.isEmpty()) {
            return a;
        }
        Map<Integer, Integer> out = new HashMap<>(a);
        b.forEach((v, n) -> out.merge(v, n, Integer::sum));
        return Map.copyOf(out);
    }
}

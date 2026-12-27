package sibarum.cott.ledger;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * A sum of roots of whole numbers, with fractions in front, as {@code (1 + 5^(1/2))/2}. Each root is kept by the primes in it, with
 * exponents between 0 and 1, so equal roots meet: {@code 8^(1/2)} is {@code 2*2^(1/2)}. A root of a negative number has one of -1 in it, and
 * {@code (-1)^(1/2)} squared is -1.
 */
record Radicals(Map<SortedMap<BigInteger, Rational>, Rational> terms) {

    /** Primes are looked for up to this. What is left after that is kept as if it were one. */
    private static final int MAX_PRIME = 100_000;
    private static final int MAX_TERMS = 64;
    /** Larger powers of a number would be too long to write. */
    static final int MAX_BITS = 20_000;
    /** Decimals of roots further than this would take too many digits on the way. */
    private static final int MAX_ROOT = 1000;
    private static final BigInteger MINUS = BigInteger.ONE.negate();
    private static final Rational HALF = Rational.of(1, 2);

    static final Radicals ZERO = new Radicals(Map.of());
    static final Radicals ONE = of(Rational.ONE);

    Radicals {
        if (terms.size() > MAX_TERMS) {
            throw new Algebra.TooLarge("it has more than " + MAX_TERMS + " roots in it");
        }
        terms = Map.copyOf(terms);
    }

    static Radicals of(Rational r) {
        return r.isZero() ? ZERO : new Radicals(Map.of(Collections.emptySortedMap(), r));
    }

    boolean isZero() {
        return terms.isEmpty();
    }

    Optional<Rational> number() {
        return isZero() ? Optional.of(Rational.ZERO)
                : terms.size() == 1 ? Optional.ofNullable(terms.get(Collections.<BigInteger, Rational>emptySortedMap())) : Optional.empty();
    }

    private boolean hasMinus() {
        return terms.keySet().stream().anyMatch(m -> m.containsKey(MINUS));
    }

    // ---- arithmetic ----

    Radicals plus(Radicals o) {
        Map<SortedMap<BigInteger, Rational>, Rational> out = new HashMap<>(terms);
        o.terms.forEach((m, c) -> add(out, m, c));
        return new Radicals(out);
    }

    Radicals scale(Rational r) {
        return times(of(r));
    }

    Radicals minus(Radicals o) {
        return plus(o.scale(Rational.of(-1)));
    }

    Radicals times(Radicals o) {
        Map<SortedMap<BigInteger, Rational>, Rational> out = new HashMap<>();
        terms.forEach((m, c) -> o.terms.forEach((n, d) -> {
            SortedMap<BigInteger, Rational> both = new TreeMap<>(m);
            n.forEach((p, e) -> both.merge(p, e, Rational::plus));
            put(out, both, c.times(d));
        }));
        return new Radicals(out);
    }

    /** One over this, unless it is 0 or was not found. */
    Optional<Radicals> reciprocal() {
        if (isZero()) {
            return Optional.empty();
        }
        Radicals top = ONE;
        Radicals bottom = this;
        // Multiplying by the same with one square root turned round takes that root out from under.
        while (bottom.terms.size() > 1) {
            Set<BigInteger> bases = new HashSet<>();
            for (var m : bottom.terms.keySet()) {
                if (!m.values().stream().allMatch(HALF::equals)) {
                    return Optional.empty();
                }
                bases.addAll(m.keySet());
            }
            BigInteger base = Collections.max(bases);
            Map<SortedMap<BigInteger, Rational>, Rational> turned = new HashMap<>();
            bottom.terms.forEach((m, c) -> turned.put(m, m.containsKey(base) ? c.negate() : c));
            Radicals by = new Radicals(turned);
            top = top.times(by);
            bottom = bottom.times(by);
        }
        var only = bottom.terms.entrySet().iterator().next();
        SortedMap<BigInteger, Rational> under = new TreeMap<>();
        only.getKey().forEach((p, e) -> under.put(p, e.negate()));
        Map<SortedMap<BigInteger, Rational>, Rational> out = new HashMap<>();
        put(out, under, Rational.ONE.over(only.getValue()));
        return Optional.of(top.times(new Radicals(out)));
    }

    /** This to a power. The root of a sum of roots is not found here, and 0 has only powers above 0. */
    Optional<Radicals> power(Rational n) {
        if (n.isZero()) {
            return Optional.of(ONE);
        }
        if (isZero()) {
            return n.signum() > 0 ? Optional.of(ZERO) : Optional.empty();
        }
        long bits = terms.values().stream().mapToLong(c -> c.num().bitLength() + c.den().bitLength()).max().orElse(0);
        if (n.abs().times(Rational.of(bits + 1)).compareTo(Rational.of(MAX_BITS)) > 0) {
            return Optional.empty();
        }
        if (n.den().equals(BigInteger.ONE)) {
            if (n.abs().compareTo(Rational.of(Algebra.MAX_POWER)) > 0 && number().isEmpty()) {
                return Optional.empty();
            }
            Radicals out = ONE;
            Radicals square = this;
            for (int k = n.num().abs().intValueExact(); k > 0; k >>= 1) {
                out = (k & 1) == 1 ? out.times(square) : out;
                square = k > 1 ? square.times(square) : square;
            }
            return n.signum() < 0 ? out.reciprocal() : Optional.of(out);
        }
        if (terms.size() > 1 || hasMinus()) {
            return Optional.empty();
        }
        var only = terms.entrySet().iterator().next();
        if (only.getValue().signum() < 0 && !only.getKey().isEmpty()) {
            return Optional.empty();
        }
        SortedMap<BigInteger, Rational> all = new TreeMap<>();
        only.getKey().forEach((p, e) -> all.put(p, e.times(n)));
        if (only.getValue().signum() < 0) {
            all.put(MINUS, n);
        }
        primes(only.getValue().num().abs()).forEach((p, k) -> all.merge(p, n.times(Rational.of(k)), Rational::plus));
        primes(only.getValue().den()).forEach((p, k) -> all.merge(p, n.times(Rational.of(-k)), Rational::plus));
        Map<SortedMap<BigInteger, Rational>, Rational> out = new HashMap<>();
        put(out, all, Rational.ONE);
        return Optional.of(new Radicals(out));
    }

    /** Takes the whole powers out of a product of roots, and adds it. */
    private static void put(Map<SortedMap<BigInteger, Rational>, Rational> to, SortedMap<BigInteger, Rational> product, Rational c) {
        TreeMap<BigInteger, Rational> kept = new TreeMap<>();
        Rational front = c;
        for (var e : product.entrySet()) {
            Rational n = e.getValue();
            BigInteger[] whole = n.num().divideAndRemainder(n.den());
            if (whole[1].signum() < 0) {
                whole[0] = whole[0].subtract(BigInteger.ONE);
                whole[1] = whole[1].add(n.den());
            }
            BigInteger power = e.getKey().pow(whole[0].abs().intValueExact());
            Rational out = new Rational(power, BigInteger.ONE);
            front = whole[0].signum() < 0 ? front.over(out) : front.times(out);
            if (whole[1].signum() != 0) {
                kept.put(e.getKey(), new Rational(whole[1], n.den()));
            }
        }
        add(to, Collections.unmodifiableSortedMap(kept), front);
    }

    private static void add(Map<SortedMap<BigInteger, Rational>, Rational> to, SortedMap<BigInteger, Rational> m, Rational c) {
        if (to.merge(m, c, Rational::plus).isZero()) {
            to.remove(m);
        }
    }

    private static Map<BigInteger, Integer> primes(BigInteger n) {
        Map<BigInteger, Integer> out = new HashMap<>();
        BigInteger left = n;
        for (int p = 2; p < MAX_PRIME && left.compareTo(BigInteger.valueOf((long) p * p)) >= 0; p++) {
            BigInteger by = BigInteger.valueOf(p);
            for (BigInteger[] d = left.divideAndRemainder(by); d[1].signum() == 0; d = left.divideAndRemainder(by)) {
                out.merge(by, 1, Integer::sum);
                left = d[0];
            }
        }
        if (!left.equals(BigInteger.ONE)) {
            BigInteger root = left.sqrt();
            boolean square = root.multiply(root).equals(left);
            out.merge(square ? root : left, square ? 2 : 1, Integer::sum);
        }
        return out;
    }

    // ---- showing ----

    /** About what it is, or nothing if it is not a real number or has too high a root in it. */
    Optional<BigDecimal> about(MathContext digits) {
        if (hasMinus() || terms.keySet().stream().flatMap(m -> m.values().stream()).anyMatch(e -> e.den().compareTo(BigInteger.valueOf(MAX_ROOT)) > 0)) {
            return Optional.empty();
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (var t : terms.entrySet()) {
            BigDecimal product = new BigDecimal(t.getValue().num()).divide(new BigDecimal(t.getValue().den()), digits);
            for (var e : t.getKey().entrySet()) {
                BigDecimal root = root(new BigDecimal(e.getKey()), e.getValue().den().intValueExact(), digits);
                product = product.multiply(root.pow(e.getValue().num().intValueExact(), digits), digits);
            }
            sum = sum.add(product, digits);
        }
        return Optional.of(sum);
    }

    /** The root of a number of at least 0, by halving in whole numbers. */
    static BigDecimal root(BigDecimal x, int n, MathContext digits) {
        if (x.signum() == 0) {
            return BigDecimal.ZERO;
        }
        // Enough places that what is under the root is a whole number with n times the digits asked for.
        int places = digits.getPrecision() + Math.max(0, x.scale() - x.precision()) / n + 2;
        BigInteger whole = x.movePointRight(places * n).toBigInteger();
        BigInteger low = BigInteger.ZERO;
        BigInteger high = BigInteger.ONE.shiftLeft(whole.bitLength() / n + 1);
        while (high.subtract(low).compareTo(BigInteger.ONE) > 0) {
            BigInteger middle = low.add(high).shiftRight(1);
            if (middle.pow(n).compareTo(whole) <= 0) {
                low = middle;
            } else {
                high = middle;
            }
        }
        return new BigDecimal(low, places);
    }

    /** As a whole number, a fraction, or a sum over one number. */
    @Override
    public String toString() {
        if (number().isPresent()) {
            return number().get().toString();
        }
        BigInteger bottom = BigInteger.ONE;
        for (Rational c : terms.values()) {
            bottom = bottom.multiply(c.den()).divide(bottom.gcd(c.den()));
        }
        TreeMap<String, BigInteger> sorted = new TreeMap<>();
        for (var t : terms.entrySet()) {
            sorted.put(product(t.getKey()), t.getValue().times(new Rational(bottom, BigInteger.ONE)).num());
        }
        StringBuilder out = new StringBuilder();
        List<String> names = new ArrayList<>(sorted.keySet());
        for (String root : names) {
            BigInteger c = sorted.get(root);
            String size = root.isEmpty() ? c.abs().toString() : c.abs().equals(BigInteger.ONE) ? root : c.abs() + "*" + root;
            out.append(out.isEmpty() ? c.signum() < 0 ? "-" : "" : c.signum() < 0 ? " - " : " + ").append(size);
        }
        return bottom.equals(BigInteger.ONE) ? out.toString() : (names.size() > 1 ? "(" + out + ")" : out) + "/" + bottom;
    }

    /** Roots of the same kind are written as one: {@code 2^(1/2)*3^(1/2)} is {@code 6^(1/2)}. */
    private static String product(SortedMap<BigInteger, Rational> roots) {
        TreeMap<Rational, BigInteger> same = new TreeMap<>();
        roots.forEach((p, e) -> same.merge(e, p, BigInteger::multiply));
        List<String> out = new ArrayList<>();
        same.forEach((e, p) -> out.add((p.signum() < 0 ? "(" + p + ")" : p) + "^(" + e + ")"));
        return String.join("*", out);
    }
}

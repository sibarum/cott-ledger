package sibarum.cott.ledger;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What powers have to do with each other. A power is known by how often it takes each thing its base is made of: {@code 6^x} takes {@code x} twos and
 * {@code x} threes, and {@code a^(b + 1)} takes {@code b} and one more of {@code a}. If some of them, each taken a whole number of times, come to a whole
 * number of those things, then their product is that product. This is the only law of powers there is here. It gives {@code a^b a^c = a^(b + c)},
 * {@code (a^b)^3 = a^(3 b)} and {@code 2^x 3^x = 6^x}, but not {@code (a^b)^c = a^(b c)}, which is not always so.
 */
final class Powers {

    /** What a 1 as the base of a power is made of, and half of it is what a -1 is. */
    static final String TURN = "turn";

    /** Past these, relations are not looked for or not used. */
    static final int MAX_POWERS = 24;
    private static final int MAX_TIMES = 64;
    private static final int MAX_PRIME = 1000;

    private static final int GUARD = 32;

    /** Something a base is made of, and one product in the exponent. */
    record Part(Object thing, Object of) {}

    private Powers() {}

    /** How often each prime number goes into {@code r}, which is above zero. What is left of a large one counts as one thing. */
    static Map<Object, Rational> primes(Rational r) {
        Map<Object, Rational> out = new HashMap<>();
        for (boolean top : new boolean[] {true, false}) {
            BigInteger n = top ? r.num() : r.den();
            for (int p = 2; p < MAX_PRIME && n.compareTo(BigInteger.ONE) > 0; p++) {
                BigInteger by = BigInteger.valueOf(p);
                while (n.mod(by).signum() == 0) {
                    n = n.divide(by);
                    out.merge(by, Rational.of(top ? 1 : -1), Rational::plus);
                }
            }
            if (n.compareTo(BigInteger.ONE) > 0) {
                out.merge(n, Rational.of(top ? 1 : -1), Rational::plus);
            }
        }
        return out;
    }

    /**
     * Whole numbers that make a sum of these rows zero, enough of them to make any other. Rows are taken from each other until only zero is left of
     * some, and what was taken is kept beside them.
     */
    static List<int[]> relations(List<Map<Part, Rational>> rows) {
        return kernel(rows).stream().filter(r -> java.util.Arrays.stream(r).allMatch(t -> t.abs().bitLength() <= 6 && t.abs().intValue() < MAX_TIMES))
                .map(r -> java.util.Arrays.stream(r).mapToInt(BigInteger::intValue).toArray()).toList();
    }

    /** Whole numbers with which the other rows make the first one, or {@code null} if there are none. */
    static BigInteger[] made(List<Map<Part, Rational>> rows) {
        BigInteger[] out = null;
        for (BigInteger[] next : kernel(rows)) {
            // Whatever goes into the first of both, some of each together have that.
            while (next[0].signum() != 0) {
                if (out == null) {
                    out = next;
                    break;
                }
                take(out, next, out[0].divide(next[0]));
                BigInteger[] less = out;
                out = next;
                next = less;
            }
        }
        if (out == null || !out[0].abs().equals(BigInteger.ONE)) {
            return null;
        }
        BigInteger sign = out[0].negate();
        return java.util.Arrays.stream(out).skip(1).map(sign::multiply).toArray(BigInteger[]::new);
    }

    /**
     * Whether these can all be whole numbers, each a row and a number beside it. Where so many of the rows come to nothing, so many of the numbers have to
     * be whole.
     */
    static boolean canBeWhole(List<Map<Part, Rational>> rows, List<Rational> beside) {
        for (BigInteger[] times : kernel(rows)) {
            Rational sum = Rational.ZERO;
            for (int k = 0; k < times.length; k++) {
                sum = sum.plus(beside.get(k).times(new Rational(times[k], BigInteger.ONE)));
            }
            if (!sum.den().equals(BigInteger.ONE)) {
                return false;
            }
        }
        return true;
    }

    private static List<BigInteger[]> kernel(List<Map<Part, Rational>> rows) {
        Map<Part, Integer> columns = new HashMap<>();
        BigInteger by = BigInteger.ONE;
        for (Map<Part, Rational> row : rows) {
            for (var e : row.entrySet()) {
                columns.putIfAbsent(e.getKey(), columns.size());
                by = by.multiply(e.getValue().den()).divide(by.gcd(e.getValue().den()));
            }
        }
        int n = rows.size();
        int c = columns.size();
        BigInteger[][] m = new BigInteger[n][c + n];
        for (int i = 0; i < n; i++) {
            java.util.Arrays.fill(m[i], BigInteger.ZERO);
            for (var e : rows.get(i).entrySet()) {
                m[i][columns.get(e.getKey())] = e.getValue().num().multiply(by.divide(e.getValue().den()));
            }
            m[i][c + i] = BigInteger.ONE;
        }
        int done = 0;
        for (int column = 0; column < c && done < n; column++) {
            while (true) {
                int least = -1;
                boolean more = false;
                for (int i = done; i < n; i++) {
                    if (m[i][column].signum() != 0) {
                        more |= least >= 0;
                        least = least < 0 || m[i][column].abs().compareTo(m[least][column].abs()) < 0 ? i : least;
                    }
                }
                if (least < 0) {
                    break;
                }
                BigInteger[] row = m[least];
                m[least] = m[done];
                m[done] = row;
                for (int i = done + 1; i < n && more; i++) {
                    take(m[i], row, m[i][column].divide(row[column]));
                }
                if (!more) {
                    done++;
                    break;
                }
            }
        }
        List<BigInteger[]> found = new ArrayList<>();
        for (int i = done; i < n; i++) {
            found.add(java.util.Arrays.copyOfRange(m[i], c, c + n));
        }
        shorten(found);
        return found;
    }

    private static void take(BigInteger[] from, BigInteger[] row, BigInteger times) {
        for (int k = 0; k < row.length && times.signum() != 0; k++) {
            from[k] = from[k].subtract(row[k].multiply(times));
        }
    }

    /** Takes them from each other as long as that makes one shorter, so that the products are short. */
    private static void shorten(List<BigInteger[]> rows) {
        for (boolean changed = true; changed;) {
            changed = false;
            for (BigInteger[] a : rows) {
                for (BigInteger[] b : rows) {
                    for (int sign = -1; sign <= 1 && a != b; sign += 2) {
                        BigInteger[] less = a.clone();
                        take(less, b, BigInteger.valueOf(sign));
                        if (length(less).compareTo(length(a)) < 0) {
                            System.arraycopy(less, 0, a, 0, a.length);
                            changed = true;
                        }
                    }
                }
            }
        }
    }

    private static BigInteger length(BigInteger[] row) {
        return java.util.Arrays.stream(row).map(BigInteger::abs).reduce(BigInteger.ZERO, BigInteger::add);
    }

    // ---- how large they are ----

    /** Bounds on {@code base^exponent}, for a base above zero, or {@code null} if it is too large or too small to be worth it. */
    static Interval power(Interval base, Interval exponent) {
        if (base.low().signum() <= 0) {
            return null;
        }
        int bits = base.bits() + GUARD;
        Interval b = finer(base, bits);
        Interval log = new Interval(log(b.low(), bits).low(), log(b.high(), bits).high(), bits);
        Interval to = finer(exponent, bits).times(log);
        if (to.low().abs().max(to.high().abs()).shiftRight(bits).bitLength() > 6) {
            return null;
        }
        return new Interval(exp(to.low(), bits).low().shiftRight(GUARD), up(exp(to.high(), bits).high()), base.bits());
    }

    /** Bounds on the real {@code n} for which {@code base^n} is {@code power}. They are the same if it is a fraction. Both are above zero, and the base is not 1. */
    static Rational[] exponent(Rational base, Rational power) {
        Map<Object, Rational> b = primes(base);
        Map<Object, Rational> p = primes(power);
        Object first = b.keySet().iterator().next();
        Rational n = p.getOrDefault(first, Rational.ZERO).over(b.get(first));
        Map<Object, Rational> to = new HashMap<>(b);
        to.replaceAll((_, k) -> k.times(n));
        to.values().removeIf(Rational::isZero);
        if (to.equals(p)) {
            return new Rational[] {n, n};
        }
        int bits = 192;
        Rational[] ends = new Rational[2];
        Interval under = log(base, bits);
        Interval over = log(power, bits);
        if (under.low().signum() * under.high().signum() <= 0) {
            return null;
        }
        for (BigInteger x : List.of(over.low(), over.high())) {
            for (BigInteger y : List.of(under.low(), under.high())) {
                Rational r = new Rational(x, y);
                ends[0] = ends[0] == null || r.compareTo(ends[0]) < 0 ? r : ends[0];
                ends[1] = ends[1] == null || r.compareTo(ends[1]) > 0 ? r : ends[1];
            }
        }
        return ends;
    }

    private static Interval log(Rational r, int bits) {
        Interval is = Interval.of(r, bits);
        return is.low().signum() <= 0 ? new Interval(BigInteger.ONE.negate(), BigInteger.ONE, bits)
                : new Interval(log(is.low(), bits).low(), log(is.high(), bits).high(), bits);
    }

    private static Interval finer(Interval i, int bits) {
        return new Interval(i.low().shiftLeft(bits - i.bits()), i.high().shiftLeft(bits - i.bits()), bits);
    }

    private static BigInteger up(BigInteger n) {
        return n.negate().shiftRight(GUARD).negate();
    }

    /** The number whose slope is one over it: with {@code y = m 2^k} and {@code t = (m - 1)/(m + 1)}, it is {@code 2 (t + t^3/3 + ...) + k log 2}. */
    private static Interval log(BigInteger y, int bits) {
        int k = y.bitLength() - 1 - bits;
        BigInteger one = BigInteger.ONE.shiftLeft(bits);
        Rational m = new Rational(y, k < 0 ? BigInteger.ONE.shiftLeft(bits + k) : one.shiftLeft(k));
        Interval out = series(m.minus(Rational.ONE).over(m.plus(Rational.ONE)), bits);
        // log 2 is the same series at 1/3.
        return k == 0 ? out : out.plus(series(Rational.of(1, 3), bits).times(Interval.of(Rational.of(k), bits)));
    }

    /** {@code 2 (t + t^3/3 + t^5/5 + ...)} for {@code t} from 0 to 1/3. What is left out is less than what was added last. */
    private static Interval series(Rational t, int bits) {
        Interval x = Interval.of(t, bits);
        Interval square = x.times(x);
        Interval out = Interval.of(Rational.ZERO, bits);
        for (int n = 1;; n += 2) {
            Interval next = x.times(Interval.of(Rational.of(2, n), bits));
            out = out.plus(next);
            if (next.high().compareTo(BigInteger.TWO) <= 0) {
                return new Interval(out.low(), out.high().add(BigInteger.TWO), bits);
            }
            x = x.times(square);
        }
    }

    /** {@code 1 + x + x^2/2 + ...} after halving {@code x} until it is small, and then squared as often. */
    private static Interval exp(BigInteger x, int bits) {
        int halves = Math.max(0, x.abs().bitLength() - bits + 1);
        Interval t = new Interval(x, x, bits);
        for (int k = 0; k < halves; k++) {
            t = t.half();
        }
        Interval one = Interval.of(Rational.ONE, bits);
        Interval out = one;
        Interval next = one;
        for (int n = 1; next.low().abs().max(next.high().abs()).compareTo(BigInteger.TWO) > 0; n++) {
            next = next.times(t).times(Interval.of(Rational.of(1, n), bits));
            out = out.plus(next);
        }
        // The rest is less than twice the last one, which is at most 2 units.
        BigInteger rest = BigInteger.valueOf(4);
        out = new Interval(out.low().subtract(rest), out.high().add(rest), bits);
        for (int k = 0; k < halves; k++) {
            out = out.times(out);
        }
        return out;
    }
}

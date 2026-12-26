package sibarum.cott.ledger;

import java.math.BigInteger;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The reading in which every number has a magnitude and an orientation, and an orientation is how often it turned. There are no angles: a turn is
 * a power of 1, so {@code 1^(1/4)} is a quarter of one, as {@code (-1)^(1/2)} is.
 *
 * <p>A whole turn is not no turn. {@code *} adds turns, {@code /} takes them away and a power multiplies them, and none is dropped on the way.
 * So {@code 1^(5/4)} is not {@code 1^(1/4)}, though they have the same value, and {@code (x^n)^(1/n)} is always {@code x}. A 1 that is not the
 * base of a power has not turned, and nor has any other positive number, or {@code (1/4)^(1/2)} would be {@code -1/2}. A negative one is half a turn on.
 *
 * <p>A sum forgets how its parts turned, and is known here only if both are fractions. Unknowns and opened pairs are not known.
 */
final class Turns {

    private static final int MAX_BITS = 4096;
    private static final int MAX_DEGREE = 64;
    private static final Rational HALF = Rational.of(1, 2);

    /** {@code size^(1/degree)}, turned by {@code turn}. {@code parted} is whether it came from a power of 1, or from
     * a part of what had turned. */
    private record Turned(Rational size, int degree, Rational turn, boolean parted) {

        static Turned of(Rational r) {
            return new Turned(r.abs(), 1, r.signum() < 0 ? HALF : Rational.ZERO, false);
        }

        /** The same number as a fraction, if it is one. */
        Optional<Rational> fraction() {
            Rational halves = turn.times(Rational.of(2));
            return degree != 1 || !isWhole(halves) ? Optional.empty()
                    : Optional.of(halves.num().testBit(0) ? size.negate() : size);
        }
    }

    private final Ledger ledger;
    private final Map<Integer, Optional<Turned>> known = new HashMap<>();
    /** Powers written by {@link #power} as something else. */
    private final Set<Integer> written = new HashSet<>();

    Turns(Ledger ledger) {
        this.ledger = ledger;
    }

    /**
     * Writes {@code base ^ exponent}. The other readings know values, and in those a whole turn is nothing. So a part of what has turned is
     * written by its parts: the magnitude, whole turns as a power of 1, and the rest, no more than half a turn, as a power of -1.
     */
    int power(int base, int exponent) {
        Optional<Turned> b = base(base);
        Optional<Rational> n = read(exponent).flatMap(Turned::fraction);
        if (b.isEmpty() || n.isEmpty() || isWhole(n.get()) || b.get().turn().isZero()
                || ledger.entry(base) instanceof Entry.Whole w && w.value().signum() < 0) {
            return ledger.power(base, exponent);
        }
        Optional<Turned> to = raised(b.get(), n.get());
        if (to.isEmpty()) {
            return ledger.power(base, exponent);
        }
        Rational turn = to.get().turn();
        // The whole number of turns that leaves more than -1/2 and at most 1/2.
        BigInteger two = BigInteger.TWO;
        BigInteger whole = floor(turn.negate().plus(HALF)).negate();
        Rational rest = turn.minus(new Rational(whole, BigInteger.ONE)).times(new Rational(two, BigInteger.ONE));
        int out = -1;
        if (!to.get().size().equals(Rational.ONE)) {
            out = size(to.get());
        }
        if (whole.signum() != 0) {
            out = times(out, ledger.power(ledger.whole(1), ledger.whole(whole)));
        }
        if (!rest.isZero()) {
            out = times(out, isWhole(rest) ? ledger.whole(-1) : ledger.power(ledger.whole(-1), write(rest)));
        }
        written.add(out);
        known.remove(out);
        return out;
    }

    private int times(int a, int b) {
        return a < 0 ? b : ledger.multiply(a, b);
    }

    private int write(Rational r) {
        int top = ledger.whole(r.num());
        return isWhole(r) ? top : ledger.divide(top, ledger.whole(r.den()));
    }

    private int size(Turned t) {
        return t.degree() == 1 ? write(t.size()) : ledger.power(write(t.size()), write(Rational.of(1, t.degree())));
    }

    /** What a number is as the base of a power: {@code size^(1/degree)}, turned so often. Empty if that is not known here. */
    record Base(Rational size, int degree, Rational turn) {}

    Optional<Base> asBase(int id) {
        return base(id).map(t -> new Base(t.size(), t.degree(), t.turn()));
    }

    /** The fraction that it is, if that is known here. */
    Optional<Rational> fraction(int id) {
        return read(id).flatMap(Turned::fraction);
    }

    /** What is left over, as a number if both are fractions. */
    int rest(int total, int side) {
        Optional<Rational> a = fraction(total);
        Optional<Rational> b = fraction(side);
        if (a.isEmpty() || b.isEmpty() || b.get().signum() <= 0) {
            return ledger.rest(total, side);
        }
        return write(a.get().minus(b.get().times(new Rational(floor(a.get().over(b.get())), BigInteger.ONE))));
    }

    /** Whether two entries have the same value. Empty if neither is written by turns, or one is not known here. */
    Optional<Boolean> same(int x, int y) {
        Optional<Turned> a = read(x);
        Optional<Turned> b = read(y);
        if (a.isEmpty() || b.isEmpty() || !a.get().parted() && !b.get().parted()) {
            return Optional.empty();
        }
        Turned p = a.get();
        Turned q = b.get();
        return Optional.of(p.size().equals(q.size()) && p.degree() == q.degree()
                && (p.size().isZero() || isWhole(p.turn().minus(q.turn()))));
    }

    /**
     * How to write what came from a power of 1, or a part of what had turned: its magnitude and its turns, all of them, and about what number it is if it is a real one.
     * Empty for any other entry, and for what is half a turn round, which a sign says.
     */
    Optional<String> show(int x, Readings readings) {
        Optional<Turned> t = read(x).filter(Turned::parted).filter(r -> !r.size().isZero());
        if (t.isEmpty()) {
            return Optional.empty();
        }
        Rational turn = t.get().turn();
        boolean real = isWhole(turn.times(Rational.of(2)));
        if (turn.equals(HALF)) {
            return Optional.empty();
        }
        if (turn.isZero()) {
            return Optional.of(readings.read(size(t.get())).possible().iterator().next().toString());
        }
        String size = t.get().degree() == 1 ? t.get().size().toString() : readings.read(size(t.get())).possible().iterator().next().exact();
        String power = "1^" + (isWhole(turn) && turn.signum() > 0 ? turn : "(" + turn + ")");
        String out = size.equals("1") ? power : size + "*" + power;
        if (!real) {
            return Optional.of(out);
        }
        int value = size(t.get());
        if (!isWhole(turn)) {
            value = ledger.multiply(ledger.whole(-1), value);
        }
        Readings.Reading read = readings.read(value).possible().iterator().next();
        return Optional.of(out + "  ~  " + (read.about() == null ? t.get().fraction().map(Rational::toString).orElse(read.exact()) : read.about()));
    }

    /** As the base of a power, where a 1 is one turn. */
    private Optional<Turned> base(int id) {
        return ledger.entry(id) instanceof Entry.Whole w && w.value().equals(BigInteger.ONE)
                ? Optional.of(new Turned(Rational.ONE, 1, Rational.ONE, true)) : read(id);
    }

    private Optional<Turned> read(int id) {
        Optional<Turned> out = known.get(id);
        if (out == null) {
            out = work(id).map(t -> written.contains(id) ? new Turned(t.size(), t.degree(), t.turn(), true) : t);
            known.put(id, out);
        }
        return out;
    }

    private Optional<Turned> work(int id) {
        return switch (ledger.entry(id)) {
            case Entry.Whole w -> Optional.of(Turned.of(new Rational(w.value(), BigInteger.ONE)));
            case Entry.Closed c -> c.op() == Op.ADD ? sum(read(c.left()), read(c.right())) : product(read(c.left()), read(c.right()));
            case Entry.Completed c when c.op() == Op.ADD -> {
                Optional<Turned> less = product(read(c.side()), Optional.of(Turned.of(Rational.of(-1))));
                boolean sign = read(c.total()).filter(t -> t.size().isZero()).isPresent();
                yield sign ? less : sum(read(c.total()), less);
            }
            case Entry.Completed c -> product(read(c.total()), read(c.side()).flatMap(s -> raised(s, Rational.of(-1))));
            case Entry.Acted a when a.join() == Op.ADD -> product(read(a.number()), read(a.value()));
            case Entry.Acted a -> read(a.number()).flatMap(Turned::fraction).flatMap(n -> base(a.value()).flatMap(b -> raised(b, n)));
            case Entry.Opened _, Entry.Unknown _ -> Optional.empty();
        };
    }

    private static Optional<Turned> sum(Optional<Turned> a, Optional<Turned> b) {
        return a.flatMap(Turned::fraction).flatMap(x -> b.flatMap(Turned::fraction).map(y -> Turned.of(x.plus(y))));
    }

    private static Optional<Turned> product(Optional<Turned> a, Optional<Turned> b) {
        if (a.isEmpty() || b.isEmpty()) {
            return Optional.empty();
        }
        Turned x = a.get();
        Turned y = b.get();
        int degree = x.degree() / BigInteger.valueOf(x.degree()).gcd(BigInteger.valueOf(y.degree())).intValue() * y.degree();
        if (degree > MAX_DEGREE) {
            return Optional.empty();
        }
        Optional<Rational> p = power(x.size(), degree / x.degree());
        Optional<Rational> q = power(y.size(), degree / y.degree());
        return p.isEmpty() || q.isEmpty() ? Optional.empty()
                : lowest(p.get().times(q.get()), degree, x.turn().plus(y.turn()), x.parted() || y.parted());
    }

    private static Optional<Turned> raised(Turned t, Rational n) {
        if (t.size().isZero() && n.signum() <= 0 || n.den().bitLength() > 16 || n.num().bitLength() > 16
                || (long) t.degree() * n.den().intValue() > MAX_DEGREE) {
            return Optional.empty();
        }
        Rational size = n.signum() < 0 ? Rational.ONE.over(t.size()) : t.size();
        boolean parted = t.parted() || !isWhole(n) && !t.turn().isZero();
        return power(size, n.num().abs().intValue())
                .flatMap(p -> lowest(p, t.degree() * n.den().intValue(), t.turn().times(n), parted));
    }

    /** With the least degree, so that one magnitude is written in one way. */
    private static Optional<Turned> lowest(Rational size, int degree, Rational turn, boolean parted) {
        if (bits(size) > MAX_BITS) {
            return Optional.empty();
        }
        for (int q = degree; q > 1; q--) {
            if (degree % q == 0) {
                BigInteger top = Ordinary.root(size.num(), q);
                BigInteger bottom = Ordinary.root(size.den(), q);
                if (top != null && bottom != null) {
                    return Optional.of(new Turned(new Rational(top, bottom), degree / q, turn, parted));
                }
            }
        }
        return Optional.of(new Turned(size, degree, turn, parted));
    }

    private static Optional<Rational> power(Rational r, int n) {
        return (long) bits(r) * n > MAX_BITS && !r.equals(Rational.ONE) ? Optional.empty() : Optional.of(new Rational(r.num().pow(n), r.den().pow(n)));
    }

    private static int bits(Rational r) {
        return Math.max(r.num().bitLength(), r.den().bitLength());
    }

    private static boolean isWhole(Rational r) {
        return r.den().equals(BigInteger.ONE);
    }

    static BigInteger floor(Rational r) {
        BigInteger[] parts = r.num().divideAndRemainder(r.den());
        return parts[1].signum() < 0 ? parts[0].subtract(BigInteger.ONE) : parts[0];
    }
}

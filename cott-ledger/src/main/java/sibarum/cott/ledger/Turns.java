package sibarum.cott.ledger;

import java.math.BigInteger;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The reading in which every number has a magnitude and an orientation, and an orientation is how often it turned. There are no angles: -1 is half
 * a turn, and any other turn is a power of it, so {@code (-1)^(1/2)} is a quarter of one. No power of 1 turns anything.
 *
 * <p>{@code *} adds turns, {@code /} takes them away and a power multiplies them. A number is only where it ends up, and not how it got there: it has
 * turned by the shortest way from 1, and where two are as short, by the one over the upper side. So {@code (-1)^(3/2)} is three quarters of a turn, which
 * is one back, and {@code ((-3)^2)^(1/2)} is 3, as it is of any 9.
 *
 * <p>A sum forgets how its parts turned, and is known here only if both are fractions. Unknowns and opened pairs are not known.
 */
final class Turns {

    private static final int MAX_BITS = 4096;
    private static final int MAX_DEGREE = 64;
    private static final Rational HALF = Rational.of(1, 2);

    /** {@code size^(1/degree)}, turned by {@code turn}. {@code parted} is whether it came from a part of what had turned. */
    private record Turned(Rational size, int degree, Rational turn, boolean parted) {

        Turned {
            // More than -1/2 and at most 1/2.
            turn = turn.plus(new Rational(floor(HALF.minus(turn)), BigInteger.ONE));
        }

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
     * Writes {@code base ^ exponent}. A part of what has turned is written by its parts: the magnitude, and the turn as a power of -1.
     */
    int power(int base, int exponent) {
        Optional<Turned> b = read(base);
        Optional<Rational> n = read(exponent).flatMap(Turned::fraction);
        if (b.isEmpty() || n.isEmpty() || isWhole(n.get()) || b.get().turn().isZero()
                || ledger.entry(base) instanceof Entry.Whole w && w.value().signum() < 0) {
            return ledger.power(base, exponent);
        }
        Optional<Turned> to = raised(b.get(), n.get());
        if (to.isEmpty()) {
            return ledger.power(base, exponent);
        }
        Rational halves = to.get().turn().times(Rational.of(2));
        int out = to.get().size().equals(Rational.ONE) ? ledger.whole(1) : size(to.get());
        if (!halves.isZero()) {
            int turned = isWhole(halves) ? ledger.whole(-1) : ledger.power(ledger.whole(-1), write(halves));
            out = to.get().size().equals(Rational.ONE) ? turned : ledger.multiply(out, turned);
        }
        written.add(out);
        known.remove(out);
        return out;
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
        return read(id).map(t -> new Base(t.size(), t.degree(), t.turn()));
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
     * How to write what came from a part of what had turned: its magnitude and a power of -1, from 0 to less than 2. Empty for any other entry, and for
     * what is half a turn round, which a sign says.
     */
    Optional<String> show(int x, Readings readings) {
        Optional<Turned> t = read(x).filter(Turned::parted).filter(r -> !r.size().isZero());
        if (t.isEmpty()) {
            return Optional.empty();
        }
        Rational halves = t.get().turn().minus(new Rational(floor(t.get().turn()), BigInteger.ONE)).times(Rational.of(2));
        if (isWhole(halves)) {
            int size = size(t.get());
            return Optional.of(readings.read(halves.isZero() ? size : ledger.multiply(ledger.whole(-1), size)).possible().iterator().next().toString());
        }
        String size = t.get().degree() == 1 ? t.get().size().toString() : readings.read(size(t.get())).possible().iterator().next().exact();
        String power = "(-1)^(" + halves + ")";
        return Optional.of(size.equals("1") ? power : size + "*" + power);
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
            case Entry.Acted a -> read(a.number()).flatMap(Turned::fraction).flatMap(n -> read(a.value()).flatMap(b -> raised(b, n)));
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

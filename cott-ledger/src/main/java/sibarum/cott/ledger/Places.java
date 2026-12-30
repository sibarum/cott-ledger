package sibarum.cott.ledger;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Where a part of a turn ends up, as bounds on how far across and how far up. {@code (-1)^(1/n)} is the zero of {@code z^n + 1} that is furthest to the right
 * and not below. So there are no angles in this either: across is half the greatest real zero of a polynomial.
 */
final class Places {

    static final int BITS = 192;
    private static final int MAX_PARTS = 24;
    /** What is nearer than this is taken to be the same, if it is one of a few that are known to be further apart. */
    private static final BigInteger NEAR = BigInteger.ONE.shiftLeft(BITS - 100);

    record Place(Interval across, Interval up) {

        static Place of(Rational r) {
            return new Place(Interval.of(r, BITS), Interval.of(Rational.ZERO, BITS));
        }

        Place plus(Place o) {
            return new Place(across.plus(o.across), up.plus(o.up));
        }

        Place times(Place o) {
            return new Place(across.times(o.across).plus(up.times(o.up).negate()), across.times(o.up).plus(up.times(o.across)));
        }

        /** {@code null} if {@code o} may be zero. */
        Place over(Place o) {
            Interval size = o.across.times(o.across).plus(o.up.times(o.up));
            if (size.low().signum() <= 0) {
                return null;
            }
            BigInteger one = BigInteger.ONE.shiftLeft(2 * BITS);
            Interval by = new Interval(one.divide(size.high()), one.divide(size.low()).add(BigInteger.ONE), BITS);
            Place top = times(new Place(o.across, o.up.negate()));
            return new Place(top.across.times(by), top.up.times(by));
        }

        /**
         * For how many halves of a turn it is there, from 0 to 2. Squaring doubles them, so whether it is then above or below says one binary digit
         * after the other.
         */
        Interval halves() {
            Place at = this;
            BigInteger digits = BigInteger.ZERO;
            int n = 0;
            for (; n < BITS; n++) {
                boolean above = at.up.low().signum() > 0;
                if (!above && at.up.high().signum() >= 0) {
                    break;
                }
                digits = digits.shiftLeft(1).add(above ? BigInteger.ZERO : BigInteger.ONE);
                at = at.times(at);
            }
            // The first digit counts ones.
            return new Interval(digits.shiftLeft(BITS + 1 - n), digits.add(BigInteger.ONE).shiftLeft(BITS + 1 - n), BITS);
        }

        /** Whether it is certainly turned further than {@code most}, either way round. That is less than half a turn. */
        boolean isPast(Place most) {
            boolean left = times(new Place(most.across, most.up.negate())).up.low().signum() > 0;
            boolean right = times(most).up.high().signum() < 0;
            // Near the numbers below zero it may be on either side of them, and is past it on both.
            return up.low().signum() > 0 ? left : up.high().signum() < 0 ? right : across.high().signum() < 0 && left && right;
        }

        /** Whether it can be zero, and is not far from it. */
        boolean isNone() {
            return isNone(across) && isNone(up);
        }

        /** Whether it is certainly not zero. */
        boolean isSome() {
            return across.low().signum() * across.high().signum() > 0 || up.low().signum() * up.high().signum() > 0;
        }

        private static boolean isNone(Interval i) {
            return i.low().signum() <= 0 && i.high().signum() >= 0 && i.high().subtract(i.low()).compareTo(NEAR) < 0;
        }
    }

    /** {@code (-1)^(1/n)}, by {@code n}. */
    private static final Map<Integer, Place> FIRST = new HashMap<>();

    private Places() {}

    /** {@code (-1)^(1/2^k)}, by {@code k}. */
    private static final List<Place> HALVED = halved();

    private static List<Place> halved() {
        List<Place> out = new ArrayList<>();
        Interval none = Interval.of(Rational.ZERO, BITS);
        out.add(Place.of(Rational.of(-1)));
        out.add(new Place(none, Interval.of(Rational.ONE, BITS)));
        for (int k = 2; k <= BITS; k++) {
            Place last = out.getLast();
            Interval across = last.across().plus(Interval.of(Rational.ONE, BITS)).half().root();
            Interval up = new Place(last.up(), none).over(new Place(across.plus(across), none)).across();
            out.add(new Place(across, up));
        }
        return List.copyOf(out);
    }

    /** By the binary digits of {@code halves}, each of which is half of the turn before it. */
    private static Place fine(Rational halves) {
        BigInteger digits = halves.num().shiftLeft(BITS).divide(halves.den());
        Place out = Place.of(Rational.ONE);
        for (int k = 0; k <= BITS; k++) {
            if (digits.testBit(BITS - k)) {
                out = out.times(HALVED.get(k));
            }
        }
        // The digits left out turn it by less than four of the last place.
        BigInteger most = BigInteger.valueOf(4);
        Interval off = new Interval(most.negate(), most, BITS);
        return new Place(out.across().plus(off), out.up().plus(off));
    }

    /** Where {@code (-1)^halves} is. */
    static Place of(Rational halves) {
        if (halves.den().compareTo(BigInteger.valueOf(MAX_PARTS)) > 0) {
            BigInteger round = halves.den().shiftLeft(1);
            return fine(new Rational(halves.num().mod(round), halves.den()));
        }
        int n = halves.den().intValue();
        Place first;
        synchronized (FIRST) {
            first = FIRST.computeIfAbsent(n, Places::first);
        }
        Place out = Place.of(Rational.ONE);
        for (int k = halves.num().mod(BigInteger.valueOf(2L * n)).intValue(); k > 0; k--) {
            out = out.times(first);
        }
        return out;
    }

    private static Place first(int n) {
        if (n == 1) {
            return Place.of(Rational.of(-1));
        }
        // With y = z + 1/z, each z^k + 1/z^k is a polynomial in y, and that of n is -2.
        Poly y = Poly.variable(0);
        Poly before = Poly.of(Rational.of(2));
        Poly now = y;
        for (int k = 1; k < n; k++) {
            Poly next = y.times(now).minus(before);
            before = now;
            now = next;
        }
        RealRoots roots = Ordinary.roots(Ordinary.once(now.plus(Poly.of(Rational.of(2))), 0), 0);
        Interval across = roots.bounds(roots.count() - 1, BITS).half();
        return new Place(across, Interval.of(Rational.ONE, BITS).plus(across.times(across).negate()).root());
    }

    /** The polynomial with the fewest powers that has {@code (-1)^halves} as a zero. */
    static Poly smallest(Rational halves, int x) {
        // It comes to 1 after this many times and not before.
        int n = 2 * halves.den().intValue() / (halves.num().testBit(0) ? 1 : 2);
        return smallest(n, x, new HashMap<>());
    }

    /**
     * If {@code p} has a power of -1 as a zero and this is where that is, for how many halves of a turn, from 0 to less than 2. Otherwise {@code null}.
     */
    static Rational halves(Poly p, int x, Place at) {
        Map<Integer, Poly> known = new HashMap<>();
        for (int n = 1; n <= 2 * MAX_PARTS; n++) {
            if (smallest(n, x, known).equals(p)) {
                for (int k = 0; k < n; k++) {
                    Place is = of(Rational.of(2L * k, n));
                    if (is != null && at.plus(is.times(of(Rational.ONE))).isNone()) {
                        return Rational.of(2L * k, n);
                    }
                }
            }
        }
        return null;
    }

    private static Poly smallest(int n, int x, Map<Integer, Poly> known) {
        Poly out = known.get(n);
        if (out == null) {
            out = Poly.variable(x).power(n).minus(Poly.ONE);
            for (int d = 1; d < n; d++) {
                if (n % d == 0) {
                    out = Basis.divide(out, smallest(d, x, known));
                }
            }
            known.put(n, out);
        }
        return out;
    }

    /** Which of these numbers {@code top/bottom} is, or {@code null} if it is none of them. */
    static Rational which(Place top, Place bottom, List<Rational> of) {
        for (Rational r : of) {
            if (top.plus(bottom.times(Place.of(r.negate()))).isNone()) {
                return r;
            }
        }
        return null;
    }
}

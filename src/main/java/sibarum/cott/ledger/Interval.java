package sibarum.cott.ledger;

import java.math.BigInteger;

/** Bounds on a real number, in units of {@code 2^-bits}. Every operation rounds outwards, so the bounds always hold. */
record Interval(BigInteger low, BigInteger high, int bits) {

    static Interval of(Rational r, int bits) {
        BigInteger[] q = floorDivide(r.num().shiftLeft(bits), r.den());
        return new Interval(q[0], q[1].signum() == 0 ? q[0] : q[0].add(BigInteger.ONE), bits);
    }

    private static BigInteger[] floorDivide(BigInteger n, BigInteger d) {
        BigInteger[] q = n.divideAndRemainder(d);
        return q[1].signum() < 0 ? new BigInteger[] {q[0].subtract(BigInteger.ONE), q[1].add(d)} : q;
    }

    Interval plus(Interval o) {
        return new Interval(low.add(o.low), high.add(o.high), bits);
    }

    Interval negate() {
        return new Interval(high.negate(), low.negate(), bits);
    }

    Interval times(Interval o) {
        BigInteger a = low.multiply(o.low);
        BigInteger b = low.multiply(o.high);
        BigInteger c = high.multiply(o.low);
        BigInteger d = high.multiply(o.high);
        return new Interval(a.min(b).min(c.min(d)).shiftRight(bits), up(a.max(b).max(c.max(d)), bits), bits);
    }

    Interval half() {
        return new Interval(low.shiftRight(1), up(high, 1), bits);
    }

    /** The root of a number already known not to be negative. */
    Interval root() {
        BigInteger l = low.signum() <= 0 ? BigInteger.ZERO : low.shiftLeft(bits).sqrt();
        BigInteger h = high.signum() <= 0 ? BigInteger.ZERO : high.shiftLeft(bits).sqrt().add(BigInteger.ONE);
        return new Interval(l, h, bits);
    }

    private static BigInteger up(BigInteger n, int shift) {
        return n.negate().shiftRight(shift).negate();
    }
}

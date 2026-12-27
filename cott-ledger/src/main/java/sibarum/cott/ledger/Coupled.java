package sibarum.cott.ledger;

/**
 * Exact arithmetic with two coupled pairs. {@code a} closes to {@code s} and {@code p}, {@code b} to {@code t} and
 * {@code q}, and {@code a * b} is a side of a third pair with sum {@code r} and product {@code p * q}. Everything else
 * follows, {@code b * a} included. The rule is the one in {@code Couplings.lean}.
 */
record Coupled(Rational s, Rational p, Rational t, Rational q, Rational r) {

    /** {@code w + x * a + y * b + z * (a * b)}. */
    record Value(Rational w, Rational x, Rational y, Rational z) {

        static final Value FIRST = new Value(Rational.ZERO, Rational.ONE, Rational.ZERO, Rational.ZERO);
        static final Value SECOND = new Value(Rational.ZERO, Rational.ZERO, Rational.ONE, Rational.ZERO);

        static Value of(Rational w) {
            return new Value(w, Rational.ZERO, Rational.ZERO, Rational.ZERO);
        }

        Value plus(Value o) {
            return new Value(w.plus(o.w), x.plus(o.x), y.plus(o.y), z.plus(o.z));
        }

        Value scale(Rational by) {
            return new Value(w.times(by), x.times(by), y.times(by), z.times(by));
        }

        boolean isFraction() {
            return x.isZero() && y.isZero() && z.isZero();
        }

        boolean isZero() {
            return w.isZero() && isFraction();
        }
    }

    private static Value value(Rational w, Rational x, Rational y, Rational z) {
        return new Value(w, x, y, z);
    }

    Value times(Value m, Value n) {
        return m.scale(n.w).plus(byFirst(m).scale(n.x)).plus(bySecond(m).scale(n.y))
                .plus(bySecond(byFirst(m)).scale(n.z));
    }

    /** {@code m * a}, from {@code b * a = (r - s*t) + t*a + s*b - a*b} and {@code a*b*a = r*a + p*b - t*p}. */
    private Value byFirst(Value m) {
        Rational zero = Rational.ZERO;
        return value(p.negate(), s, zero, zero).scale(m.x)
                .plus(value(r.minus(s.times(t)), t, s, Rational.of(-1)).scale(m.y))
                .plus(value(t.times(p).negate(), r, p, zero).scale(m.z))
                .plus(Value.FIRST.scale(m.w));
    }

    /** {@code m * b}. */
    private Value bySecond(Value m) {
        Rational zero = Rational.ZERO;
        return value(zero, zero, zero, Rational.ONE).scale(m.x)
                .plus(value(q.negate(), zero, t, zero).scale(m.y))
                .plus(value(zero, q.negate(), zero, t).scale(m.z))
                .plus(Value.SECOND.scale(m.w));
    }

    /** Every pair's sides exchanged, which also turns the order round. */
    Value mirror(Value m) {
        Rational minus = Rational.of(-1);
        return value(both(m).minus(m.w), m.x.times(minus), m.y.times(minus), m.z.times(minus));
    }

    /** A value and its mirror, added. */
    Rational both(Value m) {
        return m.w.plus(m.w).plus(m.x.times(s)).plus(m.y.times(t)).plus(m.z.times(r));
    }

    /** A value and its mirror, multiplied. */
    Rational size(Value m) {
        return times(m, mirror(m)).w();
    }

    /** Whether the size is positive for every value but zero. The second number is the twist in {@code Couplings.lean}. */
    boolean everyDirectionTurns() {
        Rational four = Rational.of(4);
        Rational first = s.times(s).minus(four.times(p));
        Rational twist = s.times(s).times(q).plus(t.times(t).times(p)).plus(r.times(r)).minus(s.times(t).times(r))
                .minus(four.times(p).times(q));
        return first.signum() < 0 && twist.signum() < 0;
    }
}

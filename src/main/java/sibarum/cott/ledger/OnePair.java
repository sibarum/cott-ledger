package sibarum.cott.ledger;

import java.util.List;

/**
 * Directions by one pair, {@code q + p * unit} with fractions for {@code q} and {@code p}. The unit is a side of an opened
 * pair, chosen by whoever reads.
 */
final class OnePair {

    /** {@code q + p * unit}. */
    record Direction(Rational q, Rational p) {

        static final Direction ZERO = new Direction(Rational.ZERO, Rational.ZERO);
        static final Direction ONE = new Direction(Rational.ONE, Rational.ZERO);

        boolean isZero() {
            return q.isZero() && p.isZero();
        }

        Direction plus(Direction o) {
            return new Direction(q.plus(o.q), p.plus(o.p));
        }

        Direction scale(Rational by) {
            return new Direction(q.times(by), p.times(by));
        }

        /** Above zero if {@code o} is ahead by less than half a turn, below if behind, and zero if they are in line. */
        int ahead(Direction o) {
            return q.times(o.p).minus(p.times(o.q)).signum();
        }

        boolean faces(Direction o) {
            return ahead(o) == 0 && q.signum() == o.q.signum() && p.signum() == o.p.signum();
        }

        /** Whether the short way to {@code o} passes the start, and which way. */
        int passes(Direction o) {
            int ahead = ahead(o);
            if (p.signum() < 0 && o.p.signum() >= 0 && ahead > 0) {
                return 1;
            }
            return p.signum() >= 0 && o.p.signum() < 0 && ahead < 0 ? -1 : 0;
        }
    }

    // The unit satisfies unit * unit = sum * unit - product, whatever pair it came from.

    private record Rule(Rational sum, Rational product) {}

    private final Algebra algebra;
    private final int unit;
    private Rule rule;

    OnePair(Algebra algebra, int unit) {
        this.algebra = algebra;
        this.unit = unit;
    }

    Direction times(Direction a, Direction b) throws LinkReading.NotSettled {
        Rule r = rule();
        Rational square = a.p().times(b.p());
        return new Direction(a.q().times(b.q()).minus(square.times(r.product())),
                a.q().times(b.p()).plus(a.p().times(b.q())).plus(square.times(r.sum())));
    }

    /** The other side in place of the unit. It turns back by as much, at some size. */
    Direction mirror(Direction a) throws LinkReading.NotSettled {
        return new Direction(a.q().plus(a.p().times(rule().sum())), a.p().negate());
    }

    /** Whether turning by the unit ever comes back to the start. Then nothing but zero has size zero. */
    boolean comesRound() throws LinkReading.NotSettled {
        Rule r = rule();
        return r.sum().times(r.sum()).compareTo(Rational.of(4).times(r.product())) < 0;
    }

    Direction read(int id) throws LinkReading.NotSettled {
        return read(LinkReading.exact(algebra, id));
    }

    Direction read(Form f) throws LinkReading.NotSettled {
        Form u = LinkReading.exact(algebra, unit);
        int side = side(u);
        Rational p = coefficient(f, side).over(coefficient(u, side));
        Form rest = f.minus(u.scale(p));
        if (!rest.isRational()) {
            throw new LinkReading.NotSettled("a step rests on some other pair than the unit's");
        }
        return new Direction(rest.constant(), p);
    }

    private Rule rule() throws LinkReading.NotSettled {
        if (rule == null) {
            Form u = LinkReading.exact(algebra, unit);
            Form square = algebra.times(u, u);
            int side = side(u);
            Rational sum = coefficient(square, side).over(coefficient(u, side));
            Form rest = square.minus(u.scale(sum));
            if (!rest.isRational()) {
                throw new LinkReading.NotSettled("the unit's pair does not have fractions for its sum and product");
            }
            rule = new Rule(sum, rest.constant().negate());
        }
        return rule;
    }

    private static int side(Form u) throws LinkReading.NotSettled {
        if (u.sides().size() != 1) {
            throw new LinkReading.NotSettled("the unit has to rest on exactly one pair");
        }
        return u.sides().first();
    }

    private static Rational coefficient(Form f, int side) {
        return f.terms().getOrDefault(List.of(side), Rational.ZERO);
    }
}

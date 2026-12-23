package sibarum.cott.ledger;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The reading of links by one pair. It never asks what the nodes come to: a link says how one direction stands to
 * another, and this asks whether the links agree round their loops.
 *
 * <p>A direction is an unreduced pair {@code q + p * unit}. The unit is a side of an opened pair, chosen by whoever
 * reads, and the other side gives every count the opposite sign. Turning is multiplication, and full turns are counted by
 * noting each time the starting direction is passed. That needs only signs, so there are no angles here.
 *
 * <p>A step goes the short way. Exactly half a turn has no short way, so both ways are left possible.
 */
public final class Loops extends LinkReading<Loops.Place> {

    /** One link of a path, followed as written or backwards. */
    public record Move(int link, boolean forward) {}

    private static final Set<Boolean> EITHER = Set.of(true, false);

    /** {@code q + p * unit}. */
    private record Direction(Rational q, Rational p) {}

    /** A direction, and how often the start was passed on the way to it. */
    record Place(Direction direction, int passes) {}

    private final int unit;
    private final Algebra algebra;

    /** {@code unit} is an entry that comes to a side of an opened pair with fractions for its sum and product. */
    public Loops(Ledger ledger, int unit) {
        super(ledger);
        this.unit = unit;
        this.algebra = new Algebra(ledger);
    }

    /** These links in turn, each as written. */
    public static List<Move> forward(int... links) {
        List<Move> out = new ArrayList<>();
        for (int link : links) {
            out.add(new Move(link, true));
        }
        return out;
    }

    /**
     * How many full turns a loop makes. Nothing fits if it does not come back to its direction, which is a contradiction
     * between its links. Any count but zero is a twist: every link is good, and the loop still does not undo itself.
     */
    public Answer<Integer> turns(List<Move> loop) {
        return ask(Set.of(), linksOf(ledger, loop), ways -> {
            Place end = round(loop, ways);
            return end == null ? null : end.passes();
        });
    }

    /**
     * Whether every node can be labelled so that every link is met, when a label is a direction and a count of full turns
     * kept up to {@code sheets}. With one sheet only directions matter. With two the label is a choice of square root,
     * and with zero sheets the count is kept in full, as for a logarithm. Nothing fits if the directions alone
     * contradict each other.
     */
    public Answer<Boolean> fits(int sheets) {
        if (sheets < 0) {
            throw new IllegalArgumentException("sheets cannot be negative");
        }
        return ask(EITHER, allLinks(), ways -> label(ways, (reached, there) -> {
            int extra = reached.passes() - there.passes();
            return sheets == 0 ? extra == 0 : extra % sheets == 0;
        }));
    }

    // ---- turning ----

    @Override
    Place start() {
        return new Place(new Direction(Rational.ONE, Rational.ZERO), 0);
    }

    @Override
    boolean meet(Place x, Place y) {
        return faces(x.direction(), y.direction());
    }

    @Override
    boolean undecided(int step) throws NotSettled, Impossible {
        Direction d = step(step);
        return d.p().isZero() && d.q().signum() < 0;
    }

    @Override
    Place turn(Place at, int step, boolean forward, Boolean way) throws NotSettled, Impossible {
        Direction by = forward ? step(step) : mirror(step(step));
        Direction to = times(at.direction(), by);
        int passed = way == null ? passed(at.direction(), to) : passedHalf(at.direction(), way == forward);
        return new Place(to, at.passes() + passed);
    }

    /** Whether the short way from {@code x} to {@code y} passes the start, and which way. */
    private static int passed(Direction x, Direction y) {
        int ahead = x.q().times(y.p()).minus(x.p().times(y.q())).signum();
        if (x.p().signum() < 0 && y.p().signum() >= 0 && ahead > 0) {
            return 1;
        }
        return x.p().signum() >= 0 && y.p().signum() < 0 && ahead < 0 ? -1 : 0;
    }

    /** The same for exactly half a turn. */
    private static int passedHalf(Direction x, boolean forward) {
        boolean firstHalf = x.p().signum() > 0 || x.p().isZero() && x.q().signum() > 0;
        return forward ? (firstHalf ? 0 : 1) : (firstHalf ? -1 : 0);
    }

    private static boolean faces(Direction x, Direction y) {
        return x.q().times(y.p()).equals(x.p().times(y.q())) && x.q().signum() == y.q().signum()
                && x.p().signum() == y.p().signum();
    }

    // The unit satisfies unit * unit = sum * unit - product, whatever pair it came from.

    private record Rule(Rational sum, Rational product) {}

    private Direction times(Direction a, Direction b) throws NotSettled {
        Rule r = rule();
        Rational square = a.p().times(b.p());
        return new Direction(a.q().times(b.q()).minus(square.times(r.product())),
                a.q().times(b.p()).plus(a.p().times(b.q())).plus(square.times(r.sum())));
    }

    /** The other side in place of the unit. It turns back by as much, at some size. */
    private Direction mirror(Direction a) throws NotSettled {
        return new Direction(a.q().plus(a.p().times(rule().sum())), a.p().negate());
    }

    private Rule rule() throws NotSettled {
        Form u = exact(algebra, unit);
        Form square = algebra.times(u, u);
        int side = side();
        Rational sum = coefficient(square, side).over(coefficient(u, side));
        Form rest = square.minus(u.scale(sum));
        if (!rest.isRational()) {
            throw new NotSettled("the unit's pair does not have fractions for its sum and product");
        }
        return new Rule(sum, rest.constant().negate());
    }

    private int side() throws NotSettled {
        Form u = exact(algebra, unit);
        if (u.sides().size() != 1) {
            throw new NotSettled("the unit has to rest on exactly one pair");
        }
        return u.sides().first();
    }

    private Direction step(int step) throws NotSettled, Impossible {
        Form f = exact(algebra, step);
        Form u = exact(algebra, unit);
        int side = side();
        Rational p = coefficient(f, side).over(coefficient(u, side));
        Form rest = f.minus(u.scale(p));
        if (!rest.isRational()) {
            throw new NotSettled("a step rests on some other pair than the unit's");
        }
        Direction d = new Direction(rest.constant(), p);
        if (d.q().isZero() && d.p().isZero()) {
            throw new Impossible();
        }
        Rule r = rule();
        boolean comesRound = r.sum().times(r.sum()).compareTo(Rational.of(4).times(r.product())) < 0;
        if (!comesRound) {
            Rational size = times(d, mirror(d)).q();
            Rational both = d.q().plus(mirror(d).q());
            if (size.signum() <= 0 || both.signum() <= 0) {
                throw new NotSettled("this pair never comes round, and a step leaves the side it can reach");
            }
        }
        return d;
    }

    private static Rational coefficient(Form f, int side) {
        return f.terms().getOrDefault(List.of(side), Rational.ZERO);
    }
}

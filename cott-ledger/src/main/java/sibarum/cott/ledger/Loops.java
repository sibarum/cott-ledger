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

    /** A direction, and how often the start was passed on the way to it. */
    record Place(OnePair.Direction direction, int passes) {}

    private final OnePair pair;

    /** {@code unit} is an entry that comes to a side of an opened pair with fractions for its sum and product. */
    public Loops(Ledger ledger, int unit) {
        super(ledger);
        this.pair = new OnePair(new Algebra(ledger), unit);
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
        return new Place(OnePair.Direction.ONE, 0);
    }

    @Override
    boolean meet(Place x, Place y) {
        return x.direction().faces(y.direction());
    }

    @Override
    boolean undecided(int step) throws NotSettled, Impossible {
        OnePair.Direction d = step(step);
        return d.p().isZero() && d.q().signum() < 0;
    }

    @Override
    Place turn(Place at, int step, boolean forward, Boolean way) throws NotSettled, Impossible {
        OnePair.Direction by = forward ? step(step) : pair.mirror(step(step));
        OnePair.Direction to = pair.times(at.direction(), by);
        int passed = way == null ? at.direction().passes(to) : passedHalf(at.direction(), way == forward);
        return new Place(to, at.passes() + passed);
    }

    /** Whether exactly half a turn from {@code x} passes the start, and which way. */
    private static int passedHalf(OnePair.Direction x, boolean forward) {
        boolean firstHalf = x.p().signum() > 0 || x.p().isZero() && x.q().signum() > 0;
        return forward ? (firstHalf ? 0 : 1) : (firstHalf ? -1 : 0);
    }

    private OnePair.Direction step(int step) throws NotSettled, Impossible {
        OnePair.Direction d = pair.read(step);
        if (d.isZero()) {
            throw new Impossible();
        }
        if (!pair.comesRound()) {
            Rational size = pair.times(d, pair.mirror(d)).q();
            Rational both = d.q().plus(pair.mirror(d).q());
            if (size.signum() <= 0 || both.signum() <= 0) {
                throw new NotSettled("this pair never comes round, and a step leaves the side it can reach");
            }
        }
        return d;
    }
}

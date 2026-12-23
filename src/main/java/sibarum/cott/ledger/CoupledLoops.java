package sibarum.cott.ledger;

import java.util.Set;

/**
 * The reading of links by two coupled pairs, where the order of steps matters. Like {@link Loops}, it never asks what the
 * nodes come to.
 *
 * <p>An orientation is a step up to any multiple but zero, so a step and its negative are one orientation. A loop that
 * comes back to its orientation has either undone itself or ends at the negative, which is a twist. There is no count
 * beyond that.
 *
 * <p>A step goes the short way, which is the one of the two that leans toward staying put. If its two sides sum to zero it
 * is half a turn and leans neither way, so both are left possible.
 */
public final class CoupledLoops extends LinkReading<Coupled.Value> {

    private static final Set<Boolean> EITHER = Set.of(true, false);

    private final Algebra algebra;
    private final Ledger.Coupling coupling;

    public CoupledLoops(Ledger ledger, Ledger.Coupling coupling) {
        super(ledger);
        if (!ledger.couplings().contains(coupling)) {
            throw new IllegalArgumentException("the coupling is not in the ledger");
        }
        this.algebra = new Algebra(ledger);
        this.coupling = coupling;
    }

    /** Whether a loop ends twisted. Nothing fits if it does not come back to its orientation. */
    public Answer<Boolean> twisted(java.util.List<Loops.Move> loop) {
        return ask(EITHER, linksOf(ledger, loop), ways -> {
            Coupled.Value end = round(loop, ways);
            return end == null ? null : end.w().signum() < 0;
        });
    }

    /**
     * Whether every node can be labelled so that every link is met. With one sheet the label is an orientation. With two it
     * is one of the two steps that give it. Nothing fits if the orientations alone contradict each other.
     */
    public Answer<Boolean> fits(int sheets) {
        if (sheets != 1 && sheets != 2) {
            throw new IllegalArgumentException("an orientation has two steps, so one sheet or two");
        }
        return ask(EITHER, allLinks(), ways -> label(ways, (reached, there) -> sheets == 1
                || rule().times(reached, rule().mirror(there)).w().signum() > 0));
    }

    @Override
    Coupled.Value start() {
        return Coupled.Value.of(Rational.ONE);
    }

    @Override
    boolean undecided(int step) throws NotSettled, Impossible {
        return rule().both(step(step)).isZero();
    }

    @Override
    Coupled.Value turn(Coupled.Value at, int step, boolean forward, Boolean way) throws NotSettled, Impossible {
        Coupled rule = rule();
        Coupled.Value by = step(step);
        if (way == null ? rule.both(by).signum() < 0 : !way) {
            by = by.scale(Rational.of(-1));
        }
        return rule.times(at, forward ? by : rule.mirror(by));
    }

    @Override
    boolean meet(Coupled.Value x, Coupled.Value y) throws NotSettled {
        return rule().times(x, rule().mirror(y)).isFraction();
    }

    // ---- what steps come to, with the order kept ----

    private Coupled rule() throws NotSettled {
        Entry.Opened a = (Entry.Opened) ledger.entry(coupling.first());
        Entry.Opened b = (Entry.Opened) ledger.entry(coupling.second());
        Coupled rule = new Coupled(fraction(algebra, a.sum()), fraction(algebra, a.product()),
                fraction(algebra, b.sum()), fraction(algebra, b.product()), fraction(algebra, coupling.sum()));
        if (!rule.everyDirectionTurns()) {
            throw new NotSettled("with this coupling some directions never come round");
        }
        return rule;
    }

    private Coupled.Value step(int id) throws NotSettled, Impossible {
        Coupled.Value v = value(id);
        if (v.isZero()) {
            throw new Impossible();
        }
        return v;
    }

    private Coupled.Value value(int id) throws NotSettled, Impossible {
        Coupled rule = rule();
        return switch (ledger.entry(id)) {
            case Entry.Whole _ -> Coupled.Value.of(fraction(algebra, id));
            case Entry.Closed c -> c.op() == Op.ADD ? value(c.left()).plus(value(c.right()))
                    : rule.times(value(c.left()), value(c.right()));
            case Entry.Completed c when c.op() == Op.ADD ->
                    value(c.total()).plus(value(c.side()).scale(Rational.of(-1)));
            case Entry.Completed c -> {
                // x * side = total, so side is undone on the right.
                Coupled.Value side = value(c.side());
                Coupled.Value total = value(c.total());
                if (side.isZero()) {
                    if (total.isZero()) {
                        throw new NotSettled("#" + id + " could be anything");
                    }
                    throw new Impossible();
                }
                yield rule.times(total, rule.mirror(side)).scale(Rational.ONE.over(rule.size(side)));
            }
            case Entry.Opened o -> {
                Entry.Opened a = (Entry.Opened) ledger.entry(coupling.first());
                Entry.Opened b = (Entry.Opened) ledger.entry(coupling.second());
                if (o.pair() != a.pair() && o.pair() != b.pair()) {
                    throw new NotSettled("a step rests on a pair outside the coupling");
                }
                boolean left = o.pair() == a.pair();
                Coupled.Value side = left ? Coupled.Value.FIRST : Coupled.Value.SECOND;
                yield o.first() == (left ? a : b).first() ? side : rule.mirror(side);
            }
            default -> throw new NotSettled("#" + id + " is not read where order matters");
        };
    }
}

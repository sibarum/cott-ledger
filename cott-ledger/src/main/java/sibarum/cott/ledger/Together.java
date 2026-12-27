package sibarum.cott.ledger;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Asks whether steps can all have values at once. Here a step is one whose square is a fraction, so it is a side of a pair
 * with sum zero, and a value for it is one of that pair's two sides as a plain number. A loop is met if the values multiply
 * to what the steps do.
 *
 * <p>The steps of one loop have to commute, so that order is no part of the question. One loop alone can always be met. The
 * reading finds out whether loops that share steps can be met together, by adding up their demands. It does not try choices
 * one by one.
 */
public final class Together {

    private static final Set<Boolean> EITHER = Set.of(true, false);

    private final Ledger ledger;
    private final List<Ledger.Coupling> couplings;
    private final Algebra algebra;
    private Beside rule;
    private final Map<Integer, Beside.Value> known = new HashMap<>();

    /** What a loop asks: an odd or even number of these steps take the other side. */
    private record Demand(BitSet steps, boolean odd) {}

    /** Demands added together, and which loops they came from. */
    private record Sum(BitSet steps, boolean odd, BitSet loops) {}

    /** The couplings are taken side by side, each commuting with the others. No pair may be in two of them. */
    public Together(Ledger ledger, List<Ledger.Coupling> couplings) {
        this.ledger = ledger;
        this.couplings = List.copyOf(couplings);
        this.algebra = new Algebra(ledger);
        Set<Integer> pairs = new HashSet<>();
        for (Ledger.Coupling c : couplings) {
            if (!ledger.couplings().contains(c)) {
                throw new IllegalArgumentException("the coupling is not in the ledger");
            }
            if (!pairs.add(opened(c.first()).pair()) || !pairs.add(opened(c.second()).pair())) {
                throw new IllegalArgumentException("a pair is in two couplings");
            }
        }
    }

    /** Whether one value for each step meets every loop. Nothing fits if some loop does not come back. */
    public Answer<Boolean> fits(List<List<Loops.Move>> loops) {
        try {
            return Answer.of(Set.of(clash(demands(loops)).isEmpty()));
        } catch (LinkReading.Impossible e) {
            return Answer.of(Set.of());
        } catch (LinkReading.NotSettled | Algebra.TooLarge e) {
            return Answer.unsettled(EITHER, e.getMessage());
        }
    }

    /**
     * Loops that cannot be met together, by their places in the list, though they can if any one of them is left out. There
     * are none if everything fits.
     */
    public Answer<Set<Integer>> reason(List<List<Loops.Move>> loops) {
        try {
            return Answer.of(Set.of(Set.copyOf(clash(demands(loops)))));
        } catch (LinkReading.Impossible e) {
            return Answer.of(Set.of());
        } catch (LinkReading.NotSettled | Algebra.TooLarge e) {
            return Answer.unsettled(Set.of(), e.getMessage());
        }
    }

    /**
     * Some demands that add up to asking for an odd number of nothing. Empty if there are none. The kept demands never add up
     * to nothing among themselves, so a demand does so with just one set of them, and with no part of that set.
     */
    private static Set<Integer> clash(List<Demand> demands) {
        List<Sum> kept = new ArrayList<>();
        for (int i = 0; i < demands.size(); i++) {
            BitSet steps = (BitSet) demands.get(i).steps().clone();
            boolean odd = demands.get(i).odd();
            BitSet loops = new BitSet();
            loops.set(i);
            for (Sum k : kept) {
                if (steps.get(k.steps().nextSetBit(0))) {
                    steps.xor(k.steps());
                    odd ^= k.odd();
                    loops.xor(k.loops());
                }
            }
            if (!steps.isEmpty()) {
                kept.add(new Sum(steps, odd, loops));
            } else if (odd) {
                return new HashSet<>(loops.stream().boxed().toList());
            }
        }
        return new HashSet<>();
    }

    private List<Demand> demands(List<List<Loops.Move>> loops) throws LinkReading.NotSettled, LinkReading.Impossible {
        List<Demand> out = new ArrayList<>();
        for (List<Loops.Move> loop : loops) {
            LinkReading.linksOf(ledger, loop);
            out.add(demand(loop));
        }
        return out;
    }

    private Demand demand(List<Loops.Move> loop) throws LinkReading.NotSettled, LinkReading.Impossible {
        BitSet steps = new BitSet();
        Beside.Value product = rule().fraction(Rational.ONE);
        List<Beside.Value> seen = new ArrayList<>();
        // Values whose square is negative are quarter turns as numbers. Going back undoes one.
        int quarters = 0;
        boolean odd = false;
        for (Loops.Move m : loop) {
            int id = ledger.links().get(m.link()).step();
            Beside.Value v = value(id);
            for (Beside.Value before : seen) {
                if (!rule().times(before, v).equals(rule().times(v, before))) {
                    throw new LinkReading.NotSettled("two steps of one loop do not commute, so they have no values together");
                }
            }
            seen.add(v);
            Beside.Value square = rule().times(v, v);
            if (!square.isFraction()) {
                throw new LinkReading.NotSettled("the square of #" + id + " is not a fraction");
            }
            int sign = square.constant().signum();
            if (sign == 0) {
                throw new LinkReading.NotSettled("#" + id + " squares to zero, so it cannot be undone");
            }
            // To undo a step is to multiply by it, up to the fraction it squares to.
            product = rule().times(product, m.forward() ? v : v.scale(Rational.ONE.over(square.constant())));
            if (v.isFraction()) {
                odd ^= v.constant().signum() < 0; // already a value
            } else {
                steps.flip(id);
                quarters += sign > 0 ? 0 : m.forward() ? 1 : -1;
            }
        }
        if (!product.isFraction()) {
            throw new LinkReading.Impossible();
        }
        // The steps commute, so the product squares to a positive fraction and the quarters are even in number.
        odd ^= Math.floorMod(quarters, 4) == 2;
        odd ^= product.constant().signum() < 0;
        return new Demand(steps, odd);
    }

    // ---- what steps come to ----

    private Beside rule() throws LinkReading.NotSettled {
        if (rule == null) {
            List<Coupled> systems = new ArrayList<>();
            for (Ledger.Coupling c : couplings) {
                Entry.Opened a = opened(c.first());
                Entry.Opened b = opened(c.second());
                systems.add(new Coupled(LinkReading.fraction(algebra, a.sum()), LinkReading.fraction(algebra, a.product()),
                        LinkReading.fraction(algebra, b.sum()), LinkReading.fraction(algebra, b.product()),
                        LinkReading.fraction(algebra, c.sum())));
            }
            rule = new Beside(systems);
        }
        return rule;
    }

    private Entry.Opened opened(int id) {
        return (Entry.Opened) ledger.entry(id);
    }

    private Beside.Value value(int id) throws LinkReading.NotSettled {
        Beside.Value v = known.get(id);
        if (v == null) {
            v = work(id);
            known.put(id, v);
        }
        return v;
    }

    private Beside.Value work(int id) throws LinkReading.NotSettled {
        return switch (ledger.entry(id)) {
            case Entry.Whole _ -> rule().fraction(LinkReading.fraction(algebra, id));
            case Entry.Closed c -> c.op() == Op.ADD ? value(c.left()).plus(value(c.right()))
                    : rule().times(value(c.left()), value(c.right()));
            case Entry.Completed c when c.op() == Op.ADD ->
                    value(c.total()).plus(value(c.side()).scale(Rational.of(-1)));
            case Entry.Opened o -> {
                for (int i = 0; i < couplings.size(); i++) {
                    Entry.Opened a = opened(couplings.get(i).first());
                    Entry.Opened b = opened(couplings.get(i).second());
                    if (o.pair() == a.pair() || o.pair() == b.pair()) {
                        boolean left = o.pair() == a.pair();
                        Coupled.Value side = left ? Coupled.Value.FIRST : Coupled.Value.SECOND;
                        yield rule().in(i, o.first() == (left ? a : b).first() ? side
                                : rule().systems().get(i).mirror(side));
                    }
                }
                throw new LinkReading.NotSettled("a step rests on a pair outside the couplings");
            }
            default -> throw new LinkReading.NotSettled("#" + id + " is not read here");
        };
    }
}

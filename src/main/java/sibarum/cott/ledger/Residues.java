package sibarum.cott.ledger;

import java.math.BigInteger;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * The reading that remembers what cancelled. Every entry comes to a {@link Memory}: its value, and beside it whatever {@code +} erased on
 * the way. So {@code 3 - 3} and {@code 5 - 5} both have the value 0, and are not the same.
 *
 * <p>{@code t - s} is read as {@code t + (-s)}, so that the cancelling is carried out. Read as "what and s make t", {@code x - x} would be a
 * bare 0 and keep nothing ({@code completion_forgets} in {@code LedgerMemory.lean}).
 *
 * <p>A 0 as typed is one zero, {@code 0^1}, just as 1 is {@code 0^0}. It is what {@code 1 - 1} comes to. So {@code 0 + 0} is two zeros,
 * {@code 5 * 0} keeps the 5 and its one, and {@code 1/0} is {@code 0^-1}. A bare 0, which remembers nothing, comes only from what cancels above a zero.
 *
 * <p>Ones are counted too: {@code 1 * 1} is 1 with two ones. Every number as typed but 0 has one, since 2 is {@code 1 + 1}, so {@code 2 * 3} is 6 with
 * two. Each entry is finished before anything uses it: {@code 1/1^2} is 1 by the time something is taken from it. Dividing takes ones out,
 * leaves the last, and what it did not find is owed: {@code 1/1^2} owes one, and times {@code 1^2} it is 1 again.
 *
 * <p>What else cancels by {@code *} is not kept: {@code 7/7} is 1. How many ones an exponent has is not kept either. Opened pairs and entries
 * that mention themselves are not settled.
 */
public final class Residues {

    private static final Set<Boolean> EITHER = Set.of(true, false);

    private sealed interface Read {}

    private record Exact(Memory memory) implements Read {}

    private record Nothing() implements Read {}

    private record Anything() implements Read {}

    private record Unsettled(String why) implements Read {}

    private interface Step {
        Read apply(Memory left, Memory right);
    }

    private final Ledger ledger;
    private final Map<Integer, Read> known = new HashMap<>();
    private final Set<Integer> inProgress = new HashSet<>();

    public Residues(Ledger ledger) {
        this.ledger = ledger;
    }

    /** What the entry comes to, with what cancelled. */
    public Answer<Memory> read(int x) {
        return switch (reading(x)) {
            case Exact e -> Answer.of(Set.of(e.memory()));
            case Nothing _ -> Answer.of(Set.of());
            case Anything _ -> Answer.unsettled(Set.of(), "it could be anything");
            case Unsettled u -> Answer.unsettled(Set.of(), u.why());
        };
    }

    /** Whether two entries have the same value and remember the same. */
    public Answer<Boolean> same(int x, int y) {
        Read a = reading(x);
        Read b = reading(y);
        if (a instanceof Nothing || b instanceof Nothing) {
            return Answer.of(Set.of());
        }
        if (a instanceof Unsettled u) {
            return Answer.unsettled(EITHER, u.why());
        }
        if (b instanceof Unsettled u) {
            return Answer.unsettled(EITHER, u.why());
        }
        if (a instanceof Exact l && b instanceof Exact r) {
            return Answer.of(Set.of(l.memory().equals(r.memory())));
        }
        return x == y ? Answer.of(Set.of(true)) : Answer.unsettled(EITHER, "one of them could be anything");
    }

    /** The entry worked out. For looking at only. */
    public String show(int x) {
        return switch (reading(x)) {
            case Exact e -> e.memory().toString();
            case Nothing _ -> "nothing fits";
            case Anything _ -> "anything";
            case Unsettled u -> "not settled: " + u.why();
        };
    }

    private Read reading(int id) {
        Read r = known.get(id);
        if (r != null) {
            return r;
        }
        if (!inProgress.add(id)) {
            return new Unsettled("#" + id + " mentions itself, and what a loop remembers is not known");
        }
        try {
            r = work(id);
        } finally {
            inProgress.remove(id);
        }
        // An unsettled one may only be waiting for a definition, or reflect where the walk came from.
        if (!(r instanceof Unsettled)) {
            known.put(id, r);
        }
        return r;
    }

    /** A whole number as typed. 0 is one zero. */
    private static Memory typed(BigInteger value) {
        return value.signum() == 0 ? Memory.ZERO : Memory.of(new Rational(value, BigInteger.ONE));
    }

    private Read work(int id) {
        return switch (ledger.entry(id)) {
            case Entry.Whole w -> new Exact(typed(w.value()));
            case Entry.Closed c -> both(c.left(), c.right(), (l, r) -> new Exact(c.op() == Op.ADD ? l.close(r) : l.times(r)));
            case Entry.Completed c -> both(c.total(), c.side(),
                    (t, s) -> c.op() == Op.ADD ? new Exact(t.close(s.negate())) : quotient(t, s));
            case Entry.Acted a -> both(a.number(), a.value(), (n, v) -> a.join() == Op.ADD ? new Exact(n.times(v)) : power(v, n));
            case Entry.Opened _ -> new Unsettled("#" + id + " is a side of a pair, and what a side remembers is not known");
            case Entry.Unknown _ -> {
                var definition = ledger.definition(id);
                yield definition.isEmpty() ? new Unsettled("#" + id + " has no definition yet") : reading(definition.getAsInt());
            }
        };
    }

    private Read both(int left, int right, Step step) {
        Read a = reading(left);
        Read b = reading(right);
        if (a instanceof Nothing || b instanceof Nothing) {
            return new Nothing();
        }
        if (a instanceof Unsettled) {
            return a;
        }
        if (b instanceof Unsettled) {
            return b;
        }
        return a instanceof Exact l && b instanceof Exact r ? step.apply(l.memory(), r.memory())
                : new Unsettled("it uses an entry that could be anything");
    }

    private static Read quotient(Memory total, Memory side) {
        if (side.isNothing()) {
            return total.isNothing() ? new Anything() : new Nothing();
        }
        return total.over(side).<Read>map(Exact::new)
                .orElseGet(() -> new Unsettled("what the quotient remembers goes on for ever"));
    }

    private static Read power(Memory base, Memory exponent) {
        if (!exponent.residue().isNothing() && !exponent.equals(Memory.ZERO)) {
            return new Unsettled("the exponent remembers something, and what a power makes of that is not known");
        }
        Rational n = exponent.equals(Memory.ZERO) ? Rational.ZERO : exponent.value().orElseThrow();
        if (!n.den().equals(BigInteger.ONE) || n.abs().compareTo(Rational.of(Algebra.MAX_POWER)) > 0) {
            return new Unsettled("only whole powers up to " + Algebra.MAX_POWER + " are multiplied out");
        }
        Memory out = n.signum() == 0 ? Memory.ONE : base;
        for (int i = n.abs().num().intValue(); i > 1; i--) {
            out = out.times(base);
        }
        return n.signum() < 0 ? quotient(Memory.ONE, out) : new Exact(out);
    }
}

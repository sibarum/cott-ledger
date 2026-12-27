package sibarum.cott.ledger;

import java.util.Set;

/**
 * The reading in which every opened pair is new. Nothing is approximated, and no side is told from its partner. Two
 * entries are the same if the rules of the pairs make them so.
 */
public final class NewPairs {

    private static final Set<Boolean> EITHER = Set.of(true, false);

    private final Algebra algebra;

    public NewPairs(Ledger ledger) {
        this.algebra = new Algebra(ledger);
    }

    /** Whether two entries come to the same thing. */
    public Answer<Boolean> same(int x, int y) {
        Meaning a = algebra.meaning(x);
        Meaning b = algebra.meaning(y);
        if (a instanceof Meaning.Nothing || b instanceof Meaning.Nothing) {
            return Answer.of(Set.of());
        }
        if (a instanceof Meaning.Unsettled u) {
            return Answer.unsettled(EITHER, u.why());
        }
        if (b instanceof Meaning.Unsettled u) {
            return Answer.unsettled(EITHER, u.why());
        }
        if (a instanceof Meaning.Exact l && b instanceof Meaning.Exact r) {
            return Answer.of(Set.of(l.form().equals(r.form())));
        }
        return x == y ? Answer.of(Set.of(true)) : Answer.unsettled(EITHER, "one of them could be anything");
    }

    /**
     * The size: the product of the entry with all its mirror images, which exchange the sides of a pair. It is exact and
     * does not depend on which side is which. It can be zero for an entry that is not.
     */
    public Answer<Rational> size(int x) {
        return switch (algebra.meaning(x)) {
            case Meaning.Exact e -> {
                try {
                    yield Answer.of(Set.of(algebra.size(e.form())));
                } catch (Algebra.TooLarge t) {
                    yield Answer.unsettled(Set.of(), t.getMessage());
                }
            }
            case Meaning.Nothing _ -> Answer.of(Set.of());
            case Meaning.Anything _ -> Answer.unsettled(Set.of(), "it could be anything");
            case Meaning.Unsettled u -> Answer.unsettled(Set.of(), u.why());
        };
    }

    /** The entry worked out, with sides written by id. For looking at, not for deciding anything. */
    public String show(int x) {
        return switch (algebra.meaning(x)) {
            case Meaning.Exact e -> e.form().toString();
            case Meaning.Nothing _ -> "nothing fits";
            case Meaning.Anything _ -> "anything";
            case Meaning.Unsettled u -> "not settled: " + u.why();
        };
    }
}

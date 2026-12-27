package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Number systems that nobody asks for by name. Each comes from entries that mention themselves, read with every pair new.
 * That separate pairs commute is part of that reading, and everything else here follows from the definitions.
 */
class SelfDefinitionsTest {

    private final Ledger l = new Ledger();
    private final NewPairs pairs = new NewPairs(l);
    private final int zero = l.whole(0);
    private final int one = l.whole(1);
    private final int minus = l.whole(-1);

    private static <T> void settled(T expected, Answer<T> answer) {
        assertEquals(Answer.of(Set.of(expected)), answer);
    }

    private void same(int x, int y) {
        settled(true, pairs.same(x, y));
    }

    private void differ(int x, int y) {
        settled(false, pairs.same(x, y));
    }

    private int times(int first, int... rest) {
        int out = first;
        for (int r : rest) {
            out = l.multiply(out, r);
        }
        return out;
    }

    private int plus(int first, int... rest) {
        int out = first;
        for (int r : rest) {
            out = l.add(out, r);
        }
        return out;
    }

    /** {@code x = total / x}. */
    private int over(int total) {
        int x = l.unknown();
        l.define(x, l.divide(total, x));
        return x;
    }

    /** {@code e = e + e * e}. */
    private int small() {
        int e = l.unknown();
        l.define(e, l.add(e, l.multiply(e, e)));
        return e;
    }

    /** Nothing says how the two stand to each other. What they make together are the tessarines. */
    @Test
    void theSameParadoxTwiceMakesTheTessarines() {
        int x = over(minus);
        int y = over(minus);
        differ(x, y);

        int xy = times(x, y);
        same(xy, times(y, x));
        same(times(xy, xy), one);
        differ(xy, one);
        differ(xy, minus);

        // Neither of these is zero, and their product is.
        int more = plus(one, xy);
        int less = l.subtract(one, xy);
        differ(more, zero);
        differ(less, zero);
        same(times(more, less), zero);
        settled(Rational.ZERO, pairs.size(more));
        assertTrue(pairs.same(l.divide(one, more), one).unsettled() != null);
    }

    @Test
    void threeTimesMakesTheTricomplexNumbers() {
        int x = over(minus);
        int y = over(minus);
        int z = over(minus);
        int xy = times(x, y);
        int yz = times(y, z);
        int xz = times(x, z);
        same(times(x, y, z, x, y, z), minus);
        same(times(xy, yz), times(minus, xz));

        // No two of these have a product of zero, and all three do.
        int a = plus(one, xy);
        int b = plus(one, yz);
        int c = plus(one, xz);
        differ(times(a, b), zero);
        differ(times(b, c), zero);
        differ(times(a, c), zero);
        same(times(a, b, c), zero);
    }

    /** Dual numbers: what comes with {@code e} is the slope. */
    @Test
    void whatItsOwnSquareDoesNotChange() {
        int e = small();
        same(times(e, e), zero);
        differ(e, zero);

        // x^3 at 3 is 27, with slope 27. 1/x at 3 is 1/3, with slope -1/9.
        int x = plus(l.whole(3), e);
        same(times(x, x, x), plus(l.whole(27), times(l.whole(27), e)));
        same(l.divide(one, x), l.subtract(l.divide(one, l.whole(3)), l.divide(e, l.whole(9))));
    }

    /** Twice over, what comes with both is the slope of the slope. */
    @Test
    void theSlopeOfTheSlope() {
        int e = small();
        int d = small();
        int both = plus(e, d);
        differ(times(both, both), zero);
        same(times(both, both, both), zero);

        // The slope of x^3 has slope 6 * x, which is 18 at 3.
        int x = plus(l.whole(3), both);
        same(times(x, x, x), plus(l.whole(27), times(l.whole(27), both), times(l.whole(18), e, d)));
    }

    /** {@code p} and {@code 1 - p} cut everything in two, and the halves do not touch. */
    @Test
    void whatIsItsOwnSquareCutsInTwo() {
        int p = l.unknown();
        l.define(p, l.multiply(p, p));
        differ(p, zero);
        differ(p, one);
        int rest = l.subtract(one, p);
        same(times(rest, rest), rest);
        same(times(p, rest), zero);

        // So a product is worked out in each half by itself: 2 * 5 in one and 3 * 7 in the other.
        int x = plus(times(l.whole(2), p), times(l.whole(3), rest));
        int y = plus(times(l.whole(5), p), times(l.whole(7), rest));
        same(times(x, y), plus(times(l.whole(10), p), times(l.whole(21), rest)));
    }

    /** The Eisenstein numbers. */
    @Test
    void aCubeRootOfMinusOneThatIsNotMinusOne() {
        int o = l.unknown();
        l.define(o, l.subtract(one, l.divide(one, o)));
        same(times(o, o, o), minus);
        differ(o, minus);
        assertTrue(new Reals(l).compare(o, zero).nothingFits());
    }

    /** No definition here mentions 2. */
    @Test
    void theRootOfTwoFromMinusOneAlone() {
        int r = over(over(minus));
        same(times(r, r, r, r), minus);
        int sum = plus(r, l.divide(one, r));
        same(times(sum, sum), l.whole(2));
        differ(sum, zero);
    }
}

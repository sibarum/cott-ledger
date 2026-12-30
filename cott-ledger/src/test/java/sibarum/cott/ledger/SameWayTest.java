package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.Test;

/** Which things face the same general direction, said and asked in the calculator with {@code &}. */
class SameWayTest {

    private static final String OPEN = "not settled: it can be so or not";

    private Calculator c = new Calculator();

    private void says(String expected, String line) {
        assertEquals(expected, c.enter(line), line);
    }

    private void rejected(String line) {
        String said = c.enter(line);
        assertTrue(said.startsWith(Calculator.REJECTED), line + ": " + said);
    }

    /** Both or neither below zero. Zero faces no way. */
    @Test
    void realNumbersHaveTheSameSign() {
        says("yes", "2 &? 3");
        says("yes", "-2 &? -3");
        says("no", "2 &? -3");
        says("yes", "2 !&? -3");
        says("no", "0 &? 0");
        says("yes", "0 !&? 0");
        says("no", "0 &? 1");
        says("yes", "2^(1/2) - 2 &? -1");
        says("no", "1/0 &? 1");
    }

    /** Less than a quarter of a turn apart, so not at a quarter. Which root is called i makes no difference. */
    @Test
    void complexNumbers() {
        says("", "i^2 = -1");
        says("yes", "i &? i");
        says("yes", "2i &? 3i");
        says("yes", "-2i &? -3i");
        says("no", "i &? -i");
        says("no", "i &? 1");
        says("yes", "1 + i &? 1");
        says("yes", "1 + i &? i");
        says("no", "1 + i &? 1 - i");
        // There is still no order.
        says("no order: i^2 is below 0", "i <? 2i");
    }

    @Test
    void agreesWithExactNumbers() {
        Random random = new Random(7);
        for (int k = 0; k < 60; k++) {
            int[] n = random.ints(5, -4, 5).toArray();
            c = new Calculator();
            says("", "i^2 = -1");
            says(n[0] * n[2] + n[1] * n[3] > 0 ? "yes" : "no", "(" + n[0] + ") + (" + n[1] + ") i &? (" + n[2] + ") + (" + n[3] + ") i");
        }
    }

    @Test
    void partsOfATurn() {
        for (int[] n : new int[][] {{0, 1, 3}, {1, 2, 3}, {0, 2, 3}, {0, 1, 5}, {0, 1, 2}, {1, 3, 4}, {1, 6, 10}, {2, 7, 10}, {0, 9, 5}}) {
            // They are this many halves of a turn apart, over n[2], and a whole turn is 2.
            int apart = Math.min(n[1] - n[0], 2 * n[2] - (n[1] - n[0]));
            says(2 * apart < n[2] ? "yes" : "no", "(-1)^(" + n[0] + "/" + n[2] + ") &? (-1)^(" + n[1] + "/" + n[2] + ")");
        }
    }

    /** The same numbers, made from a sixth of a turn and not a quarter. */
    @Test
    void doesNotDependOnWhatTheyAreMadeFrom() {
        says("", "w^3 = -1, w != -1");
        says("yes", "w &? 1");
        says("yes", "w &? w^2");
        says("no", "w^2 &? 1");
        says("no", "2w - 1 &? 1");
        says("yes", "2w - 1 &? w");
    }

    @Test
    void quaternions() {
        c.enter("$H()");
        says("yes", "i &? i");
        says("no", "i &? j");
        says("no", "i + j &? k");
        says("yes", "i + j &? j");
        says("yes", "k &? k");
        says("yes", "1 + k &? 1");
    }

    /** These do not turn. They are one or two real numbers side by side, and each has to have the same sign. */
    @Test
    void splitAndDualNumbersByParts() {
        c.enter("$Split()");
        says("yes", "h &? h");
        says("no", "h &? 1");
        says("no", "-h &? h");
        says("yes", "2 + h &? 1");
        // Nothing undoes this, so like 0 it faces no way.
        says("no", "1 + h &? 1 + h");
        rejected("h & 1");
        says("", "i^2 = -1");
        says("yes", "i h &? i h");
        says("no", "i h &? i");
        says("", ":clear");
        c.enter("$Dual()");
        says("no", "eps &? eps");
        says("yes", "1 + eps &? 1");
        says("no", "1 + eps &? -1");
    }

    @Test
    void saidOfUnknowns() {
        says(OPEN, "x &? 1");
        says("", "x & 1");
        says("yes", "x &? 1");
        says("yes", "1 &? x");
        says("no", "x !&? 1");
        says("no", "x &? -1");
        says("yes", "2x &? 3");
        says("yes", "x &? x");
        says("yes", "x + 1 &? 1");
        says("yes, if x is a real number", "x >? 0");
        says("different", "x =? 0");
        says(Calculator.REJECTED + "x and 1 face the same way (to ask, write x !&? 1)", "x !& 1");
        rejected("x = -2");
        says("", "x = 3");
    }

    @Test
    void addsUpButDoesNotChain() {
        says("", "x & 1, y & 1");
        says("yes", "x + y &? 1");
        says("yes, if x is a real number and y is a real number", "x &? y");
        says("", ":clear");
        says("", "a & b, b & c");
        // Both have the sign of what b has along 1, whether or not b is real.
        says("yes, if a is a real number and c is a real number", "a &? c");
        says("", "i^2 = -1, a = 1, b = 1 + i");
        says("", "c = -1 + 2i");
        says("no", "a &? c");
        says("", ":clear");
        says("", "a <= a, b <= b, c <= c, a & b, b & c");
        says("yes", "a b >? 0");
        says("yes", "a &? c");
        says("", "a > 0");
        says("yes", "c >? 0");
    }

    /** Both can be turned together. */
    @Test
    void turnedTogether() {
        says("", "i^2 = -1, z & 1");
        says("yes", "i z &? i");
        says("", "z & i");
        says("yes", "z &? 1 + i");
        says("yes", "-i z &? 1");
        rejected("z = -3 + i");
        says("", "z = 3 + i");
    }

    /** What was said to be real has nothing beside it. */
    @Test
    void theOtherPartOfWhatIsReal() {
        says("", "i^2 = -1, p <= p, q <= q, m = p + q i");
        says(OPEN, "m &? 1");
        says("", "m & 1");
        says("yes", "p >? 0");
        says(OPEN, "m &? i");
        says("", "q > 0");
        says("yes", "m &? i");
        says("", ":clear");
        says("", "i^2 = -1, p <= p, q <= q, m = p + q i, m + 3 + 4i <= 0");
        says("same", "q =? -4");
        says("yes", "p <=? -3");
        says("yes", "m &? -i");
        rejected("q = 4");
        says("", ":clear");
        says("", "i^2 = -1, x + i <= 5");
        rejected("x <= x");
        says("yes", "x &? -i");
    }

    @Test
    void narrowsWhatFits() {
        says("", "x^2 = 4");
        says(OPEN, "x &? 1");
        says("", "x & 1");
        says("2", "x");
        says("", ":clear");
        says("", "x !& x");
        rejected("x = 1");
    }

    @Test
    void whatCannotBeSaid() {
        says(Calculator.REJECTED + "2 and -3 do not face the same way (to ask, write 2 &? -3)", "2 & -3");
        says(Calculator.REJECTED + "2 and 3 face the same way (to ask, write 2 !&? 3)", "2 !& 3");
        says("cannot read that: an & stands between two things only; use commas for more", "a & b & c");
        says("cannot read that: an &? stands between two things only; use commas for more", "a &? b &? c");
        says("cannot read that: an & stands between two things only; use commas for more", "a & b < c");
        assertTrue(c.enter("a && b").startsWith("cannot read that"));
        assertTrue(c.enter("a !&& b").startsWith("cannot read that"));
        says("", "x & 1");
        c.enter(":nolaws");
        says("not settled: which way things face needs the laws", "x &? 1");
        says("different", "x =? 0");
    }

    /** Of two square roots the one meant is never to the left, so nothing has to be said of {@code y}. */
    @Test
    void rootsNeverPointLeft() {
        says("Rejected! Reason: (-1) and y^(1/2) do not face the same way (to ask, write (-1) &? y^(1/2))", "(-1) & y^(1/2)");
        says("Rejected! Reason: y^(1/2) is not below 0 (to ask, write y^(1/2) <? 0)", "y^(1/2) < 0");
        says("no", "y^(1/3) &? -1");
        says("no", "y^(-1/2) &? -1");
        says("no", "y^(1/2) + z^(1/2) &? -1");
        c.enter("w = y^(1/2) + 1");
        says("Rejected! Reason: w is not below 1 (to ask, write w <? 1)", "w < 1");
    }

    /** It can be zero or straight up, and a greater power can point left. */
    @Test
    void rootsCanBeAnyOther() {
        for (String line : new String[] {"y^(1/2) & 1", "y^(1/2) >= 0", "y^(1/2) !& 1", "y^(1/2) & (-1)^(1/2)", "y^(2/3) & -1", "y^2 & -1"}) {
            says("", line);
            c.enter(":clear");
        }
        c.enter("y^(1/2) <= 0");
        says("same", "y^(1/2) =? 0");
        c.enter(":clear");
        c.enter("y = -1");
        says("no", "y^(1/2) &? 1");
        says("no", "y^(1/2) &? -1");
    }
}

package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Unknowns defined through each other: the claims of {@code Mutual.lean}, asked of the ledger. */
class MutualTest {

    private final Ledger l = new Ledger();
    private final NewPairs pairs = new NewPairs(l);
    private final Reals reals = new Reals(l);
    private final int one = l.whole(1);

    private static <T> void settled(T expected, Answer<T> answer) {
        assertEquals(Answer.of(Set.of(expected)), answer);
    }

    private void same(int x, int y) {
        settled(true, pairs.same(x, y));
    }

    private void digits(int x, String... expected) {
        assertEquals(Answer.of(Set.of(expected)), reals.digits(x, 6));
    }

    private int times(int a, int b) {
        return l.multiply(a, b);
    }

    @Test
    void twoUnknownsThroughOne() {
        // x = y - 1 with y = x * x is x = x * x - 1, whichever is asked first.
        int x = l.unknown();
        int y = l.unknown();
        l.define(y, times(x, x));
        l.define(x, l.subtract(y, one));
        digits(y, "2.618033", "0.381966");
        digits(x, "1.618033", "-0.618033");
        same(y, l.add(x, one));
        settled(Order.SAME, reals.compare(y, l.add(x, one)));
        settled(Order.SAME, reals.compare(y, times(x, x)));
    }

    @Test
    void aRingOfThree() {
        int x = l.unknown();
        int y = l.unknown();
        int z = l.unknown();
        l.define(x, l.add(y, one));
        l.define(y, times(z, z));
        l.define(z, l.subtract(x, l.whole(3)));
        digits(z, "2.000000", "-1.000000");
        same(y, l.subtract(x, one));
        same(times(z, z), y);
    }

    @Test
    void whatMakesANumberClashes() {
        // x = y + 1 and y = x + 1 make 2 (twoWay_clash), and three in a ring make 3.
        int x = l.unknown();
        int y = l.unknown();
        l.define(x, l.add(y, one));
        l.define(y, l.add(x, one));
        assertTrue(pairs.same(x, x).nothingFits());
        assertTrue(reals.compare(y, one).nothingFits());

        int a = l.unknown();
        int b = l.unknown();
        int c = l.unknown();
        l.define(a, l.add(b, one));
        l.define(b, l.add(c, one));
        l.define(c, l.add(a, one));
        assertTrue(reals.compare(b, one).nothingFits());
        // What clashes stays where it is.
        settled(Order.LESS, reals.compare(one, l.whole(2)));
    }

    @Test
    void noOneUnknownOnEveryLoop() {
        // Each mentions itself and the other, so they are worked out together.
        int x = l.unknown();
        int y = l.unknown();
        l.define(x, l.subtract(times(x, x), y));
        l.define(y, l.subtract(times(y, y), x));
        digits(x, "2.000000", "0.000000");
        same(y, l.subtract(times(x, x), x));
        settled(Order.SAME, reals.compare(x, y));
    }

    @Test
    void togetherEachStillFitsItsDefinition() {
        int x = l.unknown();
        int y = l.unknown();
        int xDefinition = l.add(times(x, y), one);
        int yDefinition = l.subtract(times(x, x), times(y, y));
        l.define(x, xDefinition);
        l.define(y, yDefinition);
        same(x, xDefinition);
        same(y, yDefinition);
        settled(Order.SAME, reals.compare(x, xDefinition));
        settled(Order.SAME, reals.compare(y, yDefinition));
        assertEquals(2, reals.digits(x, 6).possible().size());
    }

    @Test
    void togetherTheyCanClash() {
        // x = x * x + y says y = x - x * x, and then y = 2 * y - x + x * x + 1 asks for 0 = 1.
        int x = l.unknown();
        int y = l.unknown();
        l.define(x, l.add(times(x, x), y));
        l.define(y, l.add(l.add(l.subtract(l.add(y, y), x), times(x, x)), one));
        assertTrue(pairs.same(x, y).nothingFits());
        assertTrue(reals.compare(x, one).nothingFits());
    }

    @Test
    void togetherOnTopOfAPair() {
        // Two whose definitions use a root of 2.
        int root = l.open(l.whole(0), l.whole(-2)).first();
        int x = l.unknown();
        int y = l.unknown();
        int xDefinition = l.subtract(times(x, x), times(root, y));
        int yDefinition = l.subtract(times(y, y), x);
        l.define(x, xDefinition);
        l.define(y, yDefinition);
        same(x, xDefinition);
        same(y, yDefinition);
        settled(Order.SAME, reals.compare(y, yDefinition));
    }

    @Test
    void togetherWithDivision() {
        // x = x * y - 1/y and y = y * x - 2.
        int x = l.unknown();
        int y = l.unknown();
        int xDefinition = l.subtract(times(x, y), l.divide(one, y));
        int yDefinition = l.subtract(times(y, x), l.whole(2));
        l.define(x, xDefinition);
        l.define(y, yDefinition);
        same(x, xDefinition);
        same(y, yDefinition);
        settled(Order.SAME, reals.compare(x, xDefinition));
    }

    @Test
    void slopesGoThroughBoth() {
        // x = y - t with y = x * x: as t moves, x moves by 1 / (2 * x - 1).
        int t = l.unknown();
        int x = l.unknown();
        int y = l.unknown();
        l.define(x, l.subtract(y, t));
        l.define(y, times(x, x));
        Answer<List<Integer>> found = new Slopes(l).slopes(x, t, one, 1);
        assertTrue(found.isSettled(), found::toString);
        List<Integer> s = found.possible().iterator().next();
        same(s.get(1), l.divide(one, l.subtract(l.add(s.get(0), s.get(0)), one)));
    }

    /**
     * Where one unknown is on every loop, working the two out together has to give the same as going round through it. The values of {@code x}
     * under every choice of side are the zeros of one polynomial, and the two ways have to give the same polynomial.
     */
    @Test
    void bothWaysAgree() {
        Random random = new Random(7);
        int compared = 0;
        for (int round = 0; round < 60; round++) {
            Ledger book = new Ledger();
            int x = book.unknown();
            int y = book.unknown();
            book.define(x, polynomial(book, y, random));
            book.define(y, polynomial(book, x, random));
            Algebra through = new Algebra(book);
            Algebra together = new Algebra(book);
            Meaning one = through.meaning(x);
            Map<Integer, Meaning> both = new Mutual(together, book, List.of(x, y)).solve();
            if (one instanceof Meaning.Exact a && both.get(x) instanceof Meaning.Exact b) {
                assertArrayEquals(through.values(a.form()), together.values(b.form()), "round " + round);
                compared++;
            } else {
                assertEquals(one.getClass(), both.get(x).getClass(), "round " + round);
            }
        }
        assertTrue(compared > 40, "compared " + compared);
    }

    /** {@code a + b * v + c * v * v}, with small whole numbers. */
    private static int polynomial(Ledger book, int v, Random random) {
        int a = book.whole(random.nextInt(7) - 3);
        int b = book.whole(random.nextInt(7) - 3);
        int c = book.whole(random.nextInt(5) - 2);
        return book.add(book.add(a, book.multiply(b, v)), book.multiply(c, book.multiply(v, v)));
    }
}

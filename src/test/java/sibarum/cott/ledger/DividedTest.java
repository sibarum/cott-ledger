package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Loops that divide by what they ask for: the claims of {@code Divided.lean}, asked of the ledger. Clearing a loop of its divisions can add
 * places that only fit by dividing by zero. Where that is a number over zero they are left out. Where it is {@code 0/0}, which rules nothing
 * out, it is not settled.
 */
class DividedTest {

    private final Ledger l = new Ledger();
    private final NewPairs pairs = new NewPairs(l);
    private final Reals reals = new Reals(l);
    private final int zero = l.whole(0);
    private final int one = l.whole(1);

    private void digits(int x, String... expected) {
        assertEquals(Answer.of(Set.of(expected)), reals.digits(x, 6));
    }

    private int over(int top, int bottom) {
        return l.divide(top, bottom);
    }

    @Test
    void whatOnlyFitsByOneOverZeroIsLeftOut() {
        // Cleared, x = 1/(1/(x * x)) is x = x * x, which 0 and 1 fit. At 0 it asks for 1/0.
        int x = l.unknown();
        l.define(x, over(one, over(one, l.multiply(x, x))));
        assertEquals(Answer.of(Set.of(true)), pairs.same(x, one));
        digits(x, "1.000000");
    }

    @Test
    void aRepeatedFalseRoot() {
        // x = 1/(1/x^3) is x = x^3 cleared, and 0 goes, however often it was there.
        int x = l.unknown();
        l.define(x, over(one, over(one, l.power(x, l.whole(3)))));
        digits(x, "1.000000", "-1.000000");
        assertEquals(Answer.of(Set.of(true)), pairs.same(l.multiply(x, x), one));
    }

    @Test
    void whenAllThatFitsDividesByZero() {
        // x = 1/(1/(2 * x)) is x = 2 * x cleared, and only 0 fits that.
        int x = l.unknown();
        l.define(x, over(one, over(one, l.multiply(l.whole(2), x))));
        assertTrue(reals.compare(x, zero).nothingFits());
        assertTrue(pairs.same(x, x).nothingFits());
    }

    @Test
    void zeroOverZeroIsNotLeftOut() {
        // x = (2 * x)/x: 2 fits, and at 0 it is 0/0, which rules nothing out.
        int x = l.unknown();
        l.define(x, over(l.multiply(l.whole(2), x), x));
        assertNotNull(reals.compare(x, l.whole(2)).unsettled());
    }

    @Test
    void anInnerDivisionDecides() {
        // x = 1/(x - 1) + x/(x - 1): at x = 1 the first is 1/0, whatever the second is. Cleared it is x * (x - 1) = 1 + x.
        int x = l.unknown();
        int less = l.subtract(x, one);
        l.define(x, l.add(over(one, less), over(x, less)));
        digits(x, "2.414213", "-0.414213");
    }

    /** Random loops that divide, made from known zeros: what is found has to fit, and at no place divide by zero. */
    @Test
    void whatIsFoundFits() {
        Random random = new Random(11);
        int settled = 0;
        for (int round = 0; round < 80; round++) {
            Ledger book = new Ledger();
            int x = book.unknown();
            int a = book.whole(random.nextInt(5) - 2);
            int b = book.whole(random.nextInt(5) - 2);
            int c = book.whole(random.nextInt(3) + 1);
            // x = (x * x + a)/(x + b) + c, or turned over once more.
            int inner = book.divide(book.add(book.multiply(x, x), a), book.add(x, b));
            int definition = random.nextBoolean() ? book.add(inner, c) : book.divide(book.whole(1), book.divide(book.whole(1), book.add(inner, c)));
            book.define(x, definition);
            Reals r = new Reals(book);
            Answer<Order> fits = r.compare(x, definition);
            if (fits.unsettled() == null) {
                assertTrue(fits.possible().isEmpty() || fits.possible().equals(Set.of(Order.SAME)), "round " + round + ": " + fits);
                Answer<Order> bottom = r.compare(book.add(x, b), book.whole(0));
                assertTrue(!bottom.possible().contains(Order.SAME), "round " + round + " divides by zero");
                settled++;
            }
        }
        assertTrue(settled > 60, "settled " + settled);
    }
}

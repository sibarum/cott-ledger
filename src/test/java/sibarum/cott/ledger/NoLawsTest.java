package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** What the lines of a ledger say when no law is assumed, and division by zero completes. */
class NoLawsTest {

    private final Ledger l = new Ledger();
    private final NoLaws free = new NoLaws(l);
    private final int zero = l.whole(0);
    private final int one = l.whole(1);
    private final int two = l.whole(2);

    private void same(int x, int y) {
        assertEquals(Answer.of(Set.of(true)), free.same(x, y), () -> free.show(x) + " against " + free.show(y));
    }

    private void differ(int x, int y) {
        assertEquals(Answer.of(Set.of(false)), free.same(x, y), () -> free.show(x) + " against " + free.show(y));
    }

    private int times(int a, int b) {
        return l.multiply(a, b);
    }

    @Test
    void wholeNumbersByTheirTables() {
        same(l.add(two, l.whole(3)), l.whole(5));
        same(times(two, l.whole(3)), l.whole(6));
        same(l.divide(l.whole(6), two), l.whole(3));
        same(l.subtract(two, l.whole(5)), l.whole(-3));
        same(l.power(two, l.whole(10)), l.whole(1024));
        same(times(two, zero), zero);
    }

    @Test
    void theSameQuestionTwiceIsOneValue() {
        // Each copy is no second fit for the other, so both are what the table says, or one new value.
        int six = l.whole(6);
        same(l.divide(six, two), l.whole(3));
        same(l.divide(six, two), l.whole(3));
        int five = l.whole(5);
        int a = l.subtract(five, zero);
        int b = l.subtract(five, zero);
        same(a, five);
        same(b, five);
        int half = l.divide(one, two);
        same(l.divide(one, two), half);
        assertTrue(free.show(half).startsWith("new"), free.show(half));
        int third = l.divide(one, l.whole(3));
        int thirdAgain = l.divide(one, l.whole(3));
        int thirdOnceMore = l.divide(one, l.whole(3));
        same(third, thirdAgain);
        same(thirdAgain, thirdOnceMore);
        differ(third, half);
    }

    @Test
    void oneOverZeroCompletes() {
        int omega = l.divide(one, zero);
        assertTrue(free.show(omega).startsWith("new"), free.show(omega));
        differ(omega, zero);
        // The line says omega * 0 is 1. Nothing says 0 * omega is, since order is not assumed.
        same(times(omega, zero), one);
        differ(times(zero, omega), one);
        // Asked twice, it is found the second time: the same value.
        same(l.divide(one, zero), omega);
        differ(l.divide(two, zero), omega);
        same(times(l.divide(two, zero), zero), two);
    }

    @Test
    void theOldClashNeedsGroupingAndASwallowingZero() {
        // 1 = omega * 0 = omega * (2 * 0) = (omega * 2) * 0 = ... = 2 needed regrouping. Without it nothing meets.
        int omega = l.divide(one, zero);
        same(times(omega, times(two, zero)), one);
        same(times(two, times(omega, zero)), two);
        int regrouped = times(times(omega, two), zero);
        differ(regrouped, one);
        differ(regrouped, two);
        differ(one, two);
    }

    @Test
    void zeroOverZeroCouldBeAnything() {
        int either = l.divide(zero, zero);
        assertNotNull(free.same(either, l.whole(5)).unsettled());
        assertNotNull(free.same(l.add(either, one), l.whole(6)).unsettled());
        same(either, either);
    }

    @Test
    void fractionsAreNotTakenToLowestTerms() {
        // Telling 1/2 from 2/4 would need a law. Each is new, with its own line.
        int half = l.divide(one, two);
        int quarters = l.divide(two, l.whole(4));
        differ(half, quarters);
        same(times(half, two), one);
        same(times(quarters, l.whole(4)), two);
    }

    @Test
    void takingAwayFindsWhatWasAdded() {
        // a + b less b is a, because a is there and is the one value that does it. b + a less b is not found: order matters.
        int a = l.divide(one, zero);
        int b = l.divide(one, two);
        same(l.subtract(l.add(a, b), b), a);
        differ(l.subtract(l.add(b, a), b), a);
    }

    @Test
    void lessItselfIsNotZero() {
        // x - x asks for the c with c + x = x. 0 would do only if 0 + x = x, which is a law.
        int x = l.divide(one, zero);
        int less = l.subtract(x, x);
        differ(less, zero);
        same(l.add(less, x), x);
    }

    @Test
    void loopsThatHaveNoValueInARing() {
        int x = l.unknown();
        l.define(x, l.add(x, one));
        same(x, l.add(x, one));
        same(x, l.add(l.add(x, one), one));
        differ(x, l.add(x, two));

        // x = y + 1 and y = x + 1 make 2 = 0 in a ring. Here they fit.
        int p = l.unknown();
        int q = l.unknown();
        l.define(p, l.add(q, one));
        l.define(q, l.add(p, one));
        differ(p, q);
        differ(one, zero);
    }

    @Test
    void turnedOverTwiceIsNew() {
        // x = 1/(1/(2 * x)): in a ring only 0 would do, and it divides by zero. Here x is a new value, not 0, and not 2 * x either.
        int x = l.unknown();
        l.define(x, l.divide(one, l.divide(one, times(two, x))));
        assertTrue(free.show(x).startsWith("new"), free.show(x));
        differ(x, zero);
        differ(x, times(two, x));
    }

    @Test
    void whatAlsoHoldsInARing() {
        // x = -1/x: x * x is -1 with no law, as it is with new pairs.
        int x = l.unknown();
        l.define(x, l.divide(l.whole(-1), x));
        same(times(x, x), l.whole(-1));
        // A pair closes as it was opened, in that order.
        Ledger.Pair pair = l.open(zero, one);
        same(l.add(pair.first(), pair.second()), zero);
        same(times(pair.first(), pair.second()), one);
        differ(times(pair.second(), pair.first()), one);
    }

    @Test
    void aNewDefinitionCanMakeMoreTheSame() {
        int x = l.unknown();
        assertNotNull(free.same(x, two).unsettled());
        l.define(x, l.add(one, one));
        same(x, two);
    }

    /** Random books of every kind of line, loops among them: none makes two different whole numbers one. */
    @Test
    void noBookCollapses() {
        Random random = new Random(3);
        for (int round = 0; round < 300; round++) {
            Ledger book = new Ledger();
            for (int k = 0; k < 4; k++) {
                book.whole(random.nextInt(7) - 3);
            }
            int unknowns = 1 + random.nextInt(3);
            int[] u = new int[unknowns];
            for (int k = 0; k < unknowns; k++) {
                u[k] = book.unknown();
            }
            for (int k = 0; k < 14; k++) {
                int a = random.nextInt(book.size());
                int b = random.nextInt(book.size());
                switch (random.nextInt(6)) {
                    case 0 -> book.add(a, b);
                    case 1 -> book.multiply(a, b);
                    case 2 -> book.subtract(a, b);
                    case 3 -> book.divide(a, b);
                    case 4 -> book.open(a, b);
                    default -> book.act(random.nextBoolean() ? Op.ADD : Op.MUL, a, b);
                }
            }
            for (int k : u) {
                book.define(k, random.nextInt(book.size()));
            }
            NoLaws reading = new NoLaws(book);
            for (int x = 0; x < book.size(); x++) {
                String shown = reading.show(x);
                assertTrue(!shown.startsWith("not settled: the lines make"), "round " + round + ": " + shown);
            }
            assertNull(reading.same(0, 0).unsettled(), "round " + round);
        }
    }
}

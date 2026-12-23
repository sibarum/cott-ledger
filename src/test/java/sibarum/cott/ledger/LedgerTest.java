package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import org.junit.jupiter.api.Test;

class LedgerTest {

    private final Ledger l = new Ledger();
    private final Reals reals = new Reals(l);
    private final NewPairs pairs = new NewPairs(l);
    private final int zero = l.whole(0);
    private final int one = l.whole(1);

    /** A side of the pair with sum 0 and product -n. Which side is not settled. */
    private int root(long n) {
        return l.open(zero, l.whole(-n)).first();
    }

    private int positiveRoot(long n) {
        int r = root(n);
        reals.settle(r, Order.GREATER, zero);
        return r;
    }

    private static <T> void settled(T expected, Answer<T> answer) {
        assertEquals(Answer.of(Set.of(expected)), answer);
    }

    // 1. x - x

    @Test
    void cancellingIsKeptAndReadsAsZero() {
        int x = root(2);
        int d = l.subtract(x, x);
        assertEquals(new Entry.Completed(Op.ADD, x, x), l.entry(d));
        settled(Order.SAME, reals.compare(d, zero));
        // A separate root of two is not the same entry, so there the sign matters.
        assertEquals(Set.of(Order.LESS, Order.SAME, Order.GREATER),
                reals.compare(l.subtract(x, root(2)), zero).possible());
    }

    // 2. x = -1/x

    @Test
    void aParadoxInOneReadingIsAValueInAnother() {
        int x = l.unknown();
        l.define(x, l.divide(l.whole(-1), x));
        assertTrue(reals.compare(x, zero).nothingFits());
        settled(true, pairs.same(l.multiply(x, x), l.whole(-1)));
        settled(Rational.of(25), pairs.size(l.add(l.whole(3), l.multiply(l.whole(4), x))));
    }

    @Test
    void otherSelfDefinitions() {
        int golden = l.unknown();
        l.define(golden, l.add(one, l.divide(one, golden)));
        settled(true, pairs.same(l.multiply(golden, golden), l.add(golden, one)));
        assertEquals(Set.of("1.618", "-0.618"), reals.digits(golden, 3).possible());

        int half = l.unknown();
        l.define(half, l.subtract(one, half));
        settled(Order.SAME, reals.compare(half, l.divide(one, l.whole(2))));
    }

    // 3. x = x + 1

    @Test
    void aContradictionStaysWhereItIs() {
        int before = positiveRoot(2);
        settled(Order.LESS, reals.compare(before, l.whole(2)));
        int x = l.unknown();
        l.define(x, l.add(x, one));
        assertTrue(reals.compare(x, zero).nothingFits());
        assertTrue(pairs.same(l.add(x, before), one).nothingFits());
        settled(Order.LESS, reals.compare(before, l.whole(2)));
        settled(Order.LESS, reals.compare(zero, one));
    }

    // 4. sqrt 10 against sqrt 2 + sqrt 3

    @Test
    void orderIsExact() {
        int sum = l.add(positiveRoot(2), positiveRoot(3));
        settled(Order.GREATER, reals.compare(positiveRoot(10), sum));
        int square = l.add(l.whole(5), l.multiply(l.whole(2), positiveRoot(6)));
        settled(Order.SAME, reals.compare(l.multiply(sum, sum), square));
    }

    @Test
    void closeValuesAreStillTold() {
        // 1393/985 is within a millionth of the root of two.
        settled(Order.GREATER, reals.compare(positiveRoot(2), l.divide(l.whole(1393), l.whole(985))));
        settled(Order.LESS, reals.compare(positiveRoot(2), l.divide(l.whole(3363), l.whole(2378))));
    }

    @Test
    void smallIsNotZero() {
        // Squared eight times, sqrt 2 - 1 is below 2^-300. A fixed precision would call it zero.
        int tiny = l.subtract(positiveRoot(2), one);
        for (int i = 0; i < 8; i++) {
            tiny = l.multiply(tiny, tiny);
        }
        settled(Order.GREATER, reals.compare(tiny, zero));
        settled(Facing.NEITHER, reals.facing(tiny, zero));
    }

    // Possibilities belong to the whole graph

    @Test
    void twoWaysToTheRootOfSix() {
        int product = l.multiply(root(2), root(3));
        int six = root(6);
        assertEquals(Set.of(Facing.SAME, Facing.OPPOSITE), reals.facing(product, six).possible());
        reals.settle(product, Order.SAME, six);
        settled(Facing.SAME, reals.facing(product, six));
        // Settling one now settles the other.
        assertEquals(2, reals.compare(six, zero).possible().size());
        reals.settle(product, Order.LESS, zero);
        settled(Order.LESS, reals.compare(six, zero));
        assertThrows(IllegalArgumentException.class, () -> reals.settle(six, Order.GREATER, zero));
    }

    // Division by zero

    @Test
    void theTwoFractionsArithmeticLeavesOut() {
        assertTrue(reals.compare(l.divide(one, zero), one).nothingFits());
        Answer<Order> bottom = reals.compare(l.divide(zero, zero), one);
        assertEquals(Set.of(Order.values()), bottom.possible());
        assertTrue(bottom.unsettled() != null);
    }

    @Test
    void aHiddenZeroIsNotGuessed() {
        int hidden = l.subtract(l.multiply(root(2), root(3)), root(6));
        assertTrue(reals.compare(l.divide(one, hidden), one).unsettled() != null);
    }

    @Test
    void pastTheLimitIsNotGuessed() {
        int sum = zero;
        for (long p : new long[] {2, 3, 5, 7, 11, 13}) {
            sum = l.add(sum, root(p));
        }
        assertTrue(reals.compare(sum, one).unsettled() != null);
    }

    // Forced and chosen

    @Test
    void newOnesOnRequest() {
        int nilpotent = l.open(zero, zero).first();
        settled(true, pairs.same(l.multiply(nilpotent, nilpotent), zero));
        settled(false, pairs.same(nilpotent, zero));
        settled(Order.SAME, reals.compare(nilpotent, zero));

        int idempotent = l.open(one, zero).first();
        settled(true, pairs.same(l.multiply(idempotent, idempotent), idempotent));
        settled(false, pairs.same(idempotent, one));
        assertEquals(Set.of("0", "1"), reals.digits(idempotent, 0).possible());

        int j = root(1);
        settled(true, pairs.same(l.multiply(j, j), one));
        settled(false, pairs.same(j, one));
        assertEquals(Set.of(Facing.SAME, Facing.OPPOSITE), reals.facing(j, one).possible());
    }

    @Test
    void entriesAreOnlyEverWritten() {
        int a = l.add(one, one);
        int b = l.add(one, one);
        assertTrue(a != b);
        assertInstanceOf(Entry.Closed.class, l.entry(a));
        settled(Order.SAME, reals.compare(a, b));
        assertThrows(IllegalArgumentException.class, () -> l.add(0, 999));
    }

    @Test
    void digits() {
        assertEquals(Set.of("1.4142135623", "-1.4142135623"), reals.digits(root(2), 10).possible());
        settled("0.50", reals.digits(l.divide(one, l.whole(2)), 2));
        settled("-0.33", reals.digits(l.divide(l.whole(-1), l.whole(3)), 2));
        int two = l.multiply(positiveRoot(2), positiveRoot(2));
        settled("2.000", reals.digits(two, 3));
    }
}

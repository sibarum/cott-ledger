package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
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

    /** An answer is what fits every line it rests on, and nothing real fits this one. */
    @Test
    void cancellingDoesNotMakeItReal() {
        int x = l.unknown();
        l.define(x, l.divide(l.whole(-1), x));
        assertTrue(reals.compare(l.multiply(x, x), l.whole(-1)).nothingFits());
        assertTrue(reals.compare(l.subtract(x, x), zero).nothingFits());
        assertTrue(reals.compare(l.multiply(zero, x), zero).nothingFits());
        assertTrue(reals.compare(one, l.power(x, zero)).nothingFits());
        assertTrue(reals.facing(l.multiply(x, x), one).nothingFits());
        assertTrue(reals.digits(l.multiply(x, x), 2).nothingFits());
        assertTrue(new Counts(l).compare(Op.ADD, l.multiply(x, x), l.whole(-1)).nothingFits());
        int any = l.divide(l.subtract(x, x), zero);
        assertTrue(reals.compare(any, any).nothingFits());
        assertThrows(IllegalArgumentException.class, () -> reals.settle(l.multiply(x, x), Order.SAME, l.whole(-1)));
        // With new pairs nothing has to be real.
        settled(true, pairs.same(l.multiply(x, x), l.whole(-1)));
        settled(Order.SAME, reals.compare(l.whole(-1), l.whole(-1)));
    }

    /** What cancelled still has its say in which side is which. */
    @Test
    void whatCancelsStillCounts() {
        int g = root(2);
        int a = l.open(zero, l.subtract(zero, g)).first();
        assertEquals(Set.of(Order.LESS, Order.GREATER), reals.compare(g, zero).possible());
        // A root of g is asked for, so g is not below zero.
        settled(Order.GREATER, reals.compare(l.add(g, l.subtract(a, a)), zero));
        // A root of g and a root of -g cannot both be there, though either can.
        int b = l.open(zero, g).first();
        settled(Order.SAME, reals.compare(l.subtract(a, a), zero));
        settled(Order.SAME, reals.compare(l.subtract(b, b), zero));
        assertTrue(reals.compare(l.subtract(a, a), l.subtract(b, b)).nothingFits());
        // Nor can one that was measured away.
        reals.settle(g, Order.LESS, zero);
        assertTrue(reals.compare(l.subtract(a, a), zero).nothingFits());
        settled(Order.SAME, reals.compare(l.subtract(b, b), zero));
    }

    /** What was measured rests on all it mentions, for good. */
    @Test
    void whatCancelsInAMeasurement() {
        int g = root(2);
        int a = l.open(zero, l.subtract(zero, g)).first();
        int h = root(3);
        reals.settle(l.add(h, l.subtract(a, a)), Order.GREATER, zero);
        settled(Order.GREATER, reals.compare(h, zero));
        settled(Order.GREATER, reals.compare(g, zero));

        // What could be anything says nothing about a pair, and is not in the way later.
        int any = l.divide(l.subtract(g, g), zero);
        reals.settle(any, Order.SAME, any);
        settled(Order.GREATER, reals.compare(g, zero));

        // Here only one answer was left, but k was still open by itself.
        int k = root(5);
        int b = l.open(zero, l.subtract(zero, k)).first();
        reals.settle(l.add(k, l.subtract(b, b)), Order.GREATER, zero);
        settled(Order.GREATER, reals.compare(k, zero));
    }

    /** Pairs that have nothing to do with each other do not count toward the limit together. */
    @Test
    void manyMayCancel() {
        int sum = root(2);
        for (long p : new long[] {3, 5, 7, 11, 13, 17, 19}) {
            int r = root(p);
            sum = l.add(sum, l.subtract(r, r));
        }
        assertEquals(Set.of(Order.LESS, Order.GREATER), reals.compare(sum, zero).possible());
        assertTrue(reals.compare(l.add(sum, l.multiply(root(-1), zero)), zero).nothingFits());
    }

    @Test
    void otherSelfDefinitions() {
        int golden = l.unknown();
        l.define(golden, l.add(one, l.divide(one, golden)));
        settled(true, pairs.same(l.multiply(golden, golden), l.add(golden, one)));
        assertEquals(Set.of("1.618", "-0.618"), reals.digits(golden, 3).possible());

        int byPower = l.unknown();
        l.define(byPower, l.subtract(l.power(byPower, l.whole(2)), l.whole(2)));
        assertEquals(Set.of("2", "-1"), reals.digits(byPower, 0).possible());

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
    void aDivisionTurnedOverIsStillADivision() {
        int x = l.unknown();
        l.define(x, l.divide(one, l.divide(one, l.multiply(l.whole(2), x))));
        assertTrue(reals.compare(x, zero).nothingFits());

        int y = l.unknown();
        l.define(y, l.add(l.whole(5), l.divide(one, l.divide(one, l.subtract(y, y)))));
        assertTrue(reals.compare(y, l.whole(5)).nothingFits());

        // Everything but 1 fits.
        int z = l.unknown();
        l.define(z, l.add(one, l.divide(one, l.divide(one, l.subtract(z, one)))));
        assertInstanceOf(Meaning.Unsettled.class, new Algebra(l).meaning(z));

        // Where the inner side is not zero, the value stands.
        int w = l.unknown();
        l.define(w, l.divide(one, l.divide(one, l.subtract(l.multiply(l.whole(2), w), l.whole(3)))));
        settled(Order.SAME, reals.compare(w, l.whole(3)));
    }

    /** What is found for a random self-definition is put back into it, and has to come out again. */
    @Test
    void whatFitsCanBePutBack() {
        int values = 0;
        int nothings = 0;
        int anythings = 0;
        for (int seed = 0; seed < 20_000; seed++) {
            Ledger g = new Ledger();
            Reals r = new Reals(g);
            int x = g.unknown();
            g.define(x, random(g, x, new Random(seed), 4));
            switch (new Algebra(g).meaning(x)) {
                case Meaning.Exact e when e.form().isRational() -> {
                    values++;
                    Rational v = e.form().constant();
                    int put = g.divide(g.whole(v.num()), g.whole(v.den()));
                    assertEquals(Answer.of(Set.of(Order.SAME)), r.compare(random(g, put, new Random(seed), 4), put),
                            "seed " + seed);
                }
                case Meaning.Nothing _ -> {
                    nothings++;
                    for (int n = -4; n <= 4; n++) {
                        int put = g.divide(g.whole(n), g.whole(2));
                        assertTrue(!r.compare(random(g, put, new Random(seed), 4), put).equals(Answer.of(Set.of(Order.SAME))),
                                "seed " + seed + " at " + n + "/2");
                    }
                }
                case Meaning.Anything _ -> {
                    anythings++;
                    for (int n = -4; n <= 4; n++) {
                        int put = g.divide(g.whole(n), g.whole(2));
                        assertEquals(Answer.of(Set.of(Order.SAME)), r.compare(random(g, put, new Random(seed), 4), put),
                                "seed " + seed + " at " + n + "/2");
                    }
                }
                default -> { }
            }
        }
        assertTrue(values > 100 && nothings > 100 && anythings > 10, values + " " + nothings + " " + anythings);
    }

    /** The same random expression every time, about {@code x}. */
    private static int random(Ledger g, int x, Random random, int depth) {
        if (depth == 0 || random.nextInt(5) == 0) {
            return random.nextInt(2) == 0 ? x : g.whole(random.nextInt(5) - 2);
        }
        int op = random.nextInt(5);
        int left = random(g, x, random, depth - 1);
        int right = random(g, x, random, depth - 1);
        return switch (op) {
            case 0 -> g.add(left, right);
            case 1 -> g.subtract(left, right);
            case 2 -> g.multiply(left, right);
            default -> g.divide(left, right);
        };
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

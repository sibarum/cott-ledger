package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/** Entries that mention themselves, of any degree, kept as values. {@code Kept.lean} says what has to come out. */
class KeptLoopsTest {

    private final Ledger l = new Ledger();
    private final Reals reals = new Reals(l);
    private final NewPairs pairs = new NewPairs(l);
    private final int zero = l.whole(0);
    private final int one = l.whole(1);

    private static <T> void settled(T expected, Answer<T> answer) {
        assertEquals(Answer.of(Set.of(expected)), answer);
    }

    private int power(int x, int n) {
        return l.power(x, l.whole(n));
    }

    /** {@code x = x^5 - 1}. */
    private int fifth() {
        int x = l.unknown();
        l.define(x, l.subtract(power(x, 5), one));
        return x;
    }

    @Test
    void oneWithNoRootsToWrite() {
        int x = fifth();
        settled(true, pairs.same(power(x, 5), l.add(x, one)));
        settled(false, pairs.same(power(x, 4), l.add(x, one)));
        settled(true, pairs.same(power(x, 12), l.multiply(l.multiply(x, x), power(l.add(x, one), 2))));
        // x * (x^4 - 1) is 1.
        settled(true, pairs.same(l.divide(one, x), l.subtract(power(x, 4), one)));
        settled(Rational.ONE, pairs.size(x));
        // It has one real value, so nothing has to be settled.
        settled("1.16730397826", reals.digits(x, 11));
        settled(Order.GREATER, reals.compare(x, l.divide(l.whole(7), l.whole(6))));
        settled(Order.SAME, reals.compare(l.subtract(power(x, 5), x), one));
    }

    @Test
    void whichOfThree() {
        // x^3 = 3 * x - 1, and if x fits so does x^2 - 2.
        int x = l.unknown();
        l.define(x, l.divide(l.add(power(x, 3), one), l.whole(3)));
        int other = l.subtract(l.multiply(x, x), l.whole(2));
        settled(true, pairs.same(l.add(power(other, 3), one), l.multiply(l.whole(3), other)));
        assertEquals(Set.of("1.5320", "0.3472", "-1.8793"), reals.digits(x, 4).possible());
        assertEquals(Set.of("1.5320", "0.3472", "-1.8793"), reals.digits(other, 4).possible());

        reals.settle(x, Order.GREATER, zero);
        assertEquals(Set.of("1.5320", "0.3472"), reals.digits(x, 4).possible());
        reals.settle(other, Order.LESS, zero);
        settled("0.3472", reals.digits(x, 4));
        settled("-1.8793", reals.digits(other, 4));
    }

    @Test
    void rootsOfAnyDegree() {
        int cube = l.unknown();
        l.define(cube, l.divide(l.whole(2), l.multiply(cube, cube)));
        settled(true, pairs.same(power(cube, 3), l.whole(2)));
        settled("1.2599", reals.digits(cube, 4));
        int third = l.power(l.whole(2), l.divide(one, l.whole(3)));
        settled(Order.SAME, new Counts(l).compare(Op.MUL, cube, third));

        int square = l.open(zero, l.whole(-2)).first();
        reals.settle(square, Order.GREATER, zero);
        int sixth = l.power(l.whole(32), l.divide(one, l.whole(6)));
        settled(Order.SAME, new Counts(l).compare(Op.MUL, l.multiply(square, cube), sixth));
        settled(Order.GREATER, reals.compare(square, cube));
        // Of even degree there are two, or none.
        int fourth = l.unknown();
        l.define(fourth, l.divide(l.whole(2), power(fourth, 3)));
        assertEquals(Set.of("1.189", "-1.189"), reals.digits(fourth, 3).possible());
        int none = l.unknown();
        l.define(none, l.divide(l.whole(-2), power(none, 3)));
        assertTrue(reals.compare(none, zero).nothingFits());
        assertTrue(reals.compare(power(none, 4), l.whole(-2)).nothingFits());
        settled(true, pairs.same(power(none, 4), l.whole(-2)));
    }

    /** {@code y^3 = y + √2}, which the root of two itself fits. The two are found to be one number and not only close. */
    @Test
    void aLoopThatRestsOnAPair() {
        int r = l.open(zero, l.whole(-2)).first();
        int y = l.unknown();
        l.define(y, l.subtract(power(y, 3), r));
        assertEquals(Set.of("1.41421", "-1.41421"), reals.digits(y, 5).possible());
        settled(Order.SAME, reals.compare(y, r));
        settled(false, pairs.same(y, r));
        reals.settle(y, Order.GREATER, zero);
        settled(Order.GREATER, reals.compare(r, zero));
    }

    @Test
    void aLoopOnALoop() {
        int x = fifth();
        int y = l.unknown();
        l.define(y, l.subtract(power(y, 3), x));
        settled(true, pairs.same(l.subtract(power(y, 3), y), x));
        // 1.362^3 - 1.362 is below 1.1673..., and 1.363^3 - 1.363 is above.
        settled("1.362", reals.digits(y, 3));
        settled(Order.SAME, reals.compare(power(l.subtract(power(y, 3), y), 5), l.add(x, one)));
        int side = l.unknown();
        l.define(side, l.divide(x, side));
        settled(Order.SAME, reals.compare(power(side, 10), l.add(x, one)));
        assertEquals(Set.of(Order.LESS, Order.GREATER), reals.compare(side, zero).possible());
        settled(Order.LESS, reals.compare(side, y));
    }

    /** Nothing fits, anything does, or it can be kept. There is no fourth case. */
    @Test
    void theThreeCases() {
        int cube = l.unknown();
        l.define(cube, l.subtract(l.add(power(cube, 3), cube), power(cube, 3)));
        assertInstance(Meaning.Anything.class, cube);
        int never = l.unknown();
        l.define(never, l.add(l.subtract(l.add(power(never, 3), never), power(never, 3)), one));
        assertInstance(Meaning.Nothing.class, never);
        // Its cube is nothing, and it is not, unless it has to be real.
        int small = l.unknown();
        l.define(small, l.add(small, power(small, 3)));
        settled(true, pairs.same(power(small, 3), zero));
        settled(false, pairs.same(power(small, 2), zero));
        settled(Order.SAME, reals.compare(small, zero));
    }

    private void assertInstance(Class<?> type, int id) {
        assertTrue(type.isInstance(new Algebra(l).meaning(id)), () -> pairs.show(id));
    }

    /** If the loop comes apart, so does the value: it is not 0, and cannot be divided by. */
    @Test
    void oneThatComesApart() {
        int x = l.unknown();
        l.define(x, power(x, 3));
        settled(false, pairs.same(x, zero));
        settled(false, pairs.same(l.multiply(x, x), one));
        settled(true, pairs.same(l.multiply(x, l.subtract(l.multiply(x, x), one)), zero));
        assertTrue(pairs.same(l.divide(one, x), one).unsettled() != null);
        assertEquals(Set.of("0", "1", "-1"), reals.digits(x, 0).possible());
        settled(true, pairs.same(l.divide(one, l.subtract(x, l.whole(2))),
                l.divide(l.add(l.add(l.multiply(x, x), l.multiply(l.whole(2), x)), l.whole(3)), l.whole(-6))));
    }

    @Test
    void theSlopeOfALoop() {
        // y^5 = y + x, so the slope of y is 1 / (5 * y^4 - 1).
        int x = l.unknown();
        int y = l.unknown();
        l.define(y, l.subtract(power(y, 5), x));
        Slopes slopes = new Slopes(l);
        int there = slopes.put(y, x, one);
        List<Integer> found = slopes.slopes(y, x, one, 1).possible().iterator().next();
        int expected = l.divide(one, l.subtract(l.multiply(l.whole(5), power(there, 4)), one));
        settled(true, pairs.same(found.get(1), expected));
        settled(Order.SAME, reals.compare(found.get(1), expected));
    }

    @Test
    void theLimit() {
        int[] loops = new int[2];
        for (int i = 0; i < 2; i++) {
            loops[i] = l.unknown();
            l.define(loops[i], l.subtract(power(loops[i], 7), l.whole(i + 1)));
        }
        settled(Order.GREATER, reals.compare(loops[0], one));
        assertTrue(reals.compare(loops[0], loops[1]).unsettled() != null);
        int x = l.unknown();
        l.define(x, l.subtract(power(x, 33), one));
        assertTrue(reals.compare(x, one).unsettled() != null);
    }

    /** Loops made from zeros that are known, some repeated and some of them not real. */
    @Test
    void findsWhatWasPutIn() {
        Random random = new Random(5);
        for (int round = 0; round < 150; round++) {
            Ledger g = new Ledger();
            int x = g.unknown();
            int product = g.whole(random.nextInt(4) + 1);
            Set<Rational> put = new HashSet<>();
            int degree = 0;
            for (int k = random.nextInt(4); k >= 0; k--) {
                if (random.nextInt(4) == 0) {
                    // x^2 + b * x + c with no real zero.
                    int b = random.nextInt(5) - 2;
                    int c = b * b / 4 + 1 + random.nextInt(3);
                    product = g.multiply(product, g.add(g.multiply(x, g.add(x, g.whole(b))), g.whole(c)));
                    degree += 2;
                } else {
                    Rational r = Rational.of(random.nextInt(9) - 4, 1 << random.nextInt(3));
                    product = g.multiply(product, g.subtract(x, g.divide(g.whole(r.num()), g.whole(r.den()))));
                    put.add(r);
                    degree++;
                }
            }
            if (degree < 3) {
                continue;
            }
            g.define(x, g.add(x, product));
            Reals r = new Reals(g);
            Set<String> expected = new TreeSet<>();
            for (Rational v : put) {
                expected.add(new java.math.BigDecimal(v.num()).divide(new java.math.BigDecimal(v.den())).setScale(2).toPlainString());
            }
            assertEquals(Answer.of(expected), r.digits(x, 2), "round " + round);
            // Told exactly, for each of them.
            for (Rational v : put) {
                assertTrue(r.compare(x, g.divide(g.whole(v.num()), g.whole(v.den()))).possible().contains(Order.SAME));
            }
        }
    }

    /** The real zeros are the ones {@link Around} finds beside the real numbers, by going round them instead. */
    @Test
    void agreesWithGoingRound() {
        Random random = new Random(6);
        for (int round = 0; round < 25; round++) {
            Ledger g = new Ledger();
            int unit = g.open(g.whole(0), g.whole(1)).first();
            int v = g.unknown();
            int x = g.unknown();
            int ofV = g.whole(random.nextInt(3) + 1);
            int ofX = ofV;
            for (int k = 3 + random.nextInt(3); k > 0; k--) {
                int c = g.whole(random.nextInt(11) - 5);
                ofV = g.add(g.multiply(ofV, v), c);
                ofX = g.add(g.multiply(ofX, x), c);
            }
            g.define(x, g.add(x, ofX));
            // Zeros that are not real come in twos, one above and one below, so a box over the line holds just the real one.
            long real = new Around(g, unit).zeros(ofV, v, Rational.of(1, 1 << 20)).possible().iterator().next().stream()
                    .filter(z -> z.low().signum() < 0 && z.high().signum() > 0).count();
            assertEquals(real, new Reals(g).digits(x, 9).possible().size(), "round " + round);
        }
    }
}

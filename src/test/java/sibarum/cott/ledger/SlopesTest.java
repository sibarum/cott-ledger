package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SlopesTest {

    private final Ledger l = new Ledger();
    private final Slopes slopes = new Slopes(l);
    private final NewPairs pairs = new NewPairs(l);
    private final Reals reals = new Reals(l);
    private final int zero = l.whole(0);
    private final int one = l.whole(1);
    /** Nobody says what it is. */
    private final int x = l.unknown();

    private static <T> void settled(T expected, Answer<T> answer) {
        assertEquals(Answer.of(Set.of(expected)), answer);
    }

    private static List<Integer> only(Answer<List<Integer>> answer) {
        assertTrue(answer.isSettled(), () -> "not settled: " + answer);
        return answer.possible().iterator().next();
    }

    private void come(Answer<List<Integer>> answer, Rational... expected) {
        List<Integer> found = only(answer);
        assertEquals(expected.length, found.size());
        for (int k = 0; k < expected.length; k++) {
            settled(true, pairs.same(found.get(k), fraction(l, expected[k])));
        }
    }

    private static int fraction(Ledger l, Rational r) {
        return l.divide(l.whole(r.num()), l.whole(r.den()));
    }

    private static Rational r(long n) {
        return Rational.of(n);
    }

    private static Rational r(long n, long d) {
        return Rational.of(n, d);
    }

    @Test
    void slopesOfAPower() {
        int cube = l.power(x, l.whole(3));
        come(slopes.slopes(cube, x, l.whole(3), 4), r(27), r(27), r(18), r(6), r(0));
        come(slopes.series(cube, x, l.whole(3), 3), r(27), r(27), r(9), r(1));
        come(slopes.slopes(l.power(x, l.whole(-2)), x, l.whole(2), 2), r(1, 4), r(-1, 4), r(3, 8));
        come(slopes.slopes(l.whole(7), x, l.whole(3), 1), r(7), r(0));
        come(slopes.slopes(x, x, l.whole(3), 1), r(3), r(1));
    }

    /** Small values run out of pairs at five, and double with every order. */
    @Test
    void farPastFive() {
        Rational[] expected = new Rational[31];
        Rational c = r(1, 2);
        for (int k = 0; k < expected.length; k++) {
            expected[k] = c;
            c = c.times(r(-(k + 1), 2));
        }
        come(slopes.slopes(l.divide(one, x), x, l.whole(2), 30), expected);
    }

    @Test
    void theSlopeOfARoot() {
        int y = l.unknown();
        l.define(y, l.divide(x, y));
        int root = slopes.put(y, x, l.whole(3));
        List<Integer> found = only(slopes.slopes(y, x, l.whole(3), 2));
        settled(true, pairs.same(found.get(0), root));
        settled(true, pairs.same(found.get(1), l.divide(one, l.multiply(l.whole(2), root))));
        settled(true, pairs.same(found.get(2), l.divide(l.whole(-1), l.multiply(l.whole(12), root))));

        // Which root it is settles which way it goes.
        assertEquals(Set.of("0.288", "-0.288"), reals.digits(found.get(1), 3).possible());
        reals.settle(root, Order.GREATER, zero);
        settled("0.288", reals.digits(found.get(1), 3));
    }

    /** The other side moves the other way, since only the product moves. */
    @Test
    void bothSidesOfAPair() {
        Ledger.Pair pair = l.open(l.whole(5), x);
        int first = only(slopes.slopes(pair.first(), x, l.whole(6), 1)).get(1);
        int second = only(slopes.slopes(pair.second(), x, l.whole(6), 1)).get(1);
        settled(true, pairs.same(l.add(first, second), zero));
        assertEquals(Set.of("1", "-1"), reals.digits(first, 0).possible());
    }

    /** Where {@code x} has a value already, the entry keeps its own side. */
    @Test
    void whereItIs() {
        int three = l.unknown();
        l.define(three, l.whole(3));
        int y = l.open(zero, l.subtract(zero, three)).first();
        reals.settle(y, Order.LESS, zero);
        List<Integer> found = only(slopes.slopes(y, three, 1));
        settled(true, pairs.same(found.get(0), y));
        settled("-0.288", reals.digits(found.get(1), 3));
    }

    @Test
    void whereThereIsNoRealNumber() {
        int i = l.unknown();
        l.define(i, l.divide(l.whole(-1), i));
        List<Integer> found = only(slopes.slopes(l.power(x, l.whole(3)), x, i, 1));
        settled(true, pairs.same(found.get(1), l.whole(-3)));
    }

    /** A small value in one place and a slope in the other. */
    @Test
    void twoThingsMoving() {
        int e = l.unknown();
        l.define(e, l.add(e, l.multiply(e, e)));
        int other = l.add(l.whole(2), e);
        int y = l.multiply(l.power(other, l.whole(2)), l.power(x, l.whole(3)));
        int slope = only(slopes.slopes(y, x, l.whole(3), 1)).get(1);
        settled(true, pairs.same(slope, l.add(l.whole(108), l.multiply(l.whole(108), e))));
    }

    /** The value at 3 is the same entry as the 3 that stays. */
    @Test
    void onlyWhatMentionsItMoves() {
        int three = l.whole(3);
        come(slopes.slopes(l.multiply(x, three), x, three, 1), r(9), r(3));
    }

    @Test
    void whereItCannotBeTold() {
        int root = l.open(zero, l.subtract(zero, x)).first();
        assertTrue(slopes.slopes(root, x, zero, 1).unsettled() != null);
        int y = l.unknown();
        l.define(y, l.divide(x, y));
        assertTrue(slopes.slopes(y, x, zero, 1).unsettled() != null);

        assertTrue(slopes.slopes(l.divide(one, x), x, zero, 1).nothingFits());
        int hole = l.divide(l.subtract(l.multiply(x, x), l.whole(4)), l.subtract(x, l.whole(2)));
        assertTrue(slopes.slopes(hole, x, l.whole(2), 1).unsettled() != null);
        come(slopes.slopes(hole, x, l.whole(3), 1), r(5), r(1));

        assertTrue(slopes.slopes(l.power(l.whole(2), x), x, l.whole(3), 1).unsettled() != null);
        assertTrue(slopes.slopes(x, x, 1).unsettled() != null);
        assertThrows(IllegalArgumentException.class, () -> slopes.slopes(x, x, one, -1));
    }

    @Test
    void aDefinitionMayComeLater() {
        int later = l.unknown();
        int y = l.multiply(l.whole(2), later);
        assertTrue(slopes.slopes(y, x, l.whole(3), 1).unsettled() != null);
        l.define(later, l.multiply(x, x));
        come(slopes.slopes(y, x, l.whole(3), 1), r(18), r(12));
    }

    /**
     * Small values are another way to the same thing: with {@code s = e1 + e2 + e3}, whose fourth power is zero, putting
     * {@code x + s} for {@code x} has to give the series. So does putting the series for an entry into its own definition.
     */
    @Test
    void agreesWithSmallValues() {
        int plain = 0;
        int themselves = 0;
        for (int seed = 0; seed < 3_000; seed++) {
            Ledger g = new Ledger();
            Random random = new Random(seed);
            int v = g.unknown();
            int y = g.unknown();
            int at = g.divide(g.whole(random.nextInt(9) - 4), g.whole(random.nextInt(3) + 1));
            boolean mentions = seed % 2 == 0;
            g.define(y, expression(g, v, mentions ? y : v, new Random(seed), 3));
            Slopes s = new Slopes(g);
            Answer<List<Integer>> answer = s.series(y, v, at, 3);
            if (!answer.isSettled()) {
                continue;
            }
            int small = smallValues(g, 3);
            int series = g.whole(0);
            for (int c : only(answer).reversed()) {
                series = g.add(g.multiply(series, small), c);
            }
            int put = expression(g, g.add(at, small), mentions ? series : g.add(at, small), new Random(seed), 3);
            settled(true, new NewPairs(g).same(put, series));
            if (mentions && new Algebra(g).mentions(g.definition(y).getAsInt(), y, new HashSet<>())) {
                themselves++;
            } else {
                plain++;
            }
        }
        assertTrue(plain > 500 && themselves > 200, plain + " " + themselves);
    }

    private static int smallValues(Ledger g, int count) {
        int sum = g.whole(0);
        for (int i = 0; i < count; i++) {
            int e = g.unknown();
            g.define(e, g.add(e, g.multiply(e, e)));
            sum = g.add(sum, e);
        }
        return sum;
    }

    /** The same random expression every time, about {@code x} and {@code y}. */
    private static int expression(Ledger g, int x, int y, Random random, int depth) {
        if (depth == 0 || random.nextInt(6) == 0) {
            return switch (random.nextInt(3)) {
                case 0 -> x;
                case 1 -> y;
                default -> g.whole(random.nextInt(7) - 3);
            };
        }
        int op = random.nextInt(4);
        int left = expression(g, x, y, random, depth - 1);
        int right = expression(g, x, y, random, depth - 1);
        return switch (op) {
            case 0 -> g.add(left, right);
            case 1 -> g.subtract(left, right);
            case 2 -> g.multiply(left, right);
            default -> g.divide(left, right);
        };
    }

    /** What entries come to does not change by asking for slopes. */
    @Test
    void askingChangesNothing() {
        int y = l.multiply(x, x);
        List<Entry> before = new ArrayList<>();
        for (int i = 0; i < l.size(); i++) {
            before.add(l.entry(i));
        }
        slopes.slopes(y, x, l.whole(3), 2);
        for (int i = 0; i < before.size(); i++) {
            assertEquals(before.get(i), l.entry(i));
        }
        assertTrue(l.definition(x).isEmpty());
    }
}

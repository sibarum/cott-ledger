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
        assertTrue(slopes.slopes(l.power(l.whole(2), x), x, l.whole(3), 1).unsettled() != null);
        assertTrue(slopes.slopes(x, x, 1).unsettled() != null);
        assertThrows(IllegalArgumentException.class, () -> slopes.slopes(x, x, one, -1));
    }

    /** At the place it is 0/0, and as {@code x} moves only one thing fits. */
    @Test
    void zeroOverZero() {
        int two = l.whole(2);
        int hole = l.divide(l.subtract(l.multiply(x, x), l.whole(4)), l.subtract(x, two));
        come(slopes.slopes(hole, x, two, 2), r(4), r(1), r(0));
        come(slopes.slopes(hole, x, two, 0), r(4));
        come(slopes.slopes(hole, x, l.whole(3), 1), r(5), r(1));
        // The entry itself, put there, is still 0/0.
        assertTrue(pairs.same(slopes.put(hole, x, two), l.whole(4)).unsettled() != null);

        // What uses it goes on from there, and so does one inside another.
        come(slopes.slopes(l.divide(one, l.multiply(hole, hole)), x, two, 1), r(1, 16), r(-1, 32));
        int inside = l.divide(l.subtract(hole, l.whole(4)), l.subtract(x, two));
        come(slopes.slopes(inside, x, two, 1), r(1), r(0));
        come(slopes.slopes(l.power(hole, l.whole(-1)), x, two, 1), r(1, 4), r(-1, 16));

        // More zeros than parts asked for.
        come(slopes.slopes(l.divide(l.power(x, l.whole(40)), l.power(x, l.whole(39))), x, zero, 1), r(0), r(1));
        come(slopes.slopes(l.divide(zero, x), x, zero, 1), r(0), r(0));
    }

    /** {@code (y - 2)/(x - 4)} with {@code y * y = x}: a quarter by one side, and a pole by the other. */
    @Test
    void zeroOverZeroWithARoot() {
        int y = l.open(zero, l.subtract(zero, x)).first();
        int three = l.whole(3);
        // (y^3 - 3 * y)/(x - 3), where y^3 = x * y, is y itself.
        int hole = l.divide(l.subtract(l.multiply(x, y), l.multiply(three, y)), l.subtract(x, three));
        int root = slopes.put(y, x, three);
        List<Integer> found = only(slopes.slopes(hole, x, three, 1));
        settled(true, pairs.same(found.get(0), root));
        settled(true, pairs.same(found.get(1), l.divide(one, l.multiply(l.whole(2), root))));

        int either = l.divide(l.subtract(y, l.whole(2)), l.subtract(x, l.whole(4)));
        assertTrue(slopes.slopes(either, x, l.whole(4), 1).unsettled() != null);
    }

    @Test
    void zeroOverZeroThatDoesNotSettle() {
        // Fewer zeros above than below: nothing times the side gives the total.
        assertTrue(slopes.slopes(l.divide(x, l.multiply(x, x)), x, zero, 1).nothingFits());
        assertTrue(slopes.slopes(l.divide(x, zero), x, zero, 1).nothingFits());
        assertTrue(slopes.slopes(l.divide(x, l.subtract(x, x)), x, zero, 1).nothingFits());
        // 1/x asks for 1/0 there, whatever it is multiplied by.
        assertTrue(slopes.slopes(l.multiply(l.divide(one, x), x), x, zero, 1).nothingFits());
        // Zero over zero wherever x goes.
        int never = l.divide(l.subtract(x, x), l.subtract(x, x));
        assertTrue(slopes.slopes(never, x, zero, 1).unsettled() != null);
        assertTrue(slopes.slopes(l.divide(never, never), x, zero, 1).unsettled() != null);
        // Powers whose base is 0/0 there are held to the same bounds as any other.
        int hole = l.divide(l.multiply(x, x), x);
        assertTrue(slopes.slopes(l.power(hole, l.divide(one, l.whole(2))), x, zero, 1).unsettled() != null);
        assertTrue(slopes.slopes(l.power(hole, l.whole(300)), x, zero, 1).unsettled() != null);
        assertTrue(slopes.slopes(l.multiply(hole, l.unknown()), x, zero, 1).unsettled() != null);
        // Its side has no value of its own to rest on.
        assertTrue(slopes.slopes(l.open(zero, hole).first(), x, zero, 1).unsettled() != null);
    }

    /** {@code (p * q)/q} is {@code p}, also at the zeros of {@code q}. */
    @Test
    void agreesWithWhatWasMultipliedIn() {
        Random random = new Random(1);
        for (int i = 0; i < 300; i++) {
            int at = random.nextInt(5) - 2;
            int p = polynomial(random);
            int q = polynomial(random);
            for (int zeros = random.nextInt(4); zeros >= 0; zeros--) {
                q = l.multiply(q, l.subtract(x, l.whole(at)));
            }
            Answer<List<Integer>> plain = slopes.slopes(p, x, l.whole(at), 3);
            Answer<List<Integer>> hole = slopes.slopes(l.divide(l.multiply(p, q), q), x, l.whole(at), 3);
            for (int k = 0; k <= 3; k++) {
                settled(true, pairs.same(only(plain).get(k), only(hole).get(k)));
            }
        }
    }

    /** Never zero everywhere. */
    private int polynomial(Random random) {
        int out = l.whole(random.nextInt(4) + 1);
        for (int i = random.nextInt(4); i > 0; i--) {
            out = l.add(l.multiply(out, x), l.whole(random.nextInt(7) - 3));
        }
        return out;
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
     *
     * <p>Small values cannot be divided by, so where the place itself is {@code 0/0} the series is held against ordinary numbers near it.
     */
    @Test
    void agreesWithSmallValues() {
        int plain = 0;
        int themselves = 0;
        int holes = 0;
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
            if (!(new Algebra(g).meaning(s.put(y, v, at)) instanceof Meaning.Exact)) {
                Rational near = r(1, 1_000_000);
                int step = fraction(g, near);
                int there = expression(g, g.add(at, step), g.add(at, step), new Random(seed), 3);
                Rational sum = Rational.ZERO;
                for (int c : only(answer).reversed()) {
                    sum = sum.times(near).plus(number(g, c));
                }
                Rational off = number(g, there).minus(sum).abs();
                // The first part left out has near^4, which is 10^-24.
                assertTrue(off.compareTo(r(1, 1_000_000_000_000_000_000L)) < 0, "seed " + seed + ": " + off);
                holes++;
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
        assertTrue(plain > 500 && themselves > 200 && holes > 20, plain + " " + themselves + " " + holes);
    }

    private static Rational number(Ledger g, int id) {
        Form f = ((Meaning.Exact) new Algebra(g).meaning(id)).form();
        assertTrue(f.isRational());
        return f.constant();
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

package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AroundTest {

    private final Ledger l = new Ledger();
    private final Ledger.Pair units = l.open(l.whole(0), l.whole(1));
    private final int i = units.first();
    private final int one = l.whole(1);
    private final int x = l.unknown();
    private final Around around = new Around(l, i);

    private static void comes(int zeros, int poles, Answer<Around.Count> answer) {
        assertEquals(Answer.of(Set.of(new Around.Count(zeros, poles))), answer);
    }

    private static int fraction(Ledger l, Rational r) {
        return l.divide(l.whole(r.num()), l.whole(r.den()));
    }

    private int at(Rational q, Rational p) {
        return l.add(fraction(l, q), l.multiply(fraction(l, p), i));
    }

    private List<Integer> box(Rational left, Rational low, Rational right, Rational high) {
        return List.of(at(left, low), at(right, low), at(right, high), at(left, high));
    }

    private List<Integer> box(long half) {
        Rational h = Rational.of(half);
        return box(h.negate(), h.negate(), h, h);
    }

    private int minus(int a, int b) {
        return l.subtract(a, b);
    }

    private int power(int n) {
        return l.power(x, l.whole(n));
    }

    /** Four corners used to be too few for this one: {@link Loops} takes the short way between them, which is wrong. */
    @Test
    void fourCornersAreEnough() {
        int eighth = l.divide(one, l.whole(8));
        int y = l.divide(l.multiply(minus(power(3), eighth), minus(x, l.whole(3))), minus(x, eighth));
        comes(3, 1, around.count(y, x, box(1)));
        comes(4, 1, around.count(y, x, box(4)));
        comes(0, 0, around.count(y, x, box(Rational.of(1), Rational.of(1), Rational.of(2), Rational.of(2))));
    }

    @Test
    void asManyZerosAsTheDegree() {
        // None of these can be written with roots alone.
        int y = minus(minus(power(5), x), one);
        comes(5, 0, around.count(y, x, box(2)));
        // One of them is a real number, between 1 and 2.
        Rational tiny = Rational.of(1, 1000);
        comes(1, 0, around.count(y, x, box(Rational.of(1), tiny.negate(), Rational.of(2), tiny)));
        comes(30, 0, around.count(minus(power(30), one), x, box(2)));
    }

    @Test
    void whichWayRound() {
        int y = l.divide(minus(power(2), one), power(3));
        List<Integer> box = box(2);
        comes(2, 3, around.count(y, x, box));
        comes(-2, -3, around.count(y, x, box.reversed()));
        comes(-2, -3, new Around(l, units.second()).count(y, x, box));
        List<Integer> twice = new ArrayList<>(box);
        twice.addAll(box);
        comes(4, 6, around.count(y, x, twice));
    }

    @Test
    void onTheLoopIsNotInside() {
        int y = minus(power(2), l.whole(2));
        // The side along the real numbers runs through the root of two, which is no fraction of the way.
        assertTrue(around.count(y, x, box(Rational.ZERO, Rational.ZERO, Rational.of(2), Rational.of(1))).nothingFits());
        assertTrue(around.count(l.divide(one, y), x, box(Rational.ZERO, Rational.ZERO, Rational.of(2), Rational.of(1)))
                .nothingFits());
        // On the same line, but past the end of the side.
        comes(0, 0, around.count(y, x, box(Rational.ZERO, Rational.ZERO, Rational.of(1), Rational.of(1))));
        // A corner, and a loop that never leaves it.
        assertTrue(around.count(minus(x, one), x, List.of(one, at(Rational.ZERO, Rational.ONE), l.whole(0))).nothingFits());
        assertTrue(around.count(minus(x, one), x, List.of(one)).nothingFits());
        comes(0, 0, around.count(x, x, List.of(one)));
        assertTrue(around.count(minus(x, x), x, box(1)).nothingFits());
    }

    @Test
    void closeIsNotOn() {
        // 1393/985 and 3363/2378 are on either side of the root of two, each within a millionth of it.
        int y = minus(power(2), l.whole(2));
        Rational low = Rational.of(-1);
        Rational high = Rational.of(1);
        comes(1, 0, around.count(y, x, box(Rational.of(1393, 985), low, Rational.of(2), high)));
        comes(0, 0, around.count(y, x, box(Rational.of(3363, 2378), low, Rational.of(2), high)));
    }

    @Test
    void whatCancelsIsNeither() {
        int y = l.divide(minus(power(2), one), minus(x, one));
        comes(1, 0, around.count(y, x, box(2)));
        // Nor does it matter if it is on the loop.
        comes(0, 0, around.count(y, x, box(Rational.ZERO, Rational.ZERO, Rational.of(1), Rational.of(1))));
    }

    /** Any pair that comes round will do. This one takes six steps to come back. */
    @Test
    void anotherPair() {
        int o = l.open(one, one).first();
        Around other = new Around(l, o);
        List<Integer> corners = new ArrayList<>();
        for (int[] c : new int[][] {{-2, -2}, {2, -2}, {2, 2}, {-2, 2}}) {
            corners.add(l.add(l.whole(c[0]), l.multiply(l.whole(c[1]), o)));
        }
        // The pair's own side is one of the three cube roots of -1, so dividing by it leaves two.
        int cube = l.add(power(3), one);
        comes(3, 0, other.count(cube, x, corners));
        comes(2, 0, other.count(l.divide(cube, minus(x, o)), x, corners));
    }

    @Test
    void whatIsNotCounted() {
        int j = l.open(l.whole(0), l.whole(-1)).first();
        assertTrue(new Around(l, j).count(x, x, List.of(one, j)).unsettled() != null);
        int other = l.open(l.whole(0), l.whole(-2)).first();
        assertTrue(around.count(minus(x, other), x, box(2)).unsettled() != null);
        assertTrue(around.count(l.power(l.whole(2), x), x, box(2)).unsettled() != null);
        assertThrows(IllegalArgumentException.class, () -> around.count(x, x, List.of()));
    }

    // Finding

    private static List<Around.Zero> only(Answer<List<Around.Zero>> answer) {
        assertTrue(answer.isSettled(), () -> "not settled: " + answer);
        return answer.possible().iterator().next();
    }

    private static boolean holds(Around.Zero z, Rational q, Rational p) {
        return z.left().compareTo(q) < 0 && q.compareTo(z.right()) < 0 && z.low().compareTo(p) < 0 && p.compareTo(z.high()) < 0;
    }

    private static boolean apart(Around.Zero a, Around.Zero b) {
        return a.right().compareTo(b.left()) <= 0 || b.right().compareTo(a.left()) <= 0
                || a.high().compareTo(b.low()) <= 0 || b.high().compareTo(a.low()) <= 0;
    }

    @Test
    void everyZeroIsFound() {
        Rational within = Rational.of(1, 1_000_000);
        int y = minus(minus(power(5), x), one);
        List<Around.Zero> found = only(around.zeros(y, x, within));
        assertEquals(5, found.size());
        for (Around.Zero z : found) {
            assertEquals(1, z.times());
            assertTrue(z.right().minus(z.left()).compareTo(within) <= 0 && z.high().minus(z.low()).compareTo(within) <= 0);
            comes(1, 0, around.count(y, x, box(z.left(), z.low(), z.right(), z.high())));
            assertTrue(found.stream().allMatch(o -> o == z || apart(o, z)));
        }
        // The real one is 1.1673039...
        Around.Zero real = found.getLast();
        assertTrue(holds(real, Rational.of(11673039783L, 10_000_000_000L), Rational.ZERO), real::toString);
    }

    @Test
    void repeatedIsToldFromClose() {
        // The root of two three times, and 1 beside 1001/1000.
        int beside = fraction(l, Rational.of(1001, 1000));
        int y = l.multiply(l.power(minus(power(2), l.whole(2)), l.whole(3)), l.multiply(minus(x, one), minus(x, beside)));
        List<Around.Zero> found = only(around.zeros(y, x, Rational.ONE));
        assertEquals(List.of(3, 1, 1, 3), found.stream().map(Around.Zero::times).toList());
        assertTrue(holds(found.get(1), Rational.ONE, Rational.ZERO));
        assertTrue(holds(found.get(2), Rational.of(1001, 1000), Rational.ZERO));
    }

    @Test
    void zerosInABox() {
        int y = l.divide(l.multiply(power(2), l.add(power(2), one)), minus(x, l.whole(3)));
        Rational within = Rational.of(1, 100);
        // Every first cut runs through 0.
        assertEquals(List.of(1, 2, 1), only(around.zeros(y, x, within)).stream()
                .sorted(Comparator.comparing(Around.Zero::low)).map(Around.Zero::times).toList());
        int from = at(Rational.of(-1), Rational.of(1, 2));
        int to = at(Rational.of(1), Rational.of(2));
        List<Around.Zero> found = only(around.zeros(y, x, from, to, within));
        assertEquals(1, found.size());
        assertTrue(holds(found.getFirst(), Rational.ZERO, Rational.ONE));
        // Either two opposite corners will do.
        assertEquals(found, only(around.zeros(y, x, to, from, within)));
        // Poles are the zeros of what it divides.
        List<Around.Zero> poles = only(around.zeros(l.divide(one, y), x, within));
        assertEquals(1, poles.size());
        assertTrue(holds(poles.getFirst(), Rational.of(3), Rational.ZERO));

        assertEquals(List.of(), only(around.zeros(l.divide(one, x), x, within)));
        assertTrue(around.zeros(y, x, l.whole(0), to, within).nothingFits());
        assertTrue(around.zeros(minus(x, x), x, within).unsettled() != null);
        assertThrows(IllegalArgumentException.class, () -> around.zeros(y, x, Rational.ZERO));
    }

    @Test
    void zerosByAnotherPair() {
        int o = l.open(one, one).first();
        List<Around.Zero> found = only(new Around(l, o).zeros(l.add(power(3), one), x, Rational.of(1, 10)));
        assertEquals(3, found.size());
        // -1, the side itself and its partner, which is 1 less the side.
        assertTrue(holds(found.get(0), Rational.of(-1), Rational.ZERO));
        assertTrue(found.stream().anyMatch(z -> holds(z, Rational.ZERO, Rational.ONE)));
        assertTrue(found.stream().anyMatch(z -> holds(z, Rational.ONE, Rational.of(-1))));
    }

    @Test
    void findsWhatWasPutIn() {
        Random random = new Random(2);
        for (int round = 0; round < 60; round++) {
            Ledger g = new Ledger();
            int unit = g.open(g.whole(0), g.whole(1)).first();
            int v = g.unknown();
            int y = g.whole(1);
            Map<List<Rational>, Integer> put = new HashMap<>();
            for (int k = random.nextInt(6); k >= 0; k--) {
                List<Rational> at = List.of(Rational.of(random.nextInt(13) - 6, random.nextInt(4) + 1),
                        Rational.of(random.nextInt(13) - 6, random.nextInt(4) + 1));
                int factor = g.subtract(v, g.add(fraction(g, at.get(0)), g.multiply(fraction(g, at.get(1)), unit)));
                y = put.isEmpty() ? factor : g.multiply(y, factor);
                put.merge(at, 1, Integer::sum);
            }
            List<Around.Zero> found = only(new Around(g, unit).zeros(y, v, Rational.of(1, 50)));
            assertEquals(put.size(), found.size(), "round " + round);
            put.forEach((at, times) -> assertEquals(1,
                    found.stream().filter(z -> holds(z, at.get(0), at.get(1)) && z.times() == times).count()));
        }
    }

    /** Random zeros and poles, and random loops that may cross themselves, counted by where the loop crosses a line instead. */
    @Test
    void agreesWithCountingCrossings() {
        Random random = new Random(1);
        int counted = 0;
        int touched = 0;
        for (int round = 0; round < 1_500; round++) {
            Ledger g = new Ledger();
            int unit = g.open(g.whole(0), g.whole(1)).first();
            int v = g.unknown();
            int[][] corners = new int[3 + random.nextInt(4)][];
            List<Integer> loop = new ArrayList<>();
            for (int k = 0; k < corners.length; k++) {
                corners[k] = new int[] {random.nextInt(9) - 4, random.nextInt(9) - 4};
                loop.add(point(g, unit, corners[k]));
            }
            int y = g.whole(random.nextInt(5) + 1);
            int[] expected = new int[2];
            boolean touches = false;
            List<List<int[]>> where = List.of(new ArrayList<>(), new ArrayList<>());
            for (int k = random.nextInt(6); k >= 0; k--) {
                boolean zero = random.nextInt(3) > 0;
                int[] at = {random.nextInt(9) - 4, random.nextInt(9) - 4};
                // What is on both sides would cancel, and that is tested elsewhere.
                if (where.get(zero ? 1 : 0).stream().anyMatch(o -> o[0] == at[0] && o[1] == at[1])) {
                    continue;
                }
                where.get(zero ? 0 : 1).add(at);
                int factor = g.subtract(v, point(g, unit, at));
                y = zero ? g.multiply(y, factor) : g.divide(y, factor);
                touches |= on(corners, at);
                expected[zero ? 0 : 1] += winding(corners, at);
            }
            Answer<Around.Count> answer = new Around(g, unit).count(y, v, loop);
            if (touches) {
                touched++;
                assertTrue(answer.nothingFits(), "round " + round);
            } else {
                counted++;
                comes(expected[0], expected[1], answer);
            }
        }
        assertTrue(counted > 300 && touched > 300, counted + " " + touched);
    }

    private static int point(Ledger g, int unit, int[] at) {
        return g.add(g.whole(at[0]), g.multiply(g.whole(at[1]), unit));
    }

    private static int left(int[] a, int[] b, int[] p) {
        return Integer.signum((b[0] - a[0]) * (p[1] - a[1]) - (p[0] - a[0]) * (b[1] - a[1]));
    }

    private static boolean on(int[][] loop, int[] p) {
        for (int k = 0; k < loop.length; k++) {
            int[] a = loop[k];
            int[] b = loop[(k + 1) % loop.length];
            if (left(a, b, p) == 0 && Math.min(a[0], b[0]) <= p[0] && p[0] <= Math.max(a[0], b[0])
                    && Math.min(a[1], b[1]) <= p[1] && p[1] <= Math.max(a[1], b[1])) {
                return true;
            }
        }
        return false;
    }

    private static int winding(int[][] loop, int[] p) {
        int out = 0;
        for (int k = 0; k < loop.length; k++) {
            int[] a = loop[k];
            int[] b = loop[(k + 1) % loop.length];
            if (a[1] <= p[1] && b[1] > p[1] && left(a, b, p) > 0) {
                out++;
            } else if (a[1] > p[1] && b[1] <= p[1] && left(a, b, p) < 0) {
                out--;
            }
        }
        return out;
    }
}

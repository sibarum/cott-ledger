package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class DebtsTest {

    private static List<Rational> whole(int... n) {
        return IntStream.of(n).mapToObj(Rational::of).toList();
    }

    /** {@code n / d} for each {@code n}. */
    private static List<Rational> parts(int d, int... n) {
        return IntStream.of(n).mapToObj(k -> Rational.of(k).over(Rational.of(d))).toList();
    }

    private static Rational dot(List<Rational> x, List<Rational> y) {
        Rational sum = Rational.ZERO;
        for (int i = 0; i < x.size(); i++) {
            sum = sum.plus(x.get(i).times(y.get(i)));
        }
        return sum;
    }

    private static boolean nothing(List<Rational> x) {
        return x.stream().allMatch(Rational::isZero);
    }

    /** Corners 0, 1, 2, with links round: 0 to 1, 1 to 2, 2 to 0. */
    private static Debts triangle() {
        Debts d = new Debts(3);
        d.link(0, 1);
        d.link(1, 2);
        d.link(2, 0);
        return d;
    }

    /** {@code 2 + 2 = 5 = 3 + 3}: the first is owed 1, the second has 1 to spare. */
    @Test
    void aSpareMeetsADebt() {
        Debts d = new Debts(2);
        d.link(0, 1);
        List<Rational> spare = whole(-1, 1);
        Debts.Settled s = d.settle(spare);
        assertEquals(whole(-1), s.flow());
        assertTrue(nothing(s.left()));
        assertTrue(nothing(d.after(spare, s.flow())));
        assertTrue(nothing(d.split(s.flow()).circling()));
        // The flow is the memory: from it and what is left, the debts come back.
        assertEquals(spare, d.after(s.left(), Debts.back(s.flow())));
    }

    /** {@code x + 1 = x}, as one node, and as a loop of three where only one link asks for 1. */
    @Test
    void aDriftOnlyCircles() {
        Debts one = new Debts(1);
        one.link(0, 0);
        assertEquals(whole(1), one.split(whole(1)).circling());

        Debts.Split s = triangle().split(whole(1, 0, 0));
        assertEquals(parts(3, 1, 1, 1), s.circling());
        assertEquals(parts(3, 2, -1, -1), s.downhill());
    }

    /** {@code x + 1 - 1 = x}. */
    @Test
    void aLoopThatComesHomeOnlySettles() {
        assertTrue(nothing(triangle().split(whole(1, -1, 0)).circling()));
    }

    @Test
    void aDebtSplitsWhereItCan() {
        assertEquals(parts(3, 2, -1, -1), triangle().settle(whole(1, -1, 0)).flow());
    }

    /** Sending a whole 1 straight across is the split flow with a third going round, and the sizes add as in Pythagoras. */
    @Test
    void goingInOnePieceCircles() {
        List<Rational> straight = whole(1, 0, 0);
        Debts d = triangle();
        assertTrue(nothing(d.after(whole(1, -1, 0), straight)));
        Debts.Split s = d.split(straight);
        assertEquals(d.settle(whole(1, -1, 0)).flow(), s.downhill());
        assertEquals(parts(3, 2).getFirst(), dot(s.downhill(), s.downhill()));
        assertEquals(parts(3, 1).getFirst(), dot(s.circling(), s.circling()));
    }

    /** A lone debt has nowhere to go. */
    @Test
    void whatDoesNotTotalNothingStays() {
        assertEquals(parts(3, 1, 1, 1), triangle().settle(whole(1, 0, 0)).left());
        Debts apart = new Debts(2);
        assertEquals(whole(1, -1), apart.settle(whole(1, -1)).left());
    }

    @Test
    void everyFlowSplitsInOneWay() {
        Random random = new Random(1);
        for (int trial = 0; trial < 500; trial++) {
            int nodes = 1 + random.nextInt(7);
            int links = random.nextInt(11);
            Debts d = new Debts(nodes);
            int[][] ends = new int[links][];
            for (int i = 0; i < links; i++) {
                ends[i] = new int[] {random.nextInt(nodes), random.nextInt(nodes)};
                d.link(ends[i][0], ends[i][1]);
            }
            List<Rational> flow = amounts(random, links);
            List<Rational> spare = amounts(random, nodes);
            Debts.Split s = d.split(flow);

            for (int i = 0; i < links; i++) {
                assertEquals(flow.get(i), s.downhill().get(i).plus(s.circling().get(i)));
                assertEquals(s.heights().get(ends[i][0]).minus(s.heights().get(ends[i][1])), s.downhill().get(i));
            }
            assertEquals(spare, d.after(spare, s.circling()));
            assertTrue(dot(s.downhill(), s.circling()).isZero());
            // Splitting again finds nothing new.
            assertTrue(nothing(d.split(s.downhill()).circling()));
            assertTrue(nothing(d.split(s.circling()).downhill()));
            // Any flow that does the same to the nodes settles in the same way.
            List<Rational> becomes = d.after(spare, flow);
            List<Rational> moved = new ArrayList<>();
            for (int n = 0; n < nodes; n++) {
                moved.add(spare.get(n).minus(becomes.get(n)));
            }
            Debts.Settled same = d.settle(moved);
            assertEquals(s.downhill(), same.flow());
            assertTrue(nothing(same.left()));

            Debts.Settled settled = d.settle(spare);
            assertEquals(settled.left(), d.after(spare, settled.flow()));
            assertTrue(nothing(d.split(settled.flow()).circling()));
        }
    }

    /** Neighbours alone find the same flow: exactly at once on a triangle, and ever closer round a loop of five. */
    @Test
    void neighboursFindTheWay() {
        assertEquals(triangle().settle(whole(1, -1, 0)).flow(), triangle().step(whole(1, -1, 0)));

        Debts d = new Debts(5);
        for (int i = 0; i < 5; i++) {
            d.link(i, (i + 1) % 5);
        }
        List<Rational> spare = whole(1, 0, -1, 0, 0);
        List<Rational> goal = d.settle(spare).flow();
        assertEquals(parts(5, 3, 3, -2, -2, -2), goal);
        List<Rational> total = whole(0, 0, 0, 0, 0);
        Rational off = dot(goal, goal);
        for (int i = 0; i < 40; i++) {
            List<Rational> step = d.step(spare);
            assertTrue(nothing(d.split(step).circling()));
            spare = d.after(spare, step);
            total = plus(total, step);
            List<Rational> miss = plus(goal, Debts.back(total));
            Rational now = dot(miss, miss);
            assertTrue(now.compareTo(off) < 0);
            off = now;
        }
        assertTrue(off.compareTo(Rational.ONE.over(Rational.of(1_000_000))) < 0);
    }

    private static List<Rational> plus(List<Rational> x, List<Rational> y) {
        return IntStream.range(0, x.size()).mapToObj(i -> x.get(i).plus(y.get(i))).toList();
    }

    private static List<Rational> amounts(Random random, int size) {
        return IntStream.range(0, size)
                .mapToObj(i -> Rational.of(random.nextInt(11) - 5).over(Rational.of(1 + random.nextInt(4)))).toList();
    }
}

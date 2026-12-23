package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;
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
            Rational[] by = new Rational[links];
            for (int i = 0; i < links; i++) {
                ends[i] = new int[] {random.nextInt(nodes), random.nextInt(nodes)};
                by[i] = gain(random);
                d.scale(ends[i][0], ends[i][1], by[i]);
            }
            List<Rational> flow = amounts(random, links);
            List<Rational> spare = amounts(random, nodes);
            Debts.Split s = d.split(flow);

            for (int i = 0; i < links; i++) {
                assertEquals(flow.get(i), s.downhill().get(i).plus(s.circling().get(i)));
                Rational there = s.heights().get(ends[i][1]).times(by[i]);
                assertEquals(s.heights().get(ends[i][0]).minus(there), s.downhill().get(i));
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
            // No link can change a total in which each node counts for what is left there. So if anything is left, it is stuck.
            for (int i = 0; i < links; i++) {
                assertEquals(settled.left().get(ends[i][0]), settled.left().get(ends[i][1]).times(by[i]));
            }
        }
    }

    /** One link that flips, from a node to itself. A lone 1 pays itself by halves, and the liar has the same half. */
    @Test
    void aLoneDebtSettlesByHalvesWhereALoopFlips() {
        Debts d = new Debts(1);
        d.flip(0, 0);
        Debts.Settled s = d.settle(whole(1));
        assertEquals(parts(2, 1), s.flow());
        assertTrue(nothing(s.left()));

        Ledger l = new Ledger();
        int x = l.unknown();
        l.define(x, l.subtract(l.whole(1), x));
        assertEquals(Answer.of(Set.of(Order.SAME)), new Reals(l).compare(x, l.divide(l.whole(1), l.whole(2))));
    }

    /** Whole, it only turns over, and the flow of two rounds is nothing. So the parcel keeps the count. */
    @Test
    void aWholeDebtNeedsACounter() {
        Debts d = new Debts(3);
        List<Loops.Move> loop = Loops.forward(d.link(0, 1), d.flip(1, 2), d.link(2, 0));
        Debts.Parcel p = new Debts.Parcel(Rational.ONE, BigInteger.valueOf(0));
        assertEquals(new Debts.Parcel(Rational.of(-1), BigInteger.valueOf(1)), d.carry(loop, p, 1));
        assertEquals(new Debts.Parcel(Rational.ONE, BigInteger.valueOf(2)), d.carry(loop, p, 2));
        assertEquals(new Debts.Parcel(Rational.of(-1), BigInteger.valueOf(7)), d.carry(loop, p, 7));
        assertEquals(p, d.carry(loop, d.carry(loop, p, 7), -7));

        List<Rational> once = whole(1, 1, -1);
        List<Rational> again = whole(-1, -1, 1);
        assertEquals(whole(-1, 0, 0), d.after(whole(1, 0, 0), once));
        assertEquals(whole(1, 0, 0), d.after(whole(-1, 0, 0), again));
        assertTrue(nothing(plus(once, again)));
        assertEquals(whole(1, 0, 0), d.settleWhole(whole(1, 0, 0)).left());
        assertTrue(nothing(d.settleWhole(whole(2, 0, 0)).left()));
    }

    /** Two flips undo each other, and a flip that is on no loop settles nothing by itself. */
    @Test
    void onlyALoopWithAnOddNumberOfFlipsSettlesEverything() {
        Debts two = new Debts(2);
        two.flip(0, 1);
        two.flip(1, 0);
        assertEquals(parts(2, 1, -1), two.settle(whole(1, 0)).left());
        Debts open = new Debts(2);
        open.flip(0, 1);
        assertEquals(parts(2, 1, -1), open.settle(whole(1, 0)).left());
        assertTrue(nothing(open.settle(whole(1, 1)).left()));
    }

    /** On random graphs, checked against a separate search for loops with an odd number of flips. */
    @Test
    void halvesSettleAllAndWholesKeepOddOrEven() {
        Random random = new Random(2);
        int[] seen = new int[2];
        for (int trial = 0; trial < 1000; trial++) {
            int nodes = 1 + random.nextInt(6);
            Debts d = new Debts(nodes);
            // Place n is node n, and n + nodes is its opposite. Reaching the opposite from the node is a loop that flips.
            boolean[][] reach = new boolean[2 * nodes][2 * nodes];
            for (int n = 0; n < 2 * nodes; n++) {
                reach[n][n] = true;
            }
            for (int i = random.nextInt(9); i > 0; i--) {
                int a = random.nextInt(nodes);
                int b = random.nextInt(nodes);
                boolean flips = random.nextInt(3) == 0;
                if (flips) {
                    d.flip(a, b);
                } else {
                    d.link(a, b);
                }
                for (int side = 0; side < 2; side++) {
                    int x = a + side * nodes;
                    int y = b + (flips ? 1 - side : side) * nodes;
                    reach[x][y] = true;
                    reach[y][x] = true;
                }
            }
            for (int k = 0; k < 2 * nodes; k++) {
                for (int i = 0; i < 2 * nodes; i++) {
                    for (int j = 0; j < 2 * nodes; j++) {
                        reach[i][j] |= reach[i][k] && reach[k][j];
                    }
                }
            }
            List<Rational> spare = IntStream.range(0, nodes).mapToObj(i -> Rational.of(random.nextInt(11) - 5)).toList();
            Debts.Settled halves = d.settle(spare);
            Debts.Settled wholes = d.settleWhole(spare);
            assertEquals(wholes.left(), d.after(spare, wholes.flow()));
            assertTrue(wholes.flow().stream().allMatch(f -> f.den().equals(BigInteger.ONE)));
            for (int n = 0; n < nodes; n++) {
                long total = 0;
                boolean first = true;
                for (int m = 0; m < nodes; m++) {
                    if (reach[n][m] || reach[n][m + nodes]) {
                        first &= m >= n;
                        total += (reach[n][m] ? 1 : -1) * spare.get(m).num().longValue();
                    }
                }
                boolean flips = reach[n][n + nodes];
                seen[flips ? 1 : 0]++;
                if (flips) {
                    assertTrue(halves.left().get(n).isZero());
                }
                Rational stays = !first ? Rational.ZERO : Rational.of(flips ? Math.floorMod(total, 2) : total);
                assertEquals(stays, wholes.left().get(n));
            }
        }
        assertTrue(seen[0] > 500 && seen[1] > 500);
    }

    /** What to send round to settle a lone 1 is 1/(1 - g), and it is what the ledger finds for x = 1 + g * x. */
    @Test
    void whatSettlesALoneDebtIsTheValueOfTheLoop() {
        Random random = new Random(3);
        int stuck = 0;
        for (int trial = 0; trial < 800; trial++) {
            int length = 1 + random.nextInt(4);
            Debts d = new Debts(length);
            Ledger l = new Ledger();
            int x = l.unknown();
            int home = x;
            Rational g = Rational.ONE;
            int[] links = new int[length];
            for (int i = 0; i < length; i++) {
                Rational by = gain(random);
                links[i] = d.scale(i, (i + 1) % length, by);
                home = l.multiply(home, l.divide(l.whole(by.num().intValue()), l.whole(by.den().intValue())));
                g = g.times(by);
            }
            l.define(x, l.add(l.whole(1), home));
            List<Rational> spare = new ArrayList<>(Collections.nCopies(length, Rational.ZERO));
            spare.set(0, Rational.ONE);
            Debts.Settled s = d.settle(spare);
            Reals reals = new Reals(l);
            if (g.equals(Rational.ONE)) {
                stuck++;
                assertTrue(!nothing(s.left()));
                assertTrue(reals.compare(x, l.whole(0)).nothingFits());
            } else {
                assertTrue(nothing(s.left()));
                Rational send = Rational.ONE.over(Rational.ONE.minus(g));
                assertEquals(send, s.flow().getFirst());
                int same = l.divide(l.whole(send.num().intValue()), l.whole(send.den().intValue()));
                assertEquals(Answer.of(Set.of(Order.SAME)), reals.compare(x, same));
            }
        }
        assertTrue(stuck > 30 && stuck < 770);
    }

    /** A loop that doubles: borrowing 1 settles it. Chasing 1 forwards never does, and home then tells the rounds. */
    @Test
    void aDoublingLoopSettlesByBorrowing() {
        Debts d = new Debts(1);
        int link = d.scale(0, 0, Rational.of(2));
        assertEquals(whole(-1), d.settle(whole(1)).flow());
        List<Rational> home = whole(1);
        Rational sent = Rational.ZERO;
        for (int i = 1; i <= 20; i++) {
            sent = sent.plus(home.getFirst());
            home = d.after(home, home);
            assertEquals(whole(1 << i), home);
            // What has been sent is always short of the answer by exactly what is still at home.
            assertEquals(Rational.of(-1), sent.minus(home.getFirst()));
        }
        Debts.Parcel p = new Debts.Parcel(Rational.ONE, BigInteger.ZERO);
        assertEquals(new Debts.Parcel(Rational.of(32), BigInteger.valueOf(5)), d.carry(Loops.forward(link), p, 5));
        assertEquals(p, d.carry(Loops.forward(link), d.carry(Loops.forward(link), p, 5), -5));
    }

    /** The neighbours' rule finds the borrowing too, though chasing forwards runs away. */
    @Test
    void neighboursFindTheBorrowing() {
        Debts d = new Debts(1);
        d.scale(0, 0, Rational.of(2));
        List<Rational> spare = whole(1);
        Rational sent = Rational.ZERO;
        for (int i = 0; i < 60; i++) {
            List<Rational> step = d.step(spare);
            sent = sent.plus(step.getFirst());
            spare = d.after(spare, step);
        }
        assertTrue(sent.plus(Rational.ONE).abs().compareTo(Rational.of(1, 10_000)) < 0);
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

    /** Often one that can undo another, so that loops of both kinds turn up. */
    private static Rational gain(Random random) {
        int[][] some = {{1, 1}, {1, 1}, {-1, 1}, {2, 1}, {1, 2}, {-2, 1}, {-1, 2}, {3, 2}, {2, 3}};
        int[] pick = some[random.nextInt(some.length)];
        return Rational.of(pick[0], pick[1]);
    }

    private static List<Rational> amounts(Random random, int size) {
        return IntStream.range(0, size)
                .mapToObj(i -> Rational.of(random.nextInt(11) - 5).over(Rational.of(1 + random.nextInt(4)))).toList();
    }
}

package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class DebtGraphTest {

    private static List<Rational> whole(int... n) {
        return IntStream.of(n).mapToObj(Rational::of).toList();
    }

    private static boolean nothing(List<Rational> x) {
        return x.stream().allMatch(Rational::isZero);
    }

    private static List<Rational> plus(List<Rational> x, List<Rational> y) {
        return IntStream.range(0, x.size()).mapToObj(i -> x.get(i).plus(y.get(i))).toList();
    }

    /** After a round, what is at each closing is what was stuck and the corners, and nothing else. */
    private static List<Rational> after(DebtGraph g, List<Rational> values, DebtGraph.Round round) {
        List<Rational> next = g.move(values, round.moves());
        assertEquals(plus(round.stuck(), round.corners()), g.debts(next));
        return next;
    }

    /** {@code 3 * 4 = 12}. Both sides get 1, and 8 lands, one of it in the corner. */
    @Test
    void debtsMeetAtTimes() {
        DebtGraph g = new DebtGraph();
        g.times(g.place(), g.place(), g.held());
        List<Rational> v = whole(3, 4, 12);
        assertEquals(new DebtGraph.Landing(whole(4), whole(0)), g.land(v, whole(1, 0, 0)));
        assertEquals(new DebtGraph.Landing(whole(3), whole(0)), g.land(v, whole(0, 1, 0)));
        assertEquals(new DebtGraph.Landing(whole(7), whole(1)), g.land(v, whole(1, 1, 0)));
        assertEquals(whole(8), g.debts(whole(4, 5, 12)));
        // One after the other there is no corner. The second finds the road changed: 4 then 4, or 3 then 5.
        assertEquals(whole(4), g.land(whole(4, 4, 12), whole(0, 1, 0)).links());
        assertEquals(whole(5), g.land(whole(3, 5, 12), whole(1, 0, 0)).links());
    }

    @Test
    void debtsPassThroughEachOtherAtPlus() {
        DebtGraph g = new DebtGraph();
        g.plus(g.place(), g.place(), g.held());
        assertEquals(new DebtGraph.Landing(whole(2), whole(0)), g.land(whole(3, 4, 7), whole(1, 1, 0)));
    }

    /** {@code x * x = 2} from 1. Every round leaves only its own corner. */
    @Test
    void aRootOfTwoIsADebtThatShrinksAndNeverClears() {
        DebtGraph g = new DebtGraph();
        int x = g.place();
        g.times(x, x, g.held());
        List<Rational> v = whole(1, 2);
        List<Rational> seen = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            Rational before = g.debts(v).getFirst().abs();
            DebtGraph.Round r = g.round(v);
            assertTrue(nothing(r.stuck()));
            v = after(g, v, r);
            assertEquals(r.moves().getFirst().times(r.moves().getFirst()), g.debts(v).getFirst());
            assertTrue(g.debts(v).getFirst().compareTo(before) < 0);
            seen.add(v.getFirst());
        }
        assertEquals(List.of(Rational.of(3, 2), Rational.of(17, 12), Rational.of(577, 408)), seen.subList(0, 3));
        assertFalse(nothing(g.debts(v)));
    }

    /** {@code x * (x * x) = 2}, two closings. */
    @Test
    void aCubeRootShrinksToo() {
        DebtGraph g = new DebtGraph();
        int x = g.place();
        int square = g.place();
        g.times(x, x, square);
        g.times(x, square, g.held());
        List<Rational> v = whole(1, 1, 2);
        for (int i = 0; i < 6; i++) {
            v = after(g, v, g.round(v));
        }
        Rational cube = v.get(0).times(v.get(0)).times(v.get(0));
        assertTrue(cube.minus(Rational.of(2)).abs().compareTo(Rational.of(1, 1_000_000_000)) < 0);
    }

    /** {@code x * x = -1}. No fraction gets nearer than 1. From 1 it stops at 0, where every link multiplies by nothing. */
    @Test
    void theFoundationNeverSettlesInFractions() {
        DebtGraph g = new DebtGraph();
        int x = g.place();
        g.times(x, x, g.held());
        List<Rational> v = whole(1, -1);
        v = after(g, v, g.round(v));
        assertEquals(whole(0, -1), v);
        assertEquals(whole(1), g.round(v).stuck());
        assertTrue(nothing(g.round(v).moves()));

        v = whole(2, -1);
        for (int i = 0; i < 9; i++) {
            v = after(g, v, g.round(v));
            assertTrue(g.debts(v).getFirst().compareTo(Rational.ONE) >= 0);
        }
    }

    /** {@code x = 1 + g * x}, from any guess: one round settles it at 1/(1 - g), or shows that it is stuck. */
    @Test
    void aLoopUsedOnceTakesOneRound() {
        Random random = new Random(1);
        for (int trial = 0; trial < 200; trial++) {
            DebtGraph g = new DebtGraph();
            int x = g.place();
            int gx = g.place();
            int by = g.held();
            int one = g.held();
            g.times(by, x, gx);
            g.plus(one, gx, x);
            Rational gain = Rational.of(random.nextInt(9) - 4, 1 + random.nextInt(3));
            List<Rational> v = List.of(Rational.of(random.nextInt(9) - 4), Rational.of(random.nextInt(9) - 4), gain, Rational.ONE);
            DebtGraph.Round r = g.round(v);
            assertTrue(nothing(r.corners()));
            v = after(g, v, r);
            if (gain.equals(Rational.ONE)) {
                assertFalse(nothing(r.stuck()));
                assertEquals(r.stuck(), g.round(v).stuck());
                assertTrue(nothing(g.round(v).moves()));
            } else {
                assertTrue(nothing(r.stuck()));
                assertEquals(Rational.ONE.over(Rational.ONE.minus(gain)), v.getFirst());
            }
        }
    }

    /**
     * {@code 2 + 2 = 5 = 3 + 3}. Moving the 5 moves both debts the same way, so with the sides held the gap of 2 stays. Let the
     * sides change, and in fractions they meet half way.
     */
    @Test
    void theDipoleIsHeldByItsSides() {
        for (int middle = 3; middle <= 7; middle++) {
            DebtGraph g = new DebtGraph();
            int five = g.place();
            g.plus(g.held(), g.held(), five);
            g.plus(g.held(), g.held(), five);
            DebtGraph.Round r = g.round(whole(middle, 2, 2, 3, 3));
            assertEquals(whole(5 - middle), r.moves().subList(0, 1));
            assertEquals(whole(-1, 1), r.stuck());
        }
        DebtGraph g = new DebtGraph();
        int five = g.place();
        g.plus(g.place(), g.place(), five);
        g.plus(g.place(), g.place(), five);
        List<Rational> v = whole(5, 2, 2, 3, 3);
        v = after(g, v, g.round(v));
        Rational half = Rational.of(5, 2);
        assertEquals(List.of(Rational.of(5), half, half, half, half), v);
        assertTrue(nothing(g.debts(whole(5, 2, 3, 2, 3))));
    }

    /** Random graphs. What is stuck cannot be moved by any place that is free, and sums alone take one round. */
    @Test
    void whatIsStuckIsStuck() {
        Random random = new Random(4);
        int settled = 0;
        int stuck = 0;
        for (int trial = 0; trial < 400; trial++) {
            DebtGraph g = new DebtGraph();
            int places = 3 + random.nextInt(4);
            boolean[] free = new boolean[places];
            for (int p = 0; p < places; p++) {
                free[p] = random.nextInt(3) > 0;
                int same = free[p] ? g.place() : g.held();
                assertEquals(p, same);
            }
            boolean sums = random.nextBoolean();
            for (int i = 1 + random.nextInt(4); i > 0; i--) {
                int a = random.nextInt(places);
                int b = random.nextInt(places);
                int to = random.nextInt(places);
                if (sums || random.nextBoolean()) {
                    g.plus(a, b, to);
                } else {
                    g.times(a, b, to);
                }
            }
            List<Rational> v = IntStream.range(0, places).mapToObj(i -> Rational.of(random.nextInt(9) - 4)).toList();
            DebtGraph.Round r = g.round(v);
            List<Rational> next = after(g, v, r);
            List<List<Rational>> links = g.links(v);
            for (int p = 0; p < places; p++) {
                if (free[p]) {
                    Rational moved = Rational.ZERO;
                    for (int c = 0; c < links.size(); c++) {
                        moved = moved.plus(links.get(c).get(p).times(r.stuck().get(c)));
                    }
                    assertTrue(moved.isZero());
                } else {
                    assertTrue(r.moves().get(p).isZero());
                }
            }
            if (sums) {
                assertEquals(r.stuck(), g.debts(next));
                assertTrue(nothing(g.round(next).moves()));
            }
            // A round is a record: taken back, it leaves the values as they were.
            assertEquals(v, g.move(next, Debts.back(r.moves())));
            if (nothing(r.stuck())) {
                settled++;
            } else {
                stuck++;
            }
        }
        assertTrue(settled > 50 && stuck > 50);
    }
}

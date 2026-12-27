package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CoupledLoopsTest {

    private final Ledger l = new Ledger();
    private final int a = l.open(l.whole(0), l.whole(1)).first();
    private final int b = l.open(l.whole(0), l.whole(1)).first();
    private final CoupledLoops loops = new CoupledLoops(l, l.couple(a, b, l.whole(0)));

    private static <T> void settled(T expected, Answer<T> answer) {
        assertEquals(Answer.of(Set.of(expected)), answer);
    }

    private static int[] ring(Ledger l, int... steps) {
        int[] nodes = new int[steps.length];
        for (int i = 0; i < nodes.length; i++) {
            nodes[i] = l.unknown();
        }
        int[] links = new int[steps.length];
        for (int i = 0; i < nodes.length; i++) {
            links[i] = l.link(nodes[i], nodes[(i + 1) % nodes.length], steps[i]);
        }
        return links;
    }

    /** Corners joined by {@code x}, {@code y}, back by {@code x2}, back by {@code y2}. */
    private static List<Loops.Move> square(Ledger l, int x, int y, int x2, int y2) {
        int p = l.unknown();
        int q = l.unknown();
        int r = l.unknown();
        int s = l.unknown();
        return List.of(new Loops.Move(l.link(p, q, x), true), new Loops.Move(l.link(q, r, y), true),
                new Loops.Move(l.link(s, r, x2), false), new Loops.Move(l.link(p, s, y2), false));
    }

    @Test
    void onceRoundIsATwistAndTwiceIsNot() {
        int quarter = l.add(l.whole(1), a);
        settled(true, loops.twisted(Loops.forward(ring(l, quarter, quarter, quarter, quarter))));
        settled(true, loops.fits(1));
        settled(false, loops.fits(2));
        settled(false, loops.twisted(Loops.forward(
                ring(l, quarter, quarter, quarter, quarter, quarter, quarter, quarter, quarter))));
    }

    @Test
    void aSquareOfHalfTurnsTwistsWhicheverWayTheyGo() {
        settled(true, loops.twisted(square(l, a, b, a, b)));
        settled(true, loops.fits(1));
        settled(false, loops.fits(2));
    }

    @Test
    void theTwistIsInTheSharing() {
        // Four half turns that nothing ties together can be chosen to fit.
        int a2 = l.multiply(l.whole(1), a);
        int b2 = l.multiply(l.whole(1), b);
        assertEquals(Answer.of(Set.of(true, false)), loops.twisted(square(l, a, b, a2, b2)));
        assertEquals(Answer.of(Set.of(true, false)), loops.fits(2));
    }

    @Test
    void withOnePairTheSameSquareCancels() {
        int back = l.whole(-1);
        int alsoBack = l.whole(-2);
        settled(0, new Loops(l, a).turns(square(l, back, alsoBack, back, alsoBack)));
        settled(true, new Loops(l, a).fits(0));
    }

    @Test
    void halfTurnsAboutOneAxisCancel() {
        int longer = l.multiply(l.whole(2), a);
        settled(false, loops.twisted(square(l, a, longer, a, longer)));
        settled(true, loops.fits(2));
    }

    @Test
    void orderMatters() {
        int x = l.add(l.whole(1), a);
        int y = l.add(l.whole(1), b);
        assertTrue(loops.twisted(square(l, x, y, x, y)).nothingFits());
        // The same shape by one pair always closes.
        int y2 = l.add(l.whole(2), a);
        settled(false, loops.twisted(square(l, x, y2, x, y2)));
        settled(0, new Loops(l, a).turns(square(l, x, y2, x, y2)));
    }

    @Test
    void divisionUndoesTheSideItNames() {
        int x = l.add(l.whole(1), a);
        int y = l.add(l.whole(1), b);
        int p = l.unknown();
        int q = l.unknown();
        int there = l.link(p, q, l.divide(l.multiply(x, y), y));
        int back = l.link(p, q, x);
        settled(false, loops.twisted(List.of(new Loops.Move(there, true), new Loops.Move(back, false))));
    }

    /**
     * Twice round, then the second time round tilted a little more in each row until it runs backwards. Neighbouring rows
     * are tied together, and every node can be labelled, so nothing is in the way of undoing it.
     *
     * <p>The first row can also be read by one pair. A direction then turns half as far as an orientation, so the eight
     * steps are one full turn, which no tilting removes.
     */
    @Test
    void twiceRoundComesUndone() {
        int five = l.whole(5);
        int[][] axes = {{5, 0}, {4, 3}, {3, 4}, {0, 5}, {-3, 4}, {-4, 3}, {-5, 0}};
        int firstStep = l.add(five, l.multiply(five, a));
        int[] above = null;
        int[] turnedAbove = null;
        for (int[] axis : axes) {
            int second = l.add(five, l.add(l.multiply(l.whole(axis[0]), a), l.multiply(l.whole(axis[1]), b)));
            int[] nodes = new int[8];
            int[] turned = new int[8];
            int so = l.whole(1);
            List<Loops.Move> row = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                nodes[i] = l.unknown();
                turned[i] = so;
                so = l.multiply(so, i < 4 ? firstStep : second);
            }
            for (int i = 0; i < 8; i++) {
                row.add(new Loops.Move(l.link(nodes[i], nodes[(i + 1) % 8], i < 4 ? firstStep : second), true));
                if (above != null) {
                    l.link(above[i], nodes[i], l.multiply(l.divide(l.whole(1), turnedAbove[i]), turned[i]));
                }
            }
            settled(false, loops.twisted(row));
            above = nodes;
            turnedAbove = turned;
        }
        settled(true, loops.fits(2));
        int[] flat = ring(l, firstStep, firstStep, firstStep, firstStep, firstStep, firstStep, firstStep, firstStep);
        settled(1, new Loops(l, a).turns(Loops.forward(flat)));
    }

    @Test
    void whichSideIsNamedMakesNoDifference() {
        // Two sixths of a turn, each with sum 1 and product 1, and a sum of 0 or 1 for a * b.
        for (int r = 0; r <= 1; r++) {
            Ledger m = new Ledger();
            Ledger.Pair x = m.open(m.whole(1), m.whole(1));
            Ledger.Pair y = m.open(m.whole(1), m.whole(1));
            CoupledLoops one = new CoupledLoops(m, m.couple(x.first(), y.first(), m.whole(r)));
            CoupledLoops two = new CoupledLoops(m, m.couple(x.second(), y.first(), m.whole(1 - r)));
            Random random = new Random(3);
            int closed = 0;
            for (int i = 0; i < 200; i++) {
                int[] steps = new int[2 + random.nextInt(5)];
                for (int j = 0; j < steps.length; j++) {
                    steps[j] = List.of(x.first(), x.second(), y.first(), y.second()).get(random.nextInt(4));
                }
                int[] links = ring(m, steps);
                assertEquals(one.twisted(Loops.forward(links)), two.twisted(Loops.forward(links)));
                closed += one.twisted(Loops.forward(links)).isSettled() ? 1 : 0;
            }
            assertTrue(closed > 20, closed + " closed");
        }
    }

    @Test
    void aFermionNeverComesRound() {
        Ledger m = new Ledger();
        int x = m.open(m.whole(0), m.whole(0)).first();
        int y = m.open(m.whole(0), m.whole(0)).first();
        CoupledLoops fermion = new CoupledLoops(m, m.couple(x, y, m.whole(1)));
        int step = m.add(m.whole(1), x);
        assertNotNull(fermion.twisted(Loops.forward(ring(m, step, step))).unsettled());
    }

    // ---- the arithmetic ----

    private static Coupled.Value random(Random random) {
        Rational[] r = new Rational[4];
        for (int i = 0; i < 4; i++) {
            r[i] = Rational.of(random.nextInt(7) - 3, 1 + random.nextInt(3));
        }
        return new Coupled.Value(r[0], r[1], r[2], r[3]);
    }

    @Test
    void theRuleHoldsForEveryCoupling() {
        Random random = new Random(11);
        int turning = 0;
        for (int i = 0; i < 2000; i++) {
            Rational[] c = new Rational[5];
            for (int j = 0; j < 5; j++) {
                c[j] = Rational.of(random.nextInt(7) - 3);
            }
            Coupled k = new Coupled(c[0], c[1], c[2], c[3], c[4]);
            Coupled.Value x = Coupled.Value.FIRST;
            Coupled.Value y = Coupled.Value.SECOND;
            // The three closings of Couplings.lean.
            assertEquals(Coupled.Value.of(c[1]), k.times(x, k.mirror(x)));
            assertEquals(Coupled.Value.of(c[3]), k.times(y, k.mirror(y)));
            assertEquals(Coupled.Value.of(c[4]), k.times(x, y).plus(k.times(k.mirror(y), k.mirror(x))));
            Coupled.Value u = random(random);
            Coupled.Value v = random(random);
            Coupled.Value w = random(random);
            assertEquals(k.times(k.times(u, v), w), k.times(u, k.times(v, w)));
            assertEquals(k.mirror(k.times(u, v)), k.times(k.mirror(v), k.mirror(u)));
            assertEquals(k.size(k.times(u, v)), k.size(u).times(k.size(v)));
            assertTrue(k.times(u, k.mirror(u)).isFraction());
            if (k.everyDirectionTurns()) {
                turning++;
                assertTrue(u.isZero() || k.size(u).signum() > 0);
            }
        }
        assertTrue(turning > 50, turning + " turning");
    }

    // ---- links against another method ----

    /** The usual quaternions, written separately here. */
    private static long[] hamilton(long[] m, long[] n) {
        return new long[] {m[0] * n[0] - m[1] * n[1] - m[2] * n[2] - m[3] * n[3],
            m[0] * n[1] + m[1] * n[0] + m[2] * n[3] - m[3] * n[2],
            m[0] * n[2] - m[1] * n[3] + m[2] * n[0] + m[3] * n[1],
            m[0] * n[3] + m[1] * n[2] - m[2] * n[1] + m[3] * n[0]};
    }

    private static long dot(long[] m, long[] n) {
        return m[0] * n[0] + m[1] * n[1] + m[2] * n[2] + m[3] * n[3];
    }

    /**
     * Random orientations, linked by the steps between them. A label is one of the two steps for an orientation, and every
     * combination is tried, asking that neighbours lean the same way.
     */
    @Test
    void agreesWithTryingEverything() {
        Random random = new Random(5);
        int twisted = 0;
        int flat = 0;
        for (int round = 0; round < 600; round++) {
            int n = 3 + random.nextInt(4);
            long[][] at = new long[n][4];
            for (long[] q : at) {
                do {
                    for (int i = 0; i < 4; i++) {
                        q[i] = random.nextInt(7) - 3;
                    }
                } while (dot(q, q) == 0);
            }
            List<int[]> edges = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                edges.add(new int[] {i, (i + 1) % n});
            }
            if (random.nextBoolean()) {
                edges.add(new int[] {0, n / 2});
            }
            if (edges.stream().anyMatch(e -> dot(at[e[0]], at[e[1]]) == 0)) {
                continue;
            }
            Ledger m = new Ledger();
            int x = m.open(m.whole(0), m.whole(1)).first();
            int y = m.open(m.whole(0), m.whole(1)).first();
            CoupledLoops reading = new CoupledLoops(m, m.couple(x, y, m.whole(0)));
            int[] nodes = new int[n];
            for (int i = 0; i < n; i++) {
                nodes[i] = m.unknown();
            }
            List<Loops.Move> ring = new ArrayList<>();
            boolean odd = false;
            for (int i = 0; i < edges.size(); i++) {
                int[] e = edges.get(i);
                long[] f = at[e[0]];
                long[] s = hamilton(new long[] {f[0], -f[1], -f[2], -f[3]}, at[e[1]]);
                int step = m.add(m.add(m.whole(s[0]), m.multiply(m.whole(s[1]), x)),
                        m.add(m.multiply(m.whole(s[2]), y), m.multiply(m.whole(s[3]), m.multiply(x, y))));
                int link = m.link(nodes[e[0]], nodes[e[1]], step);
                if (i < n) {
                    ring.add(new Loops.Move(link, true));
                    odd ^= dot(f, at[e[1]]) < 0;
                }
            }
            settled(odd, reading.twisted(ring));
            // Where one starts changes what is left over, but not whether it is a twist.
            Collections.rotate(ring, 1 + random.nextInt(n - 1));
            settled(odd, reading.twisted(ring));
            settled(true, reading.fits(1));
            boolean fits = false;
            for (int bits = 0; bits < 1 << n; bits++) {
                int signs = bits;
                fits |= edges.stream().allMatch(e ->
                        dot(at[e[0]], at[e[1]]) > 0 == ((signs >> e[0] & 1) == (signs >> e[1] & 1)));
            }
            settled(fits, reading.fits(2));
            if (odd) {
                twisted++;
            } else {
                flat++;
            }
        }
        assertTrue(twisted > 100 && flat > 100, twisted + " twisted, " + flat + " flat");
    }
}

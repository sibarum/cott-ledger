package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class LoopsTest {

    private final Ledger l = new Ledger();
    private final Ledger.Pair quarter = l.open(l.whole(0), l.whole(1));
    private final Loops loops = new Loops(l, quarter.first());

    private static <T> void settled(T expected, Answer<T> answer) {
        assertEquals(Answer.of(Set.of(expected)), answer);
    }

    /** {@code q + p * unit}, written out. */
    private static int pair(Ledger l, int unit, long q, long p) {
        return l.add(l.whole(q), l.multiply(l.whole(p), unit));
    }

    private int pair(long q, long p) {
        return pair(l, quarter.first(), q, p);
    }

    /** A ring of nodes with nothing known about any of them, joined by these steps. */
    private int[] ring(int... steps) {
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

    private static List<Loops.Move> backward(int... links) {
        List<Loops.Move> out = new ArrayList<>();
        for (int i = links.length - 1; i >= 0; i--) {
            out.add(new Loops.Move(links[i], false));
        }
        return out;
    }

    @Test
    void roundZeroIsATwist() {
        int u = quarter.first();
        int[] links = ring(u, u, u, u);
        settled(1, loops.turns(Loops.forward(links)));
        settled(-1, loops.turns(backward(links)));
        settled(true, loops.fits(1));
        settled(false, loops.fits(2));
        settled(false, loops.fits(0));
    }

    @Test
    void noSingleLinkIsToBlame() {
        for (int left = 0; left < 4; left++) {
            Ledger other = new Ledger();
            int u = other.open(other.whole(0), other.whole(1)).first();
            int[] nodes = {other.unknown(), other.unknown(), other.unknown(), other.unknown()};
            for (int i = 0; i < 4; i++) {
                if (i != left) {
                    other.link(nodes[i], nodes[(i + 1) % 4], u);
                }
            }
            settled(true, new Loops(other, u).fits(2));
            settled(true, new Loops(other, u).fits(0));
        }
    }

    @Test
    void besideZeroIsNot() {
        // The loop 1, 3 + 4u, 9, 3 - 4u of Spiral.lean.
        int[] links = ring(pair(3, 4), pair(3, -4), pair(3, -4), pair(3, 4));
        settled(0, loops.turns(Loops.forward(links)));
        settled(true, loops.fits(2));
        settled(true, loops.fits(0));
    }

    @Test
    void aContradictionIsNotATwist() {
        int u = quarter.first();
        int[] links = ring(u, u, u);
        assertTrue(loops.turns(Loops.forward(links)).nothingFits());
        assertTrue(loops.fits(1).nothingFits());
        assertTrue(loops.fits(0).nothingFits());
    }

    @Test
    void theOppositeDirectionIsNotTheSame() {
        // Same slope, facing the other way.
        int u = quarter.first();
        int[] links = ring(u, u);
        assertTrue(loops.turns(Loops.forward(links)).nothingFits());
        assertTrue(loops.fits(1).nothingFits());
    }

    @Test
    void twiceRoundUndoesTheSquareRootOnly() {
        int u = quarter.first();
        int[] links = ring(u, u, u, u, u, u, u, u);
        settled(2, loops.turns(Loops.forward(links)));
        settled(true, loops.fits(2));
        settled(false, loops.fits(3));
        settled(false, loops.fits(0));
    }

    @Test
    void whichWayIsAheadIsRelative() {
        int u = quarter.first();
        int[] links = ring(u, u, u, u);
        Loops other = new Loops(l, quarter.second());
        settled(-1, other.turns(Loops.forward(links)));
        settled(false, other.fits(2));
    }

    @Test
    void halfATurnHasNoShortWay() {
        int[] links = ring(l.whole(-1), l.whole(-1));
        assertEquals(Answer.of(Set.of(-1, 0, 1)), loops.turns(Loops.forward(links)));
        assertEquals(Answer.of(Set.of(true, false)), loops.fits(2));
        // The same step twice goes the same way twice, so then it cannot cancel.
        int back = l.whole(-1);
        assertEquals(Answer.of(Set.of(-1, 1)), loops.turns(Loops.forward(ring(back, back))));
        // There and back by one link is still nothing, whichever way it went.
        settled(0, loops.turns(List.of(new Loops.Move(links[0], true), new Loops.Move(links[0], false))));
    }

    @Test
    void anyPairThatComesRoundWillDo() {
        // Sum 1 and product 1: a sixth of a turn. Nothing in the reading knows this.
        int sixth = l.open(l.whole(1), l.whole(1)).first();
        int[] links = ring(sixth, sixth, sixth, sixth, sixth, sixth);
        settled(1, new Loops(l, sixth).turns(Loops.forward(links)));
        settled(-1, new Loops(l, sixth).turns(backward(links)));
        // Steps by the quarter turn's pair cannot be read with this one.
        assertNotNull(loops.turns(Loops.forward(links)).unsettled());
    }

    @Test
    void aPairThatNeverComesRoundHasNoTwist() {
        int j = l.open(l.whole(0), l.whole(-1)).first();
        int[] links = ring(pair(l, j, 2, 1), pair(l, j, 3, 1), pair(l, j, 7, -5));
        settled(0, new Loops(l, j).turns(Loops.forward(links)));
        settled(true, new Loops(l, j).fits(0));
    }

    @Test
    void theUnreachableSideIsNotSettled() {
        int j = l.open(l.whole(0), l.whole(-1)).first();
        int[] links = ring(j, j);
        assertNotNull(new Loops(l, j).turns(Loops.forward(links)).unsettled());
    }

    @Test
    void movesHaveToMeet() {
        int u = quarter.first();
        int[] links = ring(u, u, u, u);
        assertThrows(IllegalArgumentException.class, () -> loops.turns(Loops.forward(links[0], links[1])));
    }

    /**
     * Random links between random values, against two other methods. Turns are counted from the values by quadrants. The
     * square roots are tried in every combination, asking that neighbours be near.
     */
    @Test
    void agreesWithTryingEverything() {
        Random random = new Random(7);
        int twisted = 0;
        int flat = 0;
        int asked = 0;
        for (int round = 0; round < 1500; round++) {
            int n = 3 + random.nextInt(4);
            long[][] root = new long[n][];
            long[][] value = new long[n][];
            for (int i = 0; i < n; i++) {
                do {
                    root[i] = new long[] {random.nextInt(9) - 4, random.nextInt(9) - 4};
                } while (root[i][0] == 0 && root[i][1] == 0);
                value[i] = times(root[i], root[i]);
            }
            List<int[]> edges = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                edges.add(new int[] {i, (i + 1) % n});
            }
            if (random.nextBoolean()) {
                edges.add(new int[] {0, n / 2});
            }
            if (edges.stream().anyMatch(e -> dot(root[e[0]], root[e[1]]) == 0)) {
                continue; // half a turn, which has its own test
            }
            Ledger ledger = new Ledger();
            int unit = ledger.open(ledger.whole(0), ledger.whole(1)).first();
            int[] nodes = new int[n];
            for (int i = 0; i < n; i++) {
                nodes[i] = ledger.unknown();
            }
            int[] ring = new int[n];
            for (int i = 0; i < edges.size(); i++) {
                int[] e = edges.get(i);
                int step = ledger.divide(pair(ledger, unit, value[e[1]][0], value[e[1]][1]),
                        pair(ledger, unit, value[e[0]][0], value[e[0]][1]));
                int link = ledger.link(nodes[e[0]], nodes[e[1]], step);
                if (i < n) {
                    ring[i] = link;
                }
            }
            Loops reading = new Loops(ledger, unit);
            int turns = byQuadrants(value);
            settled(turns, reading.turns(Loops.forward(ring)));
            settled(byTrying(root, edges), reading.fits(2));
            settled(true, reading.fits(1));
            if (edges.size() == n) {
                settled(turns == 0, reading.fits(0));
                settled(turns % 3 == 0, reading.fits(3));
            }
            asked++;
            if (turns != 0) {
                twisted++;
            } else {
                flat++;
            }
        }
        assertTrue(asked > 1000 && twisted > 100 && flat > 100, asked + " asked, " + twisted + " twisted, " + flat + " flat");
    }

    private static long[] times(long[] a, long[] b) {
        return new long[] {a[0] * b[0] - a[1] * b[1], a[0] * b[1] + a[1] * b[0]};
    }

    private static long dot(long[] a, long[] b) {
        return a[0] * b[0] + a[1] * b[1];
    }

    private static boolean byTrying(long[][] root, List<int[]> edges) {
        for (int bits = 0; bits < 1 << root.length; bits++) {
            int signs = bits;
            if (edges.stream().allMatch(e -> dot(root[e[0]], root[e[1]]) > 0 == ((signs >> e[0] & 1) == (signs >> e[1] & 1)))) {
                return true;
            }
        }
        return false;
    }

    private static int byQuadrants(long[][] v) {
        int quarters = 0;
        for (int i = 0; i < v.length; i++) {
            long[] a = v[i];
            long[] b = v[(i + 1) % v.length];
            int d = Math.floorMod(quadrant(b) - quadrant(a), 4);
            long cross = a[0] * b[1] - a[1] * b[0];
            quarters += d == 3 ? -1 : d == 2 ? (cross > 0 ? 2 : -2) : d;
        }
        assertEquals(0, quarters % 4);
        return quarters / 4;
    }

    private static int quadrant(long[] a) {
        return a[0] > 0 && a[1] >= 0 ? 0 : a[0] <= 0 && a[1] > 0 ? 1 : a[0] < 0 ? 2 : 3;
    }
}

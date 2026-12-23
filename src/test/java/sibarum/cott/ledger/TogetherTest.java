package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TogetherTest {

    private final Ledger l = new Ledger();
    private final int[] g = new int[6];
    private final List<Ledger.Coupling> couplings = new ArrayList<>();

    TogetherTest() {
        for (int i = 0; i < 6; i++) {
            g[i] = l.open(l.whole(0), l.whole(1)).first();
        }
        for (int i = 0; i < 6; i += 2) {
            couplings.add(l.couple(g[i], g[i + 1], l.whole(0)));
        }
    }

    private static <T> void settled(T expected, Answer<T> answer) {
        assertEquals(Answer.of(Set.of(expected)), answer);
    }

    /** A loop through new nodes. */
    private List<Loops.Move> loop(int... steps) {
        int[] nodes = new int[steps.length];
        for (int i = 0; i < nodes.length; i++) {
            nodes[i] = l.unknown();
        }
        int[] links = new int[steps.length];
        for (int i = 0; i < nodes.length; i++) {
            links[i] = l.link(nodes[i], nodes[(i + 1) % nodes.length], steps[i]);
        }
        return Loops.forward(links);
    }

    private List<List<Loops.Move>> square() {
        int a = g[0];
        int b = g[1];
        int c = g[2];
        int d = g[3];
        int ad = l.multiply(a, d);
        int bc = l.multiply(b, c);
        int[][] s = {{a, c, l.multiply(a, c)}, {d, b, l.multiply(b, d)}, {ad, bc, l.multiply(ad, bc)}};
        List<List<Loops.Move>> lines = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            lines.add(loop(s[i][0], s[i][1], s[i][2]));
        }
        for (int i = 0; i < 3; i++) {
            lines.add(loop(s[0][i], s[1][i], s[2][i]));
        }
        return lines;
    }

    @Test
    void theMagicSquare() {
        Together two = new Together(l, couplings.subList(0, 2));
        List<List<Loops.Move>> lines = square();
        settled(false, two.fits(lines));
        settled(Set.of(0, 1, 2, 3, 4, 5), two.reason(lines));
        for (int left = 0; left < 6; left++) {
            settled(true, two.fits(List.of(lines.get(left))));
            List<List<Loops.Move>> five = new ArrayList<>(lines);
            five.remove(left);
            settled(true, two.fits(five));
            settled(Set.of(), two.reason(five));
        }
    }

    @Test
    void theStarOfThreeSystems() {
        // Mermin's star: five lines of four steps, ten steps in all, each on two lines.
        int a = g[0];
        int b = g[1];
        int c = g[2];
        int d = g[3];
        int e = g[4];
        int f = g[5];
        int ace = l.multiply(l.multiply(a, c), e);
        int adf = l.multiply(l.multiply(a, d), f);
        int bcf = l.multiply(l.multiply(b, c), f);
        int bde = l.multiply(l.multiply(b, d), e);
        List<List<Loops.Move>> star = List.of(loop(ace, a, c, e), loop(adf, a, d, f), loop(bcf, b, c, f),
                loop(bde, b, d, e), loop(ace, adf, bcf, bde));
        settled(Set.of(0, 1, 2, 3, 4), new Together(l, couplings).reason(star));
    }

    @Test
    void stepsThatDoNotCommuteAreNotAsked() {
        Together one = new Together(l, couplings.subList(0, 1));
        assertNotNull(one.fits(List.of(loop(g[0], g[1], l.multiply(g[0], g[1])))).unsettled());
    }

    @Test
    void aStepThatIsAlreadyANumber() {
        Together one = new Together(l, couplings.subList(0, 1));
        settled(true, one.fits(List.of(loop(l.whole(-1), g[0], g[0]))));
        settled(true, one.fits(List.of(loop(l.whole(-1), l.whole(-2)))));
    }

    @Test
    void aLoopThatDoesNotComeBack() {
        assertTrue(new Together(l, couplings.subList(0, 2)).fits(List.of(loop(g[0], g[2]))).nothingFits());
    }

    /**
     * One system alone always has values. Steps that commute there rest on one pair, and one pair can be read as numbers.
     */
    @Test
    void oneSystemAlwaysHasValues() {
        Random random = new Random(2);
        Together one = new Together(l, couplings.subList(0, 1));
        int[] axes = {g[0], g[1], l.multiply(g[0], g[1]), l.add(g[0], g[1])};
        int[][] steps = new int[axes.length][4];
        for (int i = 0; i < axes.length; i++) {
            for (int j = 0; j < 4; j++) {
                steps[i][j] = l.multiply(l.whole(new int[] {1, -1, 2, -3}[j]), axes[i]);
            }
        }
        for (int round = 0; round < 100; round++) {
            List<List<Loops.Move>> loops = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                int[] used = new int[2 * (1 + random.nextInt(3))];
                int axis = random.nextInt(axes.length);
                for (int j = 0; j < used.length; j++) {
                    used[j] = steps[axis][random.nextInt(4)];
                }
                List<Loops.Move> loop = loop(used);
                if (random.nextBoolean()) {
                    // One link the other way round.
                    Ledger.Link first = l.links().get(loop.get(0).link());
                    loop = new ArrayList<>(loop);
                    loop.set(0, new Loops.Move(l.link(first.to(), first.from(), first.step()), false));
                }
                loops.add(loop);
            }
            settled(true, one.fits(loops));
        }
    }

    // ---- against another method ----

    /** A product of a, b, c, d in that order, each at most once, with a sign. All square to 1 or -1. */
    private record Word(int letters, boolean minus) {

        /** Moves each letter of {@code o} into place, changing the sign when it passes its partner or meets itself. */
        Word times(Word o) {
            int at = letters;
            boolean sign = minus ^ o.minus;
            for (int i = 0; i < 4; i++) {
                if ((o.letters >> i & 1) == 1) {
                    boolean passesPartner = i % 2 == 0 && (at >> (i + 1) & 1) == 1;
                    boolean meetsItself = (at >> i & 1) == 1;
                    sign ^= passesPartner ^ meetsItself;
                    at ^= 1 << i;
                }
            }
            return new Word(at, sign);
        }

        /** In quarters of a turn, the values it could have are this and this plus two. */
        int quarter() {
            return times(this).minus ? 1 : 0;
        }
    }

    /** All fifteen steps up to sign, and the fifteen lines of three that commute and multiply to 1 or -1. */
    private static List<int[]> allLines() {
        List<int[]> lines = new ArrayList<>();
        for (int x = 1; x < 16; x++) {
            for (int y = x + 1; y < 16; y++) {
                int z = x ^ y;
                Word u = new Word(x, false);
                Word v = new Word(y, false);
                if (z > y && u.times(v).equals(v.times(u))) {
                    lines.add(new int[] {x, y, z});
                }
            }
        }
        return lines;
    }

    private static boolean byTrying(List<int[]> lines) {
        for (int bits = 0; bits < 1 << 15; bits++) {
            boolean all = true;
            for (int[] line : lines) {
                int quarters = 0;
                Word product = new Word(0, false);
                for (int w : line) {
                    Word word = new Word(w, false);
                    product = product.times(word);
                    quarters += word.quarter() + 2 * (bits >> (w - 1) & 1);
                }
                all &= quarters % 4 == (product.minus() ? 2 : 0);
            }
            if (all) {
                return true;
            }
        }
        return false;
    }

    private List<List<Loops.Move>> written(List<int[]> lines) {
        int[] step = new int[16];
        for (int w = 1; w < 16; w++) {
            int product = -1;
            for (int i = 0; i < 4; i++) {
                if ((w >> i & 1) == 1) {
                    product = product < 0 ? g[i] : l.multiply(product, g[i]);
                }
            }
            step[w] = product;
        }
        return lines.stream().map(x -> loop(step[x[0]], step[x[1]], step[x[2]])).toList();
    }

    @Test
    void agreesWithTryingEveryValue() {
        Together two = new Together(l, couplings.subList(0, 2));
        List<int[]> lines = allLines();
        assertEquals(15, lines.size());
        List<List<Loops.Move>> loops = written(lines);
        Random random = new Random(4);
        int clashes = 0;
        for (int round = 0; round < 60; round++) {
            List<int[]> some = new ArrayList<>();
            List<List<Loops.Move>> someLoops = new ArrayList<>();
            int left = random.nextInt(8);
            Set<Integer> out = new HashSet<>();
            while (out.size() < left) {
                out.add(random.nextInt(15));
            }
            for (int i = 0; i < 15; i++) {
                if (!out.contains(i)) {
                    some.add(lines.get(i));
                    someLoops.add(loops.get(i));
                }
            }
            boolean fits = byTrying(some);
            settled(fits, two.fits(someLoops));
            Set<Integer> reason = two.reason(someLoops).possible().iterator().next();
            assertEquals(fits, reason.isEmpty());
            if (!fits) {
                assertTrue(!byTrying(reason.stream().map(some::get).toList()));
                for (Integer i : reason) {
                    settled(true, two.fits(reason.stream().filter(j -> !j.equals(i)).map(someLoops::get).toList()));
                }
            }
            clashes += fits ? 0 : 1;
        }
        assertTrue(clashes > 10 && clashes < 50, clashes + " clashes");
    }

    /** With two systems, six loops is the least that clash, and just ten sets of six do. */
    @Test
    void theSmallestClashesAreTenSquares() {
        Together two = new Together(l, couplings.subList(0, 2));
        List<List<Loops.Move>> loops = written(allLines());
        int[] clashes = new int[7];
        for (int bits = 1; bits < 1 << 15; bits++) {
            int size = Integer.bitCount(bits);
            if (size == 5 || size == 6) {
                List<List<Loops.Move>> some = new ArrayList<>();
                for (int i = 0; i < 15; i++) {
                    if ((bits >> i & 1) == 1) {
                        some.add(loops.get(i));
                    }
                }
                clashes[size] += two.fits(some).possible().contains(true) ? 0 : 1;
            }
        }
        // Fewer than five are covered, since every smaller set is inside one of five.
        assertEquals(0, clashes[5]);
        assertEquals(10, clashes[6]);
    }
}

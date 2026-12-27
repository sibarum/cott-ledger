package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * Exchange the two sides of an opened pair everywhere. Before anything is measured, no answer may change. A side that was
 * given a meaning of its own would show up here.
 */
class SwapTest {

    /** The same random script, with the sides of pair {@code swapped} exchanged. Pairs may rest on earlier pairs. */
    private static List<Integer> write(Ledger l, long seed, int swapped) {
        Random random = new Random(seed);
        List<Integer> ids = new ArrayList<>();
        for (int n = -2; n <= 2; n++) {
            ids.add(l.whole(n));
        }
        for (int pair = 0; pair < 3; pair++) {
            Ledger.Pair p = l.open(pick(random, ids), pick(random, ids));
            ids.add(pair == swapped ? p.second() : p.first());
            ids.add(pair == swapped ? p.first() : p.second());
            for (int i = 0; i < 2; i++) {
                int a = pick(random, ids);
                int b = pick(random, ids);
                ids.add(switch (random.nextInt(4)) {
                    case 0 -> l.add(a, b);
                    case 1 -> l.subtract(a, b);
                    case 2 -> l.multiply(a, b);
                    default -> l.divide(a, b);
                });
            }
        }
        return ids;
    }

    private static int pick(Random random, List<Integer> ids) {
        return ids.get(random.nextInt(ids.size()));
    }

    @Test
    void swappingSidesChangesNothing() {
        int open = 0;
        int asked = 0;
        for (long seed = 0; seed < 150; seed++) {
            Ledger plain = new Ledger();
            List<Integer> ids = write(plain, seed, -1);
            for (int swapped = 0; swapped < 3; swapped++) {
                Ledger other = new Ledger();
                List<Integer> twins = write(other, seed, swapped);
                Random random = new Random(seed);
                for (int q = 0; q < 6; q++) {
                    int i = random.nextInt(ids.size());
                    int j = random.nextInt(ids.size());
                    String where = "seed " + seed + ", pair " + swapped + ", entries " + i + " and " + j;
                    Answer<Order> order = new Reals(plain).compare(ids.get(i), ids.get(j));
                    assertEquals(order.possible(), new Reals(other).compare(twins.get(i), twins.get(j)).possible(), where);
                    assertEquals(new Reals(plain).facing(ids.get(i), ids.get(j)).possible(),
                            new Reals(other).facing(twins.get(i), twins.get(j)).possible(), where);
                    assertEquals(new NewPairs(plain).same(ids.get(i), ids.get(j)).possible(),
                            new NewPairs(other).same(twins.get(i), twins.get(j)).possible(), where);
                    assertEquals(new NewPairs(plain).size(ids.get(i)).possible(),
                            new NewPairs(other).size(twins.get(i)).possible(), where);
                    asked++;
                    if (order.unsettled() == null && order.possible().size() > 1) {
                        open++;
                    }
                }
            }
        }
        // Guards against a test that only ever asks questions no swap could touch.
        assertTrue(open > asked / 50, open + " of " + asked + " questions depended on a side");
    }
}

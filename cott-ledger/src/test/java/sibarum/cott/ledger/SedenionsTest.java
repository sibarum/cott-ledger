package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

/**
 * The sedenions, where grouping matters, said by what their fifteen letters do to a {@code v}. These are 226 lines, of which a few already
 * clash, so this also shows that those few are found in reasonable time.
 */
class SedenionsTest {

    private static final int SIZE = 16;
    /** The first is {@code 1}. */
    private static final String[] NAMES = {"", "a", "b", "c", "d", "f", "g", "h", "k", "m", "n", "p", "q", "r", "s", "t"};

    private final Calculator c = new Calculator();

    private void says(String expected, String line) {
        assertEquals(expected, c.enter(line), line);
    }

    @Test
    void sedenions() {
        says("no ordinary value fits v, " + String.join(", ", Arrays.copyOfRange(NAMES, 1, SIZE)) + ", so the order of * may matter there", table());
        says("c v", "a b v");
        // Neither side is zero.
        says("0", "(a + n)(d - t) v");
        // What a b does to v is what c does, but it is not c.
        says("-p v\np v", "a (b k v), c k v");
    }

    private static String table() {
        StringBuilder out = new StringBuilder("v != 0");
        for (int i = 1; i < SIZE; i++) {
            for (int j = 1; j < SIZE; j++) {
                int[] product = times(unit(i), unit(j));
                for (int k = 0; k < SIZE; k++) {
                    if (product[k] != 0) {
                        out.append(", ").append(NAMES[i]).append(' ').append(NAMES[j]).append(" v = ")
                                .append(product[k] < 0 ? "-" : "").append(NAMES[k]).append(" v");
                    }
                }
            }
        }
        return out.toString();
    }

    private static int[] unit(int i) {
        int[] out = new int[SIZE];
        out[i] = 1;
        return out;
    }

    /** Pairs of pairs, down to whole numbers: {@code (a, b)(c, d) = (a c - d' b, d a + b c')}, where {@code '} is the conjugate. */
    private static int[] times(int[] x, int[] y) {
        int n = x.length;
        if (n == 1) {
            return new int[] {x[0] * y[0]};
        }
        int half = n / 2;
        int[] a = Arrays.copyOf(x, half);
        int[] b = Arrays.copyOfRange(x, half, n);
        int[] c = Arrays.copyOf(y, half);
        int[] d = Arrays.copyOfRange(y, half, n);
        int[] ac = times(a, c);
        int[] db = times(conjugate(d), b);
        int[] da = times(d, a);
        int[] bc = times(b, conjugate(c));
        int[] out = new int[n];
        for (int i = 0; i < half; i++) {
            out[i] = ac[i] - db[i];
            out[half + i] = da[i] + bc[i];
        }
        return out;
    }

    private static int[] conjugate(int[] x) {
        int[] out = x.clone();
        for (int i = 1; i < out.length; i++) {
            out[i] = -out[i];
        }
        return out;
    }
}

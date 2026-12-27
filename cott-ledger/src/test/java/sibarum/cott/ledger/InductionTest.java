package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** What is shown for every whole number step by step. */
class InductionTest {

    private static final String SHOWN = "yes, by induction on n";
    private static final String PRODUCT = "for whole m, n with n >= 0: z^m z^n =? z^(m + n)";
    /** What a power with a whole exponent is, and what it takes to put two together. */
    private static final List<String> NEEDED = List.of("z^0 = 1", "for whole n: z^(n + 1) = z^n z", "for any x: x * 1 = x",
            "for any x, y, w: (x y) w = x (y w)", "for any x: x + 0 = x", "for any x, y, w: (x + y) + w = x + (y + w)");

    private final Calculator c = new Calculator();

    private void says(String expected, String line) {
        assertEquals(expected, c.enter(line), line);
    }

    private void notShown(String line) {
        String answer = c.enter(line);
        assertEquals("not settled", answer.split(":")[0], line + ": " + answer);
    }

    @Test
    void theProductRuleFromSmallerOnes() {
        c.enter(":nolaws");
        NEEDED.forEach(l -> says("", l));
        says(SHOWN, PRODUCT);
        // Going down would need something that undoes z.
        notShown("for whole m, n: z^m z^n =? z^(m + n)");
    }

    /** Each of them is needed. */
    @Test
    void andNotWithoutOne() {
        for (String left : NEEDED) {
            Calculator one = new Calculator();
            one.enter(":nolaws");
            NEEDED.stream().filter(l -> !l.equals(left)).forEach(one::enter);
            assertEquals("not settled: it does not follow from the lines", one.enter(PRODUCT), "without " + left);
        }
    }

    @Test
    void whatIsShownCanBeSaid() {
        c.enter(":nolaws");
        c.enter("for any x: x + 0 = x");
        c.enter("for any x, y, w: (x + y) + w = x + (y + w)");
        says(SHOWN, "for whole n with n >= 0: 0 + n =? n");
        notShown("0 + 1 + k =? k + 1");
        says("", "for whole n with n >= 0: 0 + n = n");
        says("", "k is whole, k >= 0");
        says("same", "0 + k =? k");
    }

    @Test
    void withTheLaws() {
        says(SHOWN, "for whole n: n (n + 1)/2 is? whole");
        says(SHOWN, "for whole n: n (n + 1) % 2 =? 0");
        says(SHOWN, "for whole n: n^2 % 2 =? n % 2");
        says(SHOWN + ", if x is ordinary", "for whole n, any x: x n + n (n + 1)/2 - n x is? whole");
        says(SHOWN, "for whole n with n >= 1: 2^n >? n");
        says(SHOWN, "for whole n with n >= 5: 2^n >? n^2");
        says("no, as with n = 2", "for whole n with n >= 0: 2^n >? n^2");
    }

    @Test
    void whereItStartsAndStops() {
        says(SHOWN, "for whole n with n <= 0: n (n + 1)/2 is? whole");
        says(SHOWN, "for whole n with n > 7/2: n (n + 1)/2 is? whole");
        says(SHOWN, "for whole n with 0 <= n < 1000: (n^2 + n)/2 is? whole");
        // With a gap there is no way from one to the next.
        notShown("for whole n with n > 3, n != 7: n (n + 1)/2 is? whole");
    }

    /** These fail only for a few numbers. */
    @Test
    void whatIsNotSoIsNotShown() {
        notShown("for whole n with n >= 0: (n - 200) (n - 201) !=? 0");
        says("no, as with n = 1234", "for whole n: n !=? 1234");
        notShown("for whole n with n >= 0: n (n - 1) (n - 2) (n - 3) (n - 4) (n - 5) (n - 6) !=? 999");
        c.enter(":nolaws");
        c.enter("f 0 = 0");
        // Nothing says what comes after 0.
        notShown("for whole n: f n =? 0");
        c.enter("for whole n with n < 200: f (n + 1) = f n");
        notShown("for whole n with n >= 0: f n =? 0");
    }

    /** A sum of a n^2 + b n over 2 is whole for every n just if a + b is even. */
    @Test
    void halvesOfPolynomials() {
        Random random = new Random(6);
        for (int k = 0; k < 15; k++) {
            int a = random.nextInt(9) - 4;
            int b = random.nextInt(9) - 4;
            String line = "for whole n: ((" + a + ") n^2 + (" + b + ") n)/2 is? whole";
            String answer = c.enter(line);
            assertEquals((a + b) % 2 == 0, answer.startsWith("yes"), line + ": " + answer);
            assertFalse(answer.startsWith("not settled"), line);
        }
    }
}

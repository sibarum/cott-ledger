package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Rules said with {@code for}, which are used without the laws. */
class AlwaysTest {

    private static final String PRODUCT = "for fraction a, b: (-1)^a (-1)^b = (-1)^(a + b)";
    private static final String POWER = "for fraction a, b: ((-1)^a)^b = (-1)^(a b)";

    private final Calculator c = new Calculator();

    @BeforeEach
    void noLaws() {
        c.enter(":nolaws");
    }

    private void says(String expected, String line) {
        assertEquals(expected, c.enter(line), line);
    }

    private void starts(String expected, String line) {
        String answer = c.enter(line);
        assertTrue(answer.startsWith(expected), line + ": " + answer);
    }

    @Test
    void theProductOfTurns() {
        says("different", "(-1)^(1/2) (-1)^(1/3) =? (-1)^(1/2 + 1/3)");
        says("", PRODUCT);
        says("same", "(-1)^(1/2) (-1)^(1/3) =? (-1)^(1/2 + 1/3)");
        // The tables add whole numbers only.
        says("different", "(-1)^(1/2) (-1)^(1/3) =? (-1)^(5/6)");
        says("", "1/2 + 1/3 = 5/6, 1/2 + 1/2 = 1");
        says("same", "(-1)^(1/2) (-1)^(1/3) =? (-1)^(5/6)");
        says("same", "(-1)^(1/2) (-1)^(1/2) =? -1");
        says(PRODUCT + "\n1/2 + 1/3 = 5/6, 1/2 + 1/2 = 1", ":list");
    }

    @Test
    void theOneThatIsNotAlwaysSo() {
        says("", "for fraction a, b: a b = b a");
        says("", "for any x: 1^x = 1");
        says("Rejected! Reason: it does not hold for a = 2, b = 1/2", POWER);
        // Said first it fits, until it is used.
        c.enter(":clear");
        says("", POWER);
        says("", "for fraction a, b: a b = b a");
        says("", "for any x: 1^x = 1");
        starts("nothing fits: ", "((-1)^2)^(1/2) =? 1");
    }

    @Test
    void onlyForWhatIsKnownToBeOfTheType() {
        says("", PRODUCT);
        starts("not settled", "(-1)^x (-1)^y =? (-1)^(x + y)");
        says("", "x is fraction, y is whole");
        says("same", "(-1)^x (-1)^y =? (-1)^(x + y)");
        says("yes", "for whole m, n: (-1)^m (-1)^n =? (-1)^(m + n)");
        says("not settled: it does not follow from the lines", "for any m, n: (-1)^m (-1)^n =? (-1)^(m + n)");
    }

    @Test
    void conditionsHaveToBeKnown() {
        says("", "for any x with x != 0: x/x = 1");
        says("same", "(1/2)/(1/2) =? 1");
        starts("not settled", "k/k =? 1");
        starts("not settled", "0/0 =? 1");
        says("", "k != 0");
        says("same", "k/k =? 1");
        c.enter("for whole n with n > 1: n u = u n");
        says("same", "3 u =? u 3");
        starts("not settled", "1 u =? u 1");
    }

    @Test
    void aRuleLeavesNoRoomForSomething() {
        says("", "for any x: x * 0 = 0");
        String why = "\"for any x: x * 0 = 0\" with x = ";
        says("nothing fits: " + why + "1/0 does not fit with the rest", "1/0");
        says("Rejected! Reason: " + why + "w does not fit with the rest", "w = 1/0");
        c.enter(":clear");
        says("", "w = 1/0");
        says("Rejected! Reason: " + why + "w does not fit with the rest", "for any x: x * 0 = 0");
        says("", "for fraction x: x * 0 = 0");
        says("1", "w * 0");
    }

    @Test
    void whatIsNotTakenAsARule() {
        starts("Rejected! Reason: it does not hold for a = 1, b = 1", "for any a, b: a b = a + b");
        starts("Rejected! Reason: it does not hold for x = 1", "for any x: x = 0");
        starts("Rejected! Reason: it does not hold for x = 1/2", "for any x: x % 1 = 0");
        starts("cannot use that", "for any a, b: a 0 = b 0");
        starts("cannot say that yet", "for any x: x x is whole");
        c.enter(":nolaws");
        starts("cannot say that with the laws yet", "for any a, b: a b = b a");
        says("nothing yet", ":list");
    }

    @Test
    void anUnknownStaysUnknown() {
        says("", "for any x: x + 0 = x");
        says("same", "y + 0 =? y");
        says("not settled: y has no definition yet", "y + 0 =? 3");
        says("y + 0", "y + 0");
    }

    @Test
    void rulesThatNeverEnd() {
        says("", "for any x: x * 1 = 1 * x * 1");
        starts("not settled: the rules were used 300 times", "z * 1 =? z");
    }

    @Test
    void functionsAndNamesFromOutside() {
        c.enter("f(x): x^2 + 1");
        says("", "for any x: f(x) = f(-x)");
        says("same", "f(z) =? f(-z)");
        starts("g is not named before the :", "for any a: g a = a g");
        says("same", "g 3 =? 3 g");
        starts("not settled", "h k =? k h");
        says("took back for any a: g a = a g", ":undo");
        starts("not settled", "g 3 =? 3 g");
    }

    /** With these two rules a product is known by what is in it, and by nothing less. */
    @Test
    void productsInAnyOrder() {
        says("", "for any a, b: a b = b a");
        says("", "for any a, b, c: (a b) c = a (b c)");
        Random random = new Random(4);
        for (int n = 0; n < 12; n++) {
            List<String> all = new ArrayList<>(List.of("p", "q", "r", "s"));
            Collections.shuffle(all, random);
            says("same", "p q r s =? " + String.join(" ", all));
            all.set(random.nextInt(4), "t");
            starts("not settled", "p q r s =? " + String.join(" ", all));
        }
    }

    /** Rules that hold for whole numbers never make two different ones the same. */
    @Test
    void sumsOfWholeNumbers() {
        c.enter("for any a, b: a + b = b + a");
        c.enter("for any a, b, c: a (b + c) = a b + a c");
        c.enter("for any a, b: a b = b a");
        Random random = new Random(8);
        for (int n = 0; n < 25; n++) {
            int p = random.nextInt(9) - 4;
            int q = random.nextInt(9) - 4;
            int r = random.nextInt(9) - 4;
            int s = random.nextInt(5) - 2;
            String line = "(" + p + ") ((" + q + ") + (" + r + ")) =? " + (p * (q + r) + s);
            says(s == 0 ? "same" : "different", line);
        }
    }
}

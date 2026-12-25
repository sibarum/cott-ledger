package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CalculatorTest {

    private final Calculator c = new Calculator();

    private void says(String expected, String line) {
        assertEquals(expected, c.enter(line), line);
    }

    @Test
    void asTypedUntilSomethingIsSaid() {
        says("(x + y)^2", "(x+y)^2");
        says("", "x = 2 - y");
        says("4", "(x+y)^2");
        says("4", "x^2 + 2 x y + y^2");
        says("same", "x + y = 2 ?");
        says("", "y = 5");
        says("-3", "x");
    }

    @Test
    void aSpaceMultipliesAndAnUnbrokenNameDoesNot() {
        says("same", "2 x y = 2*x*y ?");
        says("same", "2x(y + 1) = 2*x*(y + 1) ?");
        says("not settled: they can be the same or different", "2 xy = 2 x y ?");
        says("same", "x2 = x2 ?");
        says("same", "1/2 x = x/2 ?");
        says("same", "a/b c = (a/b)*c ?");
    }

    @Test
    void theOrderOfOperations() {
        says("-9", "-3^2");
        says("9", "(-3)^2");
        says("512", "2^3^2");
        says("7", "1 + 2 * 3");
        says("1/2", "2^-1");
        says("-6", "2 * -3");
        says("-1", "2 -3");
        says("1", "8/4/2");
        says("3/10", "0.1 + 0.2");
        says("same", "x -y = x - y ?");
    }

    @Test
    void anythingInTermsOfTheRest() {
        says("", "x + y = z");
        says("z - y", "x");
        says("", "a b = z");
        says("z/b, if b is not 0", "a");
        says("", "p^2 = q");
        says("p, where p^2 = q", "p");
    }

    @Test
    void conditionsAreInTheNamesTyped() {
        says("", "x + y = z");
        says("1, if x is not 0", "x/x");
        says("1", "(1/x) x");
        says("same, if x is not 0", "x (1/x) = 1 ?");
    }

    @Test
    void whatIsNotOrdinary() {
        says("no ordinary value fits w, so the laws are not used there", "w = 1/0");
        says("1/0 (not an ordinary value)", "w");
        says("1", "w*0");
        says("nothing fits, so this was left out: with what was said before, the lines make 1 and 0 one", "w = 5");
        says("w = 1/0", ":list");
        says("no ordinary value fits q, so the laws are not used there", "q = q + 1");
        says("not settled: 0/0 could be anything", "0/0");
        says("25", "(2 + 3)^2");
    }

    @Test
    void linesThatDisagree() {
        says("", "x = 5");
        assertTrue(c.enter("x = 6").startsWith("nothing fits"));
        says("5", "x");
        says("took back x = 5", ":undo");
        says("", "x = 6");
        says("6", "x");
    }

    @Test
    void moreThanOneNumber() {
        says("", "x^2 = 2");
        says("1.41421356237 or -1.41421356237, where x^2 = 2", "x");
        says("1.41421356237", "2^(1/2)");
        says("", "n^3 = 1");
        says("1 or 2 that are not real, where n^3 = 1", "n");
        says("", "i^2 = -1");
        says("i, where i^2 = -1 (no real number)", "i");
        says("", "k (k - 1)(k^2 - 2) = 0");
        says("1.41421356237 or 1 or 0 or -1.41421356237, where k^4 = k^3 + 2 k^2 - 2 k", "k");
    }

    @Test
    void withoutLaws() {
        says("", "x = 2 - y");
        says("no laws: only the lines as written", ":nolaws");
        says("4", "(x+y)^2");
        says("(y+x)^2", "(y+x)^2");
        says("laws hold for ordinary values", ":nolaws");
        says("4", "(y+x)^2");
    }

    @Test
    void whatCannotBeRead() {
        for (String line : new String[] {"5 +", "(2", "2)", "3 $ 4", "1.2.3", "= 3", "x = ", "x ? y", "?", "* 2", "()",
            "(".repeat(5000), "-".repeat(5000) + "1"}) {
            assertTrue(c.enter(line).startsWith("cannot read that"), line);
        }
        says("nothing yet", ":list");
    }

    @Test
    void aQuestionLeavesNothingBehind() {
        says("1/0 (not an ordinary value)", "1/0");
        says("x", "x");
        says("nothing yet", ":list");
        says("", "x = y = 3");
        says("6", "x + y");
    }
}

package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** How large areas are, pi among them, and names that a macro keeps to itself. */
class AreasTest {


    private final Calculator c = new Calculator();

    private void says(String expected, String line) {
        assertEquals(expected, c.enter(line), line);
    }

    /** What reads off at {@code at}, and a function {@code r} with {@code r bottom = 1}. */
    private void area(String bottom, String at) {
        c.enter(":clear");
        c.enter("$Calculus()");
        c.enter("r (" + bottom + ") = 1, (" + bottom + ") r = 1, r x = x r");
        c.enter("u x = " + at + " u, u v = 1");
    }

    @Test
    void pi() {
        says("pi", "pi");
        says("", "$Pi()");
        says("pi  ~  3.14159265358...", "pi");
        says("2 pi  ~  6.28318530717...", "2 pi");
        says("1/pi  ~  0.318309886183...", "1/pi");
        says("yes", "3 <? pi, pi <? 22/7");
        // More digits than are shown.
        says("yes", "pi >? 3.14159265358979323846264338327");
        says("yes", "pi <? 3.14159265358979323846264338328");
        says("different", "pi =? 22/7");
        says("Rejected! Reason: pi is not 3", "pi = 3");
        says("Rejected! Reason: pi is not 22/7", "pi = 22/7");
        says("Rejected! Reason: pi is not below 3 (to ask, write pi <? 3)", "pi < 3");
        says("", "pi > 3");
    }

    /** It is a number like any other. */
    @Test
    void piGoesPastEverything() {
        c.enter("$H()");
        says("", "$Pi()");
        says("same", "pi i =? i pi");
        says("-pi^2  ~  -9.86960440108...", "(pi i)^2");
        says("i pi", "i pi");
    }

    /** The more lines there are, the fewer are tried to find what is to blame, but numbers never are for the order of others. */
    @Test
    void numbersStayNumbersAmongManyOthers() {
        c.enter("$H()");
        says("", "$Phi()");
        says("", "x > 0, y != 0");
        says("", "$Pi()");
        says("", "$Psi()");
        says("(1 + 5^(1/2))/2  ~  1.61803398874...", "phi");
        says("(1 - 5^(1/2))/2  ~  -0.618033988749...", "psi");
        says("same", "phi i =? i phi, x i =? i x, y i =? i y");
        says("different", "i j =? j i");
    }

    @Test
    void onlyWhatIsInTheBracketsComesOut() {
        says("", "$Pi(q)");
        says("pi", "pi");
        says("q  ~  3.14159265358...", "q");
        says("", "x = 2, r = 3, u = 5, v = 0, J = 1, D = 1");
        says("q  ~  3.14159265358...", "q");
        says("", ":clear");
        says("", "x = 2, r = 3");
        says("", "$Pi()");
        says("2 pi  ~  6.28318530717...", "x pi");
    }

    @Test
    void namesOfItsOwnAreNewEveryTime() {
        says("", "$Half(a): t + t = a");
        says("", "$Half(6)");
        says("", "$Half(8)");
        says("t", "t");
        assertTrue(c.enter("$Half(6)?").contains("$Half has names of its own"));
        says("", "$Third(a, t): 3t = a");
        says("", "$Third(6, t)");
        says("2", "t");
        says("yes", "$Third(6, t)?, 1 !=? 2");
        says("", ":clear");
        // A name in a default is one where the macro is used, also in another macro.
        says("", "$Two(a, t = t): 2t = a");
        says("", "$Both(a): $Two(a), t = 5");
        says("", "$Both(10)");
        assertTrue(c.enter("$Both(12)").startsWith(Calculator.REJECTED));
        says("", "$Two(4)");
        says("2", "t");
    }

    @Test
    void otherAreas() {
        area("1 + x", "1");
        says("u J r v  ~  0.693147180559...", "u J r v");
        area("1 + x", "2");
        says("u J r v  ~  1.09861228866...", "u J r v");
        // Backwards, below zero.
        area("1 + x", "(-1/2)");
        says("u J r v  ~  -0.693147180559...", "u J r v");
        // One half of log(4/3), and 1/24 + log(3)/32.
        area("4 - x^2", "1");
        c.enter("a = u J r x v, b = u J r^2 v");
        says("a  ~  0.143841036225...", "a");
        says("b  ~  0.0759983006875...", "b");
    }

    @Test
    void fromElsewhere() {
        c.enter("D x - x D = 1, D J = 1, J D (x - 1) = x - 1, D v = 0, v != 0");
        c.enter("x r = 1, r x = 1");
        c.enter("u x = 2 u, u v = 1");
        c.enter("l = u J r v");
        says("l  ~  0.693147180559...", "l");
    }

    /** Between 0 and 1 this has no bounds. */
    @Test
    void notWhereThereIsNone() {
        area("1 - 2x", "1");
        c.enter("a = u J r v");
        assertFalse(c.enter("a").contains("~"));
        area("1 - x", "1");
        c.enter("a = u J r v");
        assertFalse(c.enter("a").contains("~"));
    }
}

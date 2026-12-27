package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;

/** A line that leaves only 0 for a name says so, as what is made from it would then be 0 without a word. */
class OnlyZeroTest {

    private final Calculator c = new Calculator();

    private void says(String expected, String line) {
        assertEquals(expected, c.enter(line), line);
    }

    @Test
    void aFunctionThatIsOnlyZero() {
        c.enter("$Calculus()");
        says("no ordinary value but 0 fits g, so it is 0; if not meant, try g != 0", "g x = x g, D g - g D = -x g");
        says("0", "(-D^2 + x^2) g v");
        says("no ordinary value fits g, so the order of * may matter there", "g != 0");
        says("g v", "(-D^2 + x^2) g v");
    }

    @Test
    void moreThanOne() {
        says("no ordinary value but 0 fits h, e, f, so they are 0; if not meant, try h != 0",
                "h e - e h = 2 e, h f - f h = -2 f, e f - f e = h");
        says("no ordinary value fits h, e, f, so the order of * may matter there", "h != 0");
    }

    @Test
    void onlyOnceAndOnlyWhatIsNew() {
        says("no ordinary value but 0 fits e, so it is 0; if not meant, try e != 0", "e^2 = 0");
        says("", "2 e = 0");
        says("", "y = 3");
        says("no ordinary value but 0 fits z, so it is 0; if not meant, try z != 0", "z = 5 e");
    }

    @Test
    void notWhatWasTypedAsZero() {
        says("", "x = 0");
        says("", "0 = y");
        says("", "a = b = 0");
        says("", "u = 5 - 5");
    }

    @Test
    void notWhatCanBeSomethingElse() {
        says("", "t^2 = t");
        says("", "x y = 0");
        says("", "p + q = 0");
        says("", "r^2 = r, r != 0");
    }

    @Test
    void notWhatIsAMacrosOwn() {
        says("", "$K(a): b^2 = 0, a = b + 1");
        says("", "$K(n)");
        says("1", "n");
    }

    @Test
    void notWithoutTheLaws() {
        c.enter(":nolaws");
        assertFalse(c.enter("e^2 = 0").contains("0 fits"));
    }
}

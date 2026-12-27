package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** An unknown in an equation with pi, or with any other area, is as ordinary as in one without. */
class AreaEquationsTest {

    private final Calculator c = new Calculator();

    private void says(String expected, String line) {
        assertEquals(expected, c.enter(line), line);
    }

    private void isRejected(String line) {
        String said = c.enter(line);
        assertTrue(said.startsWith(Calculator.REJECTED), line + ": " + said);
    }

    @Test
    void aProduct() {
        says("", "$Pi()");
        says("", "y pi = 2");
        says("2/pi  ~  0.636619772367...", "y");
        says("2", "y pi");
        says("no", "y <? 7/11");
        isRejected("y > 1");
    }

    @Test
    void rootsOnEitherSideOfZero() {
        says("", "$Pi()");
        says("", "b^2 = pi, b > 0");
        says("b  ~  1.77245385090...", "b");
        says("", "c^3 = -pi, c < 0");
        says("c  ~  -1.46459188756...", "c");
        says("0", "b^2 + c^3");
    }

    @Test
    void aRootOnNoKnownSideHasNoDecimal() {
        says("", "$Pi()");
        says("", "b^2 = pi");
        says("b, where b^2 = pi", "b");
    }

    @Test
    void theHeightOfAnOrbit() {
        says("", "$Pi()");
        says("", "r^3 = 398600441800000 * 86164^2/(4 pi^2), r > 0");
        says("r  ~  42164140.1001...", "r");
        says("yes", "r >? 42000000");
    }

    @Test
    void oneAfterAnother() {
        says("", "$Pi()");
        says("", "p pi = 1, q p = 2, s^2 = q, s > 0");
        says("2 pi  ~  6.28318530717...", "q");
        says("s  ~  2.50662827463...", "s");
    }

    @Test
    void saidBeforeItIsAnArea() {
        says("", "y p = 2");
        says("", "$Pi(p)");
        says("2/p  ~  0.636619772367...", "y");
    }

    @Test
    void whatDoesNotFitIsStillRejected() {
        says("", "$Pi()");
        isRejected("b^2 = pi, b > 2");
        isRejected("b^2 = pi, b = 2");
        isRejected("b^2 = -pi, b > 0");
        isRejected("y pi = 2, y = 1");
        isRejected("pi^2 = 10");
    }

    @Test
    void anyOtherArea() {
        c.enter("$Calculus()");
        c.enter("r (1 + x) = 1, (1 + x) r = 1, r x = x r");
        c.enter("u x = u, u v = 1");
        says("", "area = u J r v");
        says("", "k area = 1");
        says("1/area  ~  1.44269504088...", "k");
    }
}

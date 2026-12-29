package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Of the numbers that fit, the one that is meant, by where the powers of -1 in it are: how far apart two planets are. */
class PlacedTest {

    private final Calculator c = new Calculator();

    private void says(String expected, String line) {
        assertEquals(expected, c.enter(line), line);
    }

    private void starts(String expected, String line) {
        String said = c.enter(line);
        assertTrue(said.startsWith(expected), line + " says " + said);
        assertTrue(!said.contains(" or "), line + " says " + said);
    }

    /** The distance between two planets {@code a} and {@code b} away, {@code h} half turns apart. */
    private void planets() {
        c.enter("gap(T, S, t): 2 t/T - 2 t/S");
        c.enter("sq(a, b, h): a^2 + b^2 - a b ((-1)^h + (-1)^(-h))");
    }

    @Test
    void distanceAsAnUnknown() {
        planets();
        c.enter("d^2 = sq(1, 4, gap(8, 1, 1)), d > 0");
        says("3.36795869192, where d^4 = 34 d^2 - 257", "d");
        says("yes", "d <? 4");
        says("no", "d <? 3");
        c.enter("e^2 = sq(1, 4, gap(8, 1, 1/3)), e > 0");
        starts("4.36698435546, where", "e");
    }

    @Test
    void distanceAsARoot() {
        planets();
        starts("3.36795869192, where", "sq(1, 4, gap(8, 1, 1))^(1/2)");
        starts("4.36698435546, where", "sq(1, 4, gap(8, 1, 1/3))^(1/2)");
        starts("9.73396871092, where", "2 sq(1, 4, gap(8, 1, 1/3))^(1/2) + 1");
        says("3", "sq(1, 4, gap(8, 1, 8/7))^(1/2)");
        says("5", "sq(1, 4, gap(8, 1, 4/7))^(1/2)");
    }

    /** No sign was said, so both are left, but not those of other turns. */
    @Test
    void bothSigns() {
        planets();
        c.enter("d^2 = sq(1, 4, gap(8, 1, 1))");
        says("3.36795869192 or -3.36795869192, where d^4 = 34 d^2 - 257", "d");
        c.enter("d < 0");
        says("-3.36795869192, where d^4 = 34 d^2 - 257", "d");
    }

    /** Mars, 1.524 times as far from the sun as the earth, after half a year. The turn is 881/1881 of a half. */
    @Test
    void anyFraction() {
        planets();
        c.enter("d^2 = sq(1, 381/250, gap(1881/1000, 1, 1/2)), d > 0");
        says("d  ~  1.73786612340...", "d");
        says("yes", "d <? 7/4");
        says("(-1)^(1/100) + (-1)^(-1/100)  ~  1.99901312073...", "(-1)^(1/100) + (-1)^(-1/100)");
    }

    /** What is no real number has no decimal, however near one it is. */
    @Test
    void onlyRealNumbers() {
        says("(-1)^(1/100000)", "(-1)^(1/100000)");
        says("(-1)^(1/100) + (-1)^(-1/101)", "(-1)^(1/100) + (-1)^(-1/101)");
    }

    /** The turn follows once it is known which number {@code r} is. */
    @Test
    void sizeAndTurn() {
        c.enter("$Polar(2*2^(1/2) - 1, 2*2^(1/2))");
        starts("3.36795869192, where", "r");
        says("h  ~  0.317330495499...", "h");
    }

    /** Fine turns by binary digits are where the others are. */
    @Test
    void turnsAgree() {
        for (int n = 25; n <= 60; n++) {
            Places.Place fine = Places.of(Rational.of(1, n));
            Places.Place out = Places.Place.of(Rational.ONE);
            for (int k = 0; k < n; k++) {
                out = out.times(fine);
            }
            assertTrue(out.plus(Places.Place.of(Rational.ONE)).isNone(), "n = " + n);
            // Not only some zero of z^n + 1, but the first.
            assertTrue(fine.up().low().signum() > 0 && fine.across().low().compareTo(Places.of(Rational.of(1, 24)).across().high()) > 0, "n = " + n);
        }
    }
}

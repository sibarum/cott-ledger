package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

/** Powers whose exponent can be anything. */
class PowersTest {

    private static final String OPEN = "not settled: they can be the same or different";
    private static final String UNKNOWN = "not settled: it can be so or not";

    private final Calculator c = new Calculator();

    private void says(String expected, String line) {
        assertEquals(expected, c.enter(line), line);
    }

    @Test
    void exponentsAddUp() {
        says("same, if a is not 0", "a^b a^c =? a^(b + c)");
        says("same, if a is not 0", "a^(b + 1) =? a a^b");
        says("same, if a is not 0", "a^(-b) =? 1/a^b");
        says("same, if a is not 0", "(a^b)^3 =? a^(3b)");
        says("same, if a is not 0", "a^(b/2) a^(b/3) =? a^(5b/6)");
        says("same, if x is not 0", "2^(1/x) 2^(1/x) =? 2^(2/x)");
        says("same", "2^(x^2) 2^(2x + 1) =? 2^((x + 1)^2)");
        says(OPEN, "a^b =? a^c");
        says("", "a != 0");
        says("same", "a^b a^c =? a^(b + c)");
        says("a^(b + c)", "a^b a^c");
        says("1", "a^b/a^b");
        says("different", "a^b =? 0");
    }

    /** These are not always so. */
    @Test
    void whatIsLeftOut() {
        says(OPEN, "(a^b)^c =? a^(b c)");
        says(OPEN, "(a c)^b =? a^b c^b");
    }

    @Test
    void numbersAsBases() {
        says("same", "2^x 3^x =? 6^x");
        says("same", "4^x =? 2^(2x)");
        says("same", "(1/2)^x =? 1/2^x");
        says("same", "2^(1/2) 2^(1/3) =? 2^(5/6)");
        says("same", "(2^(1/2))^(2x) =? 2^x");
        says("different", "2^x =? 0");
        says("2^(x + y)", "2^x 2^y");
        says("2^(2 x)", "2^x 2^x");
        says("", "x + y = 5");
        says("32", "2^x 2^y");
        says("", ":clear");
        says("", "2^x = 3");
        says("9\n6", "4^x, 2^(x + 1)");
        says("Rejected! Reason: 2^y is not 0", "2^y = 0");
        // As for x = x + 1.
        says("no ordinary value fits x, so the laws are not used there", "8^x = 26");
    }

    /** (-3)^2 is 9, however it was come by, and a power of a power is not always that of the product. */
    @Test
    void turns() {
        says("same", "(-1)^x (-1)^y =? (-1)^(x + y)");
        says(OPEN, "(-1)^x =? 1");
        says("same", "(-2)^x =? (-1)^x 2^x");
        says(OPEN, "((-3)^2)^x =? (-3)^(2x)");
        says("same", "((-3)^2)^x =? 9^x");
        says("1", "((-1)^2)^x");
        says("9^(2 x)", "9^x ((-3)^2)^x");
        says("yes, if x is a real number", "((-3)^2)^x >? 0");
    }

    /** No power of 1 is anything else, and no power of 0 above zero is. */
    @Test
    void ofOneAndZero() {
        says("1\n1\n1\n1", "1^x, 1^2, 1^(1/4), (1*1)^x");
        says("same", "1^x 1^y =? 1");
        says("2^x", "2^x 1^y");
        says("yes", "1^x >? 0");
        assertTrue(c.enter("1^x = -1").startsWith(Calculator.REJECTED));
        says("0\n0\n0", "0^2, 0^(1/2), 5*0^2");
        says("0^x", "0^x");
        says("", "x >= 1");
        says("0", "0^x");
        says("same", "0^x =? 0");
        says("", ":clear");
        c.enter("$H()");
        says("1", "1^i");
    }

    /** A power whose exponent need not be real need not be above zero. */
    @Test
    void belowZero() {
        says("", "2^t = -4");
        says("", ":clear");
        says("", "t <= 5");
        assertTrue(c.enter("2^t = -4").startsWith(Calculator.REJECTED));
    }

    /** Only what goes past each other is added up. */
    @Test
    void exponentsWhoseOrderMatters() {
        c.enter("$H()");
        says("same", "2^i 2^(3i) =? 2^(4i)");
        says("same", "2^i i =? i 2^i");
        says("same", "2^i 3^i =? 6^i");
        says("same", "2^(i + 1) =? 2*2^i");
        says("1", "2^i 2^(-i)");
        says(OPEN, "2^i 2^j =? 2^(i + j)");
        says(OPEN, "2^i j =? j 2^i");
        says("same, if a is not 0", "a^i a^i =? a^(2i)");
        says("", ":clear");
        c.enter("$Calculus()");
        says("same", "2^x x =? x 2^x");
        says("same", "2^x 2^(x^2) =? 2^(x + x^2)");
        says(OPEN, "2^x D =? D 2^x");
    }

    @Test
    void compared() {
        says("yes, if x is a real number", "2^x >? 0");
        says(UNKNOWN, "2^x >? 1");
        says("yes, if x is a real number and y is a real number", "2^x + 2^y >? 0");
        says("", "x < y");
        says("yes", "2^x <? 2^y");
        says("no", "2^y <? 2^x");
        says("yes", "(1/2)^x >? (1/2)^y");
        says("different", "2^x =? 2^y");
        says("", "x < 3");
        says("yes", "2^x <? 8");
        says(UNKNOWN, "2^x <? 7");
        says("", ":clear");
        says("", "a > 1, b < c");
        says("yes", "a^b <? a^c");
        says("", ":clear");
        says("", "x > 0, 2^x < 8");
        says("yes", "x <? 3");
        says("Rejected! Reason: 2^x is not -1", "2^x = -1");
    }

    @Test
    void decimals() {
        says("2^2^(1/2)  ~  2.66514414269...", "2^(2^(1/2))");
        says("3^2^(1/2) + 1  ~  5.72880438783...", "3^(2^(1/2)) + 1");
        says("", "$Phi()");
        says("phi^phi  ~  2.17845756793...", "phi^phi");
        says("Rejected! Reason: 2^phi is not 3", "2^phi = 3");
        says("", ":clear");
        says("", "$Pi()");
        says("2^pi  ~  8.82497782707...", "2^pi");
        says("pi^(1/2)  ~  1.77245385090...", "pi^(1/2)");
        says("Rejected! Reason: 2^pi is not 9", "2^pi = 9");
    }

    /** The bounds have what the number is between them, and are close together. */
    @Test
    void bounds() {
        Random random = new Random(3);
        for (int n = 0; n < 200; n++) {
            Rational base = Rational.of(1 + random.nextInt(5000), 1 + random.nextInt(500));
            int top = random.nextInt(41) - 20;
            int bottom = 1 + random.nextInt(9);
            Interval is = Powers.power(Interval.of(base, 192), Interval.of(Rational.of(top, bottom), 192));
            if (is == null) {
                continue;
            }
            // What is between them, taken bottom times, is the base taken top times.
            Rational size = top < 0 ? Rational.ONE.over(base) : base;
            Rational to = new Rational(size.num().pow(Math.abs(top)), size.den().pow(Math.abs(top)));
            BigInteger one = BigInteger.ONE.shiftLeft(192);
            Rational low = new Rational(is.low().max(BigInteger.ZERO), one);
            Rational high = new Rational(is.high(), one);
            assertTrue(new Rational(low.num().pow(bottom), low.den().pow(bottom)).compareTo(to) <= 0, base + "^" + top + "/" + bottom);
            assertTrue(new Rational(high.num().pow(bottom), high.den().pow(bottom)).compareTo(to) >= 0, base + "^" + top + "/" + bottom);
            assertTrue(is.high().subtract(is.low()).bitLength() < 192 - 40, base + "^" + top + "/" + bottom);
        }
    }

    // ---- against numbers ----

    private record Complex(double re, double im) {

        Complex times(Complex o) {
            return new Complex(re * o.re - im * o.im, re * o.im + im * o.re);
        }

        static Complex exp(Complex z) {
            return new Complex(Math.exp(z.re) * Math.cos(z.im), Math.exp(z.re) * Math.sin(z.im));
        }

        double far(Complex o) {
            return Math.hypot(re - o.re, im - o.im) / (1 + Math.hypot(re, im));
        }
    }

    private record Side(String text, Complex value) {}

    private static final Complex A = new Complex(0.3, 0.7);
    private static final Complex X = new Complex(0.31, 0.17);
    private static final Complex Y = new Complex(-0.23, 0.41);
    private static final List<String> BASES = List.of("2", "3", "6", "(1/2)", "4", "1", "(-1)", "(-2)", "a", "2", "a");
    private static final double TURN = 2 * Math.PI;
    /** What each base is the exponential of. That of {@code a} is any that will do. */
    private static final List<Complex> LOGS = List.of(new Complex(Math.log(2), 0), new Complex(Math.log(3), 0), new Complex(Math.log(6), 0),
            new Complex(-Math.log(2), 0), new Complex(Math.log(4), 0), new Complex(0, 0), new Complex(0, TURN / 2),
            new Complex(Math.log(2), TURN / 2), A, new Complex(Math.log(2), 0), A);

    private static Side side(Random random) {
        StringBuilder text = new StringBuilder();
        Complex value = new Complex(1, 0);
        for (int n = 1 + random.nextInt(3); n > 0; n--) {
            int base = random.nextInt(BASES.size());
            int p = random.nextInt(5) - 2;
            int q = random.nextInt(5) - 2;
            int r = random.nextInt(3) - 1;
            int by = 1 + random.nextInt(2);
            text.append(text.isEmpty() ? "" : " * ").append(BASES.get(base)).append("^((").append(p).append(")x/").append(by).append(" + (")
                    .append(q).append(")y + (").append(r).append("))");
            Complex exponent = new Complex(p * X.re / by + q * Y.re + r, p * X.im / by + q * Y.im);
            value = value.times(Complex.exp(LOGS.get(base).times(exponent)));
        }
        return new Side(text.toString(), value);
    }

    /** Whatever is said to be the same is, also for numbers put in, and what is said to differ does somewhere. */
    @Test
    void agreesWithNumbers() {
        Random random = new Random(11);
        int same = 0;
        c.enter("a != 0");
        for (int n = 0; n < 250; n++) {
            Side a = side(random);
            Side b = side(random);
            if (n % 2 == 0) {
                // Two sides that are seldom the same are not worth much, so one is made from the other by what is always so.
                b = new Side("2^(x + y) * " + a.text() + " * 2^(-x) * 4^(-y/2)", a.value());
            }
            String answer = c.enter(a.text() + " =? " + b.text());
            boolean close = a.value().far(b.value()) < 1e-9;
            if (answer.equals("same")) {
                same++;
                assertTrue(close, a.text() + " =? " + b.text());
            } else {
                assertFalse(close && !answer.equals(OPEN), answer + ": " + a.text() + " =? " + b.text());
                assertFalse(n % 2 == 0, answer + ": " + a.text() + " =? " + b.text());
            }
        }
        assertTrue(same >= 125, "" + same);
    }

    /** It is one over a power, so it rules out zero for its base as a division does. */
    @Test
    void belowZeroNothingFitsZero() {
        String none = "no ordinary value fits x, so the laws are not used there";
        for (String line : new String[] {"1/(0*x) = 1/x", "(0*x)^(-1) = x^(-1)", "0^(-1) = x^(-1)", "0^(-3) = x^(-3)", "0^(-1/2) = x^(-1/2)"}) {
            says(none, line);
            c.enter(":clear");
        }
        c.enter("x = 0");
        says("no ordinary value fits z, so the laws are not used there", "x^(-1) = z^(-1)");
        c.enter(":clear");
        says("", "x^(-1) = z^(-1)");
        says("same, if x is not 0", "x =? z");
    }

    /** The base is at most half a turn round, so no power below the first gets past its part of that, and no sum of square roots points left. */
    @Test
    void turnedTooFar() {
        for (String line : new String[] {"y^(1/2) = -1 - 2 (-1)^(1/2)", "2 (-1)^(1/2) + y^(1/2) = -1", "y^(1/2) = (-1)^(2/3)", "y^(1/3) = (-1)^(1/2)",
                "y^(1/3) = -2", "y^(2/3) = -2", "y^(-1/2) = -1 - (-1)^(1/2)", "i^2 = -1, y^(1/2) = -1 - 2 i"}) {
            says("no ordinary value fits y, so the laws are not used there", line);
            c.enter(":clear");
        }
        says("no ordinary value fits y, z, so the laws are not used there", "y^(1/2) + z^(1/2) = -1");
        c.enter(":clear");
        c.enter("y = -3 + 4 (-1)^(1/2)");
        says("Rejected! Reason: this cannot hold together with what was said before", "y^(1/2) = -1 - 2 (-1)^(1/2)");
        says("", "y^(1/2) = 1 + 2 (-1)^(1/2)");
    }

    @Test
    void turnedAsFarAsItCan() {
        for (String line : new String[] {"y^(1/2) = 1 - 2 (-1)^(1/2)", "y^(1/2) = (-1)^(1/2)", "y^(1/3) = (-1)^(1/3)", "y^(2/3) = (-1)^(2/3)",
                "y^(2/3) = -1 + 2 (-1)^(1/2)", "y^(-1/2) = -(-1)^(1/2)", "y^(3/2) = -1", "y^(1/2) + z^(1/2) = 1", "y^(1/2) - z^(1/2) = -1", "y^(1/2) + x = -1",
                "i^2 = -1, y^(1/2) = i", "i^2 = -1, y^(1/2) = 1 - 2 i"}) {
            says("", line);
            c.enter(":clear");
        }
    }
}

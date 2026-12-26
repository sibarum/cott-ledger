package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** What is below what, said and asked in the calculator. */
class AboveTest {

    private static final String LEFT_OUT = "nothing fits, so this was left out: with what was said before, " + Above.CLASH;
    private static final String OPEN = "not settled: it can be so or not";

    private Calculator c = new Calculator();

    private void says(String expected, String line) {
        assertEquals(expected, c.enter(line), line);
    }

    @Test
    void saidAndAsked() {
        says("", "x > 0");
        says("yes", "x >? 0");
        says("yes", "x >=? 0");
        says("no", "x <? 0");
        says("different", "x =? 0");
        says("yes", "x + 1 >? 1/2");
        says(OPEN, "x >? 1");
        // What is above zero can be divided by.
        says("1", "x/x");
        says("yes", "1/x >? 0");
        says(LEFT_OUT, "x < 0");
        says(LEFT_OUT, "x = -1");
        says("", "x <= 1");
        says("yes", "x^2 <=? x");
    }

    @Test
    void numbers() {
        says("yes", "1/2 <? 2/3");
        says("no", "3 <? 3");
        says("yes", "3 <=? 3");
        says("yes", "2^(1/2) <? 3/2");
        says("yes", "2^(1/2) + 3^(1/2) <? 10^(1/2)");
        says("no", "2^(1/2) + 3^(1/2) <? 3");
    }

    @Test
    void severalInARow() {
        says("", "0 < x <= y = z < 1");
        says("yes", "0 <? z <? 1");
        says("yes", "x <=? z");
        says("no", "1 <? x");
        says("cannot read that: < and > cannot both be in one row; use commas for more", "a < b > c");
        says("cannot read that: = says and =? asks; use a comma to do both kinds of thing apart", "a < b <? c");
        says("cannot read that: a != stands between two things only; use commas for more", "a < b != c");
    }

    @Test
    void onlyTheNumbersThatFitAreShown() {
        says("", "x^2 = 2");
        says("yes", "x <? 2");
        says("", "x > 0");
        says("2^(1/2)  ~  1.41421356237...", "x");
        says("yes", "x >? 1.4142135623");
        says("", ":clear");
        says("", "x^3 = 4 x");
        says("2 or 0 or -2", "x");
        says("", "-1 < x < 1");
        says("0", "x");
        says("", ":clear");
        says("", "x^2 = 4, x > 0");
        says("2", "x");
        says("same", "x =? 2");
    }

    @Test
    void theSameFromBothSides() {
        says("", "x <= y, y <= x");
        says("same", "x =? y");
        says(LEFT_OUT, "x != y");
    }

    /** What is above or below anything is a real number, which has no square below zero. */
    @Test
    void onlyRealNumbersHaveAnOrder() {
        says("", "i^2 = -1");
        says(LEFT_OUT, "i > 0");
        says("no", "i <? 1");
        says("no", "i <=? i");
        says("yes", "i^2 <? 0");
        says("", "e^2 = 0");
        says(LEFT_OUT, "e > 0");
        says("", ":clear");
        c.enter("$H()");
        says(LEFT_OUT, "i > 0");
        says("", ":clear");
        c.enter("w = 1/0");
        says(LEFT_OUT, "w > 5");
    }

    @Test
    void anUnknownNeedNotBeReal() {
        says("yes, if x is a real number", "x + 1 >? x");
        says("yes, if x is a real number", "x^2 >=? 0");
        says("yes, if x is a real number", "x^2 + x + 1 >? 0");
        // This says that it is.
        says("", "x <= x");
        says("yes", "x^2 >=? 0");
    }

    @Test
    void products() {
        says("", "0 < y < x");
        says("yes", "1/x <? 1/y");
        says("yes", "x^2 >? y^2");
        says("yes", "x^3 >? y^3");
        says("yes", "x/y + y/x >=? 2");
        says("1", "x/x");
        says("1", "(x - y)/(x - y)");
        says("1, if x - 2 is not 0", "(x - 2)/(x - 2)");
    }

    @Test
    void notWithoutLaws() {
        c.enter(":nolaws");
        says("", "x > 0");
        says("different", "x =? 0");
        says("not settled: what is above what needs the laws", "x >? 0");
    }

    /** Four times the area under 1/(1 + x^2) from 0 to 1. No number was said, only that the area under a square is not below zero. */
    @Test
    void boundsOnPi() {
        c.enter("$I()");
        c.enter("r (1 + x^2) = 1, (1 + x^2) r = 1, r x = x r");
        c.enter("u x = u, u v = 1");
        c.enter("p = 4 u J r v");
        c.enter("$P(f): 0 <= u J f^2 v");
        says(OPEN, "p >? 3");
        // The area under (x^3 r)^2 is 5/8 p - 23/12.
        says("", "$P(x^3 r)");
        says("yes", "p >=? 46/15");
        says(OPEN, "p >=? 3067/1000");
        says(LEFT_OUT, "p = 3");
        // These two together are x^4 (1 - x)^4 r. The rules stop before they get to two of the integrals in it.
        says("", "J x^5 v = 1/6 x^6 v, J x^6 v = 1/7 x^7 v");
        says("", "$P(x^2 (1 - x)^2 r), $P(x^3 (1 - x)^2 r)");
        says("yes", "p <=? 22/7");
        says(OPEN, "p <=? 314/100");
        says(OPEN, "p >=? 3.1416");
    }

    /** Lines that hold for some numbers never clash, and no answer says otherwise than those numbers do. */
    @Test
    void agreesWithNumbers() {
        Random random = new Random(7);
        int settled = 0;
        for (int round = 0; round < 250; round++) {
            c = new Calculator();
            int[] at = {random.nextInt(9) - 4, random.nextInt(9) - 4};
            List<String> lines = new ArrayList<>();
            for (int k = 0; k < 3; k++) {
                Side a = side(random, at);
                Side b = side(random, at);
                int way = a.value().compareTo(b.value());
                String sign = way == 0 ? random.nextBoolean() ? "<=" : ">=" : way < 0 ? random.nextBoolean() ? "<" : "<="
                        : random.nextBoolean() ? ">" : ">=";
                lines.add(a.text() + " " + sign + " " + b.text());
                assertEquals("", c.enter(lines.getLast()), lines + " at " + at[0] + ", " + at[1]);
            }
            for (int k = 0; k < 4; k++) {
                Side a = side(random, at);
                Side b = side(random, at);
                String sign = List.of("<", "<=", ">", ">=").get(random.nextInt(4));
                int way = a.value().compareTo(b.value());
                boolean so = switch (sign) {
                    case "<" -> way < 0;
                    case "<=" -> way <= 0;
                    case ">" -> way > 0;
                    default -> way >= 0;
                };
                String line = a.text() + " " + sign + "? " + b.text();
                String answer = c.enter(line);
                assertTrue(answer.startsWith("not settled") || answer.startsWith(so ? "yes" : "no"),
                        lines + ", " + line + " at " + at[0] + ", " + at[1] + ": " + answer);
                settled += answer.startsWith("not settled") ? 0 : 1;
            }
        }
        assertTrue(settled > 200, "only " + settled + " were settled");
    }

    private record Side(String text, Rational value) {}

    private static Side side(Random random, int[] at) {
        int a = random.nextInt(7) - 3;
        int b = random.nextInt(7) - 3;
        int n = random.nextInt(7) - 3;
        return switch (random.nextInt(4)) {
            case 0 -> new Side("x", Rational.of(at[0]));
            case 1 -> new Side("(" + n + ")", Rational.of(n));
            case 2 -> new Side("(" + a + ") x + (" + b + ") y + (" + n + ")", Rational.of(a * at[0] + b * at[1] + n));
            default -> new Side("x y + (" + a + ") x^2 + (" + n + ")", Rational.of(at[0] * at[1] + a * at[0] * at[0] + n));
        };
    }
}

package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** What is below what, said and asked in the calculator. */
class AboveTest {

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
        rejected("x is not below 0 (to ask, write x <? 0)", "x < 0");
        rejected("x is not -1", "x = -1");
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
        rejected("x and y are the same", "x != y");
    }

    /** That one is at most the other does not say that they are the same, nor that they differ. */
    @Test
    void fromOneSideOnly() {
        String either = "not settled: they can be the same or different";
        says("", "x >= 0");
        says(either, "x =? 0");
        says("", "x = 1");
        says("different", "x =? 0");
        says("", ":clear");
        says("", "x <= 5");
        says(either, "x =? 5");
        says(either, "5 =? x");
        says("different", "x =? 6");
        says("", "x != 5");
        says("different", "x =? 5");
        says("", ":clear");
        says("", "x <= y");
        says(either, "x =? y");
        says("", "y <= x");
        says("same", "x =? y");
    }

    /** What is above or below anything is a real number, which has no square below zero. */
    @Test
    void onlyRealNumbersHaveAnOrder() {
        says("", "i^2 = -1");
        rejected("i is not above 0 (to ask, write i >? 0)", "i > 0");
        says("no", "i <? 1");
        says("no", "i <=? i");
        says("yes", "i^2 <? 0");
        says("", "e^2 = 0");
        rejected("e is not above 0 (to ask, write e >? 0)", "e > 0");
        says("", ":clear");
        c.enter("$H()");
        rejected("i is not above 0 (to ask, write i >? 0)", "i > 0");
        says("", ":clear");
        c.enter("w = 1/0");
        rejected("w is not above 5 (to ask, write w >? 5)", "w > 5");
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

    private void rejected(String why, String line) {
        says(Calculator.REJECTED + why, line);
    }

    /** The first thing that is not so is named, and if only all of it together does not fit, that is said. */
    @Test
    void whyALineIsRejected() {
        says("", "x = 5");
        rejected("5 and 6 would have to be the same", "x = 6");
        rejected("x and 5 are the same", "x != 5");
        rejected("x is not at least 7 (to ask, write x >=? 7)", "x >= 7");
        rejected("x is not below 3 (to ask, write x <? 3)", "0 <= x < 3");
        rejected(Above.CLASH, "a + b > 3, a < 1, b < 1");
        says("no", "x <? 3");
    }

    @Test
    void notWithoutLaws() {
        c.enter(":nolaws");
        says("", "x > 0");
        says("different", "x =? 0");
        says("not settled: what is above what needs the laws", "x >? 0");
    }

    /** Only that the area under a square is not below zero, said of an s that nothing else is known of. */
    @Test
    void whereOrderMatters() {
        c.enter("$Calculus()");
        c.enter("u x = u, u v = 1, s x = x s");
        c.enter("q = u J s v, u J s^2 v = 1/2");
        says("", "$K(f, u = u, J = J, v = v): 0 <= u J f^2 v");
        says(OPEN, "q <=? 3/4");
        // The area under (s - 1)^2 is 1/2 - 2 q + 1.
        says("", "$K(s - 1)");
        says("yes", "q <=? 3/4");
        says(OPEN, "q <=? 7/10");
        rejected("q is not 1", "q = 1");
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

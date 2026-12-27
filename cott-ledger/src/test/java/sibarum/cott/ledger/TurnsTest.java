package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.Test;

class TurnsTest {

    private final Calculator c = new Calculator();

    private void says(String expected, String line) {
        assertEquals(expected, c.enter(line), line);
    }

    @Test
    void aQuarterTurn() {
        says("(-1)^(1/2)", "(-1)^(1/2)");
        says("different", "(-1)^(1/2) =? 1");
        says("-1", "((-1)^(1/2))^2");
        says("(-1)^(3/2)", "((-1)^(1/2))^3");
        // The lines of i fit a quarter turn either way, so it has to be said which.
        c.enter("i^2 = -1");
        says("not settled: they can be the same or different", "i =? (-1)^(1/2)");
        c.enter("i = (-1)^(1/2)");
        says("same", "i =? (-1)^(1/2)");
    }

    @Test
    void wholeTurnsChangeNothing() {
        says("1", "((-1)^(1/2))^4");
        says("(-1)^(1/2)", "(-1)^(5/2)");
        says("-1", "(-1)^3");
        says("same", "(-1)^(5/2) =? (-1)^(1/2)");
        // How a number was come by does not matter, only where it is.
        says("1", "((-1)^2)^(1/2)");
        says("3", "((-3)^2)^(1/2)");
        says("same", "(-1)^(3/2) =? -(-1)^(1/2)");
        says("same", "((-1)^3)^(1/2) =? (-1)^(1/2)");
        says("", "x = -3");
        says("3", "(x^2)^(1/2)");
    }

    @Test
    void onesDoNotTurn() {
        for (String one : new String[] {"1", "1*1", "1^2", "1^(1/4)", "1^(-3)", "1^0", "1/1^2", "(1^2)^(1/4)", "1^(1/3)*1^5"}) {
            says("1", one);
            says("same", one + " =? 1");
            says("3", "3*(" + one + ")");
            says("(-1)^(1/2)", "(-1)^(1/2)*(" + one + ")");
        }
    }

    @Test
    void whatHasNotTurnedStaysAsItWas() {
        says("2", "4^(1/2)");
        says("1/2  ~  0.5", "(1/4)^(1/2)");
        says("1", "(4 - 3)^(1/4)");
        says("2*2^(1/2)  ~  2.82842712474...", "8^(1/2)");
    }

    @Test
    void magnitudeAndTurn() {
        says("3*(-1)^(1/2)", "3*(-1)^(1/2)");
        says("2*(-1)^(1/2)", "(-4)^(1/2)");
        says("2^(1/2)*(-1)^(1/4)", "2^(1/2)*(-1)^(1/4)");
        says("(-1)^(3/2)", "1/(-1)^(1/2)");
        says("(-1)^(3/2)", "-(-1)^(1/2)");
        says("same", "((-1)^(1/4))^2 =? (-1)^(1/2)");
        says("2", "(1 + (-1)^(1/2))*(1 - (-1)^(1/2))");
        says("", "q = (-1)^(1/2)");
        says("-4 + 3 q", "(3 + 4 q) q");
    }

    /** Parts of a turn add up to numbers that nothing but where they are tells apart from others. */
    @Test
    void sumsOfTurns() {
        says("1", "(-1)^(1/3) + (-1)^(-1/3)");
        says("2^(1/2)  ~  1.41421356237...", "(-1)^(1/4) + (-1)^(-1/4)");
        says("(-1 + 5^(1/2))/2  ~  0.618033988749...", "(-1)^(2/5) + (-1)^(-2/5)");
        says("same", "(1 + 3^(1/2) (-1)^(1/2))/2 =? (-1)^(1/3)");
        says("different", "(1 - 3^(1/2) (-1)^(1/2))/2 =? (-1)^(1/3)");
    }

    /** {@code (-1)^h} says what {@code h} is, but for whole turns. */
    @Test
    void howFarItTurned() {
        for (String[] of : new String[][] {{"(-1)^(1/3)", "1/3  ~  0.333333333333..."}, {"-1", "1"}, {"1", "0"}, {"-(-1)^(1/2)", "3/2  ~  1.5"}}) {
            says("", ":clear");
            says("", "(-1)^h = " + of[0]);
            says("h", "h");
            says("", "0 <= h < 2");
            says(of[1], "h");
        }
        says("", ":clear");
        says("", "(-1)^a = (-1)^b");
        says("0", "(a - b) % 2");
    }

    @Test
    void slopes() {
        String[][] all = {{"0", "0"}, {"1", "1/4  ~  0.25"}, {"-1", "3/4  ~  0.75"}, {"3^(1/2)", "1/3  ~  0.333333333333..."}, {"4/3", "h  ~  0.295167235300..."},
                {"-1/2", "h  ~  0.852416382349..."}};
        for (String[] of : all) {
            says("", ":clear");
            says("", "$Slope(" + of[0] + ")");
            says(of[1], "h");
        }
        String[][] back = {{"1/3", "3^(1/2)  ~  1.73205080756..."}, {"1/6", "3^(1/2)/3  ~  0.577350269189..."}, {"1/8", "-1 + 2^(1/2)  ~  0.414213562373..."},
                {"2/3", "-3^(1/2)  ~  -1.73205080756..."}, {"3/4", "-1"}};
        for (String[] of : back) {
            says("", ":clear");
            says("", "$Slope(m, " + of[0] + ")");
            says(of[1], "m");
        }
    }

    @Test
    void sizeAndTurn() {
        String[][] all = {{"1, 1", "2^(1/2)  ~  1.41421356237...", "1/4  ~  0.25"}, {"3, 4", "5", "h  ~  0.295167235300..."}, {"3, -4", "5", "h  ~  1.70483276469..."},
                {"-3, 0", "3", "1"}, {"0, -2", "2", "3/2  ~  1.5"}, {"-1, 3^(1/2)", "2", "2/3  ~  0.666666666666..."}, {"0, 0", "0", "h"}};
        for (String[] of : all) {
            says("", ":clear");
            says("", "$Polar(" + of[0] + ")");
            says(of[1], "r");
            says(of[2], "h");
        }
        says("", ":clear");
        says("", "$Polar(3, 4)");
        says("different", "h =? 1/4");
        says("yes", "1/4 <? h, h <? 1/3");
        assertTrue(c.enter("h > 1/2").startsWith(Calculator.REJECTED));
    }

    /** The turn found by doubling is also the area under {@code 1/(1 + x^2)} up to the slope, over four times that up to 1. */
    @Test
    void agreesWithAreas() {
        says("", "$Turn(h, m): $Calculus(), r (1 + x^2) = 1, (1 + x^2) r = 1, r x = x r, u x = u, u v = 1, w x = m w, w v = 1, a = u J r v, b = w J r v, h = b/(4a)");
        for (String[] of : new String[][] {{"4/3", "h  ~  0.295167235300..."}, {"1/2", "h  ~  0.147583617650..."}, {"1", "1/4  ~  0.25"}, {"-1", "-1/4  ~  -0.25"}, {"0", "0"}}) {
            c.enter("$Turn(h, " + of[0] + ")");
            says(of[1], "h");
            says("took back $Turn(h, " + of[0] + ")", ":undo");
        }
        says("", "$Slope(1/2, h)");
        says("h  ~  0.147583617650...", "h");
    }

    /** Products and powers of quarter turns, against what the values say. */
    @Test
    void agreesWithTheValues() {
        Random random = new Random(1);
        int both = 0;
        for (int round = 0; round < 300; round++) {
            Ledger l = new Ledger();
            Turns turns = new Turns(l);
            // One quarter turn for all, as two that are written apart could be each other's opposites.
            int quarter = turns.power(l.whole(-1), l.divide(l.whole(1), l.whole(2)));
            int a = made(l, turns, quarter, random, 3);
            int b = made(l, turns, quarter, random, 3);
            Optional<Boolean> said = turns.same(a, b);
            Answer<Boolean> values = new Ordinary(l).same(a, b);
            if (said.isPresent() && values.isSettled()) {
                both++;
                assertEquals(values.possible().iterator().next(), said.get(), "round " + round);
            }
        }
        assertTrue(both > 150, "only " + both);
    }

    private static int made(Ledger l, Turns turns, int quarter, Random random, int depth) {
        if (depth == 0 || random.nextInt(4) == 0) {
            return random.nextBoolean() ? quarter : l.whole(random.nextBoolean() ? -1 : 1 + random.nextInt(2));
        }
        int a = made(l, turns, quarter, random, depth - 1);
        return switch (random.nextInt(3)) {
            case 0 -> l.multiply(a, made(l, turns, quarter, random, depth - 1));
            case 1 -> l.divide(a, made(l, turns, quarter, random, depth - 1));
            default -> turns.power(a, l.whole(1 + random.nextInt(4)));
        };
    }

    /** {@code (x^n)^(1/n)} is the one that has turned least of all that have the same {@code n}th power, and {@code x} only if that is it. */
    @Test
    void aRootHasTurnedLeast() {
        for (int bottom = 1; bottom <= 5; bottom++) {
            // From more than -1 half turn to 1.
            for (int top = 1 - bottom; top <= bottom; top++) {
                for (int n = 2; n <= 4; n++) {
                    // For n x, the shortest way round, in parts of the bottom.
                    int turned = Math.floorMod(n * top + bottom - 1, 2 * bottom) - bottom + 1;
                    String x = "3*(-1)^(" + top + "/" + bottom + ")";
                    String root = "3*(-1)^(" + turned + "/" + bottom * n + ")";
                    says("same", "((" + x + ")^" + n + ")^(1/" + n + ") =? " + root);
                    says(turned == n * top ? "same" : "different", "((" + x + ")^" + n + ")^(1/" + n + ") =? " + x);
                }
            }
        }
    }

    /** The steady way through 1, -1, 1, ..., with i after the first half step. */
    @Test
    void theCircle() {
        c.enter("i = (-1)^(1/2)");
        String[][] all = {{"-1", "-1"}, {"-1/2", "-i"}, {"0", "1"}, {"1/2", "i"}, {"1", "-1"}, {"3/2", "-i"}, {"2", "1"}};
        for (String[] of : all) {
            says("same", "(-1)^(" + of[0] + ") =? " + of[1]);
        }
    }

    /** Two numbers are not the same, and no unknown is to blame for it. */
    @Test
    void numbersThatDiffer() {
        String[][] all = {{"2^(1/2) = 3"}, {"x = 2^(1/2)", "x = 3"}, {"x * x = y", "y = 2", "x = -2^(1/2)", "x = y^(1/2)"}, {"(-1)^(1/3) = (-1)^(1/2)"},
                {"$Polar(1, 1)", "h = 1/3"}, {"$Polar(3, 4)", "h = 1/4"}, {"$Slope(4/3), h = 1/4"}, {"2^(1/2) + 3^(1/2) = 10^(1/2)"}};
        for (String[] lines : all) {
            says("", ":clear");
            for (int k = 0; k < lines.length - 1; k++) {
                says("", lines[k]);
            }
            String last = lines[lines.length - 1];
            assertTrue(c.enter(last).startsWith(Calculator.REJECTED), last);
        }
        says("", ":clear");
        for (String line : new String[] {"8^(1/2) = 2*2^(1/2)", "$Slope(1), h = 1/4", "x * x = y", "x = y^(1/2)", "y = 2"}) {
            says("", line);
        }
        says("2^(1/2)  ~  1.41421356237...", "x");
    }
}

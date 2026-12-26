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
    void aQuarterTurnInThreeWays() {
        says("1^(1/4)", "1^(1/4)");
        says("1^(1/4)", "(-1)^(1/2)");
        says("same", "1^(1/4) =? (-1)^(1/2)");
        says("different", "1^(1/4) =? 1");
        says("-1", "(1^(1/4))^2");
        says("1^(3/4)", "(1^(1/4))^3");
        says("-1", "1^(1/2)");
        // The lines of i fit a quarter turn either way, so it has to be said which.
        c.enter("i^2 = -1");
        says("not settled: they can be the same or different", "i =? 1^(1/4)");
        c.enter("i = 1^(1/4)");
        says("same", "i =? (-1)^(1/2)");
    }

    @Test
    void aWholeTurnIsNotNoTurn() {
        says("1", "1");
        says("1^1  ~  1", "(1^(1/4))^4");
        says("1^(5/4)", "1^(5/4)");
        says("1^(3/2)  ~  -1", "1^(3/2)");
        says("same", "1^(5/4) =? 1^(1/4)");
        // What a power did, a root undoes.
        says("-1", "(1^2)^(1/4)");
        says("-1", "((-1)*(-1))^(1/2)");
        says("-3*1  ~  -3", "((-3)^2)^(1/2)");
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
        says("3*1^(1/4)", "3*1^(1/4)");
        says("2*1^(1/4)", "(-4)^(1/2)");
        says("2^(1/2)*1^(1/8)", "2^(1/2)*1^(1/8)");
        says("1^(-1/4)", "1/1^(1/4)");
        says("1^(3/4)", "-1^(1/4)");
        says("same", "(1^(1/8))^2 =? 1^(1/4)");
        says("2", "(1 + 1^(1/4))*(1 - 1^(1/4))");
        says("", "q = 1^(1/4)");
        says("-4 + 3 q", "(3 + 4 q) q");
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
            int quarter = turns.power(l.whole(1), l.divide(l.whole(1), l.whole(4)));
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

    /** {@code (x^n)^(1/n)} is {@code x}, with every turn it had. */
    @Test
    void aRootUndoesAPower() {
        for (int top = -9; top <= 9; top++) {
            for (int bottom = 2; bottom <= 5; bottom++) {
                // Whole turns that no part was ever taken of are shown by their ones, as 1^2 is.
                for (int n = 2; n <= 4 && top % bottom != 0; n++) {
                    String x = "3*1^(" + top + "/" + bottom + ")";
                    assertEquals(c.enter(x).replace("-3*1  ~  -3", "-3"), c.enter("((" + x + ")^" + n + ")^(1/" + n + ")").replace("-3*1  ~  -3", "-3"), x + ", " + n);
                }
            }
        }
    }
}

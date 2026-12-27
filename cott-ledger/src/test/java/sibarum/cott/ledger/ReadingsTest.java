package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Every value exactly, and as a decimal unless it is a plain whole number. */
class ReadingsTest {

    private final Ledger l = new Ledger();
    private final Map<String, Integer> names = new HashMap<>();
    private final Readings readings = new Readings(l,
            id -> names.entrySet().stream().filter(e -> e.getValue() == id).map(Map.Entry::getKey).findFirst().orElse("#" + id));

    /** Writes an expression to a ledger, one entry for each step from left to right. */
    private static final class Writer {
        private final Ledger l;
        private final Map<String, Integer> names;
        private final String text;
        private int at;

        Writer(Ledger l, Map<String, Integer> names, String text) {
            this.l = l;
            this.names = names;
            this.text = text.replace(" ", "");
        }

        int all() {
            int out = sum();
            assertEquals(text.length(), at, text);
            return out;
        }

        private boolean next(char c) {
            boolean there = at < text.length() && text.charAt(at) == c;
            at += there ? 1 : 0;
            return there;
        }

        private int sum() {
            int out = product();
            while (true) {
                if (next('+')) {
                    out = l.add(out, product());
                } else if (next('-')) {
                    out = l.subtract(out, product());
                } else {
                    return out;
                }
            }
        }

        private int product() {
            int out = power();
            while (true) {
                if (next('*')) {
                    out = l.multiply(out, power());
                } else if (next('/')) {
                    out = l.divide(out, power());
                } else {
                    return out;
                }
            }
        }

        private int power() {
            int base = one();
            return next('^') ? l.power(base, one()) : base;
        }

        private int one() {
            if (next('(')) {
                int out = sum();
                assertTrue(next(')'), text);
                return out;
            }
            int from = at;
            if (next('-') && !Character.isDigit(text.charAt(at))) {
                throw new IllegalArgumentException(text);
            }
            while (at < text.length() && Character.isLetterOrDigit(text.charAt(at))) {
                at++;
            }
            String word = text.substring(from, at);
            return Character.isLetter(word.charAt(0)) ? names.computeIfAbsent(word, _ -> l.unknown()) : l.whole(new BigInteger(word));
        }
    }

    private int write(String text) {
        return new Writer(l, names, text).all();
    }

    private void say(String left, String right) {
        l.equate(write(left), write(right));
    }

    private void reads(String expected, String text) {
        assertEquals(expected, readings.show(write(text)), text);
    }

    @Test
    void wholeNumbersHaveOneReading() {
        reads("5", "2 + 3");
        reads("0", "0");
        reads("0", "1 - 1");
        reads("0", "0 - 0");
        reads("1", "1/1");
        reads("1", "0^0");
        reads("-3", "2 - 5");
        reads("4", "12/3");
        assertNull(readings.read(write("2 + 3")).possible().iterator().next().about());
    }

    @Test
    void fractions() {
        reads("1/2  ~  0.5", "1/2");
        reads("1/2  ~  0.5", "3/6");
        reads("1/3  ~  0.333333333333...", "1/3");
        reads("-2/3  ~  -0.666666666666...", "-2/3");
        reads("100000000001/2  ~  50000000000.5", "100000000001/2");
    }

    @Test
    void whatCancelledIsWritten() {
        reads("5 - 5  ~  0", "5 - 5");
        reads("0 + 0  ~  0", "0 + 0");
        reads("0 + 0  ~  0", "2 - 2");
        reads("2*0  ~  0", "2*0");
        reads("-3 + 3  ~  0", "-3 + 3");
        reads("5 + (3 - 3)  ~  5", "3 - 3 + 5");
        reads("5 - 0  ~  5", "5 - 0");
        reads("0^2  ~  0", "0*0");
        reads("0^2  ~  0", "1*1 - 1");
        reads("0^(1/2)  ~  0", "1 - 1*1");
        // How many ones were counted is not shown.
        reads("6", "2*3");
        reads("1", "1*1");
        reads("5", "5*1*1*1*1*1");
        reads("1", "1/1^2");
        reads("7", "1 + 2*3");
        reads("5*0  ~  0", "5*1*0");
        // Above a zero there is no number at all.
        reads("1/0", "1/0");
        reads("5/7/0", "5/(7 - 7)");
        reads("1/0 - 1/0  ~  0", "5/0 - 5/0");
        reads("nothing fits", "1/(1/0 - 1/0)");
        assertNotNull(readings.read(write("(1/0 - 1/0)/(1/0 - 1/0)")).unsettled());
    }

    @Test
    void quotientsThatNeverEndStay() {
        reads("1/(1 + 0)  ~  1", "1/(1 + 0)");
        reads("1", "1/(1 + 0)*(1 + 0)");
        reads("1 + 0  ~  1", "1/(1/(1 + 0))");
        reads("1 + 0  ~  1", "(1 + 0)*(1 + 0)/(1 + 0)");
        reads("3/(2 + 0)  ~  1.5", "3/(2 + 0)");
        reads("1/(1 + 0) + 1  ~  2", "1/(1 + 0) + 1");
        reads("0/(1 + 0)  ~  0", "0/(1 + 0)");
        reads("1/(0 + 0^2)", "1/(0 + 0*0)");
    }

    @Test
    void roots() {
        reads("2^(1/2)  ~  1.41421356237...", "2^(1/2)");
        reads("2*2^(1/2)  ~  2.82842712474...", "8^(1/2)");
        reads("2", "4^(1/2)");
        reads("2", "2^(1/2)*2^(1/2)");
        reads("6^(1/2)  ~  2.44948974278...", "2^(1/2)*3^(1/2)");
        reads("2^(1/2)/2  ~  0.707106781186...", "1/2^(1/2)");
        reads("-1 + 2^(1/2)  ~  0.414213562373...", "1/(1 + 2^(1/2))");
        reads("2^(1/3)  ~  1.25992104989...", "2^(1/3)");
        reads("2^(1/2) + 3^(1/2)  ~  3.14626436994...", "2^(1/2) + 3^(1/2)");
        reads("(1 + 2^(1/2))^(1/2)  ~  1.55377397403...", "(1 + 2^(1/2))^(1/2)");
        reads("2^(1/1000000)", "2^(1/1000000)");
        reads("(-1)^(1/2)", "(-1)^(1/2)");
        reads("-1", "(-1)^(1/2)*(-1)^(1/2)");
        // Zeros are kept beside them, by keeping what was written.
        reads("2^(1/2) + 0  ~  1.41421356237...", "2^(1/2) + 0");
        reads("2^(1/2) - 2^(1/2)  ~  0", "2^(1/2) - 2^(1/2)");
        reads("3^(5 - 5)  ~  1", "3^(5 - 5)");
    }

    @Test
    void unknowns() {
        say("x*x", "2");
        reads("2^(1/2)  ~  1.41421356237... or -2^(1/2)  ~  -1.41421356237...", "x");
        reads("2", "x*x");
        reads("1 + 2^(1/2)  ~  2.41421356237... or 1 - 2^(1/2)  ~  -0.414213562373...", "x + 1");
        reads("x - x  ~  0", "x - x");
        say("i^2", "-1");
        reads("(-1)^(1/2) or -(-1)^(1/2)", "i");
        reads("-1", "i*i");
        // An unknown that is only said to be something remembers what that does.
        say("y", "5 - 5");
        reads("5 - 5  ~  0", "y");
        reads("5 + (5 - 5)  ~  5", "y + 5");
        // One that nothing is said of is its name.
        reads("z", "z");
        reads("z + 5", "z + (2 + 3)");
        say("a", "2 - b");
        reads("4", "(a + b)^2");
        say("w^5", "w + 1");
        reads("root of x^5 - x - 1  ~  1.16730397826... or root of x^5 - x - 1", "w");
        say("c", "5");
        say("c", "6");
        reads("nothing fits", "c");
        reads("nothing fits", "c + 1");
    }

    @Test
    void pairsAndLoops() {
        Ledger.Pair golden = l.open(l.whole(1), l.whole(-1));
        String both = "(1 + 5^(1/2))/2  ~  1.61803398874... or (1 - 5^(1/2))/2  ~  -0.618033988749...";
        assertEquals(both, readings.show(golden.first()));
        int x = l.unknown();
        l.define(x, l.add(l.whole(1), l.divide(l.whole(1), x)));
        assertEquals(both, readings.show(x));
        new Reals(l).settle(golden.first(), Order.of(1), golden.second());
        assertEquals("(1 + 5^(1/2))/2  ~  1.61803398874...", readings.show(golden.first()));
        assertEquals("(1 - 5^(1/2))/2  ~  -0.618033988749...", readings.show(golden.second()));
        assertEquals("1", readings.show(l.add(golden.first(), golden.second())));
        int drift = l.unknown();
        l.define(drift, l.add(drift, l.whole(1)));
        assertEquals("nothing fits", readings.show(drift));
    }

    /** {@code -x} is put as {@code 0 - x}, and nobody wrote that 0. */
    @Test
    void aSignIsNotAZero() {
        int sign = l.whole(0);
        int five = write("5");
        int cancelled = write("5 - 5");
        int root = write("2^(1/2)");
        int x = write("x");
        assertEquals("-5 + 0  ~  -5", readings.show(l.subtract(sign, five)));
        Readings signed = new Readings(l, _ -> "x", Set.of(sign));
        assertEquals("-5", signed.show(l.subtract(sign, five)));
        assertEquals("-5 + 5  ~  0", signed.show(l.subtract(sign, cancelled)));
        assertEquals("-2^(1/2)  ~  -1.41421356237...", signed.show(l.subtract(sign, root)));
        assertEquals("-x", signed.show(l.subtract(sign, x)));
        assertEquals("5 - 0  ~  5", signed.show(l.subtract(five, l.whole(0))));
        assertTrue(signed.isPlain(l.subtract(sign, x)) && !signed.isPlain(l.add(x, l.whole(0))));
    }

    @Test
    void powersTooLongToWriteStay() {
        String shown = readings.show(write("((2^256)^256)^256"));
        assertTrue(shown.matches("\\(\\d{78}\\^256\\)\\^256  ~  \\d\\.\\d{11}\\.\\.\\.\\*10\\^5050445"), shown);
        // 3^-100 is about 1.94*10^-48.
        assertTrue(readings.show(write("1/3^100")).endsWith("  ~  1.94032521748...*10^-48"), readings.show(write("1/3^100")));
    }

    /** What is written, written to a ledger, is written the same and remembers the same but for its ones. Equal memories are written the same. */
    @Test
    void theExactReadingIsTheValue() {
        Random random = new Random(5);
        int remembered = 0;
        int endless = 0;
        Map<String, Memory> seen = new HashMap<>();
        for (int round = 0; round < 1500; round++) {
            Ledger book = new Ledger();
            for (int n = -1; n < 4; n++) {
                book.whole(n);
            }
            for (int k = 0; k < 7; k++) {
                int a = random.nextInt(book.size());
                int b = random.nextInt(book.size());
                switch (random.nextInt(4)) {
                    case 0 -> book.add(a, b);
                    case 1 -> book.subtract(a, b);
                    case 2 -> book.multiply(a, b);
                    default -> book.divide(a, b);
                }
            }
            Readings read = new Readings(book);
            Residues kept = new Residues(book);
            for (int id = 5; id < book.size(); id++) {
                Answer<Readings.Reading> r = read.read(id);
                Answer<Memory> m = kept.read(id);
                if (m.nothingFits()) {
                    assertTrue(r.nothingFits(), "#" + id);
                }
                if (!r.isSettled()) {
                    assertTrue(!m.isSettled());
                    continue;
                }
                String exact = r.possible().iterator().next().exact();
                Ledger again = new Ledger();
                int back = new Writer(again, new HashMap<>(), exact).all();
                assertEquals(r, new Readings(again).read(back), exact);
                if (m.isSettled()) {
                    Memory was = m.possible().iterator().next();
                    Memory shown = was.withoutOnes();
                    if (was.levels().keySet().stream().allMatch(n -> n.den().equals(BigInteger.ONE))) {
                        assertEquals(was.withoutOnes(), new Residues(again).read(back).possible().iterator().next().withoutOnes(), exact);
                    }
                    Memory before = seen.putIfAbsent(exact, shown);
                    assertTrue(before == null || before.equals(shown), exact);
                    remembered++;
                } else {
                    endless++;
                }
            }
        }
        assertEquals(seen.size(), Set.copyOf(seen.values()).size());
        assertTrue(remembered > 5000 && endless > 100, remembered + " and " + endless);
    }

    /** Decimals of random roots against ordinary floating point. */
    @Test
    void decimalsAreRight() {
        Random random = new Random(6);
        for (int round = 0; round < 500; round++) {
            int a = 1 + random.nextInt(50);
            int b = 1 + random.nextInt(50);
            int c = 1 + random.nextInt(9);
            int n = 2 + random.nextInt(4);
            String text = "(" + a + "^(1/2) + " + b + "^(1/" + n + "))/" + c;
            Readings.Reading r = readings.read(write(text)).possible().iterator().next();
            double about = (Math.sqrt(a) + Math.pow(b, 1.0 / n)) / c;
            String shown = r.about() == null ? r.exact() : r.about().replace("...", "");
            assertEquals(about, Double.parseDouble(shown), 1e-9 * about, text);
        }
        assertEquals(List.of(), l.equations());
    }
}

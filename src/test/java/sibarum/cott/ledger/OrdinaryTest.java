package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Laws for ordinary values only, and unknowns that need no definition. */
class OrdinaryTest {

    private final Ledger l = new Ledger();
    private final Map<Integer, String> names = new HashMap<>();
    private final Ordinary reading = new Ordinary(l, names::get);
    private final int zero = l.whole(0);
    private final int one = l.whole(1);
    private final int two = l.whole(2);
    private final int x = unknown("x");
    private final int y = unknown("y");
    private final int z = unknown("z");

    private int unknown(String name) {
        int id = l.unknown();
        names.put(id, name);
        return id;
    }

    private void same(int a, int b, String... when) {
        assertEquals(Answer.of(Set.of(true)), reading.same(a, b), () -> reading.read(a) + " against " + reading.read(b));
        assertEquals(List.of(when), reading.when(a, b));
    }

    private void differ(int a, int b) {
        assertEquals(Answer.of(Set.of(false)), reading.same(a, b), () -> reading.read(a) + " against " + reading.read(b));
    }

    private void either(int a, int b) {
        assertEquals(Answer.of(Set.of(true, false)), reading.same(a, b));
    }

    private void reads(String expected, int id) {
        assertEquals(expected, reading.read(id).toString());
    }

    private int square(int a) {
        return l.power(a, two);
    }

    @Test
    void whatNoLineBearsOnStaysAsTyped() {
        reads("(x + y)^2", square(l.add(x, y)));
        reads("x", x);
        reads("x + 5", l.add(l.add(x, two), l.whole(3)));
        reads("x + x", l.add(x, x));
        reads("0", l.subtract(x, x));
        either(x, y);
        differ(x, l.add(x, one));
    }

    @Test
    void lawsWithoutValues() {
        l.equate(x, l.subtract(two, y));
        reads("4", square(l.add(x, y)));
        reads("4", square(l.add(y, x)));
        reads("4", l.add(l.add(square(x), l.multiply(l.multiply(two, x), y)), square(y)));
        reads("2 - y", x);
        reads("2 - x", y);
    }

    @Test
    void anyOfThemInTermsOfTheOthers() {
        l.equate(l.add(x, y), z);
        reads("z - y", x);
        reads("x + y", z);
        reads("z^2", square(l.add(x, y)));
        int p = unknown("p");
        int q = unknown("q");
        l.equate(l.multiply(p, q), z);
        assertEquals(List.of("q is not 0"), reading.read(p).when());
    }

    @Test
    void dividingByWhatMayBeZeroIsACondition() {
        reads("1, if x is not 0", l.divide(x, x));
        int turned = l.divide(one, x);
        reads("1", l.multiply(turned, x));
        reads("1, if x is not 0", l.multiply(x, turned));
        same(l.multiply(x, turned), one, "x is not 0");
        same(l.multiply(turned, x), one);
    }

    @Test
    void theConditionFails() {
        int turned = l.divide(one, x);
        int regrouped = l.multiply(x, turned);
        same(regrouped, one, "x is not 0");
        l.equate(l.multiply(two, x), zero);
        reads("0", x);
        assertFalse(reading.isOrdinary(turned));
        differ(regrouped, one);
        same(l.multiply(turned, x), one);
        assertEquals(Ordinary.Kind.UNSETTLED, reading.read(l.divide(x, x)).kind());
    }

    @Test
    void oneOverZeroIsNew() {
        int omega = l.divide(one, zero);
        reads("1/0 (not an ordinary value)", omega);
        same(l.multiply(omega, zero), one);
        differ(l.multiply(zero, omega), one);
        same(l.divide(one, zero), omega);
        same(l.multiply(omega, l.multiply(two, zero)), one);
        same(l.multiply(two, l.multiply(omega, zero)), two);
        int regrouped = l.multiply(l.multiply(omega, two), zero);
        differ(regrouped, one);
        differ(regrouped, two);
        // The laws still hold inside, and once the lines bring it back.
        same(l.multiply(omega, l.add(x, y)), l.multiply(omega, l.add(y, x)));
        differ(l.add(omega, one), l.add(one, omega));
        assertFalse(reading.isOrdinary(l.add(omega, one)));
        assertTrue(reading.isOrdinary(l.add(l.multiply(omega, zero), one)));
        assertNull(reading.clash());
    }

    @Test
    void namesForSomethingNew() {
        l.equate(x, l.subtract(two, y));
        int asWritten = square(l.add(x, y));
        int swapped = square(l.add(y, x));
        same(asWritten, swapped);
        l.equate(y, l.divide(one, zero));
        assertFalse(reading.isOrdinary(y));
        assertFalse(reading.isOrdinary(x));
        reads("4", asWritten);
        assertFalse(reading.isOrdinary(swapped));
        assertTrue(reading.isOrdinary(z));
    }

    @Test
    void namesAreNewByAnyLine() {
        l.equate(l.multiply(x, zero), one);
        assertFalse(reading.isOrdinary(x));
        assertNull(reading.clash());
        l.equate(x, l.whole(5));
        assertNotNull(reading.clash());
    }

    @Test
    void noOrdinaryValueFits() {
        l.equate(x, l.add(x, one));
        l.equate(y, l.whole(3));
        assertFalse(reading.isOrdinary(x));
        assertNull(reading.clash());
        reads("9", square(y));
        same(l.add(x, one), x);
    }

    @Test
    void linesThatCannotBothHold() {
        l.equate(x, l.whole(5));
        assertNull(reading.clash());
        l.equate(x, l.whole(6));
        assertNotNull(reading.clash());
        assertTrue(reading.same(y, y).nothingFits());
    }

    @Test
    void zeroOverZeroCouldBeAnything() {
        int either = l.divide(zero, zero);
        reads("not settled: 0/0 could be anything", either);
        assertNotNull(reading.same(l.add(either, one), one).unsettled());
        l.equate(x, either);
        assertTrue(reading.isOrdinary(x));
        reads("x", x);
        // Two of them need not be the same one.
        assertNotNull(reading.same(l.divide(zero, zero), l.divide(zero, zero)).unsettled());
    }

    @Test
    void numbersThatFit() {
        l.equate(square(x), l.whole(4));
        reads("2 or -2", x);
        l.equate(square(y), two);
        reads("1.41421356237 or -1.41421356237, where y^2 = 2", y);
        reads("4", square(square(y)));
        int i = unknown("i");
        l.equate(i, l.divide(l.whole(-1), i));
        reads("i, where i^2 = -1 (no real number)", i);
        same(l.multiply(i, i), l.whole(-1));
        either(x, two);
        l.equate(square(l.subtract(z, two)), zero);
        reads("2", z);
        same(z, two);
    }

    @Test
    void severalLinesTogether() {
        l.equate(l.add(x, y), l.whole(3));
        l.equate(l.multiply(x, y), two);
        reads("2 or 1", x);
        reads("5", l.add(square(x), square(y)));
        l.equate(l.multiply(y, z), l.whole(6));
        l.equate(x, one);
        reads("3", z);
    }

    @Test
    void knownOnlyByItsPower() {
        l.equate(square(x), y);
        reads("x, where x^2 = y", x);
        reads("x^2", y);
    }

    @Test
    void roots() {
        int half = l.divide(one, two);
        reads("3", l.power(l.whole(9), half));
        int root = l.power(two, half);
        same(square(root), two);
        same(l.multiply(root, root), two);
        reads("1/8", l.power(two, l.whole(-3)));
        same(square(l.power(two, l.divide(l.whole(-1), two))), half);
        assertFalse(reading.isOrdinary(l.power(zero, l.whole(-1))));
        reads("x^y", l.power(x, y));
    }

    @Test
    void theInnerDivisionCounts() {
        // Cleared, it is x = 2 * x, but 0 divides by zero inside.
        l.equate(x, l.divide(one, l.divide(one, l.multiply(two, x))));
        assertFalse(reading.isOrdinary(x));
        assertNull(reading.clash());
    }

    @Test
    void pairsCloseAsOpened() {
        Ledger.Pair pair = l.open(l.whole(3), two);
        names.put(pair.first(), "a");
        names.put(pair.second(), "b");
        reads("2 or 1", pair.first());
        same(l.multiply(pair.second(), pair.first()), two);
    }

    /** Random books of every kind of line but opened pairs: none makes two different numbers one. */
    @Test
    void noBookCollapses() {
        Random random = new Random(3);
        int settled = 0;
        for (int round = 0; round < 400; round++) {
            Ledger book = book(random, 3, 10);
            for (int id = 0; id < book.size(); id++) {
                if (book.entry(id) instanceof Entry.Unknown) {
                    book.define(id, random.nextInt(book.size()));
                }
            }
            Ordinary read = new Ordinary(book);
            assertNull(read.clash(), "round " + round + ": " + read.clash());
            for (int id = 0; id < book.size(); id++) {
                settled += read.read(id).kind() == Ordinary.Kind.UNSETTLED ? 0 : 1;
            }
        }
        assertTrue(settled > 3000, "only " + settled);
    }

    /** Books in which an unknown gives its value to something new, and then cancels, so that it is hard to see what was not ordinary. */
    @Test
    void whatCancelledIsStillToBlame() {
        for (int seed : new int[] {24192, 15234, 11728, 25824, 25348, 21982, 42524}) {
            Random random = new Random(seed);
            Ledger book = book(random, 3, 10);
            for (int id = 0; id < book.size(); id++) {
                if (book.entry(id) instanceof Entry.Unknown) {
                    book.define(id, random.nextInt(book.size()));
                }
            }
            assertNull(new Ordinary(book).clash(), "seed " + seed);
        }
    }

    @Test
    void sidesInsideAnyPowerCount() {
        assertEquals(List.of("x is not 0"), reading.when(l.power(l.divide(one, x), y)));
    }

    /** Where every entry has a value in numbers, with lines that those numbers do keep, no answer goes against them. */
    @Test
    void agreesWithNumbers() {
        Random random = new Random(7);
        int told = 0;
        for (int round = 0; round < 400; round++) {
            Ledger book = book(random, 3, 10);
            Map<Integer, Rational> given = new HashMap<>();
            for (int id = 0; id < book.size(); id++) {
                if (book.entry(id) instanceof Entry.Unknown) {
                    given.put(id, Rational.of(random.nextInt(7) - 3));
                }
            }
            List<Rational> at = new ArrayList<>();
            for (int id = 0; id < book.size(); id++) {
                at.add(number(book.entry(id), id, at, given));
            }
            for (int k = 0; k < 40 && book.equations().size() < 3; k++) {
                int a = random.nextInt(book.size());
                int b = random.nextInt(book.size());
                if (a != b && at.get(a) != null && at.get(a).equals(at.get(b)) && !(book.entry(a) instanceof Entry.Whole)) {
                    book.equate(a, b);
                }
            }
            // Every other book also says that some of them differ.
            for (int k = 0; k < 40 && round % 2 == 1 && book.differences().size() < 3; k++) {
                int a = random.nextInt(book.size());
                int b = random.nextInt(book.size());
                if (at.get(a) != null && at.get(b) != null && !at.get(a).equals(at.get(b))) {
                    book.differ(a, b);
                }
            }
            Ordinary read = new Ordinary(book);
            assertNull(read.clash(), "round " + round);
            for (int a = 0; a < book.size(); a++) {
                for (int b = 0; b < a; b++) {
                    if (at.get(a) == null || at.get(b) == null) {
                        continue;
                    }
                    Answer<Boolean> same = read.same(a, b);
                    if (same.isSettled() && read.isOrdinary(a) && read.isOrdinary(b)) {
                        told++;
                        assertEquals(Set.of(at.get(a).equals(at.get(b))), same.possible(), "round " + round + ": #" + a + " = "
                                + read.read(a) + " against #" + b + " = " + read.read(b) + " with " + given);
                    }
                }
            }
        }
        assertTrue(told > 5000, "only " + told);
    }

    @Test
    void dividingAndPuttingBackSaysNothing() {
        l.equate(y, l.multiply(l.divide(x, zero), zero));
        same(l.add(x, z), l.add(z, y));
        assertTrue(reading.isOrdinary(x));
        assertFalse(reading.isOrdinary(l.divide(x, zero)));
    }

    @Test
    void whatDiffersCanBeDividedBy() {
        l.differ(x, zero);
        same(l.divide(x, x), one);
        differ(x, zero);
        reads("x", x);
        either(x, two);
        // Neither side of a product that is not zero is.
        l.differ(l.multiply(y, z), zero);
        differ(y, zero);
        same(l.divide(y, l.multiply(y, z)), l.divide(one, z));
        l.equate(square(x), l.multiply(two, x));
        reads("2", x);
    }

    @Test
    void whatNoNumberFitsForWantOfOneMore() {
        l.equate(square(x), l.whole(4));
        l.differ(x, two);
        reads("-2", x);
        l.differ(x, l.whole(-2));
        assertEquals(Ordinary.Kind.ORDERED, reading.read(x).kind());
        assertNull(reading.clash());
        same(l.multiply(l.subtract(x, two), l.add(x, two)), zero);
        differ(x, two);
    }

    @Test
    void orderMattersIfSaidSo() {
        l.differ(l.multiply(x, y), l.multiply(y, x));
        differ(l.multiply(x, y), l.multiply(y, x));
        same(l.multiply(x, z), l.multiply(z, x));
        same(l.multiply(l.multiply(x, y), x), l.multiply(x, l.multiply(y, x)));
        // That of + is not given up by itself.
        int xz = l.add(x, z);
        int zx = l.add(z, x);
        l.differ(xz, zx);
        differ(xz, zx);
        assertEquals(Ordinary.Kind.NEW, reading.read(x).kind());
        assertNull(reading.clash());
    }

    @Test
    void onlyTheLinesCanMakeADifferenceClash() {
        l.differ(l.divide(x, x), one);
        assertNull(reading.clash());
        l.equate(y, z);
        assertNull(reading.clash());
        l.differ(z, y);
        assertNotNull(reading.clash());
        assertNotNull(new NoLaws(l).clash());
    }

    /** Random expressions in one new value whose square is a number, against pairs of numbers. */
    @Test
    void agreesWithDualAndSplitNumbers() {
        Random random = new Random(5);
        for (int square = 0; square < 2; square++) {
            int told = 0;
            int left = 0;
            for (int round = 0; round < 150; round++) {
                Ledger book = new Ledger();
                List<Rational[]> at = new ArrayList<>();
                book.unknown();
                at.add(two(0, 1));
                for (int k = -1; k < 4; k++) {
                    book.whole(k);
                    at.add(two(k, 0));
                }
                for (int k = 0; k < 14; k++) {
                    int a = random.nextInt(book.size());
                    int b = random.nextInt(book.size());
                    Rational[] p = at.get(a);
                    Rational[] q = at.get(b);
                    int op = random.nextInt(4);
                    int id = op == 0 ? book.add(a, b) : op == 1 ? book.subtract(a, b) : op == 2 ? book.multiply(a, b) : book.divide(a, b);
                    assertEquals(at.size(), id);
                    if (p == null || q == null) {
                        at.add(null);
                    } else if (op < 2) {
                        Rational sign = Rational.of(op == 0 ? 1 : -1);
                        at.add(new Rational[] {p[0].plus(q[0].times(sign)), p[1].plus(q[1].times(sign))});
                    } else if (op == 2) {
                        at.add(times(p, q, square));
                    } else {
                        Rational size = q[0].times(q[0]).minus(q[1].times(q[1]).times(Rational.of(square)));
                        at.add(size.isZero() ? null
                                : times(p, new Rational[] {q[0].over(size), q[1].times(Rational.of(-1)).over(size)}, square));
                    }
                }
                int size = book.size();
                book.equate(book.multiply(0, 0), book.whole(square));
                book.differ(0, book.whole(square));
                book.differ(0, book.whole(-square));
                Ordinary read = new Ordinary(book);
                assertNull(read.clash(), "round " + round);
                for (int a = 0; a < size; a++) {
                    for (int b = 0; b < a; b++) {
                        if (at.get(a) != null && at.get(b) != null) {
                            Answer<Boolean> same = read.same(a, b);
                            if (same.isSettled()) {
                                told++;
                                assertEquals(Set.of(java.util.Arrays.equals(at.get(a), at.get(b))), same.possible(), "square " + square
                                        + ", round " + round + ": #" + a + " = " + read.read(a) + " against #" + b + " = " + read.read(b));
                            } else {
                                left++;
                            }
                        }
                    }
                }
            }
            assertTrue(told > 20 * left, told + " told and " + left + " left, square " + square);
        }
    }

    /** One over {@code a + b * j}, for random {@code a} and {@code b} in ordinary unknowns, against what it is known to be. */
    @Test
    void dividesByMixtures() {
        Random random = new Random(9);
        for (int square = -1; square < 2; square++) {
            for (int round = 0; round < 40; round++) {
                Ledger book = new Ledger();
                int j = book.unknown();
                int k = book.unknown();
                int s = book.whole(square);
                book.equate(book.multiply(j, j), s);
                if (square < 0) {
                    book.equate(book.multiply(k, k), s);
                    book.equate(book.multiply(j, k), book.subtract(book.whole(0), book.multiply(k, j)));
                } else {
                    book.differ(j, s);
                    book.differ(j, book.whole(-square));
                }
                List<Integer> made = new ArrayList<>(List.of(book.unknown(), book.unknown(), book.whole(1), book.whole(-2)));
                for (int n = 0; n < 5; n++) {
                    int p = made.get(random.nextInt(made.size()));
                    int q = made.get(random.nextInt(made.size()));
                    made.add(random.nextInt(3) == 0 ? book.multiply(p, q) : random.nextBoolean() ? book.add(p, q) : book.subtract(p, q));
                }
                int a = made.get(random.nextInt(made.size()));
                int b = made.get(random.nextInt(made.size()));
                int bj = book.multiply(b, j);
                int all = book.add(a, bj);
                int by = book.divide(book.whole(1), all);
                int size = book.subtract(book.multiply(a, a), book.multiply(book.multiply(b, b), s));
                int known = book.divide(book.subtract(a, bj), size);
                Ordinary read = new Ordinary(book);
                assertNull(read.clash());
                String where = "square " + square + ", round " + round + ": " + read.read(by) + " against " + read.read(known);
                if (read.same(size, book.whole(0)).equals(Answer.of(Set.of(true)))) {
                    assertEquals(Ordinary.Kind.NEW, read.read(by).kind(), where);
                } else {
                    assertEquals(Answer.of(Set.of(true)), read.same(by, known), where);
                    assertEquals(Answer.of(Set.of(true)), read.same(book.multiply(all, by), book.whole(1)), where);
                    assertEquals(Answer.of(Set.of(true)), read.same(book.multiply(by, all), book.whole(1)), where);
                }
            }
        }
    }

    private static Rational[] two(long a, long b) {
        return new Rational[] {Rational.of(a), Rational.of(b)};
    }

    private static Rational[] times(Rational[] p, Rational[] q, int square) {
        return new Rational[] {p[0].times(q[0]).plus(p[1].times(q[1]).times(Rational.of(square))),
            p[0].times(q[1]).plus(p[1].times(q[0]))};
    }

    /** Random expressions in {@code i}, {@code j} and {@code k}, against quaternions worked out by their four parts. */
    @Test
    void agreesWithQuaternions() {
        Random random = new Random(11);
        int told = 0;
        int left = 0;
        for (int round = 0; round < 60; round++) {
            Ledger book = new Ledger();
            List<Rational[]> at = new ArrayList<>();
            for (int k = 0; k < 3; k++) {
                book.unknown();
                at.add(new Rational[] {Rational.ZERO, Rational.ZERO, Rational.ZERO, Rational.ZERO});
                at.get(k)[k + 1] = Rational.ONE;
            }
            int minus = book.whole(-1);
            at.add(quaternion(-1));
            for (int k = 1; k < 4; k++) {
                book.whole(k);
                at.add(quaternion(k));
            }
            for (int k = 0; k < 12; k++) {
                int a = random.nextInt(book.size());
                int b = random.nextInt(book.size());
                Rational[] x = at.get(a);
                Rational[] y = at.get(b);
                switch (random.nextInt(5)) {
                    case 0 -> {
                        book.add(a, b);
                        at.add(x == null || y == null ? null : plus(x, y, Rational.ONE));
                    }
                    case 1 -> {
                        book.subtract(a, b);
                        at.add(x == null || y == null ? null : plus(x, y, Rational.of(-1)));
                    }
                    case 2 -> {
                        book.divide(a, b);
                        at.add(x == null || y == null ? null : over(x, y));
                    }
                    default -> {
                        book.multiply(a, b);
                        at.add(x == null || y == null ? null : times(x, y));
                    }
                }
            }
            int size = book.size();
            book.equate(book.multiply(0, 0), minus);
            book.equate(book.multiply(1, 1), minus);
            book.equate(book.multiply(0, 1), 2);
            book.equate(book.multiply(1, 0), book.multiply(minus, 2));
            Ordinary read = new Ordinary(book);
            assertNull(read.clash(), "round " + round);
            for (int a = 0; a < size; a++) {
                for (int b = 0; b < a; b++) {
                    if (at.get(a) != null && at.get(b) != null) {
                        Answer<Boolean> same = read.same(a, b);
                        if (same.isSettled()) {
                            told++;
                            assertEquals(Set.of(java.util.Arrays.equals(at.get(a), at.get(b))), same.possible(),
                                    "round " + round + ": #" + a + " = " + read.read(a) + " against #" + b + " = " + read.read(b));
                        } else {
                            left++;
                        }
                    }
                }
            }
        }
        assertTrue(told > 20 * left, told + " told and " + left + " left");
    }

    private static Rational[] quaternion(long real) {
        return new Rational[] {Rational.of(real), Rational.ZERO, Rational.ZERO, Rational.ZERO};
    }

    private static Rational[] plus(Rational[] x, Rational[] y, Rational times) {
        Rational[] out = new Rational[4];
        for (int k = 0; k < 4; k++) {
            out[k] = x[k].plus(y[k].times(times));
        }
        return out;
    }

    private static Rational[] times(Rational[] x, Rational[] y) {
        int[][] unit = {{0, 1, 2, 3}, {1, 0, 3, 2}, {2, 3, 0, 1}, {3, 2, 1, 0}};
        int[][] sign = {{1, 1, 1, 1}, {1, -1, 1, -1}, {1, -1, -1, 1}, {1, 1, -1, -1}};
        Rational[] out = quaternion(0);
        for (int a = 0; a < 4; a++) {
            for (int b = 0; b < 4; b++) {
                out[unit[a][b]] = out[unit[a][b]].plus(x[a].times(y[b]).times(Rational.of(sign[a][b])));
            }
        }
        return out;
    }

    /** What {@code y} has to be multiplied by, from the left, to give {@code x}. */
    private static Rational[] over(Rational[] x, Rational[] y) {
        Rational size = Rational.ZERO;
        for (Rational r : y) {
            size = size.plus(r.times(r));
        }
        if (size.isZero()) {
            return null;
        }
        Rational by = Rational.of(-1).over(size);
        return times(x, new Rational[] {y[0].over(size), y[1].times(by), y[2].times(by), y[3].times(by)});
    }

    private static Rational number(Entry e, int id, List<Rational> at, Map<Integer, Rational> given) {
        return switch (e) {
            case Entry.Whole w -> new Rational(w.value(), java.math.BigInteger.ONE);
            case Entry.Unknown _ -> given.get(id);
            case Entry.Closed c -> at.get(c.left()) == null || at.get(c.right()) == null ? null
                    : c.op() == Op.ADD ? at.get(c.left()).plus(at.get(c.right())) : at.get(c.left()).times(at.get(c.right()));
            case Entry.Completed c -> at.get(c.total()) == null || at.get(c.side()) == null ? null
                    : c.op() == Op.ADD ? at.get(c.total()).minus(at.get(c.side()))
                    : at.get(c.side()).isZero() ? null : at.get(c.total()).over(at.get(c.side()));
            default -> null;
        };
    }

    private static Ledger book(Random random, int unknowns, int size) {
        Ledger book = new Ledger();
        for (int k = 0; k < 3; k++) {
            book.whole(random.nextInt(5) - 2);
        }
        for (int k = 0; k < unknowns; k++) {
            book.unknown();
        }
        for (int k = 0; k < size; k++) {
            int a = random.nextInt(book.size());
            int b = random.nextInt(book.size());
            switch (random.nextInt(4)) {
                case 0 -> book.add(a, b);
                case 1 -> book.multiply(a, b);
                case 2 -> book.subtract(a, b);
                default -> book.divide(a, b);
            }
        }
        return book;
    }
}

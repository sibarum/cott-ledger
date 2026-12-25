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

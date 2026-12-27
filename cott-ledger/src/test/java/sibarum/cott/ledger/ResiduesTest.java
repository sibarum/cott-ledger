package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/** What an entry keeps of what cancelled. The rules are proved in {@code Memory.lean} and {@code LedgerMemory.lean}. */
class ResiduesTest {

    private final Ledger l = new Ledger();
    private final Residues kept = new Residues(l);
    private final int zero = l.whole(0);
    private final int one = l.whole(1);
    private final int three = l.whole(3);
    private final int five = l.whole(5);
    private final int seven = l.whole(7);

    private void reads(String expected, int x) {
        assertEquals(expected, kept.show(x));
    }

    private int nothingFrom(int x) {
        return l.subtract(x, x);
    }

    @Test
    void whatIsTakenFromItselfIsRemembered() {
        int threes = nothingFrom(three);
        int fives = nothingFrom(five);
        reads("3 on 1 zero", threes);
        reads("5 on 1 zero", fives);
        assertEquals(Answer.of(Set.of(false)), kept.same(threes, fives));
        // The other readings see 0 in both.
        assertEquals(Answer.of(Set.of(true)), new NewPairs(l).same(threes, fives));
        assertEquals(Optional.of(Rational.ZERO), kept.read(threes).possible().iterator().next().value());
        // The value goes on as before, with the 3 beside it.
        reads("5 + 3 on 1 zero", l.add(threes, five));
        // Written as a sum it is the same, and the other way round it keeps the other side.
        reads("3 on 1 zero", l.add(three, l.whole(-3)));
        reads("-3 on 1 zero", l.add(l.whole(-3), three));
        // Zeros that cancel stay: 3 zeros less 3 zeros is 3 zeros.
        reads("3 on 1 zero", nothingFrom(threes));
    }

    @Test
    void thereAndBack() {
        int sevens = nothingFrom(seven);
        int over = l.divide(five, sevens);
        reads("5/7 over 1 zero with 1 one", over);
        assertTrue(kept.read(over).possible().iterator().next().value().isEmpty());
        reads("5", l.multiply(over, sevens));
        reads("35 on 1 zero with 1 one", l.multiply(five, sevens));
        reads("5", l.divide(l.multiply(five, sevens), sevens));
        reads("3", l.divide(nothingFrom(l.whole(21)), sevens));
        // By + the value comes back, with a mark if it passed 0.
        reads("5", l.subtract(l.add(five, seven), seven));
        reads("5 + 5 on 1 zero", l.subtract(l.add(five, l.whole(-5)), l.whole(-5)));
        // Past a pole and back is y, not y and what cancelled above the zero.
        reads("3", l.subtract(l.add(over, three), over));
    }

    @Test
    void groupingChangesWhatIsRemembered() {
        int less = l.whole(-3);
        reads("5 + 3 on 1 zero", l.add(l.add(three, less), five));
        reads("5", l.add(three, l.add(less, five)));
    }

    /** 0 is 0^1 and 1 is 0^0. */
    @Test
    void aTypedZeroIsOneZero() {
        reads("1 on 1 zero", zero);
        assertEquals(Answer.of(Set.of(true)), kept.same(zero, l.subtract(one, one)));
        reads("2 on 1 zero", l.add(zero, zero));
        // 2 * 0 has the one of the 2 as well.
        reads("2 on 1 zero with 1 one", l.multiply(l.whole(2), zero));
        reads("1 on 2 zeros", l.multiply(zero, zero));
        assertEquals(Answer.of(Set.of(true)), kept.same(l.subtract(zero, zero), zero));
        // Three ways to five zeros. Two are the same, and multiplying keeps the one of the 5.
        int five0 = l.multiply(five, zero);
        reads("5 on 1 zero with 1 one", five0);
        assertEquals(Answer.of(Set.of(false)), kept.same(five0, nothingFrom(five)));
        int sum = zero;
        for (int k = 0; k < 4; k++) {
            sum = l.add(sum, zero);
        }
        assertEquals(Answer.of(Set.of(true)), kept.same(nothingFrom(five), sum));
        // Dividing by it undoes that.
        reads("5", l.divide(five0, zero));
        reads("1 over 1 zero with 1 one", l.divide(one, zero));
        reads("1", l.multiply(l.divide(one, zero), zero));
        reads("1", l.divide(zero, zero));
        // It does not leave a value alone, and powers of it count up from 1.
        reads("5 + 1 on 1 zero", l.add(five, zero));
        reads("1", l.power(zero, zero));
        reads("1 on 1 zero", l.power(zero, one));
        reads("1 on 3 zeros", l.power(zero, three));
        reads("1 over 1 zero with 1 one", l.power(zero, l.whole(-1)));
        // One zero and two zeros share a value and are not the same, or 1 would be 2.
        assertEquals(Answer.of(Set.of(false)), kept.same(zero, l.add(zero, zero)));
        assertEquals(Answer.of(Set.of(false)), kept.same(one, l.whole(2)));
    }

    @Test
    void whatStillForgets() {
        // What cancels above a zero leaves a bare 0, and that cannot be divided by.
        int over = l.divide(five, zero);
        int bare = nothingFrom(over);
        reads("0", bare);
        assertTrue(kept.read(l.divide(one, bare)).nothingFits());
        reads("anything", l.divide(bare, bare));
        // What cancels by *.
        reads("1", l.divide(seven, seven));
        reads("1", l.power(seven, zero));
    }

    @Test
    void powers() {
        int x = l.add(three, nothingFrom(five));
        reads("9 with 2 ones + 30 on 1 zero with 1 one + 25 on 2 zeros", l.power(x, l.whole(2)));
        reads("1/9 owing 1 one", l.power(three, l.whole(-2)));
        reads("1/3 over 1 zero with 1 one", l.power(nothingFrom(three), l.whole(-1)));
        assertNotNull(kept.read(l.power(three, nothingFrom(five))).unsettled());
    }

    @Test
    void notSettled() {
        // 1/(1 + 1 on 1 zero) is 1 - 1 + 1 - ..., one level at a time, and never ends.
        assertNotNull(kept.read(l.divide(one, l.add(one, nothingFrom(one)))).unsettled());
        assertNotNull(kept.read(l.open(zero, one).first()).unsettled());
        int x = l.unknown();
        assertNotNull(kept.read(x).unsettled());
        l.define(x, nothingFrom(three));
        reads("3 on 1 zero", x);
        int loop = l.unknown();
        l.define(loop, l.add(one, l.divide(one, loop)));
        assertNotNull(kept.read(loop).unsettled());
        // A contradiction stays where it is.
        int drift = l.unknown();
        l.define(drift, l.add(drift, one));
        reads("3 on 1 zero", nothingFrom(three));
    }

    /** 1 * 1 is 1^2, which is 0^(2 * 0). */
    @Test
    void onesAreCounted() {
        int two = l.whole(2);
        int ones = l.multiply(one, one);
        reads("1 with 2 ones", ones);
        reads("1 with 3 ones", l.power(one, three));
        reads("1", l.power(one, one));
        assertEquals(Answer.of(Set.of(true)), kept.same(ones, l.power(one, two)));
        assertEquals(Answer.of(Set.of(false)), kept.same(ones, one));
        // 2 is 1 + 1, so it has one 1 as well, and a product counts its factors.
        assertEquals(Answer.of(Set.of(true)), kept.same(two, l.add(one, one)));
        reads("6 with 2 ones", l.multiply(two, three));
        // Different counts stay apart.
        reads("3 + 1 with 2 ones", l.add(ones, three));
        assertEquals(Optional.of(Rational.of(4)), kept.read(l.add(ones, three)).possible().iterator().next().value());
        // On zeros too, and 0 has none itself. So times 0 and over 0 is where it began.
        reads("1 on 1 zero with 1 one", l.multiply(one, zero));
        reads("1 on 1 zero", l.subtract(one, one));
        assertEquals(Answer.of(Set.of(true)), kept.same(l.divide(l.multiply(ones, zero), zero), ones));
        assertEquals(Answer.of(Set.of(true)), kept.same(l.divide(l.multiply(one, zero), one), zero));
    }

    /** 1^m - 1^n is 0^(m/n). */
    @Test
    void onesThatCancel() {
        int ones = l.power(one, l.whole(2));
        int more = l.power(one, three);
        reads("1 on 1 zero", l.subtract(ones, ones));
        reads("1 on 2 zeros", l.subtract(ones, one));
        reads("1 on 1/2 zeros", l.subtract(one, ones));
        reads("1 on 3/2 zeros", l.subtract(more, ones));
        assertEquals(Answer.of(Set.of(true)), kept.same(l.subtract(ones, one), l.multiply(zero, zero)));
        // A sum of different counts stands as one number with one 1.
        reads("1 on 1 zero", l.subtract(l.subtract(l.multiply(l.whole(2), three), five), one));
    }

    /** One at a time, and the last one stays. */
    @Test
    void dividingTakesOnesOut() {
        int[] ones = new int[6];
        for (int n = 1; n < 6; n++) {
            ones[n] = l.power(one, l.whole(n));
        }
        reads("1", l.divide(one, one));
        String[] left = {"1 with 2 ones", "1", "1", "1 owing 1 one"};
        for (int n = 1; n < 5; n++) {
            reads(left[n - 1], l.divide(ones[3], ones[n]));
        }
        for (int m = 1; m < 6; m++) {
            for (int n = 1; n < 6; n++) {
                int each = ones[m];
                for (int k = 0; k < n; k++) {
                    each = l.divide(each, one);
                }
                // At once it stands as the same number, and says what was missing.
                Memory atOnce = kept.read(l.divide(ones[m], ones[n])).possible().iterator().next();
                assertEquals(kept.read(each).possible(), Set.of(atOnce.standing()), m + " over " + n);
                assertEquals(m < n ? m - n : Math.max(m - n, 1), atOnce.ones().firstKey());
            }
        }
        reads("1", l.power(one, l.whole(-1)));
        reads("1 owing 3 ones", l.power(one, l.whole(-4)));
        // Finished before 1 is taken from it, so it lands on 0.
        reads("1 on 1 zero", l.subtract(l.divide(one, ones[2]), one));
        reads("1 on 1 zero", l.subtract(l.divide(one, one), one));
        // Multiplying can be undone, and so can dividing: what was owed is paid.
        assertEquals(Answer.of(Set.of(true)), kept.same(l.divide(l.multiply(ones[3], ones[2]), ones[2]), ones[3]));
        reads("1", l.multiply(l.divide(one, ones[2]), ones[2]));
        reads("1 with 2 ones", l.divide(one, l.divide(one, ones[2])));
        reads("5", l.multiply(l.divide(five, l.multiply(l.whole(2), three)), l.multiply(l.whole(2), three)));
        // But for one case, since 1/1 is 1 and owes nothing: 1/1 and 1^2/1 are the same.
        assertEquals(Answer.of(Set.of(true)), kept.same(l.divide(one, one), l.divide(ones[2], one)));
    }

    /** With at most so many ones in the value. Zeros have ones too if that is more than one. */
    private static Memory random(Random random, int most) {
        TreeMap<Rational, SortedMap<Integer, Rational>> levels = new TreeMap<>();
        for (int level = -1; level < 4; level++) {
            TreeMap<Integer, Rational> parts = new TreeMap<>();
            if (level == 0) {
                if (most > 1 && random.nextInt(3) == 0) {
                    parts.put(-1 - random.nextInt(2), Rational.of(1 + random.nextInt(2)));
                }
                for (int n = 1; n <= most; n++) {
                    if (random.nextBoolean()) {
                        parts.put(n, Rational.of(random.nextInt(5) - 2));
                    }
                }
            } else {
                parts.put(most > 1 ? random.nextInt(3) - 1 : 0, Rational.of(random.nextInt(5) - 2));
                if (most > 1 && random.nextInt(4) == 0) {
                    parts.put(2, Rational.of(random.nextInt(3) - 1));
                }
            }
            levels.put(Rational.of(level), parts);
        }
        return new Memory(levels);
    }

    /** All but how many ones there are. */
    private static Memory amounts(Memory m) {
        TreeMap<Rational, SortedMap<Integer, Rational>> out = new TreeMap<>();
        m.levels().keySet().forEach(level -> out.put(level, new TreeMap<>(Map.of(1, m.amount(level)))));
        return new Memory(out);
    }

    /** The identities come back exactly, and multiplying by a number goes through. */
    @Test
    void zerosThatCancelStay() {
        reads("1 on 1 zero", l.subtract(zero, zero));
        reads("1", l.divide(one, one));
        int two = l.whole(2);
        int zeros = l.multiply(two, zero);
        reads("2 on 1 zero with 1 one", l.subtract(zeros, zeros));
        assertEquals(Answer.of(Set.of(true)), kept.same(l.multiply(two, l.subtract(zero, zero)), l.subtract(zeros, zeros)));
        int squared = l.multiply(zero, zero);
        reads("1 on 2 zeros", l.subtract(squared, squared));
        // The price: 2 zeros less one is also one zero. Undoing gives both, and here it is known which.
        reads("1 on 1 zero", l.subtract(l.add(zero, zero), zero));
        Memory less = Memory.ZERO.negate();
        assertEquals(Answer.of(Set.of(Memory.ZERO, Memory.on(1, Rational.of(2)))), Memory.ZERO.undo(less));
        // Undoing the adding itself is not affected.
        assertEquals(Answer.of(Set.of(Memory.ZERO)), Memory.on(1, Rational.of(2)).undo(Memory.ZERO));
        // How many ones there were is found again from where what cancelled went.
        assertEquals(Answer.of(Set.of(Memory.with(3, Rational.ONE))), Memory.on(3, Rational.ONE).undo(Memory.of(Rational.of(-1))));
    }

    /** Knowing the right side, undoing finds the left one, alone if nothing cancelled. All it finds do close to the result. */
    @Test
    void closingCanBeUndone() {
        Random random = new Random(1);
        int alone = 0;
        int several = 0;
        int noSide = 0;
        for (int round = 0; round < 20000; round++) {
            Memory p = random(random, 3);
            Memory q = random(random, 3);
            Memory both = p.close(q);
            assertEquals(both.amount(Rational.ZERO), p.amount(Rational.ZERO).plus(q.amount(Rational.ZERO)));
            boolean cancelled = both.ones().isEmpty() && !p.ones().isEmpty();
            Answer<Memory> sides = both.undo(q);
            // Under a zero, amounts with different counts cancel and leave nothing to tell the counts by.
            boolean gone = p.levels().keySet().stream().anyMatch(n -> n.signum() < 0 && both.amount(n).isZero()
                    && !p.parts(n).equals(q.negate().parts(n)));
            assertTrue(sides.unsettled() != null || (gone ? sides.possible().stream().map(ResiduesTest::amounts).anyMatch(amounts(p)::equals)
                    : sides.possible().contains(cancelled ? p.standing() : p)), p + " with " + q);
            boolean apart = !cancelled && !cancelsOnZeros(p, q);
            for (Memory s : sides.possible()) {
                assertEquals(both, s.close(q), s + " with " + q);
            }
            alone += sides.isSettled() ? 1 : 0;
            several += sides.possible().size() > 1 ? 1 : 0;
            assertTrue(!apart || gone || sides.possible().stream().filter(s -> !s.equals(p)).allMatch(s -> cancelsOnZeros(s, q)), p + " with " + q);
            Answer<Memory> any = p.undo(q);
            any.possible().forEach(s -> assertEquals(p, s.close(q), p + " less " + q));
            noSide += any.nothingFits() ? 1 : 0;
            if (!p.hasBelow() && !q.hasBelow() && !(p.isNothing() && q.isNothing())) {
                assertNotEquals(Memory.NOTHING, both);
            }
        }
        assertTrue(alone > 1000 && several > 1000 && noSide > 1000, alone + ", " + several + ", " + noSide);
    }

    private static boolean cancelsOnZeros(Memory p, Memory q) {
        return p.levels().keySet().stream().anyMatch(n -> n.signum() > 0 && p.amount(n).plus(q.amount(n)).isZero());
    }

    /** Multiplying by a number goes through a closing, where every value has one 1, but for how many ones the zeros have. */
    @Test
    void closingScales() {
        Random random = new Random(4);
        for (int round = 0; round < 5000; round++) {
            Memory p = random(random, 1);
            Memory q = random(random, 1);
            Memory c = Memory.of(Rational.of(1 + random.nextInt(5), random.nextBoolean() ? 3 : -2));
            assertEquals(amounts(c.times(p.close(q))), amounts(c.times(p).close(c.times(q))), c + " times " + p + " with " + q);
        }
        // With other counts it does not: 2 * (1^2 - 1) is 2 on 2 zeros, and 2 * 1^2 - 2 * 1 is 2 on 3/2.
        Memory two = Memory.of(Rational.of(2));
        Memory less = Memory.of(Rational.of(-1));
        Memory ones = Memory.with(2, Rational.ONE);
        assertEquals(Memory.at(Rational.of(2), 1, Rational.of(2)), two.times(ones.close(less)));
        assertEquals(Memory.at(Rational.of(3, 2), 0, Rational.of(2)), two.times(ones).close(two.times(less)));
    }

    /** Dividing and multiplying again brings back every count but the one that 1/1 = 1 costs. */
    @Test
    void whatIsOwedIsPaid() {
        for (int m = -6; m <= 6; m++) {
            for (int n = 1; n <= 6; n++) {
                if (m != 0 && m != n) {
                    Memory p = Memory.with(m, Rational.of(5));
                    Memory q = Memory.with(n, Rational.of(3));
                    assertEquals(p, p.over(q).orElseThrow().times(q), m + " and " + n);
                }
            }
        }
        // What owes stands as one 1 when it cancels, whatever it owes.
        for (int owed = 1; owed < 5; owed++) {
            assertEquals(Memory.on(1, Rational.of(5)), Memory.with(-owed, Rational.of(5)).close(Memory.of(Rational.of(-5))));
        }
    }

    /** Amounts always come back, and ones too when it is one amount that is divided by, on zeros or not. */
    @Test
    void dividingUndoesMultiplying() {
        Random random = new Random(2);
        int exact = 0;
        for (int round = 0; round < 20000; round++) {
            Memory p = random(random, 3);
            Memory q = random(random, 3);
            if (!q.isNothing()) {
                assertEquals(amounts(p), amounts(p.times(q).over(q).orElseThrow()), p + " times " + q);
            }
            int level = random.nextInt(4) - 1;
            Memory one = Memory.at(Rational.of(level), level == 0 ? 1 + random.nextInt(3) : random.nextInt(4) - 1, Rational.of(3));
            // In a value 1/1 is 1, and there a count can be mistaken for the next.
            boolean mixes = level == 0 && p.ones().keySet().stream().anyMatch(n -> n < 0)
                    || level == 1 && p.parts(Rational.of(-1)).size() > 0 || level == -1 && p.parts(Rational.ONE).size() > 0;
            if (!mixes) {
                assertEquals(p, p.times(one).over(one).orElseThrow(), p + " times " + one);
                exact++;
            }
        }
        assertTrue(exact > 5000, exact + " exact");
    }

    /** On random ledgers the values are the ordinary ones, wherever both readings have one. */
    @Test
    void valuesAreTheOrdinaryOnes() {
        Random random = new Random(3);
        int checked = 0;
        int remembering = 0;
        for (int round = 0; round < 1000; round++) {
            Ledger book = new Ledger();
            for (int n = -2; n <= 3; n++) {
                book.whole(n);
            }
            for (int k = 0; k < 12; k++) {
                int a = random.nextInt(book.size());
                int b = random.nextInt(book.size());
                switch (random.nextInt(6)) {
                    case 0 -> book.add(a, b);
                    case 1 -> book.multiply(a, b);
                    case 2 -> book.subtract(a, b);
                    case 3 -> book.divide(a, b);
                    case 4 -> book.act(Op.ADD, a, b);
                    default -> book.power(a, random.nextInt(6));
                }
            }
            Residues memories = new Residues(book);
            Algebra ordinary = new Algebra(book);
            for (int x = 0; x < book.size(); x++) {
                Answer<Memory> m = memories.read(x);
                if (m.isSettled() && ordinary.meaning(x) instanceof Meaning.Exact e) {
                    Memory memory = m.possible().iterator().next();
                    assertEquals(Optional.of(e.form().constant()), memory.value(), "round " + round + ", #" + x + ": " + memory);
                    checked++;
                    remembering += memory.residue().isNothing() ? 0 : 1;
                }
            }
        }
        assertTrue(checked > 5000 && remembering > 500, checked + " checked, " + remembering + " remembered something");
    }
}

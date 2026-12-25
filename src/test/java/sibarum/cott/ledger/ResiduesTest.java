package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import java.util.Random;
import java.util.Set;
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
        reads("5/7 over 1 zero", over);
        assertTrue(kept.read(over).possible().iterator().next().value().isEmpty());
        reads("5", l.multiply(over, sevens));
        reads("35 on 1 zero", l.multiply(five, sevens));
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
        assertEquals(Answer.of(Set.of(true)), kept.same(l.add(zero, zero), l.multiply(l.whole(2), zero)));
        reads("1 on 2 zeros", l.multiply(zero, zero));
        assertEquals(Answer.of(Set.of(true)), kept.same(l.subtract(zero, zero), zero));
        // Three ways to five zeros.
        int five0 = l.multiply(five, zero);
        reads("5 on 1 zero", five0);
        assertEquals(Answer.of(Set.of(true)), kept.same(five0, nothingFrom(five)));
        int sum = zero;
        for (int k = 0; k < 4; k++) {
            sum = l.add(sum, zero);
        }
        assertEquals(Answer.of(Set.of(true)), kept.same(five0, sum));
        // Dividing by it undoes that.
        reads("5", l.divide(five0, zero));
        reads("1 over 1 zero", l.divide(one, zero));
        reads("1", l.multiply(l.divide(one, zero), zero));
        reads("1", l.divide(zero, zero));
        // It does not leave a value alone, and powers of it count up from 1.
        reads("5 + 1 on 1 zero", l.add(five, zero));
        reads("1", l.power(zero, zero));
        reads("1 on 1 zero", l.power(zero, one));
        reads("1 on 3 zeros", l.power(zero, three));
        reads("1 over 1 zero", l.power(zero, l.whole(-1)));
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
        reads("1", l.multiply(one, one));
    }

    @Test
    void powers() {
        int x = l.add(three, nothingFrom(five));
        reads("9 + 30 on 1 zero + 25 on 2 zeros", l.power(x, l.whole(2)));
        reads("1/9", l.power(three, l.whole(-2)));
        reads("1/3 over 1 zero", l.power(nothingFrom(three), l.whole(-1)));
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

    private static Memory random(Random random) {
        TreeMap<Integer, Rational> out = new TreeMap<>();
        for (int n = -1; n < 4; n++) {
            out.put(n, Rational.of(random.nextInt(5) - 2));
        }
        return new Memory(out);
    }

    /** The identities come back exactly, and multiplying by a number goes through. */
    @Test
    void zerosThatCancelStay() {
        reads("1 on 1 zero", l.subtract(zero, zero));
        reads("1", l.divide(one, one));
        int two = l.whole(2);
        int zeros = l.multiply(two, zero);
        reads("2 on 1 zero", l.subtract(zeros, zeros));
        assertEquals(Answer.of(Set.of(true)), kept.same(l.multiply(two, l.subtract(zero, zero)), l.subtract(zeros, zeros)));
        int squared = l.multiply(zero, zero);
        reads("1 on 2 zeros", l.subtract(squared, squared));
        // The price: 2 zeros less one is also one zero. Undoing gives both, and here it is known which.
        reads("1 on 1 zero", l.subtract(l.add(zero, zero), zero));
        Memory less = Memory.ZERO.negate();
        assertEquals(Answer.of(Set.of(Memory.ZERO, Memory.on(1, Rational.of(2)))), Memory.ZERO.undo(less));
        // Undoing the adding itself is not affected.
        assertEquals(Answer.of(Set.of(Memory.ZERO)), Memory.on(1, Rational.of(2)).undo(Memory.ZERO));
    }

    /** Whether amounts on zeros cancel when these close. */
    private static boolean stays(Memory p, Memory q) {
        for (int n = 1; n < 6; n++) {
            Rational up = n == 1 && p.at(0).plus(q.at(0)).isZero() ? p.at(0) : Rational.ZERO;
            if (p.at(n).plus(q.at(n)).plus(up).isZero() && !(p.at(n).isZero() && q.at(n).isZero())) {
                return true;
            }
        }
        return false;
    }

    /** Knowing the right side, undoing finds the left one, alone where no zeros cancelled. All it finds do close to the result. */
    @Test
    void closingCanBeUndone() {
        Random random = new Random(1);
        int alone = 0;
        int several = 0;
        int noSide = 0;
        for (int round = 0; round < 20000; round++) {
            Memory p = random(random);
            Memory q = random(random);
            Memory both = p.close(q);
            Answer<Memory> sides = both.undo(q);
            assertTrue(sides.possible().contains(p), p + " with " + q);
            // Of all that close to this, at most one did so with no zeros cancelling.
            assertTrue(sides.possible().stream().filter(s -> !stays(s, q)).count() <= 1, p + " with " + q);
            for (Memory s : sides.possible()) {
                assertEquals(both, s.close(q), s + " with " + q);
                assertEquals(p.at(0), s.at(0), "the value is always known");
            }
            alone += sides.isSettled() ? 1 : 0;
            several += sides.isSettled() ? 0 : 1;
            Answer<Memory> any = p.undo(q);
            any.possible().forEach(s -> assertEquals(p, s.close(q), p + " less " + q));
            noSide += any.nothingFits() ? 1 : 0;
            if (!p.hasBelow() && !q.hasBelow() && !(p.isNothing() && q.isNothing())) {
                assertNotEquals(Memory.NOTHING, both);
            }
        }
        assertTrue(alone > 1000 && several > 1000 && noSide > 1000, alone + ", " + several + ", " + noSide);
    }

    /** Multiplying by a number goes through a closing. */
    @Test
    void closingScales() {
        Random random = new Random(4);
        for (int round = 0; round < 5000; round++) {
            Memory p = random(random);
            Memory q = random(random);
            Memory c = Memory.of(Rational.of(1 + random.nextInt(5), random.nextBoolean() ? 3 : -2));
            assertEquals(c.times(p.close(q)), c.times(p).close(c.times(q)), c + " times " + p + " with " + q);
        }
    }

    @Test
    void dividingUndoesMultiplying() {
        Random random = new Random(2);
        for (int round = 0; round < 5000; round++) {
            Memory p = random(random);
            Memory q = random(random);
            if (!q.isNothing()) {
                assertEquals(Optional.of(p), p.times(q).over(q), p + " times " + q);
            }
        }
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

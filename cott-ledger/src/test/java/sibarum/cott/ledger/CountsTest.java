package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class CountsTest {

    private final Ledger l = new Ledger();
    private final Reals reals = new Reals(l);
    private final Counts counts = new Counts(l);
    private final int zero = l.whole(0);
    private final int one = l.whole(1);
    private final int two = l.whole(2);
    private final int three = l.whole(3);
    private final int four = l.whole(4);
    private final int seven = l.whole(7);

    private static <T> void settled(T expected, Answer<T> answer) {
        assertEquals(Answer.of(Set.of(expected)), answer);
    }

    private int positiveRoot(long n) {
        int r = l.open(zero, l.whole(-n)).first();
        reals.settle(r, Order.GREATER, zero);
        return r;
    }

    @Test
    void theExponentsAreAddedOneLevelDown() {
        int product = l.multiply(l.power(two, three), l.power(two, four));
        int n = counts.count(Op.MUL, product, two).getAsInt();
        assertEquals(new Entry.Closed(Op.ADD, three, four), l.entry(n));
        settled(Order.SAME, counts.compare(Op.MUL, product, l.power(two, seven)));
        // Multiplying it out agrees.
        settled(Order.SAME, reals.compare(product, l.whole(128)));
        settled(Order.SAME, reals.compare(l.power(two, seven), l.whole(128)));
    }

    @Test
    void theSameMethodCollectsASum() {
        int x = positiveRoot(5);
        int sum = l.add(l.multiply(three, x), l.multiply(four, x));
        int n = counts.count(Op.ADD, sum, x).getAsInt();
        assertEquals(new Entry.Closed(Op.ADD, three, four), l.entry(n));
        settled(Order.SAME, counts.compare(Op.ADD, sum, l.multiply(seven, x)));
        settled(Order.SAME, reals.compare(sum, l.multiply(seven, x)));
    }

    @Test
    void whatCannotBeMultipliedOut() {
        int r = positiveRoot(2);
        int product = l.multiply(l.power(two, r), l.power(two, l.subtract(three, r)));
        assertTrue(reals.compare(product, l.whole(8)).unsettled() != null);
        settled(Order.SAME, counts.compare(Op.MUL, product, l.power(two, three)));

        int big = l.whole(1_000_000_000_000L);
        settled(Order.LESS, counts.compare(Op.MUL, l.power(two, big), l.power(two, l.add(big, one))));

        int half = l.power(two, l.divide(one, two));
        settled(Order.SAME, counts.compare(Op.MUL, l.multiply(half, half), two));
        settled(Order.SAME, counts.compare(Op.MUL, l.power(half, two), two));
    }

    @Test
    void sharedEntriesAreCountedOnce() {
        int x = two;
        for (int i = 0; i < 40; i++) {
            x = l.multiply(x, x);
        }
        settled(Order.SAME, counts.compare(Op.MUL, x, l.power(two, l.whole(1L << 40))));
    }

    @Test
    void theBaseDecidesTheOrder() {
        int half = l.divide(one, two);
        settled(Order.GREATER, counts.compare(Op.MUL, l.power(half, three), l.power(half, four)));
        settled(Order.SAME, counts.compare(Op.MUL, l.power(one, three), l.power(one, four)));
        int minus = l.whole(-2);
        settled(Order.GREATER, counts.compare(Op.ADD, l.multiply(three, minus), l.multiply(four, minus)));
        assertTrue(counts.compare(Op.MUL, l.power(minus, three), l.power(minus, four)).unsettled() != null);
    }

    @Test
    void cancellingByTimesIsKeptAsADifference() {
        int x = l.power(two, three);
        int n = counts.count(Op.MUL, l.divide(x, x), two).getAsInt();
        assertEquals(new Entry.Completed(Op.ADD, three, three), l.entry(n));
        settled(Order.SAME, counts.compare(Op.MUL, l.divide(x, x), one));
    }

    @Test
    void oneBaseMustBeWrittenIn() {
        int eight = l.whole(8);
        assertTrue(counts.count(Op.MUL, eight, two).isEmpty());
        settled(Order.SAME, reals.compare(eight, l.power(two, three)));
        assertTrue(counts.count(Op.MUL, l.multiply(l.power(two, three), l.power(three, four)), two).isEmpty());
        // Another entry for two is another base.
        assertTrue(counts.count(Op.MUL, l.power(l.whole(2), three), two).isEmpty());
    }

// Several bases

@Test
void aNumberForEachBase() {
    int x = l.multiply(l.power(two, three), l.power(three, four));
    assertEquals(Map.of("2", three, "3", four), named(counts.parts(Op.MUL, x)));
    settled(Order.SAME, counts.compare(Op.MUL, x, l.whole(648)));
    settled(Order.GREATER, counts.compare(Op.MUL, x, l.power(l.whole(5), four)));
    settled(Order.SAME, counts.compare(Op.MUL, l.whole(8), l.power(l.whole(2), three)));
    settled(Order.SAME, counts.compare(Op.MUL, l.divide(l.whole(8), l.whole(9)),
            l.multiply(l.power(two, three), l.power(three, l.whole(-2)))));
}

private Map<String, Integer> named(List<Counts.Part> parts) {
    return parts.stream().collect(Collectors.toMap(
            p -> ((Entry.Whole) l.entry(p.base())).value().toString(), Counts.Part::number));
}

@Test
void nothingIsFactored() {
    BigInteger p = BigInteger.TWO.pow(521).subtract(BigInteger.ONE);
    BigInteger q = BigInteger.TWO.pow(607).subtract(BigInteger.ONE);
    int n = l.whole(p.multiply(q));
    assertEquals(1, counts.parts(Op.MUL, n).size());
    settled(Order.SAME, counts.compare(Op.MUL, l.power(n, seven),
            l.multiply(l.power(l.whole(p), seven), l.power(l.whole(q), seven))));
}

@Test
void closePowersAreTold() {
    // These come very near: the exponents are close to log 3 / log 2.
    for (int[] e : new int[][] {{1054, 665}, {24727, 15601}, {50508, 31867}, {125743, 79335}}) {
        Order exact = Order.of(BigInteger.TWO.pow(e[0]).compareTo(BigInteger.valueOf(3).pow(e[1])));
        settled(exact, counts.compare(Op.MUL, l.power(two, l.whole(e[0])), l.power(three, l.whole(e[1]))));
    }
    BigInteger huge = BigInteger.TEN.pow(40);
    settled(Order.LESS, counts.compare(Op.MUL, l.power(two, l.whole(huge.multiply(BigInteger.valueOf(3)))),
            l.power(three, l.whole(huge.multiply(BigInteger.TWO)))));
}

@Test
void aRootIsHalfOfWhatIsUnderIt() {
    int half = l.divide(one, two);
    settled(Order.SAME, counts.compare(Op.MUL, positiveRoot(2), l.power(two, half)));
    settled(Order.SAME, counts.compare(Op.MUL, l.multiply(positiveRoot(2), positiveRoot(3)), l.power(l.whole(6), half)));
    settled(Order.LESS, counts.compare(Op.MUL, positiveRoot(5), l.power(two, l.divide(seven, l.whole(6)))));
    // Without a side chosen, it is not known to be positive.
    int either = l.open(zero, l.whole(-2)).first();
    assertTrue(counts.compare(Op.MUL, either, l.power(two, half)).unsettled() != null);
}

@Test
void severalBasesInASum() {
    int x = l.power(two, positiveRoot(2));
    int y = positiveRoot(3);
    int left = l.add(l.add(l.multiply(three, x), l.multiply(two, y)), l.multiply(four, x));
    assertEquals(2, counts.parts(Op.ADD, left).size());
    settled(Order.SAME, counts.compare(Op.ADD, left, l.add(l.multiply(two, y), l.multiply(seven, x))));
    settled(Order.GREATER, counts.compare(Op.ADD, left, l.multiply(seven, x)));
}

@Test
void numbersThatAreNotFractions() {
    int a = l.multiply(three, l.power(two, positiveRoot(2)));
    int b = l.multiply(l.whole(5), l.power(two, positiveRoot(3)));
    assertTrue(counts.compare(Op.MUL, a, b).unsettled() != null);
    settled(Order.LESS, counts.compare(Op.MUL, a, l.multiply(three, l.power(two, positiveRoot(3)))));
    assertTrue(counts.compare(Op.MUL, l.power(two, positiveRoot(2)), three).unsettled() != null);
}

@Test
void nothingIsNotHidden() {
    int none = l.divide(one, zero);
    assertTrue(counts.compare(Op.MUL, l.power(one, none), one).nothingFits());
    assertTrue(counts.compare(Op.MUL, l.power(two, none), l.power(two, none)).nothingFits());
    assertTrue(counts.compare(Op.ADD, l.subtract(none, none), zero).nothingFits());
    int minus = l.whole(-1);
    assertTrue(counts.compare(Op.ADD, l.subtract(l.power(minus, l.divide(one, two)), l.power(minus, l.divide(one, two))),
            zero).unsettled() != null);
    assertTrue(counts.compare(Op.MUL, l.divide(zero, zero), one).unsettled() != null);
}

/** Products of powers of random fractions, against the fractions themselves. Every one must be told. */
@Test
void severalBasesAgreeWithWorkingItOut() {
    Random random = new Random(11);
    Set<Order> met = new HashSet<>();
    for (int i = 0; i < 400; i++) {
        Ledger ledger = new Ledger();
        int x = product(ledger, random);
        int y = random.nextInt(4) == 0 ? rewritten(ledger, x) : product(ledger, random);
        Answer<Order> direct = new Reals(ledger).compare(x, y);
        assertTrue(direct.isSettled());
        assertEquals(direct, new Counts(ledger).compare(Op.MUL, x, y));
        met.addAll(direct.possible());
    }
    assertEquals(Set.of(Order.values()), met);
}

private static int product(Ledger l, Random random) {
    int out = l.whole(1);
    for (int i = random.nextInt(4); i >= 0; i--) {
        int base = l.divide(l.whole(1 + random.nextInt(40)), l.whole(1 + random.nextInt(40)));
        out = l.multiply(out, l.power(base, l.whole(random.nextInt(9) - 4)));
    }
    return out;
}

/** The same value as one fraction. */
private static int rewritten(Ledger l, int x) {
    String[] parts = new NewPairs(l).show(x).split("/");
    int top = l.whole(new BigInteger(parts[0]));
    return parts.length == 1 ? top : l.divide(top, l.whole(new BigInteger(parts[1])));
}

/** Both levels against working everything out, on random expressions in one base. */
    @Test
    void agreesWithWorkingItOut() {
        Random random = new Random(7);
        int asked = 0;
        for (int i = 0; i < 400; i++) {
            Ledger ledger = new Ledger();
            Op join = random.nextBoolean() ? Op.ADD : Op.MUL;
            int base = ledger.divide(ledger.whole(1 + random.nextInt(5)), ledger.whole(1 + random.nextInt(3)));
            int x = expression(ledger, random, join, base, 3);
            int y = expression(ledger, random, join, base, 3);
            Answer<Order> direct = new Reals(ledger).compare(x, y);
            if (direct.isSettled()) {
                asked++;
                assertEquals(direct, new Counts(ledger).compare(join, x, y));
            }
        }
        assertTrue(asked > 300, "only " + asked + " could be worked out");
    }

    private static int expression(Ledger l, Random random, Op join, int base, int depth) {
        if (depth == 0) {
            return random.nextInt(5) == 0 ? l.whole(join == Op.ADD ? 0 : 1) : base;
        }
        int a = expression(l, random, join, base, depth - 1);
        return switch (random.nextInt(4)) {
            case 0 -> l.act(join, l.whole(random.nextInt(7) - 3), a);
            case 1 -> {
                int b = expression(l, random, join, base, depth - 1);
                yield join == Op.ADD ? l.subtract(a, b) : l.divide(a, b);
            }
            default -> {
                int b = expression(l, random, join, base, depth - 1);
                yield join == Op.ADD ? l.add(a, b) : l.multiply(a, b);
            }
        };
    }
}

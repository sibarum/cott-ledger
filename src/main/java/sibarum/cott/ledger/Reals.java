package sibarum.cott.ledger;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The reading in which every side, and every entry that mentions itself, is a real number. The two sides of a pair are then fixed, but not which is which, so a
 * question is asked of every choice that is still open and answered with what is left. A choice covers all the pairs in
 * the question at once, which is what keeps two uses of one entry in agreement. It covers what cancelled too: if some entry the
 * question rests on is no real number, nothing fits, whatever is left of it.
 *
 * <p>Comparison is exact. Bounds are narrowed until they exclude zero or fall inside the smallest gap the values allow.
 */
public final class Reals {

    private final Ledger ledger;
    private final Algebra algebra;

    private record Loop(int id, Map<Integer, Integer> before) {}

    private final Map<Loop, RealRoots> roots = new HashMap<>();

    public Reals(Ledger ledger) {
        this.ledger = ledger;
        this.algebra = new Algebra(ledger);
    }

    /** How {@code x} may stand to {@code y}. */
    public Answer<Order> compare(int x, int y) {
        return ask(x, y, EnumSet.allOf(Order.class), Order.SAME,
                (a, b, choice) -> Order.of(sign(a.minus(b), choice)));
    }

    /** Whether {@code x} may be {@code y}, its opposite, or neither. */
    public Answer<Facing> facing(int x, int y) {
        return ask(x, y, EnumSet.allOf(Facing.class), Facing.SAME,
                (a, b, choice) -> sign(a.minus(b), choice) == 0 ? Facing.SAME
                        : sign(a.plus(b), choice) == 0 ? Facing.OPPOSITE : Facing.NEITHER);
    }

    /**
     * Settles a question between two entries, and records it. Everything that rests on the same pairs then agrees with it.
     * What has been ruled out cannot be chosen.
     */
    public void settle(int x, Order order, int y) {
        Answer<Order> open = compare(x, y);
        if (open.unsettled() != null) {
            throw new IllegalStateException("cannot be measured: " + open.unsettled());
        }
        if (!open.possible().contains(order)) {
            throw new IllegalArgumentException("#" + x + " " + order + " #" + y + " is ruled out; left: " + open.possible());
        }
        // With one answer left there is nothing to choose, unless that is only so because of something that cancels.
        boolean exact = algebra.meaning(x) instanceof Meaning.Exact && algebra.meaning(y) instanceof Meaning.Exact;
        if (exact && (open.possible().size() > 1 || !shown(x, y).containsAll(rested(x, y)))) {
            ledger.record(new Ledger.Settlement(x, order, y));
        }
    }

    /** The decimals {@code x} may read as, cut off after {@code digits} places. They are for reading only. */
    public Answer<String> digits(int x, int digits) {
        Meaning m = algebra.meaning(x);
        return switch (m) {
            case Meaning.Nothing _ -> Answer.of(Set.of());
            case Meaning.Anything _ -> Answer.unsettled(Set.of(), "it could be anything");
            case Meaning.Unsettled u -> Answer.unsettled(Set.of(), u.why());
            case Meaning.Exact e -> {
                try {
                    Set<String> out = new TreeSet<>();
                    for (Map<Integer, Integer> choice : choices(e.form().sides(), x)) {
                        out.add(decimal(e.form(), choice, digits));
                    }
                    yield Answer.of(out);
                } catch (Algebra.TooLarge t) {
                    yield Answer.unsettled(Set.of(), t.getMessage());
                }
            }
        };
    }

    private interface Question<T> {
        T under(Form x, Form y, Map<Integer, Integer> choice);
    }

    private <T> Answer<T> ask(int x, int y, Set<T> all, T same, Question<T> question) {
        Meaning a = algebra.meaning(x);
        Meaning b = algebra.meaning(y);
        if (a instanceof Meaning.Nothing || b instanceof Meaning.Nothing) {
            return Answer.of(Set.of());
        }
        if (a instanceof Meaning.Unsettled u) {
            return Answer.unsettled(all, u.why());
        }
        if (b instanceof Meaning.Unsettled u) {
            return Answer.unsettled(all, u.why());
        }
        try {
            if (!(a instanceof Meaning.Exact l) || !(b instanceof Meaning.Exact r)) {
                if (choices(Set.of(), x, y).isEmpty()) {
                    return Answer.of(Set.of());
                }
                return x == y ? Answer.of(Set.of(same)) : Answer.unsettled(all, "one of them could be anything");
            }
            Set<Integer> sides = new HashSet<>(l.form().sides());
            sides.addAll(r.form().sides());
            Set<T> left = new HashSet<>();
            for (Map<Integer, Integer> choice : choices(sides, x, y)) {
                left.add(question.under(l.form(), r.form(), choice));
            }
            return Answer.of(left);
        } catch (Algebra.TooLarge t) {
            return Answer.unsettled(all, t.getMessage());
        }
    }

    // ---- choices of side ----

    /** What was settled, and every pair it rests on. */
    private record Settled(Form difference, Order order, Set<Integer> rested) {}

    /** The pairs still to be seen in what these come to. */
    private Set<Integer> shown(int x, int y) {
        Set<Integer> out = new HashSet<>();
        for (int id : new int[] {x, y}) {
            if (algebra.meaning(id) instanceof Meaning.Exact e) {
                out.addAll(algebra.support(e.form().sides()));
            }
        }
        return out;
    }

    /** Pairs that bear on each other, and what has been settled between them. */
    private record Group(Set<Integer> pairs, List<Settled> settled) {}

    /**
     * Every choice still open for these pairs and for whatever bears on them. There are none if some pair that the entries asked
     * about rest on cannot be real. A choice says which one a side is, counted from the least: 0 or 1 for the side of a pair that was
     * written first, and further for an entry that mentions itself. That is a real-number notion, so it lives only here.
     */
    private List<Map<Integer, Integer>> choices(Set<Integer> sides, int... asked) {
        Set<Integer> rested = rested(asked);
        Group here = group(sides, rested);
        // The others have nothing to do with the answer, but there has to be some choice for them.
        Set<Integer> others = new HashSet<>(rested);
        others.removeAll(here.pairs());
        while (!others.isEmpty()) {
            Group group = group(Set.of(others.iterator().next()), rested);
            if (open(group).isEmpty()) {
                return List.of();
            }
            others.removeAll(group.pairs());
        }
        return open(here);
    }

    /** Every pair these entries rest on, as far as it goes. */
    private Set<Integer> rested(int... asked) {
        Set<Integer> pairs = new HashSet<>();
        Set<Integer> seen = new HashSet<>();
        List<Integer> todo = new ArrayList<>();
        for (int id : asked) {
            todo.add(id);
        }
        while (!todo.isEmpty()) {
            int id = todo.removeLast();
            if (!seen.add(id)) {
                continue;
            }
            todo.addAll(ledger.mentions(id));
            // An unknown stands for itself if its definition has more than one solution.
            int pair = switch (ledger.entry(id)) {
                case Entry.Opened o -> o.pair();
                case Entry.Unknown _ -> id;
                default -> -1;
            };
            if (pair >= 0 && algebra.meaning(id) instanceof Meaning.Exact && algebra.generator(pair) != null) {
                pairs.add(pair);
            }
        }
        return pairs;
    }

    /** These pairs with every settlement and every rested pair that reaches them. */
    private Group group(Set<Integer> start, Set<Integer> rested) {
        Set<Integer> pairs = new HashSet<>(algebra.support(start));
        Set<Integer> reaching = new HashSet<>(rested);
        List<Settled> waiting = new ArrayList<>();
        for (Ledger.Settlement s : ledger.settlements()) {
            Form d = ((Meaning.Exact) algebra.meaning(s.left())).form()
                    .minus(((Meaning.Exact) algebra.meaning(s.right())).form());
            waiting.add(new Settled(d, s.order(), rested(s.left(), s.right())));
        }
        List<Settled> relevant = new ArrayList<>();
        boolean grew = true;
        while (grew) {
            grew = false;
            for (Settled s : List.copyOf(waiting)) {
                boolean reaches = false;
                for (Integer id : s.rested()) {
                    reaches |= algebra.support(Set.of(id)).stream().anyMatch(pairs::contains);
                }
                if (reaches) {
                    pairs.addAll(algebra.support(s.difference().sides()));
                    reaching.addAll(s.rested());
                    relevant.add(s);
                    waiting.remove(s);
                    grew = true;
                }
            }
            for (Integer id : reaching) {
                List<Integer> theirs = pairs.contains(id) ? List.of() : algebra.support(Set.of(id));
                if (theirs.stream().anyMatch(pairs::contains)) {
                    pairs.addAll(theirs);
                    grew = true;
                }
            }
        }
        return new Group(pairs, relevant);
    }

    private List<Map<Integer, Integer>> open(Group group) {
        List<Map<Integer, Integer>> open = new ArrayList<>();
        open.add(Map.of());
        for (Integer id : algebra.support(group.pairs())) {
            boolean pair = algebra.generator(id).isPair();
            List<Map<Integer, Integer>> next = new ArrayList<>();
            for (Map<Integer, Integer> choice : open) {
                // The sides of a pair are one and the same if there is no gap between them.
                int count = pair ? sign(gap(id), choice) + 1 : roots(id, choice).count();
                for (int which = 0; which < count; which++) {
                    next.add(with(choice, id, which));
                }
            }
            open = next;
        }
        open.removeIf(choice -> !group.settled().stream()
                .allMatch(s -> Order.of(sign(s.difference(), choice)) == s.order()));
        return open;
    }

    private static Map<Integer, Integer> with(Map<Integer, Integer> choice, int id, int which) {
        Map<Integer, Integer> out = new HashMap<>(choice);
        out.put(id, which);
        return out;
    }

    /** The real numbers an entry that mentions itself can be, once it is chosen what it rests on. */
    private RealRoots roots(int id, Map<Integer, Integer> choice) {
        Map<Integer, Integer> before = new HashMap<>(choice);
        before.keySet().retainAll(algebra.support(Set.of(id)));
        before.remove(id);
        Loop key = new Loop(id, Map.copyOf(before));
        RealRoots out = roots.get(key);
        if (out == null) {
            out = new RealRoots(algebra, algebra.generator(id).polynomial(), f -> sign(f, key.before()));
            roots.put(key, out);
        }
        return out;
    }

    /** The square of the distance between the two sides. No real pair fits if it is negative. */
    private Form gap(int id) {
        Algebra.Generator g = algebra.generator(id);
        return algebra.times(g.sum(), g.sum()).minus(g.product().scale(Rational.of(4)));
    }

    // ---- exact signs ----

    private int sign(Form f, Map<Integer, Integer> choice) {
        if (f.isRational()) {
            return f.constant().signum();
        }
        Rational least = null;
        for (int bits = 64;; bits *= 2) {
            Interval i = bounds(f, choice, bits);
            if (i.low().signum() > 0) {
                return 1;
            }
            if (i.high().signum() < 0) {
                return -1;
            }
            if (least == null) {
                least = leastSize(f);
            }
            Rational most = new Rational(i.low().abs().max(i.high().abs()), BigInteger.ONE.shiftLeft(bits));
            if (most.compareTo(least) < 0) {
                return 0;
            }
        }
    }

    /**
     * No value of {@code f} that is not zero is closer to zero than this. The values are the roots of a known polynomial,
     * so this is Cauchy's bound on the reciprocals of the roots.
     */
    private Rational leastSize(Form f) {
        Rational[] c = algebra.values(f);
        int k = 0;
        while (c[k].isZero()) {
            k++;
        }
        Rational greatest = Rational.ZERO;
        for (int j = k + 1; j < c.length; j++) {
            if (c[j].abs().compareTo(greatest) > 0) {
                greatest = c[j].abs();
            }
        }
        return c[k].abs().over(c[k].abs().plus(greatest));
    }

    private Interval bounds(Form f, Map<Integer, Integer> choice, int bits) {
        return bounds(f, choice, bits, new HashMap<>());
    }

    private Interval bounds(Form f, Map<Integer, Integer> choice, int bits, Map<Integer, Interval> sides) {
        Interval sum = Interval.of(Rational.ZERO, bits);
        for (var term : f.terms().entrySet()) {
            Interval product = Interval.of(term.getValue(), bits);
            for (Integer id : term.getKey()) {
                Interval side = sides.get(id);
                if (side == null) {
                    if (algebra.generator(id).isPair()) {
                        Interval root = bounds(gap(id), choice, bits, sides).root();
                        side = bounds(algebra.generator(id).sum(), choice, bits, sides)
                                .plus(choice.get(id) == 1 ? root : root.negate()).half();
                    } else {
                        side = roots(id, choice).bounds(choice.get(id), bits);
                    }
                    sides.put(id, side);
                }
                product = product.times(side);
            }
            sum = sum.plus(product);
        }
        return sum;
    }

    /** Narrows until both bounds cut off to the same decimal. A value that is exactly a decimal is found by its sign. */
    private String decimal(Form f, Map<Integer, Integer> choice, int digits) {
        BigInteger scale = BigInteger.TEN.pow(digits);
        for (int bits = 64;; bits *= 2) {
            Interval i = bounds(f, choice, bits);
            BigInteger low = i.low().multiply(scale).shiftRight(bits);
            BigInteger high = i.high().multiply(scale).shiftRight(bits);
            if (low.add(BigInteger.ONE).equals(high)) {
                // One decimal lies between the bounds: the value is on one side of it, or is it.
                int side = sign(f.minus(Form.of(new Rational(high, scale))), choice);
                low = side < 0 ? low : high;
                high = low;
            }
            if (low.equals(high)) {
                // Cut towards zero, so that a value and its opposite show the same digits.
                if (low.signum() < 0 && sign(f.minus(Form.of(new Rational(low, scale))), choice) != 0) {
                    low = low.add(BigInteger.ONE);
                }
                return new BigDecimal(low, digits).setScale(digits, RoundingMode.UNNECESSARY).toPlainString();
            }
        }
    }
}

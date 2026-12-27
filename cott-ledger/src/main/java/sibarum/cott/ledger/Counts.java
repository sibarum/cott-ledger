package sibarum.cott.ledger;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;

/**
 * The reading that moves a question one level down: from values that join to the numbers acting on their bases.
 *
 * <p>It is the same for both levels. With {@link Op#ADD}, {@code 3 * x + 4 * x} is {@code 3 + 4} of {@code x}. With
 * {@link Op#MUL}, {@code 2 ^ 3 * 2 ^ 4} is {@code 3 + 4} of {@code 2}. So dividing by a base and taking a logarithm to
 * it are one question. The number is written into the ledger as an entry of its own, and nothing is multiplied out.
 */
public final class Counts {

    private final Ledger ledger;
    private final Reals reals;
    private final Algebra algebra;

    private record Question(Op join, int x, int base) {}

    /** Shared entries are counted once. An entry never changes, so neither does its count. */
    private final Map<Question, OptionalInt> known = new HashMap<>();

    public Counts(Ledger ledger) {
        this.ledger = ledger;
        this.reals = new Reals(ledger);
        this.algebra = new Algebra(ledger);
    }

    /**
     * The entry for how many of {@code base} make up {@code x}, where values are joined by {@code join}. Empty if
     * {@code x} is not written in terms of {@code base}, which does not mean that no number would do.
     */
    public OptionalInt count(Op join, int x, int base) {
        Question q = new Question(join, x, base);
        OptionalInt n = known.get(q);
        if (n == null) {
            n = work(join, x, base);
            known.put(q, n);
        }
        return n;
    }

    private OptionalInt work(Op join, int x, int base) {
        if (x == base) {
            return OptionalInt.of(ledger.whole(1));
        }
        return switch (ledger.entry(x)) {
            // Nothing is none of the base.
            case Entry.Whole w -> w.value().equals(join == Op.ADD ? BigInteger.ZERO : BigInteger.ONE)
                    ? OptionalInt.of(ledger.whole(0)) : OptionalInt.empty();
            // Joining values adds their numbers, and completing one takes a number away.
            case Entry.Closed c when c.op() == join -> {
                OptionalInt left = count(join, c.left(), base);
                OptionalInt right = left.isEmpty() ? left : count(join, c.right(), base);
                yield right.isEmpty() ? right : OptionalInt.of(ledger.add(left.getAsInt(), right.getAsInt()));
            }
            case Entry.Completed c when c.op() == join -> {
                OptionalInt total = count(join, c.total(), base);
                OptionalInt side = total.isEmpty() ? total : count(join, c.side(), base);
                yield side.isEmpty() ? side : OptionalInt.of(ledger.subtract(total.getAsInt(), side.getAsInt()));
            }
            // Acting multiplies the number that was there.
            case Entry.Acted a when a.join() == join -> scaled(join, a.number(), a.value(), base);
            // A product is also a number acting on what is added, and either factor may be the number.
            case Entry.Closed c when join == Op.ADD -> {
                OptionalInt n = scaled(join, c.left(), c.right(), base);
                yield n.isPresent() ? n : scaled(join, c.right(), c.left(), base);
            }
            default -> OptionalInt.empty();
        };
    }

    private OptionalInt scaled(Op join, int number, int value, int base) {
        if (value == base) {
            return OptionalInt.of(number);
        }
        OptionalInt n = count(join, value, base);
        return n.isEmpty() ? n : OptionalInt.of(ledger.multiply(number, n.getAsInt()));
    }

    // ---- several bases ----

    /** So many of one base, both as entries. */
    public record Part(int base, int number) {}

    /** What is counted: a positive whole number, or an entry kept as it is. */
    private sealed interface Base {
        record Whole(BigInteger value) implements Base {}

        record Kept(int id) implements Base {}
    }

    /** Ends a question early with its answer. */
    private static final class Stopped extends Exception {
        private static final long serialVersionUID = 1L;
        private final transient Answer<Order> answer;

        Stopped(Answer<Order> answer) {
            super(answer.unsettled(), null, false, false);
            this.answer = answer;
        }

        static Stopped unsettled(String why) {
            return new Stopped(Answer.unsettled(EnumSet.allOf(Order.class), why));
        }
    }

    /**
     * {@code x} as so many of each of several bases. The bases come from {@code x} itself and share no factor with each
     * other, but they need not be prime: {@code 15} by itself is one of {@code 15}. Empty if it cannot be worked out.
     */
    public List<Part> parts(Op join, int x) {
        try {
            Map<Base, Integer> counted = apart(List.of(terms(join, x, new HashMap<>()))).getFirst();
            List<Part> out = new ArrayList<>();
            for (var e : counted.entrySet()) {
                out.add(new Part(switch (e.getKey()) {
                    case Base.Whole w -> ledger.whole(w.value());
                    case Base.Kept k -> k.id();
                }, e.getValue()));
            }
            return out;
        } catch (Stopped _) {
            return List.of();
        }
    }

    /**
     * How {@code x} stands to {@code y} among the real numbers, by comparing how many of each base they are. The two are
     * the same if all the numbers are. If they are not, and the numbers are fractions of whole bases, the two differ,
     * since no product of powers of such bases is {@code 1}. Then bounds on logarithms must tell the order in the end.
     */
    public Answer<Order> compare(Op join, int x, int y) {
        try {
            Map<Integer, Map<Base, Integer>> seen = new HashMap<>();
            var both = apart(List.of(terms(join, x, seen), terms(join, y, seen)));
            Map<Base, Integer> left = both.get(0);
            Map<Base, Integer> right = both.get(1);
            Set<Base> bases = new LinkedHashSet<>(left.keySet());
            bases.addAll(right.keySet());

            Map<Base, Integer> differences = new LinkedHashMap<>();
            Set<Order> leanings = EnumSet.noneOf(Order.class);
            int zero = ledger.whole(0);
            for (Base b : bases) {
                int difference = ledger.subtract(left.getOrDefault(b, zero), right.getOrDefault(b, zero));
                Order o = settled(reals.compare(difference, zero));
                if (o != Order.SAME) {
                    differences.put(b, difference);
                    leanings.add(lean(join, b, o));
                }
            }
            leanings.remove(Order.SAME);
            if (leanings.size() < 2) {
                return Answer.of(leanings.isEmpty() ? Set.of(Order.SAME) : leanings);
            }
            return Answer.of(Set.of(byLogarithms(join, differences)));
        } catch (Stopped s) {
            return s.answer;
        }
    }

    /** Which way a value moves with more of the base, if the number of it moves by {@code o}. */
    private Order lean(Op join, Base b, Order o) throws Stopped {
        Order side = switch (b) {
            case Base.Whole _ -> Order.GREATER;
            case Base.Kept k when join == Op.ADD && positive(k.id()) -> Order.GREATER;
            case Base.Kept k -> settled(reals.compare(k.id(), ledger.whole(join == Op.ADD ? 0 : 1)));
        };
        return switch (side) {
            case SAME -> Order.SAME;
            case GREATER -> o;
            case LESS -> Order.values()[2 - o.ordinal()];
        };
    }

    private Order byLogarithms(Op join, Map<Base, Integer> differences) throws Stopped {
        Map<BigInteger, Rational> powers = new LinkedHashMap<>();
        BigInteger common = BigInteger.ONE;
        for (var e : differences.entrySet()) {
            if (join == Op.ADD || !(e.getKey() instanceof Base.Whole w)
                    || !(algebra.meaning(e.getValue()) instanceof Meaning.Exact n) || !n.form().isRational()) {
                throw Stopped.unsettled("there is more of one base and less of another");
            }
            Rational r = n.form().constant();
            powers.put(w.value(), r);
            common = common.multiply(r.den()).divide(common.gcd(r.den()));
        }
        List<Logs.Term> terms = new ArrayList<>();
        for (var e : powers.entrySet()) {
            terms.add(new Logs.Term(e.getValue().num().multiply(common.divide(e.getValue().den())), e.getKey()));
        }
        int sign = Logs.sign(terms);
        if (sign == 0) {
            throw Stopped.unsettled("they differ, but by too little to tell the order");
        }
        return Order.of(sign);
    }

    private static Order settled(Answer<Order> answer) throws Stopped {
        if (answer.nothingFits()) {
            throw new Stopped(answer);
        }
        if (!answer.isSettled()) {
            throw Stopped.unsettled(answer.unsettled() != null ? answer.unsettled() : "it depends on which side is which");
        }
        return answer.possible().iterator().next();
    }

    /** Every base in {@code x} with the entry for its number. Shared entries are worked out once. */
    private Map<Base, Integer> terms(Op join, int x, Map<Integer, Map<Base, Integer>> seen) throws Stopped {
        Map<Base, Integer> out = seen.get(x);
        if (out == null) {
            out = split(join, x, seen);
            seen.put(x, out);
        }
        return out;
    }

    private Map<Base, Integer> split(Op join, int x, Map<Integer, Map<Base, Integer>> seen) throws Stopped {
        return switch (ledger.entry(x)) {
            case Entry.Closed c when c.op() == join -> {
                Map<Base, Integer> out = new LinkedHashMap<>(terms(join, c.left(), seen));
                terms(join, c.right(), seen).forEach((b, n) -> out.merge(b, n, ledger::add));
                yield out;
            }
            case Entry.Completed c when c.op() == join -> {
                Map<Base, Integer> out = new LinkedHashMap<>(terms(join, c.total(), seen));
                for (var e : terms(join, c.side(), seen).entrySet()) {
                    Integer had = out.get(e.getKey());
                    out.put(e.getKey(), ledger.subtract(had == null ? ledger.whole(0) : had, e.getValue()));
                }
                yield out;
            }
            case Entry.Acted a when a.join() == join -> acted(a.number(), terms(join, a.value(), seen));
            case Entry.Closed c when join == Op.ADD && rational(c.left()) != null ->
                    acted(c.left(), terms(join, c.right(), seen));
            case Entry.Closed c when join == Op.ADD && rational(c.right()) != null ->
                    acted(c.right(), terms(join, c.left(), seen));
            default -> join == Op.ADD ? addend(x) : factor(x);
        };
    }

    private Map<Base, Integer> acted(int number, Map<Base, Integer> on) throws Stopped {
        if (on.isEmpty()) {
            // Any number of nothing is nothing, but there has to be a number.
            settled(reals.compare(number, number));
        }
        Map<Base, Integer> out = new LinkedHashMap<>();
        on.forEach((b, n) -> out.put(b, isOne(n) ? number : ledger.multiply(number, n)));
        return out;
    }

    private boolean isOne(int id) {
        return ledger.entry(id) instanceof Entry.Whole w && w.value().equals(BigInteger.ONE);
    }

    /** By {@code +}, a fraction is so many of one, and anything else is one of itself, if there is such a value. */
    private Map<Base, Integer> addend(int x) throws Stopped {
        if (rational(x) != null) {
            return Map.of(new Base.Whole(BigInteger.ONE), x);
        }
        Meaning m = algebra.meaning(x);
        if (m instanceof Meaning.Nothing) {
            throw new Stopped(Answer.of(Set.of()));
        }
        if (!(m instanceof Meaning.Exact) && !positive(x)) {
            throw Stopped.unsettled("#" + x + " may have no value");
        }
        if (m instanceof Meaning.Exact) {
            // It must be a real number under some choice of sides.
            settled(reals.compare(x, x));
        }
        return Map.of(new Base.Kept(x), ledger.whole(1));
    }

    /** By {@code *}, a fraction is its top less its bottom, and a root is a half, a third and so on of what is under it. */
    private Map<Base, Integer> factor(int x) throws Stopped {
        if (!positive(x)) {
            Answer<Order> side = reals.compare(x, ledger.whole(0));
            throw side.nothingFits() ? new Stopped(side) : Stopped.unsettled("#" + x + " is not known to be positive");
        }
        if (algebra.meaning(x) instanceof Meaning.Exact e) {
            if (e.form().isRational()) {
                return fraction(e.form().constant(), ledger.whole(1));
            }
            Form power = algebra.times(e.form(), e.form());
            // Only a product of sides is looked at further, since the powers of a sum grow.
            int most = e.form().terms().size() == 1 ? Algebra.MAX_WAYS : 2;
            for (int times = 2; times <= most; times++) {
                if (power.isRational()) {
                    return fraction(power.constant(), ledger.divide(ledger.whole(1), ledger.whole(times)));
                }
                if (power.terms().size() > 1) {
                    break;
                }
                power = algebra.times(power, e.form());
            }
        }
        return Map.of(new Base.Kept(x), ledger.whole(1));
    }

    private Map<Base, Integer> fraction(Rational r, int number) {
        Map<Base, Integer> out = new LinkedHashMap<>();
        if (!r.num().equals(BigInteger.ONE)) {
            out.put(new Base.Whole(r.num()), number);
        }
        if (!r.den().equals(BigInteger.ONE)) {
            out.put(new Base.Whole(r.den()), ledger.subtract(ledger.whole(0), number));
        }
        return out;
    }

    private Rational rational(int x) {
        return algebra.meaning(x) instanceof Meaning.Exact e && e.form().isRational() ? e.form().constant() : null;
    }

    /** Whether {@code x} is a positive real number, whichever side is which. Products and powers of such values are. */
    private boolean positive(int x) {
        if (reals.compare(x, ledger.whole(0)).equals(Answer.of(Set.of(Order.GREATER)))) {
            return true;
        }
        if (algebra.meaning(x) instanceof Meaning.Exact) {
            return false;
        }
        return switch (ledger.entry(x)) {
            case Entry.Closed c -> positive(c.left()) && positive(c.right());
            case Entry.Completed c -> c.op() == Op.MUL && positive(c.total()) && positive(c.side());
            case Entry.Acted a -> positive(a.value()) && (a.join() == Op.ADD ? positive(a.number()) : real(a.number()));
            default -> false;
        };
    }

    private boolean real(int x) {
        Answer<Order> self = reals.compare(x, x);
        return self.unsettled() == null && !self.nothingFits();
    }

    /**
     * Rewrites the whole bases so that no two share a factor, by taking out common divisors until there are none. Nothing
     * has to be factored into primes.
     */
    private List<Map<Base, Integer>> apart(List<Map<Base, Integer>> all) {
        List<BigInteger> bases = new ArrayList<>();
        List<BigInteger> todo = new ArrayList<>();
        for (var m : all) {
            for (Base b : m.keySet()) {
                if (b instanceof Base.Whole w && !w.value().equals(BigInteger.ONE)) {
                    todo.add(w.value());
                }
            }
        }
        while (!todo.isEmpty()) {
            BigInteger n = todo.removeLast();
            for (int i = 0; i < bases.size() && !n.equals(BigInteger.ONE); i++) {
                BigInteger b = bases.get(i);
                BigInteger g = n.gcd(b);
                if (!g.equals(BigInteger.ONE) && !n.equals(b)) {
                    bases.remove(i);
                    todo.add(g);
                    todo.add(b.divide(g));
                    todo.add(n.divide(g));
                    n = BigInteger.ONE;
                } else if (n.equals(b)) {
                    n = BigInteger.ONE;
                }
            }
            if (!n.equals(BigInteger.ONE)) {
                bases.add(n);
            }
        }
        List<Map<Base, Integer>> out = new ArrayList<>();
        for (var m : all) {
            Map<Base, Integer> rewritten = new LinkedHashMap<>();
            m.forEach((base, number) -> {
                if (!(base instanceof Base.Whole w) || w.value().equals(BigInteger.ONE)) {
                    rewritten.merge(base, number, ledger::add);
                    return;
                }
                for (BigInteger b : bases) {
                    int k = 0;
                    for (BigInteger n = w.value(); n.mod(b).signum() == 0; n = n.divide(b)) {
                        k++;
                    }
                    if (k > 0) {
                        int part = k == 1 ? number : isOne(number) ? ledger.whole(k) : ledger.multiply(ledger.whole(k), number);
                        rewritten.merge(new Base.Whole(b), part, ledger::add);
                    }
                }
            });
            out.add(rewritten);
        }
        return out;
    }
}

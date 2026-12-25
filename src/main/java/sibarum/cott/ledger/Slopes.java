package sibarum.cott.ledger;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The reading that moves one entry and says what the others do. If {@code x} becomes {@code x + s}, an entry that mentions it
 * becomes {@code c0 + c1 * s + c2 * s^2 + ...}, and that is worked out exactly up to some power of {@code s}. Nothing is made
 * small and there are no limits: each {@code c} follows from the ones before it by the same rules as any other value.
 *
 * <p>Only what mentions {@code x} moves with it. The side of a pair, or an entry that mentions itself, moves so that it goes on
 * fitting. It can do so in one way as long as no other side is at the same place.
 *
 * <p>Answers are entries, written into the ledger, so that any other reading can be asked about them.
 */
public final class Slopes {

    private final Ledger ledger;
    private final Algebra algebra;

    /** Two entries that come to the same thing are the same place. */
    private record Place(int x, Meaning at) {}

    /** What was already put somewhere else, so that a side put there twice is the same side. */
    private final Map<Place, Map<Integer, Integer>> moved = new HashMap<>();

    private static final class Stopped extends Exception {
        private static final long serialVersionUID = 1L;
        private final transient Meaning meaning;

        Stopped(Meaning meaning) {
            super(null, null, false, false);
            this.meaning = meaning;
        }

        static Stopped unsettled(String why) {
            return new Stopped(new Meaning.Unsettled(why));
        }
    }

    public Slopes(Ledger ledger) {
        this.ledger = ledger;
        this.algebra = new Algebra(ledger);
    }

    /**
     * The value of {@code y}, its slope as {@code x} moves, the slope of the slope, and so on: {@code order + 1} entries. They
     * are taken where {@code x} is.
     */
    public Answer<List<Integer>> slopes(int y, int x, int order) {
        return read(y, x, order, true);
    }

    /** The same where {@code x} is put {@code at} some value. {@code x} may be an unknown with no definition. */
    public Answer<List<Integer>> slopes(int y, int x, int at, int order) {
        Map<Integer, Integer> there = there(y, x, at);
        return read(put(y, x, there), there.get(x), order, true);
    }

    /** What stands before each power of {@code s} when {@code x} becomes {@code x + s}. */
    public Answer<List<Integer>> series(int y, int x, int order) {
        return read(y, x, order, false);
    }

    /** The same where {@code x} is put {@code at} some value. */
    public Answer<List<Integer>> series(int y, int x, int at, int order) {
        Map<Integer, Integer> there = there(y, x, at);
        return read(put(y, x, there), there.get(x), order, false);
    }

    /**
     * {@code y} written again with {@code at} in place of {@code x}. This is the entry whose slopes are taken there, so settling
     * which side it is settles its slopes too.
     */
    public int put(int y, int x, int at) {
        return put(y, x, there(y, x, at));
    }

    private Answer<List<Integer>> read(int y, int x, int order, boolean slopes) {
        if (order < 0) {
            throw new IllegalArgumentException("the order cannot be negative");
        }
        try {
            List<Form> start = new ArrayList<>(List.of(exact(x), Form.ONE));
            List<Form> series = new Walk(order + 1, Map.of(x, start)).at(y);
            List<Integer> out = new ArrayList<>();
            Rational times = Rational.ONE;
            for (int k = 0; k <= order; k++) {
                if (slopes && k > 0) {
                    times = times.times(Rational.of(k));
                }
                out.add(write(series.get(k).scale(times)));
            }
            return Answer.of(Set.of(List.copyOf(out)));
        } catch (Stopped e) {
            return switch (e.meaning) {
                case Meaning.Nothing _ -> Answer.of(Set.of());
                case Meaning.Unsettled u -> Answer.unsettled(Set.of(), u.why());
                default -> Answer.unsettled(Set.of(), "it uses an entry that could be anything");
            };
        } catch (Algebra.TooLarge e) {
            return Answer.unsettled(Set.of(), e.getMessage());
        }
    }

    private Form exact(int id) throws Stopped {
        Meaning m = algebra.meaning(id);
        if (m instanceof Meaning.Exact e) {
            return e.form();
        }
        throw new Stopped(m);
    }

    // ---- moving ----

    /** One way of moving some entries, as series cut off after {@code length} parts, and what it does to the others. */
    private final class Walk {

        private final int length;
        private final Map<Integer, List<Form>> moving = new HashMap<>();
        private final Map<Integer, List<Form>> known = new HashMap<>();

        Walk(int length, Map<Integer, List<Form>> moving) {
            this.length = length;
            moving.forEach((id, series) -> this.moving.put(id, fit(series, length)));
        }

        List<Form> at(int id) throws Stopped {
            List<Form> out = moving.get(id);
            if (out == null) {
                out = known.get(id);
            }
            if (out == null) {
                out = work(id);
                known.put(id, out);
            }
            return out;
        }

        private List<Form> work(int id) throws Stopped {
            // Where nothing has moved yet, every entry has to be good by itself.
            Form value = exact(id);
            if (!moves(id)) {
                return fit(List.of(value), length);
            }
            return switch (ledger.entry(id)) {
                case Entry.Whole _ -> throw new IllegalStateException("a whole number mentions nothing");
                case Entry.Closed c -> c.op() == Op.ADD ? plus(at(c.left()), at(c.right())) : times(at(c.left()), at(c.right()));
                case Entry.Completed c -> c.op() == Op.ADD ? minus(at(c.total()), at(c.side())) : over(at(c.total()), at(c.side()));
                case Entry.Acted a -> a.join() == Op.ADD ? times(at(a.number()), at(a.value())) : power(a);
                case Entry.Opened o -> side(o, value);
                case Entry.Unknown _ -> {
                    int definition = ledger.definition(id).orElseThrow();
                    yield algebra.mentions(definition, id, new HashSet<>()) ? itself(id, value, definition) : at(definition);
                }
            };
        }

        private boolean moves(int id) {
            return moving.keySet().stream().anyMatch(x -> algebra.mentions(id, x, new HashSet<>()));
        }

        private List<Form> power(Entry.Acted a) throws Stopped {
            if (moves(a.number())) {
                throw Stopped.unsettled("the slope of a power by its exponent needs a logarithm");
            }
            // The power itself was worked out, so this is a whole number and not a large one.
            int n = exact(a.number()).constant().num().intValueExact();
            List<Form> one = fit(List.of(Form.ONE), length);
            List<Form> base = at(a.value());
            List<Form> out = one;
            for (int i = Math.abs(n); i > 0; i--) {
                out = times(out, base);
            }
            return n < 0 ? over(one, out) : out;
        }

        /** From {@code a * a = sum * a - product}, one power at a time. */
        private List<Form> side(Entry.Opened o, Form value) throws Stopped {
            List<Form> sum = at(o.sum());
            List<Form> product = at(o.product());
            Form apart = inverse(value.plus(value).minus(sum.getFirst()), "the two sides of a pair may meet here");
            List<Form> out = new ArrayList<>(List.of(value));
            for (int k = 1; k < length; k++) {
                Form c = algebra.times(sum.get(k), value).minus(product.get(k));
                for (int i = 1; i < k; i++) {
                    c = c.plus(algebra.times(sum.get(i).minus(out.get(i)), out.get(k - i)));
                }
                out.add(algebra.times(c, apart));
            }
            return out;
        }

        /**
         * An entry that mentions itself. Each part is first left out, which makes the definition miss by some amount. Putting
         * the part in moves both the entry and its definition, so the part is what makes up for the miss.
         */
        private List<Form> itself(int id, Form value, int definition) throws Stopped {
            Map<Integer, List<Form>> alone = new HashMap<>();
            moving.forEach((other, series) -> alone.put(other, List.of(series.getFirst())));
            alone.put(id, List.of(value, Form.ONE));
            Form follows = new Walk(2, alone).at(definition).get(1);
            Form by = inverse(Form.ONE.minus(follows), "what fits #" + id + " may split in two here");
            List<Form> out = new ArrayList<>(List.of(value));
            for (int k = 1; k < length; k++) {
                Map<Integer, List<Form>> so = new HashMap<>(moving);
                so.put(id, out);
                out.add(algebra.times(new Walk(k + 1, so).at(definition).get(k), by));
            }
            return out;
        }

        private Form inverse(Form f, String otherwise) throws Stopped {
            return algebra.inverse(f).orElseThrow(() -> Stopped.unsettled(otherwise));
        }

        private List<Form> plus(List<Form> a, List<Form> b) {
            List<Form> out = new ArrayList<>();
            for (int k = 0; k < length; k++) {
                out.add(a.get(k).plus(b.get(k)));
            }
            return out;
        }

        private List<Form> minus(List<Form> a, List<Form> b) {
            return plus(a, b.stream().map(Form::negate).toList());
        }

        private List<Form> times(List<Form> a, List<Form> b) {
            List<Form> out = new ArrayList<>();
            for (int k = 0; k < length; k++) {
                Form c = Form.ZERO;
                for (int i = 0; i <= k; i++) {
                    c = c.plus(algebra.times(a.get(i), b.get(k - i)));
                }
                out.add(c);
            }
            return out;
        }

        private List<Form> over(List<Form> total, List<Form> side) throws Stopped {
            Form by = inverse(side.getFirst(), "it divides by something that may be zero");
            List<Form> out = new ArrayList<>();
            for (int k = 0; k < length; k++) {
                Form c = total.get(k);
                for (int i = 1; i <= k; i++) {
                    c = c.minus(algebra.times(side.get(i), out.get(k - i)));
                }
                out.add(algebra.times(c, by));
            }
            return out;
        }
    }

    /** Cut off, or filled up with nothing. */
    private static List<Form> fit(List<Form> series, int length) {
        List<Form> out = new ArrayList<>(series.subList(0, Math.min(series.size(), length)));
        out.addAll(Collections.nCopies(length - out.size(), Form.ZERO));
        return out;
    }

    // ---- writing ----

    /** The entry for a value. A side is known by the id of an entry that comes to it. */
    private int write(Form f) {
        Integer sum = null;
        for (var term : f.terms().entrySet()) {
            Integer product = null;
            for (int side : term.getKey()) {
                product = product == null ? side : ledger.multiply(product, side);
            }
            if (product == null || !term.getValue().equals(Rational.ONE)) {
                int number = write(term.getValue());
                product = product == null ? number : ledger.multiply(number, product);
            }
            sum = sum == null ? product : ledger.add(sum, product);
        }
        return sum == null ? ledger.whole(0) : sum;
    }

    private int write(Rational r) {
        int top = ledger.whole(r.num());
        return r.den().equals(BigInteger.ONE) ? top : ledger.divide(top, ledger.whole(r.den()));
    }

    // ---- putting x somewhere ----

    private Map<Integer, Integer> there(int y, int x, int at) {
        // An unknown may still be given a definition that mentions x, so nothing is kept until all of them have one.
        boolean finished = finished(y, x, new HashSet<>());
        Map<Integer, Integer> there = finished && algebra.meaning(at) instanceof Meaning.Exact e
                ? moved.computeIfAbsent(new Place(x, e), _ -> new HashMap<>()) : new HashMap<>();
        if (!there.containsKey(x)) {
            // An entry of its own, so that nothing else that mentions the value moves with it.
            int put = ledger.unknown();
            ledger.define(put, at);
            there.put(x, put);
        }
        return there;
    }

    private boolean finished(int id, int x, Set<Integer> seen) {
        if (id == x || !seen.add(id)) {
            return true;
        }
        return switch (ledger.entry(id)) {
            case Entry.Whole _ -> true;
            case Entry.Closed c -> finished(c.left(), x, seen) && finished(c.right(), x, seen);
            case Entry.Completed c -> finished(c.total(), x, seen) && finished(c.side(), x, seen);
            case Entry.Acted a -> finished(a.number(), x, seen) && finished(a.value(), x, seen);
            case Entry.Opened o -> finished(o.sum(), x, seen) && finished(o.product(), x, seen);
            case Entry.Unknown _ -> ledger.definition(id).isPresent() && finished(ledger.definition(id).getAsInt(), x, seen);
        };
    }

    private int put(int id, int x, Map<Integer, Integer> there) {
        Integer done = there.get(id);
        if (done != null) {
            return done;
        }
        if (!algebra.mentions(id, x, new HashSet<>())) {
            return id;
        }
        int out = switch (ledger.entry(id)) {
            case Entry.Whole _ -> id;
            case Entry.Closed c -> {
                int left = put(c.left(), x, there);
                int right = put(c.right(), x, there);
                yield c.op() == Op.ADD ? ledger.add(left, right) : ledger.multiply(left, right);
            }
            case Entry.Completed c -> {
                int total = put(c.total(), x, there);
                int side = put(c.side(), x, there);
                yield c.op() == Op.ADD ? ledger.subtract(total, side) : ledger.divide(total, side);
            }
            case Entry.Acted a -> ledger.act(a.join(), put(a.number(), x, there), put(a.value(), x, there));
            case Entry.Opened o -> {
                // Both sides at once, so that they stay partners.
                Ledger.Pair pair = ledger.open(put(o.sum(), x, there), put(o.product(), x, there));
                there.putIfAbsent(o.pair(), pair.first());
                there.putIfAbsent(o.pair() + 1, pair.second());
                yield there.get(id);
            }
            case Entry.Unknown _ -> {
                int copy = ledger.unknown();
                there.put(id, copy);
                ledger.define(copy, put(ledger.definition(id).orElseThrow(), x, there));
                yield copy;
            }
        };
        there.put(id, out);
        return out;
    }
}

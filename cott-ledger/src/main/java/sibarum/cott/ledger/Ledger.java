package sibarum.cott.ledger;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;

/**
 * Entries and what has been settled between them. It only grows. Nothing here simplifies, compares or approximates, and
 * writing an entry does not claim that anything fits it. That is left to a reading.
 */
public final class Ledger {

    /** The two sides of an opened pair, by id. */
    public record Pair(int first, int second) {}

    /** A measurement that was made: {@code left} stands to {@code right} as {@code order}. */
    public record Settlement(int left, Order order, int right) {}

    /**
     * Turning by {@code step} from the direction of {@code from} gives the direction of {@code to}. Neither end needs a value.
     */
    public record Link(int from, int to, int step) {}

    /**
     * How two opened pairs stand to each other: {@code first * second} is itself a side of a pair with this sum. Its product is
     * already fixed. Unless the pairs are coupled so that they commute, the order of {@code *} matters.
     */
    public record Coupling(int first, int second, int sum) {}

    /** Two entries that were said to be the same. Only {@link Ordinary}, {@link NoLaws} and {@link Readings} read it. */
    public record Equation(int left, int right) {}

    /** Two entries that were said to differ. Only {@link Ordinary}, {@link Above}, {@link NoLaws} and {@link Readings} read it. */
    public record Difference(int left, int right) {}

    /** {@code low} was said to be below {@code high}, or no higher if this is not {@code strict}. Only {@link Above} reads it. */
    public record Bound(int low, int high, boolean strict) {}

    /**
     * Two entries that were said to face the same general direction, less than a quarter of a turn apart, or not to if this is not {@code is}. Only
     * {@link Above} reads it.
     */
    public record Side(int left, int right, boolean is) {}

    /** What is left of {@code total} when {@code side} was taken from it so often ({@link #rest}). Only {@link Ordinary} and {@link Above} read it. */
    record Rest(int total, int side, int rest) {}

    private final List<Rest> rests = new ArrayList<>();
    private final List<Entry> entries = new ArrayList<>();
    private final Map<Integer, Integer> definitions = new HashMap<>();
    private final List<Equation> equations = new ArrayList<>();
    private final List<Difference> differences = new ArrayList<>();
    private final List<Bound> bounds = new ArrayList<>();
    private final List<Side> sides = new ArrayList<>();
    private final List<Settlement> settlements = new ArrayList<>();
    private final List<Link> links = new ArrayList<>();
    private final List<Coupling> couplings = new ArrayList<>();

    public int whole(long value) {
        return whole(BigInteger.valueOf(value));
    }

    public int whole(BigInteger value) {
        return write(new Entry.Whole(value));
    }

    public int add(int left, int right) {
        return write(new Entry.Closed(Op.ADD, check(left), check(right)));
    }

    public int multiply(int left, int right) {
        return write(new Entry.Closed(Op.MUL, check(left), check(right)));
    }

    /** {@code total - side}, as the completion it is. */
    public int subtract(int total, int side) {
        return write(new Entry.Completed(Op.ADD, check(total), check(side)));
    }

    /** {@code total / side}, as the completion it is. {@code side} may be zero. */
    public int divide(int total, int side) {
        return write(new Entry.Completed(Op.MUL, check(total), check(side)));
    }

/** {@code number} acting on {@code value}, where values are joined by {@code join}. */
public int act(Op join, int number, int value) {
    return write(new Entry.Acted(join, check(number), check(value)));
}

/** {@code base ^ exponent}. */
public int power(int base, int exponent) {
    return act(Op.MUL, exponent, base);
}

/** Two sides that close to {@code sum} and {@code product}. Opening twice gives two unrelated pairs. */
    public Pair open(int sum, int product) {
        check(sum);
        check(product);
        int id = entries.size();
        return new Pair(write(new Entry.Opened(sum, product, id, true)), write(new Entry.Opened(sum, product, id, false)));
    }

    /** An entry to be defined later, so that a definition can mention it. */
    public int unknown() {
        return write(new Entry.Unknown());
    }

    public void define(int unknown, int definition) {
        if (!(entry(unknown) instanceof Entry.Unknown)) {
            throw new IllegalArgumentException("#" + unknown + " is not an unknown");
        }
        check(definition);
        if (definitions.putIfAbsent(unknown, definition) != null) {
            throw new IllegalStateException("#" + unknown + " is already defined");
        }
    }

    /** Says that two entries are the same. Neither has to be an unknown, and there may be any number of these. */
    public void equate(int left, int right) {
        equations.add(new Equation(check(left), check(right)));
    }

    public List<Equation> equations() {
        return List.copyOf(equations);
    }

    /** Says that two entries are not the same. */
    public void differ(int left, int right) {
        differences.add(new Difference(check(left), check(right)));
    }

    public List<Difference> differences() {
        return List.copyOf(differences);
    }

    /** Says that both are real numbers, or made of some side by side ({@link Above}), and that {@code low} is below {@code high}, or no higher if this is not {@code strict}. */
    public void bound(int low, int high, boolean strict) {
        bounds.add(new Bound(check(low), check(high), strict));
        if (strict) {
            differ(low, high);
        }
    }

    /**
     * What is left of {@code total} after taking {@code side} from it a whole number of times, which is at least 0 and less than {@code side}. This says that
     * both are real numbers, and that {@code side} is above zero. {@code (total - rest)/side} is a whole number.
     */
    public int rest(int total, int side) {
        int rest = unknown();
        rests.add(new Rest(check(total), check(side), rest));
        int zero = whole(0);
        bound(total, total, false);
        bound(zero, side, true);
        bound(zero, rest, false);
        bound(rest, side, true);
        return rest;
    }

    /** Says that two entries face the same general direction, so that neither is zero, or that they do not. */
    public void face(int left, int right, boolean is) {
        sides.add(new Side(check(left), check(right), is));
        if (is) {
            int zero = whole(0);
            differ(left, zero);
            differ(right, zero);
        }
    }

    public List<Side> sides() {
        return List.copyOf(sides);
    }

    public List<Rest> rests() {
        return List.copyOf(rests);
    }

    public List<Bound> bounds() {
        return List.copyOf(bounds);
    }

    public Entry entry(int id) {
        return entries.get(check(id));
    }

    public OptionalInt definition(int unknown) {
        Integer d = definitions.get(unknown);
        return d == null ? OptionalInt.empty() : OptionalInt.of(d);
    }

    /** The entries this one mentions, an unknown's definition among them. */
    List<Integer> mentions(int id) {
        return switch (entry(id)) {
            case Entry.Whole _ -> List.of();
            case Entry.Closed c -> List.of(c.left(), c.right());
            case Entry.Completed c -> List.of(c.total(), c.side());
            case Entry.Acted a -> List.of(a.number(), a.value());
            case Entry.Opened o -> List.of(o.sum(), o.product());
            case Entry.Unknown _ -> definition(id).stream().boxed().toList();
        };
    }

    public int size() {
        return entries.size();
    }

    /** How many of them there are. Neither is ever taken back. */
    int definitionsAndEquations() {
        return definitions.size() + equations.size();
    }

    public List<Settlement> settlements() {
        return List.copyOf(settlements);
    }

    /** Writes a link and gives its place in {@link #links}. Whether links agree with each other is left to {@link Loops}. */
    public int link(int from, int to, int step) {
        links.add(new Link(check(from), check(to), check(step)));
        return links.size() - 1;
    }

    public List<Link> links() {
        return List.copyOf(links);
    }

    /** Couples two opened pairs, by one side of each. Only {@link CoupledLoops} reads it. */
    public Coupling couple(int first, int second, int sum) {
        if (!(entry(first) instanceof Entry.Opened a) || !(entry(second) instanceof Entry.Opened b) || a.pair() == b.pair()) {
            throw new IllegalArgumentException("a coupling needs a side from each of two opened pairs");
        }
        Coupling c = new Coupling(first, second, check(sum));
        couplings.add(c);
        return c;
    }

    public List<Coupling> couplings() {
        return List.copyOf(couplings);
    }

    /** Only a reading may record one, after finding it possible. */
    void record(Settlement s) {
        settlements.add(s);
    }

    private int write(Entry e) {
        entries.add(e);
        return entries.size() - 1;
    }

    private int check(int id) {
        if (id < 0 || id >= entries.size()) {
            throw new IllegalArgumentException("no entry #" + id);
        }
        return id;
    }
}

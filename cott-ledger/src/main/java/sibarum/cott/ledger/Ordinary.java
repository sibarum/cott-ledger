package sibarum.cott.ledger;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

/**
 * The reading in which laws belong to values. A value is <em>ordinary</em> until something shows that it is not, and the laws of arithmetic are
 * used only where everything they touch is ordinary. The rest is left with the lines of the ledger, as in {@link NoLaws}.
 *
 * <p>An unknown needs no definition. It is carried along by name, and what is said of it with {@link Ledger#equate} and
 * {@link Ledger#differ} is used wherever it bears on a question. An ordinary value is a number, real or not.
 *
 * <p>These are not ordinary:
 * <ul>
 * <li>what completes a side of zero, as {@code 1/0}. It is new, with its one line, {@code 1/0 * 0 = 1};
 * <li>an unknown that no ordinary value fits, as {@code x = x + 1};
 * <li>what is made from one of those, unless the lines bring it back, as they do {@code 1/0 * 0}.
 * </ul>
 * Where no ordinary value fits, less is given up first. The unknowns are then values whose <em>order</em> matters: {@code *} still groups and
 * goes through {@code +}, but {@code i * j} need not be {@code j * i}, and a product may be zero though neither side is. Ordinary values go past
 * them. What is made from them is like them, unless it comes to an ordinary value. Only if that does not fit either are the lines all there is.
 *
 * <p>So {@code 0/0} could be anything, and an answer that divided by something that may be zero says so as a condition.
 *
 * <p>All is worked out again whenever the ledger has grown. What was ordinary may then not be.
 */
public final class Ordinary {

    /** What an entry comes to, for showing. */
    public enum Kind {
        /** The numbers it can be. */
        NUMBERS,
        /** What it is in terms of unknowns. */
        TERMS,
        /** What it is in terms of unknowns, some of which the order matters for. */
        ORDERED,
        /** Not ordinary, and known only by its lines. */
        NEW,
        /** Two lines cannot both hold. */
        NOTHING,
        /** Could be anything, or was not worked out. */
        UNSETTLED
    }

    /**
     * What was found: {@code values}, any of which it can be, {@code where} that is all that is known of it, and only {@code when} these are
     * so. What a value shows it is divided by is not among those, as {@code 1/x} says by itself what {@code x} may not be.
     */
    public record Found(Kind kind, List<String> values, String where, List<String> when) {

        public Found {
            values = List.copyOf(values);
            when = List.copyOf(when);
        }

        @Override
        public String toString() {
            String out = String.join(" or ", values);
            out = switch (kind) {
                case NUMBERS, TERMS, ORDERED -> out;
                case NEW -> out + " (not an ordinary value)";
                case NOTHING -> "nothing fits: " + out;
                case UNSETTLED -> "not settled: " + out;
            };
            return out + (where == null ? "" : ", where " + where) + (when.isEmpty() ? "" : ", if " + String.join(" and ", when));
        }
    }

    private enum Symbol { ADD, MUL, ACT_ADD, ACT_MUL }

    private record Node(Symbol symbol, int left, int right) {}

    private record Question(Op op, int total, int side) {}

    /**
     * A fraction in the unknowns. {@code sides} is what was divided by to get it, by the entry that did, and is not zero. {@code from} is
     * every unknown it was made from, those that cancelled too.
     */
    private record Value(Poly top, Poly bottom, Map<Integer, Poly> sides, Set<Integer> from) {

        static Value of(Poly p) {
            return new Value(p, Poly.ONE, Map.of(), p.variables());
        }

        /** This one and another, made into something. */
        Value with(Poly top, Poly bottom, Value o) {
            Map<Integer, Poly> all = new TreeMap<>(sides);
            all.putAll(o.sides);
            Set<Integer> both = new TreeSet<>(from);
            both.addAll(o.from);
            return new Value(top, bottom, all, both);
        }

        Value as(Poly top, Poly bottom) {
            return new Value(top, bottom, sides, from);
        }

        boolean isNumber() {
            return top.isNumber() && bottom.isNumber();
        }

        Rational number() {
            return top.number().over(bottom.number());
        }

        /** To know the same fraction by. */
        List<Poly> key() {
            return List.of(top, bottom);
        }

        TreeSet<Integer> variables() {
            TreeSet<Integer> out = top.variables();
            out.addAll(bottom.variables());
            return out;
        }
    }

    /**
     * A polynomial that a line makes zero, what was divided by to say so, and the unknowns in that line. Those it was
     * made {@code from} may be others, where something in it has its value from them.
     */
    private record Line(Poly zero, Map<Integer, Poly> sides, Set<Integer> unknowns, Set<Integer> from) {}

    /** A value in which order may matter. The rest is as in {@link Value}. */
    private record Mixed(Words words, Map<Integer, Poly> sides, Set<Integer> from) {

        Mixed with(Words words, Mixed o) {
            Map<Integer, Poly> all = new TreeMap<>(sides);
            all.putAll(o.sides);
            Set<Integer> both = new TreeSet<>(from);
            both.addAll(o.from);
            return new Mixed(words, all, both);
        }
    }

    /**
     * What a line makes zero where order matters, or says is not if it {@code differs}, and the unknowns behind it. {@code by} is
     * the entry that divides, if it is the line of one, and otherwise below zero.
     */
    private record Ordered(Words zero, Set<Integer> from, boolean differs, int by) {}

    /** A written value, and how tightly it holds together: a sum, a product, a power, or one thing. */
    private record Piece(String text, int holds) {

        String in(int needed) {
            return holds >= needed ? text : "(" + text + ")";
        }
    }

    private static final int SUM = 1;
    private static final int PRODUCT = 2;
    private static final int POWER = 3;
    private static final int ONE_THING = 4;

    static final String NOT_DIFFERENT = "two things that were said to differ are the same";

    /** Names and numbers in a text. */
    private static final Pattern NAMES = Pattern.compile("[\\p{L}_#0-9]+");

    private static final Set<Boolean> EITHER = Set.of(true, false);
    private static final int MAX_NUMBER_POWER = 4096;
    private static final int MAX_ROOT = 64;
    private static final int MAX_DEGREE = 40;
    private static final int MAX_WRITTEN = 100;

    private final Ledger ledger;
    private final IntFunction<String> names;
    /** Whether something else than what is worked out here says that a polynomial is not zero. */
    private Predicate<Poly> isNotZero = _ -> false;
    /** It takes an {@code x}, {@code D}, {@code J} and {@code v}. */
    private static final int MIN_FOR_AREA = 4;
    /** Unknowns that are an area ({@link Areas}), and how large. Such a number is ordinary, though what the lines say it is made of is not. */
    private final Map<Integer, Interval> areas = new TreeMap<>();
    /** Which of them are exactly so many of another. */
    private final List<Areas.Same> sameAreas = new ArrayList<>();
    /** What those are made of, such as {@code J} and {@code D}. No ordinary value fits it, whatever else is said of the areas. */
    private final Set<Integer> behindAreas = new TreeSet<>();


    // ---- what the ledger came to ----

    private List<Integer> built = List.of();
    /** Unknowns that are not ordinary, and entries that divide by zero. */
    private final Set<Integer> off = new HashSet<>();
    /** Unknowns whose order matters, unless they are off as well. */
    private final Set<Integer> loose = new HashSet<>();
    private int[] parent;
    private final Map<Integer, Rational> numbers = new HashMap<>();
    private final Map<Rational, Integer> byNumber = new HashMap<>();
    private final Map<Node, Integer> nodes = new HashMap<>();
    private Value[] own;
    private final Map<Integer, Value> shared = new HashMap<>();
    /** The same where order matters, for entries with no ordinary value. */
    private Mixed[] ownMixed;
    private final Map<Integer, Mixed> sharedMixed = new HashMap<>();
    private Rules rules = new Rules(List.of(), List.of());
    /** Whether something was too long to write out, and there were no rules yet to shorten it. */
    private boolean early;
    private boolean ruled;
    /** Entries that come to something ordinary though what they are made of does not. */
    private final Map<Integer, Value> brought = new HashMap<>();
    /** What the rules said about ordinary unknowns. */
    private final List<Line> told = new ArrayList<>();
    /** Entries that divide by something whose order matters, and what undoes it where that was found. */
    private final Set<Integer> dividing = new TreeSet<>();
    private final Map<Integer, Words> undone = new HashMap<>();
    /** What has to be other than zero for that, if anything. */
    private final Map<Integer, Poly> undoneIf = new HashMap<>();
    /** Below zero, names for one over a polynomial of ordinary unknowns. */
    private final Map<Poly, Integer> under = new LinkedHashMap<>();
    /** Why an entry without a value is not simply new. */
    private String[] open;
    /** What each entry that divides divides by. */
    private final Map<Integer, Poly> divides = new TreeMap<>();
    private List<Line> lines = List.of();
    /** What the lines make zero. */
    private List<Poly> zero = List.of();
    /** What was said not to be zero. */
    private final List<Poly> notZero = new ArrayList<>();
    /** What was already worked out from the same polynomials and sides. */
    private final Map<List<Set<Poly>>, List<Poly>> made = new HashMap<>();
    /** The unknowns that only so many numbers fit, oldest first, and whether a real one does. Worked out when first asked for. */
    private Map<Integer, Boolean> fixed;
    private String clash;
    private String tooLarge;
    private final Turns turns;
    private static final int MAX_WHOLES = 4;
    /** What is known to be a whole number, by what was left over. */
    private final List<Value> wholes = new ArrayList<>();
    /** Where entries are, for those of which that is known. */
    private final Map<Integer, Places.Place> places = new HashMap<>();
    private final Set<Integer> placing = new HashSet<>();

    public Ordinary(Ledger ledger) {
        this(ledger, id -> "#" + id);
    }

    /** The same, with a name for each unknown, for showing only. */
    public Ordinary(Ledger ledger, IntFunction<String> names) {
        this.ledger = ledger;
        this.names = names;
        this.turns = new Turns(ledger);
    }

    /** For the conditions of an answer only: what this says is not zero is not among them. */
    void isNotZero(Predicate<Poly> known) {
        isNotZero = known;
    }

    // ---- questions ----

    /**
     * Whether two entries are the same. Both answers are possible if it depends on unknowns. {@link #when} says what has to be so for it.
     */
    public Answer<Boolean> same(int x, int y) {
        build();
        if (clash != null) {
            return Answer.of(Set.of());
        }
        if (tooLarge != null) {
            return Answer.unsettled(EITHER, tooLarge);
        }
        if (find(x) == find(y)) {
            return Answer.of(Set.of(true));
        }
        if (ledger.differences().stream().anyMatch(d -> find(d.left()) == find(x) && find(d.right()) == find(y)
                || find(d.left()) == find(y) && find(d.right()) == find(x))) {
            return Answer.of(Set.of(false));
        }
        if ((value(x) == null || value(y) == null) && mixed(x) != null && mixed(y) != null) {
            return sameMixed(mixed(x), mixed(y));
        }
        for (int id : new int[] {x, y}) {
            if (mixed(id) == null && open[id] != null) {
                return Answer.unsettled(EITHER, open[id]);
            }
        }
        Value a = value(x);
        Value b = value(y);
        if (a == null || b == null) {
            // A new value is only what its lines say, but an unknown in it may still turn out to be anything.
            return undecided(x) || undecided(y) ? Answer.of(EITHER) : Answer.of(Set.of(false));
        }
        try {
            Collection<Poly> sides = sides(List.of(a, b));
            List<Poly> left = left(sides);
            if (clashes(left)) {
                return Answer.unsettled(EITHER, "what it divides by cannot all be other than 0");
            }
            Poly apart = a.top().times(b.bottom()).minus(b.top().times(a.bottom()));
            return Basis.vanishes(apart, left) ? Answer.of(Set.of(true))
                    : never(apart, left, sides) || isApart(apart) ? Answer.of(Set.of(false)) : isNone(apart, left) ? Answer.of(Set.of(true)) : Answer.of(EITHER);
        } catch (Algebra.TooLarge e) {
            return Answer.unsettled(EITHER, e.getMessage());
        }
    }

    /** Whether it is zero because only so many numbers fit, and where it is shows that it is no other of them. */
    private boolean isNone(Poly p, List<Poly> left) {
        Places.Place is = place(p);
        if (is == null || !is.isNone()) {
            return false;
        }
        int it = Basis.SPARE - 1;
        List<Poly> all = new ArrayList<>(left);
        all.add(Poly.variable(it).minus(p));
        Poly only = only(all, it).orElse(null);
        if (only == null || !only.part(it, 0).isZero()) {
            return false;
        }
        // z times q(z) is zero, and q is not zero near it.
        Poly rest = Basis.divide(once(only, it), Poly.variable(it));
        Places.Place at = Places.Place.of(Rational.ZERO);
        for (int k = rest.degree(it); k >= 0; k--) {
            Poly part = rest.part(it, k);
            at = at.times(is).plus(Places.Place.of(part.isZero() ? Rational.ZERO : part.number()));
        }
        return at.isSome();
    }

    /** What has to be other than zero for an answer about these entries. Empty if nothing does. */
    public List<String> when(int... ids) {
        build();
        List<Value> values = new ArrayList<>();
        for (int id : ids) {
            if (clash != null || tooLarge != null || mixed(id) == null) {
                return List.of();
            }
            values.add(value(id) != null ? value(id) : new Value(Poly.ZERO, Poly.ONE, sides(mixed(id)), Set.of()));
        }
        try {
            return ids.length > 1 && find(ids[0]) == find(ids[1]) ? List.of() : conditions(sides(values), Poly.ONE);
        } catch (Algebra.TooLarge e) {
            return List.of();
        }
    }

    /** The numbers that fit an unknown, each between two fractions, and whether all that fit are real. */
    record Fits(List<Rational[]> numbers, boolean allReal) {}

    /** What some entries come to, but for those that are not known, and what {@link Above} needs to go on from there. */
    record Shapes(Map<Integer, Words> words, Rules rules, Map<Integer, Poly> under, Map<Integer, Fits> fits, Map<Integer, Raised> powers,
            List<Words> wholes) {}

    /** A power that is not worked out, by its base and its exponent. */
    record Raised(Words base, Words exponent) {}

    /** Whether there is a power whose exponent is not a fraction. */
    boolean hasOpenPowers() {
        build();
        for (int id = 0; id < ledger.size() && clash == null && tooLarge == null; id++) {
            if (isPower(id) && !value(((Entry.Acted) ledger.entry(id)).number()).isNumber()) {
                return true;
            }
        }
        return false;
    }

    Shapes shapes(Collection<Integer> ids) {
        build();
        if (tooLarge != null) {
            throw new Algebra.TooLarge(tooLarge);
        }
        Map<Integer, Words> found = new HashMap<>();
        for (int id : ids) {
            if (mixed(id) != null) {
                found.put(id, mixed(id).words());
            }
        }
        Map<Integer, Raised> powers = new TreeMap<>();
        for (int id = 0; id < ledger.size() && powers.size() < Powers.MAX_POWERS; id++) {
            if (isPower(id)) {
                Entry.Acted a = (Entry.Acted) ledger.entry(id);
                if (value(a.number()).isNumber() && value(a.value()).isNumber()) {
                    continue;
                }
                powers.put(id, new Raised(mixed(a.value()).words(), mixed(a.number()).words()));
            }
        }
        Rules all = rules(loose.isEmpty() ? List.of() : ordered());
        Map<Integer, Poly> names = new HashMap<>();
        under.forEach((p, id) -> names.put(id, p));
        List<Words> more = new ArrayList<>();
        under(names.keySet(), more);
        all = more.isEmpty() ? all : all.with(more.toArray(Words[]::new));
        if (all.clashes()) {
            throw new Algebra.TooLarge("what it divides by cannot all be other than 0");
        }
        for (var e : found.entrySet()) {
            e.setValue(all.reduce(e.getValue()));
        }
        List<Words> counted = wholes.stream().map(w -> mixed(w).words()).map(all::reduce).filter(Words::isOrdinary).distinct().toList();
        Rules last = all;
        powers.replaceAll((_, p) -> new Raised(last.reduce(p.base()), last.reduce(p.exponent())));
        Map<Integer, Fits> fits = new TreeMap<>();
        TreeSet<Integer> unknowns = new TreeSet<>();
        zero.forEach(p -> unknowns.addAll(p.variables()));
        for (int id : unknowns) {
            boolean root = isPositiveRoot(id);
            if (id >= 0 && (root || ledger.entry(id) instanceof Entry.Unknown)) {
                only(zero, id).filter(p -> p.degree(id) <= MAX_DEGREE).ifPresent(p -> fits.put(id, fits(once(p, id), id, root)));
            }
        }
        return new Shapes(found, all, names, fits, powers, counted);
    }

    /** The root of a positive number is the positive one. If the exponent is not known to be real the power can be anything. */
    private boolean isPositiveRoot(int id) {
        return id >= 0 && ledger.entry(id) instanceof Entry.Acted a && value(a.value()) != null && value(a.number()) != null && value(a.number()).isNumber()
                && value(a.value()).isNumber() && value(a.value()).number().signum() > 0;
    }

    /** Whether anything is known to be a whole number. */
    boolean hasWholes() {
        build();
        return clash == null && tooLarge == null && !wholes.isEmpty();
    }

    // ---- where parts of a turn are ----

    /** Where a number written with roots and powers of -1 is, or {@code null} if there is anything else in it. */
    private Places.Place place(Poly p) {
        Places.Place out = Places.Place.of(Rational.ZERO);
        for (var term : p.terms().entrySet()) {
            Places.Place product = Places.Place.of(term.getValue());
            for (var of : term.getKey().entrySet()) {
                Places.Place is = place(of.getKey());
                for (int n = 0; is != null && n < of.getValue(); n++) {
                    product = product.times(is);
                }
                if (is == null) {
                    return null;
                }
            }
            out = out.plus(product);
        }
        return out;
    }

    private Places.Place place(int id) {
        if (id < 0 || id >= ledger.size()) {
            return null;
        }
        Places.Place known = places.get(id);
        if (known != null || !placing.add(id)) {
            return known;
        }
        try {
            Turns.Base is = base(id);
            for (int other = 0; is == null && ledger.entry(id) instanceof Entry.Unknown && other < ledger.size(); other++) {
                is = find(other) == find(id) ? base(other) : null;
            }
            Places.Place turned = is == null ? null : Places.of(is.turn().times(Rational.of(2)));
            Interval size = turned == null || is.size().isZero() ? null
                    : is.degree() == 1 ? Interval.of(is.size(), Places.BITS)
                    : Powers.power(Interval.of(is.size(), Places.BITS), Interval.of(Rational.of(1, is.degree()), Places.BITS));
            Places.Place out = size != null ? turned.times(new Places.Place(size, Interval.of(Rational.ZERO, Places.BITS)))
                    : is == null ? solved(id, zero) : null;
            if (out == null && ledger.entry(id) instanceof Entry.Acted a && isPower(id) && value(a.number()).isNumber() && value(a.value()).isNumber()
                    && value(a.value()).number().signum() > 0) {
                // The base is a number by what the lines say.
                Interval root = Powers.power(Interval.of(value(a.value()).number(), Places.BITS), Interval.of(value(a.number()).number(), Places.BITS));
                out = root == null ? null : new Places.Place(root, Interval.of(Rational.ZERO, Places.BITS));
            }
            if (out == null && ledger.entry(id) instanceof Entry.Acted a && isPower(id) && value(a.number()) != null && value(a.number()).isNumber()) {
                // The power of a number above zero is above zero.
                Interval base = real(value(a.value()));
                Interval root = base == null ? null : Powers.power(base, Interval.of(value(a.number()).number(), Places.BITS));
                out = root == null ? null : new Places.Place(root, Interval.of(Rational.ZERO, Places.BITS));
            }
            if (out != null) {
                places.put(id, out);
            }
            return out;
        } finally {
            placing.remove(id);
        }
    }

    /** A number by its size and turn, or {@code null}. A power of -1 may be too small a part of a turn for {@link Turns}. */
    private Turns.Base base(int id) {
        Turns.Base is = turns.asBase(id).orElse(null);
        if (is != null || !(ledger.entry(id) instanceof Entry.Acted a) || !isPower(id) || !value(a.number()).isNumber()
                || !value(a.value()).isNumber() || !value(a.value()).number().equals(Rational.of(-1))) {
            return is;
        }
        return new Turns.Base(Rational.ONE, 1, value(a.number()).number().times(Rational.of(1, 2)));
    }

    /** Where an unknown is if the lines say it by others of which that is known. */
    private Places.Place solved(int id, List<Poly> lines) {
        for (Poly p : saidBy(id, lines)) {
            if (p.degree(id) == 1) {
                Places.Place by = place(p.part(id, 1));
                Places.Place rest = by == null || !by.isSome() ? null : place(p.part(id, 0).scale(Rational.of(-1)));
                Places.Place out = rest == null ? null : rest.over(by);
                if (out != null) {
                    return out;
                }
            }
            int n = p.degree(id);
            if (n > 1 && isSaidAboveZero(id) && IntStream.range(1, n).allMatch(k -> p.part(id, k).isZero())) {
                // Of the numbers with this power only one is above zero.
                Value of = value(id) == null ? null : value(id).as(p.part(id, 0).scale(Rational.of(-1)), p.part(id, n));
                Interval root = of == null || real(of) == null ? null : Powers.power(real(of), Interval.of(Rational.of(1, n), Places.BITS));
                if (root != null) {
                    return new Places.Place(root, Interval.of(Rational.ZERO, Places.BITS));
                }
            }
        }
        return null;
    }

    /** The lines, with an unknown said by those that are known by themselves, if it can be. */
    private List<Poly> saidBy(int id, List<Poly> lines) {
        TreeSet<Integer> open = new TreeSet<>();
        lines.forEach(p -> open.addAll(p.variables()));
        open.removeIf(v -> v == id || v < ledger.size() && v >= 0 && base(v) != null);
        return new Basis(lines, List.of(List.of(id), List.copyOf(open))).polys();
    }

    private boolean isSaidAboveZero(int id) {
        return ledger.bounds().stream().anyMatch(b -> find(b.high()) == find(id) && value(b.low()) != null && value(b.low()).isNumber()
                && value(b.low()).number().signum() >= 0);
    }

    /** Bounds on a value that is certainly a real number, if it is known where it is, or {@code null}. */
    private Interval real(Value v) {
        if (v == null || !isReal(v.top()) || !isReal(v.bottom())) {
            return null;
        }
        Places.Place bottom = place(v.bottom());
        Places.Place is = bottom.isSome() ? place(v.top()).over(bottom) : null;
        return is == null ? null : is.across();
    }

    /** Whether it is known where this is, and it is its own mirror image, which has {@code (-1)^(-h)} for {@code (-1)^h}. Being near the real numbers would not do. */
    private boolean isReal(Poly p) {
        Map<Integer, Poly> mirrored = new HashMap<>();
        for (int id : p.variables()) {
            Places.Place at = place(id);
            if (at == null) {
                return false;
            }
            Poly by = at.up().equals(Interval.of(Rational.ZERO, Places.BITS)) ? Poly.variable(id) : mirrored(id, p.variables());
            if (by == null) {
                return false;
            }
            mirrored.put(id, by);
        }
        Poly image = Poly.ZERO;
        for (var term : p.terms().entrySet()) {
            Poly product = Poly.of(term.getValue());
            for (var of : term.getKey().entrySet()) {
                product = product.times(mirrored.get(of.getKey()).power(of.getValue()));
            }
            image = image.plus(product);
        }
        Poly apart = image.minus(p);
        return apart.isZero() || Basis.vanishes(apart, zero);
    }

    /** The mirror image of a power of -1, by another one that is there, or by a power of it, or {@code null}. */
    private Poly mirrored(int id, Set<Integer> others) {
        Turns.Base is = base(id);
        if (is == null || !is.size().equals(Rational.ONE)) {
            return null;
        }
        for (int other : others) {
            Turns.Base o = base(other);
            if (o != null && o.size().equals(Rational.ONE) && o.turn().plus(is.turn()).den().equals(BigInteger.ONE)) {
                return Poly.variable(other);
            }
        }
        // It comes to 1 after so many times.
        BigInteger times = is.turn().den();
        return times.compareTo(BigInteger.valueOf(MAX_DEGREE)) > 0 ? null : Poly.variable(id).power(times.intValue() - 1);
    }

    /** Whether {@code low} is certainly below {@code high}, 1 if so and -1 if it is certainly above. 0 if that is not seen by where they are. */
    int below(int low, int high) {
        build();
        try {
            Interval a = clash != null || tooLarge != null ? null : real(value(low));
            Interval b = a == null ? null : real(value(high));
            return b == null ? 0 : a.high().compareTo(b.low()) < 0 ? 1 : a.low().compareTo(b.high()) > 0 ? -1 : 0;
        } catch (Algebra.TooLarge e) {
            return 0;
        }
    }

    /** The decimal of what is certainly a real number, if it is known where it is, or {@code null}. */
    String about(int x) {
        build();
        try {
            Interval is = clash != null || tooLarge != null ? null : real(value(x));
            BigInteger one = BigInteger.ONE.shiftLeft(Places.BITS);
            return is == null ? null : Readings.between(new Rational(is.low(), one), new Rational(is.high(), one));
        } catch (Algebra.TooLarge e) {
            return null;
        }
    }

    /** Open powers of -1 of which it is known where they are, and for how many halves of a turn that is, from 0 to 2. */
    Map<Integer, Interval> turned() {
        build();
        Map<Integer, Interval> out = new TreeMap<>();
        for (int id = 0; id < ledger.size() && clash == null && tooLarge == null; id++) {
            if (isPower(id) && ledger.entry(id) instanceof Entry.Acted a && !value(a.number()).isNumber() && Map.of(Powers.TURN, Rational.of(1, 2)).equals(madeOf(a.value()))) {
                Places.Place at = solved(id, zero);
                if (at != null) {
                    out.put(id, at.halves());
                }
            }
        }
        return out;
    }

    /** How far one goes along the other, times how far that is, or {@code null} if it is not known where both are. */
    Interval along(int a, int b) {
        build();
        Places.Place x = clash != null || tooLarge != null ? null : at(a);
        Places.Place y = x == null ? null : at(b);
        return y == null ? null : x.across().times(y.across()).plus(x.up().times(y.up()));
    }

    private Places.Place at(int id) {
        Value v = value(id);
        Places.Place top = v == null ? null : place(v.top());
        Places.Place bottom = top == null ? null : place(v.bottom());
        return bottom == null || !bottom.isSome() ? null : top.over(bottom);
    }

    /** Whether it is certainly not zero, by where it is. */
    private boolean isApart(Poly p) {
        Places.Place is = place(p);
        return is != null && is.isSome();
    }

    /** Of the numbers that fit, the one that it is, if where it is shows that. */
    Found placed(int x, Found found) {
        Value v = clash != null || tooLarge != null ? null : value(x);
        if (found.kind() != Kind.NUMBERS || found.values().size() < 2 || v == null) {
            return found;
        }
        Places.Place top = place(v.top());
        Places.Place bottom = place(v.bottom());
        if (top == null || bottom == null || !bottom.isSome()) {
            return possible(v, found);
        }
        List<String> real = found.values().stream().filter(s -> !s.endsWith("real")).toList();
        for (String s : real) {
            // Those that are no fractions are shown to so many digits.
            Rational r = fraction(s);
            Places.Place apart = top.plus(bottom.times(Places.Place.of(r.negate())));
            boolean near = real.stream().filter(o -> !o.equals(s)).allMatch(o -> top.plus(bottom.times(Places.Place.of(fraction(o).negate()))).isSome());
            if (near && isShown(s) ? isNear(apart, r) : apart.isNone()) {
                return new Found(found.kind(), List.of(s), found.where(), found.when());
            }
        }
        return found;
    }

    /** Without the numbers that an unknown cannot be, by where the others in its lines are. */
    private Found possible(Value v, Found found) {
        Integer id = alone(v);
        if (id == null) {
            return found;
        }
        List<Poly> about;
        List<String> out = new ArrayList<>(found.values());
        try {
            about = saidBy(id, zero).stream().filter(p -> p.degree(id) > 0 && p.variables().stream().allMatch(o -> o.equals(id) || place(o) != null)).toList();
        } catch (Algebra.TooLarge e) {
            return found;
        }
        out.removeIf(s -> !s.endsWith("real") && about.stream().anyMatch(p -> isApart(p, id, fraction(s), isShown(s))));
        return out.isEmpty() || out.size() == found.values().size() ? found : new Found(found.kind(), out, found.where(), found.when());
    }

    /** Whether {@code p} is certainly not zero with this number for {@code id}, or with any near it if only its first digits are shown. */
    private boolean isApart(Poly p, int id, Rational r, boolean isShown) {
        Rational within = isShown ? r.abs().times(Rational.of(1, 10_000_000_000L)) : Rational.ZERO;
        Places.Place is = new Places.Place(new Interval(Interval.of(r.minus(within), Places.BITS).low(), Interval.of(r.plus(within), Places.BITS).high(), Places.BITS),
                Interval.of(Rational.ZERO, Places.BITS));
        Places.Place at = Places.Place.of(Rational.ZERO);
        for (int k = p.degree(id); k >= 0; k--) {
            at = at.times(is).plus(place(p.part(id, k)));
        }
        return at.isSome();
    }

    /** What the entry is a zero of, each once, in {@code it}, or {@code null} if nothing was found. */
    private Poly zeros(int x, int it) {
        Value v = value(x);
        List<Poly> all = new ArrayList<>(left(sides(List.of(v))));
        all.add(Poly.variable(it).times(v.bottom()).minus(v.top()));
        return only(all, it).filter(p -> p.degree(it) <= MAX_DEGREE).map(p -> once(p, it)).orElse(null);
    }

    /** The fractions among the numbers that fit an ordinary entry, if only so many do. */
    List<Rational> fractions(int x) {
        build();
        if (clash != null || tooLarge != null || value(x) == null) {
            return List.of();
        }
        try {
            int it = Basis.SPARE - 1;
            Poly only = value(x).isNumber() ? null : zeros(x, it);
            return value(x).isNumber() ? List.of(value(x).number()) : only == null ? List.of() : fractions(only, it);
        } catch (Algebra.TooLarge e) {
            return List.of();
        }
    }

    /** The polynomial in 0 with the fewest powers that this is a zero of, or {@code null} if none was found. */
    Poly least(int x) {
        int it = Basis.SPARE - 1;
        Poly only = zeros(x, it);
        if (only == null) {
            return null;
        }
        Poly out = Poly.ZERO;
        for (Rational r : fractions(only, it)) {
            only = Basis.divide(only, Poly.variable(it).minus(Poly.of(r)));
        }
        for (int k = 0; k <= only.degree(it); k++) {
            out = out.plus(only.part(it, k).times(Poly.variable(0).power(k)));
        }
        return out;
    }

    private static Rational fraction(String text) {
        String[] parts = text.split("/");
        if (parts.length == 2) {
            return new Rational(new BigInteger(parts[0]), new BigInteger(parts[1]));
        }
        BigDecimal d = new BigDecimal(text);
        return d.scale() <= 0 ? new Rational(d.toBigIntegerExact(), BigInteger.ONE) : new Rational(d.unscaledValue(), BigInteger.TEN.pow(d.scale()));
    }

    private static boolean isShown(String text) {
        return text.contains(".") || text.contains("E");
    }

    private static boolean isNear(Places.Place apart, Rational r) {
        // Twelve digits are shown.
        Rational within = r.abs().plus(Rational.of(1, 1000)).times(Rational.of(1, 1_000_000_000L));
        BigInteger most = Interval.of(within, Places.BITS).high();
        return java.util.stream.Stream.of(apart.across(), apart.up()).allMatch(i -> i.low().abs().max(i.high().abs()).compareTo(most) < 0);
    }

    private static Fits fits(Poly p, int x, boolean positive) {
        List<Rational[]> out = new ArrayList<>();
        Poly rest = p;
        for (Rational r : fractions(p, x)) {
            out.add(new Rational[] {r, r});
            rest = Basis.divide(rest, Poly.variable(x).minus(Poly.of(r)));
        }
        if (!rest.isNumber()) {
            RealRoots roots = roots(rest, x);
            BigInteger one = BigInteger.ONE.shiftLeft(160);
            for (int k = 0; k < roots.count(); k++) {
                Interval i = roots.bounds(k, 160);
                out.add(new Rational[] {new Rational(i.low(), one), new Rational(i.high(), one)});
            }
        }
        boolean all = positive || out.size() == p.degree(x);
        if (positive) {
            out.removeIf(n -> n[1].signum() <= 0);
        }
        return new Fits(List.copyOf(out), all);
    }

    /** Why an entry that has no value has none, or {@code null} if it is simply not ordinary. */
    String open(int id) {
        build();
        return tooLarge != null ? tooLarge : open[id];
    }

    String nameOf(int id) {
        return name(id);
    }

    String nameOf(Ledger.Rest r) {
        build();
        return "(" + typed(r.total(), new HashSet<>()).in(PRODUCT) + " % " + typed(r.side(), new HashSet<>()).in(POWER) + ")";
    }

    /** Whether the laws may be used for this entry. */
    public boolean isOrdinary(int x) {
        build();
        return clash == null && tooLarge == null && value(x) != null;
    }

    /** The entry worked out as far as the lines allow. */
    public Found read(int x) {
        build();
        if (clash != null) {
            return found(Kind.NOTHING, clash);
        }
        if (tooLarge != null) {
            return found(Kind.UNSETTLED, tooLarge);
        }
        Value v = value(x);
        if (v == null && mixed(x) != null) {
            try {
                return readMixed(x, mixed(x));
            } catch (Algebra.TooLarge e) {
                return found(Kind.UNSETTLED, e.getMessage());
            }
        }
        if (v == null && open[x] != null) {
            return found(Kind.UNSETTLED, open[x]);
        }
        if (v == null) {
            return found(Kind.NEW, typed(x, new HashSet<>()).text());
        }
        try {
            return read(x, v);
        } catch (Algebra.TooLarge e) {
            return found(Kind.UNSETTLED, e.getMessage());
        }
    }

    /**
     * The same, but an unknown that came to no more than its own name is worked out again to say what it is in terms of those written before it,
     * if the lines settle that. It takes longer. Only older ones are used, so that no two are each given by the other.
     */
    public Found solve(int x) {
        Found found = read(x);
        if (found.kind() != Kind.ORDERED || !(ledger.entry(x) instanceof Entry.Unknown)) {
            return found;
        }
        Mixed m = mixed(x);
        try {
            Words out = rules(m.words()).reduce(m.words());
            Integer letter = letter(out);
            if (letter == null) {
                return found;
            }
            Words is = rules(out).without(letter, out);
            if (!is.letters().stream().allMatch(l -> l < letter)) {
                return found;
            }
            Rules.Over over = fraction(is);
            return over.top().letters().contains(letter) ? found
                    : new Found(Kind.ORDERED, List.of(text(over).text()), null, conditions(sides(m).values(), over.bottom()));
        } catch (Algebra.TooLarge e) {
            return found;
        }
    }

    /** The letter that this is and nothing else, or {@code null}. */
    private static Integer letter(Words w) {
        return w.letters().size() == 1 && w.equals(Words.letter(w.letters().first())) ? w.letters().first() : null;
    }

    /** Whether an entry rests on one that divides by something whose order matters. */
    private boolean undoes(int id, Set<Integer> seen) {
        return seen.add(id) && (dividing.contains(id) || !(ledger.entry(id) instanceof Entry.Unknown)
                && ledger.mentions(id).stream().anyMatch(m -> undoes(m, seen)));
    }

    private Answer<Boolean> sameMixed(Mixed a, Mixed b) {
        try {
            Words apart = a.words().minus(b.words());
            Rules all = rules(apart);
            Words left = all.reduce(apart);
            if (left.isZero()) {
                return Answer.of(Set.of(true));
            }
            if (left.isNumber() || all.with(left).clashes()) {
                return Answer.of(Set.of(false));
            }
            // What an unknown is may only be found by solving for it.
            for (Words side : List.of(a.words(), b.words())) {
                Integer letter = letter(all.reduce(side));
                if (letter != null) {
                    Words solved = all.without(letter, apart);
                    if (solved.isNumber()) {
                        return Answer.of(Set.of(solved.isZero()));
                    }
                }
            }
            return Answer.of(EITHER);
        } catch (Algebra.TooLarge e) {
            return Answer.unsettled(EITHER, e.getMessage());
        }
    }

    private Found readMixed(int x, Mixed m) {
        Rules all = rules(m.words());
        Words out = all.reduce(m.words());
        Rules.Over over = fraction(out);
        String text = text(over).text();
        String typed = typed(x, new HashSet<>()).text();
        boolean undoes = undoes(x, new HashSet<>());
        if (!undoes && size(typed, x, all) < size(text) && out.equals(multiplied(m.words(), all))) {
            // Multiplying it out made it longer, and nothing that was said made it shorter.
            return new Found(Kind.ORDERED, List.of(typed), null, conditions(sides(m).values(), over.bottom()));
        }
        return out.equals(m.words()) && size(typed) <= size(text) && !undoes ? found(Kind.ORDERED, typed)
                : new Found(Kind.ORDERED, List.of(text), null, conditions(sides(m).values(), over.bottom()));
    }

    /** Every letter put as what it stands for, and multiplied out, with nothing else that was said. */
    private static Words multiplied(Words w, Rules all) {
        Words out = Words.ZERO;
        for (var t : w.terms().entrySet()) {
            Words product = new Words(Map.of(new Words.Term(t.getKey().ordinary(), List.of()), t.getValue()));
            for (int letter : t.getKey().word()) {
                product = product.times(all.reduce(Words.letter(letter)));
            }
            out = out.plus(product);
        }
        return out;
    }

    /** How many names and numbers a typed text would have with every unknown in it put as what it stands for. */
    private long size(String typed, int x, Rules all) {
        Map<String, Long> sizes = new HashMap<>();
        for (int id : unknowns(x)) {
            if (value(id) == null && mixed(id) != null) {
                sizes.put(name(id), size(text(all.reduce(Words.letter(id))).text()));
            }
        }
        return NAMES.matcher(typed).results().mapToLong(n -> sizes.getOrDefault(n.group(), 1L)).sum();
    }

    /** What was divided by to get this, and to say what the unknowns in it are. */
    private Map<Integer, Poly> sides(Mixed m) {
        Map<Integer, Poly> out = new TreeMap<>(m.sides());
        List<Integer> todo = new ArrayList<>(m.words().letters());
        Set<Integer> seen = new HashSet<>();
        while (!todo.isEmpty()) {
            int at = find(todo.removeLast());
            if (!seen.add(at)) {
                continue;
            }
            for (int id = 0; id < ledger.size(); id++) {
                if (find(id) == at && ownMixed[id] != null) {
                    out.putAll(ownMixed[id].sides());
                    todo.addAll(ownMixed[id].words().letters());
                }
            }
        }
        return out;
    }

    /** Why two lines cannot both hold, or {@code null} if all can. */
    public String clash() {
        build();
        return clash;
    }

    private static Found found(Kind kind, String text) {
        return new Found(kind, List.of(text), null, List.of());
    }

    private Found read(int x, Value v) {
        if (v.isNumber()) {
            return found(Kind.NUMBERS, v.number().toString());
        }
        Collection<Poly> sides = sides(List.of(v));
        List<Poly> left = left(sides);
        if (clashes(left)) {
            return found(Kind.UNSETTLED, "what it divides by cannot all be other than 0");
        }
        Value raw = shorter(v);
        List<List<Integer>> asked = order(x, raw, left);
        Optional<Found> numbers = numbers(raw, left, conditions(sides, Poly.ONE), x);
        if (numbers.isPresent() && numbers.get().kind() == Kind.NUMBERS) {
            return numbers.get();
        }
        Basis basis = new Basis(left, asked);
        Poly top = basis.reduce(raw.top());
        Poly bottom = basis.reduce(raw.bottom());
        Optional<Poly> turned = Basis.reciprocal(bottom, left, asked);
        Value out = shorter(turned.isPresent() ? v.as(basis.reduce(top.times(turned.get())), Poly.ONE) : v.as(top, bottom));
        String where = null;
        if (out.top().equals(raw.top()) && out.bottom().equals(raw.bottom())) {
            Integer alone = alone(raw);
            if (alone != null && numbers.isPresent()) {
                return numbers.get();
            }
            Poly least = alone == null ? null : least(basis, alone);
            if (least == null) {
                // No line bears on it, so it stays as it was typed unless something shorter says the same.
                String typed = typed(x, new HashSet<>()).text();
                String text = text(raw).text();
                boolean other = ledger.entry(x) instanceof Entry.Unknown && alone != null && alone != x;
                return !other && size(typed) <= size(text) ? found(Kind.TERMS, typed) : new Found(Kind.TERMS, List.of(text), null, conditions(sides, raw.bottom()));
            }
            if (least.degree(alone) == 1) {
                Poly front = least.part(alone, 1);
                sides = new ArrayList<>(sides);
                sides.add(front);
                out = shorter(v.as(least.part(alone, 0).scale(Rational.of(-1)), front));
            } else {
                where = equation(least, alone, name(alone));
            }
        }
        return new Found(Kind.TERMS, List.of(text(out).text()), where, conditions(sides, out.bottom()));
    }

    /**
     * Which unknowns to say by which others. Those asked about go first, so that they are said by the rest. Those that only so many numbers
     * fit go last, the oldest at the very end, so that with {@code i * i = -1} and {@code z = 1 + i} it is {@code z} that is said by {@code i}.
     */
    private List<List<Integer>> order(int x, Value v, List<Poly> left) {
        List<List<Integer>> out = new ArrayList<>();
        TreeSet<Integer> others = v.variables();
        left.forEach(p -> others.addAll(p.variables()));
        others.removeAll(fixed().keySet());
        for (int id : unknowns(x)) {
            if (ledger.entry(id) instanceof Entry.Unknown && !fixed().containsKey(id)) {
                out.add(List.of(id));
                others.remove(id);
            }
        }
        out.add(List.copyOf(others));
        List<Integer> last = new ArrayList<>(fixed().keySet());
        last.reversed().forEach(id -> out.add(List.of(id)));
        return out;
    }

    private Map<Integer, Boolean> fixed() {
        if (fixed == null) {
            fixed = new TreeMap<>();
            TreeSet<Integer> all = new TreeSet<>();
            zero.forEach(p -> all.addAll(p.variables()));
            for (int id : all) {
                if (ledger.entry(id) instanceof Entry.Unknown) {
                    only(zero, id).filter(p -> p.degree(id) <= MAX_DEGREE)
                            .ifPresent(p -> fixed.put(id, roots(once(p, id), id).count() > 0));
                }
            }
        }
        return fixed;
    }

    /** What is known of one unknown without any other. */
    static Optional<Poly> only(List<Poly> zero, int unknown) {
        TreeSet<Integer> others = new TreeSet<>();
        zero.forEach(p -> others.addAll(p.variables()));
        others.remove(unknown);
        return new Basis(zero, List.of(List.copyOf(others))).polys().stream()
                .filter(p -> p.variables().equals(Set.of(unknown))).findFirst();
    }

    /** The unknown that is all of this, or {@code null}. */
    private static Integer alone(Value v) {
        TreeSet<Integer> all = v.variables();
        return all.size() == 1 && v.bottom().equals(Poly.ONE) && v.top().equals(Poly.variable(all.first())) ? all.first() : null;
    }

    /** What is known of an unknown, by the lowest power of it. If that is one, what is in front may be zero, but not always. */
    private static Poly least(Basis basis, int unknown) {
        Poly out = null;
        for (Poly p : basis.polys()) {
            int n = p.degree(unknown);
            if (n > 0 && (out == null || n < out.degree(unknown))
                    && (n > 1 || !Basis.vanishes(p.part(unknown, 1), basis.polys()))) {
                out = p;
            }
        }
        return out;
    }

    // ---- numbers ----

    /** If only so many numbers fit, those. If none of them is real there is nothing to show but what it is a zero of. */
    private Optional<Found> numbers(Value v, List<Poly> left, List<String> when, int x) {
        if (v.isNumber()) {
            return Optional.of(new Found(Kind.NUMBERS, List.of(v.number().toString()), null, when));
        }
        if (left.isEmpty()) {
            return Optional.empty();
        }
        int it = Basis.SPARE - 1;
        List<Poly> all = new ArrayList<>(left);
        all.add(Poly.variable(it).times(v.bottom()).minus(v.top()));
        Optional<Poly> only = only(all, it);
        if (only.isEmpty() || only.get().degree(it) > MAX_DEGREE) {
            return Optional.empty();
        }
        Poly p = once(only.get(), it);
        Map<Rational, String> out = new TreeMap<>(Collections.reverseOrder());
        Poly every = p;
        for (Rational r : fractions(p, it)) {
            out.put(r, r.toString());
            p = Basis.divide(p, Poly.variable(it).minus(Poly.of(r)));
        }
        String where = null;
        if (!p.isNumber()) {
            Integer alone = alone(v);
            RealRoots roots = roots(p, it);
            boolean positive = alone != null && isPositiveRoot(alone);
            for (int k = positive ? roots.count() - 1 : 0; k < roots.count(); k++) {
                Interval i = roots.bounds(k, 160);
                Rational middle = new Rational(i.low().add(i.high()), BigInteger.ONE.shiftLeft(161));
                out.put(middle, new BigDecimal(middle.num()).divide(new BigDecimal(middle.den()), new MathContext(12)).toPlainString());
            }
            if (positive) {
                return Optional.of(new Found(Kind.NUMBERS, List.copyOf(out.values()), null, when));
            }
            Piece name = alone == null ? typed(x, new HashSet<>()) : new Piece(name(alone), ONE_THING);
            where = equation(every, it, name.in(ONE_THING));
            int unreal = p.degree(it) - roots.count();
            if (out.isEmpty()) {
                return Optional.of(new Found(Kind.TERMS, List.of(name.text()), where + " (no real number)", when));
            }
            if (unreal > 0) {
                List<String> values = new ArrayList<>(out.values());
                values.add(unreal + " that are not real");
                return Optional.of(new Found(Kind.NUMBERS, values, where, when));
            }
        }
        return Optional.of(new Found(Kind.NUMBERS, List.copyOf(out.values()), where, when));
    }

    /** The polynomial with each of its zeros once. */
    static Poly once(Poly p, int x) {

        Map<Map<Integer, Integer>, Rational> slope = new HashMap<>();
        for (int k = 1; k <= p.degree(x); k++) {
            Rational c = p.part(x, k).number().times(Rational.of(k));
            if (!c.isZero()) {
                slope.put(k == 1 ? Map.of() : Map.of(x, k - 1), c);
            }
        }
        return Basis.divide(p, Basis.gcd(p, new Poly(slope)));
    }

    static RealRoots roots(Poly p, int x) {
        List<Form> parts = new ArrayList<>();
        for (int k = 0; k <= p.degree(x); k++) {
            parts.add(Form.of(p.part(x, k).number()));
        }
        return new RealRoots(new Algebra(new Ledger()), parts, f -> f.constant().signum());
    }

    /** The zeros that are fractions. Such a zero times the number in front is whole, so each real zero is narrowed to one candidate. */
    static List<Rational> fractions(Poly p, int x) {
        List<Rational> out = new ArrayList<>();
        Poly whole = p.scale(p.whole());
        BigInteger front = whole.part(x, p.degree(x)).number().num().abs();
        RealRoots roots = roots(p, x);
        for (int k = 0; k < roots.count(); k++) {
            int bits = front.bitLength() + 4;
            Interval i = roots.bounds(k, bits);
            BigInteger near = i.low().add(i.high()).multiply(front).add(BigInteger.ONE.shiftLeft(bits)).shiftRight(bits + 1);
            Rational r = new Rational(near, front);
            Rational at = Rational.ZERO;
            for (int n = p.degree(x); n >= 0; n--) {
                at = at.times(r).plus(p.part(x, n).number());
            }
            // The candidate may be the zero beside this one, which has its own turn.
            if (at.isZero() && !out.contains(r)) {
                out.add(r);
            }
        }
        return out;
    }

    // ---- conditions ----

    /** What was divided by to get these, and to say what the lines say of the unknowns in them. */
    private Collection<Poly> sides(List<Value> values) {
        Set<Poly> out = new LinkedHashSet<>();
        Set<Integer> about = new HashSet<>();
        for (Value v : values) {
            out.addAll(v.sides().values());
            about.addAll(v.variables());
            v.sides().values().forEach(p -> about.addAll(p.variables()));
        }
        Set<Line> seen = new HashSet<>();
        for (boolean more = true; more;) {
            more = false;
            for (Line l : lines) {
                if (!seen.contains(l) && !Collections.disjoint(l.unknowns(), about)) {
                    seen.add(l);
                    about.addAll(l.unknowns());
                    out.addAll(l.sides().values());
                    more = true;
                }
            }
        }
        out.removeIf(Poly::isNumber);
        return out;
    }

    /** What is zero where none of these is. */
    private List<Poly> left(Collection<Poly> sides) {
        List<Poly> out = zero;
        for (Poly s : sides) {
            out = Basis.without(out, s);
        }
        return out;
    }

    /** Whether {@code p} is zero nowhere that these are and nothing is that was said not to be. */
    private boolean never(Poly p, List<Poly> zero) {
        return never(p, zero, List.of());
    }

    /** The same, where none of {@code sides} is zero either. */
    private boolean never(Poly p, List<Poly> zero, Collection<Poly> sides) {
        if (p.isNumber() || Basis.never(p, zero)) {
            return !p.isZero();
        }
        List<Poly> with = new ArrayList<>(zero);
        with.add(p);
        List<Poly> not = new ArrayList<>(notZero);
        not.addAll(sides);
        for (Poly d : not) {
            with = Basis.without(with, d);
        }
        return clashes(with);
    }

    private static boolean clashes(List<Poly> zero) {
        return zero.size() == 1 && zero.getFirst().isNumber();
    }

    /** What has to be so for none of these to be zero, but for what can be seen from {@code shown}, which stands below in the answer. */
    private List<String> conditions(Collection<Poly> sides, Poly shown) {
        Set<String> out = new LinkedHashSet<>();
        Basis basis = new Basis(zero);
        Set<Poly> seen = new HashSet<>();
        for (Poly side : bases(sides)) {
            if (never(side, zero) || !seen.add(basis.reduce(side)) || isApart(side) || isNotZero.test(side)) {
                continue;
            }
            Poly p = side;
            Map<Integer, Integer> common = null;
            for (Map<Integer, Integer> m : p.terms().keySet()) {
                if (common == null) {
                    common = new HashMap<>(m);
                } else {
                    common.keySet().retainAll(m.keySet());
                }
            }
            for (int id : new TreeSet<>(common.keySet())) {
                while (p.part(id, 0).isZero()) {
                    p = Basis.divide(p, Poly.variable(id));
                }
                if (!shows(shown, Poly.variable(id))) {
                    out.add(text(Poly.variable(id)).text() + " is not 0");
                }
            }
            if (!p.isNumber() && !shows(shown, p)) {
                p = once(p);
                Words sign = Words.of(p);
                out.add(text(p.scale(sign.terms().get(sign.lead()).signum() < 0 ? p.whole().negate() : p.whole())).text() + " is not 0");
            }
        }
        return List.copyOf(out);
    }

    /** Whether {@code shown} is zero wherever {@code p} is. */
    private boolean shows(Poly shown, Poly p) {
        List<Poly> with = new ArrayList<>(zero);
        with.add(p);
        return !shown.isNumber() && Basis.vanishes(shown, with);
    }

    /** With everything that goes into it more than once only once, as that is zero in the same places. */
    private static Poly once(Poly p) {
        Poly out = p;
        for (int id : p.variables()) {
            if (out.degree(id) > 1) {
                Poly slope = Poly.ZERO;
                for (int k = 1; k <= out.degree(id); k++) {
                    slope = slope.plus(out.part(id, k).times(Poly.variable(id).power(k - 1)).scale(Rational.of(k)));
                }
                out = Basis.divide(out, Basis.gcd(out, slope));
            }
        }
        return out;
    }

    // ---- building ----

    private void build() {
        List<Integer> now = new ArrayList<>(List.of(ledger.size(), ledger.equations().size(), ledger.differences().size()));
        for (int id = 0; id < ledger.size(); id++) {
            if (ledger.entry(id) instanceof Entry.Unknown) {
                now.add(ledger.definition(id).orElse(-1));
            }
        }
        if (now.equals(built)) {
            return;
        }
        built = now;
        fixed = null;
        places.clear();
        areas.clear();
        sameAreas.clear();
        behindAreas.clear();
        work();
        if (clash == null && tooLarge == null && loose.size() >= MIN_FOR_AREA) {
            areas.putAll(found());
            if (!areas.isEmpty()) {
                // Those are ordinary after all.
                work();
            }
        }
    }

    /**
     * Whether two different numbers were said to be the same. What is made of numbers and nothing else is one number, whatever laws hold for
     * the unknowns: {@code 2^(1/2)} is about 1.41 and not 3. An unknown that was said to be such a number is that one.
     */
    private boolean isTwoNumbers() {
        Map<Integer, Places.Place> is = new HashMap<>();
        Map<Integer, Rational> exact = new HashMap<>();
        Set<Integer> done = new HashSet<>();
        for (boolean changed = true; changed;) {
            changed = false;
            for (int id = 0; id < ledger.size(); id++) {
                Rational r = exact(id, exact);
                Places.Place at = done.contains(id) ? null : r != null ? Places.Place.of(r) : place(id, is, exact);
                if (at == null) {
                    continue;
                }
                done.add(id);
                changed = true;
                Places.Place other = is.putIfAbsent(find(id), at);
                if (other != null && other.plus(at.times(Places.Place.of(Rational.of(-1)))).isSome()) {
                    return true;
                }
                if (r != null) {
                    exact.putIfAbsent(find(id), r);
                }
            }
        }
        return false;
    }

    /** The fraction that an entry is made to be by its parts, if those are fractions, or {@code null}. */
    private Rational exact(int id, Map<Integer, Rational> known) {
        return switch (ledger.entry(id)) {
            case Entry.Whole w -> new Rational(w.value(), BigInteger.ONE);
            case Entry.Closed c -> table(symbol(c.op()), known.get(find(c.left())), known.get(find(c.right())), false);
            case Entry.Completed c -> table(symbol(c.op()), known.get(find(c.total())), known.get(find(c.side())), true);
            case Entry.Acted a when a.join() == Op.ADD -> table(Symbol.MUL, known.get(find(a.number())), known.get(find(a.value())), false);
            default -> null;
        };
    }

    private static Rational table(Symbol symbol, Rational a, Rational b, boolean back) {
        if (a == null || b == null || back && symbol == Symbol.MUL && b.isZero()) {
            return null;
        }
        Rational out = symbol == Symbol.ADD ? back ? a.minus(b) : a.plus(b) : back ? a.over(b) : a.times(b);
        return Math.max(out.num().bitLength(), out.den().bitLength()) > MAX_NUMBER_POWER ? null : out;
    }

    /** Where an entry is by where its parts are, or {@code null} if that is not known. */
    private Places.Place place(int id, Map<Integer, Places.Place> known, Map<Integer, Rational> exact) {
        return switch (ledger.entry(id)) {
            case Entry.Closed c -> joined(c.op(), known.get(find(c.left())), known.get(find(c.right())), false);
            case Entry.Completed c -> joined(c.op(), known.get(find(c.total())), known.get(find(c.side())), true);
            case Entry.Acted a when a.join() == Op.ADD -> joined(Op.MUL, known.get(find(a.number())), known.get(find(a.value())), false);
            case Entry.Acted a -> known.get(find(a.value())) == null || known.get(find(a.number())) == null ? null
                    : raised(known.get(find(a.value())), known.get(find(a.number())), exact.get(find(a.number())));
            default -> null;
        };
    }

    private static Places.Place joined(Op op, Places.Place a, Places.Place b, boolean back) {
        if (a == null || b == null) {
            return null;
        }
        return op == Op.ADD ? a.plus(back ? b.times(Places.Place.of(Rational.of(-1))) : b) : back ? a.over(b) : a.times(b);
    }

    /** From the shortest way round to the base. {@code n} is the exponent if it is a fraction. */
    private static Places.Place raised(Places.Place base, Places.Place exponent, Rational n) {
        if (n != null && n.den().equals(BigInteger.ONE) && n.abs().num().compareTo(BigInteger.valueOf(MAX_ROOT)) <= 0) {
            Places.Place out = Places.Place.of(Rational.ONE);
            for (int k = n.abs().num().intValue(); k > 0; k--) {
                out = out.times(base);
            }
            return n.signum() < 0 ? Places.Place.of(Rational.ONE).over(out) : out;
        }
        Interval none = Interval.of(Rational.ZERO, Places.BITS);
        if (!base.up().equals(none) || !exponent.up().equals(none)) {
            return null;
        }
        boolean below = base.across().high().signum() < 0;
        Places.Place turned = below ? n == null ? null : Places.of(n) : Places.Place.of(Rational.ONE);
        Interval size = turned == null ? null : Powers.power(below ? base.across().negate() : base.across(), exponent.across());
        return size == null ? null : turned.times(new Places.Place(size, none));
    }

    /** Whether a power of a number other than zero was said to be zero, which none is. */
    private boolean hasNoPower() {
        for (int id = 0; id < ledger.size(); id++) {
            Rational is = numbers.get(find(id));
            if (is != null && is.isZero() && isPower(id) && value(((Entry.Acted) ledger.entry(id)).value()).isNumber()
                    && !value(((Entry.Acted) ledger.entry(id)).value()).top().isZero()) {
                return true;
            }
        }
        return false;
    }

    private void work() {
        off.clear();
        loose.clear();
        // Otherwise a line about an area, such as y pi = 2, could be blamed for what D and J do.
        loose.addAll(behindAreas);
        made.clear();
        tooLarge = null;
        try {
            while (!attempt()) {
                // Something more was found not to be ordinary, so what rested on it is worked out again.
            }
            if (clash == null && (hasNoPower() || isTwoNumbers())) {
                clash = Above.CLASH;
            }
        } catch (Algebra.TooLarge e) {
            tooLarge = e.getMessage();
        }
    }

    private Map<Integer, Interval> found() {
        try {
            Areas all = new Areas(rules, Map.of());
            Map<Integer, Interval> out = all.numbers(asSaid());
            out.keySet().removeIf(id -> !(ledger.entry(id) instanceof Entry.Unknown));
            all.same().stream().filter(s -> out.containsKey(s.letter()) && (s.other() < 0 || out.containsKey(s.other()))).forEach(sameAreas::add);
            if (!out.isEmpty()) {
                behindAreas.addAll(all.behind());
                behindAreas.removeAll(out.keySet());
                behindAreas.retainAll(loose);
            }
            return out;
        } catch (Algebra.TooLarge e) {
            return Map.of();
        }
    }

    /** Unknowns as they were said to be something whose order matters. Other lines may have put it differently, as {@code b^2 = pi} does. Each is zero. */
    private List<Words> asSaid() {
        List<Words> out = new ArrayList<>();
        for (int id = 0; id < ledger.size(); id++) {
            if (!(ledger.entry(id) instanceof Entry.Unknown) || off.contains(id)) {
                continue;
            }
            for (int other = 0; other < ledger.size(); other++) {
                if (find(other) == find(id) && ownMixed[other] != null) {
                    out.add(Words.letter(id).minus(ownMixed[other].words()));
                }
            }
        }
        return out;
    }

    /** Whether there is enough whose order matters for there to be an area. */
    boolean mayHaveAreas() {
        build();
        return loose.size() >= MIN_FOR_AREA;
    }

    /** The unknowns that are an area, and how large each is. */
    Map<Integer, Interval> areas() {
        build();
        return areas;
    }

    /** Works everything out, unless something is found not to be ordinary that was taken to be. */
    private boolean attempt() {
        clash = null;
        zero = List.of();
        notZero.clear();
        rules = new Rules(List.of(), List.of());
        early = false;
        ruled = false;
        brought.clear();
        told.clear();
        undone.clear();
        undoneIf.clear();
        under.clear();
        write();
        while (true) {
            int before = lost();
            close();
            if (clash != null) {
                return !onlyByLaws() || lost() == before;
            }
            evaluate();
            if (lost() > before) {
                return false;
            }
            lines = lines();
            lines.addAll(told);
            zero = zero(lines);
            reasons();
            if (spread() || dividesByZero()) {
                return false;
            }
            if (clashes(zero)) {
                List<Line> least = least(lines);
                Set<Integer> from = new TreeSet<>();
                least.forEach(l -> from.addAll(l.from()));
                blame(from);
                if (lost() == before) {
                    least.forEach(l -> from.addAll(l.unknowns()));
                    blame(from);
                }
                return lost() == before && stuck();
            }
            boolean more = false;
            if (!loose.isEmpty()) {
                List<Ordered> ordered = ordered();
                rules = rules(ordered);
                if (rules.clashes()) {
                    if (cannotDivide(ordered)) {
                        return false;
                    }
                    blame(atFault(ordered));
                    return lost() == before && stuck();
                }
                if (nothingSaid(ordered)) {
                    return false;
                }
                more = settleMixed() | early;
                early = false;
                ruled = true;
                if (lost() > before) {
                    return false;
                }
            }
            if (!settle() && !more) {
                Set<Integer> far = turnedTooFar();
                if (far.isEmpty()) {
                    return true;
                }
                blame(far);
                return lost() == before && stuck();
            }
        }
    }

    /**
     * The unknowns in the base of a power that the lines put where no such power is. A base is at most half a turn round from 1, so with an exponent
     * {@code n} between -1 and 1 its power is at most {@code n} times that, and from -1/2 to 1/2 it does not point to the left, nor does a sum of these.
     */
    private Set<Integer> turnedTooFar() {
        Map<Integer, Rational> all = new TreeMap<>();
        for (int id = 0; id < ledger.size(); id++) {
            if (isPower(id) && ledger.entry(id) instanceof Entry.Acted a && value(a.number()).isNumber()
                    && value(a.number()).number().abs().compareTo(Rational.ONE) < 0 && !unknowns(a.value()).isEmpty()) {
                all.put(id, value(a.number()).number().abs());
            }
        }
        if (all.isEmpty()) {
            return Set.of();
        }
        // Where things are was found with other lines, and may be found with others again.
        places.clear();
        Set<Integer> out = new TreeSet<>();
        try {
            for (var power : all.entrySet()) {
                Places.Place at = at(power.getKey());
                if (at != null && at.isPast(Places.of(power.getValue()))) {
                    out.addAll(unknowns(((Entry.Acted) ledger.entry(power.getKey())).value()));
                    return out;
                }
            }
            all.values().removeIf(n -> n.compareTo(Rational.of(1, 2)) > 0);
            for (Poly p : zero) {
                Set<Integer> roots = cannotBeLeft(p, all.keySet());
                if (!roots.isEmpty()) {
                    roots.forEach(id -> out.addAll(unknowns(((Entry.Acted) ledger.entry(id)).value())));
                    return out;
                }
            }
            return out;
        } catch (Algebra.TooLarge e) {
            return Set.of();
        } finally {
            if (!out.isEmpty()) {
                places.clear();
            }
        }
    }

    /** Those of {@code roots} that are in {@code p}, if it cannot be zero since they and all that is with them point to one side. */
    private Set<Integer> cannotBeLeft(Poly p, Set<Integer> roots) {
        Set<Integer> out = new TreeSet<>();
        Interval rest = Interval.of(Rational.ZERO, Places.BITS);
        int side = 0;
        for (var term : p.terms().entrySet()) {
            int id = term.getKey().size() == 1 && term.getKey().values().iterator().next() == 1 ? term.getKey().keySet().iterator().next() : -1;
            if (id >= 0 && roots.contains(id)) {
                int sign = term.getValue().signum();
                if (side == -sign) {
                    return Set.of();
                }
                side = sign;
                out.add(id);
            } else if (id < 0 || !isUpOrDown(id)) {
                Places.Place is = place(new Poly(Map.of(term.getKey(), term.getValue())));
                if (is == null) {
                    return Set.of();
                }
                rest = rest.plus(is.across());
            }
        }
        return side > 0 && rest.low().signum() > 0 || side < 0 && rest.high().signum() < 0 ? out : Set.of();
    }

    /** Whether its square is a number below zero, whichever of the two it is. */
    private boolean isUpOrDown(int id) {
        Poly square = new Basis(zero).reduce(Poly.variable(id).power(2));
        return square.isNumber() && !square.isZero() && square.number().signum() < 0;
    }

    /** Goes up whenever more is given up. */
    private int lost() {
        return off.size() + loose.size();
    }

    /** Gives up the order of those that were ordinary, or if there are none, every law. */
    private void blame(Set<Integer> all) {
        boolean gone = false;
        Set<Integer> unknowns = new TreeSet<>(all);
        unknowns.removeAll(areas.keySet());
        for (int id : unknowns) {
            if (ledger.entry(id) instanceof Entry.Unknown && !off.contains(id)) {
                gone |= loose.add(id);
            }
        }
        if (!gone) {
            off.addAll(unknowns);
        }
    }

    /** Nothing in the lines at fault is left to blame. Says whether that is the end of it. */
    private boolean stuck() {
        int before = lost();
        if (onlyByLaws() && lost() > before) {
            return false;
        }
        clash = clash == null ? Above.CLASH : clash;
        return true;
    }

    /**
     * Whether it takes a law to make the lines disagree. If so nothing is wrong with them, and something was taken to be ordinary that is
     * not. As it is not known what, no unknown is then.
     */
    private boolean onlyByLaws() {
        String was = clash;
        clash = null;
        write();
        close();
        if (clash != null) {
            return false;
        }
        clash = was;
        for (int id = 0; id < ledger.size(); id++) {
            if (ledger.entry(id) instanceof Entry.Unknown || ledger.entry(id) instanceof Entry.Opened) {
                off.add(id);
            }
        }
        return true;
    }

    /** The lines as they are, which hold for every value. */
    private void write() {
        int n = ledger.size();
        parent = new int[n];
        numbers.clear();
        byNumber.clear();
        nodes.clear();
        for (int id = 0; id < n; id++) {
            parent[id] = id;
        }
        for (int id = 0; id < n; id++) {
            switch (ledger.entry(id)) {
                case Entry.Whole w -> number(id, new Rational(w.value(), BigInteger.ONE));
                case Entry.Closed c -> node(symbol(c.op()), c.left(), c.right(), id);
                case Entry.Completed c -> node(symbol(c.op()), id, c.side(), c.total());
                // Whatever the exponent is.
                case Entry.Acted a when a.join() == Op.MUL && turns.asBase(a.value())
                        .filter(b -> b.size().equals(Rational.ONE) && b.turn().isZero()).isPresent() -> number(id, Rational.ONE);
                case Entry.Acted a -> node(a.join() == Op.ADD ? Symbol.ACT_ADD : Symbol.ACT_MUL, a.number(), a.value(), id);
                case Entry.Opened o -> {
                    if (o.first()) {
                        node(Symbol.ADD, id, id + 1, o.sum());
                        node(Symbol.MUL, id, id + 1, o.product());
                    }
                }
                case Entry.Unknown _ -> {
                    if (ledger.definition(id).isPresent()) {
                        merge(id, ledger.definition(id).getAsInt());
                    }
                }
            }
        }
        ledger.equations().forEach(e -> merge(e.left(), e.right()));
    }

    /** What every entry comes to from its parts, wherever those are ordinary. */
    private void evaluate() {
        int n = ledger.size();
        own = new Value[n];
        open = new String[n];
        shared.clear();
        divides.clear();
        dividing.clear();
        ownMixed = new Mixed[n];
        sharedMixed.clear();
        for (boolean changed = true; changed;) {
            changed = false;
            for (int id = 0; id < n; id++) {
                if (own[id] == null && open[id] == null) {
                    try {
                        own[id] = work(id);
                    } catch (Algebra.TooLarge e) {
                        open[id] = e.getMessage();
                    }
                    if (own[id] == null) {
                        own[id] = brought.get(id);
                    }
                    if (own[id] != null) {
                        shared.putIfAbsent(find(id), own[id]);
                        changed = true;
                    }
                }
            }
        }
        for (boolean changed = !loose.isEmpty(); changed;) {
            changed = false;
            for (int id = 0; id < n; id++) {
                // What was brought back still says something of what it is made of.
                if ((own[id] == null || brought.containsKey(id)) && ownMixed[id] == null && open[id] == null) {
                    try {
                        ownMixed[id] = workMixed(id);
                    } catch (Algebra.TooLarge e) {
                        open[id] = e.getMessage();
                    }
                    if (ownMixed[id] != null) {
                        sharedMixed.putIfAbsent(find(id), ownMixed[id]);
                        changed = true;
                    }
                }
            }
        }
        for (int id : dividing) {
            if (ownMixed[id] == null && !off.contains(id)) {
                open[id] = "it divides by what may have nothing to undo it";
            }
        }
    }

    /** Finds every entry whose parts leave it open, whether or not other lines tell its value. */
    private void reasons() {
        for (boolean changed = true; changed;) {
            changed = false;
            for (int id = 0; id < ledger.size(); id++) {
                if (own[id] == null && ownMixed[id] == null && open[id] == null) {
                    open[id] = why(id);
                    changed |= open[id] != null;
                }
            }
        }
    }

    private String why(int id) {
        if (off.contains(id) && ledger.entry(id) instanceof Entry.Completed c) {
            Value total = value(c.total());
            if (total != null && (total.top().isZero() || !clashes(zero) && Basis.vanishes(total.top(), zero))) {
                return "0/0 could be anything";
            }
        }
        if (ledger.entry(id) instanceof Entry.Unknown) {
            return null;
        }
        for (int m : ledger.mentions(id)) {
            if (mixed(m) == null && open[m] != null) {
                return open[m];
            }
        }
        return null;
    }

    /** The value of an entry, or {@code null} if it has none that is ordinary. */
    private Value value(int id) {
        Rational r = numbers.get(find(id));
        return r != null ? Value.of(Poly.of(r)) : own[id] != null ? own[id] : shared.get(find(id));
    }

    /** The value of an entry where order may matter, or {@code null} if it has none. An ordinary value is one of these too. */
    private Mixed mixed(int id) {
        Value v = value(id);
        return v != null ? mixed(v) : ownMixed[id] != null ? ownMixed[id] : sharedMixed.get(find(id));
    }

    private Mixed mixed(Value v) {
        Poly p = v.bottom().isNumber() ? v.top().scale(Rational.ONE.over(v.bottom().number()))
                : v.top().times(over(v.bottom()));
        return new Mixed(Words.of(p), v.sides(), v.from());
    }

    /** One over {@code p}, with a name for one over each unknown that goes into it, and one for what is left. */
    private Poly over(Poly p) {
        Rational by = p.whole();
        Poly rest = p.scale(by);
        Poly out = Poly.of(by);
        for (int id : p.variables()) {
            while (rest.part(id, 0).isZero()) {
                rest = Basis.divide(rest, Poly.variable(id));
                out = out.times(under(Poly.variable(id)));
            }
        }
        return rest.isNumber() ? out.scale(Rational.ONE.over(rest.number())) : out.times(under(rest));
    }

    private Poly under(Poly p) {
        return Poly.variable(under.computeIfAbsent(p, _ -> -10 - under.size()));
    }

    private Mixed workMixed(int id) {
        if (off.contains(id)) {
            return null;
        }
        return switch (ledger.entry(id)) {
            case Entry.Unknown _ -> loose.contains(id) ? new Mixed(Words.letter(id), Map.of(), Set.of(id)) : null;
            case Entry.Closed c -> closeMixed(c.op(), mixed(c.left()), mixed(c.right()));
            case Entry.Completed c when c.op() == Op.ADD -> {
                Mixed side = mixed(c.side());
                yield side == null ? null : closeMixed(Op.ADD, mixed(c.total()),
                        new Mixed(side.words().scale(Rational.of(-1)), side.sides(), side.from()));
            }
            case Entry.Completed c -> closeMixed(Op.MUL, mixed(c.total()), undo(id, c.side()));
            case Entry.Acted a when a.join() == Op.ADD -> closeMixed(Op.MUL, mixed(a.number()), mixed(a.value()));
            case Entry.Acted a -> {
                Value n = value(a.number());
                if (mixed(a.value()) == null || mixed(a.number()) == null) {
                    yield null;
                }
                if (n == null && isOne(a.value())) {
                    yield new Mixed(Words.ONE, mixed(a.number()).sides(), mixed(a.number()).from());
                }
                if (n == null && value(a.value()) != null && madeOf(a.value()) != null) {
                    // It is something of its own, and what it has to do with others is in the lines ({@link #orderedPowers}).
                    Poly base = value(a.value()).top();
                    Mixed exponent = mixed(a.number());
                    Map<Integer, Poly> sides = new TreeMap<>(exponent.sides());
                    sides.putAll(value(a.value()).sides());
                    if (!base.isNumber()) {
                        sides.put(id, base);
                    }
                    Set<Integer> from = new TreeSet<>(exponent.from());
                    from.addAll(value(a.value()).from());
                    yield new Mixed(Words.letter(id), sides, from);
                }
                if (n == null || !n.isNumber() || !n.number().den().equals(BigInteger.ONE)
                        || n.number().abs().compareTo(Rational.of(Algebra.MAX_POWER)) > 0) {
                    throw new Algebra.TooLarge("where order matters only whole powers up to " + Algebra.MAX_POWER + " are worked out");
                }
                Mixed base = n.number().signum() < 0 ? undo(id, a.value()) : mixed(a.value());
                if (base == null) {
                    yield null;
                }
                Words out = Words.ONE;
                for (int k = n.number().abs().num().intValue(); k > 0; k--) {
                    out = out.times(base.words());
                    // The rules may rest on this very entry, so it is written out in full unless that is too long.
                    if (out.terms().size() > MAX_WRITTEN) {
                        early |= !ruled;
                        out = rules.reduce(out);
                    }
                }
                yield new Mixed(out, base.sides(), base.from());
            }
            default -> null;
        };
    }

    private static Mixed closeMixed(Op op, Mixed a, Mixed b) {
        return a == null || b == null ? null
                : a.with(op == Op.ADD ? a.words().plus(b.words()) : a.words().times(b.words()), b);
    }

    /** What {@code side} has to be multiplied by to come to 1, for the entry that divides by it. */
    private Mixed undo(int id, int side) {
        Value v = value(side);
        if (v != null) {
            if (v.top().isZero()) {
                off.add(id);
                return null;
            }
            Map<Integer, Poly> sides = new TreeMap<>(v.sides());
            if (!v.top().isNumber()) {
                divides.put(id, v.top());
                sides.put(id, v.top());
            }
            return mixed(new Value(v.bottom(), v.top(), sides, v.from()));
        }
        Mixed m = mixed(side);
        if (m == null) {
            return null;
        }
        dividing.add(id);
        Words found = undone.get(id);
        if (found == null) {
            return null;
        }
        Map<Integer, Poly> sides = new TreeMap<>(m.sides());
        if (undoneIf.containsKey(id)) {
            divides.put(id, undoneIf.get(id));
            sides.put(id, undoneIf.get(id));
        }
        return new Mixed(found, sides, m.from());
    }

    // ---- what the lines make where order matters ----

    private List<Ordered> ordered() {
        List<Ordered> out = new ArrayList<>();
        Map<Integer, Mixed> first = new HashMap<>();
        for (int id = 0; id < ledger.size(); id++) {
            Mixed m = ownMixed[id];
            if (m != null) {
                // An ordinary value goes before any other, and is what mixed() gives.
                Mixed other = value(id) != null ? mixed(id) : first.putIfAbsent(find(id), m);
                ordered(out, m, other, -1);
            } else if (own[id] == null && ledger.entry(id) instanceof Entry.Completed c && mixed(id) != null) {
                ordered(out, closeMixed(c.op(), mixed(id), mixed(c.side())), mixed(c.total()), dividing.contains(id) ? id : -1);
            }
        }
        for (Ledger.Difference d : ledger.differences()) {
            Mixed a = mixed(d.left());
            Mixed b = mixed(d.right());
            if (a != null && b != null) {
                out.add(new Ordered(a.words().minus(b.words()), a.with(Words.ZERO, b).from(), true, -1));
            }
        }
        orderedPowers(out);
        return out;
    }

    private boolean isMixedPower(int id) {
        return ledger.entry(id) instanceof Entry.Acted a && a.join() == Op.MUL && own[id] == null && ownMixed[id] != null
                && ownMixed[id].words().equals(Words.letter(id));
    }

    /**
     * The same as {@link #powers} where order matters in the exponent. Such a power goes past whatever its exponent goes past, and exponents are only added up if
     * they go past each other.
     */
    private void orderedPowers(List<Ordered> out) {
        List<Integer> all = new ArrayList<>();
        for (int id = 0; id < ledger.size(); id++) {
            if (isMixedPower(id) || isPower(id) && madeOf(((Entry.Acted) ledger.entry(id)).value()) != null) {
                all.add(id);
            }
        }
        if (all.stream().noneMatch(this::isMixedPower) || all.size() > Powers.MAX_POWERS) {
            return;
        }
        Rules known = rules(out);
        if (known.clashes()) {
            return;
        }
        Map<Integer, Words> exponents = new LinkedHashMap<>();
        for (int id : all) {
            exponents.put(id, known.reduce(mixed(((Entry.Acted) ledger.entry(id)).number()).words()));
        }
        Set<Integer> letters = known.letters();
        for (int id : all) {
            if (!isMixedPower(id)) {
                continue;
            }
            Words power = Words.letter(id);
            Words exponent = exponents.get(id);
            Set<Integer> from = ownMixed[id].from();
            List<Words> past = new ArrayList<>(List.of(exponent));
            letters.stream().filter(l -> l != id && isPast(known, exponent, Words.letter(l))).forEach(l -> past.add(Words.letter(l)));
            all.stream().filter(o -> o < id && isMixedPower(o) && isPast(known, exponent, exponents.get(o))).forEach(o -> past.add(Words.letter(o)));
            for (Words w : past) {
                Words zero = power.times(w).minus(w.times(power));
                if (!zero.isZero()) {
                    out.add(new Ordered(zero, from, false, -1));
                }
            }
        }
        Set<List<Integer>> groups = new LinkedHashSet<>();
        for (int first : all) {
            List<Integer> group = new ArrayList<>(List.of(first));
            for (int id : all) {
                if (id != first && group.stream().allMatch(g -> isPast(known, exponents.get(g), exponents.get(id)))) {
                    group.add(id);
                }
            }
            if (group.stream().anyMatch(this::isMixedPower)) {
                groups.add(group.stream().sorted().toList());
            }
        }
        groups.forEach(g -> orderedPowers(out, g, exponents));
    }

    private static boolean isPast(Rules rules, Words a, Words b) {
        return rules.reduce(a.times(b).minus(b.times(a))).isZero();
    }

    private void orderedPowers(List<Ordered> out, List<Integer> group, Map<Integer, Words> exponents) {
        List<Map<Powers.Part, Rational>> rows = new ArrayList<>();
        Map<Object, Words> units = new LinkedHashMap<>();
        for (int id : group) {
            int base = ((Entry.Acted) ledger.entry(id)).value();
            Map<Powers.Part, Rational> row = new HashMap<>();
            madeOf(base).forEach((thing, n) -> {
                exponents.get(id).terms().forEach((t, c) -> row.put(new Powers.Part(thing, t), c.times(n)));
                units.computeIfAbsent(thing, t -> t.equals(Powers.TURN) ? Words.of(Poly.of(Rational.of(-1)))
                        : t instanceof BigInteger p ? Words.of(Poly.of(new Rational(p, BigInteger.ONE))) : mixed(shorter(value(base))).words());
            });
            rows.add(row);
        }
        for (Object thing : units.keySet()) {
            rows.add(Map.of(new Powers.Part(thing, Words.Term.ONE), thing.equals(Powers.TURN) ? Rational.of(1, 2) : Rational.ONE));
        }
        List<Words> made = new ArrayList<>(group.stream().map(id -> isMixedPower(id) ? Words.letter(id) : Words.of(Poly.variable(id))).toList());
        made.addAll(units.values());
        for (int[] times : Powers.relations(rows)) {
            Words left = Words.ONE;
            Words right = Words.ONE;
            Set<Integer> from = new TreeSet<>();
            for (int k = 0; k < times.length; k++) {
                for (int n = Math.abs(times[k]); n > 0; n--) {
                    left = times[k] > 0 ? left.times(made.get(k)) : left;
                    right = times[k] < 0 ? right.times(made.get(k)) : right;
                }
                if (times[k] != 0 && k < group.size()) {
                    from.addAll(mixed(group.get(k)).from());
                }
            }
            Words zero = left.minus(right);
            if (!zero.isZero()) {
                out.add(new Ordered(zero, from, false, -1));
            }
        }
    }

    private static void ordered(List<Ordered> out, Mixed a, Mixed b, int by) {
        if (a != null && b != null && !a.words().equals(b.words())) {
            out.add(new Ordered(a.words().minus(b.words()), a.with(Words.ZERO, b).from(), false, by));
        }
    }

    private Rules rules(List<Ordered> ordered) {
        List<Words> all = new ArrayList<>(zero.stream().map(Words::of).toList());
        List<Words> not = new ArrayList<>();
        ordered.forEach(o -> (o.differs() ? not : all).add(o.zero()));
        TreeSet<Integer> names = new TreeSet<>();
        all.forEach(w -> names.addAll(w.unknowns()));
        for (Words w : not) {
            names.addAll(w.unknowns());
            // What is ordinary and not zero can be divided by.
            if (w.isOrdinary() && !w.isNumber() && w.unknowns().stream().allMatch(id -> id >= 0)) {
                names.addAll(over(w.ordinary()).variables());
            }
        }
        under(names, all);
        return new Rules(all, not);
    }

    /** The rules, with what is known of any fraction in {@code about}. */
    private Rules rules(Words about) {
        List<Words> more = new ArrayList<>();
        under(about.unknowns(), more);
        return more.isEmpty() ? rules : rules.with(more.toArray(Words[]::new));
    }

    private void under(Set<Integer> names, List<Words> to) {
        under.forEach((p, id) -> {
            if (names.contains(id)) {
                to.add(Words.of(p.times(Poly.variable(id)).minus(Poly.ONE)));
            }
        });
    }

    /** Finds what divides by something that nothing undoes, by the other lines. Then no other line is to blame for it. */
    private boolean cannotDivide(List<Ordered> ordered) {
        if (ordered.stream().allMatch(o -> o.by() < 0)) {
            return false;
        }
        Rules others = rules(ordered.stream().filter(o -> o.by() < 0).toList());
        boolean out = false;
        for (Ordered o : others.clashes() ? List.<Ordered>of() : ordered) {
            if (o.by() >= 0) {
                Words side = mixed(((Entry.Completed) ledger.entry(o.by())).side()).words();
                out |= others.cannotBeUndone(others.reduce(side)) && off.add(o.by());
            }
        }
        return out;
    }

    /** The unknowns behind lines that clash, none of which can be left out. */
    private Set<Integer> atFault(List<Ordered> ordered) {
        List<Ordered> out = new ArrayList<>(ordered);
        // Those that say nothing of order are seldom to blame. They go together, as there may be too many lines to try each.
        List<Ordered> ofOrder = ordered.stream().filter(o -> !o.zero().isOrdinary()).toList();
        if (ofOrder.size() < ordered.size() && rules(ofOrder).clashes()) {
            out = new ArrayList<>(ofOrder);
        }
        for (Ordered o : out.size() > 12 ? List.<Ordered>of() : List.copyOf(out)) {
            List<Ordered> without = new ArrayList<>(out);
            without.remove(o);
            if (rules(without).clashes()) {
                out = without;
            }
        }
        Set<Integer> from = new TreeSet<>();
        out.forEach(o -> from.addAll(o.from()));
        return from;
    }

    /** An unknown that no ordinary value fits, and of which no line says anything else that could be worked out, is known only by its lines. */
    private boolean nothingSaid(List<Ordered> ordered) {
        Set<Integer> said = new HashSet<>();
        ordered.forEach(o -> said.addAll(o.zero().letters()));
        boolean out = false;
        for (int id : loose) {
            out |= !said.contains(id) && value(id) == null && off.add(id);
        }
        return out;
    }

    /** Tells the rest what the rules found. Says whether that was anything new. */
    private boolean settleMixed() {
        boolean out = false;
        Basis basis = new Basis(zero);
        for (Poly p : rules.ordinary()) {
            if (p.variables().stream().allMatch(v -> v >= 0) && !basis.reduce(p).isZero()) {
                Set<Integer> from = new TreeSet<>(p.variables());
                from.addAll(loose);
                told.add(new Line(p, Map.of(), from, from));
                out = true;
            }
        }
        Map<Words, Integer> found = new HashMap<>();
        for (int id = 0; id < ledger.size(); id++) {
            Mixed m = ownMixed[id];
            if (m == null || value(id) != null) {
                continue;
            }
            Words w = rules(m.words()).reduce(m.words());
            if (w.isNumber() && m.sides().isEmpty()) {
                number(id, w.ordinary().number());
                out = true;
            } else if (w.isOrdinary()) {
                out |= brought.put(id, value(w.ordinary(), m)) == null;
            } else if (m.sides().isEmpty()) {
                Integer other = found.putIfAbsent(w, id);
                if (other != null && find(other) != find(id)) {
                    merge(other, id);
                    out = true;
                }
            }
        }
        for (int id : dividing) {
            if (undone.containsKey(id) || off.contains(id)) {
                continue;
            }
            Mixed side = mixed(ledger.entry(id) instanceof Entry.Completed c ? c.side() : ((Entry.Acted) ledger.entry(id)).value());
            Rules all = rules(side.words());
            Words w = all.reduce(side.words());
            Optional<Words> by = all.reciprocal(w);
            if (by.isPresent()) {
                undone.put(id, by.get());
                out = true;
            } else if (all.cannotBeUndone(w)) {
                off.add(id);
            } else {
                Optional<Rules.Over> over = all.reciprocalIf(w);
                if (over.isPresent()) {
                    Poly bottom = value(over.get().bottom(), side).top();
                    if (!bottom.isNumber()) {
                        undoneIf.put(id, bottom);
                    }
                    undone.put(id, over.get().top().times(Words.of(over(over.get().bottom()))));
                    out = true;
                }
            }
        }
        return out;
    }

    /** A polynomial with names for fractions in it, as one fraction. */
    private Value value(Poly p, Mixed m) {
        Poly top = p;
        Poly bottom = Poly.ONE;
        for (var u : under.entrySet()) {
            int n = top.degree(u.getValue());
            if (n > 0) {
                Poly sum = Poly.ZERO;
                for (int k = 0; k <= n; k++) {
                    sum = sum.plus(top.part(u.getValue(), k).times(u.getKey().power(n - k)));
                }
                top = sum;
                bottom = bottom.times(u.getKey().power(n));
            }
        }
        return new Value(top, bottom, m.sides(), m.from());
    }

    private Value work(int id) {
        return switch (ledger.entry(id)) {
            case Entry.Whole w -> Value.of(Poly.of(new Rational(w.value(), BigInteger.ONE)));
            case Entry.Unknown _ -> off.contains(id) || loose.contains(id) ? null : Value.of(Poly.variable(id));
            case Entry.Opened _ -> off.contains(id) ? null : Value.of(Poly.variable(id));
            case Entry.Closed c -> close(c.op(), value(c.left()), value(c.right()));
            case Entry.Completed c when c.op() == Op.ADD -> {
                Value side = value(c.side());
                yield side == null ? null : close(Op.ADD, value(c.total()),
                        side.as(side.top().scale(Rational.of(-1)), side.bottom()));
            }
            case Entry.Completed c -> over(id, value(c.total()), value(c.side()));
            case Entry.Acted a when a.join() == Op.ADD -> close(Op.MUL, value(a.number()), value(a.value()));
            case Entry.Acted a when isOne(a.value()) && value(a.number()) != null -> value(a.value()).with(Poly.ONE, Poly.ONE, value(a.number()));
            case Entry.Acted a -> power(id, value(a.value()), value(a.number()));
        };
    }

    private static Value close(Op op, Value a, Value b) {
        if (a == null || b == null) {
            return null;
        }
        if (op == Op.MUL) {
            return a.with(a.top().times(b.top()), a.bottom().times(b.bottom()), b);
        }
        return a.bottom().equals(b.bottom()) ? a.with(a.top().plus(b.top()), a.bottom(), b)
                : a.with(a.top().times(b.bottom()).plus(b.top().times(a.bottom())), a.bottom().times(b.bottom()), b);
    }

    private Value over(int id, Value total, Value side) {
        if (total == null || side == null || off.contains(id)) {
            return null;
        }
        if (side.top().isZero()) {
            off.add(id);
            return null;
        }
        Value out = total.with(total.top().times(side.bottom()), total.bottom().times(side.top()), side);
        if (!side.top().isNumber()) {
            divides.put(id, side.top());
            out.sides().put(id, side.top());
        }
        return out;
    }

    /** A whole power is worked out. Any other is a value of its own, ordinary if its parts are. */
    private Value power(int id, Value base, Value exponent) {
        if (base == null || exponent == null || off.contains(id)) {
            return null;
        }
        Rational n = exponent.isNumber() ? exponent.number() : null;
        if (n == null || !n.den().equals(BigInteger.ONE)) {
            Value turned = n != null && n.signum() < 0 ? over(id, Value.of(Poly.ONE), base) : base;
            if (turned == null) {
                return null;
            }
            Value out = turned.with(Poly.variable(id), Poly.ONE, exponent);
            out.from().add(id);
            return out;
        }
        if (n.abs().compareTo(Rational.of(Algebra.MAX_POWER)) > 0) {
            throw new Algebra.TooLarge("only whole powers up to " + Algebra.MAX_POWER + " are multiplied out");
        }
        int k = n.abs().num().intValue();
        Value out = new Value(base.top().power(k), base.bottom().power(k), k == 0 ? Map.of() : base.sides(), base.from());
        return n.signum() < 0 ? over(id, Value.of(Poly.ONE), out) : out;
    }

    // ---- what the lines make zero ----

    private List<Line> lines() {
        notZero.clear();
        List<Line> out = new ArrayList<>();
        Map<Integer, Integer> first = new HashMap<>();
        for (int id = 0; id < ledger.size(); id++) {
            if (own[id] != null) {
                Integer other = first.putIfAbsent(find(id), id);
                Rational r = numbers.get(find(id));
                if (r != null) {
                    line(out, own[id], Value.of(Poly.of(r)), id);
                } else if (other != null) {
                    line(out, own[other], own[id], other, id);
                }
            }
            boolean told = own[id] != null;
            switch (ledger.entry(id)) {
                // Its own value would fit its line anyway, so this is for one that is told only by other lines.
                case Entry.Completed c when !told -> line(out, close(c.op(), value(id), value(c.side())), value(c.total()),
                        id, c.side(), c.total());
                case Entry.Opened o when o.first() -> {
                    line(out, close(Op.ADD, own[id], own[id + 1]), value(o.sum()), id, id + 1, o.sum());
                    line(out, close(Op.MUL, own[id], own[id + 1]), value(o.product()), id, id + 1, o.product());
                }
                case Entry.Acted a when a.join() == Op.MUL && told -> root(out, id, value(a.value()), value(a.number()));
                // The same for a power below zero, which divides too.
                case Entry.Acted a when a.join() == Op.MUL -> undone(out, id, a.value(), value(a.number()));
                default -> { }
            }
        }
        for (int k = 0; k < ledger.differences().size(); k++) {
            Ledger.Difference d = ledger.differences().get(k);
            differ(out, value(d.left()), value(d.right()), d, -1 - k);
        }
        for (Areas.Same s : sameAreas) {
            if (value(s.letter()) != null && (s.other() < 0 || value(s.other()) != null)) {
                Value other = s.other() < 0 ? Value.of(Poly.ZERO) : value(s.other());
                line(out, value(s.letter()), other.as(other.top().scale(s.times()), other.bottom()), s.letter());
            }
        }
        rests(out);
        powers(out);
        return out;
    }

    // ---- what is left over ----

    /** What takes so many of some whole numbers and one more number, which need not be whole. */
    private record Counted(BigInteger[] times, Rational more) {}

    /** What the lines say without having divided by anything, or {@code null} if that already does not fit. */
    private Basis sure(List<Line> lines) {
        List<Poly> sure = zero(lines.stream().filter(l -> l.sides().values().stream().allMatch(s -> isNeverZero(Value.of(s)))).toList());
        return clashes(sure) ? null : new Basis(sure);
    }

    /**
     * What is left over is known if the rest is made of whole numbers: after {@code x % 2 = 0}, {@code x/2} is whole, and so {@code (x + 5)/2} is a whole
     * number and a half, which leaves 1. What differs by a whole number leaves the same.
     */
    private void rests(List<Line> out) {
        wholes.clear();
        wholes.addAll(turnsBetween(out));
        List<Ledger.Rest> all = ledger.rests().stream().filter(r -> value(r.total()) != null && value(r.side()) != null && value(r.rest()) != null
                && !value(r.side()).top().isZero()).toList();
        Basis basis = all.isEmpty() ? null : sure(out);
        if (basis == null) {
            return;
        }
        List<Value> parts = new ArrayList<>();
        Set<Integer> names = new TreeSet<>();
        wholes.forEach(w -> names.addAll(w.variables()));
        for (Ledger.Rest r : all) {
            Value a = value(r.total());
            Value b = value(r.side());
            Value y = value(r.rest());
            parts.add(shorter(ratio(a, b)));
            wholes.add(shorter(ratio(close(Op.ADD, a, y.as(y.top().scale(Rational.of(-1)), y.bottom())), b)));
            names.addAll(a.variables());
            names.addAll(y.variables());
        }
        int n = wholes.size();
        for (int i = 0; i < n && n <= MAX_WHOLES; i++) {
            for (int j = 0; j <= i; j++) {
                wholes.add(shorter(close(Op.MUL, wholes.get(i), wholes.get(j))));
            }
        }
        for (int id : names) {
            Counted is = counted(Value.of(Poly.variable(id)), basis);
            if (is != null && is.more().den().equals(BigInteger.ONE)) {
                wholes.add(Value.of(Poly.variable(id)));
            }
        }
        for (int k = 0; k < all.size(); k++) {
            Ledger.Rest r = all.get(k);
            Counted is = counted(parts.get(k), basis);
            Value b = value(r.side());
            if (is != null) {
                Rational more = is.more().minus(new Rational(Turns.floor(is.more()), BigInteger.ONE));
                line(out, value(r.rest()), b.as(b.top().scale(more), b.bottom()), r.rest(), r.total(), r.side());
                continue;
            }
            for (int j = 0; j < k; j++) {
                Value other = parts.get(j);
                Counted apart = counted(close(Op.ADD, parts.get(k), other.as(other.top().scale(Rational.of(-1)), other.bottom())), basis);
                if (apart != null && apart.more().den().equals(BigInteger.ONE)) {
                    Ledger.Rest o = all.get(j);
                    line(out, ratio(value(r.rest()), b), ratio(value(o.rest()), value(o.side())), r.rest(), r.total(), r.side(), o.rest(), o.total(), o.side());
                    break;
                }
            }
        }
    }

    /** Powers of -1 that are the same are a whole number of turns apart: after {@code (-1)^h = -1}, {@code (h - 1)/2} is whole. */
    private List<Value> turnsBetween(List<Line> lines) {
        List<Integer> all = new ArrayList<>();
        List<Value> turned = new ArrayList<>();
        boolean open = false;
        for (int id = 0; id < ledger.size(); id++) {
            Map<Object, Rational> of = isPower(id) ? madeOf(((Entry.Acted) ledger.entry(id)).value()) : null;
            if (of != null && of.keySet().equals(Set.of(Powers.TURN))) {
                Value exponent = value(((Entry.Acted) ledger.entry(id)).number());
                all.add(id);
                turned.add(exponent.as(exponent.top().scale(of.get(Powers.TURN)), exponent.bottom()));
                open |= !exponent.isNumber();
            }
        }
        Basis basis = !open || all.size() > Powers.MAX_POWERS ? null : sure(lines);
        if (basis == null) {
            return List.of();
        }
        List<Value> out = new ArrayList<>();
        for (int k = 0; k < all.size(); k++) {
            Poly it = basis.reduce(Poly.variable(all.get(k)));
            for (int j = -1; j < k; j++) {
                Poly other = j < 0 ? Poly.ONE : basis.reduce(Poly.variable(all.get(j)));
                // The other way round is half a turn more.
                Rational more = it.equals(other) ? Rational.ZERO : it.equals(other.scale(Rational.of(-1))) ? Rational.of(1, 2) : null;
                Value from = j < 0 ? Value.of(Poly.ZERO) : turned.get(j);
                if (more == null) {
                    continue;
                }
                Value apart = close(Op.ADD, turned.get(k), close(Op.ADD, from.as(from.top().scale(Rational.of(-1)), from.bottom()), Value.of(Poly.of(more))));
                Value whole = shorter(apart);
                if (!whole.isNumber() && out.stream().noneMatch(w -> w.key().equals(whole.key()))) {
                    out.add(whole);
                }
                break;
            }
            // It may come to a part of a turn that is not written anywhere.
            Rational part = turned.get(k).isNumber() || it.isNumber() ? null : part(all.get(k), basis.polys());
            if (part != null) {
                Value whole = shorter(close(Op.ADD, turned.get(k), Value.of(Poly.of(part.times(Rational.of(-1, 2))))));
                if (out.stream().noneMatch(w -> w.key().equals(whole.key()))) {
                    out.add(whole);
                }
            }
        }
        return out;
    }

    /** The {@code n} for which the lines make this power the same as {@code (-1)^n}, from 0 to less than 2, or {@code null}. */
    private Rational part(int id, List<Poly> lines) {
        Places.Place at = solved(id, lines);
        Poly only = at == null ? null : only(lines, id).orElse(null);
        return only == null || only.degree(id) > MAX_DEGREE ? null : Places.halves(only.scale(Rational.ONE.over(only.part(id, only.degree(id)).number())), id, at);
    }

    /** For a side that was said to be above zero. */
    private static Value ratio(Value a, Value b) {
        return a.with(a.top().times(b.bottom()), a.bottom().times(b.top()), b);
    }

    /** {@code null} if it is not made of whole numbers and one other in any way that was found. */
    private Counted counted(Value v, Basis basis) {
        List<Value> all = new ArrayList<>(List.of(v));
        all.addAll(wholes);
        Poly under = all.stream().map(Value::bottom).distinct().reduce(Poly.ONE, Poly::times);
        Poly one = basis.reduce(under);
        if (one.isZero()) {
            return null;
        }
        // Numbers are left out, so that whatever number is still missing can be seen.
        Map<Integer, Integer> by = one.terms().keySet().iterator().next();
        List<Poly> polys = new ArrayList<>();
        List<Map<Powers.Part, Rational>> rows = new ArrayList<>();
        for (Value w : all) {
            Poly p = basis.reduce(w.top().times(Basis.divide(under, w.bottom())));
            polys.add(p);
            Rational c = p.terms().getOrDefault(by, Rational.ZERO).over(one.terms().get(by));
            rows.add(row(Map.of(Powers.TURN, Rational.ONE), p.minus(one.scale(c))));
        }
        BigInteger[] times = Powers.made(rows);
        if (times == null) {
            return null;
        }
        Poly left = polys.getFirst();
        for (int k = 0; k < times.length; k++) {
            left = left.minus(polys.get(k + 1).scale(new Rational(times[k], BigInteger.ONE)));
        }
        return new Counted(times, left.terms().getOrDefault(by, Rational.ZERO).over(one.terms().get(by)));
    }

    // ---- powers ----

    /** A power that is not worked out, what its base is made of and how often, and its exponent. */
    private record Power(int id, Map<Object, Rational> of, Value exponent) {}

    /** Whether every power of this is 1. */
    private boolean isOne(int base) {
        return value(base) != null && value(base).isNumber() && value(base).number().equals(Rational.ONE);
    }

    /** What the base is made of, or {@code null} if nothing is known of a power of it. */
    private Map<Object, Rational> madeOf(int base) {
        Turns.Base known = turns.asBase(base).orElse(null);
        Value v = value(base);
        if (known == null && v.isNumber() && !v.number().equals(Rational.ONE)) {
            known = new Turns.Base(v.number().abs(), 1, v.number().signum() < 0 ? Rational.of(1, 2) : Rational.ZERO);
        }
        if (known == null) {
            return v.isNumber() ? null : Map.of(shorter(v.as(v.top(), v.bottom())).key(), Rational.ONE);
        }
        if (known.size().isZero()) {
            return null;
        }
        Map<Object, Rational> out = Powers.primes(known.size());
        Rational part = Rational.of(1, known.degree());
        out.replaceAll((_, n) -> n.times(part));
        if (!known.turn().isZero()) {
            out.put(Powers.TURN, known.turn());
        }
        return out;
    }

    private boolean isPower(int id) {
        return id >= 0 && ledger.entry(id) instanceof Entry.Acted a && a.join() == Op.MUL && own[id] != null
                && own[id].top().equals(Poly.variable(id)) && value(a.value()) != null && value(a.number()) != null;
    }

    /** What the exponents say of powers ({@link Powers}). No power of what is not zero is zero. */
    private void powers(List<Line> out) {
        List<Power> all = new ArrayList<>();
        boolean open = false;
        for (int id = 0; id < ledger.size(); id++) {
            if (isPower(id)) {
                Entry.Acted a = (Entry.Acted) ledger.entry(id);
                Map<Object, Rational> of = madeOf(a.value());
                if (of != null) {
                    all.add(new Power(id, of, value(a.number())));
                    open |= !value(a.number()).isNumber();
                    if (isNeverZero(value(a.value()))) {
                        notZero.add(Poly.variable(id));
                    }
                }
            }
        }
        if (all.isEmpty() || all.size() > Powers.MAX_POWERS) {
            return;
        }
        // What the other lines say of the exponents, but for those that divided by something.
        List<Poly> sure = open ? zero(out.stream().filter(l -> l.sides().isEmpty()).toList()) : List.of();
        if (clashes(sure)) {
            // Then every two exponents would seem to be the same.
            return;
        }
        Basis basis = new Basis(sure);
        Set<Poly> bottoms = new LinkedHashSet<>();
        all.forEach(p -> bottoms.add(p.exponent().bottom()));
        boolean turned = all.stream().anyMatch(p -> p.of().containsKey(Powers.TURN));
        if (turned) {
            wholes.forEach(w -> bottoms.add(w.bottom()));
        }
        Poly under = bottoms.stream().reduce(Poly.ONE, Poly::times);
        List<Map<Powers.Part, Rational>> rows = new ArrayList<>();
        Map<Object, Value> units = new LinkedHashMap<>();
        for (Power p : all) {
            Poly exponent = basis.reduce(p.exponent().top().times(Basis.divide(under, p.exponent().bottom())));
            rows.add(row(p.of(), exponent));
            for (Object thing : p.of().keySet()) {
                units.computeIfAbsent(thing, t -> thing.equals(Powers.TURN) ? Value.of(Poly.of(Rational.of(-1)))
                        : t instanceof BigInteger n ? Value.of(Poly.of(new Rational(n, BigInteger.ONE)))
                        : shorter(value(((Entry.Acted) ledger.entry(p.id())).value())));
            }
        }
        Poly one = basis.reduce(under);
        if (one.isZero()) {
            return;
        }
        List<Value> made = new ArrayList<>(units.values());
        for (Object thing : units.keySet()) {
            rows.add(row(Map.of(thing, thing.equals(Powers.TURN) ? Rational.of(1, 2) : Rational.ONE), one));
        }
        for (Value w : turned ? wholes : List.<Value>of()) {
            // A whole number of turns comes to 1.
            rows.add(row(Map.of(Powers.TURN, Rational.ONE), basis.reduce(w.top().times(Basis.divide(under, w.bottom())))));
            made.add(Value.of(Poly.ONE));
        }
        for (int[] times : Powers.relations(rows)) {
            relation(out, all, made, times);
        }
    }

    private static Map<Powers.Part, Rational> row(Map<Object, Rational> of, Poly exponent) {
        Map<Powers.Part, Rational> out = new HashMap<>();
        of.forEach((thing, n) -> exponent.terms().forEach((product, c) -> out.put(new Powers.Part(thing, product), c.times(n))));
        return out;
    }

    private void relation(List<Line> out, List<Power> all, List<Value> units, int[] times) {
        Value left = Value.of(Poly.ONE);
        Value right = left;
        Set<Integer> about = new TreeSet<>();
        Map<Integer, Poly> sides = new TreeMap<>();
        for (int k = 0; k < times.length; k++) {
            if (times[k] == 0) {
                continue;
            }
            Value v = k < all.size() ? Value.of(Poly.variable(all.get(k).id())) : units.get(k - all.size());
            int n = Math.abs(times[k]);
            Value power = v.as(v.top().power(n), v.bottom().power(n));
            if (times[k] > 0) {
                left = close(Op.MUL, left, power);
            } else {
                right = close(Op.MUL, right, power);
            }
            if (k < all.size()) {
                Power p = all.get(k);
                about.addAll(unknowns(p.id()));
                sides.putAll(p.exponent().sides());
                Poly base = value(((Entry.Acted) ledger.entry(p.id())).value()).top();
                // Those with fractions above zero in the exponent hold for zero as well.
                if (!p.exponent().isNumber() || p.exponent().number().signum() < 0) {
                    sides.put(p.id(), base.isNumber() ? Poly.variable(p.id()) : base.times(Poly.variable(p.id())));
                }
            }
        }
        Poly zero = left.top().times(right.bottom()).minus(right.top().times(left.bottom()));
        if (!zero.isZero()) {
            sides.putAll(left.sides());
            sides.putAll(right.sides());
            Set<Integer> from = new TreeSet<>(about);
            from.addAll(zero.variables());
            out.add(new Line(zero, sides, about, from));
        }
    }

    /** Whether it is a number other than zero, or was said not to be zero. */
    private boolean isNeverZero(Value v) {
        return v.isNumber() ? !v.top().isZero() : notZero.stream().anyMatch(p -> p.scale(p.whole()).equals(v.top().scale(v.top().whole()))
                || p.scale(p.whole().negate()).equals(v.top().scale(v.top().whole())));
    }

    /** The same, but with the base of a power for that power, as one is not zero if the other is not. */
    private Set<Poly> bases(Collection<Poly> sides) {
        Set<Poly> out = new LinkedHashSet<>();
        for (Poly side : sides) {
            Poly p = side;
            for (int id : side.variables()) {
                while (isPower(id) && p.degree(id) > 0 && p.part(id, 0).isZero()) {
                    p = Basis.divide(p, Poly.variable(id));
                    Poly base = value(((Entry.Acted) ledger.entry(id)).value()).top();
                    out.addAll(base.isNumber() ? Set.of() : bases(List.of(base)));
                }
            }
            if (!p.isNumber()) {
                out.add(p);
            }
        }
        return out;
    }

    /** What differs is a side that is not zero, as what is divided by is. It has a key of its own, below those of entries. */
    private void differ(List<Line> out, Value a, Value b, Ledger.Difference d, int key) {
        if (a == null || b == null) {
            return;
        }
        Poly p = a.top().times(b.bottom()).minus(b.top().times(a.bottom()));
        if (p.isNumber() && !p.isZero()) {
            return;
        }
        Set<Integer> unknowns = new TreeSet<>(unknowns(d.left()));
        unknowns.addAll(unknowns(d.right()));
        Value both = a.with(Poly.ONE, Poly.ONE, b);
        both.sides().put(key, p);
        out.add(new Line(Poly.ZERO, both.sides(), unknowns, both.from()));
        notZero.add(p);
    }

    /** {@code base^(p/q)} is some value whose {@code q}th power is {@code base^p}. */
    private void root(List<Line> out, int id, Value base, Value exponent) {
        if (base == null || exponent == null || !exponent.isNumber()) {
            return;
        }
        Rational n = exponent.number();
        if (n.den().equals(BigInteger.ONE) || n.den().compareTo(BigInteger.valueOf(MAX_ROOT)) > 0
                || n.abs().num().compareTo(BigInteger.valueOf(MAX_ROOT)) > 0) {
            return;
        }
        if (base.isNumber() && base.number().equals(Rational.of(-1))) {
            line(out, Value.of(Places.smallest(n, id)), Value.of(Poly.ZERO), id);
            return;
        }
        int p = n.abs().num().intValue();
        Value to = own[id].as(base.top().power(p), base.bottom().power(p));
        Value power = Value.of(Poly.variable(id).power(n.den().intValue()));
        if (n.signum() < 0) {
            line(out, close(Op.MUL, power, to), Value.of(Poly.ONE), id);
        } else {
            line(out, power, to, id);
        }
    }

    /** {@code base^(-p/q)}, where only other lines say what it is: its {@code q}th power times {@code base^p} is 1, so {@code base} is not zero. */
    private void undone(List<Line> out, int id, int of, Value exponent) {
        Value power = value(id);
        Value base = value(of);
        if (power == null || base == null || exponent == null || !exponent.isNumber() || exponent.number().signum() >= 0) {
            return;
        }
        Rational n = exponent.number();
        BigInteger most = BigInteger.valueOf(MAX_ROOT);
        if (n.den().compareTo(most) > 0 || n.abs().num().compareTo(most) > 0) {
            return;
        }
        // Zero to any power is zero, and so is that times anything.
        int p = base.top().isZero() ? 1 : n.abs().num().intValue();
        int q = base.top().isZero() ? 1 : n.den().intValue();
        line(out, close(Op.MUL, power.as(power.top().power(q), power.bottom().power(q)), base.as(base.top().power(p), base.bottom().power(p))),
                Value.of(Poly.ONE), id, of);
    }

    private void line(List<Line> out, Value a, Value b, int... about) {
        if (a == null || b == null) {
            return;
        }
        Poly p = a.top().times(b.bottom()).minus(b.top().times(a.bottom()));
        if (p.isZero()) {
            return;
        }
        Set<Integer> unknowns = new TreeSet<>();
        for (int id : about) {
            unknowns.addAll(unknowns(id));
        }
        Value both = a.with(Poly.ONE, Poly.ONE, b);
        out.add(new Line(p, both.sides(), unknowns, both.from()));
    }

    /** The unknowns an entry is written with, in the order they come. */
    private Set<Integer> unknowns(int id) {
        Set<Integer> out = new LinkedHashSet<>();
        unknowns(id, out, new HashSet<>());
        return out;
    }

    private void unknowns(int id, Set<Integer> out, Set<Integer> seen) {
        if (!seen.add(id)) {
            return;
        }
        Entry e = ledger.entry(id);
        if (e instanceof Entry.Unknown || e instanceof Entry.Opened) {
            out.add(id);
            return;
        }
        if (own[id] != null && own[id].top().variables().contains(id)) {
            out.add(id);
        }
        ledger.mentions(id).forEach(m -> unknowns(m, out, seen));
    }

    /** Everything that some lines make zero, once no side of theirs is. */
    private List<Poly> zero(List<Line> lines) {
        Set<Poly> polys = new LinkedHashSet<>();
        Set<Poly> sides = new LinkedHashSet<>();
        lines.forEach(l -> {
            if (!l.zero().isZero()) {
                polys.add(l.zero());
            }
            sides.addAll(l.sides().values());
        });
        List<Set<Poly>> key = List.of(polys, sides);
        List<Poly> out = made.get(key);
        if (out == null) {
            out = zero(polys, sides);
            made.put(key, out);
        }
        return out;
    }

    private static List<Poly> zero(Set<Poly> polys, Set<Poly> sides) {
        List<Poly> out = new Basis(polys).polys();
        for (Poly s : sides) {
            out = Basis.without(out, s);
        }
        return new Basis(out).polys();
    }

    /** An unknown that is only another name for something new is not ordinary either. */
    private boolean spread() {
        Set<Integer> isNew = new HashSet<>();
        Set<Integer> held = new HashSet<>(numbers.keySet());
        // Whatever came back to an ordinary value is settled, with all that is the same.
        brought.keySet().forEach(id -> held.add(find(id)));
        Set<Integer> isMixed = new HashSet<>();
        // What was divided and put together again is what it was, so x/0 * 0 says nothing of x.
        Set<Node> back = new HashSet<>();
        for (int id = 0; id < ledger.size(); id++) {
            if (ledger.entry(id) instanceof Entry.Completed c) {
                back.add(new Node(symbol(c.op()), find(id), find(c.side())));
            }
        }
        for (int id = 0; id < ledger.size(); id++) {
            if (own[id] == null && ownMixed[id] == null && open[id] == null) {
                if (!(ledger.entry(id) instanceof Entry.Closed c) || !back.contains(new Node(symbol(c.op()), find(c.left()), find(c.right())))) {
                    isNew.add(find(id));
                }
            } else if (own[id] == null && ownMixed[id] == null && dividing.contains(id)) {
                // It is not known yet, but what comes of dividing by such a value is seldom ordinary.
                isMixed.add(find(id));
            } else if (own[id] == null && ownMixed[id] != null) {
                Words w = ownMixed[id].words();
                int here = find(id);
                if (w.letters().stream().noneMatch(l -> find(l) == here && w.equals(Words.letter(l)))) {
                    isMixed.add(find(id));
                }
            } else if (own[id] != null && !(ledger.entry(id) instanceof Entry.Unknown)) {
                // Its value may only be borrowed from an unknown here, and then it holds nothing.
                Integer alone = alone(own[id]);
                if (alone == null || find(alone) != find(id)) {
                    held.add(find(id));
                }
            }
        }
        isNew.removeAll(held);
        isNew.removeAll(isMixed);
        isMixed.removeAll(held);
        boolean out = false;
        for (int id = 0; id < ledger.size(); id++) {
            if (areas.containsKey(id)) {
                continue;
            }
            if (ledger.entry(id) instanceof Entry.Unknown && isNew.contains(find(id))) {
                out |= off.add(id);
            }
            if (ledger.entry(id) instanceof Entry.Unknown && isMixed.contains(find(id)) && !off.contains(id)) {
                out |= loose.add(id);
            }
        }
        return out;
    }

    /** Finds an entry whose side is zero by what the other lines say. */
    private boolean dividesByZero() {
        for (var d : divides.entrySet()) {
            List<Poly> others = zero(lines.stream().filter(l -> !l.sides().containsKey(d.getKey())).toList());
            if (!clashes(others) && Basis.vanishes(d.getValue(), others)) {
                return off.add(d.getKey());
            }
        }
        return false;
    }

    /**
     * Lines that no ordinary values fit, none of which can be left out. They are the ones that stay if each in turn is left out where the rest
     * still clash. Most can be left out, so the next one that cannot is looked for by halves. What is too large to work out is not known to
     * clash. So these always do, though there may then be more of them than it takes.
     */
    private List<Line> least(List<Line> lines) {
        List<Line> out = new ArrayList<>();
        int from = 0;
        // With all from here on they clash. After the last one there is nothing more to put in.
        while (from < lines.size() && !surelyClash(out)) {
            int low = from;
            int high = lines.size();
            while (high - low > 1) {
                int middle = (low + high) >>> 1;
                List<Line> some = new ArrayList<>(out);
                some.addAll(lines.subList(middle, lines.size()));
                if (surelyClash(some)) {
                    low = middle;
                } else {
                    high = middle;
                }
            }
            out.add(lines.get(low));
            from = low + 1;
        }
        return out;
    }

    private boolean surelyClash(List<Line> lines) {
        try {
            return clashes(zero(lines));
        } catch (Algebra.TooLarge e) {
            return false;
        }
    }

    /** Tells the lines what the laws found, where that needs no condition. Says whether that was anything new. */
    private boolean settle() {
        List<Poly> sure = zero(lines.stream().filter(l -> l.sides().values().stream().allMatch(s -> never(s, zero))).toList());
        Basis basis = new Basis(sure);
        Map<Poly, Integer> found = new HashMap<>();
        boolean out = false;
        for (int id = 0; id < ledger.size(); id++) {
            Value v = own[id];
            if (v == null || numbers.containsKey(find(id)) || !v.sides().values().stream().allMatch(s -> never(s, sure))) {
                continue;
            }
            Optional<Poly> turned = Basis.reciprocal(basis.reduce(v.bottom()), sure, List.of());
            if (turned.isEmpty()) {
                continue;
            }
            Poly p = basis.reduce(v.top().times(turned.get()));
            if (p.isNumber()) {
                number(id, p.number());
                out = true;
            } else {
                Integer other = found.putIfAbsent(p, id);
                if (other != null && find(other) != find(id)) {
                    merge(other, id);
                    out = true;
                }
            }
        }
        return out;
    }

    // ---- values that are the same ----

    private static Symbol symbol(Op op) {
        return op == Op.ADD ? Symbol.ADD : Symbol.MUL;
    }

    private int find(int c) {
        while (parent[c] != c) {
            parent[c] = parent[parent[c]];
            c = parent[c];
        }
        return c;
    }

    private void number(int c, Rational r) {
        c = find(c);
        Rational before = numbers.get(c);
        if (before != null) {
            if (!before.equals(r) && clash == null) {
                clash = before + " and " + r + " would have to be the same";
            }
            return;
        }
        numbers.put(c, r);
        Integer other = byNumber.putIfAbsent(r, c);
        if (other != null) {
            merge(other, c);
        }
    }

    private void merge(int a, int b) {
        a = find(a);
        b = find(b);
        if (a == b) {
            return;
        }
        Rational x = numbers.get(a);
        Rational y = numbers.remove(b);
        parent[b] = a;
        if (y != null) {
            if (x == null) {
                numbers.put(a, y);
                byNumber.put(y, a);
            } else if (!x.equals(y) && clash == null) {
                clash = x + " and " + y + " would have to be the same";
            }
        }
    }

    private void node(Symbol symbol, int left, int right, int is) {
        Integer before = nodes.putIfAbsent(new Node(symbol, find(left), find(right)), is);
        if (before != null) {
            merge(before, is);
        }
    }

    /** Until nothing changes: the same closing of the same values is one value, and so is the same question. Numbers go by their tables. */
    private void close() {
        for (int before = -1; before != state() && clash == null;) {
            before = state();
            Map<Node, Integer> all = new HashMap<>(nodes);
            nodes.clear();
            all.forEach((n, is) -> node(n.symbol(), n.left(), n.right(), is));
            for (var e : new ArrayList<>(nodes.entrySet())) {
                Rational a = numbers.get(find(e.getKey().left()));
                Rational b = numbers.get(find(e.getKey().right()));
                Rational r = a == null || b == null ? null : table(e.getKey().symbol(), a, b);
                if (r != null) {
                    number(e.getValue(), r);
                }
            }
            Map<Question, Integer> asked = new HashMap<>();
            for (int id = 0; id < ledger.size(); id++) {
                if (ledger.entry(id) instanceof Entry.Completed c) {
                    Rational t = numbers.get(find(c.total()));
                    Rational s = numbers.get(find(c.side()));
                    boolean byZero = c.op() == Op.MUL && (off.contains(id) || s != null && s.isZero());
                    if (t != null && s != null && !byZero) {
                        number(id, c.op() == Op.ADD ? t.minus(s) : t.over(s));
                    }
                    if (!byZero || t != null && !t.isZero()) {
                        Integer other = asked.putIfAbsent(new Question(c.op(), find(c.total()), find(c.side())), id);
                        if (other != null) {
                            merge(other, id);
                        }
                    }
                }
            }
        }
        if (clash == null && ledger.differences().stream().anyMatch(d -> find(d.left()) == find(d.right()))) {
            clash = NOT_DIFFERENT;
        }
    }

    /** Goes up with everything {@link #close} finds. */
    private int state() {
        int out = numbers.size();
        for (int id = 0; id < parent.length; id++) {
            out += find(id) == id ? 0 : 2;
        }
        return out;
    }

    /** What the tables of numbers say, or {@code null} if nothing. */
    private static Rational table(Symbol symbol, Rational a, Rational b) {
        return switch (symbol) {
            case ADD -> a.plus(b);
            case MUL, ACT_ADD -> a.times(b);
            case ACT_MUL -> power(b, a);
        };
    }

    private static Rational power(Rational base, Rational n) {
        if (n.signum() < 0) {
            Rational out = base.isZero() ? null : power(base, n.negate());
            return out == null ? null : Rational.ONE.over(out);
        }
        if (n.num().compareTo(BigInteger.valueOf(MAX_NUMBER_POWER)) > 0 || n.den().compareTo(BigInteger.valueOf(MAX_ROOT)) > 0) {
            return null;
        }
        int q = n.den().intValue();
        if (q > 1) {
            // The root of a positive number is the positive one.
            BigInteger top = base.signum() < 0 ? null : root(base.num(), q);
            BigInteger bottom = root(base.den(), q);
            if (top == null || bottom == null) {
                return null;
            }
            base = new Rational(top, bottom);
        }
        int p = n.num().intValue();
        return new Rational(base.num().pow(p), base.den().pow(p));
    }

    /** The whole root, or {@code null} if it is not whole. */
    static BigInteger root(BigInteger n, int q) {
        BigInteger low = BigInteger.ZERO;
        BigInteger high = BigInteger.ONE.shiftLeft(n.bitLength() / q + 1);
        while (low.compareTo(high) < 0) {
            BigInteger middle = low.add(high).add(BigInteger.ONE).shiftRight(1);
            if (middle.pow(q).compareTo(n) <= 0) {
                low = middle;
            } else {
                high = middle.subtract(BigInteger.ONE);
            }
        }
        return low.pow(q).equals(n) ? low : null;
    }

    /** Whether an entry with a new value in it also has an unknown in it that could still be anything. */
    private boolean undecided(int id) {
        return unknowns(id).stream().anyMatch(u -> value(u) != null && !value(u).isNumber());
    }

    // ---- writing ----

    /** The fraction in lowest terms, with whole numbers below. */
    private static Value shorter(Value v) {
        if (v.top().isZero()) {
            return v.as(Poly.ZERO, Poly.ONE);
        }
        Poly g = Basis.gcd(v.top(), v.bottom());
        Poly top = Basis.divide(v.top(), g);
        Poly bottom = Basis.divide(v.bottom(), g);
        Rational by = bottom.isNumber() ? Rational.ONE.over(bottom.number()) : bottom.whole();
        if (!bottom.isNumber() && bottom.terms().values().stream().allMatch(c -> c.signum() < 0)) {
            by = by.negate();
        }
        return v.as(top.scale(by), bottom.scale(by));
    }

    private Piece text(Value v) {
        Piece top = text(v.top());
        return v.bottom().equals(Poly.ONE) ? top
                : new Piece(top.in(PRODUCT) + "/" + text(v.bottom()).in(POWER), PRODUCT);
    }

    private String name(int id) {
        if (id < 0) {
            for (var u : under.entrySet()) {
                if (u.getValue() == id) {
                    return "(1/" + text(u.getKey()).in(POWER) + ")";
                }
            }
        }
        return ledger.entry(id) instanceof Entry.Acted ? typed(id, new HashSet<>()).text() : names.apply(id);
    }

    /** What is multiplied, by name. Powers of one base that is not zero are one power. */
    private Map<String, Integer> parts(Map<Integer, Integer> product) {
        Map<String, Integer> out = new TreeMap<>();
        Map<List<Poly>, List<Integer>> same = new LinkedHashMap<>();
        for (int id : new TreeSet<>(product.keySet())) {
            Entry.Acted a = isPower(id) && !value(((Entry.Acted) ledger.entry(id)).number()).isNumber() ? (Entry.Acted) ledger.entry(id) : null;
            if (a != null && madeOf(a.value()) != null && isNeverZero(value(a.value()))) {
                same.computeIfAbsent(shorter(value(a.value())).key(), _ -> new ArrayList<>()).add(id);
            } else {
                out.merge(name(id), product.get(id), Integer::sum);
            }
        }
        for (List<Integer> ids : same.values()) {
            if (ids.size() == 1 && product.get(ids.getFirst()) == 1) {
                out.merge(name(ids.getFirst()), 1, Integer::sum);
                continue;
            }
            Value sum = Value.of(Poly.ZERO);
            for (int id : ids) {
                Value e = value(((Entry.Acted) ledger.entry(id)).number());
                sum = close(Op.ADD, sum, e.as(e.top().scale(Rational.of(product.get(id))), e.bottom()));
            }
            String base = typed(((Entry.Acted) ledger.entry(ids.getFirst())).value(), new HashSet<>()).in(ONE_THING);
            Value exponent = shorter(sum);
            if (!exponent.top().isZero()) {
                out.merge(base + "^" + text(exponent).in(POWER), 1, Integer::sum);
            }
        }
        return out;
    }

    private Piece text(Poly p) {
        if (p.isNumber()) {
            return text(p.number());
        }
        TreeMap<String, Rational> byName = new TreeMap<>();
        Map<String, Integer> degree = new HashMap<>();
        boolean one = false;
        for (var e : p.terms().entrySet()) {
            List<String> parts = new ArrayList<>();
            parts(e.getKey()).forEach((name, n) -> parts.add(n == 1 ? name : powered(name) + "^" + n));
            String text = String.join(" ", parts);
            byName.merge(text, e.getValue(), Rational::plus);
            // What is not a real number counts as a number, so that it is 5 + i and not i + 5.
            degree.put(text, e.getKey().entrySet().stream().filter(v -> fixed == null || fixed.getOrDefault(v.getKey(), true))
                    .mapToInt(Map.Entry::getValue).sum());
            one = parts.size() == 1 && e.getValue().equals(Rational.ONE);
        }
        List<String> order = new ArrayList<>(byName.keySet());
        order.sort((a, b) -> degree.get(b) - degree.get(a));
        if (!order.getFirst().isEmpty() && byName.get(order.getFirst()).signum() < 0) {
            order.stream().filter(t -> byName.get(t).signum() > 0).findFirst().ifPresent(t -> {
                order.remove(t);
                order.addFirst(t);
            });
        }
        StringBuilder out = new StringBuilder();
        for (String term : order) {
            Rational c = byName.get(term);
            out.append(out.isEmpty() ? c.signum() < 0 ? "-" : "" : c.signum() < 0 ? " - " : " + ");
            Rational size = c.abs();
            out.append(term.isEmpty() ? size : size.equals(Rational.ONE) ? term : size + " " + term);
        }
        String text = out.toString();
        int holds = order.size() > 1 || text.startsWith("-") ? SUM : !one ? PRODUCT : text.contains("^") ? POWER : ONE_THING;
        return new Piece(text, holds);
    }

    private static String powered(String name) {
        return name.contains("^") && !name.startsWith("(") ? "(" + name + ")" : name;
    }

    /** All over one ordinary value, if anything in it is over one. */
    private Rules.Over fraction(Words w) {
        Words top = w;
        Poly bottom = Poly.ONE;
        for (var u : List.copyOf(under.entrySet())) {
            int id = u.getValue();
            int most = top.terms().keySet().stream().mapToInt(t -> t.ordinary().getOrDefault(id, 0)).max().orElse(0);
            if (most == 0) {
                continue;
            }
            Words next = Words.ZERO;
            for (var e : top.terms().entrySet()) {
                Map<Integer, Integer> rest = new HashMap<>(e.getKey().ordinary());
                Integer n = rest.remove(id);
                next = next.plus(new Words(Map.of(new Words.Term(Map.copyOf(rest), e.getKey().word()), e.getValue()))
                        .times(Words.of(u.getKey().power(most - (n == null ? 0 : n)))));
            }
            top = next;
            bottom = bottom.times(u.getKey().power(most));
        }
        return bottom.isNumber() ? new Rules.Over(w, Poly.ONE) : Rules.lowest(rules(top).reduce(top), bottom);
    }

    private Piece text(Rules.Over v) {
        return v.bottom().equals(Poly.ONE) ? text(v.top())
                : new Piece(text(v.top()).in(PRODUCT) + "/" + text(v.bottom()).in(POWER), PRODUCT);
    }

    /** Numbers first, then by how long the words are. */
    private Piece text(Words w) {
        if (w.isOrdinary()) {
            return text(w.ordinary());
        }
        List<Words.Term> order = new ArrayList<>(w.terms().keySet());
        Map<Words.Term, String> texts = new HashMap<>();
        for (Words.Term t : order) {
            List<String> parts = new ArrayList<>();
            parts(t.ordinary()).forEach((name, n) -> parts.add(n == 1 ? name : powered(name) + "^" + n));
            for (int k = 0; k < t.word().size();) {
                int from = k;
                while (k < t.word().size() && t.word().get(k).equals(t.word().get(from))) {
                    k++;
                }
                String name = name(t.word().get(from));
                parts.add(k - from == 1 ? name : powered(name) + "^" + (k - from));
            }
            texts.put(t, String.join(" ", parts));
        }
        order.sort(java.util.Comparator.<Words.Term>comparingInt(t -> t.word().size())
                .thenComparing(t -> String.join(" ", t.word().stream().map(this::name).toList()))
                .thenComparingInt(t -> -t.ordinary().values().stream().mapToInt(n -> n).sum()).thenComparing(texts::get));
        StringBuilder out = new StringBuilder();
        for (Words.Term t : order) {
            Rational c = w.terms().get(t);
            Rational size = c.abs();
            out.append(out.isEmpty() ? c.signum() < 0 ? "-" : "" : c.signum() < 0 ? " - " : " + ")
                    .append(texts.get(t).isEmpty() ? size : size.equals(Rational.ONE) ? texts.get(t) : size + " " + texts.get(t));
        }
        String text = out.toString();
        return new Piece(text, order.size() > 1 || text.startsWith("-") ? SUM : text.contains(" ") ? PRODUCT
                : text.contains("^") ? POWER : ONE_THING);
    }

    private static Piece text(Rational r) {
        return new Piece(r.toString(), r.signum() < 0 ? SUM : r.den().equals(BigInteger.ONE) ? ONE_THING : PRODUCT);
    }

    /** {@code p = 0}, with the highest power of {@code x} on the left. */
    private String equation(Poly p, int x, String name) {
        Poly whole = p.scale(p.whole());
        int n = whole.degree(x);
        Poly front = whole.part(x, n);
        if (front.isNumber() && front.number().signum() < 0) {
            whole = whole.scale(Rational.of(-1));
            front = whole.part(x, n);
        }
        Poly high = front.times(Poly.variable(x).power(n));
        String left = front.equals(Poly.ONE) ? "" : text(front).in(PRODUCT) + " ";
        Poly rest = high.minus(whole);
        StringBuilder right = new StringBuilder();
        for (int k = n - 1; k >= 0; k--) {
            Poly part = rest.part(x, k);
            if (part.isZero()) {
                continue;
            }
            boolean minus = part.terms().size() == 1 && part.terms().values().iterator().next().signum() < 0;
            Poly size = minus ? part.scale(Rational.of(-1)) : part;
            right.append(right.isEmpty() ? minus ? "-" : "" : minus ? " - " : " + ");
            String power = k == 0 ? "" : k == 1 ? name : name + "^" + k;
            right.append(k == 0 ? text(size).text() : size.equals(Poly.ONE) ? power : text(size).in(PRODUCT) + " " + power);
        }
        return left + name + (n == 1 ? "" : "^" + n) + " = " + (right.isEmpty() ? "0" : right);
    }

    /** How many names and numbers there are in it. */
    private static long size(String text) {
        return NAMES.matcher(text).results().count();
    }

    /** The entry as written, with a number wherever one is known. */
    private Piece typed(int id, Set<Integer> within) {
        Rational r = numbers.get(find(id));
        if (r != null) {
            return text(r);
        }
        return switch (ledger.entry(id)) {
            case Entry.Whole w -> text(new Rational(w.value(), BigInteger.ONE));
            case Entry.Closed c when c.op() == Op.ADD ->
                new Piece(typed(c.left(), within).text() + " + " + typed(c.right(), within).in(PRODUCT), SUM);
            case Entry.Closed c -> product(typed(c.left(), within), typed(c.right(), within));
            case Entry.Completed c when c.op() == Op.ADD -> {
                Rational t = numbers.get(find(c.total()));
                String side = typed(c.side(), within).in(PRODUCT);
                yield new Piece(t != null && t.isZero() ? "-" + side : typed(c.total(), within).text() + " - " + side, SUM);
            }
            case Entry.Completed c ->
                new Piece(typed(c.total(), within).in(PRODUCT) + "/" + typed(c.side(), within).in(POWER), PRODUCT);
            case Entry.Acted a when a.join() == Op.ADD -> product(typed(a.number(), within), typed(a.value(), within));
            case Entry.Acted a ->
                new Piece(typed(a.value(), within).in(ONE_THING) + "^" + typed(a.number(), within).in(POWER), POWER);
            case Entry.Opened _ -> new Piece(names.apply(id), ONE_THING);
            case Entry.Unknown _ -> mixed(id) != null ? new Piece(names.apply(id), ONE_THING) : stands(id, within);
        };
    }

    private static Piece product(Piece left, Piece right) {
        String r = right.in(POWER);
        return new Piece(left.in(PRODUCT) + (Character.isDigit(r.charAt(0)) ? " * " : " ") + r, PRODUCT);
    }

    /** What an unknown that is not ordinary is a name for, if that can be said without it. */
    private Piece stands(int id, Set<Integer> within) {
        Piece best = null;
        if (within.add(id)) {
            for (int other = 0; other < ledger.size(); other++) {
                if (find(other) == find(id) && !(ledger.entry(other) instanceof Entry.Unknown)
                        && unknowns(other).stream().noneMatch(u -> find(u) == find(id))) {
                    Piece p = typed(other, within);
                    if (best == null || size(p.text()) < size(best.text())) {
                        best = p;
                    }
                }
            }
            within.remove(id);
        }
        return best != null ? best : new Piece(names.apply(id), ONE_THING);
    }
}

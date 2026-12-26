package sibarum.cott.ledger;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.stream.Stream;

/**
 * Every value read in one way or two: exactly, as the simplest expression in whole numbers, and unless that is a plain whole number, as about
 * what decimal it is.
 *
 * <p>The exact one keeps the zeros of {@link Memory}, and not how many ones it counted. So {@code 5 - 5} is {@code 5 - 5}, about 0, while {@code 1 - 1} is {@code 0}.
 * Written to a ledger again it remembers the same but for the ones, and two entries that remember the same are written the same.
 *
 * <p>A quotient that would go on for ever is not worked out: {@code 1/(1 + 0)} is that, as it is, and about 1. Times what is under it, it is what
 * is over it.
 *
 * <p>What has roots in it has no {@link Memory}. If there is no zero in it and nothing cancelled, it is written as {@link Radicals}, and otherwise
 * as it was put together. Ones are not counted there, nor in what comes from unknowns that lines ({@link Ledger#equate}) or loops say something
 * of. An unknown that is only said to be some other entry is that entry.
 */
public final class Readings {

    /** One value: exactly, and about what it is. {@code about} is {@code null} for a plain whole number and for what is no real number. */
    public record Reading(String exact, String about) {
        @Override
        public String toString() {
            return about == null ? exact : exact + "  ~  " + about;
        }
    }

    private static final int DIGITS = 12;
    private static final int MOST_DIGITS = 400;
    private static final int MAX_PLACES = 30;
    private static final int MAX_DEGREE = 40;
    private static final String ROOT = "root of ";

    private static final int SUM = 1;
    private static final int PRODUCT = 2;
    private static final int POWER = 3;
    private static final int ONE_THING = 4;

    /** Written text, and how tightly it holds together. */
    private record Piece(String text, int holds) {
        String in(int needed) {
            return holds >= needed ? text : "(" + text + ")";
        }
    }

    /** What remembers: {@code top}, or {@code top/bottom} where that never ends. {@code bottom} is {@code null} if there is none. */
    private record Kept(Memory top, Memory bottom) {
        Memory under() {
            return bottom == null ? Memory.ONE : bottom;
        }

        boolean isPlain() {
            return bottom == null && top.levels().size() == 1 && !top.ones().isEmpty();
        }
    }

    /**
     * One value of an entry. {@code kept} and {@code roots} are {@code null} where not known. {@code plain} is whether there is no zero in it that the roots
     * do not show. {@code about} gives more digits the more are asked for, and nothing if there is no such real number.
     */
    private record Value(Piece piece, Kept kept, Radicals roots, boolean plain, Function<MathContext, Optional<BigDecimal>> about) {}

    private static final class NothingFits extends RuntimeException {
        private static final long serialVersionUID = 1L;

        NothingFits() {
            super(null, null, false, false);
        }
    }

    private static final class Unsettled extends RuntimeException {
        private static final long serialVersionUID = 1L;

        Unsettled(String why) {
            super(why, null, false, false);
        }
    }

    /** Something no polynomial says, as a root. */
    private static final class NoPolynomial extends RuntimeException {
        private static final long serialVersionUID = 1L;

        NoPolynomial() {
            super(null, null, false, false);
        }
    }

    private final Ledger ledger;
    private final IntFunction<String> names;
    /** Zeros that only stand for a sign, so that what is taken from them is the opposite and nothing else. */
    private final Set<Integer> signs;
    private final Map<Integer, List<Value>> known = new HashMap<>();
    /** What an unknown is, by its definition or by a line. */
    private final Map<Integer, Integer> is = new HashMap<>();

    public Readings(Ledger ledger) {
        this(ledger, id -> "#" + id);
    }

    /** The same, with a name for each unknown. */
    public Readings(Ledger ledger, IntFunction<String> names) {
        this(ledger, names, Set.of());
    }

    /** The same, where some entries are a 0 that nobody wrote: {@code -x}, put as {@code 0 - x}. */
    Readings(Ledger ledger, IntFunction<String> names, Set<Integer> signs) {
        this.ledger = ledger;
        this.names = names;
        this.signs = signs;
    }

    /** Every value the entry can have. */
    public Answer<Reading> read(int x) {
        known.clear();
        findDefinitions();
        try {
            check(x);
            Set<Reading> out = new LinkedHashSet<>();
            for (Value v : values(x)) {
                out.add(reading(v));
            }
            return Answer.of(out);
        } catch (NothingFits e) {
            return Answer.of(Set.of());
        } catch (Unsettled | Algebra.TooLarge e) {
            return Answer.unsettled(Set.of(), e.getMessage());
        }
    }

    /** The entry worked out. For looking at only. */
    public String show(int x) {
        Answer<Reading> a = read(x);
        return a.unsettled() != null ? "not settled: " + a.unsettled() : a.nothingFits() ? "nothing fits"
            : String.join(" or ", a.possible().stream().sorted(ORDER).map(Reading::toString).toList());
    }

    /**
     * The same, but only those of its real values that are left in {@code some}, where {@code all} has every one of them. Both go down from the
     * greatest. Empty if these are not the same values as were found here.
     */
    Optional<String> show(int x, List<String> all, List<String> some) {
        Answer<Reading> a = read(x);
        List<Reading> real = a.possible().stream().filter(r -> size(r) != null).sorted(ORDER).toList();
        if (a.unsettled() != null || real.size() != all.size()) {
            return Optional.empty();
        }
        return Optional.of(String.join(" or ", some.stream().map(v -> real.get(all.indexOf(v)).toString()).toList()));
    }

    /** Greatest first, and last what is no real number. */
    private static final Comparator<Reading> ORDER = Comparator.comparing(Readings::size, Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(Reading::exact);

    private static BigDecimal size(Reading r) {
        String text = r.about() != null ? r.about().replace("...", "").replace("*10^", "E") : r.exact().matches("-?\\d+") ? r.exact() : null;
        return text == null ? null : new BigDecimal(text);
    }

    /** Whether no zero is in it that its value alone would not show. */
    boolean isPlain(int x) {
        return read(x).unsettled() == null && known.containsKey(x) && known.get(x).stream().allMatch(Value::plain);
    }

    /** Whether all that was found is what it is by names, and no value. */
    boolean isNamed(int x) {
        return read(x).unsettled() == null && known.containsKey(x) && known.get(x).stream().allMatch(v -> v.kept() == null && v.roots() == null
                && !v.piece().text().startsWith(ROOT) && v.about().apply(new MathContext(DIGITS)).isEmpty());
    }

    /** A number, both ways. */
    static Reading number(Rational r) {
        return reading(rooted(Radicals.of(r)));
    }

    // ---- what unknowns are ----

    private void findDefinitions() {
        is.clear();
        for (int id = 0; id < ledger.size(); id++) {
            if (ledger.entry(id) instanceof Entry.Unknown && ledger.definition(id).isPresent()) {
                is.put(id, ledger.definition(id).getAsInt());
            }
        }
        // One on a loop is known only by what it is a zero of.
        for (int id : List.copyOf(is.keySet())) {
            int to = is.remove(id);
            if (!reaches(to, id)) {
                is.put(id, to);
            }
        }
        for (Ledger.Equation e : ledger.equations()) {
            if (!define(e.left(), e.right())) {
                define(e.right(), e.left());
            }
        }
    }

    private boolean define(int unknown, int to) {
        if (!(ledger.entry(unknown) instanceof Entry.Unknown) || ledger.definition(unknown).isPresent() || is.containsKey(unknown)
                || reaches(to, unknown)) {
            return false;
        }
        is.put(unknown, to);
        return true;
    }

    private List<Integer> mentions(int id) {
        return ledger.entry(id) instanceof Entry.Unknown && is.containsKey(id) ? List.of(is.get(id)) : ledger.mentions(id);
    }

    private Set<Integer> reached(int from) {
        Set<Integer> seen = new HashSet<>();
        List<Integer> todo = new ArrayList<>(List.of(from));
        while (!todo.isEmpty()) {
            int id = todo.removeLast();
            if (seen.add(id)) {
                todo.addAll(mentions(id));
            }
        }
        return seen;
    }

    private boolean reaches(int from, int to) {
        return reached(from).contains(to);
    }

    /** Whether something in it can be more than one thing: a side of a pair, or an unknown that is not just some other entry. */
    private boolean isOpen(int id) {
        return reached(id).stream().anyMatch(i -> ledger.entry(i) instanceof Entry.Opened
                || ledger.entry(i) instanceof Entry.Unknown && !is.containsKey(i));
    }

    // ---- values ----

    private List<Value> values(int id) {
        List<Value> out = known.get(id);
        if (out == null) {
            out = work(id);
            known.put(id, out);
        }
        return out;
    }

    private List<Value> work(int id) {
        Entry entry = ledger.entry(id);
        if (entry instanceof Entry.Whole w) {
            return List.of(kept(w.value().signum() == 0 ? Memory.ZERO : Memory.of(new Rational(w.value(), BigInteger.ONE)), null));
        }
        if (entry instanceof Entry.Unknown && is.containsKey(id)) {
            return values(is.get(id));
        }
        boolean open = isOpen(id);
        boolean alone = entry instanceof Entry.Unknown || entry instanceof Entry.Opened;
        if (alone) {
            return zeros(id).map(all -> different(id, all)).orElseGet(() -> List.of(name(id)));
        }
        Value made = switch (entry) {
            case Entry.Closed c -> c.op() == Op.ADD ? sum(part(c.left()), part(c.right()), 1) : product(part(c.left()), part(c.right()));
            case Entry.Completed c -> c.op() == Op.ADD ? less(c) : quotient(part(c.total()), part(c.side()));
            case Entry.Acted a -> a.join() == Op.ADD ? product(part(a.number()), part(a.value())) : power(part(a.value()), part(a.number()));
            default -> throw new IllegalStateException("not made of parts");
        };
        if (!open || made.kept() != null) {
            return List.of(made);
        }
        Optional<List<Value>> zeros = zeros(id);
        if (zeros.isEmpty()) {
            return List.of(made);
        }
        // Where a zero is in it or something cancelled, only what was written says so. Only a sum cancels.
        boolean sum = entry instanceof Entry.Closed c && c.op() == Op.ADD || entry instanceof Entry.Completed d && d.op() == Op.ADD && !isSign(d);
        boolean plain = made.plain() && (!sum || zeros.get().stream().noneMatch(v -> v.roots() != null && v.roots().isZero()));
        return plain ? zeros.get() : zeros.get().stream().map(v -> new Value(made.piece(), null, v.roots(), false, v.about())).toList();
    }

    /** Those that it was not said to differ from. */
    private List<Value> different(int id, List<Value> all) {
        List<Value> out = new ArrayList<>(all);
        for (Ledger.Difference d : ledger.differences()) {
            int other = d.left() == id ? d.right() : d.right() == id ? d.left() : id;
            if (other != id && !isOpen(other)) {
                Radicals not = part(other).roots();
                out.removeIf(v -> not != null && not.equals(v.roots()));
            }
        }
        if (out.isEmpty()) {
            throw new NothingFits();
        }
        return out;
    }

    /** An entry as part of another: its value if it has one, or else its name. */
    private Value part(int id) {
        List<Value> all = values(id);
        if (all.size() == 1) {
            return all.getFirst();
        }
        boolean plain = all.stream().allMatch(Value::plain);
        Entry e = ledger.entry(id);
        if (e instanceof Entry.Unknown || e instanceof Entry.Opened) {
            Integer to = is.get(id);
            return to != null ? part(to) : name(id);
        }
        Piece written = switch (e) {
            case Entry.Closed c -> written(part(c.left()), part(c.right()), c.op() == Op.ADD ? " + " : "*");
            case Entry.Completed c when isSign(c) -> signed(part(c.side()));
            case Entry.Completed c -> written(part(c.total()), part(c.side()), c.op() == Op.ADD ? " - " : "/");
            case Entry.Acted a -> a.join() == Op.ADD ? written(part(a.number()), part(a.value()), "*") : raised(part(a.value()), part(a.number()));
            default -> throw new IllegalStateException("not made of parts");
        };
        return new Value(written, null, null, plain, _ -> Optional.empty());
    }

    private boolean isSign(Entry.Completed c) {
        return c.op() == Op.ADD && signs.contains(c.total());
    }

    private static Piece signed(Value v) {
        return new Piece("-" + v.piece().in(PRODUCT), SUM);
    }

    private Value less(Entry.Completed c) {
        Value side = part(c.side());
        if (!isSign(c)) {
            return sum(part(c.total()), side, -1);
        }
        if (side.kept() != null) {
            return kept(side.kept().top().negate(), side.kept().bottom());
        }
        Radicals roots = side.roots() == null ? null : side.roots().scale(Rational.of(-1));
        return roots != null && side.plain() ? rooted(roots)
                : new Value(signed(side), null, roots, side.plain(), digits -> side.about().apply(digits).map(BigDecimal::negate));
    }

    private Value name(int id) {
        return new Value(new Piece(names.apply(id), ONE_THING), null, null, true, _ -> Optional.empty());
    }

    private static Value kept(Memory top, Memory bottom) {
        Kept k = new Kept(top, bottom);
        Piece text = text(top);
        if (bottom != null) {
            text = new Piece(text.in(PRODUCT) + "/" + text(bottom).in(POWER), PRODUCT);
        }
        Radicals value = value(k).map(Radicals::of).orElse(null);
        return new Value(text, k, value, k.isPlain(), digits -> value == null ? Optional.empty() : value.about(digits));
    }

    /** What is left if every zero is taken to be nothing. */
    private static Optional<Rational> value(Kept k) {
        if (k.bottom() == null || k.top().isNothing()) {
            return k.top().value();
        }
        Rational top = k.top().levels().firstKey();
        Rational bottom = k.bottom().levels().firstKey();
        int which = top.compareTo(bottom);
        return which < 0 ? Optional.empty() : Optional.of(which > 0 ? Rational.ZERO : k.top().amount(top).over(k.bottom().amount(bottom)));
    }

    private static Value rooted(Radicals r) {
        String text = r.toString();
        boolean single = r.terms().size() <= 1;
        int holds = text.startsWith("-") || !single && !text.endsWith(")") && !text.startsWith("(") ? SUM
                : text.matches("\\d+") ? ONE_THING : !single && !text.startsWith("(") ? SUM
                : text.matches("\\(?-?\\d+\\)?\\^\\([^)]*\\)") ? POWER : PRODUCT;
        if (!single && r.terms().values().stream().allMatch(c -> c.den().equals(BigInteger.ONE))) {
            holds = SUM;
        }
        return new Value(new Piece(text, holds), null, r, true, r::about);
    }

    // ---- putting together ----

    private static Piece written(Value a, Value b, String op) {
        boolean sum = op.startsWith(" ");
        return new Piece(a.piece().in(sum ? SUM : PRODUCT) + op + b.piece().in(sum ? PRODUCT : POWER), sum ? SUM : PRODUCT);
    }

    private static Piece raised(Value base, Value exponent) {
        return new Piece(base.piece().in(ONE_THING) + "^" + exponent.piece().in(ONE_THING), POWER);
    }

    private interface Join {
        Optional<BigDecimal> of(BigDecimal a, BigDecimal b, MathContext digits);
    }

    /** What two values make where it is not known what they remember. {@code roots} is that, if it was found. */
    private static Value made(Value a, Value b, Piece written, Optional<Radicals> roots, Join join) {
        boolean plain = a.plain() && b.plain();
        if (roots.isPresent()) {
            Radicals r = roots.get();
            return plain && !r.isZero() ? rooted(r) : new Value(written, null, r, false, r::about);
        }
        return new Value(written, null, null, plain,
                digits -> a.about().apply(digits).flatMap(x -> b.about().apply(digits).flatMap(y -> join.of(x, y, digits))));
    }

    private static Optional<Radicals> both(Value a, Value b, java.util.function.BinaryOperator<Radicals> op) {
        return a.roots() == null || b.roots() == null ? Optional.empty() : Optional.of(op.apply(a.roots(), b.roots()));
    }

    private static Value sum(Value a, Value b, int sign) {
        if (a.kept() != null && b.kept() != null && a.kept().bottom() == null && b.kept().bottom() == null) {
            Memory right = b.kept().top();
            return kept(a.kept().top().close(sign < 0 ? right.negate() : right), null);
        }
        return made(a, b, written(a, b, sign < 0 ? " - " : " + "), both(a, b, sign < 0 ? Radicals::minus : Radicals::plus),
                (x, y, digits) -> Optional.of(sign < 0 ? x.subtract(y, digits) : x.add(y, digits)));
    }

    private static Value product(Value a, Value b) {
        if (a.kept() != null && b.kept() != null) {
            Kept x = a.kept();
            Kept y = b.kept();
            return over(x.top().times(y.top()), x.bottom() == null ? y.bottom() : y.bottom() == null ? x.bottom() : x.bottom().times(y.bottom()));
        }
        return made(a, b, written(a, b, "*"), both(a, b, Radicals::times), (x, y, digits) -> Optional.of(x.multiply(y, digits)));
    }

    private static Value quotient(Value a, Value b) {
        if (b.kept() != null && b.kept().top().isNothing()) {
            if (a.kept() != null && a.kept().top().isNothing()) {
                throw new Unsettled("it could be anything");
            }
            if (a.kept() != null) {
                throw new NothingFits();
            }
        }
        if (a.kept() != null && b.kept() != null) {
            Kept x = a.kept();
            Kept y = b.kept();
            Memory top = y.bottom() == null ? x.top() : x.top().times(y.bottom());
            return over(top, x.bottom() == null ? y.top() : x.bottom().times(y.top()));
        }
        Optional<Radicals> roots = a.roots() == null || b.roots() == null ? Optional.empty() : b.roots().reciprocal().map(a.roots()::times);
        return made(a, b, written(a, b, "/"), roots,
                (x, y, digits) -> y.signum() == 0 ? Optional.empty() : Optional.of(x.divide(y, digits)));
    }

    /** Divided if that ends, and otherwise kept as it is. */
    private static Value over(Memory top, Memory bottom) {
        if (bottom == null) {
            return kept(top, null);
        }
        return top.over(bottom).map(m -> kept(m, null)).orElseGet(() -> kept(top, bottom));
    }

    private static Value power(Value base, Value exponent) {
        Rational n = exponent.roots() == null ? null : exponent.roots().number().orElse(null);
        boolean typedZero = exponent.kept() != null && exponent.kept().bottom() == null && exponent.kept().top().equals(Memory.ZERO);
        if (base.kept() != null && n != null && (exponent.plain() || typedZero)) {
            if (n.den().equals(BigInteger.ONE) && n.abs().compareTo(Rational.of(Algebra.MAX_POWER)) <= 0
                    && n.abs().times(Rational.of(bits(base.kept()))).compareTo(Rational.of(Radicals.MAX_BITS)) <= 0) {
                Value out = n.isZero() ? kept(Memory.ONE, null) : base;
                for (int k = n.num().abs().intValue(); k > 1; k--) {
                    out = product(out, base);
                }
                return n.signum() < 0 ? quotient(kept(Memory.ONE, null), out) : out;
            }
            // A power of zeros is that many zeros, if there is nothing else there.
            Memory m = base.kept().top();
            if (base.kept().bottom() == null && m.levels().size() == 1) {
                Rational level = m.levels().firstKey();
                if (!level.isZero() && m.equals(Memory.at(level, 0, Rational.ONE))) {
                    return kept(Memory.at(level.times(n), 0, Rational.ONE), null);
                }
            }
        }
        // 0 as an exponent is what cancelled, so the 1 it gives is not all there is.
        Optional<Radicals> roots = n == null || base.roots() == null ? Optional.empty() : base.roots().power(n);
        return made(base, exponent, raised(base, exponent), roots, (x, _, digits) -> n == null || x.signum() <= 0
                || n.abs().num().bitLength() > 10 || n.den().bitLength() > 10 ? Optional.empty() : Optional.of(raised(x, n, digits)));
    }

    private static int bits(Kept k) {
        return Stream.of(k.top(), k.under()).flatMap(m -> m.levels().values().stream()).flatMap(p -> p.values().stream())
                .mapToInt(r -> Math.max(r.num().bitLength(), r.den().bitLength())).max().orElse(0);
    }

    private static BigDecimal raised(BigDecimal x, Rational n, MathContext digits) {
        BigDecimal out = Radicals.root(x, n.den().intValueExact(), digits).pow(n.num().abs().intValueExact(), digits);
        return n.signum() < 0 ? BigDecimal.ONE.divide(out, digits) : out;
    }

    // ---- a memory, written ----

    /** The shortest sum that remembers just this, but for how many ones are in it. */
    private static Piece text(Memory all) {
        Memory m = all.withoutOnes();
        if (m.isNothing()) {
            // Only what cancels above a zero leaves nothing at all.
            return new Piece("1/0 - 1/0", SUM);
        }
        List<Rational> levels = new ArrayList<>(m.levels().keySet());
        // The value first, then what is on zeros, and last what is over them.
        levels.sort((x, y) -> x.signum() != y.signum() ? Integer.compare((x.signum() + 3) % 3, (y.signum() + 3) % 3) : x.abs().compareTo(y.abs()));
        Piece out = null;
        for (Rational level : levels) {
            SortedMap<Integer, Rational> parts = m.parts(level);
            // Those with the sign of the whole first, so that nothing cancels on the way.
            int sign = m.amount(level).signum();
            for (int way : new int[] {sign, -sign}) {
                for (var e : parts.entrySet()) {
                    Rational amount = e.getValue();
                    if (amount.signum() != way) {
                        continue;
                    }
                    if (out == null) {
                        out = amount(level, e.getKey(), amount);
                    } else {
                        out = new Piece(out.text() + (way < 0 ? " - " : " + ") + amount(level, e.getKey(), amount.abs()).in(PRODUCT), SUM);
                    }
                }
            }
        }
        return out;
    }

    /** One amount with so many zeros. What is on one zero with no {@code ones} cancelled there, and otherwise there is one. */
    private static Piece amount(Rational level, int ones, Rational r) {
        if (level.isZero()) {
            return new Piece(r.toString(), r.signum() < 0 ? SUM : r.den().equals(BigInteger.ONE) ? ONE_THING : PRODUCT);
        }
        if (level.signum() < 0) {
            return new Piece(r + "/" + zeros(level.negate()), PRODUCT);
        }
        if (ones > 0) {
            return new Piece(r + "*" + zeros(level), PRODUCT);
        }
        if (r.equals(Rational.ONE)) {
            return new Piece(zeros(level), level.equals(Rational.ONE) ? ONE_THING : POWER);
        }
        return new Piece(r.equals(Rational.of(2)) ? "0 + 0" : r + (r.signum() < 0 ? " + " : " - ") + r.abs(), SUM);
    }

    private static String zeros(Rational n) {
        return n.equals(Rational.ONE) ? "0" : n.den().equals(BigInteger.ONE) ? "0^" + n : "0^(" + n + ")";
    }

    // ---- what the lines say ----

    /** Polynomials that are zero, and one that is asked about. */
    private final class Lines {
        final List<Poly> zero = new ArrayList<>();
        final Set<Integer> said = new HashSet<>();
        final Map<Integer, Poly> done = new HashMap<>();

        /** With everything that bears on it. */
        Poly with(int id) {
            Poly out = poly(id);
            Set<Ledger.Equation> left = new LinkedHashSet<>(ledger.equations());
            Set<Integer> differ = new LinkedHashSet<>();
            for (int k = 0; k < ledger.differences().size(); k++) {
                differ.add(k);
            }
            boolean grew = true;
            while (grew) {
                grew = false;
                for (Ledger.Equation e : List.copyOf(left)) {
                    if (bears(e.left(), e.right())) {
                        zero.add(poly(e.left()).minus(poly(e.right())));
                        left.remove(e);
                        grew = true;
                    }
                }
                for (int k : List.copyOf(differ)) {
                    Ledger.Difference d = ledger.differences().get(k);
                    if (bears(d.left(), d.right())) {
                        // What differs is a side that is not 0, so there is one over it.
                        try {
                            Poly apart = poly(d.left()).minus(poly(d.right()));
                            zero.add(Poly.variable(2 * ledger.size() + k).times(apart).minus(Poly.ONE));
                        } catch (NoPolynomial e) {
                            // Then it only rules out what is just that. See different.
                        }
                        differ.remove(k);
                        grew = true;
                    }
                }
            }
            return out;
        }

        private boolean bears(int a, int b) {
            return open(a).stream().anyMatch(said::contains) || open(b).stream().anyMatch(said::contains);
        }

        private Set<Integer> open(int id) {
            Set<Integer> out = reached(id);
            out.removeIf(i -> !(ledger.entry(i) instanceof Entry.Unknown));
            return out;
        }

        Poly poly(int id) {
            Poly out = done.get(id);
            if (out == null) {
                out = write(id);
                done.put(id, out);
            }
            return out;
        }

        private Poly write(int id) {
            return switch (ledger.entry(id)) {
                case Entry.Whole w -> Poly.of(new Rational(w.value(), BigInteger.ONE));
                case Entry.Closed c -> c.op() == Op.ADD ? poly(c.left()).plus(poly(c.right())) : poly(c.left()).times(poly(c.right()));
                case Entry.Completed c -> c.op() == Op.ADD ? poly(c.total()).minus(poly(c.side()))
                        : poly(c.total()).times(under(id, poly(c.side())));
                case Entry.Acted a -> a.join() == Op.ADD ? poly(a.number()).times(poly(a.value())) : power(id, poly(a.value()), poly(a.number()));
                case Entry.Opened o -> {
                    Poly first = Poly.variable(o.pair());
                    Poly second = poly(o.sum()).minus(first);
                    if (said.add(o.pair())) {
                        zero.add(first.times(second).minus(poly(o.product())));
                    }
                    yield o.first() ? first : second;
                }
                case Entry.Unknown _ -> {
                    Poly it = Poly.variable(id);
                    done.put(id, it);
                    said.add(id);
                    if (ledger.definition(id).isPresent()) {
                        zero.add(it.minus(poly(ledger.definition(id).getAsInt())));
                    }
                    yield it;
                }
            };
        }

        /** One over something, which then is not 0. */
        private Poly under(int id, Poly side) {
            if (side.isZero()) {
                throw new NoPolynomial();
            }
            if (side.isNumber()) {
                return Poly.of(Rational.ONE.over(side.number()));
            }
            Poly u = Poly.variable(ledger.size() + id);
            zero.add(u.times(side).minus(Poly.ONE));
            return u;
        }

        private Poly power(int id, Poly base, Poly exponent) {
            if (!exponent.isNumber() || !exponent.number().den().equals(BigInteger.ONE)
                    || exponent.number().abs().compareTo(Rational.of(MAX_DEGREE)) > 0) {
                throw new NoPolynomial();
            }
            int n = exponent.number().num().intValue();
            return n < 0 ? under(id, base).power(-n) : base.power(n);
        }
    }

    /** Whether the lines that bear on it can all hold. */
    private void check(int x) {
        try {
            Lines lines = new Lines();
            lines.with(x);
            if (!lines.zero.isEmpty() && new Basis(lines.zero).clashes()) {
                throw new NothingFits();
            }
        } catch (NoPolynomial e) {
            // Nothing is said about it then.
        }
    }

    /** The values an entry can have if there are only so many. They are the zeros of one polynomial. */
    private Optional<List<Value>> zeros(int id) {
        try {
            Lines lines = new Lines();
            Poly it = lines.with(id);
            int t = Basis.SPARE - 1;
            List<Poly> all = new ArrayList<>(lines.zero);
            all.add(Poly.variable(t).minus(it));
            TreeSet<Integer> others = new TreeSet<>();
            all.forEach(p -> others.addAll(p.variables()));
            others.remove(t);
            Basis basis = new Basis(all, List.of(List.copyOf(others)));
            if (basis.clashes()) {
                throw new NothingFits();
            }
            Optional<Poly> only = basis.polys().stream().filter(p -> p.variables().equals(Set.of(t))).findFirst();
            if (only.isEmpty() || only.get().degree(t) > MAX_DEGREE) {
                return Optional.empty();
            }
            List<Value> out = zeros(only.get(), t);
            return Optional.of(ledger.settlements().isEmpty() ? out : settled(id, out));
        } catch (NoPolynomial e) {
            return Optional.empty();
        }
    }

    /** Those that agree with what was settled between real numbers. */
    private List<Value> settled(int id, List<Value> values) {
        Answer<String> left = new Reals(ledger).digits(id, DIGITS);
        if (left.unsettled() != null) {
            return values;
        }
        List<Value> out = values.stream().filter(v -> about(v.about(),
                d -> d.setScale(DIGITS, RoundingMode.DOWN).toPlainString()).filter(left.possible()::contains).isPresent()).toList();
        if (out.isEmpty()) {
            throw new NothingFits();
        }
        return out;
    }

    private static List<Value> zeros(Poly poly, int t) {
        Poly p = once(poly, t);
        List<Value> out = new ArrayList<>();
        for (Rational r : fractions(p, t)) {
            out.add(rooted(Radicals.of(r)));
            p = Basis.divide(p, Poly.variable(t).minus(Poly.of(r)));
        }
        int n = p.degree(t);
        if (n == 0) {
            return out;
        }
        if (n == 2) {
            Rational a = p.part(t, 2).number();
            Rational b = p.part(t, 1).number();
            Rational inside = b.times(b).minus(a.times(p.part(t, 0).number()).times(Rational.of(4)));
            Radicals root = Radicals.of(inside).power(Rational.of(1, 2)).orElseThrow(() -> new Algebra.TooLarge("the numbers in it are too large"));
            Rational by = Rational.ONE.over(a.plus(a));
            for (int sign : new int[] {1, -1}) {
                out.add(rooted(Radicals.of(b.negate()).plus(root.scale(Rational.of(sign))).scale(by)));
            }
            return out;
        }
        Optional<List<Value>> squares = evenly(p, t);
        if (squares.isPresent()) {
            out.addAll(squares.get());
            return out;
        }
        Piece text = new Piece(ROOT + equation(p, t), SUM);
        RealRoots roots = roots(p, t);
        for (int k = 0; k < roots.count(); k++) {
            int which = k;
            out.add(new Value(text, null, null, true, digits -> {
                Interval i = roots.bounds(which, 4 * digits.getPrecision());
                return Optional.of(new BigDecimal(i.low()).divide(new BigDecimal(BigInteger.ONE.shiftLeft(i.bits())), digits));
            }));
        }
        if (roots.count() < n) {
            out.add(new Value(text, null, null, true, _ -> Optional.empty()));
        }
        return out;
    }

    /** Where only every so many powers are there and those have fractions for zeros, their roots. Not if some are neither real nor square roots. */
    private static Optional<List<Value>> evenly(Poly p, int t) {
        int step = 0;
        for (int k = 1; k <= p.degree(t); k++) {
            step = p.part(t, k).isZero() ? step : BigInteger.valueOf(step).gcd(BigInteger.valueOf(k)).intValue();
        }
        if (step != 2) {
            return Optional.empty();
        }
        Poly half = Poly.ZERO;
        for (int k = 0; k <= p.degree(t); k += 2) {
            Rational c = p.part(t, k).number();
            half = half.plus(k == 0 ? Poly.of(c) : Poly.variable(t).power(k / 2).scale(c));
        }
        List<Rational> squares = fractions(half, t);
        if (squares.size() < half.degree(t)) {
            return Optional.empty();
        }
        List<Value> out = new ArrayList<>();
        for (Rational s : squares) {
            Optional<Radicals> root = Radicals.of(s).power(Rational.of(1, 2));
            if (root.isEmpty()) {
                return Optional.empty();
            }
            out.add(rooted(root.get()));
            out.add(rooted(root.get().scale(Rational.of(-1))));
        }
        return Optional.of(out);
    }

    private static String equation(Poly p, int t) {
        Poly whole = p.scale(p.whole());
        if (whole.part(t, whole.degree(t)).number().signum() < 0) {
            whole = whole.scale(Rational.of(-1));
        }
        StringBuilder out = new StringBuilder();
        for (int k = whole.degree(t); k >= 0; k--) {
            Rational c = whole.part(t, k).number();
            if (c.isZero()) {
                continue;
            }
            String power = k == 0 ? "" : k == 1 ? "x" : "x^" + k;
            String size = k > 0 && c.abs().equals(Rational.ONE) ? power : c.abs() + (k > 0 ? "*" + power : "");
            out.append(out.isEmpty() ? "" : c.signum() < 0 ? " - " : " + ").append(size);
        }
        return out.toString();
    }

    /** The polynomial with each of its zeros once. */
    private static Poly once(Poly p, int t) {
        Poly slope = Poly.ZERO;
        for (int k = 1; k <= p.degree(t); k++) {
            Rational c = p.part(t, k).number().times(Rational.of(k));
            slope = slope.plus(k == 1 ? Poly.of(c) : Poly.variable(t).power(k - 1).scale(c));
        }
        return Basis.divide(p, Basis.gcd(p, slope));
    }

    private static RealRoots roots(Poly p, int t) {
        List<Form> parts = new ArrayList<>();
        for (int k = 0; k <= p.degree(t); k++) {
            parts.add(Form.of(p.part(t, k).number()));
        }
        return new RealRoots(new Algebra(new Ledger()), parts, f -> f.constant().signum());
    }

    /** The zeros that are fractions. Such a zero times the number in front is whole, so each real zero has one candidate. */
    private static List<Rational> fractions(Poly p, int t) {
        List<Rational> out = new ArrayList<>();
        BigInteger front = p.scale(p.whole()).part(t, p.degree(t)).number().num().abs();
        RealRoots roots = roots(p, t);
        for (int k = 0; k < roots.count(); k++) {
            int bits = front.bitLength() + 4;
            Interval i = roots.bounds(k, bits);
            BigInteger near = i.low().add(i.high()).multiply(front).add(BigInteger.ONE.shiftLeft(bits)).shiftRight(bits + 1);
            Rational r = new Rational(near, front);
            Rational at = Rational.ZERO;
            for (int n = p.degree(t); n >= 0; n--) {
                at = at.times(r).plus(p.part(t, n).number());
            }
            if (at.isZero() && !out.contains(r)) {
                out.add(r);
            }
        }
        return out;
    }

    // ---- decimals ----

    private static Reading reading(Value v) {
        String exact = v.piece().text();
        if (exact.matches("-?\\d+")) {
            return new Reading(exact, null);
        }
        if (v.roots() != null && v.roots().number().isPresent()) {
            return new Reading(exact, decimal(v.roots().number().get()));
        }
        return new Reading(exact, about(v.about(), d -> dots(cut(d))).orElse(null));
    }

    private static BigDecimal cut(BigDecimal d) {
        return d.round(new MathContext(DIGITS, RoundingMode.DOWN));
    }

    /** All of it if that is short, and otherwise cut off, with dots. */
    private static String decimal(Rational r) {
        if (r.isZero()) {
            return "0";
        }
        BigDecimal top = new BigDecimal(r.num());
        BigDecimal bottom = new BigDecimal(r.den());
        BigDecimal some = top.divide(bottom, new MathContext(DIGITS, RoundingMode.DOWN));
        return some.multiply(bottom).compareTo(top) == 0 ? plain(some) : dots(some);
    }

    /** A number between these two, or {@code null} if they are too far apart. */
    static String between(Rational low, Rational high) {
        BigDecimal[] ends = new BigDecimal[2];
        for (int k = 0; k < 2; k++) {
            Rational r = k == 0 ? low : high;
            ends[k] = new BigDecimal(r.num()).divide(new BigDecimal(r.den()), new MathContext(DIGITS, RoundingMode.DOWN));
        }
        return ends[0].compareTo(ends[1]) == 0 && ends[0].signum() != 0 ? dots(ends[0]) : null;
    }

    /** Cut off here. Far from 1 it is given with a power of 10. */
    private static String dots(BigDecimal d) {
        int power = d.precision() - d.scale() - 1;
        return Math.abs(power) <= MAX_PLACES ? d.toPlainString() + "..." : d.movePointLeft(power).toPlainString() + "...*10^" + power;
    }

    private static String plain(BigDecimal d) {
        BigDecimal short_ = d.stripTrailingZeros();
        return (short_.scale() < 0 ? short_.setScale(0) : short_).toPlainString();
    }

    /** Works out more digits until twice as many show the same. */
    private static Optional<String> about(Function<MathContext, Optional<BigDecimal>> of, Function<BigDecimal, String> show) {
        String before = null;
        for (int digits = 2 * DIGITS; digits <= MOST_DIGITS; digits *= 2) {
            Optional<BigDecimal> d = of.apply(new MathContext(digits));
            if (d.isEmpty()) {
                return Optional.empty();
            }
            String now = show.apply(d.get());
            if (now.equals(before)) {
                return Optional.of(now);
            }
            before = now;
        }
        return Optional.empty();
    }
}

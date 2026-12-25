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

/**
 * The reading in which laws belong to values. A value is <em>ordinary</em> until something shows that it is not, and the laws of arithmetic are
 * used only where everything they touch is ordinary. The rest is left with the lines of the ledger, as in {@link NoLaws}.
 *
 * <p>An unknown needs no definition. It is carried along by name, and what is said of it with {@link Ledger#equate} is used wherever it bears on
 * a question. An ordinary value is a number, real or not.
 *
 * <p>These are not ordinary:
 * <ul>
 * <li>what completes a side of zero, as {@code 1/0}. It is new, with its one line, {@code 1/0 * 0 = 1};
 * <li>an unknown that no ordinary value fits, as {@code x = x + 1};
 * <li>what is made from one of those, unless the lines bring it back, as they do {@code 1/0 * 0}.
 * </ul>
 * So {@code 0/0} could be anything, and an answer that divided by something that may be zero says so as a condition.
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
        /** Not ordinary, and known only by its lines. */
        NEW,
        /** Two lines cannot both hold. */
        NOTHING,
        /** Could be anything, or was not worked out. */
        UNSETTLED
    }

    /**
     * What was found: {@code values}, any of which it can be, {@code where} that is all that is known of it, and only {@code when} these are
     * so.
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
                case NUMBERS, TERMS -> out;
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

    private static final Set<Boolean> EITHER = Set.of(true, false);
    private static final int MAX_NUMBER_POWER = 4096;
    private static final int MAX_ROOT = 64;
    private static final int MAX_DEGREE = 40;

    private final Ledger ledger;
    private final IntFunction<String> names;

    // ---- what the ledger came to ----

    private List<Integer> built = List.of();
    /** Unknowns that are not ordinary, and entries that divide by zero. */
    private final Set<Integer> off = new HashSet<>();
    private int[] parent;
    private final Map<Integer, Rational> numbers = new HashMap<>();
    private final Map<Rational, Integer> byNumber = new HashMap<>();
    private final Map<Node, Integer> nodes = new HashMap<>();
    private Value[] own;
    private final Map<Integer, Value> shared = new HashMap<>();
    /** Why an entry without a value is not simply new. */
    private String[] open;
    /** What each entry that divides divides by. */
    private final Map<Integer, Poly> divides = new TreeMap<>();
    private List<Line> lines = List.of();
    /** What the lines make zero. */
    private List<Poly> zero = List.of();
    /** What was already worked out from the same polynomials and sides. */
    private final Map<List<Set<Poly>>, List<Poly>> made = new HashMap<>();
    private String clash;
    private String tooLarge;

    public Ordinary(Ledger ledger) {
        this(ledger, id -> "#" + id);
    }

    /** The same, with a name for each unknown, for showing only. */
    public Ordinary(Ledger ledger, IntFunction<String> names) {
        this.ledger = ledger;
        this.names = names;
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
        for (int id : new int[] {x, y}) {
            if (value(id) == null && open[id] != null) {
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
            List<Poly> left = left(sides(List.of(a, b)));
            if (clashes(left)) {
                return Answer.unsettled(EITHER, "what it divides by cannot all be other than 0");
            }
            Poly apart = a.top().times(b.bottom()).minus(b.top().times(a.bottom()));
            return Basis.vanishes(apart, left) ? Answer.of(Set.of(true))
                    : Basis.never(apart, left) ? Answer.of(Set.of(false)) : Answer.of(EITHER);
        } catch (Algebra.TooLarge e) {
            return Answer.unsettled(EITHER, e.getMessage());
        }
    }

    /** What has to be other than zero for an answer about these entries. Empty if nothing does. */
    public List<String> when(int... ids) {
        build();
        List<Value> values = new ArrayList<>();
        for (int id : ids) {
            if (clash != null || tooLarge != null || value(id) == null) {
                return List.of();
            }
            values.add(value(id));
        }
        try {
            return ids.length > 1 && find(ids[0]) == find(ids[1]) ? List.of() : conditions(sides(values));
        } catch (Algebra.TooLarge e) {
            return List.of();
        }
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
        // The unknowns asked about go first, so that they are said by the others.
        List<List<Integer>> asked = new ArrayList<>();
        for (int id : unknowns(x)) {
            if (ledger.entry(id) instanceof Entry.Unknown) {
                asked.add(List.of(id));
            }
        }
        List<String> when = conditions(sides);
        Optional<Found> numbers = numbers(raw, left, when, x);
        if (numbers.isPresent()) {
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
            Poly least = alone == null ? null : least(basis, alone);
            if (least == null) {
                // No line bears on it, so it stays as it was typed unless something shorter says the same.
                String typed = typed(x, new HashSet<>()).text();
                String text = text(raw).text();
                return size(typed) <= size(text) ? found(Kind.TERMS, typed) : new Found(Kind.TERMS, List.of(text), null, when);
            }
            if (least.degree(alone) == 1) {
                Poly front = least.part(alone, 1);
                List<Poly> all = new ArrayList<>(sides);
                all.add(front);
                out = shorter(v.as(least.part(alone, 0).scale(Rational.of(-1)), front));
                when = conditions(all);
            } else {
                where = equation(least, alone, name(alone));
            }
        }
        return new Found(Kind.TERMS, List.of(text(out).text()), where, when);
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

    /** If only so many numbers fit, those. */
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
        TreeSet<Integer> others = new TreeSet<>();
        all.forEach(p -> others.addAll(p.variables()));
        others.remove(it);
        Optional<Poly> only = new Basis(all, List.of(List.copyOf(others))).polys().stream()
                .filter(p -> p.variables().equals(Set.of(it))).findFirst();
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
            // The root of a positive number is the positive one, so that is the only one to show.
            boolean positive = alone != null && ledger.entry(alone) instanceof Entry.Acted a && value(a.value()) != null
                    && value(a.value()).isNumber() && value(a.value()).number().signum() > 0;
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
                return Optional.of(new Found(Kind.NUMBERS, List.of(name.text()), where + " (no real number)", when));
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
    private static Poly once(Poly p, int x) {
        Map<Map<Integer, Integer>, Rational> slope = new HashMap<>();
        for (int k = 1; k <= p.degree(x); k++) {
            Rational c = p.part(x, k).number().times(Rational.of(k));
            if (!c.isZero()) {
                slope.put(k == 1 ? Map.of() : Map.of(x, k - 1), c);
            }
        }
        return Basis.divide(p, Basis.gcd(p, new Poly(slope)));
    }

    private static RealRoots roots(Poly p, int x) {
        List<Form> parts = new ArrayList<>();
        for (int k = 0; k <= p.degree(x); k++) {
            parts.add(Form.of(p.part(x, k).number()));
        }
        return new RealRoots(new Algebra(new Ledger()), parts, f -> f.constant().signum());
    }

    /** The zeros that are fractions. Such a zero times the number in front is whole, so each real zero is narrowed to one candidate. */
    private static List<Rational> fractions(Poly p, int x) {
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

    private static boolean clashes(List<Poly> zero) {
        return zero.size() == 1 && zero.getFirst().isNumber();
    }

    private List<String> conditions(Collection<Poly> sides) {
        Set<String> out = new LinkedHashSet<>();
        Basis basis = new Basis(zero);
        Set<Poly> seen = new HashSet<>();
        for (Poly side : sides) {
            if (Basis.never(side, zero) || !seen.add(basis.reduce(side))) {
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
                out.add(text(Poly.variable(id)).text() + " is not 0");
            }
            if (!p.isNumber()) {
                out.add(text(p.scale(p.whole())).text() + " is not 0");
            }
        }
        return List.copyOf(out);
    }

    // ---- building ----

    private void build() {
        List<Integer> now = new ArrayList<>(List.of(ledger.size(), ledger.equations().size()));
        for (int id = 0; id < ledger.size(); id++) {
            if (ledger.entry(id) instanceof Entry.Unknown) {
                now.add(ledger.definition(id).orElse(-1));
            }
        }
        if (now.equals(built)) {
            return;
        }
        built = now;
        off.clear();
        made.clear();
        tooLarge = null;
        try {
            while (!attempt()) {
                // Something more was found not to be ordinary, so what rested on it is worked out again.
            }
        } catch (Algebra.TooLarge e) {
            tooLarge = e.getMessage();
        }
    }

    /** Works everything out, unless something is found not to be ordinary that was taken to be. */
    private boolean attempt() {
        clash = null;
        zero = List.of();
        write();
        while (true) {
            int before = off.size();
            close();
            if (clash != null) {
                return !onlyByLaws() || off.size() == before;
            }
            evaluate();
            if (off.size() > before) {
                return false;
            }
            lines = lines();
            zero = zero(lines);
            reasons();
            if (spread() || dividesByZero()) {
                return false;
            }
            if (clashes(zero)) {
                List<Line> least = least(lines);
                least.forEach(l -> off.addAll(l.from()));
                if (off.size() == before) {
                    least.forEach(l -> off.addAll(l.unknowns()));
                }
                if (off.size() == before && (!onlyByLaws() || off.size() == before)) {
                    clash = clash == null ? "the lines cannot all hold" : clash;
                    return true;
                }
                return false;
            }
            if (!settle()) {
                return true;
            }
        }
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
        for (boolean changed = true; changed;) {
            changed = false;
            for (int id = 0; id < n; id++) {
                if (own[id] == null && open[id] == null) {
                    try {
                        own[id] = work(id);
                    } catch (Algebra.TooLarge e) {
                        open[id] = e.getMessage();
                    }
                    if (own[id] != null) {
                        shared.putIfAbsent(find(id), own[id]);
                        changed = true;
                    }
                }
            }
        }
    }

    /** Finds every entry whose parts leave it open, whether or not other lines tell its value. */
    private void reasons() {
        for (boolean changed = true; changed;) {
            changed = false;
            for (int id = 0; id < ledger.size(); id++) {
                if (own[id] == null && open[id] == null) {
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
            if (value(m) == null && open[m] != null) {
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

    private Value work(int id) {
        return switch (ledger.entry(id)) {
            case Entry.Whole w -> Value.of(Poly.of(new Rational(w.value(), BigInteger.ONE)));
            case Entry.Unknown _ -> off.contains(id) ? null : Value.of(Poly.variable(id));
            case Entry.Opened _ -> off.contains(id) ? null : Value.of(Poly.variable(id));
            case Entry.Closed c -> close(c.op(), value(c.left()), value(c.right()));
            case Entry.Completed c when c.op() == Op.ADD -> {
                Value side = value(c.side());
                yield side == null ? null : close(Op.ADD, value(c.total()),
                        side.as(side.top().scale(Rational.of(-1)), side.bottom()));
            }
            case Entry.Completed c -> over(id, value(c.total()), value(c.side()));
            case Entry.Acted a when a.join() == Op.ADD -> close(Op.MUL, value(a.number()), value(a.value()));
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
                default -> { }
            }
        }
        return out;
    }

    /** {@code base^(p/q)} is some value whose {@code q}th power is {@code base^p}. */
    private void root(List<Line> out, int id, Value base, Value exponent) {
        if (!exponent.isNumber()) {
            return;
        }
        Rational n = exponent.number();
        if (n.den().equals(BigInteger.ONE) || n.den().compareTo(BigInteger.valueOf(MAX_ROOT)) > 0
                || n.abs().num().compareTo(BigInteger.valueOf(MAX_ROOT)) > 0) {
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
            polys.add(l.zero());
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
        for (int id = 0; id < ledger.size(); id++) {
            if (own[id] == null && open[id] == null) {
                isNew.add(find(id));
            } else if (own[id] != null && !(ledger.entry(id) instanceof Entry.Unknown)) {
                // Its value may only be borrowed from an unknown here, and then it holds nothing.
                Integer alone = alone(own[id]);
                if (alone == null || find(alone) != find(id)) {
                    held.add(find(id));
                }
            }
        }
        isNew.removeAll(held);
        boolean out = false;
        for (int id = 0; id < ledger.size(); id++) {
            if (ledger.entry(id) instanceof Entry.Unknown && isNew.contains(find(id))) {
                out |= off.add(id);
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

    /** Lines that no ordinary values fit, none of which can be left out. */
    private List<Line> least(List<Line> lines) {
        List<Line> out = new ArrayList<>(lines);
        for (Line l : lines) {
            List<Line> without = new ArrayList<>(out);
            without.remove(l);
            if (clashes(zero(without))) {
                out = without;
            }
        }
        return out;
    }

    /** Tells the lines what the laws found, where that needs no condition. Says whether that was anything new. */
    private boolean settle() {
        List<Poly> sure = zero(lines.stream().filter(l -> l.sides().values().stream().allMatch(s -> Basis.never(s, zero))).toList());
        Basis basis = new Basis(sure);
        Map<Poly, Integer> found = new HashMap<>();
        boolean out = false;
        for (int id = 0; id < ledger.size(); id++) {
            Value v = own[id];
            if (v == null || numbers.containsKey(find(id)) || !v.sides().values().stream().allMatch(s -> Basis.never(s, sure))) {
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
                clash = "the lines make " + before + " and " + r + " one";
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
                clash = "the lines make " + x + " and " + y + " one";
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
    private static BigInteger root(BigInteger n, int q) {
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
        return ledger.entry(id) instanceof Entry.Acted ? typed(id, new HashSet<>()).text() : names.apply(id);
    }

    private Piece text(Poly p) {
        if (p.isNumber()) {
            return text(p.number());
        }
        TreeMap<String, Rational> byName = new TreeMap<>();
        Map<String, Integer> degree = new HashMap<>();
        boolean one = false;
        for (var e : p.terms().entrySet()) {
            Map<String, Integer> sorted = new TreeMap<>();
            e.getKey().forEach((id, n) -> sorted.put(name(id), n));
            List<String> parts = new ArrayList<>();
            sorted.forEach((name, n) -> parts.add(n == 1 ? name : (name.contains("^") ? "(" + name + ")" : name) + "^" + n));
            String text = String.join(" ", parts);
            byName.put(text, e.getValue());
            degree.put(text, e.getKey().values().stream().mapToInt(n -> n).sum());
            one = parts.size() == 1 && e.getValue().equals(Rational.ONE);
        }
        List<String> order = new ArrayList<>(byName.keySet());
        order.sort((a, b) -> degree.get(b) - degree.get(a));
        if (byName.get(order.getFirst()).signum() < 0) {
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
        return java.util.regex.Pattern.compile("[\\p{L}_#0-9]+").matcher(text).results().count();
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
            case Entry.Unknown _ -> value(id) != null ? new Piece(names.apply(id), ONE_THING) : stands(id, within);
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

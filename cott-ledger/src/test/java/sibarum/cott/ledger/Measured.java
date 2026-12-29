package sibarum.cott.ledger;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the names in lines about slopes stand for, so that an area among them can be written as a number for {@link Smt}. {@code D} is the slope by {@code x},
 * {@code J} the area from where it starts, {@code v} the same everywhere, {@code u} reads off somewhere, and others are one polynomial in {@code x} over another.
 * It shares nothing with {@link Areas} but this reading, and knows less: only lines that say these things outright, as {@code $Calculus()} and {@code $Pi()} do.
 *
 * <p>All other names are numbers, unless they are in a line that is about more than that. Then nothing with them in it is written.
 */
final class Measured {

    /** What an entry comes to with everything multiplied out, where the order counts: how often each row of names is there. */
    private record Sum(Map<List<Integer>, Rational> terms) {}

    private record Slope(int x, int d, int j, int v, Rational from) {}

    private record Reads(int u, int x, Rational at) {}

    private record Over(List<Rational> top, List<Rational> bottom) {}

    /** So many times some areas and some numbers, which are entries. */
    record Term(Rational times, List<Strips.Under> areas, List<Integer> numbers) {}

    private static final int MAX_TERMS = 500;
    private static final int MAX_DEGREE = 40;
    private static final List<Rational> ONE = List.of(Rational.ONE);

    private final Ledger ledger;
    private final List<Slope> slopes = new ArrayList<>();
    private final Map<Integer, Reads> reads = new HashMap<>();
    /** What {@code u v} is. */
    private final Map<List<Integer>, Rational> ones = new HashMap<>();
    /** By the {@code x} that they are functions of. */
    private final Map<Integer, Map<Integer, Over>> functions = new HashMap<>();
    /** Names that are no numbers: those with a meaning here, and those that nothing is known of. */
    private final Set<Integer> roles = new HashSet<>();
    private final Set<Integer> others;
    private final Map<Integer, Sum> sums = new HashMap<>();

    /** {@code others} are names that are known not to be numbers. */
    Measured(Ledger ledger, List<Typed.Item> said, Set<Integer> others) {
        this.ledger = ledger;
        this.others = new HashSet<>(others);
        List<Map<List<Integer>, Rational>> zeros = new ArrayList<>();
        for (Typed.Item item : said) {
            for (int k = 1; k < item.sides().size(); k++) {
                Sum a = sum(item.sides().get(k - 1));
                Sum b = sum(item.sides().get(k));
                if (item.signs().get(k - 1) == Typed.Sign.SAME && a != null && b != null) {
                    zeros.add(plus(a, b, Rational.of(-1)).terms());
                }
            }
        }
        slopes(zeros);
        if (slopes.isEmpty()) {
            return;
        }
        reads(zeros);
        slopes.stream().map(Slope::x).distinct().forEach(x -> functions.put(x, functions(x, zeros)));
        slopes.forEach(s -> roles.addAll(List.of(s.x(), s.d(), s.j(), s.v())));
        roles.addAll(reads.keySet());
        functions.values().forEach(f -> roles.addAll(f.keySet()));
        // A name in a line that cannot be written may be anything.
        for (boolean changed = true; changed;) {
            changed = false;
            for (Typed.Item item : said) {
                if (!item.sides().stream().allMatch(this::isNumber)) {
                    for (int id : item.sides()) {
                        changed |= addOthers(id);
                    }
                }
            }
        }
    }

    boolean isEmpty() {
        return slopes.isEmpty();
    }

    // ---- what the names are ----

    private static boolean is(Map<List<Integer>, Rational> z, Map<List<Integer>, Rational> wanted) {
        // The same up to some number of times.
        if (z.size() != wanted.size() || !z.keySet().equals(wanted.keySet())) {
            return false;
        }
        List<Integer> any = z.keySet().iterator().next();
        Rational by = z.get(any).over(wanted.get(any));
        return z.entrySet().stream().allMatch(e -> e.getValue().equals(wanted.get(e.getKey()).times(by)));
    }

    private void slopes(List<Map<List<Integer>, Rational>> zeros) {
        Rational one = Rational.ONE;
        Rational less = Rational.of(-1);
        Set<Integer> letters = new HashSet<>();
        zeros.forEach(z -> z.keySet().forEach(letters::addAll));
        for (int d : letters) {
            for (int x : letters) {
                if (d == x || zeros.stream().noneMatch(z -> is(z, Map.of(List.of(d, x), one, List.of(x, d), less, List.of(), less)))) {
                    continue;
                }
                for (int j : letters) {
                    if (zeros.stream().noneMatch(z -> is(z, Map.of(List.of(d, j), one, List.of(), less)))) {
                        continue;
                    }
                    for (Map<List<Integer>, Rational> z : zeros) {
                        Rational k = z.get(List.of(j, d, x));
                        Rational a = k == null ? null : z.getOrDefault(List.of(), Rational.ZERO).over(k);
                        if (a == null || !is(z, a.isZero() ? Map.of(List.of(j, d, x), one, List.of(x), less)
                                : Map.of(List.of(j, d, x), one, List.of(j, d), a.negate(), List.of(x), less, List.of(), a))) {
                            continue;
                        }
                        for (int v : letters) {
                            if (zeros.stream().anyMatch(w -> is(w, Map.of(List.of(d, v), one)))) {
                                slopes.add(new Slope(x, d, j, v, a));
                            }
                        }
                    }
                }
            }
        }
    }

    private void reads(List<Map<List<Integer>, Rational>> zeros) {
        for (Map<List<Integer>, Rational> z : zeros) {
            for (List<Integer> w : z.keySet()) {
                if (w.size() != 2) {
                    continue;
                }
                int u = w.getFirst();
                int last = w.getLast();
                Rational k = z.get(w);
                if (slopes.stream().anyMatch(s -> s.x() == last && u != s.x() && u != s.d() && u != s.j())) {
                    Rational at = z.getOrDefault(List.of(u), Rational.ZERO).over(k).negate();
                    if (z.size() == (at.isZero() ? 1 : 2)) {
                        reads.putIfAbsent(u, new Reads(u, last, at));
                    }
                } else if (slopes.stream().anyMatch(s -> s.v() == last && u != s.d() && u != s.j())) {
                    Rational c = z.getOrDefault(List.of(), Rational.ZERO).over(k).negate();
                    if (z.size() == (c.isZero() ? 1 : 2)) {
                        ones.putIfAbsent(w, c);
                    }
                }
            }
        }
    }

    private static Map<Integer, Over> functions(int x, List<Map<List<Integer>, Rational>> zeros) {
        Map<Integer, Over> out = new LinkedHashMap<>();
        out.put(x, new Over(List.of(Rational.ZERO, Rational.ONE), ONE));
        for (boolean changed = true; changed;) {
            changed = false;
            for (Map<List<Integer>, Rational> z : zeros) {
                Set<Integer> open = new HashSet<>();
                z.keySet().forEach(open::addAll);
                open.removeAll(out.keySet());
                if (open.size() != 1) {
                    continue;
                }
                int g = open.iterator().next();
                Over is = commutes(g, x, zeros) ? solved(z, g, out) : null;
                if (is != null) {
                    out.put(g, is);
                    changed = true;
                }
            }
        }
        return out;
    }

    /** Whether a line says so, or {@code g x} and {@code x g} are both 1. */
    private static boolean commutes(int g, int x, List<Map<List<Integer>, Rational>> zeros) {
        Rational less = Rational.of(-1);
        return zeros.stream().anyMatch(z -> is(z, Map.of(List.of(g, x), Rational.ONE, List.of(x, g), less)))
                || zeros.stream().anyMatch(z -> is(z, Map.of(List.of(g, x), Rational.ONE, List.of(), less)))
                && zeros.stream().anyMatch(z -> is(z, Map.of(List.of(x, g), Rational.ONE, List.of(), less)));
    }

    /** What {@code g} is if this is 0 and {@code g} is nowhere in it twice over. */
    private static Over solved(Map<List<Integer>, Rational> z, int g, Map<Integer, Over> known) {
        Over by = new Over(List.of(), ONE);
        Over rest = by;
        for (var t : z.entrySet()) {
            Over product = new Over(List.of(t.getValue()), ONE);
            for (int letter : t.getKey()) {
                product = letter == g ? product : times(product, known.get(letter));
            }
            long times = t.getKey().stream().filter(l -> l == g).count();
            if (times > 1 || product.top().size() > MAX_DEGREE || product.bottom().size() > MAX_DEGREE) {
                return null;
            }
            by = times == 1 ? plus(by, product) : by;
            rest = times == 0 ? plus(rest, product) : rest;
        }
        return by.top().isEmpty() ? null : over(times(rest.top(), List.of(Rational.of(-1)), by.bottom()), times(rest.bottom(), by.top()));
    }

    // ---- which entries are numbers ----

    /** Whether it is made of numbers and areas only. */
    boolean isNumber(int id) {
        Sum s = sum(id);
        return s != null && s.terms().entrySet().stream().allMatch(t -> term(t.getKey(), t.getValue()) != null);
    }

    /** What an entry with areas in it is made of, or {@code null} if there are none and it is written like any other. */
    List<Term> areas(int id) {
        Sum s = sum(id);
        if (s == null || s.terms().keySet().stream().flatMap(List::stream).noneMatch(roles::contains)) {
            return null;
        }
        return s.terms().entrySet().stream().map(t -> term(t.getKey(), t.getValue())).toList();
    }

    private boolean isNumberName(int id) {
        return switch (ledger.entry(id)) {
            case Entry.Unknown _ -> !roles.contains(id) && !others.contains(id)
                    && ledger.rests().stream().filter(r -> r.rest() == id).allMatch(r -> isNumber(r.total()) && isNumber(r.side()));
            case Entry.Completed c -> isNumber(c.total()) && isNumber(c.side());
            case Entry.Acted a -> isNumber(a.number()) && isNumber(a.value());
            default -> false;
        };
    }

    private boolean addOthers(int id) {
        return switch (ledger.entry(id)) {
            case Entry.Unknown _ -> {
                boolean added = !roles.contains(id) && others.add(id);
                if (added) {
                    ledger.rests().stream().filter(r -> r.rest() == id).forEach(r -> List.of(r.total(), r.side()).forEach(this::addOthers));
                }
                yield added;
            }
            case Entry.Closed c -> addOthers(c.left()) | addOthers(c.right());
            case Entry.Completed c -> addOthers(c.total()) | addOthers(c.side());
            case Entry.Acted a -> addOthers(a.number()) | addOthers(a.value());
            default -> false;
        };
    }

    /** {@code null} if it is not only numbers and areas. */
    private Term term(List<Integer> word, Rational times) {
        List<Integer> numbers = new ArrayList<>();
        List<Integer> rest = new ArrayList<>();
        for (int id : word) {
            if (roles.contains(id)) {
                rest.add(id);
            } else if (isNumberName(id)) {
                numbers.add(id);
            } else {
                return null;
            }
        }
        List<Strips.Under> areas = new ArrayList<>();
        Rational all = times;
        for (int at = 0; at < rest.size();) {
            int end = end(at, rest);
            Rational by = end == rest.size() ? null : area(rest.subList(at, end + 1), areas);
            if (by == null) {
                return null;
            }
            all = all.times(by);
            at = end + 1;
        }
        return new Term(all, areas, numbers);
    }

    /** Where the next {@code v} is. */
    private int end(int from, List<Integer> word) {
        int end = from;
        while (end < word.size() && !isV(word.get(end))) {
            end++;
        }
        return end;
    }

    private boolean isV(int id) {
        return slopes.stream().anyMatch(s -> s.v() == id);
    }

    /** {@code u}, functions, perhaps {@code J} and more functions, and {@code v}. The area is added to {@code areas}, and this is how many of it. */
    private Rational area(List<Integer> word, List<Strips.Under> areas) {
        Reads u = reads.get(word.getFirst());
        Rational one = ones.get(List.of(word.getFirst(), word.getLast()));
        if (u == null || one == null) {
            return null;
        }
        List<Integer> inside = word.subList(1, word.size() - 1);
        for (Slope s : slopes) {
            if (s.x() != u.x() || s.v() != word.getLast()) {
                continue;
            }
            int j = inside.indexOf(s.j());
            Over before = product(s, inside.subList(0, j < 0 ? inside.size() : j));
            Over after = j < 0 ? null : product(s, inside.subList(j + 1, inside.size()));
            if (before == null || j >= 0 && after == null || Strips.at(before.bottom(), u.at()).isZero()) {
                continue;
            }
            Rational out = one.times(Strips.at(before.top(), u.at()).over(Strips.at(before.bottom(), u.at())));
            if (j < 0) {
                return out;
            }
            if (after.top().isEmpty()) {
                return Rational.ZERO;
            }
            boolean on = s.from().compareTo(u.at()) < 0;
            if (s.from().equals(u.at())) {
                return Strips.at(after.bottom(), u.at()).isZero() ? null : Rational.ZERO;
            }
            // Written in one way only, so that twice a function has twice the area.
            Rational top = after.top().getLast();
            Rational bottom = after.bottom().getLast();
            areas.add(new Strips.Under(after.top().stream().map(r -> r.over(top)).toList(), after.bottom().stream().map(r -> r.over(bottom)).toList(),
                    on ? s.from() : u.at(), on ? u.at() : s.from()));
            return out.times(top.over(bottom)).times(Rational.of(on ? 1 : -1));
        }
        return null;
    }

    private Over product(Slope s, List<Integer> letters) {
        Over out = new Over(ONE, ONE);
        for (int letter : letters) {
            Over is = functions.get(s.x()).get(letter);
            if (is == null) {
                return null;
            }
            out = times(out, is);
        }
        return out;
    }

    // ---- multiplying out ----

    /** {@code null} if it gets too long. What cannot be multiplied out stands there as if it were a name. */
    private Sum sum(int id) {
        if (!sums.containsKey(id)) {
            sums.put(id, newSum(id));
        }
        return sums.get(id);
    }

    private Sum newSum(int id) {
        Sum itself = new Sum(Map.of(List.of(id), Rational.ONE));
        return switch (ledger.entry(id)) {
            case Entry.Whole w -> number(new Rational(w.value(), BigInteger.ONE));
            case Entry.Closed c when c.op() == Op.ADD -> plus(sum(c.left()), sum(c.right()), Rational.ONE);
            case Entry.Closed c -> times(sum(c.left()), sum(c.right()));
            case Entry.Completed c when c.op() == Op.ADD -> plus(sum(c.total()), sum(c.side()), Rational.of(-1));
            case Entry.Completed c -> {
                Rational by = number(sum(c.side()));
                yield by == null || by.isZero() ? itself : times(sum(c.total()), number(Rational.ONE.over(by)));
            }
            case Entry.Acted a when a.join() == Op.ADD -> times(sum(a.number()), sum(a.value()));
            case Entry.Acted a -> {
                Rational n = number(sum(a.number()));
                if (n == null || !n.den().equals(BigInteger.ONE) || n.signum() < 0 || n.compareTo(Rational.of(MAX_DEGREE)) > 0) {
                    yield itself;
                }
                Sum out = number(Rational.ONE);
                for (int k = 0; k < n.num().intValueExact(); k++) {
                    out = times(out, sum(a.value()));
                }
                yield out;
            }
            default -> itself;
        };
    }

    private static Sum number(Rational r) {
        return new Sum(r.isZero() ? Map.of() : Map.of(List.of(), r));
    }

    private static Rational number(Sum s) {
        return s == null || s.terms().size() > 1 ? null : s.terms().isEmpty() ? Rational.ZERO : s.terms().get(List.of());
    }

    private static Sum plus(Sum a, Sum b, Rational times) {
        if (a == null || b == null) {
            return null;
        }
        Map<List<Integer>, Rational> out = new LinkedHashMap<>(a.terms());
        b.terms().forEach((w, r) -> add(out, w, r.times(times)));
        return out.size() > MAX_TERMS ? null : new Sum(out);
    }

    private static Sum times(Sum a, Sum b) {
        if (a == null || b == null || a.terms().size() * b.terms().size() > 20 * MAX_TERMS) {
            return null;
        }
        Map<List<Integer>, Rational> out = new LinkedHashMap<>();
        a.terms().forEach((v, r) -> b.terms().forEach((w, s) -> {
            List<Integer> both = new ArrayList<>(v);
            both.addAll(w);
            add(out, both, r.times(s));
        }));
        return out.size() > MAX_TERMS ? null : new Sum(out);
    }

    private static void add(Map<List<Integer>, Rational> to, List<Integer> word, Rational times) {
        Rational now = to.getOrDefault(word, Rational.ZERO).plus(times);
        if (now.isZero()) {
            to.remove(word);
        } else {
            to.put(word, now);
        }
    }

    // ---- polynomials by their powers ----

    @SafeVarargs
    private static List<Rational> times(List<Rational>... all) {
        List<Rational> out = ONE;
        for (List<Rational> p : all) {
            List<Rational> next = new ArrayList<>();
            for (int i = 0; i < out.size(); i++) {
                for (int k = 0; k < p.size(); k++) {
                    while (next.size() <= i + k) {
                        next.add(Rational.ZERO);
                    }
                    next.set(i + k, next.get(i + k).plus(out.get(i).times(p.get(k))));
                }
            }
            out = next;
        }
        return out;
    }

    private static List<Rational> plus(List<Rational> a, List<Rational> b, Rational times) {
        List<Rational> out = new ArrayList<>();
        for (int k = 0; k < Math.max(a.size(), b.size()); k++) {
            out.add((k < a.size() ? a.get(k) : Rational.ZERO).plus(k < b.size() ? b.get(k).times(times) : Rational.ZERO));
        }
        while (!out.isEmpty() && out.getLast().isZero()) {
            out.removeLast();
        }
        return out;
    }

    private static Over times(Over a, Over b) {
        return over(times(a.top(), b.top()), times(a.bottom(), b.bottom()));
    }

    private static Over plus(Over a, Over b) {
        return over(plus(times(a.top(), b.bottom()), times(b.top(), a.bottom()), Rational.ONE), times(a.bottom(), b.bottom()));
    }

    /** With nothing in both. */
    private static Over over(List<Rational> top, List<Rational> bottom) {
        if (top.isEmpty()) {
            return new Over(List.of(), ONE);
        }
        List<Rational> a = top;
        List<Rational> b = bottom;
        while (!b.isEmpty()) {
            List<Rational> left = divided(a, b, null);
            a = b;
            b = left;
        }
        List<Rational> up = new ArrayList<>();
        List<Rational> down = new ArrayList<>();
        divided(top, a, up);
        divided(bottom, a, down);
        return new Over(List.copyOf(up), List.copyOf(down));
    }

    /** What is left of {@code a}. How often {@code b} is in it is put in {@code times}. */
    private static List<Rational> divided(List<Rational> a, List<Rational> b, List<Rational> times) {
        List<Rational> left = a;
        while (left.size() >= b.size()) {
            Rational q = left.getLast().over(b.getLast());
            int up = left.size() - b.size();
            List<Rational> part = new ArrayList<>(Collections.nCopies(up, Rational.ZERO));
            part.addAll(b);
            left = plus(left, part, q.negate());
            if (times != null) {
                while (times.size() <= up) {
                    times.add(Rational.ZERO);
                }
                times.set(up, q);
            }
        }
        return left;
    }
}

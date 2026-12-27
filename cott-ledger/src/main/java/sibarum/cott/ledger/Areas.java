package sibarum.cott.ledger;

import java.math.BigInteger;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * How large an integral is. To the ledger {@code J} is only something that undoes {@code D}. Here {@code D} is read as the slope by a real number
 * {@code x}, {@code J} as the area from where it starts, {@code v} as a function that is the same everywhere, and a {@code u} with
 * {@code u x = a u} as reading off at {@code a}. So {@code u J r v} is the area under {@code r} from there to {@code a}, which is a real number.
 *
 * <p>Only a function that is one polynomial in {@code x} over another, with fractions in them, can be measured. It is cut into strips, and in each it is
 * written as a series with bounds on what is left out. So the bounds on the area always hold.
 */
final class Areas {

    /** {@code D x - x D = 1}, {@code D J = 1}, {@code D v = 0}, and {@code J} starts where {@code x} is {@code from}. */
    private record Slope(int x, int d, int j, int v, Rational from) {}

    /** One polynomial over another, by the powers of {@code x}. */
    private record Over(List<Rational> top, List<Rational> bottom) {}

    static final int BITS = 192;
    private static final int MAX_LETTERS = 40;
    private static final int MAX_DEGREE = 40;
    private static final int MAX_STRIPS = 400;
    private static final int MAX_TERMS = 4000;
    /** What a series leaves out has to come to less than this. */
    private static final BigInteger SMALL = BigInteger.ONE.shiftLeft(BITS - 160);

    private static final List<Rational> ONE = List.of(Rational.ONE);

    private final Rules rules;
    private final List<Slope> slopes = new ArrayList<>();
    /** What each letter is as a function of the {@code x} of a slope. */
    private final Map<Slope, Map<Integer, Over>> functions = new HashMap<>();
    /** The area under {@code f}. */
    private record Under(Over f, Rational from, Rational to) {}

    /** So many of one area. */
    private record Times(Rational times, Under area) {}

    /** What letters are exactly: {@code letter} is {@code times} of {@code other}, or zero if that is below zero. */
    record Same(int letter, Rational times, int other) {}

    private final List<Same> same = new ArrayList<>();
    private final Set<Integer> behind = new TreeSet<>();

    /** Letters and ordinary unknowns that are known to be a number. */
    private final Map<Integer, Interval> known = new TreeMap<>();

    /** {@code known} are the numbers that ordinary unknowns are, as far as they are known. */
    Areas(Rules rules, Map<Integer, Interval> known) {
        this.rules = rules;
        this.known.putAll(known);
        slopes();
        for (Slope s : slopes) {
            functions.put(s, functions(s));
        }
    }

    /** Whether nothing was found that could be one, nor any number. */
    boolean isEmpty() {
        return slopes.isEmpty() && known.isEmpty();
    }

    static Interval interval(Rational low, Rational high) {
        return new Interval(Interval.of(low, BITS).low(), Interval.of(high, BITS).high(), BITS);
    }

    /** The letters that are so many areas and numbers added up or multiplied. {@code more} is zero too. */
    Map<Integer, Interval> numbers(List<Words> more) {
        List<Words> said = new ArrayList<>(rules.said());
        said.addAll(more);
        Map<Integer, Interval> out = new TreeMap<>();
        Map<Under, Map.Entry<Integer, Rational>> first = new HashMap<>();
        for (boolean changed = !slopes.isEmpty(); changed;) {
            changed = false;
            for (Words z : said) {
                for (int letter : z.letters()) {
                    Words.Term it = new Words.Term(Map.of(), List.of(letter));
                    Rational c = z.terms().get(it);
                    if (c == null || known.containsKey(letter)) {
                        continue;
                    }
                    Words rest = z.minus(new Words(Map.of(it, c)));
                    Interval is = rest.letters().contains(letter) || !hasArea(rest) ? null : value(rest);
                    if (is != null) {
                        is = is.times(Interval.of(Rational.of(-1).over(c), BITS));
                        known.put(letter, is);
                        out.put(letter, is);
                        behind.addAll(rest.letters());
                        changed = true;
                        Times exact = exact(rest.scale(Rational.of(-1).over(c)));
                        if (exact != null && exact.times().isZero()) {
                            same.add(new Same(letter, Rational.ZERO, -1));
                        } else if (exact != null) {
                            var other = first.putIfAbsent(exact.area(), Map.entry(letter, exact.times()));
                            if (other != null) {
                                same.add(new Same(letter, exact.times().over(other.getValue()), other.getKey()));
                            }
                        }
                    }
                }
            }
        }
        return out;
    }

    /** The letters that those of {@link #numbers} are made of, and those that make slopes and areas what they are. */
    Set<Integer> behind() {
        Set<Integer> out = new TreeSet<>(behind);
        slopes.stream().filter(s -> behind.contains(s.j())).forEach(s -> out.addAll(List.of(s.x(), s.d(), s.j(), s.v())));
        return out;
    }

    /** The letters of {@link #numbers} that are so many of another, as they are the area under the same function between the same ends, or between those on the other side of 0. */
    List<Same> same() {
        return same;
    }

    /** What this is if it is one area and a number of times, or {@code null}. */
    private Times exact(Words w) {
        if (w.terms().size() != 1) {
            return null;
        }
        var term = w.terms().entrySet().iterator().next();
        List<Integer> word = term.getKey().word();
        if (!term.getKey().ordinary().isEmpty() || word.size() < 3) {
            return null;
        }
        for (Slope s : slopes) {
            Rational at = times(reduce(word(word.getFirst(), s.x())), word.getFirst());
            Words one = reduce(word(word.getFirst(), s.v()));
            Over f = word.get(1) != s.j() || word.getLast() != s.v() ? null : product(s, word.subList(2, word.size() - 1));
            if (f == null || at == null || !one.isNumber() || one.isZero()) {
                continue;
            }
            Rational times = term.getValue().times(one.ordinary().number());
            if (at.equals(s.from()) || f.top().isEmpty()) {
                return new Times(Rational.ZERO, null);
            }
            Integer mirrored = s.from().isZero() && at.signum() < 0 ? mirrored(f) : null;
            // To the other side of 0 the strips are as wide, but go backwards.
            return mirrored == null ? new Times(times, new Under(f, s.from(), at))
                    : new Times(times.times(Rational.of(-mirrored)), new Under(f, s.from(), at.negate()));
        }
        return null;
    }

    /** 1 if it is the same on both sides of 0, -1 if it is the opposite, and otherwise {@code null}. */
    private static Integer mirrored(Over f) {
        Integer top = mirrored(f.top());
        Integer bottom = mirrored(f.bottom());
        return top == null || bottom == null ? null : Integer.valueOf(top * bottom);
    }

    private static Integer mirrored(List<Rational> powers) {
        boolean even = false;
        boolean odd = false;
        for (int k = 0; k < powers.size(); k++) {
            even |= k % 2 == 0 && !powers.get(k).isZero();
            odd |= k % 2 == 1 && !powers.get(k).isZero();
        }
        return even && odd ? null : odd ? Integer.valueOf(-1) : Integer.valueOf(1);
    }

    private boolean hasArea(Words w) {
        return w.letters().stream().anyMatch(l -> known.containsKey(l) || slopes.stream().anyMatch(s -> s.j() == l));
    }

    /** The number that it is, or {@code null} if that is not found. */
    Interval value(Words w) {
        Interval out = Interval.of(Rational.ZERO, BITS);
        for (var t : w.terms().entrySet()) {
            Interval product = Interval.of(t.getValue(), BITS);
            for (var o : t.getKey().ordinary().entrySet()) {
                Interval is = known.get(o.getKey());
                if (is == null) {
                    return null;
                }
                for (int n = 0; n < o.getValue(); n++) {
                    product = product.times(is);
                }
            }
            List<Integer> word = t.getKey().word();
            for (int at = 0; at < word.size();) {
                Interval is = known.get(word.get(at));
                int end = at + 1;
                if (is == null) {
                    while (end < word.size() && !isEnd(word.get(end))) {
                        end++;
                    }
                    is = end == word.size() ? null : area(word.subList(at, ++end));
                }
                if (is == null) {
                    return null;
                }
                product = product.times(is);
                at = end;
            }
            out = out.plus(product);
        }
        return out;
    }

    // ---- what the letters are ----

    private void slopes() {
        Set<Integer> letters = rules.letters();
        if (letters.size() > MAX_LETTERS) {
            return;
        }
        for (int d : letters) {
            for (int x : letters) {
                if (d == x || !same(Words.ONE, word(d, x).minus(word(x, d)))) {
                    continue;
                }
                for (int j : letters) {
                    Rational from = same(Words.ONE, word(d, j)) ? from(x, d, j) : null;
                    for (int v : from == null ? Set.<Integer>of() : letters) {
                        if (same(Words.ZERO, word(d, v))) {
                            slopes.add(new Slope(x, d, j, v, from));
                        }
                    }
                }
            }
        }
    }

    /** If {@code J D (x - a) = x - a}, that is {@code a}. */
    private Rational from(int x, int d, int j) {
        Words over = reduce(word(j, d, x).minus(word(x)));
        Rational a = over.terms().getOrDefault(Words.Term.ONE, Rational.ZERO).negate();
        return over.equals(reduce(word(j, d).scale(a).minus(Words.ONE.scale(a)))) ? a : null;
    }

    private Map<Integer, Over> functions(Slope s) {
        Map<Integer, Over> out = new HashMap<>();
        out.put(s.x(), new Over(List.of(Rational.ZERO, Rational.ONE), ONE));
        for (boolean changed = true; changed;) {
            changed = false;
            for (Words z : rules.said()) {
                List<Integer> open = z.letters().stream().filter(l -> !out.containsKey(l)).toList();
                if (open.size() != 1 || !z.unknowns().isEmpty()) {
                    continue;
                }
                int g = open.getFirst();
                Over is = same(word(g, s.x()), word(s.x(), g)) ? solved(z, g, out) : null;
                if (is != null) {
                    out.put(g, is);
                    changed = true;
                }
            }
        }
        return out;
    }

    /** What {@code g} is where {@code z} is zero, if it is in no product of {@code z} more than once. */
    private static Over solved(Words z, int g, Map<Integer, Over> known) {
        Over by = new Over(List.of(), ONE);
        Over rest = by;
        for (var t : z.terms().entrySet()) {
            Over product = new Over(List.of(t.getValue()), ONE);
            int times = 0;
            for (int letter : t.getKey().word()) {
                times += letter == g ? 1 : 0;
                product = letter == g ? product : times(product, known.get(letter));
                if (product == null) {
                    return null;
                }
            }
            if (times > 1) {
                return null;
            }
            by = times == 1 ? plus(by, product) : by;
            rest = times == 0 ? plus(rest, product) : rest;
            if (by == null || rest == null) {
                return null;
            }
        }
        List<Rational> less = rest.top().stream().map(Rational::negate).toList();
        return by.top().isEmpty() ? null : over(times(less, by.bottom()), times(rest.bottom(), by.top()));
    }

    private boolean isEnd(int letter) {
        return slopes.stream().anyMatch(s -> s.v() == letter);
    }

    /** {@code u}, then functions, then perhaps {@code J} and more functions, and {@code v}. */
    private Interval area(List<Integer> word) {
        int u = word.getFirst();
        for (Slope s : slopes) {
            if (s.v() != word.getLast() || word.size() < 2) {
                continue;
            }
            Rational at = times(reduce(word(u, s.x())), u);
            Words one = reduce(word(u, s.v()));
            if (at == null || !one.isNumber()) {
                continue;
            }
            List<Integer> inside = word.subList(1, word.size() - 1);
            int j = inside.indexOf(s.j());
            Over before = product(s, inside.subList(0, Math.max(j, 0)));
            Over after = product(s, inside.subList(j + 1, inside.size()));
            if (before == null || after == null) {
                continue;
            }
            Interval out = j < 0 ? at(after, at) : integral(after, s.from(), at);
            Interval off = at(before, at);
            if (out != null && off != null) {
                return out.times(off).times(Interval.of(one.isZero() ? Rational.ZERO : one.ordinary().number(), BITS));
            }
        }
        return null;
    }

    /** The {@code a} for which this is {@code a u}, or {@code null}. */
    private static Rational times(Words w, int u) {
        Words.Term it = new Words.Term(Map.of(), List.of(u));
        return w.isZero() ? Rational.ZERO : w.terms().size() == 1 ? w.terms().get(it) : null;
    }

    private Over product(Slope s, List<Integer> letters) {
        Over out = new Over(ONE, ONE);
        for (int letter : letters) {
            Over is = functions.get(s).get(letter);
            out = is == null || out == null ? null : times(out, is);
        }
        return out;
    }

    private static Words word(Integer... letters) {
        return new Words(Map.of(new Words.Term(Map.of(), List.of(letters)), Rational.ONE));
    }

    private Words reduce(Words w) {
        return rules.reduce(w);
    }

    private boolean same(Words a, Words b) {
        return reduce(a.minus(b)).isZero();
    }

    // ---- polynomials by their powers ----

    private static List<Rational> times(List<Rational> a, List<Rational> b) {
        List<Rational> out = new ArrayList<>();
        for (int k = 0; k < a.size() + b.size() - 1 && !a.isEmpty() && !b.isEmpty(); k++) {
            Rational sum = Rational.ZERO;
            for (int i = Math.max(0, k - b.size() + 1); i <= k && i < a.size(); i++) {
                sum = sum.plus(a.get(i).times(b.get(k - i)));
            }
            out.add(sum);
        }
        return out;
    }

    private static Over times(Over a, Over b) {
        return over(times(a.top(), b.top()), times(a.bottom(), b.bottom()));
    }

    private static Over plus(Over a, Over b) {
        List<Rational> x = times(a.top(), b.bottom());
        List<Rational> y = times(b.top(), a.bottom());
        List<Rational> sum = new ArrayList<>();
        for (int k = 0; k < Math.max(x.size(), y.size()); k++) {
            sum.add((k < x.size() ? x.get(k) : Rational.ZERO).plus(k < y.size() ? y.get(k) : Rational.ZERO));
        }
        return over(sum, times(a.bottom(), b.bottom()));
    }

    /** With nothing in both, so that it is not taken to be without bounds where it is not. {@code null} if it is too long. */
    private static Over over(List<Rational> top, List<Rational> bottom) {
        if (top.size() > MAX_DEGREE || bottom.size() > MAX_DEGREE) {
            return null;
        }
        Poly a = poly(top);
        Poly b = poly(bottom);
        if (a.isZero()) {
            return new Over(List.of(), ONE);
        }
        Poly shared = Basis.gcd(a, b);
        return new Over(powers(Basis.divide(a, shared)), powers(Basis.divide(b, shared)));
    }

    private static Poly poly(List<Rational> powers) {
        Poly out = Poly.ZERO;
        for (int k = 0; k < powers.size(); k++) {
            out = out.plus(Poly.of(powers.get(k)).times(Poly.variable(0).power(k)));
        }
        return out;
    }

    private static List<Rational> powers(Poly p) {
        List<Rational> out = new ArrayList<>();
        for (int k = 0; k <= p.degree(0); k++) {
            Poly part = p.part(0, k);
            out.add(part.isZero() ? Rational.ZERO : part.number());
        }
        return out;
    }

    private static Interval at(Over f, Rational x) {
        Rational bottom = shifted(f.bottom(), x, Rational.ONE).getFirst();
        return bottom.isZero() ? null : Interval.of(f.top().isEmpty() ? Rational.ZERO : shifted(f.top(), x, Rational.ONE).getFirst().over(bottom), BITS);
    }

    /** The same by the powers of {@code t}, where {@code x} is {@code m + h t}. */
    private static List<Rational> shifted(List<Rational> p, Rational m, Rational h) {
        List<Rational> out = List.of();
        List<Rational> x = List.of(m, h);
        for (int k = p.size() - 1; k >= 0; k--) {
            List<Rational> next = new ArrayList<>(out.isEmpty() ? List.of(Rational.ZERO) : times(out, x));
            next.set(0, next.getFirst().plus(p.get(k)));
            out = next;
        }
        return out;
    }

    // ---- areas ----

    /** {@code null} if it has no bounds between them, or that is not ruled out. */
    private static Interval integral(Over f, Rational from, Rational to) {
        Interval out = Interval.of(Rational.ZERO, BITS);
        if (from.equals(to) || f.top().isEmpty()) {
            return at(f, from) == null ? null : out;
        }
        Rational half = Rational.of(1, 2);
        Deque<Rational[]> todo = new ArrayDeque<>(List.<Rational[]>of(new Rational[] {from, to}));
        for (int n = 0; !todo.isEmpty(); n++) {
            if (n > MAX_STRIPS) {
                return null;
            }
            Rational[] strip = todo.pop();
            Rational m = strip[0].plus(strip[1]).times(half);
            Rational h = strip[1].minus(strip[0]).times(half);
            List<Rational> bottom = shifted(f.bottom(), m, h);
            Rational rest = bottom.stream().skip(1).map(Rational::abs).reduce(Rational.ZERO, Rational::plus);
            Rational first = bottom.getFirst().abs();
            Interval area = first.compareTo(rest.times(Rational.of(4))) < 0 || first.isZero() ? null
                    : strip(shifted(f.top(), m, h), bottom, first.minus(rest));
            if (area == null) {
                todo.push(new Rational[] {m, strip[1]});
                todo.push(new Rational[] {strip[0], m});
            } else {
                out = out.plus(area.times(Interval.of(h, BITS)));
            }
        }
        return out;
    }

    /**
     * The area for {@code t} from -1 to 1. Dividing goes on for ever, and after {@code n} steps what is left is {@code t^n} times some polynomial over
     * the bottom, which is nowhere less than {@code least} from zero.
     */
    private static Interval strip(List<Rational> top, List<Rational> bottom, Rational least) {
        Interval by = Interval.of(Rational.ONE.over(bottom.getFirst()), BITS);
        List<Interval> less = bottom.stream().map(r -> Interval.of(r.negate(), BITS)).toList();
        // How much of each power is left to divide, from this one on.
        List<Interval> left = new ArrayList<>(top.stream().map(r -> Interval.of(r, BITS)).toList());
        Interval none = Interval.of(Rational.ZERO, BITS);
        Interval most = Interval.of(Rational.of(2).over(least), BITS);
        Interval out = none;
        for (int n = 0; n < MAX_TERMS; n++) {
            while (left.size() < bottom.size()) {
                left.add(none);
            }
            Interval q = left.removeFirst().times(by);
            for (int i = 1; i < bottom.size(); i++) {
                left.set(i - 1, left.get(i - 1).plus(q.times(less.get(i))));
            }
            if (n % 2 == 0) {
                out = out.plus(q.times(Interval.of(Rational.of(2, n + 1), BITS)));
            }
            BigInteger size = left.stream().map(i -> i.low().abs().max(i.high().abs())).reduce(BigInteger.ZERO, BigInteger::add);
            BigInteger over = new Interval(size, size, BITS).times(most).high();
            if (over.compareTo(SMALL) < 0) {
                return out.plus(new Interval(over.negate(), over, BITS));
            }
        }
        return null;
    }
}

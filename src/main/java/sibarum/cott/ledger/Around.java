package sibarum.cott.ledger;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Counts where an entry is zero, and where it divides by zero, inside a loop, by going round the loop and seeing how often the
 * entry turns. No zero is ever worked out.
 *
 * <p>{@code y} has to be a fraction in {@code x}. On a straight side of the loop its top and its bottom are each held by a few
 * points: the curve stays within what the points span. If they all lie to one side of zero, the curve turns by less than half
 * a turn there and only its ends matter. If they do not, the side is cut in two. If that goes on, whether a zero lies on the
 * loop is decided exactly, so the cutting always ends and the count is never a guess.
 *
 * <p>Zeros are then found by cutting a box into smaller ones and counting in each.
 */
public final class Around {

    /**
     * How many there are, each as often as it is repeated, and as often as the loop goes round it. A loop that goes round the
     * other way counts below zero.
     */
    public record Count(int zeros, int poles) {}

    /**
     * One zero, repeated so many {@code times}, and where it is: {@code q + p * unit} with {@code q} from {@code left} to
     * {@code right} and {@code p} from {@code low} to {@code high}. It is inside, and never on the edge.
     */
    public record Zero(Rational left, Rational low, Rational right, Rational high, int times) {}

    /** Pieces cut more often than this are looked at for a zero on the loop, which costs more than cutting. */
    private static final int QUICK_CUTS = 10;

    private final Ledger ledger;
    private final Algebra algebra;
    private final OnePair pair;

    /** {@code unit} is a side of a pair that comes round, as in {@link Loops}. The other side gives the opposite counts. */
    public Around(Ledger ledger, int unit) {
        this.ledger = ledger;
        this.algebra = new Algebra(ledger);
        this.pair = new OnePair(algebra, unit);
    }

    /**
     * What {@code y} has inside the loop that {@code x} makes, straight from each corner to the next and back to the first.
     * Nothing fits if a zero or a pole is on the loop itself.
     */
    public Answer<Count> count(int y, int x, List<Integer> corners) {
        if (corners.isEmpty()) {
            throw new IllegalArgumentException("no corners");
        }
        corners.forEach(ledger::entry);
        return ask(y, x, f -> {
            List<OnePair.Direction> at = new ArrayList<>();
            for (int corner : corners) {
                at.add(pair.read(corner));
            }
            return new Count(turns(f.top(), at), turns(f.bottom(), at));
        });
    }

    /**
     * Every zero of {@code y}, each in a box of its own no more than {@code within} across. None is missing: the boxes hold as
     * many as there are. For the poles, ask about {@code 1 / y}.
     */
    public Answer<List<Zero>> zeros(int y, int x, Rational within) {
        check(within);
        return ask(y, x, f -> {
            List<OnePair.Direction> once = once(f.top());
            for (Rational half = Rational.ONE;; half = half.plus(half)) {
                Box box = new Box(half.negate(), half.negate(), half, half);
                Integer inside = inside(once, box);
                if (inside != null && inside == once.size() - 1) {
                    return zeros(f.top(), once, box, inside, within);
                }
            }
        });
    }

    /**
     * The same for the zeros in one box, from its corner {@code from} to the opposite corner {@code to}. Nothing fits if one is on
     * the edge.
     */
    public Answer<List<Zero>> zeros(int y, int x, int from, int to, Rational within) {
        check(within);
        ledger.entry(from);
        ledger.entry(to);
        return ask(y, x, f -> {
            OnePair.Direction a = pair.read(from);
            OnePair.Direction b = pair.read(to);
            Box box = new Box(least(a.q(), b.q()), least(a.p(), b.p()), most(a.q(), b.q()), most(a.p(), b.p()));
            List<OnePair.Direction> once = once(f.top());
            Integer inside = inside(once, box);
            if (inside == null) {
                throw new LinkReading.Impossible();
            }
            return zeros(f.top(), once, box, inside, within);
        });
    }

    private static void check(Rational within) {
        if (within.signum() <= 0) {
            throw new IllegalArgumentException("a box has to be some way across");
        }
    }

    /** What is above and below, with nothing shared. What they share is neither a zero nor a pole. */
    private record Parts(List<OnePair.Direction> top, List<OnePair.Direction> bottom) {}

    private interface Question<T> {
        T answer(Parts parts) throws LinkReading.NotSettled, LinkReading.Impossible;
    }

    private <T> Answer<T> ask(int y, int x, Question<T> question) {
        try {
            if (!pair.comesRound()) {
                throw new LinkReading.NotSettled("this pair never comes round");
            }
            Algebra.Fraction f = algebra.fraction(y, x);
            List<OnePair.Direction> top = read(f.top());
            List<OnePair.Direction> bottom = read(f.bottom());
            List<OnePair.Direction> shared = shared(top, bottom);
            return Answer.of(Set.of(question.answer(new Parts(divide(top, shared).whole(), divide(bottom, shared).whole()))));
        } catch (LinkReading.Impossible e) {
            return Answer.of(Set.of());
        } catch (Algebra.CannotSolve e) {
            return switch (e.meaning) {
                case Meaning.Nothing _ -> Answer.of(Set.of());
                case Meaning.Unsettled u -> Answer.unsettled(Set.of(), u.why());
                default -> Answer.unsettled(Set.of(), "it uses an entry that could be anything");
            };
        } catch (LinkReading.NotSettled | Algebra.TooLarge e) {
            return Answer.unsettled(Set.of(), e.getMessage());
        }
    }

    private List<OnePair.Direction> read(List<Form> poly) throws LinkReading.NotSettled {
        List<OnePair.Direction> out = new ArrayList<>();
        for (Form f : poly) {
            out.add(pair.read(f));
        }
        return out;
    }

    // ---- finding ----

    private record Box(Rational left, Rational low, Rational right, Rational high) {

        Rational across() {
            return right.minus(left);
        }

        Rational up() {
            return high.minus(low);
        }

        List<OnePair.Direction> corners() {
            return List.of(new OnePair.Direction(left, low), new OnePair.Direction(right, low),
                    new OnePair.Direction(right, high), new OnePair.Direction(left, high));
        }

        /** The two parts, cut across the longer way with this share in the first. */
        List<Box> cut(Rational share) {
            if (across().compareTo(up()) >= 0) {
                Rational at = left.plus(across().times(share));
                return List.of(new Box(left, low, at, high), new Box(at, low, right, high));
            }
            Rational at = low.plus(up().times(share));
            return List.of(new Box(left, low, right, at), new Box(left, at, right, high));
        }
    }

    private static Rational least(Rational a, Rational b) {
        return a.compareTo(b) <= 0 ? a : b;
    }

    private static Rational most(Rational a, Rational b) {
        return a.compareTo(b) >= 0 ? a : b;
    }

    /** The same zeros, none of them repeated. A repeated zero is one that the slope has too. */
    private List<OnePair.Direction> once(List<OnePair.Direction> poly) throws LinkReading.NotSettled {
        if (poly.isEmpty()) {
            throw new LinkReading.NotSettled("it is zero everywhere");
        }
        return divide(poly, shared(poly, slope(poly))).whole();
    }

    /** How many are in the box, or null if one is on its edge. */
    private Integer inside(List<OnePair.Direction> poly, Box box) throws LinkReading.NotSettled {
        try {
            return turns(poly, box.corners());
        } catch (LinkReading.Impossible e) {
            return null;
        }
    }

    private List<Zero> zeros(List<OnePair.Direction> poly, List<OnePair.Direction> once, Box all, int count, Rational within)
            throws LinkReading.NotSettled {
        record Part(Box box, int count) {}
        List<Zero> out = new ArrayList<>();
        List<Part> todo = new ArrayList<>(List.of(new Part(all, count)));
        while (!todo.isEmpty()) {
            Part part = todo.removeLast();
            Box box = part.box();
            if (part.count() == 0) {
                continue;
            }
            if (part.count() == 1 && most(box.across(), box.up()).compareTo(within) <= 0) {
                int times = poly.size() == once.size() ? 1 : inside(poly, box);
                out.add(new Zero(box.left(), box.low(), box.right(), box.high(), times));
                continue;
            }
            // In the middle, or beside it if a zero is on the cut. There are only so many zeros to be in the way.
            Rational half = Rational.of(1, 2);
            Rational aside = Rational.ZERO;
            List<Box> parts = box.cut(half);
            Integer first = inside(once, parts.getFirst());
            for (int i = 0; first == null; i++) {
                aside = i % 2 == 0 ? new Rational(BigInteger.ONE, BigInteger.ONE.shiftLeft(4 + i / 2)) : aside.negate();
                parts = box.cut(half.plus(aside));
                first = inside(once, parts.getFirst());
            }
            todo.add(new Part(parts.get(1), part.count() - first));
            todo.add(new Part(parts.get(0), first));
        }
        out.sort(Comparator.comparing(Zero::left).thenComparing(Zero::low));
        return out;
    }

    // ---- turning ----

    /** How often a polynomial turns as {@code x} goes round. */
    private int turns(List<OnePair.Direction> poly, List<OnePair.Direction> corners)
            throws LinkReading.NotSettled, LinkReading.Impossible {
        int turns = 0;
        for (int i = 0; i < corners.size(); i++) {
            List<OnePair.Direction> along = along(poly, corners.get(i), corners.get((i + 1) % corners.size()));
            List<OnePair.Direction> held = held(along);
            Integer passes = held.isEmpty() ? null : passes(held, QUICK_CUTS);
            if (passes == null) {
                if (touches(along)) {
                    throw new LinkReading.Impossible();
                }
                passes = passes(held, Integer.MAX_VALUE);
            }
            turns += passes;
        }
        return turns;
    }

    /** The polynomial in {@code t} for {@code x = from + t * (to - from)}. */
    private List<OnePair.Direction> along(List<OnePair.Direction> poly, OnePair.Direction from, OnePair.Direction to)
            throws LinkReading.NotSettled {
        List<OnePair.Direction> line = List.of(from, to.plus(from.scale(Rational.of(-1))));
        List<OnePair.Direction> out = List.of();
        for (OnePair.Direction c : poly.reversed()) {
            out = plus(times(out, line), List.of(c));
        }
        return out;
    }

    /** The points that hold the curve for {@code t} from 0 to 1. The first and the last are its ends. */
    private static List<OnePair.Direction> held(List<OnePair.Direction> along) {
        int n = along.size() - 1;
        List<OnePair.Direction> out = new ArrayList<>();
        for (int i = 0; i <= n; i++) {
            OnePair.Direction sum = OnePair.Direction.ZERO;
            Rational share = Rational.ONE;
            for (int k = 0; k <= i; k++) {
                sum = sum.plus(along.get(k).scale(share));
                if (k < n) {
                    share = share.times(Rational.of(i - k, n - k));
                }
            }
            out.add(sum);
        }
        return out;
    }

    /** Null if so many cuts do not tell. A piece that lies to one side of zero has no zero on it. */
    private static Integer passes(List<OnePair.Direction> points, int cuts) {
        if (oneSide(points)) {
            return points.getFirst().passes(points.getLast());
        }
        if (cuts == 0) {
            return null;
        }
        // Halfway between neighbours, again and again, gives the points that hold each half.
        Rational half = Rational.of(1, 2);
        List<OnePair.Direction> first = new ArrayList<>();
        List<OnePair.Direction> second = new ArrayList<>();
        for (List<OnePair.Direction> row = points; !row.isEmpty();) {
            first.add(row.getFirst());
            second.add(row.getLast());
            List<OnePair.Direction> next = new ArrayList<>();
            for (int i = 1; i < row.size(); i++) {
                next.add(row.get(i - 1).plus(row.get(i)).scale(half));
            }
            row = next;
        }
        Integer before = passes(first, cuts - 1);
        Integer after = before == null ? null : passes(second.reversed(), cuts - 1);
        return after == null ? null : Integer.valueOf(before + after);
    }

    /** Whether some line through zero has all the points strictly to one side. */
    private static boolean oneSide(List<OnePair.Direction> points) {
        return points.stream().noneMatch(OnePair.Direction::isZero) && points.stream()
                .anyMatch(first -> points.stream().allMatch(p -> first.ahead(p) > 0 || first.faces(p)));
    }

    // ---- whether the loop goes through a zero ----

    /** Whether the polynomial is zero for some {@code t} from 0 to 1. */
    private boolean touches(List<OnePair.Direction> along) throws LinkReading.NotSettled {
        // Both parts have to be zero at once, so it is where what they share is zero.
        List<OnePair.Direction> q = trim(along.stream().map(d -> new OnePair.Direction(d.q(), Rational.ZERO)).toList());
        List<OnePair.Direction> p = trim(along.stream().map(d -> new OnePair.Direction(d.p(), Rational.ZERO)).toList());
        List<OnePair.Direction> both = shared(q, p);
        if (both.size() < 2) {
            return both.isEmpty();
        }
        // Sturm: the changes of sign along this list drop by one at each zero.
        List<List<OnePair.Direction>> list = new ArrayList<>(List.of(both, slope(both)));
        while (!list.getLast().isEmpty()) {
            list.add(negate(divide(list.get(list.size() - 2), list.getLast()).rest()));
        }
        int before = 0;
        int after = 0;
        int signBefore = 0;
        int signAfter = 0;
        for (List<OnePair.Direction> poly : list) {
            if (poly.isEmpty()) {
                break;
            }
            int atZero = poly.getFirst().q().signum();
            int atOne = poly.stream().map(OnePair.Direction::q).reduce(Rational.ZERO, Rational::plus).signum();
            if (poly == both && (atZero == 0 || atOne == 0)) {
                return true;
            }
            before += atZero * signBefore < 0 ? 1 : 0;
            after += atOne * signAfter < 0 ? 1 : 0;
            signBefore = atZero == 0 ? signBefore : atZero;
            signAfter = atOne == 0 ? signAfter : atOne;
        }
        return before != after;
    }

    private static List<OnePair.Direction> slope(List<OnePair.Direction> poly) {
        List<OnePair.Direction> out = new ArrayList<>();
        for (int k = 1; k < poly.size(); k++) {
            out.add(poly.get(k).scale(Rational.of(k)));
        }
        return out;
    }

    // ---- polynomials, lowest power first and never ending in zero ----

    private record Division(List<OnePair.Direction> whole, List<OnePair.Direction> rest) {}

    /** The greatest polynomial that divides both, with 1 before its highest power. Empty if both are zero. */
    private List<OnePair.Direction> shared(List<OnePair.Direction> a, List<OnePair.Direction> b) throws LinkReading.NotSettled {
        while (!b.isEmpty()) {
            List<OnePair.Direction> rest = divide(a, b).rest();
            a = b;
            b = rest.isEmpty() ? rest : divide(rest, List.of(rest.getLast())).whole();
        }
        return a.isEmpty() ? a : divide(a, List.of(a.getLast())).whole();
    }

    private Division divide(List<OnePair.Direction> a, List<OnePair.Direction> b) throws LinkReading.NotSettled {
        OnePair.Direction last = b.getLast();
        OnePair.Direction mirror = pair.mirror(last);
        OnePair.Direction by = mirror.scale(Rational.ONE.over(pair.times(last, mirror).q()));
        List<OnePair.Direction> rest = new ArrayList<>(a);
        List<OnePair.Direction> whole = new ArrayList<>();
        for (int shift = a.size() - b.size(); shift >= 0; shift--) {
            OnePair.Direction c = pair.times(rest.get(shift + b.size() - 1), by);
            whole.addFirst(c);
            OnePair.Direction less = c.scale(Rational.of(-1));
            for (int i = 0; i < b.size(); i++) {
                rest.set(shift + i, rest.get(shift + i).plus(pair.times(less, b.get(i))));
            }
        }
        return new Division(whole, trim(rest));
    }

    private static List<OnePair.Direction> negate(List<OnePair.Direction> poly) {
        return poly.stream().map(d -> d.scale(Rational.of(-1))).toList();
    }

    private static List<OnePair.Direction> plus(List<OnePair.Direction> a, List<OnePair.Direction> b) {
        List<OnePair.Direction> out = new ArrayList<>();
        for (int i = 0; i < Math.max(a.size(), b.size()); i++) {
            out.add((i < a.size() ? a.get(i) : OnePair.Direction.ZERO).plus(i < b.size() ? b.get(i) : OnePair.Direction.ZERO));
        }
        return trim(out);
    }

    private List<OnePair.Direction> times(List<OnePair.Direction> a, List<OnePair.Direction> b) throws LinkReading.NotSettled {
        List<OnePair.Direction> out = List.of();
        for (int i = 0; i < b.size(); i++) {
            List<OnePair.Direction> row = new ArrayList<>(Collections.nCopies(i, OnePair.Direction.ZERO));
            for (OnePair.Direction c : a) {
                row.add(pair.times(c, b.get(i)));
            }
            out = plus(out, row);
        }
        return out;
    }

    private static List<OnePair.Direction> trim(List<OnePair.Direction> poly) {
        int n = poly.size();
        while (n > 0 && poly.get(n - 1).isZero()) {
            n--;
        }
        return List.copyOf(poly.subList(0, n));
    }
}

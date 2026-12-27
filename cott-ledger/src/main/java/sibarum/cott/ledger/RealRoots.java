package sibarum.cott.ledger;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * The real zeros of a polynomial, each once and in order, by the signs of its parts alone. Sturm: along a list made from the
 * polynomial and its slope, the changes of sign drop by one at each zero. So zeros are counted between any two places, and
 * found by halving.
 */
final class RealRoots {

    /** A zero is between these, and no other is. Neither end is a zero. */
    private record Between(Rational low, Rational high) {}

    private final Algebra algebra;
    private final ToIntFunction<Form> sign;
    private final List<List<Form>> list = new ArrayList<>();
    private final List<Between> found = new ArrayList<>();

    /** {@code sign} has to be exact, for the values the parts have here. */
    RealRoots(Algebra algebra, List<Form> polynomial, ToIntFunction<Form> sign) {
        this.algebra = algebra;
        this.sign = sign;
        List<Form> slope = new ArrayList<>();
        for (int k = 1; k < polynomial.size(); k++) {
            slope.add(polynomial.get(k).scale(Rational.of(k)));
        }
        list.add(trim(polynomial));
        for (List<Form> next = trim(slope); !next.isEmpty(); next = trim(rest(list.get(list.size() - 2), next))) {
            list.add(next);
        }
        find();
    }

    int count() {
        return found.size();
    }

    /** Bounds on one of them, by its place in the order. They are kept, so asking for more goes on from there. */
    Interval bounds(int which, int bits) {
        Between b = found.get(which);
        Rational within = new Rational(BigInteger.ONE, BigInteger.ONE.shiftLeft(bits));
        int low = at(b.low());
        // At a zero that is repeated an even number of times the sign does not change, and only counting tells.
        boolean changes = low != at(b.high());
        while (b.high().minus(b.low()).compareTo(within) > 0) {
            Rational cut = cut(b);
            boolean above = changes ? at(cut) == low : changes(b.low()) == changes(cut);
            b = above ? new Between(cut, b.high()) : new Between(b.low(), cut);
        }
        found.set(which, b);
        return new Interval(Interval.of(b.low(), bits).low(), Interval.of(b.high(), bits).high(), bits);
    }

    private void find() {
        int all = farChanges(-1) - farChanges(1);
        Rational far = Rational.ONE;
        while (at(far) == 0 || at(far.negate()) == 0 || changes(far.negate()) - changes(far) < all) {
            far = far.plus(far);
        }
        List<Between> todo = new ArrayList<>(List.of(new Between(far.negate(), far)));
        while (!todo.isEmpty()) {
            Between b = todo.removeLast();
            int inside = changes(b.low()) - changes(b.high());
            if (inside == 1) {
                found.add(b);
            } else if (inside > 1) {
                Rational cut = cut(b);
                todo.add(new Between(cut, b.high()));
                todo.add(new Between(b.low(), cut));
            }
        }
    }

    /** The middle, or beside it if that is a zero. */
    private Rational cut(Between b) {
        Rational width = b.high().minus(b.low());
        Rational half = b.low().plus(width.times(Rational.of(1, 2)));
        Rational cut = half;
        for (int k = 4; at(cut) == 0; k++) {
            cut = half.plus(width.over(new Rational(BigInteger.ONE.shiftLeft(k), BigInteger.ONE)));
        }
        return cut;
    }

    private int at(Rational x) {
        return at(list.getFirst(), x);
    }

    private int at(List<Form> poly, Rational x) {
        Form out = Form.ZERO;
        for (Form c : poly.reversed()) {
            out = out.scale(x).plus(c);
        }
        return sign.applyAsInt(out);
    }

    private int changes(Rational x) {
        return changes(list.stream().map(poly -> at(poly, x)).toList());
    }

    /** The changes of sign further out than any zero, on the side of {@code way}. */
    private int farChanges(int way) {
        return changes(list.stream().map(poly -> sign.applyAsInt(poly.getLast()) * (poly.size() % 2 == 0 ? way : 1)).toList());
    }

    private static int changes(List<Integer> signs) {
        int out = 0;
        int before = 0;
        for (int s : signs) {
            out += s * before < 0 ? 1 : 0;
            before = s == 0 ? before : s;
        }
        return out;
    }

    /** What is left of {@code a} after taking out {@code b}, with the opposite sign and at some size. */
    private List<Form> rest(List<Form> a, List<Form> b) {
        Form lead = b.getLast();
        List<Form> out = new ArrayList<>(a);
        while (out.size() >= b.size()) {
            Form high = out.removeLast();
            int shift = out.size() + 1 - b.size();
            // The part in front may have no reciprocal under every choice, so all is multiplied by its square instead.
            Form times = lead.isRational() ? high.scale(Rational.ONE.over(lead.constant())) : algebra.times(high, lead);
            if (!lead.isRational()) {
                Form square = algebra.times(lead, lead);
                out.replaceAll(c -> algebra.times(c, square));
            }
            for (int i = 0; i < b.size() - 1; i++) {
                out.set(shift + i, out.get(shift + i).minus(algebra.times(times, b.get(i))));
            }
        }
        return out.stream().map(Form::negate).toList();
    }

    /** Without the highest parts that are zero here, and at a size that keeps fractions short. */
    private List<Form> trim(List<Form> poly) {
        int n = poly.size();
        while (n > 0 && sign.applyAsInt(poly.get(n - 1)) == 0) {
            n--;
        }
        List<Form> out = poly.subList(0, n);
        if (n > 0 && out.getLast().isRational()) {
            Rational by = Rational.ONE.over(out.getLast().constant().abs());
            return out.stream().map(c -> c.scale(by)).toList();
        }
        return List.copyOf(out);
    }
}

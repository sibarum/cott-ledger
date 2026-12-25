package sibarum.cott.ledger;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * A value and what it went through: how many ones were multiplied into it, and what cancelled on the way.
 *
 * <p>{@code ones} holds the value, by how many ones are in it: {@code 1 * 1} is 1 with two ones, {@code 1^2}. Every number as typed has one.
 * Amounts with different counts stay apart, and the value is their sum. {@code zeros} holds the rest, by how many zeros are multiplied into
 * each amount, which may be a fraction. Below 0 the zeros are under it, as in {@code 5/0}. On zeros, ones are not counted, since
 * {@code 1 * 0} is {@code 1 - 1}, which is 0.
 *
 * <p>The rules are those of {@code Memory.lean} and {@code Ones.lean} in {@code cott-lean}: values that cancel leave what cancelled on a zero
 * ({@link #close}), zeros that cancel stay where they are, and dividing takes ones out, but never the last ({@link #over}).
 *
 * <p>What a division asked for and did not find is owed: {@code 1/1^2} is 1 and owes a one, kept as a count of -1. A count of 0 is one 1, since
 * {@code 1/1} is 1 and owes nothing. A value that owes stands as one 1 where it cancels, so {@code 1/1^2 - 1} is 0, and multiplying pays.
 */
public record Memory(SortedMap<Integer, Rational> ones, SortedMap<Rational, Rational> zeros) {

    static final Memory NOTHING = new Memory(new TreeMap<>(), new TreeMap<>());
    static final Memory ONE = of(Rational.ONE);
    /** One zero: what 1 - 1 comes to. */
    static final Memory ZERO = on(1, Rational.ONE);

    public Memory {
        TreeMap<Integer, Rational> kept = new TreeMap<>(ones);
        kept.values().removeIf(Rational::isZero);
        TreeMap<Rational, Rational> rest = new TreeMap<>(zeros);
        rest.values().removeIf(Rational::isZero);
        if (!kept.isEmpty() && (kept.containsKey(0) || sum(kept).isZero()) || rest.containsKey(Rational.ZERO)) {
            throw new IllegalArgumentException("a value has ones in it or owes some, and is not 0");
        }
        ones = Collections.unmodifiableSortedMap(kept);
        zeros = Collections.unmodifiableSortedMap(rest);
    }

    /** A number, with one 1 in it and nothing else to remember. */
    static Memory of(Rational value) {
        return with(1, value);
    }

    /** A number with so many ones in it. */
    static Memory with(int ones, Rational value) {
        return new Memory(new TreeMap<>(Map.of(ones, value)), new TreeMap<>());
    }

    /** An amount with so many zeros multiplied in, or under it if below zero. */
    static Memory on(int zeros, Rational amount) {
        return on(Rational.of(zeros), amount);
    }

    static Memory on(Rational zeros, Rational amount) {
        return zeros.isZero() ? of(amount) : new Memory(new TreeMap<>(), new TreeMap<>(Map.of(zeros, amount)));
    }

    /** What multiplying brought together. A value that comes to 0 there came from under a zero, and is gone. */
    private static Memory tidy(TreeMap<Integer, Rational> ones, TreeMap<Rational, Rational> zeros) {
        return new Memory(sum(ones).isZero() ? new TreeMap<>() : ones, zeros);
    }

    private static Rational sum(Map<?, Rational> amounts) {
        return amounts.values().stream().reduce(Rational.ZERO, Rational::plus);
    }

    /** The amount at no zeros, however many ones are in it. It is the value, unless something has zeros under it. */
    private Rational number() {
        return sum(ones);
    }

    private Rational at(Rational level) {
        return zeros.getOrDefault(level, Rational.ZERO);
    }

    /** The value, unless something has zeros under it. */
    public Optional<Rational> value() {
        return hasBelow() ? Optional.empty() : Optional.of(number());
    }

    /** What cancelled: everything on zeros or over them. */
    public Memory residue() {
        return new Memory(new TreeMap<>(), zeros);
    }

    public boolean hasBelow() {
        return !zeros.isEmpty() && zeros.firstKey().signum() < 0;
    }

    /** A bare 0, which remembers nothing. */
    public boolean isNothing() {
        return ones.isEmpty() && zeros.isEmpty();
    }

    /** The count a number is kept under. None is one, as {@code 1/1} is 1. */
    private static int counted(int ones) {
        return ones == 0 ? 1 : ones;
    }

    /** How many ones the number has, below zero if it owes them. A sum of different counts has one where it has to be one number. */
    private int count() {
        return ones.size() == 1 ? ones.firstKey() : 1;
    }

    /** How many ones the number stands for where it cancels. Never less than one. */
    private int stands() {
        return Math.max(count(), 1);
    }

    /** The same with its number standing as one number that owes nothing. */
    Memory standing() {
        return ones.isEmpty() || ones.size() == 1 && ones.firstKey() > 0 ? this : new Memory(of(number()).ones, zeros);
    }

    Memory negate() {
        TreeMap<Integer, Rational> value = new TreeMap<>(ones);
        value.replaceAll((_, r) -> r.negate());
        TreeMap<Rational, Rational> rest = new TreeMap<>(zeros);
        rest.replaceAll((_, r) -> r.negate());
        return new Memory(value, rest);
    }

    /** What is left of two amounts that cancel: the left one, or the right if there is none. */
    private static Rational keep(Rational left, Rational right) {
        return left.isZero() ? right : left;
    }

    /** The levels above none that any of these have. */
    private static Set<Rational> above(Memory a, Memory b) {
        Set<Rational> levels = new TreeSet<>(a.zeros.tailMap(Rational.ZERO).keySet());
        levels.addAll(b.zeros.tailMap(Rational.ZERO).keySet());
        return levels;
    }

    /**
     * This with {@code right}, by {@code +}. The values add. If they cancel, what cancelled goes onto a zero: with {@code m} ones on the left and
     * {@code n} on the right, {@code 1^m - 1^n} is {@code 0^(m/n)}. Amounts on zeros add too, and where they cancel they stay:
     * {@code 0 - 0} is 0. The order and the grouping can change what is remembered.
     */
    Memory close(Memory right) {
        TreeMap<Integer, Rational> value = new TreeMap<>(ones);
        right.ones.forEach((n, r) -> value.merge(n, r, Rational::plus));
        TreeMap<Rational, Rational> rest = new TreeMap<>(zeros.headMap(Rational.ZERO));
        right.zeros.headMap(Rational.ZERO).forEach((n, r) -> rest.merge(n, r, Rational::plus));
        Set<Rational> levels = above(this, right);
        Rational onto = null;
        if (!ones.isEmpty() && sum(value).isZero()) {
            onto = Rational.of(stands(), right.stands());
            levels.add(onto);
        }
        if (sum(value).isZero()) {
            value.clear();
        }
        for (Rational level : levels) {
            Rational sum = at(level).plus(right.at(level)).plus(level.equals(onto) ? number() : Rational.ZERO);
            rest.put(level, sum.isZero() ? keep(at(level), right.at(level)) : sum);
        }
        return new Memory(value, rest);
    }

    /**
     * Undoes {@link #close}: every memory that closes with {@code right} to this. There is one, unless something may have cancelled. Then there
     * can be a few: {@code 0 - 0} and {@code (0 + 0) - 0} are both 0. None means that this did not come from such a closing. The value is
     * always the same in all of them. Where values cancelled, a left side with different counts, or one that owed, is given {@link #standing} as one number.
     */
    public Answer<Memory> undo(Memory right) {
        Set<Memory> sides = new HashSet<>();
        if (!ones.isEmpty() || right.ones.isEmpty()) {
            TreeMap<Integer, Rational> value = new TreeMap<>(ones);
            right.ones.forEach((n, r) -> value.merge(n, r.negate(), Rational::plus));
            value.values().removeIf(Rational::isZero);
            if (!value.isEmpty() && sum(value).isZero() || !sides(right, value, null, sides)) {
                return sides.isEmpty() ? Answer.of(Set.of()) : tooMany();
            }
            return Answer.of(sides);
        }
        // The values cancelled. Where what cancelled went says how many ones the left side had.
        for (Rational level : zeros.tailMap(Rational.ZERO).keySet()) {
            Rational count = level.times(Rational.of(right.stands()));
            if (count.den().equals(BigInteger.ONE) && count.num().bitLength() < 31
                    && !sides(right, new TreeMap<>(Map.of(count.num().intValue(), right.number().negate())), level, sides)) {
                return tooMany();
            }
        }
        return Answer.of(sides);
    }

    private static Answer<Memory> tooMany() {
        return Answer.unsettled(Set.of(), "it could have come about in more than " + Algebra.MAX_WAYS + " ways");
    }

    /** Adds the left sides with this value, of which what cancelled went {@code onto} that level. False if there are too many. */
    private boolean sides(Memory right, TreeMap<Integer, Rational> value, Rational onto, Set<Memory> out) {
        TreeMap<Rational, Rational> below = new TreeMap<>(zeros.headMap(Rational.ZERO));
        right.zeros.headMap(Rational.ZERO).forEach((n, r) -> below.merge(n, r.negate(), Rational::plus));
        List<Memory> found = List.of(new Memory(value, below));
        for (Rational level : above(this, right)) {
            Rational there = right.at(level);
            Rational rest = there.plus(level.equals(onto) ? sum(value) : Rational.ZERO);
            Set<Rational> ways = new HashSet<>();
            if (!at(level).isZero()) {
                ways.add(at(level).minus(rest));
            }
            if (keep(rest.negate(), there).equals(at(level))) {
                ways.add(rest.negate());
            }
            List<Memory> longer = new ArrayList<>();
            for (Memory side : found) {
                for (Rational way : ways) {
                    TreeMap<Rational, Rational> with = new TreeMap<>(side.zeros);
                    with.put(level, way);
                    longer.add(new Memory(value, with));
                }
            }
            if (longer.size() > Algebra.MAX_WAYS) {
                return false;
            }
            found = longer;
        }
        out.addAll(found);
        return out.size() <= Algebra.MAX_WAYS;
    }

    /** Ones are counted together, and so are zeros. An amount that comes from zeros over and under has one 1. */
    Memory times(Memory o) {
        TreeMap<Integer, Rational> value = new TreeMap<>();
        TreeMap<Rational, Rational> rest = new TreeMap<>();
        ones.forEach((m, x) -> o.ones.forEach((n, y) -> value.merge(counted(m + n), x.times(y), Rational::plus)));
        ones.forEach((_, x) -> o.zeros.forEach((n, y) -> rest.merge(n, x.times(y), Rational::plus)));
        zeros.forEach((m, x) -> o.ones.forEach((_, y) -> rest.merge(m, x.times(y), Rational::plus)));
        zeros.forEach((m, x) -> o.zeros.forEach((n, y) -> {
            Rational level = m.plus(n);
            if (level.isZero()) {
                value.merge(1, x.times(y), Rational::plus);
            } else {
                rest.merge(level, x.times(y), Rational::plus);
            }
        }));
        return tidy(value, rest);
    }

    /** Every amount by its level, the number at 0. */
    private TreeMap<Rational, Rational> amounts() {
        TreeMap<Rational, Rational> out = new TreeMap<>(zeros);
        if (!ones.isEmpty()) {
            out.put(Rational.ZERO, number());
        }
        return out;
    }

    /**
     * This divided by {@code side}, which may not be a bare 0. The amounts are the ones that times {@code side} are these. The ones of
     * {@code side} are taken out. The last one stays, since {@code 1/1} is 1, and what was asked for beyond that is owed. Empty if it would go on for ever.
     */
    Optional<Memory> over(Memory side) {
        if (side.isNothing()) {
            throw new IllegalArgumentException("a bare 0 cannot be divided by");
        }
        if (isNothing()) {
            return Optional.of(NOTHING);
        }
        TreeMap<Rational, Rational> by = side.amounts();
        TreeMap<Rational, Rational> left = amounts();
        Rational low = by.firstKey();
        Rational last = left.lastKey().minus(by.lastKey());
        TreeMap<Rational, Rational> out = new TreeMap<>();
        while (!left.isEmpty()) {
            Rational level = left.firstKey().minus(low);
            if (level.compareTo(last) > 0) {
                return Optional.empty();
            }
            Rational amount = left.firstEntry().getValue().over(by.get(low));
            out.put(level, amount);
            by.forEach((n, r) -> left.merge(n.plus(level), r.times(amount).negate(), Rational::plus));
            left.values().removeIf(Rational::isZero);
        }
        Rational number = out.remove(Rational.ZERO);
        TreeMap<Integer, Rational> value = new TreeMap<>();
        if (number != null) {
            if (low.isZero()) {
                int taken = side.count();
                ones.forEach((n, r) -> value.merge(counted(n - taken), r.over(by.get(low)), Rational::plus));
            }
            // The rest came from zeros over and under, and had one 1.
            value.merge(low.isZero() ? counted(1 - side.count()) : 1, number.minus(sum(value)), Rational::plus);
        }
        return Optional.of(tidy(value, out));
    }

    /** As {@code 5 with 2 ones + 7 on 1 zero}. */
    @Override
    public String toString() {
        if (isNothing()) {
            return "0";
        }
        List<String> parts = new ArrayList<>();
        zeros.headMap(Rational.ZERO).forEach((n, r) -> parts.add(r + " over " + many(n.negate())));
        ones.forEach((n, r) -> parts.add(n == 1 ? r.toString() : n > 0 ? r + " with " + n + " ones" : r + " owing " + (n == -1 ? "1 one" : -n + " ones")));
        zeros.tailMap(Rational.ZERO).forEach((n, r) -> parts.add(r + " on " + many(n)));
        return String.join(" + ", parts);
    }

    private static String many(Rational n) {
        return n.equals(Rational.ONE) ? "1 zero" : n + " zeros";
    }
}

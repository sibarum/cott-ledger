package sibarum.cott.ledger;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collection;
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
 * A value and what it went through: amounts, by how many zeros are multiplied into each, and then by how many ones.
 *
 * <p>The amounts with no zeros are the value, and the rest is the residue. The number of zeros may be a fraction, and below 0 the zeros are
 * under the amount, as in {@code 5/0}. {@code 1 * 1} is 1 with two ones, {@code 1^2}. Every number as typed has one, but for 0, which is one
 * zero and has none. Amounts with different counts of ones stay apart, and what is there is their sum.
 *
 * <p>The rules are those of {@code Memory.lean} and {@code Ones.lean} in {@code cott-lean}: values that cancel leave what cancelled on a zero
 * ({@link #close}), zeros that cancel stay where they are, and dividing takes ones out ({@link #over}).
 *
 * <p>What a division asked for and did not find is owed: {@code 1/1^2} is 1 and owes a one, kept as a count of -1. In a value a count of 0 is
 * one 1, since {@code 1/1} is 1 and owes nothing. A value that owes stands as one 1 where it cancels, so {@code 1/1^2 - 1} is 0, and
 * multiplying pays. On zeros a count of 0 is just that: {@code 1 * 0} has a one, and {@code 1 - 1} has none, as 0 has none.
 */
public record Memory(SortedMap<Rational, SortedMap<Integer, Rational>> levels) {

    static final Memory NOTHING = new Memory(new TreeMap<>());
    static final Memory ONE = of(Rational.ONE);
    /** One zero: what 1 - 1 comes to. */
    static final Memory ZERO = on(1, Rational.ONE);

    /** Amounts at one level by their ones, while something is worked out. */
    private static final class Parts extends TreeMap<Integer, Rational> {
        private static final long serialVersionUID = 1L;

        Parts() {}

        Parts(Map<Integer, Rational> parts) {
            putAll(parts);
        }

        Parts add(int ones, Rational amount) {
            if (merge(ones, amount, Rational::plus).isZero()) {
                remove(ones);
            }
            return this;
        }

        Parts add(Map<Integer, Rational> parts) {
            parts.forEach(this::add);
            return this;
        }

        Parts less(Map<Integer, Rational> parts) {
            parts.forEach((n, r) -> add(n, r.negate()));
            return this;
        }
    }

    /** All levels are kept without amounts of 0, and a level whose amounts come to 0 together is not there. */
    public Memory {
        TreeMap<Rational, SortedMap<Integer, Rational>> kept = new TreeMap<>();
        levels.forEach((level, parts) -> {
            TreeMap<Integer, Rational> there = new TreeMap<>(parts);
            there.values().removeIf(Rational::isZero);
            if (level.isZero() && there.containsKey(0)) {
                throw new IllegalArgumentException("a value has ones in it or owes some");
            }
            if (!sum(there).isZero()) {
                kept.put(level, Collections.unmodifiableSortedMap(there));
            }
        });
        levels = Collections.unmodifiableSortedMap(kept);
    }

    /** A number, with one 1 in it and nothing else to remember. */
    static Memory of(Rational value) {
        return with(1, value);
    }

    /** A number with so many ones in it. */
    static Memory with(int ones, Rational value) {
        return at(Rational.ZERO, ones, value);
    }

    /** An amount with so many zeros multiplied in, or under it if below zero, and no ones. */
    static Memory on(int zeros, Rational amount) {
        return at(Rational.of(zeros), 0, amount);
    }

    static Memory at(Rational zeros, int ones, Rational amount) {
        return new Memory(new TreeMap<>(Map.of(zeros, new Parts().add(ones, amount))));
    }

    private static Rational sum(Map<Integer, Rational> parts) {
        return parts.values().stream().reduce(Rational.ZERO, Rational::plus);
    }

    /** The amounts there by how many ones they have, below zero if they owe. */
    SortedMap<Integer, Rational> parts(Rational level) {
        return levels.getOrDefault(level, Collections.emptySortedMap());
    }

    /** All that is there, whatever ones are in it. */
    Rational amount(Rational level) {
        return sum(parts(level));
    }

    /** The value by how many ones are in it. */
    SortedMap<Integer, Rational> ones() {
        return parts(Rational.ZERO);
    }

    private Rational number() {
        return amount(Rational.ZERO);
    }

    /** The value, unless something has zeros under it. */
    public Optional<Rational> value() {
        return hasBelow() ? Optional.empty() : Optional.of(number());
    }

    /** What cancelled: everything on zeros or over them. */
    public Memory residue() {
        TreeMap<Rational, SortedMap<Integer, Rational>> rest = new TreeMap<>(levels);
        rest.remove(Rational.ZERO);
        return new Memory(rest);
    }

    public boolean hasBelow() {
        return !levels.isEmpty() && levels.firstKey().signum() < 0;
    }

    /** A bare 0, which remembers nothing. */
    public boolean isNothing() {
        return levels.isEmpty();
    }

    /** The count an amount is kept under. In a value none is one, as {@code 1/1} is 1. */
    private static int counted(Rational level, int ones) {
        return level.isZero() && ones == 0 ? 1 : ones;
    }

    /** How many ones are there, below zero if they are owed. A sum of different counts has none, or one in a value, where it has to be one amount. */
    private int count(Rational level) {
        SortedMap<Integer, Rational> there = parts(level);
        return there.size() == 1 ? there.firstKey() : counted(level, 0);
    }

    /** How many ones the value stands for where it cancels. Never less than one. */
    private int stands() {
        return Math.max(count(Rational.ZERO), 1);
    }

    /** The same with its value standing as one number that owes nothing. */
    Memory standing() {
        if (ones().isEmpty() || ones().size() == 1 && ones().firstKey() > 0) {
            return this;
        }
        return replaced(Rational.ZERO, new Parts().add(1, number()));
    }

    private Memory replaced(Rational level, SortedMap<Integer, Rational> parts) {
        TreeMap<Rational, SortedMap<Integer, Rational>> out = new TreeMap<>(levels);
        out.put(level, parts);
        return new Memory(out);
    }

    Memory negate() {
        TreeMap<Rational, SortedMap<Integer, Rational>> out = new TreeMap<>();
        levels.forEach((level, parts) -> out.put(level, new Parts().less(parts)));
        return new Memory(out);
    }

    /** What the values leave where they cancel: what cancelled, with no ones, on so many zeros. Nothing if they do not. */
    private Memory left(Memory right) {
        return ones().isEmpty() || !number().plus(right.number()).isZero() ? NOTHING
                : at(Rational.of(stands(), right.stands()), 0, number());
    }

    @SafeVarargs
    private static Set<Rational> all(Collection<Rational>... levels) {
        Set<Rational> out = new TreeSet<>();
        for (Collection<Rational> some : levels) {
            out.addAll(some);
        }
        return out;
    }

    /**
     * This with {@code right}, by {@code +}. Amounts add. If the values cancel, what cancelled goes onto a zero: with {@code m} ones on the
     * left and {@code n} on the right, {@code 1^m - 1^n} is {@code 0^(m/n)}. Where amounts on zeros cancel they stay, the left ones or the right
     * if there are none: {@code 0 - 0} is 0. Under zero, what cancels is gone. The order and the grouping can change what is remembered.
     */
    Memory close(Memory right) {
        Memory left = left(right);
        TreeMap<Rational, SortedMap<Integer, Rational>> out = new TreeMap<>();
        for (Rational level : all(levels.keySet(), right.levels.keySet(), left.levels.keySet())) {
            Parts there = new Parts(parts(level)).add(right.parts(level)).add(left.parts(level));
            boolean stays = level.signum() > 0 && sum(there).isZero();
            out.put(level, !stays ? there : parts(level).isEmpty() ? right.parts(level) : parts(level));
        }
        return new Memory(out);
    }

    /**
     * Undoes {@link #close}: every memory that closes with {@code right} to this. There is one, unless something may have cancelled. Then there
     * can be a few: {@code 0 - 0} and {@code (0 + 0) - 0} are both 0. None means that this did not come from such a closing. The value is
     * always the same in all of them. Where values cancelled, a left side with different counts, or one that owed, is given {@link #standing} as one
     * number. Where amounts under a zero cancelled, how many ones they had is gone, and the opposite of the right side is given.
     */
    public Answer<Memory> undo(Memory right) {
        List<Memory> values = new ArrayList<>();
        if (!ones().isEmpty() || right.ones().isEmpty()) {
            Parts value = new Parts(ones()).less(right.ones());
            if (value.isEmpty() || !sum(value).isZero()) {
                values.add(NOTHING.replaced(Rational.ZERO, value));
            }
        } else {
            // The values cancelled. Where what cancelled went says how many ones the left side had.
            for (Rational level : levels.keySet()) {
                Rational count = level.times(Rational.of(right.stands()));
                if (count.signum() > 0 && count.den().equals(BigInteger.ONE) && count.num().bitLength() < 31) {
                    values.add(with(count.num().intValue(), right.number().negate()));
                }
            }
        }
        Set<Memory> sides = new HashSet<>();
        for (Memory value : values) {
            Memory left = value.left(right);
            Set<Memory> found = Set.of(value);
            for (Rational level : all(levels.keySet(), right.levels.keySet(), left.levels.keySet())) {
                if (level.isZero()) {
                    continue;
                }
                // Either it added up, or it cancelled and stayed.
                Parts added = new Parts(parts(level)).less(right.parts(level)).less(left.parts(level));
                Set<SortedMap<Integer, Rational>> ways = new HashSet<>();
                if (added.isEmpty() || !sum(added).isZero()) {
                    ways.add(added);
                }
                if (level.signum() > 0) {
                    ways.add(parts(level));
                    ways.add(new Parts());
                }
                Set<Memory> longer = new HashSet<>();
                for (Memory side : found) {
                    for (SortedMap<Integer, Rational> way : ways) {
                        Memory with = side.replaced(level, way);
                        if (with.close(right).parts(level).equals(parts(level))) {
                            longer.add(with);
                        }
                    }
                }
                found = longer;
                if (found.size() > Algebra.MAX_WAYS) {
                    return Answer.unsettled(Set.of(), "it could have come about in more than " + Algebra.MAX_WAYS + " ways");
                }
            }
            found.stream().filter(s -> s.close(right).equals(this)).forEach(sides::add);
        }
        return Answer.of(sides);
    }

    /** What amounts at two levels come to by {@code *}. Ones are counted together, and so are zeros. */
    private static void multiply(Rational m, Map<Integer, Rational> xs, Rational n, Map<Integer, Rational> ys, Parts out) {
        Rational level = m.plus(n);
        xs.forEach((i, x) -> ys.forEach((j, y) -> out.add(counted(level, i + j), x.times(y))));
    }

    Memory times(Memory o) {
        TreeMap<Rational, SortedMap<Integer, Rational>> out = new TreeMap<>();
        levels.forEach((m, xs) -> o.levels.forEach((n, ys) ->
                multiply(m, xs, n, ys, (Parts) out.computeIfAbsent(m.plus(n), _ -> new Parts()))));
        return new Memory(out);
    }

    /**
     * This divided by {@code side}, which may not be a bare 0: the amounts that times {@code side} are these. The ones of {@code side} are taken
     * out. In a value the last one stays, since {@code 1/1} is 1. What was asked for and is not there is owed. Empty if it would go on for ever.
     */
    Optional<Memory> over(Memory side) {
        if (side.isNothing()) {
            throw new IllegalArgumentException("a bare 0 cannot be divided by");
        }
        if (isNothing()) {
            return Optional.of(NOTHING);
        }
        Rational low = side.levels.firstKey();
        Rational by = side.amount(low);
        int taken = side.count(low);
        Rational last = levels.lastKey().minus(side.levels.lastKey());
        TreeMap<Rational, SortedMap<Integer, Rational>> out = new TreeMap<>();
        Memory left = this;
        while (!left.isNothing()) {
            Rational first = left.levels.firstKey();
            Rational level = first.minus(low);
            if (level.compareTo(last) > 0) {
                return Optional.empty();
            }
            Parts amounts = new Parts();
            left.parts(first).forEach((n, r) -> amounts.add(counted(level, n - taken), r.over(by)));
            out.put(level, amounts);
            TreeMap<Rational, SortedMap<Integer, Rational>> rest = new TreeMap<>();
            left.levels.forEach((n, parts) -> rest.put(n, new Parts(parts)));
            side.levels.forEach((n, parts) -> {
                Parts product = new Parts();
                multiply(level, amounts, n, parts, product);
                ((Parts) rest.computeIfAbsent(level.plus(n), _ -> new Parts())).less(product);
            });
            left = new Memory(rest);
        }
        return Optional.of(new Memory(out));
    }

    /**
     * The same without how many ones are in it, for showing. Only on one zero it is still told whether there are any, as {@code 5 * 0} is not
     * {@code 5 - 5}.
     */
    Memory withoutOnes() {
        TreeMap<Rational, SortedMap<Integer, Rational>> out = new TreeMap<>();
        levels.forEach((level, parts) -> {
            Parts there = new Parts();
            if (level.equals(Rational.ONE)) {
                parts.forEach((n, r) -> there.add(n > 0 ? 1 : 0, r));
            } else {
                there.add(level.signum() > 0 && sum(parts).equals(Rational.ONE) ? 0 : 1, sum(parts));
            }
            out.put(level, there);
        });
        return new Memory(out);
    }

    /** As {@code 5 with 2 ones + 7 on 1 zero}. */
    @Override
    public String toString() {
        List<String> parts = new ArrayList<>();
        levels.forEach((level, there) -> there.forEach((n, r) -> parts.add(r
                + (level.isZero() ? "" : level.signum() > 0 ? " on " + many(level, "zero") : " over " + many(level.negate(), "zero"))
                + (n == counted(level, 0) ? "" : n > 0 ? " with " + many(Rational.of(n), "one") : " owing " + many(Rational.of(-n), "one")))));
        return parts.isEmpty() ? "0" : String.join(" + ", parts);
    }

    private static String many(Rational n, String what) {
        return n + " " + what + (n.equals(Rational.ONE) ? "" : "s");
    }
}

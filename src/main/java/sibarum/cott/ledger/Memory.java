package sibarum.cott.ledger;

import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * A value and what cancelled on the way to it: amounts, by how many zeros are multiplied into each. The amount with none is the value,
 * and the rest is the residue. An amount below level 0 has zeros under it, as {@code 5/(7 - 7)} does.
 *
 * <p>The rules are those of {@code Memory.lean} in {@code cott-lean}. {@code *} is the ordinary one. {@code +} is {@link #close}: values that
 * cancel leave what cancelled on one zero, and zeros that cancel stay where they are.
 */
public record Memory(SortedMap<Integer, Rational> amounts) {

    static final Memory NOTHING = new Memory(new TreeMap<>());
    static final Memory ONE = of(Rational.ONE);
    /** One zero: what 1 - 1 comes to. */
    static final Memory ZERO = on(1, Rational.ONE);

    public Memory {
        TreeMap<Integer, Rational> kept = new TreeMap<>(amounts);
        kept.values().removeIf(Rational::isZero);
        amounts = java.util.Collections.unmodifiableSortedMap(kept);
    }

    /** A number, with nothing to remember. */
    static Memory of(Rational value) {
        return on(0, value);
    }

    /** An amount with so many zeros multiplied in, or under it if below zero. */
    static Memory on(int zeros, Rational amount) {
        return new Memory(new TreeMap<>(Map.of(zeros, amount)));
    }

    public Rational at(int zeros) {
        return amounts.getOrDefault(zeros, Rational.ZERO);
    }

    /** The value, unless something has zeros under it. */
    public Optional<Rational> value() {
        return hasBelow() ? Optional.empty() : Optional.of(at(0));
    }

    /** What cancelled: everything but the value. */
    public Memory residue() {
        TreeMap<Integer, Rational> rest = new TreeMap<>(amounts);
        rest.remove(0);
        return new Memory(rest);
    }

    public boolean hasBelow() {
        return !amounts.isEmpty() && amounts.firstKey() < 0;
    }

    /** A bare 0, which remembers nothing. */
    public boolean isNothing() {
        return amounts.isEmpty();
    }

    private int top() {
        return amounts.isEmpty() ? 0 : Math.max(0, amounts.lastKey());
    }

    Memory negate() {
        return times(of(Rational.of(-1)));
    }

    /** What is left of two amounts that cancel: the left one, or the right if there is none. */
    private static Rational keep(Rational left, Rational right) {
        return left.isZero() ? right : left;
    }

    /** What the values bring to level 1: what cancelled, if they did. */
    private static Rational up(Rational left, Rational right) {
        return left.plus(right).isZero() ? keep(left, right) : Rational.ZERO;
    }

    /**
     * This with {@code right}, by {@code +}. The values add, and if they cancel, what cancelled goes onto one zero. Amounts on zeros add too,
     * and where they cancel they stay: {@code 0 - 0} is 0. The order and the grouping can change what is remembered.
     */
    Memory close(Memory right) {
        TreeMap<Integer, Rational> out = new TreeMap<>();
        // Under zero, amounts only add.
        amounts.headMap(0).forEach(out::put);
        right.amounts.headMap(0).forEach((n, r) -> out.merge(n, r, Rational::plus));
        out.put(0, at(0).plus(right.at(0)));
        for (int n = 1; n <= Math.max(top(), right.top()) + 1; n++) {
            Rational sum = at(n).plus(right.at(n)).plus(n == 1 ? up(at(0), right.at(0)) : Rational.ZERO);
            out.put(n, sum.isZero() ? keep(at(n), right.at(n)) : sum);
        }
        return new Memory(out);
    }

    /**
     * Undoes {@link #close}: every memory that closes with {@code right} to this. There is one, unless amounts on zeros may have cancelled.
     * Then there are two for each level where they may have: {@code 0 - 0} and {@code (0 + 0) - 0} are both 0. None means that this did not
     * come from such a closing. The value is always the same in all of them.
     */
    public Answer<Memory> undo(Memory right) {
        TreeMap<Integer, Rational> known = new TreeMap<>(amounts.headMap(0));
        right.amounts.headMap(0).forEach((n, r) -> known.merge(n, r.negate(), Rational::plus));
        known.put(0, at(0).minus(right.at(0)));
        Set<Memory> sides = Set.of(new Memory(known));
        for (int n = 1; n <= Math.max(top(), right.top()) + 1; n++) {
            Rational there = right.at(n);
            Rational rest = there.plus(n == 1 ? up(known.get(0), right.at(0)) : Rational.ZERO);
            Set<Rational> ways = new HashSet<>();
            if (!at(n).isZero()) {
                ways.add(at(n).minus(rest));
            }
            if (keep(rest.negate(), there).equals(at(n))) {
                ways.add(rest.negate());
            }
            Set<Memory> longer = new HashSet<>();
            for (Memory side : sides) {
                for (Rational way : ways) {
                    TreeMap<Integer, Rational> with = new TreeMap<>(side.amounts);
                    with.put(n, way);
                    longer.add(new Memory(with));
                }
            }
            if (longer.size() > Algebra.MAX_WAYS) {
                return Answer.unsettled(Set.of(), "it could have come about in more than " + Algebra.MAX_WAYS + " ways");
            }
            sides = longer;
        }
        return Answer.of(sides);
    }

    Memory times(Memory o) {
        TreeMap<Integer, Rational> out = new TreeMap<>();
        amounts.forEach((m, x) -> o.amounts.forEach((n, y) -> out.merge(m + n, x.times(y), Rational::plus)));
        return new Memory(out);
    }

    /** The memory that times {@code side} is this. Empty if it would go on for ever. {@code side} may not be a bare 0. */
    Optional<Memory> over(Memory side) {
        if (side.isNothing()) {
            throw new IllegalArgumentException("a bare 0 cannot be divided by");
        }
        if (isNothing()) {
            return Optional.of(NOTHING);
        }
        int low = side.amounts.firstKey();
        int last = amounts.lastKey() - side.amounts.lastKey();
        Memory left = this;
        TreeMap<Integer, Rational> out = new TreeMap<>();
        while (!left.isNothing()) {
            int n = left.amounts.firstKey() - low;
            if (n > last) {
                return Optional.empty();
            }
            Rational amount = left.amounts.firstEntry().getValue().over(side.at(low));
            out.put(n, amount);
            TreeMap<Integer, Rational> rest = new TreeMap<>(left.amounts);
            on(n, amount).times(side).amounts.forEach((k, r) -> rest.merge(k, r.negate(), Rational::plus));
            left = new Memory(rest);
        }
        return Optional.of(new Memory(out));
    }

    /** As {@code 5 + 7 on 1 zero}. */
    @Override
    public String toString() {
        return isNothing() ? "0" : amounts.entrySet().stream().map(e -> switch (e.getKey()) {
            case 0 -> e.getValue().toString();
            case Integer n when n > 0 -> e.getValue() + " on " + zeros(n);
            case Integer n -> e.getValue() + " over " + zeros(-n);
        }).collect(Collectors.joining(" + "));
    }

    private static String zeros(int n) {
        return n == 1 ? "1 zero" : n + " zeros";
    }
}

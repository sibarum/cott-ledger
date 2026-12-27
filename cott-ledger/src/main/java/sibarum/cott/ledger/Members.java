package sibarum.cott.ledger;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * What was said to be of a type or in a scope, or not to be, and what follows from that. A type is only what is known: with laws, an unknown is worked
 * with as if it were ordinary, but that alone does not make it so.
 */
final class Members {

    /** Each is part of the next. */
    enum Type {
        WHOLE, FRACTION, ORDINARY, ANY;

        /** The type of this name, or {@code null}. */
        static Type of(String name) {
            return Arrays.stream(values()).filter(t -> t.toString().equals(name)).findFirst().orElse(null);
        }

        static String all() {
            return Arrays.stream(values()).map(Type::toString).collect(Collectors.joining(", "));
        }

        @Override
        public String toString() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** What was said, as typed, and of which entry. */
    record Claim(int entry, String text, Typed.Member member) {}

    /** Whether something is of a type or in a scope, if {@code without} had not been said. */
    interface Asking {
        Scopes.Told ask(int x, Typed.Member member, Claim without);
    }

    private static final Scopes.Told YES = new Scopes.Told(Answer.of(Set.of(true)), List.of());
    private static final Scopes.Told NO = new Scopes.Told(Answer.of(Set.of(false)), List.of());
    private static final Scopes.Told NOT_SETTLED = new Scopes.Told(Answer.of(Set.of(true, false)), List.of());

    private final Ledger ledger;
    private final Ordinary ordinary;
    private final Above above;
    private final Scopes scopes;
    private final NoLaws noLaws;
    private final List<Claim> claims = new ArrayList<>();

    Members(Ledger ledger, Ordinary ordinary, Above above, Scopes scopes, NoLaws noLaws) {
        this.ledger = ledger;
        this.ordinary = ordinary;
        this.above = above;
        this.scopes = scopes;
        this.noLaws = noLaws;
    }

    void say(int entry, String text, Typed.Member member) {
        claims.add(new Claim(entry, text, member));
    }

    /** The first thing said that is certainly not so by all the rest, or {@code null}. */
    String clash(Asking asking) {
        for (Claim c : claims) {
            Scopes.Told told = asking.ask(c.entry(), c.member(), c);
            if (told.isIn().isSettled() && told.when().isEmpty() && !told.isIn().possible().contains(c.member().is())) {
                return "then it would not be so that " + c.text();
            }
        }
        return null;
    }

    /** Whether something is in a scope, where what was said to be in it is one more thing that it is made from. */
    Scopes.Told isIn(int x, String name, Scopes.Scope scope, boolean laws, Claim without) {
        if (others(without).anyMatch(c -> !c.member().is() && c.member().type() == null && c.member().name().equals(name) && isSame(x, c.entry()))) {
            return NO;
        }
        List<Integer> from = new ArrayList<>(scope.from());
        others(without).filter(c -> c.member().is() && c.member().type() == null && c.member().name().equals(name)).forEach(c -> from.add(c.entry()));
        // Every fraction is in every scope.
        others(without).filter(c -> c.member().is() && c.member().type() != null && c.member().type().compareTo(Type.FRACTION) <= 0).forEach(c -> from.add(c.entry()));
        return scopes.isIn(x, new Scopes.Scope(scope.text(), from), laws);
    }

    /** Whether something is of a type. That something is whole can also follow from there being nothing left over, which is not looked at here. */
    Scopes.Told is(int x, Type type, boolean laws, Claim without) {
        if (type == Type.ANY) {
            return YES;
        }
        Set<String> when = made(type, laws, without).get(x);
        if (when != null && when.isEmpty() || noLaws.isWhole(x)) {
            return YES;
        }
        if (others(without).anyMatch(c -> !c.member().is() && c.member().type() != null && c.member().type().compareTo(type) >= 0 && isSame(x, c.entry()))) {
            return NO;
        }
        List<Integer> same = java.util.stream.IntStream.range(0, ledger.size()).filter(id -> isSame(x, id)).boxed().toList();
        if (type == Type.WHOLE && same.stream().anyMatch(this::isBroken)) {
            return NO;
        }
        if (!laws) {
            return NOT_SETTLED;
        }
        // Something like 1/0, with no unknown in it to blame.
        if (same.stream().anyMatch(id -> isOfNumbers(id) && ordinary.read(id).kind() == Ordinary.Kind.NEW)) {
            return NO;
        }
        if (type != Type.ORDINARY) {
            Scopes.Told fits = byNumbers(x, type);
            if (fits != null) {
                return fits;
            }
        }
        // A fraction is a number and nothing more, so what is said of others cannot make it less of one.
        Scopes.Told number = scopes.isIn(x, new Scopes.Scope("", List.of()), true);
        if (type == Type.WHOLE) {
            return number.isIn().isSettled() && number.isIn().possible().contains(false) ? number : NOT_SETTLED;
        }
        Scopes.Told made = scopes.isIn(x, new Scopes.Scope("", others(without).filter(c -> c.member().is() && c.member().type() != null
                && c.member().type().compareTo(Type.FRACTION) <= 0).map(Claim::entry).toList()), true);
        if (made.isIn().isSettled() && made.isIn().possible().contains(true)) {
            return made;
        }
        Scopes.Told maybe = when == null ? NOT_SETTLED : new Scopes.Told(Answer.of(Set.of(true)), List.copyOf(when));
        if (type == Type.FRACTION) {
            return number.isIn().isSettled() ? number : maybe;
        }
        Ordinary.Kind kind = ordinary.read(x).kind();
        return kind == Ordinary.Kind.NEW || kind == Ordinary.Kind.ORDERED ? NO : kind == Ordinary.Kind.NUMBERS && isOfNumbers(x) ? YES : maybe;
    }

    /** Whether every number that fits is of the type, if only so many do and all of them are fractions. Otherwise {@code null}. */
    private Scopes.Told byNumbers(int x, Type type) {
        List<Rational> fractions = ordinary.fractions(x);
        if (fractions.isEmpty()) {
            return null;
        }
        Ordinary.Found found = above.narrow(x, ordinary.solve(x));
        if (found.kind() != Ordinary.Kind.NUMBERS) {
            return null;
        }
        // Those that are not fractions are shown only about, so what is shown is not enough.
        List<Rational> all = found.values().stream().map(v -> fractions.stream().filter(r -> r.toString().equals(v)).findFirst().orElse(null)).toList();
        return all.contains(null) || type == Type.WHOLE && !all.stream().allMatch(Members::isWhole) ? null
                : new Scopes.Told(Answer.of(Set.of(true)), found.when());
    }

    private static boolean isWhole(Rational r) {
        return r.den().equals(BigInteger.ONE);
    }

    /**
     * The entries that are of the type by how they are written and by what was said, and what must be so for that. Adding, subtracting and multiplying stay in every
     * type, and dividing by what is not zero in every type but that of whole numbers. Without {@code laws} only numbers are divided.
     */
    private Map<Integer, Set<String>> made(Type type, boolean laws, Claim without) {
        Map<Integer, Set<String>> exponents = type == Type.WHOLE ? null : made(Type.WHOLE, laws, without);
        Map<Integer, Set<String>> in = new HashMap<>();
        others(without).filter(c -> c.member().is() && c.member().type() != null && c.member().type().compareTo(type) <= 0).forEach(c -> in.put(c.entry(), Set.of()));
        // Whether something may be divided by, or raised to a power, does not change on the way.
        Map<Integer, Boolean> asked = new HashMap<>();
        int size = ledger.size();
        for (boolean changed = true; changed;) {
            changed = false;
            for (int id = 0; id < size; id++) {
                Set<String> when = in.containsKey(id) ? null : made(id, type, laws, in, exponents == null ? in : exponents, asked);
                if (when != null) {
                    in.put(id, when);
                    changed = true;
                }
            }
            for (Ledger.Equation e : ledger.equations()) {
                changed |= in.containsKey(e.left()) && in.putIfAbsent(e.right(), in.get(e.left())) == null;
                changed |= in.containsKey(e.right()) && in.putIfAbsent(e.left(), in.get(e.right())) == null;
            }
            for (Ledger.Rest r : ledger.rests()) {
                Set<String> when = both(in, r.total(), r.side());
                changed |= when != null && in.putIfAbsent(r.rest(), when) == null;
            }
        }
        return in;
    }

    private Set<String> made(int id, Type type, boolean laws, Map<Integer, Set<String>> in, Map<Integer, Set<String>> wholes, Map<Integer, Boolean> asked) {
        return switch (ledger.entry(id)) {
            case Entry.Whole _ -> Set.of();
            case Entry.Closed c -> both(in, c.left(), c.right());
            case Entry.Completed c when c.op() == Op.ADD -> both(in, c.total(), c.side());
            case Entry.Completed c -> {
                BigInteger top = whole(c.total());
                BigInteger bottom = whole(c.side());
                if (top != null && bottom != null) {
                    yield bottom.signum() != 0 && (type != Type.WHOLE || !isBroken(id)) ? Set.of() : null;
                }
                Set<String> when = laws && type != Type.WHOLE ? both(in, c.total(), c.side()) : null;
                yield when != null && asked.computeIfAbsent(id, ordinary::isOrdinary) ? with(when, ordinary.when(id)) : null;
            }
            case Entry.Acted a when a.join() == Op.ADD -> both(in, a.number(), a.value());
            case Entry.Acted a -> {
                BigInteger times = whole(a.number());
                Set<String> when = both(in, a.value(), times != null ? a.value() : a.number());
                if (times != null && times.signum() >= 0) {
                    yield when;
                }
                if (!laws || !in.containsKey(a.value()) || !wholes.containsKey(a.number())) {
                    yield null;
                }
                when = with(in.get(a.value()), wholes.get(a.number()));
                BigInteger base = whole(a.value());
                boolean isUnit = base != null && base.abs().equals(BigInteger.ONE);
                yield isUnit || asked.computeIfAbsent(id, _ -> type != Type.WHOLE && isNeverZero(a.value()) || isNeverBelowZero(a.number())) ? when : null;
            }
            case Entry.Opened _ -> null;
            case Entry.Unknown _ -> ledger.definition(id).isPresent() ? in.get(ledger.definition(id).getAsInt()) : null;
        };
    }

    private static Set<String> both(Map<Integer, Set<String>> in, int a, int b) {
        return in.containsKey(a) && in.containsKey(b) ? with(in.get(a), in.get(b)) : null;
    }

    private static Set<String> with(Set<String> a, java.util.Collection<String> b) {
        Set<String> out = new LinkedHashSet<>(a);
        out.addAll(b);
        return out;
    }

    private BigInteger whole(int id) {
        return ledger.entry(id) instanceof Entry.Whole w ? w.value() : null;
    }

    private int zero() {
        for (int id = 0; id < ledger.size(); id++) {
            if (BigInteger.ZERO.equals(whole(id))) {
                return id;
            }
        }
        return ledger.whole(0);
    }

    private boolean isNeverZero(int id) {
        int zero = zero();
        Answer<Boolean> same = ordinary.same(id, zero);
        if (same.unsettled() == null && same.possible().size() == 2) {
            same = above.same(id, zero);
        }
        return same.unsettled() == null && same.possible().equals(Set.of(false)) && ordinary.when(id, zero).isEmpty();
    }

    private boolean isNeverBelowZero(int id) {
        Above.Told told = above.isBelow(zero(), id, false);
        return told.answer().unsettled() == null && told.answer().possible().equals(Set.of(true)) && told.real().isEmpty();
    }

    private Stream<Claim> others(Claim without) {
        return claims.stream().filter(c -> c != without);
    }

    private boolean isSame(int x, int y) {
        Answer<Boolean> same = x == y ? Answer.of(Set.of(true)) : noLaws.same(x, y);
        return same.unsettled() == null && same.possible().equals(Set.of(true));
    }

    /** Whether it is written as a fraction that is no whole number. */
    private boolean isBroken(int id) {
        return ledger.entry(id) instanceof Entry.Completed c && c.op() == Op.MUL && ledger.entry(c.total()) instanceof Entry.Whole a
                && ledger.entry(c.side()) instanceof Entry.Whole b && b.value().signum() != 0 && a.value().mod(b.value().abs()).signum() != 0;
    }

    /** Whether there is no unknown in it. */
    private boolean isOfNumbers(int x) {
        Set<Integer> seen = new HashSet<>();
        List<Integer> todo = new ArrayList<>(List.of(x));
        while (!todo.isEmpty()) {
            int id = todo.removeLast();
            if (ledger.entry(id) instanceof Entry.Unknown) {
                return false;
            }
            if (seen.add(id)) {
                todo.addAll(ledger.mentions(id));
            }
        }
        return true;
    }
}

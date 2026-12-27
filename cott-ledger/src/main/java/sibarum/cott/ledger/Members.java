package sibarum.cott.ledger;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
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
    private final Scopes scopes;
    private final NoLaws noLaws;
    private final List<Claim> claims = new ArrayList<>();

    Members(Ledger ledger, Ordinary ordinary, Scopes scopes, NoLaws noLaws) {
        this.ledger = ledger;
        this.ordinary = ordinary;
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
        return scopes.isIn(x, new Scopes.Scope(scope.text(), from), laws);
    }

    /** Whether something is of a type. That something is whole can also follow from there being nothing left over, which is not looked at here. */
    Scopes.Told is(int x, Type type, boolean laws, Claim without) {
        if (type == Type.ANY) {
            return YES;
        }
        List<Integer> from = others(without).filter(c -> c.member().is() && c.member().type() != null && c.member().type().compareTo(type) <= 0)
                .map(Claim::entry).toList();
        if (scopes.written(from, type == Type.WHOLE)[x] || noLaws.isWhole(x)) {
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
        if (type == Type.FRACTION) {
            return number;
        }
        Ordinary.Kind kind = ordinary.read(x).kind();
        return kind == Ordinary.Kind.NEW || kind == Ordinary.Kind.ORDERED ? NO : kind == Ordinary.Kind.NUMBERS && isOfNumbers(x) ? YES : NOT_SETTLED;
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

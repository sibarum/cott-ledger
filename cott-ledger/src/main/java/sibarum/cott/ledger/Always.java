package sibarum.cott.ledger;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Rules said with {@code for}, and where they are used. Only {@link NoLaws} is read with them.
 *
 * <p>A rule is used wherever something in the ledger has the shape of one of its sides, for values of the types it names and if its conditions are certainly so.
 * Then what it says of those values is written as a line. That can give others something to be used on, so it goes on until there is nothing new, or for
 * {@link #MAX_USES} times. A side that is a name alone has every shape and is not looked for, nor is one in which a name is missing.
 */
final class Always {

    /** Reads a line with these entries for the names in its head. */
    interface Reader {
        Typed.Line read(String text, Map<String, Integer> values);
    }

    /** A rule as typed, and read into a ledger of its own. {@code outside} says which entries there stand for which here. */
    private record Rule(String text, Ledger ledger, Typed.Line line, Map<Integer, Integer> outside, Map<Integer, Typed.Variable> names, List<Integer> shapes) {}

    /** Entries for the names of a rule, in their order. */
    private record Values(Rule rule, List<Integer> entries) {}

    /** Whether a rule was used on some values, or only read since its conditions were not known to be so. */
    private static final class Use {
        final Values values;
        final Typed.Line line;
        boolean done;

        Use(Values values, Typed.Line line) {
            this.values = values;
            this.line = line;
        }
    }

    private enum Kind { SUM, PRODUCT, TIMES, POWER, DIFFERENCE, QUOTIENT, REST }

    /** How a value is made of two others. */
    private record Made(Kind kind, int first, int second, int value) {}

    static final int MAX_USES = 300;
    /** The same for trying values, which is done often. What does not fit after a few uses does not fit. */
    static final int MAX_TRIED = 20;
    /** No more ways than this to find a shape are followed at once. */
    private static final int MAX_FOUND = 2000;
    /** Sums in sums are not followed further than this to see that they are not below zero. */
    private static final int MAX_DEPTH = 4;

    private final Ledger ledger;
    private final NoLaws noLaws;
    private final Members members;
    private final Turns turns;
    private final Map<String, Scopes.Scope> scopes;
    private final Reader reader;
    private final List<Rule> rules = new ArrayList<>();
    private final List<Use> uses = new ArrayList<>();
    private boolean hasMore;
    private int depth;

    // ---- the values as they stand in one round ----

    private int[] value;
    /** By what they come to. */
    private final Map<Integer, List<Made>> made = new LinkedHashMap<>();
    private final Map<Integer, List<Integer>> entries = new HashMap<>();
    private final Map<Integer, Map<Members.Type, Boolean>> types = new HashMap<>();

    Always(Ledger ledger, NoLaws noLaws, Members members, Turns turns, Map<String, Scopes.Scope> scopes, Reader reader) {
        this.ledger = ledger;
        this.noLaws = noLaws;
        this.members = members;
        this.turns = turns;
        this.scopes = scopes;
        this.reader = reader;
    }

    /** Adds a rule that was read into a ledger of its own, where {@code outside} are the names from outside. Says whether it can ever be used. */
    boolean add(String text, Ledger own, Typed.Line line, Map<Integer, Integer> outside) {
        Map<Integer, Typed.Variable> names = new LinkedHashMap<>();
        line.head().variables().forEach(v -> names.put(v.entry(), v));
        List<Integer> shapes = line.items().stream().flatMap(i -> i.sides().stream()).distinct()
                .filter(s -> !(own.entry(s) instanceof Entry.Unknown) || isRest(own, s)).filter(s -> names.keySet().stream().allMatch(n -> has(own, s, n))).toList();
        rules.add(new Rule(text, own, line, outside, names, shapes));
        return !shapes.isEmpty();
    }

    boolean isEmpty() {
        return rules.isEmpty();
    }

    /** Whether the rules could still have been used on more. */
    boolean hasMore() {
        return hasMore;
    }

    /**
     * Uses the rules until nothing is new. Says what they were used on when the lines stopped fitting together, or {@code null}. If not {@code apart}, that is not
     * looked for, and is only what was used last. No more than {@code most} uses are made.
     */
    String use(boolean apart, int most) {
        hasMore = false;
        if (rules.isEmpty()) {
            return null;
        }
        noLaws.onlyRulesFromNow();
        while (noLaws.clash() == null) {
            look();
            Map<Values, Use> before = new HashMap<>();
            uses.forEach(u -> before.putIfAbsent(asValues(u.values), u));
            List<Use> now = new ArrayList<>();
            for (Rule rule : rules) {
                for (Values v : found(rule)) {
                    if (before.containsKey(v)) {
                        continue;
                    }
                    if (uses.size() >= most) {
                        hasMore = true;
                        break;
                    }
                    Map<String, Integer> with = new HashMap<>();
                    List<Integer> shown = v.entries().stream().map(this::shown).toList();
                    int k = 0;
                    for (Typed.Variable n : rule.names().values()) {
                        with.put(n.name(), shown.get(k++));
                    }
                    Use use;
                    try {
                        use = new Use(new Values(rule, shown), reader.read(rule.text(), with));
                    } catch (Typed.Unreadable e) {
                        // As in x % 0.
                        use = new Use(new Values(rule, shown), null);
                        use.done = true;
                    }
                    uses.add(use);
                    before.put(v, use);
                }
            }
            for (Use u : uses) {
                if (!u.done && u.line.head().with().stream().allMatch(this::isCertain)) {
                    now.add(u);
                }
            }
            if (now.isEmpty()) {
                return null;
            }
            for (Use u : now) {
                u.done = true;
                for (Typed.Item item : u.line.items()) {
                    for (int k = 1; k < item.sides().size(); k++) {
                        ledger.equate(item.sides().get(k - 1), item.sides().get(k));
                    }
                }
                if (apart && noLaws.clash() != null) {
                    return said(u);
                }
            }
            if (noLaws.clash() != null) {
                return said(now.getLast());
            }
        }
        return null;
    }

    private String said(Use u) {
        List<String> out = new ArrayList<>();
        int k = 0;
        for (Typed.Variable n : u.values.rule().names().values()) {
            out.add(n.name() + " = " + noLaws.written(u.values.entries().get(k++)));
        }
        return "\"" + u.values.rule().text() + "\" with " + String.join(", ", out) + " does not fit with the rest";
    }

    // ---- conditions ----

    /** Whether it is so and stays so, whatever else is found to be the same. */
    boolean isCertain(Typed.Item item) {
        int first = item.sides().getFirst();
        Typed.Member m = item.member();
        if (m != null) {
            Scopes.Told told = m.type() == null ? members.isIn(first, m.name(), scopes.get(m.name()), false, null) : members.is(first, m.type(), false, null);
            return told.isIn().possible().equals(Set.of(m.is())) && told.when().isEmpty();
        }
        for (int k = 1; k < item.sides().size(); k++) {
            int a = item.sides().get(k - 1);
            int b = item.sides().get(k);
            Typed.Sign sign = item.signs().get(k - 1);
            boolean same = noLaws.valueOf(a) == noLaws.valueOf(b);
            Rational x = number(a);
            Rational y = number(b);
            Integer order = x == null || y == null ? null : x.minus(y).signum();
            boolean is = switch (sign) {
                case SAME -> same;
                case DIFFERS -> !same && (order != null && order != 0 || ledger.differences().stream()
                        .anyMatch(d -> isBoth(d.left(), d.right(), a, b) || isBoth(d.left(), d.right(), b, a)));
                case BELOW, AT_MOST -> isBelow(a, b, sign.isStrict());
                case ABOVE, AT_LEAST -> isBelow(b, a, sign.isStrict());
                case TOGETHER -> order != null && x.signum() * y.signum() > 0;
                case NOT_TOGETHER -> order != null && x.signum() * y.signum() <= 0;
            };
            if (!is) {
                return false;
            }
        }
        return true;
    }

    /** Whether that is so of two numbers, was said, or follows from one line and a number, or for a sum of whole numbers from its parts. */
    private boolean isBelow(int a, int b, boolean strict) {
        Rational x = number(a);
        Rational y = number(b);
        if (x != null && y != null) {
            return x.minus(y).signum() < (strict ? 0 : 1);
        }
        for (Ledger.Bound s : ledger.bounds()) {
            boolean low = noLaws.valueOf(s.low()) == noLaws.valueOf(a);
            boolean high = noLaws.valueOf(s.high()) == noLaws.valueOf(b);
            Rational l = number(s.low());
            Rational h = number(s.high());
            int before = low ? 0 : high && x != null && l != null ? x.minus(l).signum() : 1;
            int after = high ? 0 : low && y != null && h != null ? h.minus(y).signum() : 1;
            if (before <= 0 && after <= 0 && (!strict || s.strict() || before < 0 || after < 0)) {
                return true;
            }
        }
        if (x == null || x.signum() > 0) {
            return false;
        }
        for (int id = 0; id < ledger.size(); id++) {
            if (ledger.entry(id) instanceof Entry.Closed c && c.op() == Op.ADD && c.left() < id && c.right() < id && noLaws.valueOf(id) == noLaws.valueOf(b)
                    && isWhole(c.left()) && isWhole(c.right()) && depth < MAX_DEPTH) {
                depth++;
                boolean is = isBelow(a, c.left(), false) && isBelow(a, c.right(), false) && x.signum() == 0
                        && (!strict || isBelow(a, c.left(), true) || isBelow(a, c.right(), true));
                depth--;
                if (is) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean isWhole(int id) {
        return members.is(id, Members.Type.WHOLE, false, null).isIn().possible().equals(Set.of(true));
    }

    private boolean isBoth(int left, int right, int a, int b) {
        return noLaws.valueOf(left) == noLaws.valueOf(a) && noLaws.valueOf(right) == noLaws.valueOf(b);
    }

    /** The fraction that an entry is written as, or that something the same is, or {@code null}. */
    private Rational number(int id) {
        int v = noLaws.valueOf(id);
        for (int k = 0; k < ledger.size(); k++) {
            if (noLaws.valueOf(k) == v && isWritten(k)) {
                return turns.fraction(k).orElse(null);
            }
        }
        return null;
    }

    /** Whether it is a whole number or one over another, as the tables know it. */
    private boolean isWritten(int id) {
        return ledger.entry(id) instanceof Entry.Whole || ledger.entry(id) instanceof Entry.Completed c && c.op() == Op.MUL && ledger.entry(c.total()) instanceof Entry.Whole
                && ledger.entry(c.side()) instanceof Entry.Whole w && w.value().signum() != 0;
    }

    // ---- finding shapes ----

    private void look() {
        int size = ledger.size();
        value = new int[size];
        entries.clear();
        types.clear();
        Set<Made> out = new java.util.LinkedHashSet<>();
        for (int id = 0; id < size; id++) {
            value[id] = noLaws.valueOf(id);
            entries.computeIfAbsent(value[id], _ -> new ArrayList<>()).add(id);
        }
        for (int id = 0; id < size; id++) {
            switch (ledger.entry(id)) {
                case Entry.Closed c -> out.add(new Made(c.op() == Op.ADD ? Kind.SUM : Kind.PRODUCT, value[c.left()], value[c.right()], value[id]));
                case Entry.Completed c -> {
                    boolean sum = c.op() == Op.ADD;
                    out.add(new Made(sum ? Kind.DIFFERENCE : Kind.QUOTIENT, value[c.total()], value[c.side()], value[id]));
                    // It is what gives the total with the side.
                    out.add(new Made(sum ? Kind.SUM : Kind.PRODUCT, value[id], value[c.side()], value[c.total()]));
                }
                case Entry.Acted a -> out.add(new Made(a.join() == Op.ADD ? Kind.TIMES : Kind.POWER, value[a.value()], value[a.number()], value[id]));
                default -> { }
            }
        }
        ledger.rests().forEach(r -> out.add(new Made(Kind.REST, value[r.total()], value[r.side()], value[r.rest()])));
        made.clear();
        out.forEach(m -> made.computeIfAbsent(m.value(), _ -> new ArrayList<>()).add(m));
    }

    private Values asValues(Values v) {
        return new Values(v.rule(), v.entries().stream().map(id -> value[id]).toList());
    }

    /** The values for which something has the shape of a side of the rule. */
    private Set<Values> found(Rule rule) {
        Set<Values> out = new java.util.LinkedHashSet<>();
        for (int shape : rule.shapes()) {
            for (int v : made.keySet()) {
                for (Map<Integer, Integer> names : match(rule, shape, v, List.of(Map.of()))) {
                    out.add(new Values(rule, rule.names().keySet().stream().map(names::get).toList()));
                }
            }
        }
        return out;
    }

    private List<Map<Integer, Integer>> match(Rule rule, int shape, int v, List<Map<Integer, Integer>> before) {
        if (before.isEmpty()) {
            return before;
        }
        Typed.Variable name = rule.names().get(shape);
        if (name != null) {
            if (!isOf(v, name.type())) {
                return List.of();
            }
            List<Map<Integer, Integer>> out = new ArrayList<>();
            for (Map<Integer, Integer> names : before) {
                Integer is = names.get(shape);
                if (is == null) {
                    Map<Integer, Integer> more = new HashMap<>(names);
                    more.put(shape, v);
                    out.add(more);
                } else if (is == v) {
                    out.add(names);
                }
            }
            return out;
        }
        Ledger own = rule.ledger();
        if (rule.outside().containsKey(shape)) {
            return value[rule.outside().get(shape)] == v ? before : List.of();
        }
        if (own.entry(shape) instanceof Entry.Whole w) {
            return w.value().equals(noLaws.wholeOf(entries.get(v).getFirst())) ? before : List.of();
        }
        Made looksLike = parts(own, shape);
        if (looksLike == null) {
            return List.of();
        }
        List<Map<Integer, Integer>> out = new ArrayList<>();
        for (Made m : made.getOrDefault(v, List.of())) {
            if (m.kind() == looksLike.kind() && out.size() < MAX_FOUND) {
                out.addAll(match(rule, looksLike.second(), m.second(), match(rule, looksLike.first(), m.first(), before)));
            }
        }
        return out;
    }

    /** How an entry is written, by entries. {@code null} if it is not made of others. */
    private static Made parts(Ledger own, int id) {
        return switch (own.entry(id)) {
            case Entry.Closed c -> new Made(c.op() == Op.ADD ? Kind.SUM : Kind.PRODUCT, c.left(), c.right(), id);
            case Entry.Completed c -> new Made(c.op() == Op.ADD ? Kind.DIFFERENCE : Kind.QUOTIENT, c.total(), c.side(), id);
            case Entry.Acted a -> new Made(a.join() == Op.ADD ? Kind.TIMES : Kind.POWER, a.value(), a.number(), id);
            case Entry.Unknown _ -> own.rests().stream().filter(r -> r.rest() == id).findFirst().map(r -> new Made(Kind.REST, r.total(), r.side(), id)).orElse(null);
            default -> null;
        };
    }

    private static boolean isRest(Ledger own, int id) {
        return own.rests().stream().anyMatch(r -> r.rest() == id);
    }

    private static boolean has(Ledger own, int id, int name) {
        Made parts = id == name ? null : parts(own, id);
        return id == name || parts != null && (has(own, parts.first(), name) || has(own, parts.second(), name));
    }

    private boolean isOf(int v, Members.Type type) {
        return type == Members.Type.ANY || types.computeIfAbsent(v, _ -> new HashMap<>()).computeIfAbsent(type, t -> entries.get(v).stream().anyMatch(id -> {
            Scopes.Told told = members.is(id, t, false, null);
            return told.isIn().possible().equals(Set.of(true)) && told.when().isEmpty();
        }));
    }

    /** The entry to write for a value: a number if there is one, or else a name. */
    private int shown(int v) {
        List<Integer> all = entries.get(v);
        BigInteger whole = noLaws.wholeOf(all.getFirst());
        return all.stream().filter(id -> whole != null ? ledger.entry(id) instanceof Entry.Whole : isWritten(id)).findFirst()
                .orElseGet(() -> all.stream().filter(id -> ledger.entry(id) instanceof Entry.Unknown).findFirst().orElse(all.getFirst()));
    }
}

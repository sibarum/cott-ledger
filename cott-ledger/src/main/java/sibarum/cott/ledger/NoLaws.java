package sibarum.cott.ledger;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntFunction;

/**
 * The reading that assumes no laws: not grouping, not order, not that one operation goes through the other, and not that {@code 0} or
 * {@code 1} leaves anything as it was. Two entries are the same only if the lines of the ledger make them so.
 *
 * <p>Whole numbers are added and multiplied by the tables everyone knows. That is what the two operations do to whole numbers, and no law
 * about anything else. Every other closing is a value of its own, so {@code x + 1} with {@code x} not a whole number is just that, and
 * {@code 1 + x} is another. A line makes two values the same, and so does everything built the same way from values that are the same.
 *
 * <p>A completion asks for the value {@code c} with {@code c op side = total}. If exactly one value already there does that, it is that
 * value: a whole number by the tables, or a value that some line has closed with that side to that total. If none does, it is a new value,
 * which is drawn with that one line and nothing else. So {@code 1/0} completes, to a value {@code ω} with {@code ω * 0 = 1}. If every whole
 * number does, as for {@code 0/0}, it could be anything, and if more than one value does, it is not settled. Opened pairs are new, as they
 * are with {@link NewPairs}.
 *
 * <p>A book read this way could fail only by making two different whole numbers one. None in the tests does.
 */
public final class NoLaws {

    private enum Symbol { ADD, MUL, ACT_ADD, ACT_MUL }

    /** A closing of two values, by the values as they stand. */
    private record Node(Symbol symbol, int left, int right) {}

    private static final Set<Boolean> EITHER = Set.of(true, false);

    /** Powers of whole numbers with larger exponents than this are left as values of their own. */
    private static final int MAX_EXPONENT = 4096;

    private final Ledger ledger;
    private final IntFunction<String> names;

    // ---- what the ledger came to, made again when it grows ----

    private int builtSize = -1;
    private int builtDefinitions = -1;
    private int builtDifferences = -1;
    private final List<Integer> parent = new ArrayList<>();
    /** The whole number a value is, by its id as it stands. */
    private final Map<Integer, BigInteger> wholes = new HashMap<>();
    private final Map<BigInteger, Integer> wholeClass = new HashMap<>();
    /** Every closing, and the value it is. */
    private final Map<Node, Integer> nodes = new HashMap<>();
    /** The value of each entry. */
    private final List<Integer> entries = new ArrayList<>();
    private final Set<Integer> anything = new HashSet<>();
    private final Set<Integer> several = new HashSet<>();
    private String collapsed;
    /** How many of the lines were said, and do not come from rules. */
    private int said = Integer.MAX_VALUE;

    public NoLaws(Ledger ledger) {
        this(ledger, id -> "#" + id);
    }

    /** The same, with a name for each entry, for showing only. */
    NoLaws(Ledger ledger, IntFunction<String> names) {
        this.ledger = ledger;
        this.names = names;
    }

    /** Whether the lines make two entries the same. If they do not, they are different values here. */
    public Answer<Boolean> same(int x, int y) {
        build();
        if (collapsed != null) {
            return Answer.unsettled(EITHER, collapsed);
        }
        if (find(entries.get(x)) == find(entries.get(y))) {
            return Answer.of(Set.of(true));
        }
        if (ledger.differences().stream().anyMatch(d -> is(d.left(), x) && is(d.right(), y) || is(d.left(), y) && is(d.right(), x))) {
            return Answer.of(Set.of(false));
        }
        String why = open(x);
        if (why == null) {
            why = open(y);
        }
        return why == null ? Answer.of(Set.of(false)) : Answer.unsettled(EITHER, why);
    }

    /** The lines from here on only come from rules, which say nothing of an unknown that is not so of everything. */
    void onlyRulesFromNow() {
        said = Math.min(said, ledger.equations().size());
    }

    /** A number for the value of an entry, the same for all that are the same until a line is added. */
    int valueOf(int x) {
        build();
        return find(entries.get(x));
    }

    /** The whole number that it is, or {@code null}. */
    BigInteger wholeOf(int x) {
        return wholes.get(valueOf(x));
    }

    /** An entry as it can be typed. */
    String written(int id) {
        String name = names.apply(id);
        if (!name.startsWith("#")) {
            return name;
        }
        return switch (ledger.entry(id)) {
            case Entry.Whole w -> w.value().toString();
            case Entry.Closed c -> part(c.left()) + (c.op() == Op.ADD ? " + " : " ") + part(c.right());
            case Entry.Completed c -> part(c.total()) + (c.op() == Op.ADD ? " - " : "/") + part(c.side());
            case Entry.Acted a -> part(a.value()) + (a.join() == Op.ADD ? " times " : "^") + part(a.number());
            default -> name;
        };
    }

    private String part(int id) {
        String all = written(id);
        return all.matches("[\\p{L}\\p{Nd}_']+") ? all : "(" + all + ")";
    }

    /** Whether the lines and the tables make it a whole number. */
    boolean isWhole(int x) {
        build();
        return collapsed == null && wholes.containsKey(find(entries.get(x)));
    }

    private boolean is(int x, int y) {
        return find(entries.get(x)) == find(entries.get(y));
    }

    /** The entry as a whole number, or as a value of its own with the shortest closing that gives it. For looking at only. */
    public String show(int x) {
        build();
        if (collapsed != null) {
            return "not settled: " + collapsed;
        }
        int c = find(entries.get(x));
        BigInteger w = wholes.get(c);
        if (w != null) {
            return w.toString();
        }
        String why = open(x);
        return why != null ? "not settled: " + why : "new: " + name(c, new HashSet<>());
    }

    /** Why the entry, or something it rests on, is not settled, or {@code null}. */
    private String open(int x) {
        Set<Integer> seen = new HashSet<>();
        List<Integer> todo = new ArrayList<>(List.of(x));
        while (!todo.isEmpty()) {
            int id = todo.removeLast();
            if (!seen.add(id)) {
                continue;
            }
            int c = find(entries.get(id));
            if (anything.contains(c)) {
                return written(id) + " could be anything";
            }
            if (several.contains(c)) {
                return "more than one value completes " + written(id);
            }
            if (ledger.entry(id) instanceof Entry.Unknown && ledger.definition(id).isEmpty() && !wholes.containsKey(c)
                    && !equated(id)) {
                return names.apply(id) + " has no definition yet";
            }
            todo.addAll(ledger.mentions(id));
        }
        return null;
    }

    /** Why the lines cannot all hold, or {@code null} if they can. */
    String clash() {
        build();
        return collapsed;
    }

    private boolean equated(int id) {
        return ledger.equations().stream().limit(said).anyMatch(e -> e.left() == id || e.right() == id);
    }

    private String name(int c, Set<Integer> seen) {
        BigInteger w = wholes.get(c);
        if (w != null) {
            return w.toString();
        }
        for (int id = 0; id < entries.size(); id++) {
            if (find(entries.get(id)) == c && !(ledger.entry(id) instanceof Entry.Closed)) {
                return written(id);
            }
        }
        if (seen.add(c)) {
            for (var e : nodes.entrySet()) {
                if (find(e.getValue()) == c && (e.getKey().symbol() == Symbol.ADD || e.getKey().symbol() == Symbol.MUL)) {
                    String op = e.getKey().symbol() == Symbol.ADD ? " + " : " * ";
                    return "(" + name(find(e.getKey().left()), seen) + op + name(find(e.getKey().right()), seen) + ")";
                }
            }
        }
        return "a value";
    }

    // ---- building ----

    private int definitions() {
        int out = ledger.equations().size();
        for (int id = 0; id < ledger.size(); id++) {
            if (ledger.entry(id) instanceof Entry.Unknown && ledger.definition(id).isPresent()) {
                out++;
            }
        }
        return out;
    }

    private void build() {
        if (builtSize == ledger.size() && builtDefinitions == definitions()
                && builtDifferences == ledger.differences().size()) {
            return;
        }
        builtSize = ledger.size();
        builtDefinitions = definitions();
        builtDifferences = ledger.differences().size();
        parent.clear();
        wholes.clear();
        wholeClass.clear();
        nodes.clear();
        entries.clear();
        anything.clear();
        several.clear();
        collapsed = null;

        for (int id = 0; id < ledger.size(); id++) {
            entries.add(ledger.entry(id) instanceof Entry.Whole w ? whole(w.value()) : fresh());
        }
        List<Integer> completions = new ArrayList<>();
        for (int id = 0; id < ledger.size(); id++) {
            int here = entries.get(id);
            switch (ledger.entry(id)) {
                case Entry.Whole _ -> { }
                case Entry.Closed c -> merge(here, node(symbol(c.op()), entries.get(c.left()), entries.get(c.right())));
                case Entry.Completed c -> {
                    merge(node(symbol(c.op()), here, entries.get(c.side())), entries.get(c.total()));
                    completions.add(id);
                }
                case Entry.Acted a -> merge(here, node(a.join() == Op.ADD ? Symbol.ACT_ADD : Symbol.ACT_MUL,
                        entries.get(a.number()), entries.get(a.value())));
                case Entry.Opened o -> {
                    if (o.first()) {
                        int second = partner(id, o);
                        merge(node(Symbol.ADD, here, entries.get(second)), entries.get(o.sum()));
                        merge(node(Symbol.MUL, here, entries.get(second)), entries.get(o.product()));
                    }
                }
                case Entry.Unknown _ -> ledger.definition(id).ifPresent(d -> merge(here, entries.get(d)));
            }
        }
        ledger.equations().forEach(e -> merge(entries.get(e.left()), entries.get(e.right())));
        close();
        // A completion found can make others findable, so go round until nothing changes. One that was found stays found.
        Set<Integer> resolved = new HashSet<>();
        List<Integer> open = new ArrayList<>();
        for (boolean changed = true; changed && collapsed == null;) {
            changed = false;
            open.clear();
            anything.clear();
            // Completions that ask the same question, by the values as they stand, are one value: none is a second fit for another.
            Map<Node, List<Integer>> questions = new HashMap<>();
            for (int id : completions) {
                if (!resolved.contains(id)) {
                    Entry.Completed c = (Entry.Completed) ledger.entry(id);
                    questions.computeIfAbsent(new Node(symbol(c.op()), find(entries.get(c.total())), find(entries.get(c.side()))),
                            _ -> new ArrayList<>()).add(id);
                }
            }
            Map<List<Integer>, Integer> found = new HashMap<>();
            for (List<Integer> ids : questions.values()) {
                Set<Integer> selves = new HashSet<>();
                ids.forEach(id -> selves.add(find(entries.get(id))));
                Set<Integer> fits = fits((Entry.Completed) ledger.entry(ids.getFirst()), selves);
                if (fits == null) {
                    anything.addAll(ids);
                } else if (fits.size() == 1) {
                    found.put(ids, fits.iterator().next());
                } else if (fits.size() > 1) {
                    open.addAll(ids);
                } else if (selves.size() > 1) {
                    // Nothing else completes them, so they are one new value.
                    for (int id : ids) {
                        merge(entries.get(id), entries.get(ids.getFirst()));
                    }
                    changed = true;
                }
            }
            for (var e : found.entrySet()) {
                for (int id : e.getKey()) {
                    resolved.add(id);
                    merge(entries.get(id), e.getValue());
                }
                changed = true;
            }
            close();
        }
        if (collapsed == null && ledger.differences().stream().anyMatch(d -> is(d.left(), d.right()))) {
            collapsed = Ordinary.NOT_DIFFERENT;
        }
        // Marks are kept by the values as they stand at the end.
        Set<Integer> marked = new HashSet<>();
        anything.forEach(id -> marked.add(find(entries.get(id))));
        anything.clear();
        anything.addAll(marked);
        open.forEach(id -> several.add(find(entries.get(id))));
    }

    /**
     * The values already there, other than {@code selves}, that complete {@code c}: {@code null} if every whole number does. A whole number
     * completes it by the tables. Any value completes it that some closing puts together with the side to give the total.
     */
    private Set<Integer> fits(Entry.Completed c, Set<Integer> selves) {
        int side = find(entries.get(c.side()));
        int total = find(entries.get(c.total()));
        Symbol symbol = symbol(c.op());
        Set<Integer> out = new HashSet<>();
        for (var e : nodes.entrySet()) {
            Node n = e.getKey();
            if (n.symbol() == symbol && find(n.right()) == side && find(e.getValue()) == total) {
                out.add(find(n.left()));
            }
        }
        BigInteger s = wholes.get(side);
        BigInteger t = wholes.get(total);
        if (s != null && t != null) {
            if (c.op() == Op.ADD) {
                out.add(find(whole(t.subtract(s))));
            } else if (s.signum() == 0) {
                if (t.signum() == 0) {
                    return null;
                }
            } else if (t.mod(s.abs()).signum() == 0) {
                out.add(find(whole(t.divide(s))));
            }
        }
        out.removeAll(selves);
        return out;
    }

    private static int partner(int id, Entry.Opened o) {
        return o.pair() == id ? id + 1 : o.pair();
    }

    private static Symbol symbol(Op op) {
        return op == Op.ADD ? Symbol.ADD : Symbol.MUL;
    }

    // ---- values that are the same ----

    private int fresh() {
        parent.add(parent.size());
        return parent.size() - 1;
    }

    private int whole(BigInteger value) {
        Integer c = wholeClass.get(value);
        if (c == null) {
            c = fresh();
            wholeClass.put(value, c);
            wholes.put(c, value);
        }
        return find(c);
    }

    private int find(int c) {
        while (parent.get(c) != c) {
            parent.set(c, parent.get(parent.get(c)));
            c = parent.get(c);
        }
        return c;
    }

    private void merge(int a, int b) {
        a = find(a);
        b = find(b);
        if (a == b) {
            return;
        }
        BigInteger wa = wholes.get(a);
        BigInteger wb = wholes.get(b);
        if (wa != null && wb != null && !wa.equals(wb)) {
            collapsed = wa + " and " + wb + " would have to be the same";
            return;
        }
        // The whole number, if any, stays where it is.
        if (wb != null) {
            parent.set(a, b);
        } else {
            parent.set(b, a);
        }
    }

    /** The value of a closing, made if it is not there yet. */
    private int node(Symbol symbol, int left, int right) {
        Node key = new Node(symbol, find(left), find(right));
        Integer c = nodes.get(key);
        if (c == null) {
            c = fresh();
            nodes.put(key, c);
        }
        return find(c);
    }

    /**
     * Until nothing changes: closings of values that are the same are the same, and closings of whole numbers are what the tables say.
     */
    private void close() {
        for (boolean changed = true; changed && collapsed == null;) {
            changed = false;
            Map<Node, Integer> again = new HashMap<>();
            for (var e : nodes.entrySet()) {
                Node n = e.getKey();
                Node key = new Node(n.symbol(), find(n.left()), find(n.right()));
                int value = find(e.getValue());
                Integer before = again.putIfAbsent(key, value);
                if (before != null && find(before) != value) {
                    merge(before, value);
                    changed = true;
                }
                BigInteger table = table(key);
                if (table != null && find(whole(table)) != find(value)) {
                    merge(whole(table), value);
                    changed = true;
                }
            }
            nodes.clear();
            // Merges in this pass can bring two closings together, and then they are the same value too.
            for (var e : again.entrySet()) {
                Node key = new Node(e.getKey().symbol(), find(e.getKey().left()), find(e.getKey().right()));
                Integer before = nodes.putIfAbsent(key, find(e.getValue()));
                if (before != null && find(before) != find(e.getValue())) {
                    merge(before, e.getValue());
                    changed = true;
                }
            }
        }
    }

    /** What the tables of whole numbers say, if both are whole numbers. */
    private BigInteger table(Node n) {
        BigInteger a = wholes.get(find(n.left()));
        BigInteger b = wholes.get(find(n.right()));
        if (a == null || b == null) {
            return null;
        }
        return switch (n.symbol()) {
            case ADD -> a.add(b);
            case MUL -> a.multiply(b);
            case ACT_ADD -> a.multiply(b);
            case ACT_MUL -> a.signum() >= 0 && a.compareTo(BigInteger.valueOf(MAX_EXPONENT)) <= 0 ? b.pow(a.intValueExact()) : null;
        };
    }
}

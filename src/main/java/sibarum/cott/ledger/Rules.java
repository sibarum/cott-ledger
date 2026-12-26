package sibarum.cott.ledger;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * What sums of words that are all zero make together, as rules that replace the first product in each by the rest. It is {@link Basis} where
 * order matters.
 *
 * <p>Such rules can go on for ever, so finding them stops after so much work. Every rule found holds all the same. So two things that come to
 * the same are the same, and what makes {@code 1} zero cannot be, but where neither is found nothing follows.
 *
 * <p>Some words may be said not to be zero. Rules that make one of them zero cannot be either.
 */
final class Rules {

    /** More terms than this written down in finding rules, or longer words, and it stops. */
    private static final int MAX_STEPS = 20_000;
    private static final int MAX_WORD = 10;

    /** A letter that no ledger has, for what undoes something. */
    private static final int SPARE = Integer.MAX_VALUE;

    /** {@code lead} may be replaced by {@code rest}. */
    private record Rule(Words.Term lead, Words rest) {

        Words zero() {
            return new Words(Map.of(lead, Rational.ONE)).minus(rest);
        }
    }

    private final List<Words> from;
    private final List<Words> notZero;
    private final List<Rule> rules = new ArrayList<>();
    private boolean clashes;
    private int steps;

    Rules(Collection<Words> zero, Collection<Words> notZero) {
        this.from = List.copyOf(zero);
        this.notZero = List.copyOf(notZero);
        find();
        clashes |= this.notZero.stream().anyMatch(this::isZero);
    }

    private boolean isZero(Words w) {
        try {
            return reduce(w).isZero();
        } catch (Algebra.TooLarge e) {
            return false;
        }
    }

    /** Whether they make {@code 1} zero, or anything that was said not to be. */
    boolean clashes() {
        return clashes;
    }

    Rules with(Words... more) {
        List<Words> all = new ArrayList<>(from);
        all.addAll(List.of(more));
        return new Rules(all, notZero);
    }

    /** What the rules say of ordinary unknowns alone. */
    List<Poly> ordinary() {
        return rules.stream().map(Rule::zero).filter(Words::isOrdinary).map(Words::ordinary).toList();
    }

    Words reduce(Words w) {
        Words rest = w;
        Words out = Words.ZERO;
        int work = 0;
        while (!rest.isZero()) {
            Words.Term lead = rest.lead();
            Words first = new Words(Map.of(lead, rest.terms().get(lead)));
            rest = rest.minus(first);
            Words by = replaced(lead);
            if (by == null) {
                out = out.plus(first);
            } else {
                rest = rest.plus(by.scale(first.terms().get(lead)));
                work += by.terms().size() + rest.terms().size();
                if (work > MAX_STEPS) {
                    throw new Algebra.TooLarge("what the lines make together is too large to work out");
                }
            }
        }
        steps += work;
        return out;
    }

    /** What undoes {@code w} from either side, if the rules say what it is. */
    Optional<Words> reciprocal(Words w) {
        Words t = Words.letter(SPARE);
        Words out = undoing(w).reduce(t);
        return !out.letters().contains(SPARE) && reduce(out.times(w)).equals(Words.ONE) && reduce(w.times(out)).equals(Words.ONE)
                ? Optional.of(out) : Optional.empty();
    }

    /** Whether nothing can undo {@code w}. */
    boolean cannotBeUndone(Words w) {
        return undoing(w).clashes();
    }

    private Rules undoing(Words w) {
        Words t = Words.letter(SPARE);
        return with(t.times(w).minus(Words.ONE), w.times(t).minus(Words.ONE));
    }

    /** The term after one rule, or {@code null} if none fits it. */
    private Words replaced(Words.Term t) {
        for (Rule r : rules) {
            if (divides(r.lead().ordinary(), t.ordinary())) {
                int at = java.util.Collections.indexOfSubList(t.word(), r.lead().word());
                if (at >= 0) {
                    return around(t.word().subList(0, at), over(t.ordinary(), r.lead().ordinary()), r.rest(),
                            t.word().subList(at + r.lead().word().size(), t.word().size()));
                }
            }
        }
        return null;
    }

    private void find() {
        List<Words> todo = new ArrayList<>(from);
        try {
            while (!todo.isEmpty() && steps < MAX_STEPS) {
                Words next = null;
                for (Words w : todo) {
                    if (w.isZero() || next == null || Words.ORDER.compare(w.lead(), next.lead()) < 0) {
                        next = w;
                        if (w.isZero()) {
                            break;
                        }
                    }
                }
                todo.remove(next);
                steps++;
                next = reduce(next);
                if (next.isZero()) {
                    continue;
                }
                if (next.isNumber()) {
                    clashes = true;
                    return;
                }
                Words.Term lead = next.lead();
                Words zero = next.scale(Rational.ONE.over(next.terms().get(lead)));
                Rule rule = new Rule(lead, new Words(Map.of(lead, Rational.ONE)).minus(zero));
                // A rule whose product the new one also replaces is worked out again.
                for (Rule r : List.copyOf(rules)) {
                    if (divides(lead.ordinary(), r.lead().ordinary())
                            && java.util.Collections.indexOfSubList(r.lead().word(), lead.word()) >= 0) {
                        rules.remove(r);
                        todo.add(r.zero());
                    }
                }
                rules.add(rule);
                for (Rule r : rules) {
                    meet(rule, r, todo);
                    if (r != rule) {
                        meet(r, rule, todo);
                    }
                }
            }
        } catch (Algebra.TooLarge e) {
            // What was found so far still holds.
            steps = MAX_STEPS;
        }
    }

    /** Every word that ends as {@code a} does and starts as {@code b} does, or has {@code b} inside {@code a}, comes out in two ways. */
    private static void meet(Rule a, Rule b, List<Words> todo) {
        List<Integer> x = a.lead().word();
        List<Integer> y = b.lead().word();
        Map<Integer, Integer> all = new HashMap<>(a.lead().ordinary());
        b.lead().ordinary().forEach((v, n) -> all.merge(v, n, Math::max));
        Map<Integer, Integer> forA = over(all, a.lead().ordinary());
        Map<Integer, Integer> forB = over(all, b.lead().ordinary());
        for (int k = 1; k < Math.min(x.size(), y.size()); k++) {
            if (x.size() + y.size() - k <= MAX_WORD && x.subList(x.size() - k, x.size()).equals(y.subList(0, k))) {
                todo.add(around(List.of(), forA, a.rest(), y.subList(k, y.size()))
                        .minus(around(x.subList(0, x.size() - k), forB, b.rest(), List.of())));
            }
        }
        if (a != b && y.size() <= x.size()) {
            for (int at = 0; at + y.size() <= x.size(); at++) {
                if (x.subList(at, at + y.size()).equals(y)) {
                    todo.add(around(List.of(), forA, a.rest(), List.of())
                            .minus(around(x.subList(0, at), forB, b.rest(), x.subList(at + y.size(), x.size()))));
                    if (y.isEmpty()) {
                        return;
                    }
                }
            }
        }
    }

    private static Words around(List<Integer> before, Map<Integer, Integer> beside, Words w, List<Integer> after) {
        Words left = new Words(Map.of(new Words.Term(beside, List.copyOf(before)), Rational.ONE));
        return left.times(w).times(new Words(Map.of(new Words.Term(Map.of(), List.copyOf(after)), Rational.ONE)));
    }

    private static boolean divides(Map<Integer, Integer> a, Map<Integer, Integer> b) {
        return a.entrySet().stream().allMatch(e -> b.getOrDefault(e.getKey(), 0) >= e.getValue());
    }

    private static Map<Integer, Integer> over(Map<Integer, Integer> a, Map<Integer, Integer> b) {
        Map<Integer, Integer> out = new HashMap<>();
        a.forEach((v, n) -> {
            if (n > b.getOrDefault(v, 0)) {
                out.put(v, n - b.getOrDefault(v, 0));
            }
        });
        return Map.copyOf(out);
    }
}

package sibarum.cott.ledger;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * A sum of products in which order may matter, with fractions in front. Each product is a word of letters, whose order is kept, and beside it
 * ordinary unknowns, which go past anything.
 */
record Words(Map<Words.Term, Rational> terms) {

    record Term(Map<Integer, Integer> ordinary, List<Integer> word) {

        static final Term ONE = new Term(Map.of(), List.of());
    }

    static final Words ZERO = new Words(Map.of());
    static final Words ONE = new Words(Map.of(Term.ONE, Rational.ONE));

    /** Longer words first, then by their letters, and then by the ordinary unknowns. A younger letter comes before an older one. */
    static final Comparator<Term> ORDER = (x, y) -> {
        int c = x.word().size() - y.word().size();
        for (int k = 0; c == 0 && k < x.word().size(); k++) {
            c = x.word().get(k) - y.word().get(k);
        }
        if (c != 0 || x.ordinary().isEmpty() && y.ordinary().isEmpty()) {
            return c;
        }
        c = degree(x) - degree(y);
        TreeSet<Integer> all = new TreeSet<>(x.ordinary().keySet());
        all.addAll(y.ordinary().keySet());
        while (c == 0 && !all.isEmpty()) {
            int v = all.pollFirst();
            c = x.ordinary().getOrDefault(v, 0) - y.ordinary().getOrDefault(v, 0);
        }
        return c;
    };

    Words {
        if (terms.size() > Poly.MAX_TERMS) {
            throw new Algebra.TooLarge("it has more than " + Poly.MAX_TERMS + " terms");
        }
        terms = Map.copyOf(terms);
    }

    private static int degree(Term t) {
        int out = 0;
        for (int n : t.ordinary().values()) {
            out += n;
        }
        return out;
    }

    static Words of(Poly p) {
        Map<Term, Rational> out = new HashMap<>();
        p.terms().forEach((m, c) -> out.put(new Term(m, List.of()), c));
        return new Words(out);
    }

    static Words letter(int id) {
        return new Words(Map.of(new Term(Map.of(), List.of(id)), Rational.ONE));
    }

    boolean isZero() {
        return terms.isEmpty();
    }

    boolean isNumber() {
        return isZero() || terms.size() == 1 && terms.containsKey(Term.ONE);
    }

    /** Whether there is no letter in it, so that it is a polynomial in ordinary unknowns. */
    boolean isOrdinary() {
        return terms.keySet().stream().allMatch(t -> t.word().isEmpty());
    }

    Poly ordinary() {
        Map<Map<Integer, Integer>, Rational> out = new HashMap<>();
        terms.forEach((t, c) -> out.put(t.ordinary(), c));
        return new Poly(out);
    }

    TreeSet<Integer> letters() {
        TreeSet<Integer> out = new TreeSet<>();
        terms.keySet().forEach(t -> out.addAll(t.word()));
        return out;
    }

    TreeSet<Integer> unknowns() {
        TreeSet<Integer> out = new TreeSet<>();
        terms.keySet().forEach(t -> out.addAll(t.ordinary().keySet()));
        return out;
    }

    Words plus(Words o) {
        Map<Term, Rational> out = new HashMap<>(terms);
        o.terms.forEach((t, c) -> add(out, t, c));
        return new Words(out);
    }

    Words minus(Words o) {
        return plus(o.scale(Rational.of(-1)));
    }

    Words scale(Rational r) {
        return times(new Words(r.isZero() ? Map.of() : Map.of(Term.ONE, r)));
    }

    Words times(Words o) {
        Map<Term, Rational> out = new HashMap<>();
        for (var x : terms.entrySet()) {
            for (var y : o.terms.entrySet()) {
                add(out, join(x.getKey(), y.getKey()), x.getValue().times(y.getValue()));
            }
            if (out.size() > 2 * Poly.MAX_TERMS) {
                break;
            }
        }
        return new Words(out);
    }

    Term lead() {
        return terms.keySet().stream().max(ORDER).orElseThrow();
    }

    /** What is left with as much of {@code rows} taken away as goes into it. Each is under its greatest term. */
    Words reduced(Map<Term, Words> rows) {
        Words out = ZERO;
        Words rest = this;
        while (!rest.isZero()) {
            Term lead = rest.lead();
            Rational c = rest.terms().get(lead);
            Words row = rows.get(lead);
            if (row == null) {
                Words first = new Words(Map.of(lead, c));
                out = out.plus(first);
                rest = rest.minus(first);
            } else {
                rest = rest.minus(row.scale(c.over(row.terms().get(lead))));
            }
        }
        return out;
    }

    private static void add(Map<Term, Rational> to, Term t, Rational c) {
        Rational sum = to.getOrDefault(t, Rational.ZERO).plus(c);
        if (sum.isZero()) {
            to.remove(t);
        } else {
            to.put(t, sum);
        }
    }

    static Term join(Term a, Term b) {
        List<Integer> word = new ArrayList<>(a.word());
        word.addAll(b.word());
        return new Term(Poly.join(a.ordinary(), b.ordinary()), List.copyOf(word));
    }
}

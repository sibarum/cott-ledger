package sibarum.cott.ledger;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * A sum of products of sides, with fractions in front. A side is known only by its id. Each product is the sorted list
 * of its ids. One that is a side of a pair is never there twice, since {@link Algebra} replaces its square, and any other is
 * there fewer times than its degree.
 */
record Form(Map<List<Integer>, Rational> terms) {

    static final Form ZERO = new Form(Map.of());
    static final Form ONE = of(Rational.ONE);

    Form {
        for (Rational c : terms.values()) {
            if (c.isZero()) {
                terms = new java.util.HashMap<>(terms);
                terms.values().removeIf(Rational::isZero);
                break;
            }
        }
        terms = Map.copyOf(terms);
    }

    static Form of(Rational r) {
        return new Form(Map.of(List.of(), r));
    }

    static Form side(int id) {
        return new Form(Map.of(List.of(id), Rational.ONE));
    }

    Form plus(Form o) {
        Map<List<Integer>, Rational> sum = new java.util.HashMap<>(terms);
        o.terms.forEach((k, v) -> sum.merge(k, v, Rational::plus));
        return new Form(sum);
    }

    Form scale(Rational r) {
        Map<List<Integer>, Rational> out = new java.util.HashMap<>();
        terms.forEach((k, v) -> out.put(k, v.times(r)));
        return new Form(out);
    }

    Form negate() {
        return scale(Rational.of(-1));
    }

    Form minus(Form o) {
        return plus(o.negate());
    }

    boolean isZero() {
        return terms.isEmpty();
    }

    boolean isRational() {
        return terms.isEmpty() || terms.size() == 1 && terms.containsKey(List.<Integer>of());
    }

    Rational constant() {
        return terms.getOrDefault(List.of(), Rational.ZERO);
    }

    TreeSet<Integer> sides() {
        TreeSet<Integer> out = new TreeSet<>();
        terms.keySet().forEach(out::addAll);
        return out;
    }

    @Override
    public String toString() {
        if (isZero()) {
            return "0";
        }
        Map<String, Rational> sorted = new TreeMap<>();
        terms.forEach((k, v) -> sorted.put(k.stream().map(i -> "#" + i).collect(Collectors.joining("*")), v));
        return sorted.entrySet().stream().map(e -> e.getKey().isEmpty() ? e.getValue().toString()
                : e.getValue().equals(Rational.ONE) ? e.getKey() : e.getValue() + "*" + e.getKey())
                .collect(Collectors.joining(" + "));
    }
}

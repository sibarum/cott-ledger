package sibarum.cott.ledger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Coupled systems side by side. Order matters inside each, and everything in one commutes with everything in another. A
 * value is a sum of products, one part from each system: {@code 0} for nothing, {@code 1} for its {@code a}, {@code 2} for
 * its {@code b} and {@code 3} for {@code a * b}.
 */
record Beside(List<Coupled> systems) {

    record Value(Map<List<Integer>, Rational> terms) {

        Value {
            terms = Map.copyOf(terms.entrySet().stream().filter(e -> !e.getValue().isZero())
                    .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue)));
        }

        Value plus(Value o) {
            Map<List<Integer>, Rational> sum = new HashMap<>(terms);
            o.terms.forEach((k, v) -> sum.merge(k, v, Rational::plus));
            return new Value(sum);
        }

        Value scale(Rational by) {
            Map<List<Integer>, Rational> out = new HashMap<>();
            terms.forEach((k, v) -> out.put(k, v.times(by)));
            return new Value(out);
        }

        boolean isFraction() {
            return terms.keySet().stream().allMatch(k -> k.stream().allMatch(i -> i == 0));
        }

        /** The part that is a fraction. */
        Rational constant() {
            return terms.entrySet().stream().filter(e -> e.getKey().stream().allMatch(i -> i == 0))
                    .map(Map.Entry::getValue).findFirst().orElse(Rational.ZERO);
        }
    }

    Value fraction(Rational r) {
        return new Value(Map.of(Collections.nCopies(systems.size(), 0), r));
    }

    /** A value of one system, with nothing from the others. */
    Value in(int system, Coupled.Value v) {
        Map<List<Integer>, Rational> out = new HashMap<>();
        for (int part = 0; part < 4; part++) {
            List<Integer> key = new ArrayList<>(Collections.nCopies(systems.size(), 0));
            key.set(system, part);
            out.put(List.copyOf(key), part(v, part));
        }
        return new Value(out);
    }

    Value times(Value m, Value n) {
        Value out = new Value(Map.of());
        for (var x : m.terms.entrySet()) {
            for (var y : n.terms.entrySet()) {
                Value product = fraction(x.getValue().times(y.getValue()));
                for (int i = 0; i < systems.size(); i++) {
                    product = extend(product, i, systems.get(i).times(basis(x.getKey().get(i)), basis(y.getKey().get(i))));
                }
                out = out.plus(product);
            }
        }
        return out;
    }

    /** Multiplies by a value of a system that has nothing in {@code m} yet. */
    private static Value extend(Value m, int system, Coupled.Value v) {
        Map<List<Integer>, Rational> out = new HashMap<>();
        m.terms.forEach((k, r) -> {
            for (int part = 0; part < 4; part++) {
                List<Integer> key = new ArrayList<>(k);
                key.set(system, part);
                out.put(List.copyOf(key), r.times(part(v, part)));
            }
        });
        return new Value(out);
    }

    private static Rational part(Coupled.Value v, int part) {
        return switch (part) {
            case 0 -> v.w();
            case 1 -> v.x();
            case 2 -> v.y();
            default -> v.z();
        };
    }

    private static Coupled.Value basis(int part) {
        Rational[] r = {Rational.ZERO, Rational.ZERO, Rational.ZERO, Rational.ZERO};
        r[part] = Rational.ONE;
        return new Coupled.Value(r[0], r[1], r[2], r[3]);
    }
}

package sibarum.cott.ledger;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Whether something is a value or a function, and what a function takes. It is never typed, but found from how a name is used: in {@code g(h)}
 * {@code g} is a function, and takes whatever {@code h} is. What a function gives is always a value.
 *
 * <p>No shape can be inside itself. So nothing is ever given to itself, and since a function uses only those defined before it, writing one out
 * comes to an end.
 */
sealed interface Shape {

    record Value() implements Shape {}

    record Function(List<Shape> takes) implements Shape {}

    /** Not known yet. */
    final class Open implements Shape {
        private Shape is;
    }

    /** Something would have to take itself. */
    final class Endless extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    Shape VALUE = new Value();

    /** What is known of it by now. */
    default Shape found() {
        Shape out = this;
        while (out instanceof Open o && o.is != null) {
            out = o.is;
        }
        return out;
    }

    /** Makes two shapes one, and says whether they can be. If not, some of what is open may have been settled. */
    static boolean join(Shape a, Shape b) {
        Shape x = a.found();
        Shape y = b.found();
        if (x == y) {
            return true;
        }
        if (x instanceof Open o) {
            if (y.has(o)) {
                throw new Endless();
            }
            o.is = y;
            return true;
        }
        if (y instanceof Open) {
            return join(y, x);
        }
        if (!(x instanceof Function f) || !(y instanceof Function g)) {
            return x instanceof Value && y instanceof Value;
        }
        if (f.takes().size() != g.takes().size()) {
            return false;
        }
        for (int k = 0; k < f.takes().size(); k++) {
            if (!join(f.takes().get(k), g.takes().get(k))) {
                return false;
            }
        }
        return true;
    }

    private boolean has(Open o) {
        Shape s = found();
        return s == o || s instanceof Function f && f.takes().stream().anyMatch(t -> t.has(o));
    }

    /** The same shapes with nothing that is open shared with these, so that every use can settle it anew. */
    static List<Shape> copy(List<Shape> shapes) {
        Map<Shape, Shape> open = new HashMap<>();
        return shapes.stream().map(s -> s.copy(open)).toList();
    }

    private Shape copy(Map<Shape, Shape> open) {
        return switch (found()) {
            case Value v -> v;
            case Function f -> new Function(f.takes().stream().map(t -> t.copy(open)).toList());
            case Open o -> open.computeIfAbsent(o, _ -> new Open());
        };
    }

    /** As in {@code function(value, function(value))}. */
    default String text() {
        return switch (found()) {
            case Value _ -> "value";
            case Function f -> "function(" + String.join(", ", f.takes().stream().map(Shape::text).toList()) + ")";
            case Open _ -> "anything";
        };
    }
}

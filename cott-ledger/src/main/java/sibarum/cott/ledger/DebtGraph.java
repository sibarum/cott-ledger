package sibarum.cott.ledger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A graph of {@code +} and {@code *} that finds out for itself how debts move in it. Every place has a value, guessed or held.
 * A closing whose sides do not come to what they should has a <em>debt</em>: what they come to, less what they should.
 *
 * <p>Only a change at a place can change a debt, so <em>places are the links</em> and closings are what they join. What a change
 * at one side brings to a closing is that change times what the other side is now: 1 for {@code +}, and its value for {@code *}.
 * Where both sides of a {@code *} change, there is also a <em>corner</em>, one change times the other. At {@code +} there is none.
 *
 * <p>It stands apart from the {@link Ledger}. Values are fractions, and are handed in and out: nothing here is changed by asking.
 */
public final class DebtGraph {

    private record Closing(Op op, int a, int b, int to) {}

    /** What changes at the places bring to each closing: along the links, and in the corners. */
    public record Landing(List<Rational> links, List<Rational> corners) {}

    /**
     * One round: a change for each place, and what is then still at each closing. That is what was {@code stuck}, which no
     * change moves along these links, and the {@code corners} the round made.
     */
    public record Round(List<Rational> moves, List<Rational> stuck, List<Rational> corners) {}

    private final List<Boolean> held = new ArrayList<>();
    private final List<Closing> closings = new ArrayList<>();

    /** A place whose value may change. */
    public int place() {
        held.add(false);
        return held.size() - 1;
    }

    /** A place whose value is given. */
    public int held() {
        held.add(true);
        return held.size() - 1;
    }

    /** {@code a + b = to}. Returns the number of the closing. */
    public int plus(int a, int b, int to) {
        return close(Op.ADD, a, b, to);
    }

    /** {@code a * b = to}. */
    public int times(int a, int b, int to) {
        return close(Op.MUL, a, b, to);
    }

    private int close(Op op, int a, int b, int to) {
        for (int p : new int[] {a, b, to}) {
            if (p < 0 || p >= held.size()) {
                throw new IllegalArgumentException("no such place");
            }
        }
        closings.add(new Closing(op, a, b, to));
        return closings.size() - 1;
    }

    /** What every closing has to spare; below zero it is owed. */
    public List<Rational> debts(List<Rational> values) {
        check(values);
        List<Rational> out = new ArrayList<>();
        for (Closing c : closings) {
            Rational a = values.get(c.a());
            Rational b = values.get(c.b());
            out.add((c.op() == Op.ADD ? a.plus(b) : a.times(b)).minus(values.get(c.to())));
        }
        return out;
    }

    /** The values once every place has changed by so much. */
    public List<Rational> move(List<Rational> values, List<Rational> moves) {
        check(values);
        check(moves);
        List<Rational> out = new ArrayList<>();
        for (int p = 0; p < values.size(); p++) {
            out.add(values.get(p).plus(moves.get(p)));
        }
        return out;
    }

    /** What these changes, all at once, bring to every closing. */
    public Landing land(List<Rational> values, List<Rational> moves) {
        check(moves);
        List<Rational> corners = new ArrayList<>();
        for (Closing c : closings) {
            corners.add(c.op() == Op.ADD ? Rational.ZERO : moves.get(c.a()).times(moves.get(c.b())));
        }
        return new Landing(run(links(values), moves), corners);
    }

    /**
     * Passes the debts round once, downhill along the links as they are now. No other change of the places leaves less stuck,
     * and of those that leave as little it is the smallest. Held places stay.
     */
    public Round round(List<Rational> values) {
        List<List<Rational>> links = links(values);
        for (List<Rational> at : links) {
            for (int p = 0; p < at.size(); p++) {
                if (held.get(p)) {
                    at.set(p, Rational.ZERO);
                }
            }
        }
        // The change is links back from some height at each closing, and what it leaves stuck runs back to nothing.
        List<Rational> debts = debts(values);
        List<List<Rational>> back = turned(links, held.size());
        List<List<Rational>> rows = new ArrayList<>();
        List<List<Rational>> both = times(links, back);
        for (List<Rational> place : back) {
            List<Rational> row = run(both, place);
            row.add(dot(place, debts).negate());
            rows.add(row);
        }
        List<Rational> moves = run(back, solve(rows, closings.size()));
        List<Rational> brought = run(links, moves);
        List<Rational> stuck = new ArrayList<>();
        for (int c = 0; c < closings.size(); c++) {
            stuck.add(debts.get(c).plus(brought.get(c)));
        }
        return new Round(moves, stuck, land(values, moves).corners());
    }

    /** For each closing, what a change of 1 at each place brings to it. */
    public List<List<Rational>> links(List<Rational> values) {
        check(values);
        List<List<Rational>> out = new ArrayList<>();
        for (Closing c : closings) {
            List<Rational> at = new ArrayList<>(Collections.nCopies(held.size(), Rational.ZERO));
            add(at, c.a(), c.op() == Op.ADD ? Rational.ONE : values.get(c.b()));
            add(at, c.b(), c.op() == Op.ADD ? Rational.ONE : values.get(c.a()));
            add(at, c.to(), Rational.of(-1));
            out.add(at);
        }
        return out;
    }

    private static void add(List<Rational> to, int place, Rational amount) {
        to.set(place, to.get(place).plus(amount));
    }

    // ---- rows of fractions ----

    private static Rational dot(List<Rational> x, List<Rational> y) {
        Rational sum = Rational.ZERO;
        for (int i = 0; i < x.size(); i++) {
            sum = sum.plus(x.get(i).times(y.get(i)));
        }
        return sum;
    }

    private static List<Rational> run(List<List<Rational>> rows, List<Rational> by) {
        List<Rational> out = new ArrayList<>();
        for (List<Rational> row : rows) {
            out.add(dot(row, by));
        }
        return out;
    }

    private static List<List<Rational>> turned(List<List<Rational>> rows, int width) {
        List<List<Rational>> out = new ArrayList<>();
        for (int i = 0; i < width; i++) {
            List<Rational> row = new ArrayList<>();
            for (List<Rational> from : rows) {
                row.add(from.get(i));
            }
            out.add(row);
        }
        return out;
    }

    /** Rows of {@code x} times {@code y}. */
    private static List<List<Rational>> times(List<List<Rational>> x, List<List<Rational>> y) {
        List<List<Rational>> out = new ArrayList<>();
        for (List<Rational> row : x) {
            out.add(run(turned(y, x.size()), row));
        }
        return out;
    }

    /** Some answer to rows that do have one, each with what it comes to written last. */
    private static List<Rational> solve(List<List<Rational>> rows, int unknowns) {
        List<Rational> out = new ArrayList<>(Collections.nCopies(unknowns, Rational.ZERO));
        List<Integer> lead = new ArrayList<>();
        for (int c = 0; c < unknowns; c++) {
            int done = lead.size();
            int pivot = done;
            while (pivot < rows.size() && rows.get(pivot).get(c).isZero()) {
                pivot++;
            }
            if (pivot == rows.size()) {
                continue;
            }
            Collections.swap(rows, pivot, done);
            List<Rational> row = rows.get(done);
            Rational by = row.get(c);
            row.replaceAll(v -> v.over(by));
            for (int r = 0; r < rows.size(); r++) {
                Rational times = rows.get(r).get(c);
                if (r != done && !times.isZero()) {
                    for (int k = c; k <= unknowns; k++) {
                        rows.get(r).set(k, rows.get(r).get(k).minus(times.times(row.get(k))));
                    }
                }
            }
            lead.add(c);
        }
        for (int i = 0; i < lead.size(); i++) {
            out.set(lead.get(i), rows.get(i).get(unknowns));
        }
        return out;
    }

    private void check(List<Rational> amounts) {
        if (amounts.size() != held.size()) {
            throw new IllegalArgumentException("expected " + held.size() + " amounts, not " + amounts.size());
        }
    }
}

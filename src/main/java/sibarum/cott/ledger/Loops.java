package sibarum.cott.ledger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The reading of links by themselves. It never asks what the nodes come to: a link says how one direction stands to
 * another, and this asks whether the links agree round their loops.
 *
 * <p>A direction is an unreduced pair {@code q + p * unit}. The unit is a side of an opened pair, chosen by whoever
 * reads, and the other side gives every count the opposite sign. Turning is multiplication, and full turns are counted by
 * noting each time the starting direction is passed. That needs only signs, so there are no angles here.
 *
 * <p>A step goes the short way. Exactly half a turn has no short way, so both ways are left possible.
 */
public final class Loops {

    /** One link of a path, followed as written or backwards. */
    public record Move(int link, boolean forward) {}

    /** More links than this that turn by exactly half are reported as not settled. */
    static final int MAX_HALVES = 12;

    private static final Set<Boolean> EITHER = Set.of(true, false);

    /** {@code q + p * unit}. */
    private record Direction(Rational q, Rational p) {}

    /** A direction, and how often the start was passed on the way to it. */
    private record Place(Direction direction, int passes) {}

    private static final Place START = new Place(new Direction(Rational.ONE, Rational.ZERO), 0);

    private static final class NotSettled extends Exception {
        private static final long serialVersionUID = 1L;

        NotSettled(String why) {
            super(why);
        }
    }

    /** A step that no turning can make. */
    private static final class Impossible extends Exception {
        private static final long serialVersionUID = 1L;
    }

    private interface Question<T> {
        /** Null if the links contradict each other. {@code halves} says which way each half turn goes. */
        T answer(Map<Integer, Boolean> halves) throws NotSettled, Impossible;
    }

    private final Ledger ledger;
    private final int unit;
    private final Algebra algebra;

    /** {@code unit} is an entry that comes to a side of an opened pair with fractions for its sum and product. */
    public Loops(Ledger ledger, int unit) {
        this.ledger = ledger;
        this.unit = unit;
        this.algebra = new Algebra(ledger);
    }

    /** Follows moves with nothing between them. The moves of a loop end where they began. */
    public static List<Move> forward(int... links) {
        List<Move> out = new ArrayList<>();
        for (int link : links) {
            out.add(new Move(link, true));
        }
        return out;
    }

    /**
     * How many full turns a loop makes. Nothing fits if it does not come back to its direction, which is a contradiction
     * between its links. Any count but zero is a twist: every link is good, and the loop still does not undo itself.
     */
    public Answer<Integer> turns(List<Move> loop) {
        List<Ledger.Link> links = ledger.links();
        for (int i = 0; i < loop.size(); i++) {
            if (end(links, loop.get(i)) != start(links, loop.get((i + 1) % loop.size()))) {
                throw new IllegalArgumentException("the moves do not make a loop");
            }
        }
        return ask(Set.of(), loop.stream().map(Move::link).toList(), halves -> {
            Place at = START;
            for (Move m : loop) {
                at = move(at, m, halves);
            }
            return faces(at.direction(), START.direction()) ? at.passes() : null;
        });
    }

    /**
     * Whether every node can be labelled so that every link is met, when a label is a direction and a count of full turns
     * kept up to {@code sheets}. With one sheet only directions matter. With two the label is a choice of square root,
     * and with zero sheets the count is kept in full, as for a logarithm. Nothing fits if the directions alone
     * contradict each other.
     */
    public Answer<Boolean> fits(int sheets) {
        if (sheets < 0) {
            throw new IllegalArgumentException("sheets cannot be negative");
        }
        List<Ledger.Link> links = ledger.links();
        List<Integer> all = new ArrayList<>();
        for (int i = 0; i < links.size(); i++) {
            all.add(i);
        }
        return ask(EITHER, all, halves -> {
            Map<Integer, Place> places = place(links, halves);
            boolean fits = true;
            for (int i = 0; i < links.size(); i++) {
                Place reached = move(places.get(links.get(i).from()), new Move(i, true), halves);
                Place there = places.get(links.get(i).to());
                if (!faces(reached.direction(), there.direction())) {
                    return null;
                }
                int extra = reached.passes() - there.passes();
                fits &= sheets == 0 ? extra == 0 : extra % sheets == 0;
            }
            return fits;
        });
    }

    /** Gives each node the place found by the first path that reaches it. */
    private Map<Integer, Place> place(List<Ledger.Link> links, Map<Integer, Boolean> halves)
            throws NotSettled, Impossible {
        Map<Integer, Place> places = new HashMap<>();
        for (Ledger.Link first : links) {
            places.putIfAbsent(first.from(), START);
            for (boolean grew = true; grew;) {
                grew = false;
                for (int i = 0; i < links.size(); i++) {
                    Ledger.Link l = links.get(i);
                    if (places.containsKey(l.from()) != places.containsKey(l.to())) {
                        boolean forward = places.containsKey(l.from());
                        Place from = places.get(forward ? l.from() : l.to());
                        places.put(forward ? l.to() : l.from(), move(from, new Move(i, forward), halves));
                        grew = true;
                    }
                }
            }
        }
        return places;
    }

    /** Asks once for each way the half turns could go, all together, and keeps what is possible. */
    private <T> Answer<T> ask(Set<T> all, List<Integer> used, Question<T> question) {
        try {
            List<Integer> halves = new ArrayList<>();
            for (int link : new HashSet<>(used)) {
                Direction d = step(link);
                if (d.p().isZero() && d.q().signum() < 0) {
                    halves.add(link);
                }
            }
            if (halves.size() > MAX_HALVES) {
                throw new NotSettled(halves.size() + " half turns in one question; the limit is " + MAX_HALVES);
            }
            Set<T> possible = new HashSet<>();
            for (int bits = 0; bits < 1 << halves.size(); bits++) {
                Map<Integer, Boolean> ways = new HashMap<>();
                for (int i = 0; i < halves.size(); i++) {
                    ways.put(halves.get(i), (bits >> i & 1) == 1);
                }
                T answer = question.answer(ways);
                if (answer != null) {
                    possible.add(answer);
                }
            }
            return Answer.of(possible);
        } catch (Impossible e) {
            return Answer.of(Set.of());
        } catch (NotSettled | Algebra.TooLarge e) {
            return Answer.unsettled(all, e.getMessage());
        }
    }

    // ---- turning ----

    private Place move(Place at, Move m, Map<Integer, Boolean> halves) throws NotSettled, Impossible {
        Direction by = step(m.link());
        if (!m.forward()) {
            by = mirror(by);
        }
        Direction to = times(at.direction(), by);
        Boolean ahead = halves.get(m.link());
        int passed = ahead == null ? passed(at.direction(), to) : passedHalf(at.direction(), ahead == m.forward());
        return new Place(to, at.passes() + passed);
    }

    /** Whether the short way from {@code x} to {@code y} passes the start, and which way. */
    private static int passed(Direction x, Direction y) {
        int ahead = x.q().times(y.p()).minus(x.p().times(y.q())).signum();
        if (x.p().signum() < 0 && y.p().signum() >= 0 && ahead > 0) {
            return 1;
        }
        return x.p().signum() >= 0 && y.p().signum() < 0 && ahead < 0 ? -1 : 0;
    }

    /** The same for exactly half a turn. */
    private static int passedHalf(Direction x, boolean forward) {
        boolean firstHalf = x.p().signum() > 0 || x.p().isZero() && x.q().signum() > 0;
        return forward ? (firstHalf ? 0 : 1) : (firstHalf ? -1 : 0);
    }

    private static boolean faces(Direction x, Direction y) {
        return x.q().times(y.p()).equals(x.p().times(y.q())) && x.q().signum() == y.q().signum()
                && x.p().signum() == y.p().signum();
    }

    // The unit satisfies unit * unit = sum * unit - product, whatever pair it came from.

    private record Rule(Rational sum, Rational product) {}

    private Direction times(Direction a, Direction b) throws NotSettled {
        Rule r = rule();
        Rational square = a.p().times(b.p());
        return new Direction(a.q().times(b.q()).minus(square.times(r.product())),
                a.q().times(b.p()).plus(a.p().times(b.q())).plus(square.times(r.sum())));
    }

    /** The other side in place of the unit. It turns back by as much, at some size. */
    private Direction mirror(Direction a) throws NotSettled {
        return new Direction(a.q().plus(a.p().times(rule().sum())), a.p().negate());
    }

    private Rule rule() throws NotSettled {
        Form u = exact(unit);
        Form square = algebra.times(u, u);
        int side = side();
        Rational sum = coefficient(square, side).over(coefficient(u, side));
        Form rest = square.minus(u.scale(sum));
        if (!rest.isRational()) {
            throw new NotSettled("the unit's pair does not have fractions for its sum and product");
        }
        return new Rule(sum, rest.constant().negate());
    }

    private int side() throws NotSettled {
        Form u = exact(unit);
        if (u.sides().size() != 1) {
            throw new NotSettled("the unit has to rest on exactly one pair");
        }
        return u.sides().first();
    }

    private Direction step(int link) throws NotSettled, Impossible {
        Form f = exact(ledger.links().get(link).step());
        Form u = exact(unit);
        int side = side();
        Rational p = coefficient(f, side).over(coefficient(u, side));
        Form rest = f.minus(u.scale(p));
        if (!rest.isRational()) {
            throw new NotSettled("a step rests on some other pair than the unit's");
        }
        Direction d = new Direction(rest.constant(), p);
        if (d.q().isZero() && d.p().isZero()) {
            throw new Impossible();
        }
        Rule r = rule();
        boolean comesRound = r.sum().times(r.sum()).compareTo(Rational.of(4).times(r.product())) < 0;
        if (!comesRound) {
            Rational size = times(d, mirror(d)).q();
            Rational both = d.q().plus(mirror(d).q());
            if (size.signum() <= 0 || both.signum() <= 0) {
                throw new NotSettled("this pair never comes round, and a step leaves the side it can reach");
            }
        }
        return d;
    }

    private static Rational coefficient(Form f, int side) {
        return f.terms().getOrDefault(List.of(side), Rational.ZERO);
    }

    private Form exact(int id) throws NotSettled {
        return switch (algebra.meaning(id)) {
            case Meaning.Exact e -> e.form();
            case Meaning.Nothing _ -> throw new NotSettled("nothing fits #" + id);
            case Meaning.Anything _ -> throw new NotSettled("#" + id + " could be anything");
            case Meaning.Unsettled u -> throw new NotSettled(u.why());
        };
    }

    private static int start(List<Ledger.Link> links, Move m) {
        return m.forward() ? links.get(m.link()).from() : links.get(m.link()).to();
    }

    private static int end(List<Ledger.Link> links, Move m) {
        return m.forward() ? links.get(m.link()).to() : links.get(m.link()).from();
    }
}

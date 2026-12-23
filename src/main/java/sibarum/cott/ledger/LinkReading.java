package sibarum.cott.ledger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What every reading of links does: follow them round loops, and try each way that is still open. {@code P} is a place,
 * which is a direction with whatever is kept of the way to it.
 */
abstract class LinkReading<P> {

    /** More undecided steps than this in one question are reported as not settled. */
    static final int MAX_UNDECIDED = 12;

    static final class NotSettled extends Exception {
        private static final long serialVersionUID = 1L;

        NotSettled(String why) {
            super(why);
        }
    }

    /** A step that no turning can make. */
    static final class Impossible extends Exception {
        private static final long serialVersionUID = 1L;
    }

    interface Question<T> {
        /** Null if the links contradict each other. {@code ways} says which way each undecided step goes. */
        T answer(Map<Integer, Boolean> ways) throws NotSettled, Impossible;
    }

    final Ledger ledger;

    LinkReading(Ledger ledger) {
        this.ledger = ledger;
    }

    abstract P start();

    /** Whether the step is exactly half a turn, which has no short way. */
    abstract boolean undecided(int step) throws NotSettled, Impossible;

    /** {@code way} is null unless the step is undecided. Going back undoes going forward. */
    abstract P turn(P at, int step, boolean forward, Boolean way) throws NotSettled, Impossible;

    /** Whether two places have the same direction, whatever else they keep. */
    abstract boolean meet(P x, P y) throws NotSettled;

    final P move(P at, Loops.Move m, Map<Integer, Boolean> ways) throws NotSettled, Impossible {
        int step = ledger.links().get(m.link()).step();
        return turn(at, step, m.forward(), ways.get(step));
    }

    /** Where a loop ends, or null if it does not come back to its direction. */
    final P round(List<Loops.Move> loop, Map<Integer, Boolean> ways) throws NotSettled, Impossible {
        P at = start();
        for (Loops.Move m : loop) {
            at = move(at, m, ways);
        }
        return meet(at, start()) ? at : null;
    }

    static List<Integer> linksOf(Ledger ledger, List<Loops.Move> loop) {
        List<Ledger.Link> links = ledger.links();
        for (int i = 0; i < loop.size(); i++) {
            Loops.Move here = loop.get(i);
            Loops.Move next = loop.get((i + 1) % loop.size());
            Ledger.Link a = links.get(here.link());
            Ledger.Link b = links.get(next.link());
            if ((here.forward() ? a.to() : a.from()) != (next.forward() ? b.from() : b.to())) {
                throw new IllegalArgumentException("the moves do not make a loop");
            }
        }
        return loop.stream().map(Loops.Move::link).toList();
    }

    final List<Integer> allLinks() {
        List<Integer> all = new ArrayList<>();
        for (int i = 0; i < ledger.links().size(); i++) {
            all.add(i);
        }
        return all;
    }

    interface Same<P> {
        boolean test(P reached, P there) throws NotSettled;
    }

    /** Whether places can be given to all nodes so that every link arrives at the same one. Null for a contradiction. */
    final Boolean label(Map<Integer, Boolean> ways, Same<P> same) throws NotSettled, Impossible {
        List<Ledger.Link> links = ledger.links();
        Map<Integer, P> places = place(links, ways);
        boolean fits = true;
        for (int i = 0; i < links.size(); i++) {
            P reached = move(places.get(links.get(i).from()), new Loops.Move(i, true), ways);
            P there = places.get(links.get(i).to());
            if (!meet(reached, there)) {
                return null;
            }
            fits &= same.test(reached, there);
        }
        return fits;
    }

    /** Gives each node the place found by the first path that reaches it. */
    private Map<Integer, P> place(List<Ledger.Link> links, Map<Integer, Boolean> ways) throws NotSettled, Impossible {
        Map<Integer, P> places = new HashMap<>();
        for (Ledger.Link first : links) {
            places.putIfAbsent(first.from(), start());
            for (boolean grew = true; grew;) {
                grew = false;
                for (int i = 0; i < links.size(); i++) {
                    Ledger.Link l = links.get(i);
                    if (places.containsKey(l.from()) != places.containsKey(l.to())) {
                        boolean forward = places.containsKey(l.from());
                        P from = places.get(forward ? l.from() : l.to());
                        places.put(forward ? l.to() : l.from(), move(from, new Loops.Move(i, forward), ways));
                        grew = true;
                    }
                }
            }
        }
        return places;
    }

    /**
     * Asks once for each way the undecided steps could go, all together, and keeps what is possible. A step is an entry, so
     * links that share it go the same way.
     */
    final <T> Answer<T> ask(Set<T> all, List<Integer> used, Question<T> question) {
        try {
            List<Integer> undecided = new ArrayList<>();
            for (int step : new HashSet<>(used.stream().map(i -> ledger.links().get(i).step()).toList())) {
                if (undecided(step)) {
                    undecided.add(step);
                }
            }
            if (undecided.size() > MAX_UNDECIDED) {
                throw new NotSettled(undecided.size() + " half turns in one question; the limit is " + MAX_UNDECIDED);
            }
            Set<T> possible = new HashSet<>();
            for (int bits = 0; bits < 1 << undecided.size(); bits++) {
                Map<Integer, Boolean> ways = new HashMap<>();
                for (int i = 0; i < undecided.size(); i++) {
                    ways.put(undecided.get(i), (bits >> i & 1) == 1);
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

    static Rational fraction(Algebra algebra, int id) throws NotSettled {
        Form f = exact(algebra, id);
        if (!f.isRational()) {
            throw new NotSettled("#" + id + " is not a fraction");
        }
        return f.constant();
    }

    static Form exact(Algebra algebra, int id) throws NotSettled {
        return switch (algebra.meaning(id)) {
            case Meaning.Exact e -> e.form();
            case Meaning.Nothing _ -> throw new NotSettled("nothing fits #" + id);
            case Meaning.Anything _ -> throw new NotSettled("#" + id + " could be anything");
            case Meaning.Unsettled u -> throw new NotSettled(u.why());
        };
    }
}

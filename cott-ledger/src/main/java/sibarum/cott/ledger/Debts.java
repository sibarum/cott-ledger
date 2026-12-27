package sibarum.cott.ledger;

import java.math.BigInteger;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.List;

/**
 * What nodes are owed or have to spare, and how it moves along links. A plain link delivers what was sent, and any other
 * delivers it times some fraction: -1 for one that flips. It stands apart from the {@link Ledger}.
 *
 * <p>A flow is an amount on every link, counted along the link as written. A flow <em>settles</em> as far as it runs
 * downhill, from higher nodes to lower ones by as much as they differ (the lower one first taken times what the link
 * multiplies by). What is left <em>circles</em>: it leaves every node as it found it. Every flow is one of each in exactly
 * one way. All of it is fractions.
 *
 * <p>A flow is the record of a move, and {@link #after} with {@link #back} undoes it. What a flow cannot hold is how often
 * something went round, so a {@link Parcel} counts that.
 */
public final class Debts {

    /** What enters one end leaves the other times {@code by}, which is never 0. */
    private record Link(int from, int to, Rational by) {}

    /** A flow taken apart: {@code flow = downhill + circling}, with the heights the first runs down. */
    public record Split(List<Rational> heights, List<Rational> downhill, List<Rational> circling) {}

    /** What becomes of what the nodes have to spare: the flow that moves it, and what is still at each node. */
    public record Settled(List<Rational> flow, List<Rational> left) {}

    /** An amount and how many times it has been round. Round a loop that flips, the amount tells only odd from even. */
    public record Parcel(Rational amount, BigInteger rounds) {}

    /**
     * The connected parts. {@code first} is the first node of each node's part, and {@code by} the link that joins a node to
     * one earlier in {@code order}, or -1. {@code worth} says what 1 at each node counts for, so that no link before
     * it in the walk changes the total. {@code odd} is, for a first node, a link that does change it, or -1. Then its part has a loop
     * that multiplies by something other than 1: it comes home changed.
     */
    private record Parts(int[] first, int[] by, Rational[] worth, int[] odd, List<Integer> order) {
        boolean changes(int node) {
            return odd[first[node]] >= 0;
        }
    }

    private final int nodes;
    private final List<Link> links = new ArrayList<>();

    public Debts(int nodes) {
        this.nodes = nodes;
    }

    /** The number of the new link. It may lead back to where it starts. */
    public int link(int from, int to) {
        return scale(from, to, Rational.ONE);
    }

    /** The same, for a link that delivers the opposite of what was sent. */
    public int flip(int from, int to) {
        return scale(from, to, Rational.of(-1));
    }

    /** The same, for a link that delivers what was sent times {@code by}. By 0 would forget it, and is refused. */
    public int scale(int from, int to, Rational by) {
        if (by.isZero()) {
            throw new IllegalArgumentException("a link cannot multiply by 0");
        }
        if (from < 0 || from >= nodes || to < 0 || to >= nodes) {
            throw new IllegalArgumentException("no such node");
        }
        links.add(new Link(from, to, by));
        return links.size() - 1;
    }

    /** What each node has to spare (below zero: is owed) once the flow has run. */
    public List<Rational> after(List<Rational> spare, List<Rational> flow) {
        check(spare, nodes);
        check(flow, links.size());
        List<Rational> out = new ArrayList<>(spare);
        for (int i = 0; i < links.size(); i++) {
            run(out, i, flow.get(i));
        }
        return out;
    }

    private void run(List<Rational> at, int link, Rational amount) {
        Link l = links.get(link);
        at.set(l.from(), at.get(l.from()).minus(amount));
        at.set(l.to(), at.get(l.to()).plus(l.by().times(amount)));
    }

    /** The same flow the other way. */
    public static List<Rational> back(List<Rational> flow) {
        return flow.stream().map(Rational::negate).toList();
    }

    /** What settles in a flow, and what circles. */
    public Split split(List<Rational> flow) {
        List<Rational> heights = heights(after(nothing(nodes), back(flow)));
        List<Rational> downhill = downhill(heights);
        List<Rational> circling = new ArrayList<>();
        for (int i = 0; i < links.size(); i++) {
            circling.add(flow.get(i).minus(downhill.get(i)));
        }
        return new Split(heights, downhill, circling);
    }

    /**
     * Evens out what the nodes have to spare, all downhill. In a connected part with a loop that comes home changed,
     * nothing is ever left. In any other the total cannot change (each node counted at its worth), and what is left at each node
     * is a share of it in proportion to that worth.
     */
    public Settled settle(List<Rational> spare) {
        check(spare, nodes);
        Parts parts = parts();
        List<Rational> total = nothing(nodes);
        List<Rational> size = nothing(nodes);
        for (int n = 0; n < nodes; n++) {
            int first = parts.first()[n];
            total.set(first, total.get(first).plus(parts.worth()[n].times(spare.get(n))));
            size.set(first, size.get(first).plus(parts.worth()[n].times(parts.worth()[n])));
        }
        List<Rational> left = new ArrayList<>();
        List<Rational> moving = new ArrayList<>();
        for (int n = 0; n < nodes; n++) {
            int first = parts.first()[n];
            left.add(parts.changes(n) ? Rational.ZERO : parts.worth()[n].times(total.get(first)).over(size.get(first)));
            moving.add(spare.get(n).minus(left.get(n)));
        }
        return new Settled(downhill(heights(moving)), left);
    }

    /**
     * Settles in whole amounts, never dividing one, and not always downhill. What is left is at the first node of each
     * connected part. With a loop that flips it is 0 or 1: a whole amount through a flipping link changes the total by twice as
     * much, so odd stays odd. Only for links that are plain or flip.
     */
    public Settled settleWhole(List<Rational> spare) {
        check(spare, nodes);
        if (!spare.stream().allMatch(s -> s.den().equals(BigInteger.ONE))) {
            throw new IllegalArgumentException("only whole amounts");
        }
        if (!links.stream().allMatch(l -> l.by().abs().equals(Rational.ONE))) {
            throw new IllegalArgumentException("only links that are plain or flip");
        }
        List<Rational> flow = nothing(links.size());
        gather(spare, flow);
        Parts parts = parts();
        for (int n = 0; n < nodes; n++) {
            if (parts.first()[n] != n || !parts.changes(n)) {
                continue;
            }
            // Once round a loop that flips changes what is here by 2.
            List<Rational> round = nothing(links.size());
            round.set(parts.odd()[n], Rational.ONE);
            gather(after(nothing(nodes), round), round);
            int turn = after(nothing(nodes), round).get(n).signum();
            Rational pairs = new Rational(after(spare, flow).get(n).num().shiftRight(1), BigInteger.ONE);
            for (int i = 0; i < links.size(); i++) {
                flow.set(i, flow.get(i).minus(round.get(i).times(pairs).times(Rational.of(turn))));
            }
        }
        return new Settled(flow, after(spare, flow));
    }

    /** Adds to the flow what brings all of this to the first node of each connected part. */
    private void gather(List<Rational> spare, List<Rational> flow) {
        Parts parts = parts();
        List<Rational> at = new ArrayList<>(spare);
        for (int n : parts.order().reversed()) {
            int by = parts.by()[n];
            if (by >= 0) {
                Link l = links.get(by);
                Rational amount = l.from() == n ? at.get(n) : at.get(n).negate().over(l.by());
                run(at, by, amount);
                flow.set(by, flow.get(by).plus(amount));
            }
        }
    }

    /**
     * Takes a parcel round a loop, whole, so many times; below zero is backwards. The parcel keeps the count because a flow
     * does not: round once, and round again as the opposite, is a flow of nothing.
     */
    public Parcel carry(List<Loops.Move> loop, Parcel parcel, int rounds) {
        if (loop.isEmpty()) {
            throw new IllegalArgumentException("no links");
        }
        Rational by = Rational.ONE;
        int start = start(loop.getFirst());
        int at = start;
        for (Loops.Move move : loop) {
            if (start(move) != at) {
                throw new IllegalArgumentException("the links do not join up");
            }
            Link l = links.get(move.link());
            at = move.forward() ? l.to() : l.from();
            by = move.forward() ? by.times(l.by()) : by.over(l.by());
        }
        if (at != start) {
            throw new IllegalArgumentException("not a loop");
        }
        Rational amount = parcel.amount();
        for (int i = 0; i < Math.abs(rounds); i++) {
            amount = rounds > 0 ? amount.times(by) : amount.over(by);
        }
        return new Parcel(amount, parcel.rounds().add(BigInteger.valueOf(rounds)));
    }

    private int start(Loops.Move move) {
        Link l = links.get(move.link());
        return move.forward() ? l.from() : l.to();
    }

    /**
     * One step in which every node looks only at its neighbours: a link carries a share of how far downhill it runs.
     * The share is small enough that repeating this always settles what can settle: every end of a link at a node counts the
     * square of what that end multiplies by, and the share is one over one more than the most at any node.
     */
    public List<Rational> step(List<Rational> spare) {
        check(spare, nodes);
        List<Rational> ends = nothing(nodes);
        for (Link l : links) {
            ends.set(l.from(), ends.get(l.from()).plus(Rational.ONE));
            ends.set(l.to(), ends.get(l.to()).plus(l.by().times(l.by())));
        }
        Rational share = Rational.ONE.over(ends.stream().max(Rational::compareTo).orElse(Rational.ZERO).plus(Rational.ONE));
        return downhill(spare).stream().map(share::times).toList();
    }

    private List<Rational> downhill(List<Rational> heights) {
        List<Rational> out = new ArrayList<>();
        for (Link l : links) {
            out.add(heights.get(l.from()).minus(l.by().times(heights.get(l.to()))));
        }
        return out;
    }

    /**
     * Heights from which exactly this much runs out of each node. In a connected part with no loop that comes home changed, the first
     * node is at 0, and the amounts have to be ones that can settle.
     */
    private List<Rational> heights(List<Rational> leaves) {
        Rational[][] rows = new Rational[nodes][nodes + 1];
        for (int n = 0; n < nodes; n++) {
            Arrays.fill(rows[n], Rational.ZERO);
            rows[n][nodes] = leaves.get(n);
        }
        for (Link l : links) {
            Rational across = l.by().negate();
            rows[l.from()][l.from()] = rows[l.from()][l.from()].plus(Rational.ONE);
            rows[l.to()][l.to()] = rows[l.to()][l.to()].plus(l.by().times(l.by()));
            rows[l.from()][l.to()] = rows[l.from()][l.to()].plus(across);
            rows[l.to()][l.from()] = rows[l.to()][l.from()].plus(across);
        }
        Parts parts = parts();
        for (int n = 0; n < nodes; n++) {
            if (parts.first()[n] == n && !parts.changes(n)) {
                Arrays.fill(rows[n], Rational.ZERO);
                rows[n][n] = Rational.ONE;
            }
        }
        for (int c = 0; c < nodes; c++) {
            int pivot = c;
            while (rows[pivot][c].isZero()) {
                pivot++;
            }
            Rational[] row = rows[pivot];
            rows[pivot] = rows[c];
            rows[c] = row;
            Rational by = row[c];
            for (int k = c; k <= nodes; k++) {
                row[k] = row[k].over(by);
            }
            for (int r = 0; r < nodes; r++) {
                Rational times = rows[r][c];
                if (r != c && !times.isZero()) {
                    for (int k = c; k <= nodes; k++) {
                        rows[r][k] = rows[r][k].minus(times.times(row[k]));
                    }
                }
            }
        }
        List<Rational> out = new ArrayList<>();
        for (Rational[] row : rows) {
            out.add(row[nodes]);
        }
        return out;
    }

    private Parts parts() {
        int[] first = new int[nodes];
        int[] by = new int[nodes];
        Rational[] worth = new Rational[nodes];
        int[] odd = new int[nodes];
        Arrays.fill(first, -1);
        Arrays.fill(by, -1);
        Arrays.fill(odd, -1);
        List<Integer> order = new ArrayList<>();
        for (int start = 0; start < nodes; start++) {
            if (first[start] >= 0) {
                continue;
            }
            first[start] = start;
            worth[start] = Rational.ONE;
            Deque<Integer> next = new ArrayDeque<>(List.of(start));
            while (!next.isEmpty()) {
                int n = next.remove();
                order.add(n);
                for (int i = 0; i < links.size(); i++) {
                    Link l = links.get(i);
                    if (l.from() != n && l.to() != n) {
                        continue;
                    }
                    int other = l.from() == n ? l.to() : l.from();
                    Rational there = l.from() == n ? worth[n].over(l.by()) : worth[n].times(l.by());
                    if (first[other] < 0) {
                        first[other] = start;
                        by[other] = i;
                        worth[other] = there;
                        next.add(other);
                    } else if (!worth[other].equals(there)) {
                        odd[start] = i;
                    }
                }
            }
        }
        return new Parts(first, by, worth, odd, order);
    }

    private static List<Rational> nothing(int size) {
        return new ArrayList<>(Collections.nCopies(size, Rational.ZERO));
    }

    private static void check(List<Rational> amounts, int size) {
        if (amounts.size() != size) {
            throw new IllegalArgumentException("expected " + size + " amounts, not " + amounts.size());
        }
    }
}

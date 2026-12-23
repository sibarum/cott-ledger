package sibarum.cott.ledger;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * What nodes are owed or have to spare, and how it moves along plain links. It stands apart from the {@link Ledger}: a link
 * here neither turns a sign nor scales anything.
 *
 * <p>A flow is an amount on every link, counted along the link as written. A flow <em>settles</em> as far as it runs
 * downhill, from higher nodes to lower ones by as much as they differ. What is left <em>circles</em>: it leaves every node
 * as it found it. Every flow is one of each in exactly one way. All of it is fractions.
 *
 * <p>Nothing is forgotten. A flow is the record of a move, and {@link #after} with {@link #back} undoes it.
 */
public final class Debts {

    private record Link(int from, int to) {}

    /** A flow taken apart: {@code flow = downhill + circling}, with the heights the first runs down. */
    public record Split(List<Rational> heights, List<Rational> downhill, List<Rational> circling) {}

    /**
     * What becomes of what the nodes have to spare: the flow that evens it out, and what is still at each node. That is
     * nothing when the spares of a connected part total nothing, and otherwise an even share, which no flow can move away.
     */
    public record Settled(List<Rational> flow, List<Rational> left) {}

    private final int nodes;
    private final List<Link> links = new ArrayList<>();

    public Debts(int nodes) {
        this.nodes = nodes;
    }

    /** The number of the new link. It may lead back to where it starts. */
    public int link(int from, int to) {
        if (from < 0 || from >= nodes || to < 0 || to >= nodes) {
            throw new IllegalArgumentException("no such node");
        }
        links.add(new Link(from, to));
        return links.size() - 1;
    }

    /** What each node has to spare (below zero: is owed) once the flow has run. */
    public List<Rational> after(List<Rational> spare, List<Rational> flow) {
        check(spare, nodes);
        check(flow, links.size());
        List<Rational> out = new ArrayList<>(spare);
        for (int i = 0; i < links.size(); i++) {
            Link l = links.get(i);
            out.set(l.from(), out.get(l.from()).minus(flow.get(i)));
            out.set(l.to(), out.get(l.to()).plus(flow.get(i)));
        }
        return out;
    }

    /** The same flow the other way. */
    public static List<Rational> back(List<Rational> flow) {
        return flow.stream().map(Rational::negate).toList();
    }

    /** What settles in a flow, and what circles. */
    public Split split(List<Rational> flow) {
        check(flow, links.size());
        List<Rational> leaves = after(nothing(nodes), back(flow));
        List<Rational> heights = heights(leaves);
        List<Rational> downhill = downhill(heights);
        List<Rational> circling = new ArrayList<>();
        for (int i = 0; i < links.size(); i++) {
            circling.add(flow.get(i).minus(downhill.get(i)));
        }
        return new Split(heights, downhill, circling);
    }

    /** Evens out what the nodes have to spare, all downhill. */
    public Settled settle(List<Rational> spare) {
        check(spare, nodes);
        int[] part = parts();
        List<Rational> left = nothing(nodes);
        for (int p = 0; p < nodes; p++) {
            Rational total = Rational.ZERO;
            int size = 0;
            for (int n = 0; n < nodes; n++) {
                if (part[n] == p) {
                    total = total.plus(spare.get(n));
                    size++;
                }
            }
            for (int n = 0; n < nodes; n++) {
                if (part[n] == p) {
                    left.set(n, total.over(Rational.of(size)));
                }
            }
        }
        List<Rational> moving = new ArrayList<>();
        for (int n = 0; n < nodes; n++) {
            moving.add(spare.get(n).minus(left.get(n)));
        }
        return new Settled(downhill(heights(moving)), left);
    }

    /**
     * One step in which every node looks only at its neighbours: a link carries a share of the difference between its ends.
     * The share is one over one more than the most links at any node, small enough that repeating it always evens out.
     */
    public List<Rational> step(List<Rational> spare) {
        check(spare, nodes);
        int[] ends = new int[nodes];
        for (Link l : links) {
            ends[l.from()]++;
            ends[l.to()]++;
        }
        Rational share = Rational.ONE.over(Rational.of(Arrays.stream(ends).max().orElse(0) + 1));
        return downhill(spare).stream().map(share::times).toList();
    }

    private List<Rational> downhill(List<Rational> heights) {
        List<Rational> out = new ArrayList<>();
        for (Link l : links) {
            out.add(heights.get(l.from()).minus(heights.get(l.to())));
        }
        return out;
    }

    /**
     * Heights from which exactly this much runs out of each node. The first node of each connected part is at 0, and the
     * amounts of each part have to total nothing.
     */
    private List<Rational> heights(List<Rational> leaves) {
        Rational[][] rows = new Rational[nodes][nodes + 1];
        for (int n = 0; n < nodes; n++) {
            Arrays.fill(rows[n], Rational.ZERO);
            rows[n][nodes] = leaves.get(n);
        }
        for (Link l : links) {
            if (l.from() != l.to()) {
                rows[l.from()][l.from()] = rows[l.from()][l.from()].plus(Rational.ONE);
                rows[l.to()][l.to()] = rows[l.to()][l.to()].plus(Rational.ONE);
                rows[l.from()][l.to()] = rows[l.from()][l.to()].minus(Rational.ONE);
                rows[l.to()][l.from()] = rows[l.to()][l.from()].minus(Rational.ONE);
            }
        }
        int[] part = parts();
        for (int n = 0; n < nodes; n++) {
            if (part[n] == n) {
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

    /** For each node, the first node it is connected to. */
    private int[] parts() {
        int[] part = new int[nodes];
        Arrays.setAll(part, n -> n);
        for (Link l : links) {
            int keep = Math.min(part[l.from()], part[l.to()]);
            int drop = Math.max(part[l.from()], part[l.to()]);
            for (int n = 0; n < nodes; n++) {
                if (part[n] == drop) {
                    part[n] = keep;
                }
            }
        }
        return part;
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

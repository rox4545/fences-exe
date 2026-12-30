import java.util.PriorityQueue;

/** B&B-2 : best-first Branch-and-Bound with a priority queue on the lower bound.
 *  The bound also estimates the cost of joining separate paths. */
public class BB2 extends Solver {
    static final int MAX_OPEN = 200000;

    private static class Node {
        byte[] state;
        int bound, depth, seq;
        Engine.Decision stack;
    }

    private int best, seq;
    private PriorityQueue<Node> open;

    private void record(Engine s) {
        int n = 0;
        for (byte v : s.state) if (v == Board.SELECTED) n++;
        if (n < best) {
            best = n;
            s.incumbent = s.state.clone();
            s.log("INCUMBENT", "best", best, "msg", "new best solution: " + n + " edges");
        }
    }

    private void enqueue(Engine s) {
        Engine.Bound lb = s.lowerBound(true);
        if (lb.value >= best) {
            s.metrics.prunes++;
            if (s.tracing) s.log("PRUNE", "bound", lb.value, "best", best, "msg", "bound " + lb.value + " ≥ best " + best);
            return;
        }
        if (open.size() >= MAX_OPEN) throw new Engine.LimitException();
        Node node = new Node();
        node.state = s.state.clone();
        node.bound = lb.value;
        node.depth = s.stack == null ? 0 : s.stack.depth;
        node.seq = seq++;
        node.stack = s.stack;
        open.add(node);
    }

    @Override
    byte[] search(Engine s) {
        best = Integer.MAX_VALUE;
        seq = 0;
        // smallest bound first; on ties the deeper node, then the newest
        open = new PriorityQueue<>((x, y) -> x.bound != y.bound ? x.bound - y.bound
                : x.depth != y.depth ? y.depth - x.depth : y.seq - x.seq);

        Engine.Outcome root = s.propagate(true);
        if (root != null && root.solved) record(s);
        else if (root == null) enqueue(s);

        while (!open.isEmpty()) {
            Node node = open.poll();
            if (node.bound >= best) break;   // every other open node is at least as bad
            s.load(node.state);
            s.stack = node.stack;
            Engine.Choice pick = s.pickByPressure();
            int e = pick.edge;
            if (e < 0) continue;
            if (s.tracing)
                s.log("EXPAND", "edge", e, "score", pick.score, "bound", node.bound,
                        "msg", "expand node with bound " + node.bound + " (" + open.size() + " more open)");
            for (int value : new int[] {Board.EXCLUDED, Board.SELECTED}) {
                s.load(node.state);
                s.stack = node.stack;
                s.countNode();
                s.push(e, value);
                s.set(e, value);
                if (s.tracing)
                    s.log("BRANCH", "edge", e, "score", pick.score, "msg", s.b.edgeName(e) + " = "
                            + (value == Board.SELECTED ? "SELECTED" : "EXCLUDED") + " · pressure " + pick.scoreText());
                Engine.Outcome r = s.propagate(false);
                if (r != null && r.solved) record(s);
                else if (r != null) {
                    s.metrics.prunes++;
                    s.log("CONFLICT", "msg", r.msg, "cell", r.cell, "vertex", r.vertex, "edges", r.edges);
                } else enqueue(s);
            }
        }
        s.metrics.proven = true;
        if (s.incumbent == null) {
            s.logAlways("UNSAT", "msg", "open list empty: no solution");
            s.metrics.status = "unsat";
            return null;
        }
        s.stack = null;
        s.showSolution(s.incumbent, "optimal: " + best + " edges (every open bound ≥ " + best + ")");
        s.metrics.status = "solved";
        return s.incumbent;
    }
}

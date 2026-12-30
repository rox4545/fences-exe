/** B&B-1 : depth-first Branch-and-Bound, minimising the number of lines.
 *  A branch is cut when its lower bound is not below the best loop so far. */
public class BB1 extends Solver {
    private int best;

    private void record(Engine s) {
        int n = 0;
        for (byte v : s.state) if (v == Board.SELECTED) n++;
        if (n < best) {
            best = n;
            s.incumbent = s.state.clone();
            s.log("INCUMBENT", "best", best, "msg", "new best solution: " + n + " edges");
        }
    }

    private void dfs(Engine s) {
        Engine.Choice pick = s.pickByPressure();
        int e = pick.edge;
        if (e < 0) return;
        for (int value : new int[] {Board.SELECTED, Board.EXCLUDED}) {
            int mark = s.trail.size();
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
            } else {
                Engine.Bound lb = s.lowerBound(false);
                if (lb.value >= best) {
                    s.metrics.prunes++;
                    if (s.tracing)
                        s.log("PRUNE", "bound", lb.value, "best", best, "msg", "bound " + lb.value + " (selected "
                                + lb.selected + ", clue +" + lb.clue + ", degree +" + lb.degree + ") ≥ best " + best);
                } else dfs(s);
            }
            s.undo(mark);
            s.pop();
            s.metrics.backtracks++;
            if (s.tracing) s.log("BACKTRACK", "edge", e, "msg", "return from " + s.b.edgeName(e));
        }
    }

    @Override
    byte[] search(Engine s) {
        best = Integer.MAX_VALUE;
        Engine.Outcome root = s.propagate(true);
        if (root != null && root.solved) record(s);
        else if (root == null) dfs(s);
        s.metrics.proven = true;
        if (s.incumbent == null) {
            s.logAlways("UNSAT", "msg", "search space exhausted: no solution");
            s.metrics.status = "unsat";
            return null;
        }
        s.stack = null;
        s.showSolution(s.incumbent, "optimal: " + best + " edges (no open branch can do better)");
        s.metrics.status = "solved";
        return s.incumbent;
    }
}

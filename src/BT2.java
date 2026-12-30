import java.math.BigInteger;
import java.util.*;

/** BT-2 (ADVANCED) : MRV branching + propagation + conflict-directed backjumping.
 *  Every edge remembers which decision levels caused it (one bit per level). */
public class BT2 extends Solver {
    private byte[] answer;

    @Override
    boolean needsReasons() { return true; }

    private static List<Integer> levels(BigInteger mask) {
        List<Integer> out = new ArrayList<>();
        for (int l = 1; l < mask.bitLength(); l++) if (mask.testBit(l)) out.add(l);
        return out;
    }

    private static String join(List<Integer> list) {
        StringJoiner j = new StringJoiner(", ");
        for (int x : list) j.add(String.valueOf(x));
        return j.toString();
    }

    /** Returns null when solved, else the conflict set of this subtree. */
    private BigInteger dfs(Engine s, int level) {
        Engine.Choice pick = s.pickByPressure();
        int e = pick.edge;
        BigInteger bit = BigInteger.ONE.shiftLeft(level);
        if (e < 0) return bit.subtract(BigInteger.valueOf(2));
        BigInteger conflictSet = BigInteger.ZERO;

        for (int value : new int[] {Board.SELECTED, Board.EXCLUDED}) {
            int mark = s.trail.size();
            s.countNode();
            s.push(e, value);
            s.set(e, value, bit);
            if (s.tracing)
                s.log("BRANCH", "edge", e, "score", pick.score, "msg", "level " + level + ": " + s.b.edgeName(e) + " = "
                        + (value == Board.SELECTED ? "SELECTED" : "EXCLUDED") + " · pressure " + pick.scoreText());
            Engine.Outcome r = s.propagate(false);
            BigInteger cs;
            if (r != null && r.solved) { answer = s.state.clone(); return null; }
            if (r != null) {
                s.metrics.prunes++;
                cs = r.mask;
                if (s.tracing)
                    s.log("CONFLICT", "msg", r.msg + " · blame levels {" + join(levels(cs)) + "}",
                            "cell", r.cell, "vertex", r.vertex, "edges", r.edges);
            } else {
                cs = dfs(s, level + 1);
                if (cs == null) return null;
            }
            s.undo(mark);
            s.pop();
            if (!cs.testBit(level)) return cs;          // this level is innocent: skip its other value
            conflictSet = conflictSet.or(cs.andNot(bit));
        }

        int target = conflictSet.signum() == 0 ? 0 : conflictSet.bitLength() - 1;
        if (target < level - 1) {
            s.metrics.backjumps++;
            List<Integer> skipped = new ArrayList<>();
            for (int l = target + 1; l < level; l++) skipped.add(l);
            if (s.tracing)
                s.log("BACKJUMP", "from", level, "to", target, "skipped", skipped,
                        "msg", "jump from depth " + level + " → " + (target == 0 ? "root" : String.valueOf(target))
                                + ", skipping level" + (skipped.size() > 1 ? "s " : " ") + join(skipped));
        } else {
            s.metrics.backtracks++;
            if (s.tracing)
                s.log("BACKTRACK", "edge", e, "msg", "both values of " + s.b.edgeName(e) + " failed → back to depth " + target);
        }
        return conflictSet;
    }

    @Override
    byte[] search(Engine s) {
        answer = null;
        Engine.Outcome root = s.propagate(true);
        boolean found = false;
        if (root != null && root.solved) { answer = s.state.clone(); found = true; }
        else if (root == null) found = dfs(s, 1) == null;
        if (!found) {
            s.logAlways("UNSAT", "msg", root != null ? root.msg : "search space exhausted: no solution");
            s.metrics.status = "unsat";
            s.metrics.proven = true;
            return null;
        }
        s.showSolution(answer, "single loop found, all clues satisfied");
        s.metrics.status = "solved";
        return answer;
    }
}

/** BT-1 : Backtracking with Forward Checking.
 *  Take edges one by one, try "line" first and then "cross".
 *  After every try, check the nearby dots and boxes. If a rule breaks, undo. */
public class BT1 extends Solver {
    private byte[] answer;

    // checks what happens after we give a value to one edge
    Engine.Outcome forwardCheck(Engine s, int edgeNo) {
        Board.Edge edge = s.b.edges[edgeNo];
        int start = s.trail.size() - 1;   // where this edge sits in the trail

        // step 1: check the two dots of this edge (true = also fill forced edges)
        Engine.Outcome problem = s.checkVertex(edge.u, true);
        if (problem == null) problem = s.checkVertex(edge.v, true);

        // step 2: check the numbered boxes touching this edge
        for (int cell : edge.cells)
            if (problem == null) problem = s.checkCell(cell, true);

        // step 3: check around the filled edges too (false = only check)
        for (int i = start; problem == null && i < s.trail.size(); i++) {
            Board.Edge filled = s.b.edges[s.trail.get(i)];
            problem = s.checkVertex(filled.u, false);
            if (problem == null) problem = s.checkVertex(filled.v, false);
            for (int cell : filled.cells)
                if (problem == null) problem = s.checkCell(cell, false);
        }

        s.queue.clear();                  // BT-1 does not chain further
        if (problem != null) return problem;

        // step 4: did we make a loop? (uses union-find)
        Engine.Outcome loop = s.checkCycle(s.b.components(s.state));
        if (loop != null) return loop;    // solved, or loop closed too early

        for (byte value : s.state)
            if (value == Board.UNKNOWN) return null;   // all fine
        return s.conflict("all edges decided without forming a loop", java.math.BigInteger.ZERO);
    }

    boolean backtrack(Engine s, int position) {
        // skip the edges which already have a value
        while (position < s.order.length && s.state[s.order[position]] != Board.UNKNOWN) position++;
        if (position >= s.order.length) return false;

        int edgeNo = s.order[position];

        for (int choice : new int[] {Board.SELECTED, Board.EXCLUDED}) {
            int checkpoint = s.trail.size();   // to come back here later

            s.countNode();
            s.push(edgeNo, choice);
            s.set(edgeNo, choice);
            if (s.tracing) {
                String word = choice == Board.SELECTED ? "SELECTED" : "EXCLUDED";
                s.log("BRANCH", "edge", edgeNo, "msg", "try " + s.b.edgeName(edgeNo) + " = " + word + " (fixed order)");
            }

            Engine.Outcome result = forwardCheck(s, edgeNo);

            if (result != null && result.solved) {
                answer = s.state.clone();      // save a copy of the answer
                return true;
            }
            if (result != null) {              // rule broken, no need to go deeper
                s.metrics.prunes++;
                s.log("CONFLICT", "msg", result.msg, "cell", result.cell, "vertex", result.vertex, "edges", result.edges);
            } else if (backtrack(s, position + 1)) {
                return true;
            }

            // this choice did not work, so undo it
            s.undo(checkpoint);
            s.pop();
            s.metrics.backtracks++;
            if (s.tracing) s.log("BACKTRACK", "edge", edgeNo, "msg", "undo " + s.b.edgeName(edgeNo));
        }
        return false;   // both choices failed
    }

    @Override
    byte[] search(Engine s) {
        answer = null;
        if (!backtrack(s, 0)) {
            s.logAlways("UNSAT", "msg", "search space exhausted: no solution");
            s.metrics.status = "unsat";
            s.metrics.proven = true;
            return null;
        }
        s.showSolution(answer, "single loop found, all clues satisfied");
        s.metrics.status = "solved";
        return answer;
    }
}

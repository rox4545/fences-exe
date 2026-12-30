import java.util.*;

/** Records BT-1 one line at a time for the debugger page. Mirrors BT1.java. */
public class BT1Debug {
    static final int MAX_STEPS = 20000;

    /** {id, source line}; lines with a null id are never highlighted. */
    static final String[][] CODE = {
        {"fc", "Outcome forwardCheck(Engine s, int edgeNo) {"},
        {"fx", "    Edge edge = s.b.edges[edgeNo];"},
        {"fmark", "    int start = s.trail.size() - 1;"},
        {"fu", "    Outcome problem = s.checkVertex(edge.u, true);"},
        {"fv", "    if (problem == null) problem = s.checkVertex(edge.v, true);"},
        {null, "    for (int cell : edge.cells)"},
        {"fcell", "        if (problem == null) problem = s.checkCell(cell, true);"},
        {"floop", "    for (int i = start; problem == null && i < s.trail.size(); i++) {"},
        {"fy", "        Edge filled = s.b.edges[s.trail.get(i)];"},
        {"fyu", "        problem = s.checkVertex(filled.u, false);"},
        {"fyv", "        if (problem == null) problem = s.checkVertex(filled.v, false);"},
        {null, "        for (int cell : filled.cells)"},
        {"fyc", "            if (problem == null) problem = s.checkCell(cell, false);"},
        {null, "    }"},
        {"fq", "    s.queue.clear();"},
        {"fbad", "    if (problem != null) return problem;"},
        {"fcyc", "    Outcome loop = s.checkCycle(s.b.components(s.state));"},
        {"fret", "    if (loop != null) return loop;"},
        {null, "    for (byte value : s.state)"},
        {"fnull", "        if (value == UNKNOWN) return null;"},
        {"fall", "    return s.conflict(\"all edges decided without forming a loop\");"},
        {null, "}"},
        {null, ""},
        {"dfs", "boolean backtrack(Engine s, int position) {"},
        {"while", "    while (position < s.order.length && s.state[s.order[position]] != UNKNOWN) position++;"},
        {"end", "    if (position >= s.order.length) return false;"},
        {"pick", "    int edgeNo = s.order[position];"},
        {"for", "    for (int choice : new int[] {SELECTED, EXCLUDED}) {"},
        {"mark", "        int checkpoint = s.trail.size();"},
        {"count", "        s.countNode();"},
        {"push", "        s.push(edgeNo, choice);"},
        {"set", "        s.set(edgeNo, choice);"},
        {"call", "        Outcome result = forwardCheck(s, edgeNo);"},
        {"solved", "        if (result != null && result.solved) { answer = s.state.clone(); return true; }"},
        {"ifr", "        if (result != null) {"},
        {"prune", "            s.metrics.prunes++;"},
        {"rec", "        } else if (backtrack(s, position + 1)) return true;"},
        {"undo", "        s.undo(checkpoint);"},
        {"pop", "        s.pop();"},
        {"bt", "        s.metrics.backtracks++;"},
        {null, "    }"},
        {"false", "    return false;"},
        {null, "}"},
    };

    private static class Stop extends RuntimeException {}

    private static class Frame {
        int position;
        Integer edgeNo, choice, checkpoint, start;
        String result, problem;
    }

    private final Board b;
    private final Engine s;
    private final byte[] shadow;
    private final List<Map<String, Object>> steps = new ArrayList<>();
    private final Deque<Frame> frames = new ArrayDeque<>();

    private BT1Debug(Board b) {
        this.b = b;
        this.s = new Engine(b, false, false, Long.MAX_VALUE, Double.MAX_VALUE);
        this.shadow = new byte[b.E];
    }

    private void step(String line, String note, Object... mark) {
        if (steps.size() >= MAX_STEPS) throw new Stop();
        List<int[]> ch = new ArrayList<>();
        for (int e = 0; e < b.E; e++)
            if (s.state[e] != shadow[e]) { ch.add(new int[] {e, shadow[e], s.state[e]}); shadow[e] = s.state[e]; }
        Map<String, Object> vars = new LinkedHashMap<>();
        Frame f = frames.peekLast();
        if (f != null) {
            vars.put("position", f.position);
            vars.put("edgeNo", f.edgeNo);
            vars.put("choice", f.choice);
            vars.put("checkpoint", f.checkpoint);
            vars.put("start", f.start);
            vars.put("result", f.result);
            vars.put("problem", f.problem);
        }
        List<Object> stack = new ArrayList<>();
        for (Frame x : frames) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("pos", x.position);
            m.put("e", x.edgeNo);
            m.put("value", x.choice);
            stack.add(m);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("line", line);
        out.put("note", note);
        out.put("ch", ch);
        out.put("vars", vars);
        out.put("stack", stack);
        out.put("trail", new ArrayList<>(s.trail));
        out.put("nodes", s.metrics.nodes);
        out.put("backtracks", s.metrics.backtracks);
        out.put("prunes", s.metrics.prunes);
        for (int i = 0; i < mark.length; i += 2) out.put((String) mark[i], mark[i + 1]);
        steps.add(out);
    }

    /** Runs one engine rule and describes what it did. */
    private Engine.Outcome rule(String line, String label, java.util.function.Supplier<Engine.Outcome> run, String key, int where) {
        int before = s.trail.size();
        Engine.Outcome bad = run.get();
        List<Integer> forced = new ArrayList<>(s.trail.subList(before, s.trail.size()));
        String note;
        if (bad != null) note = "CONFLICT. " + bad.msg + ".";
        else if (forced.isEmpty()) note = "fine, nothing forced.";
        else {
            StringJoiner j = new StringJoiner(", ");
            for (int e : forced) j.add(b.edgeName(e) + " = " + (s.state[e] == Board.SELECTED ? "line" : "cross"));
            note = "forced " + j + ".";
        }
        step(line, label + ": " + note, "active", forced, "conflict", bad != null, key, where);
        return bad;
    }

    private static List<Integer> one(int e) { return Collections.singletonList(e); }

    private String where(int e) {
        Board.Edge x = b.edges[e];
        String side = x.horizontal
                ? (x.r < b.R ? "top of cell (" + x.r + "," + x.c + ")" : "bottom of cell (" + (x.r - 1) + "," + x.c + ")")
                : (x.c < b.C ? "left of cell (" + x.r + "," + x.c + ")" : "right of cell (" + x.r + "," + (x.c - 1) + ")");
        return b.edgeName(e) + ", the " + side;
    }

    private Engine.Outcome forwardCheck(int edgeNo) {
        Board.Edge x = b.edges[edgeNo];
        Frame f = frames.peekLast();
        step("fc", "Enter forwardCheck for edge " + b.edgeName(edgeNo) + ".", "active", one(edgeNo));
        step("fx", "edge joins " + b.vertexName(x.u) + " and " + b.vertexName(x.v) + ".", "active", one(edgeNo));
        int start = s.trail.size() - 1;
        f.start = start;
        step("fmark", "start = " + start + ", the position of this edge in the trail.", "active", one(edgeNo));
        Engine.Outcome bad = rule("fu", "First dot " + b.vertexName(x.u), () -> s.checkVertex(x.u, true), "vertex", x.u);
        if (bad == null) bad = rule("fv", "Second dot " + b.vertexName(x.v), () -> s.checkVertex(x.v, true), "vertex", x.v);
        for (int k : x.cells) {
            if (bad != null) break;
            String label = b.cellName(k) + (b.clue[k] < 0 ? " (blank)" : " (number " + b.clue[k] + ")");
            bad = rule("fcell", label, () -> s.checkCell(k, true), "cell", k);
        }
        f.problem = bad == null ? null : bad.msg;
        for (int i = start; bad == null && i < s.trail.size(); i++) {
            Board.Edge y = b.edges[s.trail.get(i)];
            step("fy", "i = " + i + ": verify edge " + b.edgeName(y.id) + ".", "active", one(y.id));
            bad = s.checkVertex(y.u, false);
            step("fyu", "Check the first dot: " + verdict(bad), "active", one(y.id), "conflict", bad != null);
            if (bad == null) {
                bad = s.checkVertex(y.v, false);
                step("fyv", "Check the second dot: " + verdict(bad), "active", one(y.id), "conflict", bad != null);
            }
            for (int k : y.cells) if (bad == null) bad = s.checkCell(k, false);
            step("fyc", "Check the boxes beside it: " + verdict(bad), "active", one(y.id), "conflict", bad != null);
            f.problem = bad == null ? null : bad.msg;
        }
        s.queue.clear();
        step("fq", "Empty the queue, so BT-1 does not force any further.");
        if (bad != null) { step("fbad", "problem is set, so return it: " + bad.msg + ".", "conflict", true); return bad; }
        step("fbad", "No problem, so continue to the loop check.");
        Engine.Outcome loop = s.checkCycle(b.components(s.state));
        String note = loop == null ? "No closed loop yet."
                : loop.solved ? "A closed loop with every number satisfied: SOLVED." : "CONFLICT. " + loop.msg + ".";
        step("fcyc", note, "active", loop == null || loop.edges == null ? new int[0] : loop.edges,
                "conflict", loop != null && !loop.solved);
        if (loop != null) { step("fret", loop.solved ? "Return solved." : "Return the conflict.", "conflict", !loop.solved); return loop; }
        for (byte value : s.state)
            if (value == Board.UNKNOWN) { step("fnull", "An edge is still undecided. Return null: all fine."); return null; }
        step("fall", "Every edge is decided but there is no loop: CONFLICT.", "conflict", true);
        return s.conflict("no loop", java.math.BigInteger.ZERO);
    }

    private static String verdict(Engine.Outcome bad) { return bad == null ? "fine." : "CONFLICT. " + bad.msg + "."; }

    private boolean backtrack(int position) {
        Frame f = new Frame();
        f.position = position;
        frames.addLast(f);
        try {
            step("dfs", "Call backtrack(" + position + "). Recursion depth is " + frames.size() + ".");
            while (position < s.order.length && s.state[s.order[position]] != Board.UNKNOWN) position++;
            f.position = position;
            step("while", "Skip edges already decided. position is now " + position + ".");
            if (position >= s.order.length) { step("end", "No edge left. Return false."); return false; }
            int edgeNo = s.order[position];
            f.edgeNo = edgeNo;
            step("pick", "Next edge in the fixed order: " + where(edgeNo) + ".", "active", one(edgeNo));
            for (int choice : new int[] {Board.SELECTED, Board.EXCLUDED}) {
                String word = choice == Board.SELECTED ? "SELECTED (line)" : "EXCLUDED (cross)";
                f.choice = choice;
                f.result = null;
                f.problem = null;
                step("for", "Try " + b.edgeName(edgeNo) + " = " + word + ".", "active", one(edgeNo));
                int checkpoint = s.trail.size();
                f.checkpoint = checkpoint;
                step("mark", "Bookmark: " + checkpoint + " edges are decided right now.", "active", one(edgeNo));
                s.countNode();
                step("count", "Nodes expanded = " + s.metrics.nodes + ".", "active", one(edgeNo));
                s.push(edgeNo, choice);
                step("push", "Remember this guess on the decision stack.", "active", one(edgeNo));
                s.set(edgeNo, choice);
                step("set", "The edge gets its value: " + word + ".", "active", one(edgeNo), "branch", true);
                step("call", "Run forward checking.", "active", one(edgeNo));
                Engine.Outcome r = forwardCheck(edgeNo);
                f.result = r == null ? "null" : r.solved ? "solved" : "conflict";
                boolean solved = r != null && r.solved;
                step("solved", solved ? "Solved. Copy the board and return true." : "Not solved.");
                if (solved) return true;
                step("ifr", r != null ? "result is a conflict." : "result is null, so go to the else part.", "conflict", r != null);
                if (r != null) {
                    s.metrics.prunes++;
                    step("prune", "Cut this branch. Prunes = " + s.metrics.prunes + ".", "conflict", true);
                } else {
                    step("rec", "Go one level deeper: backtrack(" + (position + 1) + ").");
                    if (backtrack(position + 1)) { step("rec", "The deeper call succeeded, so return true."); return true; }
                    step("rec", "The deeper call returned false, so this choice failed.");
                }
                s.undo(checkpoint);
                step("undo", "Undo back to " + checkpoint + " decided edges.", "active", one(edgeNo));
                s.pop();
                step("pop", "Remove the guess from the decision stack.", "active", one(edgeNo));
                s.metrics.backtracks++;
                step("bt", "Backtracks = " + s.metrics.backtracks + ".", "active", one(edgeNo));
            }
            step("false", "Both values failed. Return false to the previous level.");
            return false;
        } finally {
            frames.removeLast();
        }
    }

    static Map<String, Object> record(Board board) {
        BT1Debug d = new BT1Debug(board);
        boolean capped = false;
        try { d.backtrack(0); } catch (Stop stop) { capped = true; }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("code", CODE);
        out.put("steps", d.steps);
        out.put("capped", capped);
        out.put("nodes", d.s.metrics.nodes);
        return out;
    }
}

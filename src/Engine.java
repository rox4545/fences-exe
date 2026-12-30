import java.math.BigInteger;
import java.util.*;

/** Shared search state: trail, rules, conflict sets, lower bounds, heuristic and trace. */
public class Engine {
    static final int MAX_EVENTS = 20000;

    static class LimitException extends RuntimeException {}

    /** One decision on the stack (a linked list, so events can share it). */
    static class Decision {
        final int edge, value, depth;
        final Decision parent;
        int id = -1;                       // position in the list sent to the browser
        Decision(int edge, int value, int depth, Decision parent) {
            this.edge = edge; this.value = value; this.depth = depth; this.parent = parent;
        }
    }

    /** Result of checking: null = fine, solved = true, or a conflict with a reason. */
    static class Outcome {
        boolean solved;
        String msg;
        BigInteger mask = BigInteger.ZERO; // decision levels to blame
        Integer cell, vertex;
        int[] edges;
    }

    static class Metrics {
        long nodes, propagations, backtracks, backjumps, prunes;
        double runtimeMs;
        Integer moves;
        int maxDepth;
        String status;
        boolean proven;
    }

    final Board b;
    final byte[] state;
    final BigInteger[] reason;             // only BT-2 records reasons
    final int[] order;
    final Metrics metrics = new Metrics();
    Decision stack;
    byte[] incumbent;

    final List<Integer> trail = new ArrayList<>();
    final List<Integer> queue = new ArrayList<>(); // box k -> 2k, dot v -> 2v+1

    // trace
    final boolean tracing;
    final List<Map<String, Object>> events = new ArrayList<>();
    final List<int[]> stacks = new ArrayList<>(); // {edge, value, depth, parentId}
    private final byte[] shadow;
    boolean truncated;

    private final long nodeLimit, start = System.nanoTime();
    private final double timeLimitMs;

    Engine(Board board, boolean trace, boolean explain, long nodeLimit, double timeLimitMs) {
        this.b = board;
        this.tracing = trace;
        this.nodeLimit = nodeLimit;
        this.timeLimitMs = timeLimitMs;
        state = new byte[board.E];
        shadow = new byte[board.E];
        order = board.sweepOrder;
        reason = explain ? new BigInteger[board.E] : null;
        if (reason != null) Arrays.fill(reason, BigInteger.ZERO);
    }

    double elapsed() { return (System.nanoTime() - start) / 1e6; }

    // ---------- trace ----------
    private int idOf(Decision d) {
        if (d == null) return -1;
        if (d.id < 0) {
            int parent = idOf(d.parent);
            d.id = stacks.size();
            stacks.add(new int[] {d.edge, d.value, d.depth, parent});
        }
        return d.id;
    }

    /** Records an event. data = key, value, key, value ... */
    void log(String type, Object... data) { record(type, false, data); }
    void logAlways(String type, Object... data) { record(type, true, data); }

    private void record(String type, boolean force, Object[] data) {
        if (!tracing) return;
        if (events.size() >= MAX_EVENTS && !force) { truncated = true; return; }
        List<int[]> changes = new ArrayList<>();
        for (int e = 0; e < b.E; e++)
            if (state[e] != shadow[e]) { changes.add(new int[] {e, shadow[e], state[e]}); shadow[e] = state[e]; }
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("type", type);
        event.put("ch", changes);
        event.put("stack", idOf(stack));
        Metrics m = metrics;
        event.put("count", new long[] {m.nodes, m.propagations, m.backtracks, m.backjumps, m.prunes});
        for (int i = 0; i < data.length; i += 2)
            if (data[i + 1] != null) event.put((String) data[i], data[i + 1]);
        events.add(event);
    }

    // ---------- assignment ----------
    void countNode() {
        long n = ++metrics.nodes;
        if (n > nodeLimit || ((n & 127) == 0 && elapsed() > timeLimitMs)) throw new LimitException();
    }

    void push(int edge, int value) {
        int depth = stack == null ? 1 : stack.depth + 1;
        stack = new Decision(edge, value, depth, stack);
        metrics.maxDepth = Math.max(metrics.maxDepth, depth);
    }

    void pop() { stack = stack.parent; }

    void set(int e, int value) { set(e, value, BigInteger.ZERO); }

    void set(int e, int value, BigInteger mask) {
        state[e] = (byte) value;
        if (reason != null) reason[e] = mask;
        trail.add(e);
        Board.Edge x = b.edges[e];
        queue.add(x.u * 2 + 1);
        queue.add(x.v * 2 + 1);
        for (int k : x.cells) queue.add(k * 2);
    }

    void undo(int mark) {
        while (trail.size() > mark) {
            int e = trail.remove(trail.size() - 1);
            state[e] = Board.UNKNOWN;
            if (reason != null) reason[e] = BigInteger.ZERO;
        }
        queue.clear();
    }

    void load(byte[] saved) {
        System.arraycopy(saved, 0, state, 0, b.E);
        trail.clear();
        queue.clear();
    }

    // ---------- rules ----------
    private BigInteger maskOf(int[] edges) {
        BigInteger m = BigInteger.ZERO;
        if (reason == null) return m;
        for (int e : edges) if (state[e] != Board.UNKNOWN) m = m.or(reason[e]);
        return m;
    }

    int count(int[] edges, int value) {
        int n = 0;
        for (int e : edges) if (state[e] == value) n++;
        return n;
    }

    /** Give a value to every unknown edge of a rule. */
    private void force(int[] edges, int value, String key, int where, String why) {
        BigInteger mask = maskOf(edges);
        List<Integer> done = new ArrayList<>();
        for (int e : edges)
            if (state[e] == Board.UNKNOWN) { set(e, value, mask); done.add(e); }
        metrics.propagations += done.size();
        if (tracing) {
            StringJoiner names = new StringJoiner(", ");
            for (int e : done) names.add(b.edgeName(e));
            log("PROPAGATE", "edges", done, key, where,
                    "msg", why + " → " + (value == Board.SELECTED ? "SELECT " : "EXCLUDE ") + names);
        }
    }

    Outcome conflict(String msg, BigInteger mask) {
        Outcome o = new Outcome();
        o.msg = msg;
        o.mask = mask;
        return o;
    }

    /** Box rule: exactly "need" lines around it. */
    Outcome checkCell(int k, boolean apply) {
        int need = b.clue[k];
        if (need < 0) return null;
        int[] edges = b.cellEdges[k];
        int sel = count(edges, Board.SELECTED), unk = count(edges, Board.UNKNOWN);
        if (sel > need || sel + unk < need) {
            Outcome o = conflict(b.cellName(k) + " needs " + need
                    + (sel > need ? " but has " + sel : " but can reach only " + (sel + unk)), maskOf(edges));
            o.cell = k;
            return o;
        }
        if (apply && unk > 0) {
            if (sel == need) force(edges, Board.EXCLUDED, "cell", k, b.cellName(k) + " clue " + need + " is met");
            else if (sel + unk == need) force(edges, Board.SELECTED, "cell", k, b.cellName(k) + " clue " + need + " needs every open edge");
        }
        return null;
    }

    /** Dot rule: 0 or 2 lines. */
    Outcome checkVertex(int v, boolean apply) {
        int[] edges = b.vertexEdges[v];
        int sel = count(edges, Board.SELECTED), unk = count(edges, Board.UNKNOWN);
        String name = b.vertexName(v);
        String problem = sel > 2 ? name + " branches (degree " + sel + ")"
                : sel == 1 && unk == 0 ? name + " is a dead end (degree 1)" : null;
        if (problem != null) {
            Outcome o = conflict(problem, maskOf(edges));
            o.vertex = v;
            return o;
        }
        if (apply && unk > 0) {
            if (sel == 2) force(edges, Board.EXCLUDED, "vertex", v, name + " has degree 2");
            else if (sel == 1 && unk == 1) force(edges, Board.SELECTED, "vertex", v, name + " has one way to continue");
            else if (sel == 0 && unk == 1) force(edges, Board.EXCLUDED, "vertex", v, name + " would be a dead end");
        }
        return null;
    }

    private List<Integer> loopEdges(Board.Components comp, int root) {
        List<Integer> out = new ArrayList<>();
        for (int e = 0; e < b.E; e++)
            if (state[e] == Board.SELECTED && comp.find(b.edges[e].u) == root) out.add(e);
        return out;
    }

    private static int[] ints(List<Integer> list) { return list.stream().mapToInt(Integer::intValue).toArray(); }

    /** A closed loop must be the whole answer. */
    Outcome checkCycle(Board.Components comp) {
        if (comp.cycleEdge < 0) return null;
        int root = comp.find(b.edges[comp.cycleEdge].u);
        List<Integer> loop = loopEdges(comp, root);
        if (comp.selected > loop.size()) {
            int other = -1;
            for (int e = 0; e < b.E && other < 0; e++)
                if (state[e] == Board.SELECTED && comp.find(b.edges[e].u) != root) other = e;
            List<Integer> blame = new ArrayList<>(loop);
            blame.add(other);
            Outcome o = conflict("premature loop: other segments are left outside it", maskOf(ints(blame)));
            o.edges = ints(loop);
            return o;
        }
        for (int k = 0; k < b.R * b.C; k++) {
            int need = b.clue[k];
            if (need >= 0 && count(b.cellEdges[k], Board.SELECTED) != need) {
                Outcome o = conflict("premature loop: " + b.cellName(k) + " clue " + need + " is not met", maskOf(ints(loop)));
                o.cell = k;
                o.edges = ints(loop);
                return o;
            }
        }
        for (int e = 0; e < b.E; e++) if (state[e] == Board.UNKNOWN) set(e, Board.EXCLUDED);
        queue.clear();
        Outcome solved = new Outcome();
        solved.solved = true;
        return solved;
    }

    /** Every line must still be joinable through edges that are not crossed. */
    private Outcome checkConnectivity() {
        int first = -1;
        for (int e = 0; e < b.E && first < 0; e++) if (state[e] == Board.SELECTED) first = e;
        if (first < 0) {
            for (byte s : state) if (s == Board.UNKNOWN) return null;
            return conflict("every edge excluded: there is no loop", maskOf(b.sweepOrder));
        }
        boolean[] seen = new boolean[b.V];
        Deque<Integer> todo = new ArrayDeque<>();
        todo.push(b.edges[first].u);
        seen[b.edges[first].u] = true;
        while (!todo.isEmpty()) {
            int v = todo.pop();
            for (int e : b.vertexEdges[v]) {
                if (state[e] == Board.EXCLUDED) continue;
                int w = b.edges[e].u == v ? b.edges[e].v : b.edges[e].u;
                if (!seen[w]) { seen[w] = true; todo.push(w); }
            }
        }
        for (int e = 0; e < b.E; e++) {
            if (state[e] != Board.SELECTED || seen[b.edges[e].u]) continue;
            List<Integer> cut = new ArrayList<>(Arrays.asList(first, e));
            if (reason != null)
                for (int v = 0; v < b.V; v++)
                    if (seen[v]) for (int f : b.vertexEdges[v]) if (state[f] == Board.EXCLUDED) cut.add(f);
            Outcome o = conflict("disconnected segments can never join into one loop", maskOf(ints(cut)));
            o.edges = new int[] {first, e};
            return o;
        }
        return null;
    }

    /** Cross out edges that would close a loop which cannot be the answer. */
    private boolean loopGuard(Board.Components comp) {
        List<int[]> open = new ArrayList<>(); // {box, lines still missing}
        for (int k = 0; k < b.R * b.C; k++)
            if (b.clue[k] >= 0) {
                int d = b.clue[k] - count(b.cellEdges[k], Board.SELECTED);
                if (d != 0) open.add(new int[] {k, d});
            }
        boolean forced = false;
        for (int e = 0; e < b.E; e++) {
            if (state[e] != Board.UNKNOWN) continue;
            Board.Edge x = b.edges[e];
            int root = comp.find(x.u);
            if (root != comp.find(x.v)) continue;
            boolean outside = comp.selected > comp.size[root];
            boolean unmet = false;
            for (int[] o : open) {
                boolean touches = false;
                for (int k : x.cells) if (k == o[0]) touches = true;
                if (o[1] != 1 || !touches) { unmet = true; break; }
            }
            if (!outside && !unmet) continue;
            List<Integer> path = loopEdges(comp, root);
            if (outside)
                for (int f = 0; f < b.E; f++)
                    if (state[f] == Board.SELECTED && comp.find(b.edges[f].u) != root) { path.add(f); break; }
            set(e, Board.EXCLUDED, maskOf(ints(path)));
            metrics.propagations++;
            forced = true;
            if (tracing)
                log("PROPAGATE", "edges", new int[] {e},
                        "msg", "loop guard: " + b.edgeName(e) + " would close a loop too early → EXCLUDE");
        }
        return forced;
    }

    /** Propagate until nothing else is forced. */
    Outcome propagate(boolean all) {
        if (all) {
            for (int k = 0; k < b.R * b.C; k++) queue.add(k * 2);
            for (int v = 0; v < b.V; v++) queue.add(v * 2 + 1);
        }
        int head = 0;
        while (true) {
            while (head < queue.size()) {
                int item = queue.get(head++);
                Outcome bad = item % 2 == 0 ? checkCell(item / 2, true) : checkVertex(item / 2, true);
                if (bad != null) { queue.clear(); return bad; }
            }
            queue.clear();
            head = 0;
            Board.Components comp = b.components(state);
            Outcome cycle = checkCycle(comp);
            if (cycle != null) return cycle;
            Outcome cut = checkConnectivity();
            if (cut != null) return cut;
            if (!loopGuard(comp)) return null;
        }
    }

    // ---------- heuristic ----------
    static class Choice {
        final int edge;
        final double score;
        Choice(int edge, double score) { this.edge = edge; this.score = score; }
        String scoreText() { return score == Math.rint(score) ? String.valueOf((long) score) : String.valueOf(score); }
    }

    /** MRV / pressure: the unknown edge whose neighbourhood is tightest. */
    Choice pickByPressure() {
        double[] vs = new double[b.V], cs = new double[b.R * b.C];
        for (int v = 0; v < b.V; v++) {
            int unk = count(b.vertexEdges[v], Board.UNKNOWN);
            if (count(b.vertexEdges[v], Board.SELECTED) == 1 && unk > 0) vs[v] = 12.0 / unk;
        }
        for (int k = 0; k < b.R * b.C; k++) {
            int need = b.clue[k];
            if (need < 0) continue;
            int sel = count(b.cellEdges[k], Board.SELECTED), unk = count(b.cellEdges[k], Board.UNKNOWN);
            if (unk == 0) continue;
            cs[k] = 6.0 / (1 + Math.min(need - sel, unk - (need - sel))) + (4 - unk) * 0.5;
        }
        int best = -1;
        double score = -1;
        for (int e : order) {
            if (state[e] != Board.UNKNOWN) continue;
            Board.Edge x = b.edges[e];
            double s = vs[x.u] + vs[x.v];
            for (int k : x.cells) s += cs[k];
            if (s > score) { score = s; best = e; }
        }
        return new Choice(best, Math.round(score * 100) / 100.0);
    }

    // ---------- lower bound ----------
    static class Bound {
        int value, selected, clue, degree, conn;
    }

    private int distance(int p, int q) {
        int w = b.C + 1;
        return Math.abs(p / w - q / w) + Math.abs(p % w - q % w);
    }

    /** Never overestimates. The parts are combined with max, not added. */
    Bound lowerBound(boolean withConnectivity) {
        Bound out = new Bound();
        for (byte s : state) if (s == Board.SELECTED) out.selected++;
        int sum = 0, disjoint = 0;
        boolean[] used = new boolean[b.E];
        for (int k = 0; k < b.R * b.C; k++) {
            if (b.clue[k] < 0) continue;
            int rem = b.clue[k] - count(b.cellEdges[k], Board.SELECTED);
            if (rem <= 0) continue;
            sum += rem;
            boolean free = true;
            for (int e : b.cellEdges[k]) if (used[e]) free = false;
            if (free) {
                disjoint += rem;
                for (int e : b.cellEdges[k]) used[e] = true;
            }
        }
        out.clue = Math.max((sum + 1) / 2, disjoint);
        List<Integer> ends = new ArrayList<>();
        for (int v = 0; v < b.V; v++) if (count(b.vertexEdges[v], Board.SELECTED) == 1) ends.add(v);
        out.degree = (ends.size() + 1) / 2;
        if (withConnectivity && !ends.isEmpty()) {
            if (ends.size() == 2) out.conn = distance(ends.get(0), ends.get(1));
            else {
                Board.Components comp = b.components(state);
                int total = 0;
                for (int v : ends) {
                    int nearest = Integer.MAX_VALUE;
                    for (int w : ends)
                        if (comp.find(v) != comp.find(w)) nearest = Math.min(nearest, distance(v, w));
                    if (nearest < Integer.MAX_VALUE) total += nearest;
                }
                out.conn = Math.max(out.degree, (total + 1) / 2);
            }
        }
        out.value = out.selected + Math.max(out.clue, Math.max(out.degree, out.conn));
        return out;
    }

    void showSolution(byte[] solution, String msg) {
        load(solution);
        logAlways("SOLVED", "msg", msg);
    }
}

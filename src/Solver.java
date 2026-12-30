import java.util.*;

/** Common interface: every solver returns solution, trace and metrics. */
public abstract class Solver {
    static final long NODE_LIMIT = 1_500_000;
    static final double TIME_LIMIT_MS = 8000;

    static class Answer {
        byte[] solution;
        Engine engine;   // holds the trace and metrics
    }

    boolean needsReasons() { return false; }

    /** The algorithm itself. Returns the solution, or null if there is none. */
    abstract byte[] search(Engine s);

    Answer run(Board board, boolean trace) {
        Engine s = new Engine(board, trace, needsReasons(), NODE_LIMIT, TIME_LIMIT_MS);
        Answer a = new Answer();
        a.engine = s;
        try {
            a.solution = search(s);
        } catch (Engine.LimitException limit) {
            s.logAlways("LIMIT", "msg", "search limit reached — stopped");
            a.solution = s.incumbent;
            s.metrics.status = "limit";
            s.metrics.proven = false;
        }
        if (a.solution != null) {
            int moves = 0;
            for (byte v : a.solution) if (v == Board.SELECTED) moves++;
            s.metrics.moves = moves;
        }
        s.metrics.runtimeMs = s.elapsed();
        return a;
    }

    /** Traced run for animation; runtime comes from trace-free runs (median of 5). */
    Answer solve(Board board, boolean trace) {
        Answer a = run(board, trace);
        double first = run(board, false).engine.metrics.runtimeMs;
        List<Double> times = new ArrayList<>();
        times.add(first);
        if (!"limit".equals(a.engine.metrics.status) && first < 200)
            for (int i = 0; i < 4; i++) times.add(run(board, false).engine.metrics.runtimeMs);
        Collections.sort(times);
        a.engine.metrics.runtimeMs = times.get(times.size() / 2);
        return a;
    }

    static Solver of(String id) {
        switch (id) {
            case "bt1": return new BT1();
            case "bt2": return new BT2();
            case "bb1": return new BB1();
            case "bb2": return new BB2();
            default: throw new IllegalArgumentException("Unknown algorithm: " + id);
        }
    }
}

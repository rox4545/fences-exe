import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Serves the web page and runs the Java solvers. Open http://localhost:8080 */
public class Server {
    private static Path web;

    public static void main(String[] args) throws IOException {
        web = Paths.get("web").toAbsolutePath().normalize();
        if (!Files.isDirectory(web)) {
            System.out.println("Run this from the project folder (the one containing 'web').");
            return;
        }
        // A hosting service sets PORT. Then listen publicly; on your own computer stay private.
        String hosted = System.getenv("PORT");
        int port = hosted != null ? Integer.parseInt(hosted) : args.length > 0 ? Integer.parseInt(args[0]) : 8080;
        InetSocketAddress address = hosted != null ? new InetSocketAddress(port)
                : new InetSocketAddress(InetAddress.getLoopbackAddress(), port);
        HttpServer server = HttpServer.create(address, 0);
        // two workers: one slow visitor does not block everyone, and memory stays low
        server.setExecutor(java.util.concurrent.Executors.newFixedThreadPool(2));
        server.createContext("/api/solve", x -> api(x, false));
        server.createContext("/api/debug", x -> api(x, true));
        server.createContext("/", Server::file);
        server.start();
        System.out.println("FENCES.EXE is running. Open http://localhost:" + port + "  (Ctrl+C to stop)");
    }

    private static void api(HttpExchange x, boolean debug) throws IOException {
        try {
            if (!x.getRequestMethod().equals("POST")) { send(x, 405, "text/plain", bytes("POST only")); return; }
            // only JSON from our own page
            String type = x.getRequestHeaders().getFirst("Content-Type");
            if (type == null || !type.startsWith("application/json")) { send(x, 415, "text/plain", bytes("JSON only")); return; }
            byte[] body = x.getRequestBody().readNBytes(100_000);
            Map<?, ?> request = (Map<?, ?>) Json.parse(new String(body, StandardCharsets.UTF_8));
            Board board = new Board(grid(request.get("clues")));
            Object result = debug ? BT1Debug.record(board) : solve(board, request);
            send(x, 200, "application/json", bytes(Json.write(result)));
        } catch (Exception | StackOverflowError err) {
            send(x, 400, "application/json", bytes(Json.write(Collections.singletonMap("error", String.valueOf(err.getMessage())))));
        }
    }

    static int[][] grid(Object clues) {
        List<?> rows = (List<?>) clues;
        if (rows == null || rows.isEmpty() || rows.size() > 12) throw new IllegalArgumentException("Board must be 1 to 12 rows");
        int width = ((List<?>) rows.get(0)).size();
        if (width < 1 || width > 12) throw new IllegalArgumentException("Board must be 1 to 12 columns");
        int[][] out = new int[rows.size()][width];
        for (int r = 0; r < out.length; r++) {
            List<?> row = (List<?>) rows.get(r);
            if (row.size() != width) throw new IllegalArgumentException("Rows have different lengths");
            for (int c = 0; c < width; c++) {
                int v = row.get(c) == null ? -1 : ((Number) row.get(c)).intValue();
                if (v < -1 || v > 3) throw new IllegalArgumentException("Clues must be 0-3, or -1 for blank");
                out[r][c] = v;
            }
        }
        return out;
    }

    static Map<String, Object> solve(Board board, Map<?, ?> request) {
        Solver solver = Solver.of(String.valueOf(request.get("algo")));
        Solver.Answer a = solver.solve(board, Boolean.TRUE.equals(request.get("trace")));
        Engine s = a.engine;
        Engine.Metrics m = s.metrics;
        Map<String, Object> metrics = new LinkedHashMap<>();
        metrics.put("nodes", m.nodes);
        metrics.put("propagations", m.propagations);
        metrics.put("backtracks", m.backtracks);
        metrics.put("backjumps", m.backjumps);
        metrics.put("prunes", m.prunes);
        metrics.put("runtimeMs", m.runtimeMs);
        metrics.put("moves", m.moves);
        metrics.put("maxDepth", m.maxDepth);
        metrics.put("status", m.status);
        metrics.put("proven", m.proven);
        metrics.put("truncated", s.truncated);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("solution", a.solution);
        out.put("trace", s.events);
        out.put("stacks", s.stacks);
        out.put("metrics", metrics);
        return out;
    }

    private static void file(HttpExchange x) throws IOException {
        String path = x.getRequestURI().getPath();
        Path file = web.resolve(path.equals("/") ? "index.html" : path.substring(1)).normalize();
        if (!file.startsWith(web) || !Files.isRegularFile(file)) { send(x, 404, "text/plain", bytes("Not found")); return; }
        String name = file.getFileName().toString();
        String type = name.endsWith(".html") ? "text/html; charset=utf-8"
                : name.endsWith(".css") ? "text/css; charset=utf-8"
                : name.endsWith(".js") ? "text/javascript; charset=utf-8"
                : name.endsWith(".woff2") ? "font/woff2" : "text/plain; charset=utf-8";
        send(x, 200, type, Files.readAllBytes(file));
    }

    private static byte[] bytes(String s) { return s.getBytes(StandardCharsets.UTF_8); }

    private static void send(HttpExchange x, int code, String type, byte[] body) throws IOException {
        x.getResponseHeaders().set("Content-Type", type);
        x.getResponseHeaders().set("Cache-Control", "no-store");
        x.sendResponseHeaders(code, body.length);
        try (OutputStream out = x.getResponseBody()) { out.write(body); }
    }
}

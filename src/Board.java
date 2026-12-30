import java.util.*;

/** The puzzle as a graph: dots are vertices, sides of boxes are edges. */
public class Board {
    public static final int UNKNOWN = 0, SELECTED = 1, EXCLUDED = 2;

    public final int R, C, V, H, E;
    public final int[] clue;            // row by row, -1 = blank
    public final Edge[] edges;
    public final int[][] vertexEdges;   // edges around each dot
    public final int[][] cellEdges;     // edges around each box
    public final int[] sweepOrder;      // fixed row-by-row edge order

    public static class Edge {
        public final int id, u, v, r, c;
        public final int[] cells;
        public final boolean horizontal;
        Edge(int id, int u, int v, int[] cells, int r, int c, boolean horizontal) {
            this.id = id; this.u = u; this.v = v; this.cells = cells;
            this.r = r; this.c = c; this.horizontal = horizontal;
        }
    }

    public Board(int[][] grid) {
        R = grid.length;
        C = grid[0].length;
        V = (R + 1) * (C + 1);
        H = (R + 1) * C;
        E = H + R * (C + 1);
        clue = new int[R * C];
        for (int r = 0; r < R; r++)
            for (int c = 0; c < C; c++) clue[r * C + c] = grid[r][c];

        edges = new Edge[E];
        List<List<Integer>> atVertex = lists(V), atCell = lists(R * C);
        for (int r = 0; r <= R; r++)
            for (int c = 0; c < C; c++) {
                int[] cells = r > 0 && r < R ? new int[] {(r - 1) * C + c, r * C + c}
                        : new int[] {r > 0 ? (r - 1) * C + c : r * C + c};
                add(new Edge(hEdge(r, c), vid(r, c), vid(r, c + 1), cells, r, c, true), atVertex, atCell);
            }
        for (int r = 0; r < R; r++)
            for (int c = 0; c <= C; c++) {
                int[] cells = c > 0 && c < C ? new int[] {r * C + c - 1, r * C + c}
                        : new int[] {c > 0 ? r * C + c - 1 : r * C + c};
                add(new Edge(vEdge(r, c), vid(r, c), vid(r + 1, c), cells, r, c, false), atVertex, atCell);
            }
        vertexEdges = arrays(atVertex);
        cellEdges = arrays(atCell);

        sweepOrder = new int[E];
        int n = 0;
        for (int r = 0; r <= R; r++) {
            for (int c = 0; c < C; c++) sweepOrder[n++] = hEdge(r, c);
            if (r < R) for (int c = 0; c <= C; c++) sweepOrder[n++] = vEdge(r, c);
        }
    }

    private void add(Edge e, List<List<Integer>> atVertex, List<List<Integer>> atCell) {
        edges[e.id] = e;
        atVertex.get(e.u).add(e.id);
        atVertex.get(e.v).add(e.id);
        for (int k : e.cells) atCell.get(k).add(e.id);
    }

    private static List<List<Integer>> lists(int n) {
        List<List<Integer>> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(new ArrayList<>());
        return out;
    }

    private static int[][] arrays(List<List<Integer>> in) {
        int[][] out = new int[in.size()][];
        for (int i = 0; i < out.length; i++) out[i] = in.get(i).stream().mapToInt(Integer::intValue).toArray();
        return out;
    }

    public int hEdge(int r, int c) { return r * C + c; }
    public int vEdge(int r, int c) { return H + r * (C + 1) + c; }
    public int vid(int r, int c) { return r * (C + 1) + c; }
    public String edgeName(int e) { Edge x = edges[e]; return (x.horizontal ? "H" : "V") + "(" + x.r + "," + x.c + ")"; }
    public String cellName(int k) { return "cell(" + k / C + "," + k % C + ")"; }
    public String vertexName(int v) { return "vertex(" + v / (C + 1) + "," + v % (C + 1) + ")"; }

    /** Union-find over the SELECTED edges. */
    public static class Components {
        final int[] parent, size;
        int selected, cycleEdge = -1;
        Components(int n) {
            parent = new int[n];
            size = new int[n];
            for (int i = 0; i < n; i++) parent[i] = i;
        }
        int find(int x) {
            while (parent[x] != x) { parent[x] = parent[parent[x]]; x = parent[x]; }
            return x;
        }
    }

    public Components components(byte[] state) {
        Components comp = new Components(V);
        for (int e = 0; e < E; e++) {
            if (state[e] != SELECTED) continue;
            comp.selected++;
            int a = comp.find(edges[e].u), b = comp.find(edges[e].v);
            if (a == b) { if (comp.cycleEdge < 0) comp.cycleEdge = e; }
            else comp.parent[a] = b;
        }
        for (int e = 0; e < E; e++)
            if (state[e] == SELECTED) comp.size[comp.find(edges[e].u)]++;
        return comp;
    }
}

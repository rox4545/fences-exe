/* board.js — graph model of a Slitherlink board and invariant checks.
 * Grid: R x C clue cells, (R+1) x (C+1) lattice vertices.
 * Edges are numbered: horizontals first, then verticals.
 * Edge state: 0 UNKNOWN, 1 SELECTED, 2 EXCLUDED. */
(function (SL) {
  'use strict';
  const UNKNOWN = 0, SELECTED = 1, EXCLUDED = 2;

  function parsePuzzle(input) {
    const p = typeof input === 'string' ? JSON.parse(input) : input;
    const grid = Array.isArray(p) ? p : p && p.clues;
    if (!Array.isArray(grid) || !grid.length || !Array.isArray(grid[0]) || !grid[0].length)
      throw new Error('Expected {"clues": [[...], ...]} or a 2-D array.');
    const C = grid[0].length;
    const clues = grid.map((row, r) => {
      if (!Array.isArray(row) || row.length !== C) throw new Error('Row ' + (r + 1) + ' has a different length.');
      return row.map((v) => {
        if (v === null || v === -1 || v === '.' || v === '') return -1;
        if (Number.isInteger(v) && v >= 0 && v <= 3) return v;
        throw new Error('Clue ' + JSON.stringify(v) + ' is invalid. Use 0-3, or -1 / null for blank.');
      });
    });
    if (grid.length > 12 || C > 12) throw new Error('Maximum supported size is 12 x 12.');
    return { name: (p && p.name) || 'Custom puzzle', difficulty: (p && p.difficulty) || 'Custom', clues };
  }

  class Board {
    constructor(puzzle) {
      this.puzzle = puzzle;
      const R = (this.R = puzzle.clues.length);
      const C = (this.C = puzzle.clues[0].length);
      this.V = (R + 1) * (C + 1);
      this.H = (R + 1) * C;
      this.E = this.H + R * (C + 1);
      this.clue = [];
      for (let r = 0; r < R; r++) for (let c = 0; c < C; c++) this.clue.push(puzzle.clues[r][c]);

      this.edges = new Array(this.E);
      this.vertexEdges = Array.from({ length: this.V }, () => []);
      this.cellEdges = Array.from({ length: R * C }, () => []);
      const add = (id, u, v, cells, r, c, horizontal) => {
        this.edges[id] = { id, u, v, cells, r, c, horizontal };
        this.vertexEdges[u].push(id);
        this.vertexEdges[v].push(id);
        for (const k of cells) this.cellEdges[k].push(id);
      };
      for (let r = 0; r <= R; r++)
        for (let c = 0; c < C; c++) {
          const cells = [];
          if (r > 0) cells.push((r - 1) * C + c);
          if (r < R) cells.push(r * C + c);
          add(this.hEdge(r, c), this.vid(r, c), this.vid(r, c + 1), cells, r, c, true);
        }
      for (let r = 0; r < R; r++)
        for (let c = 0; c <= C; c++) {
          const cells = [];
          if (c > 0) cells.push(r * C + c - 1);
          if (c < C) cells.push(r * C + c);
          add(this.vEdge(r, c), this.vid(r, c), this.vid(r + 1, c), cells, r, c, false);
        }
    }
    hEdge(r, c) { return r * this.C + c; }
    vEdge(r, c) { return this.H + r * (this.C + 1) + c; }
    vid(r, c) { return r * (this.C + 1) + c; }
    vrc(v) { return [Math.floor(v / (this.C + 1)), v % (this.C + 1)]; }
    edgeName(e) { const x = this.edges[e]; return (x.horizontal ? 'H' : 'V') + '(' + x.r + ',' + x.c + ')'; }
    cellName(k) { return 'cell(' + Math.floor(k / this.C) + ',' + (k % this.C) + ')'; }
    vertexName(v) { const [r, c] = this.vrc(v); return 'vertex(' + r + ',' + c + ')'; }
    /* Row-by-row edge order (keeps the edges of one cell close together). */
    sweepOrder() {
      const out = [];
      for (let r = 0; r <= this.R; r++) {
        for (let c = 0; c < this.C; c++) out.push(this.hEdge(r, c));
        if (r < this.R) for (let c = 0; c <= this.C; c++) out.push(this.vEdge(r, c));
      }
      return out;
    }

    /* Union-find over the SELECTED edges. */
    components(state) {
      const parent = new Int32Array(this.V);
      for (let i = 0; i < this.V; i++) parent[i] = i;
      const find = (x) => { while (parent[x] !== x) { parent[x] = parent[parent[x]]; x = parent[x]; } return x; };
      let cycleEdge = -1, selected = 0;
      for (let e = 0; e < this.E; e++) {
        if (state[e] !== SELECTED) continue;
        selected++;
        const a = find(this.edges[e].u), b = find(this.edges[e].v);
        if (a === b) { if (cycleEdge < 0) cycleEdge = e; } else parent[a] = b;
      }
      const size = new Int32Array(this.V);
      for (let e = 0; e < this.E; e++) if (state[e] === SELECTED) size[find(this.edges[e].u)]++;
      return { find, size, selected, cycleEdge };
    }

    /* Full rule report for a state (used by User Mode and to verify solutions). */
    validate(state) {
      const degree = new Array(this.V).fill(0);
      const count = new Array(this.R * this.C).fill(0);
      for (let e = 0; e < this.E; e++) {
        if (state[e] !== SELECTED) continue;
        degree[this.edges[e].u]++;
        degree[this.edges[e].v]++;
        for (const k of this.edges[e].cells) count[k]++;
      }
      let cluesTotal = 0, cluesOk = 0, cluesOver = 0;
      this.clue.forEach((k, i) => {
        if (k < 0) return;
        cluesTotal++;
        if (count[i] === k) cluesOk++;
        if (count[i] > k) cluesOver++;
      });
      const comp = this.components(state);
      const branches = degree.filter((d) => d > 2).length;
      const openEnds = degree.filter((d) => d === 1).length;
      let loops = 0, paths = 0, singleLoop = false;
      const seen = new Set();
      for (let e = 0; e < this.E; e++) {
        if (state[e] !== SELECTED) continue;
        const root = comp.find(this.edges[e].u);
        if (seen.has(root)) continue;
        seen.add(root);
        let closed = true;
        for (let v = 0; v < this.V; v++) if (degree[v] && comp.find(v) === root && degree[v] !== 2) closed = false;
        if (closed) loops++; else paths++;
      }
      singleLoop = loops === 1 && paths === 0;
      const premature = loops > 0 && !(singleLoop && cluesOk === cluesTotal);
      return {
        degree, count, cluesTotal, cluesOk, cluesOver, branches, openEnds, loops, paths,
        selected: comp.selected, premature, solved: singleLoop && cluesOk === cluesTotal,
      };
    }
  }

  Object.assign(SL, { UNKNOWN, SELECTED, EXCLUDED, Board, parsePuzzle });
})((globalThis.SL = globalThis.SL || {}));

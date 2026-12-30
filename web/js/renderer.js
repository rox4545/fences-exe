/* renderer.js — pixel-style SVG board and the trace animation player. */
(function (SL) {
  'use strict';
  const NS = 'http://www.w3.org/2000/svg';
  const CELL = 60, PAD = 24;
  const CLASS = ['unknown', 'selected', 'excluded'];

  function el(name, attrs, parent) {
    const n = document.createElementNS(NS, name);
    for (const k in attrs) n.setAttribute(k, attrs[k]);
    if (parent) parent.appendChild(n);
    return n;
  }

  class Renderer {
    constructor(svg) { this.svg = svg; }

    setBoard(board) {
      this.board = board;
      const svg = this.svg;
      svg.textContent = '';
      const w = board.C * CELL + PAD * 2, h = board.R * CELL + PAD * 2;
      svg.setAttribute('viewBox', '0 0 ' + w + ' ' + h);
      svg.style.aspectRatio = w + ' / ' + h;
      svg.style.maxWidth = Math.round(w * 1.7) + 'px';
      const layer = () => el('g', {}, svg);
      const cellsL = layer(), haloL = layer(), edgeL = layer(), vertexL = layer(), hitL = layer();
      const pos = (v) => { const [r, c] = board.vrc(v); return [PAD + c * CELL, PAD + r * CELL]; };

      this.cells = board.clue.map((k, i) => {
        const r = Math.floor(i / board.C), c = i % board.C;
        const x = PAD + c * CELL + CELL / 2, y = PAD + r * CELL + CELL / 2;
        const g = el('g', { class: 'cell' + (k < 0 ? ' blank' : '') }, cellsL);
        el('rect', { class: 'shade', x: x - 21, y: y - 21, width: 42, height: 42 }, g);
        if (k >= 0) {
          el('text', { class: 'num', x, y: y + 1 }, g).textContent = k;
        }
        return { g };
      });

      this.edges = board.edges.map((edge) => {
        const [x1, y1] = pos(edge.u), [x2, y2] = pos(edge.v);
        const halo = el('line', { class: 'halo', x1, y1, x2, y2 }, haloL);
        const g = el('g', { class: 'edge unknown' }, edgeL);
        el('line', { class: 'ink', x1, y1, x2, y2 }, g);
        el('line', { class: 'core', x1, y1, x2, y2 }, g);
        const mx = (x1 + x2) / 2, my = (y1 + y2) / 2;
        el('path', { class: 'cross', d: `M${mx - 4} ${my - 4}l8 8M${mx + 4} ${my - 4}l-8 8` }, g);
        const hit = el('line', { class: 'hit', x1, y1, x2, y2, 'data-edge': edge.id }, hitL);
        return { g, halo, hit };
      });

      this.vertices = Array.from({ length: board.V }, (_, v) => {
        const [x, y] = pos(v);
        return el('rect', { class: 'vertex', x: x - 4, y: y - 4, width: 8, height: 8 }, vertexL);
      });
    }

    /* opts: {active:[edges], conflict:[edges], cell, vertex} */
    draw(state, opts) {
      const o = opts || {}, b = this.board, v = b.validate(state);
      const active = new Set(o.active || []), conflict = new Set(o.conflict || []);
      this.edges.forEach((n, e) => {
        n.g.setAttribute('class', 'edge ' + CLASS[state[e]]);
        n.halo.setAttribute('class', 'halo' + (conflict.has(e) ? ' bad' : active.has(e) ? ' on' : ''));
      });
      this.cells.forEach((n, k) => {
        const need = b.clue[k];
        let cls = 'cell';
        if (need < 0) cls += ' blank';
        else if (v.count[k] > need) cls += ' over';
        else if (v.count[k] === need) cls += ' done';
        if (o.cell === k) cls += ' focus';
        if (v.solved) cls += ' won';
        n.g.setAttribute('class', cls);
      });
      this.vertices.forEach((n, i) => {
        const d = v.degree[i];
        const dead = d === 1 && b.vertexEdges[i].every((e) => state[e] !== 0);
        n.setAttribute('class', 'vertex' + (d > 2 || dead ? ' bad' : d === 1 ? ' end' : '') + (o.vertex === i ? ' focus' : ''));
      });
      return v;
    }
  }

  /* Steps forwards and backwards through a trace using the recorded state diffs. */
  class Player {
    constructor(onChange) {
      this.onChange = onChange;
      this.speed = 6; // events per second
      this.load([], 0);
    }
    load(trace, E) {
      this.pause();
      this.trace = trace;
      this.state = new Int8Array(E);
      this.pos = 0; // number of events applied
    }
    get event() { return this.pos ? this.trace[this.pos - 1] : null; }
    get playing() { return this.timer != null; }
    seek(target) {
      target = Math.max(0, Math.min(this.trace.length, target));
      while (this.pos < target) for (const [e, , n] of this.trace[this.pos++].ch) this.state[e] = n;
      while (this.pos > target) for (const [e, o] of this.trace[--this.pos].ch) this.state[e] = o;
      this.onChange();
    }
    step(d) { this.pause(); this.seek(this.pos + d); }
    jumpTo(type) {
      this.pause();
      for (let i = this.pos; i < this.trace.length; i++)
        if (this.trace[i].type === type) { this.seek(i + 1); return true; }
      return false;
    }
    play() {
      if (this.playing || !this.trace.length) return;
      if (this.pos >= this.trace.length) this.seek(0);
      let last = performance.now(), due = 1;
      const tick = (now) => {
        due += ((now - last) / 1000) * this.speed;
        last = now;
        const n = Math.floor(due);
        if (n) { due -= n; this.seek(this.pos + n); }
        if (this.pos >= this.trace.length) this.pause();
        else if (this.timer != null) this.timer = requestAnimationFrame(tick);
      };
      this.timer = requestAnimationFrame(tick);
      this.onChange();
    }
    pause() {
      if (this.timer == null) return;
      cancelAnimationFrame(this.timer);
      this.timer = null;
      this.onChange();
    }
  }

  Object.assign(SL, { Renderer, Player });
})(globalThis.SL);

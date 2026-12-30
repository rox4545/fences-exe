/* api.js — the browser side of the Java backend. No algorithms here. */
(function (SL) {
  'use strict';
  SL.solvers = {
    bt1: { id: 'bt1', short: 'BT-1', name: 'Backtracking + Forward Checking', blurb: 'Fixed edge order. Forward-checks only the neighbours of each new edge. Undoes one level at a time.' },
    bt2: { id: 'bt2', short: 'BT-2', name: 'MRV + Propagation + Backjumping', advanced: true, blurb: 'ADVANCED BT: branches on the tightest edge, propagates to a fixpoint, and jumps straight back to the decision that caused a conflict.' },
    bb1: { id: 'bb1', short: 'B&B-1', name: 'DFS Branch-and-Bound', blurb: 'Depth-first. Keeps the best loop so far and cuts any branch whose clue/degree lower bound cannot beat it.' },
    bb2: { id: 'bb2', short: 'B&B-2', name: 'Best-First Branch-and-Bound', blurb: 'Priority queue on the lower bound, which adds a component-connectivity estimate to clue and degree deficits.' },
  };

  async function post(url, body) {
    let res;
    try {
      res = await fetch(url, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) });
    } catch (err) {
      throw new Error('Java server not reachable. Start it with run.bat or run.sh, then open http://localhost:8080');
    }
    let data = null;
    try { data = JSON.parse(await res.text()); } catch (err) { /* empty or not JSON */ }
    if (!data) throw new Error('No answer from a Java server at ' + (location.host || 'this file') + ' (status ' + res.status + '). On your computer, use run.bat or run.sh and open http://localhost:8080');
    if (!res.ok) throw new Error(data.error || 'Server error ' + res.status);
    return data;
  }

  SL.solve = async function (id, puzzle, trace) {
    const data = await post('/api/solve', { algo: id, clues: puzzle.clues, trace });
    // rebuild the decision stack as a linked list
    const nodes = [];
    for (const [edge, value, depth, parent] of data.stacks) nodes.push({ edge, value, depth, parent: nodes[parent] || null });
    for (const ev of data.trace) ev.stack = nodes[ev.stack] || null;
    return data;
  };
  SL.debugRecord = (puzzle) => post('/api/debug', { clues: puzzle.clues });
})((globalThis.SL = globalThis.SL || {}));

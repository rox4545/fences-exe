/* ui.js — modes, controls, live validation, metrics and comparison view. */
(function (SL) {
  'use strict';
  const $ = (id) => document.getElementById(id);
  const IDS = ['bt1', 'bt2', 'bb1', 'bb2'];
  const fmt = (n) => (n == null ? '—' : n.toLocaleString('en-US'));
  const ms = (n) => (n < 10 ? n.toFixed(2) : n < 100 ? n.toFixed(1) : String(Math.round(n)));

  let board, mode = 'user', algo = 'bt2';
  let user, history = [], stroke = null;
  let tool = SL.SELECTED; // SELECTED = draw line, EXCLUDED = cross
  let result = null; // last single solve
  let custom = null;

  const renderer = new SL.Renderer($('board'));
  const player = new SL.Player(() => renderComputer());

  /* ---------- puzzle loading ---------- */
  function fillPuzzleList(selected) {
    const all = custom ? SL.puzzles.concat(custom) : SL.puzzles;
    $('puzzle').innerHTML = '';
    all.forEach((p, i) => $('puzzle').add(new Option(`${i + 1}. ${p.name} [${p.difficulty}]`, i)));
    $('puzzle').value = selected;
  }
  function loadPuzzle(puzzle) {
    board = new SL.Board(puzzle);
    renderer.setBoard(board);
    user = new Int8Array(board.E);
    history = [];
    result = null;
    player.load([], board.E);
    $('compare-out').innerHTML = '<p class="empty">No runs yet. Press <b>RUN ALL 4</b> to race the solvers on this puzzle.</p>';
    $('board-title').textContent = `${puzzle.name} — ${board.R}x${board.C}`;
    render();
  }

  /* ---------- user mode ---------- */
  function setEdge(e, value) {
    if (user[e] === value) return;
    stroke.changes.push([e, user[e]]);
    user[e] = value;
    renderUser(e);
  }
  function edgeAt(ev) {
    const t = document.elementFromPoint(ev.clientX, ev.clientY);
    return t && t.dataset && t.dataset.edge !== undefined ? Number(t.dataset.edge) : null;
  }
  $('board').addEventListener('pointerdown', (ev) => {
    const e = edgeAt(ev);
    if (mode !== 'user' || e === null || (ev.button !== 0 && ev.button !== 2)) return;
    ev.preventDefault();
    // right button = the other tool; repeating a mark clears it
    const pick = ev.button === 2 ? (tool === SL.SELECTED ? SL.EXCLUDED : SL.SELECTED) : tool;
    const value = user[e] === pick ? SL.UNKNOWN : pick;
    stroke = { value, changes: [] };
    setEdge(e, value);
  });
  window.addEventListener('pointermove', (ev) => {
    if (!stroke) return;
    const e = edgeAt(ev);
    if (e !== null) setEdge(e, stroke.value);
  });
  const endStroke = () => {
    if (stroke && stroke.changes.length) history.push(stroke.changes);
    stroke = null;
    $('undo').disabled = !history.length;
  };
  window.addEventListener('pointerup', endStroke);
  window.addEventListener('pointercancel', endStroke);
  $('board').addEventListener('contextmenu', (ev) => ev.preventDefault());

  function undo() {
    const changes = history.pop();
    if (!changes) return;
    for (const [e, old] of changes.reverse()) user[e] = old;
    renderUser();
  }

  function setTool(next) {
    tool = next;
    for (const b of document.querySelectorAll('.tool')) b.setAttribute('aria-pressed', Number(b.dataset.tool) === tool);
    renderUser();
  }
  for (const b of document.querySelectorAll('.tool')) b.onclick = () => setTool(Number(b.dataset.tool));

  function banner(kind, text) {
    const b = $('banner');
    b.className = 'banner ' + kind;
    b.textContent = text;
  }

  function renderUser(active) {
    const v = renderer.draw(user, { active: active === undefined ? [] : [active] });
    $('undo').disabled = !history.length;
    const need = board.clue.reduce((a, k, i) => a + (k < 0 ? 0 : Math.max(0, k - v.count[i])), 0);
    const row = (label, value, bad) => `<li class="${bad ? 'bad' : ''}"><span>${label}</span><b>${value}</b></li>`;
    $('checks').innerHTML =
      row('Clues satisfied', `${v.cluesOk} / ${v.cluesTotal}`) +
      row('Clue edges still needed', need) +
      row('Clues exceeded', v.cluesOver, v.cluesOver) +
      row('Selected edges', v.selected) +
      row('Open ends (degree 1)', v.openEnds) +
      row('Branch points (degree &gt; 2)', v.branches, v.branches) +
      row('Closed loops', v.loops, v.loops > 1 || v.premature) +
      row('Separate open paths', v.paths);
    if (v.solved) banner('win', '★ YOU WIN! One loop, every clue satisfied ★');
    else if (v.branches) banner('bad', 'Branch! A dot cannot have 3 or more lines.');
    else if (v.premature) banner('bad', v.loops > 1 || v.paths ? 'Premature loop: lines are left outside it.' : 'Loop closed too early: clues are not met.');
    else if (v.cluesOver) banner('bad', 'A clue has too many lines.');
    else banner('', tool === SL.SELECTED ? 'DRAW LINE: click or drag edges.' : 'CROSS: click or drag edges.');
    return v;
  }

  /* ---------- computer mode ---------- */
  async function busy(label, job) {
    player.pause();
    $('busy').textContent = label;
    $('busy').hidden = false;
    for (const id of ['solve', 'runall', 'runall2', 'puzzle', 'custom']) $(id).disabled = true;
    for (const b of $('algos').children) b.disabled = true;
    try { await job(); } catch (err) { banner('bad', err.message); console.error(err); }
    $('busy').hidden = true;
    for (const id of ['solve', 'runall', 'runall2', 'puzzle', 'custom']) $(id).disabled = false;
    for (const b of $('algos').children) b.disabled = false;
  }

  function solve(autoplay) {
    busy('SOLVING…', async () => {
      const res = await SL.solve(algo, board.puzzle, true);
      result = res;
      result.id = algo;
      player.load(result.trace, board.E);
      renderComputer();
      if (autoplay) player.play();
    });
  }

  function optimalBadge(m, bestKnown) {
    if (m.status === 'unsat') return ['NO SOLUTION', 'bad'];
    if (m.status === 'limit') return [m.moves == null ? 'LIMIT HIT' : 'UNPROVEN (LIMIT)', 'bad'];
    if (m.proven) return ['OPTIMAL ✓ PROVEN', 'good'];
    if (bestKnown != null) return m.moves === bestKnown ? ['MATCHES MINIMUM', 'good'] : [`NO (+${m.moves - bestKnown})`, 'bad'];
    return ['FIRST FOUND', 'meh'];
  }

  function describeStack(node) {
    const rows = [];
    for (let n = node; n && rows.length < 40; n = n.parent)
      rows.push(`<li class="${n.value === 1 ? 'sel' : 'exc'}"><span>d${n.depth}</span> ${board.edgeName(n.edge)} <b>${n.value === 1 ? 'SELECT' : 'EXCLUDE'}</b></li>`);
    if (node && node.depth > 40) rows.push(`<li>… ${node.depth - 40} older levels</li>`);
    return rows.join('') || '<li class="empty">(root: no decisions yet)</li>';
  }

  function renderComputer() {
    if (mode !== 'computer' || !board) return;
    const ev = player.event, m = result && result.metrics;
    const focus = { cell: ev && ev.cell, vertex: ev && ev.vertex };
    if (ev) {
      if (ev.type === 'CONFLICT') focus.conflict = ev.edges || [];
      else focus.active = ev.edges || (ev.edge != null ? [ev.edge] : []);
    }
    renderer.draw(player.state, focus);

    const atEnd = !!result && player.pos === result.trace.length;
    const counts = atEnd ? [m.nodes, m.propagations, m.backtracks, m.backjumps, m.prunes] : ev ? ev.count : result ? [0, 0, 0, 0, 0] : null;
    $('m-nodes').textContent = counts ? fmt(counts[0]) : '—';
    $('m-props').textContent = counts ? fmt(counts[1]) : '—';
    $('m-back').textContent = counts ? fmt(counts[2]) + ' / ' + fmt(counts[3]) : '—';
    $('m-prunes').textContent = counts ? fmt(counts[4]) : '—';
    $('m-time').textContent = m ? ms(m.runtimeMs) : '—';
    $('m-moves').textContent = result ? fmt(player.state.reduce((a, v) => a + (v === 1), 0)) : '—';
    const [text, cls] = atEnd ? optimalBadge(m) : [result ? 'RUNNING…' : 'NOT RUN', 'meh'];
    $('m-opt').textContent = text;
    $('m-opt').parentElement.className = 'metric wide ' + cls;

    const type = ev ? ev.type : 'READY';
    $('ev-type').textContent = type;
    $('ev-type').className = 'tag t-' + type;
    $('ev-msg').textContent = ev ? ev.msg : result ? 'Press PLAY or STEP to watch the search.' : 'Choose an algorithm and press SOLVE.';
    const stack = ev && ev.stack;
    $('depth').textContent = stack ? stack.depth : 0;
    $('depthbar').style.width = m && m.maxDepth ? (100 * (stack ? stack.depth : 0)) / m.maxDepth + '%' : '0';
    $('stack').innerHTML = describeStack(stack);
    let log = '';
    for (let i = player.pos - 1; i >= Math.max(0, player.pos - 7); i--) {
      const e = result.trace[i];
      log += `<li><span class="tag t-${e.type}">${e.type}</span> <i>#${i + 1}</i> ${e.msg}</li>`;
    }
    $('log').innerHTML = log;

    $('scrub').max = result ? result.trace.length : 0;
    $('scrub').value = player.pos;
    $('pos').textContent = `${fmt(player.pos)} / ${fmt(result ? result.trace.length : 0)}` + (m && m.truncated ? ' (trace capped)' : '');
    $('play').textContent = player.playing ? '❚❚ PAUSE' : '▶ PLAY';
    for (const id of ['play', 'back', 'step', 'rewind', 'end', 'scrub', 'jump']) $(id).disabled = !result;

    if (atEnd && m.status === 'solved') banner('win', `★ SOLVED by ${SL.solvers[result.id].short}: ${m.moves} edges ★`);
    else if (atEnd) banner('bad', m.status === 'unsat' ? 'No solution exists for this puzzle.' : 'Stopped at the search limit.');
    else banner('', `${SL.solvers[algo].short} — ${SL.solvers[algo].name}`);
  }

  /* ---------- comparison ---------- */
  function runAll() {
    busy('RACING 4 SOLVERS…', async () => {
      const rows = [];
      for (const id of IDS) rows.push({ solver: SL.solvers[id], m: (await SL.solve(id, board.puzzle, false)).metrics });
      const proven = rows.find((r) => r.m.proven && r.m.status === 'solved');
      const bestKnown = proven ? proven.m.moves : null;
      const cols = [
        ['Runtime (ms)', (m) => m.runtimeMs, ms],
        ['Nodes expanded', (m) => m.nodes, fmt],
        ['Propagation steps', (m) => m.propagations, fmt],
        ['Backtracks + jumps', (m) => m.backtracks + m.backjumps, fmt, (m) => `${fmt(m.backtracks)} + ${fmt(m.backjumps)}`],
        ['Prunes', (m) => m.prunes, fmt],
        ['Selected edges (moves)', (m) => m.moves, fmt],
      ];
      let html = '<div class="scroll"><table><thead><tr><th>Algorithm</th>' + cols.map((c) => `<th>${c[0]}</th>`).join('') + '<th>Optimal?</th></tr></thead><tbody>';
      for (const { solver, m } of rows) {
        const [text, cls] = optimalBadge(m, bestKnown);
        html += `<tr class="${solver.id}"><th><i></i>${solver.short}${solver.advanced ? ' <em>ADV</em>' : ''}<small>${solver.name}</small></th>` +
          cols.map(([, get, f, show]) => `<td>${show ? show(m) : get(m) == null ? '—' : f(get(m))}</td>`).join('') +
          `<td><span class="tag ${cls}">${text}</span></td></tr>`;
      }
      html += '</tbody></table></div><div class="charts">';
      for (const [label, get, f] of cols) {
        const max = Math.max(...rows.map((r) => get(r.m) || 0));
        html += `<figure><figcaption>${label}</figcaption><div class="bars">` +
          rows.map(({ solver, m }) => {
            const v = get(m);
            const h = max && v ? Math.max(3, (100 * v) / max) : 0;
            return `<div class="bar ${solver.id}"><b>${v == null ? '—' : f(v)}</b><div><i style="height:${h}%"></i></div><span>${solver.short}</span></div>`;
          }).join('') + '</div></figure>';
      }
      html += '</div><p class="note">Lower bars are better (for moves: shorter loop). Runtime is the median of 5 trace-free runs; very small times are noisy. ' +
        'A node is one branch assignment tried. Limits: 8 s or 1.5M nodes per solver.</p>';
      $('compare-out').innerHTML = html;
      $('compare').scrollIntoView({ behavior: 'smooth' });
    });
  }

  /* ---------- wiring ---------- */
  function render() { if (mode === 'user') renderUser(); else renderComputer(); }
  function setMode(next) {
    mode = next;
    player.pause();
    document.body.dataset.mode = mode;
    for (const t of document.querySelectorAll('.tab')) t.setAttribute('aria-selected', t.dataset.mode === mode);
    render();
  }
  for (const t of document.querySelectorAll('.tab')) t.onclick = () => setMode(t.dataset.mode);

  for (const id of IDS) {
    const s = SL.solvers[id];
    const btn = document.createElement('button');
    btn.className = 'btn algo ' + id;
    btn.dataset.id = id;
    btn.innerHTML = `${s.short}${s.advanced ? ' <em>ADV</em>' : ''}<small>${s.name}</small>`;
    btn.onclick = () => selectAlgo(id);
    $('algos').appendChild(btn);
  }
  function selectAlgo(id) {
    algo = id;
    for (const b of $('algos').children) b.setAttribute('aria-pressed', b.dataset.id === id);
    $('blurb').textContent = SL.solvers[id].blurb;
    if (board) {
      result = null;
      player.load([], board.E);
      renderComputer();
    }
  }

  $('puzzle').onchange = () => loadPuzzle(SL.parsePuzzle(SL.puzzles.concat(custom || [])[$('puzzle').value]));
  $('undo').onclick = undo;
  $('reset-user').onclick = () => { user.fill(0); history = []; renderUser(); };
  $('check').onclick = () => {
    const v = renderUser();
    if (v.solved) return;
    const why = [];
    if (v.cluesOk < v.cluesTotal) why.push(`${v.cluesTotal - v.cluesOk} clue(s) unmet`);
    if (v.branches) why.push('a branch point');
    if (!v.selected) why.push('no lines yet');
    else if (v.paths) why.push('the loop is not closed');
    if (v.loops + v.paths > 1) why.push('more than one segment');
    banner('bad', 'Not solved yet: ' + why.join(', ') + '.');
  };
  $('solve').onclick = () => solve(true);
  $('runall').onclick = $('runall2').onclick = runAll;
  $('play').onclick = () => (player.playing ? player.pause() : player.play());
  $('step').onclick = () => player.step(1);
  $('back').onclick = () => player.step(-1);
  $('rewind').onclick = () => player.step(-Infinity);
  $('end').onclick = () => player.step(Infinity);
  $('scrub').oninput = () => { player.pause(); player.seek(Number($('scrub').value)); };
  $('jump').onchange = () => {
    const type = $('jump').value;
    $('jump').value = '';
    if (type && !player.jumpTo(type)) $('ev-msg').textContent = `No later ${type} event in this trace.`;
  };
  const setSpeed = () => {
    player.speed = Math.round(Math.pow(1000, $('speed').value / 100));
    $('speed-val').textContent = player.speed + ' ev/s';
  };
  $('speed').oninput = setSpeed;

  $('custom').onclick = () => {
    const p = board.puzzle;
    $('json').value = '{\n  "name": "My puzzle",\n  "clues": [\n' + p.clues.map((r) => '    ' + JSON.stringify(r)).join(',\n') + '\n  ]\n}';
    $('json-error').textContent = '';
    $('dialog').showModal();
  };
  $('file').onchange = () => {
    const f = $('file').files[0];
    if (f) f.text().then((t) => ($('json').value = t));
    $('file').value = '';
  };
  $('load-json').onclick = () => {
    try {
      custom = SL.parsePuzzle($('json').value);
      fillPuzzleList(SL.puzzles.length);
      loadPuzzle(custom);
      $('dialog').close();
    } catch (err) { $('json-error').textContent = 'Could not load: ' + err.message; }
  };
  $('close-json').onclick = $('cancel-json').onclick = () => $('dialog').close();

  document.addEventListener('keydown', (ev) => {
    if ($('dialog').open || /INPUT|SELECT|TEXTAREA/.test(ev.target.tagName)) return;
    if (mode === 'user') {
      if ((ev.ctrlKey || ev.metaKey) && ev.key === 'z') { ev.preventDefault(); undo(); }
      else if (ev.key.toLowerCase() === 'l') setTool(SL.SELECTED);
      else if (ev.key.toLowerCase() === 'x') setTool(SL.EXCLUDED);
    } else if (result) {
      if (ev.key === ' ') { ev.preventDefault(); $('play').click(); if (ev.target.tagName === 'BUTTON') ev.target.blur(); }
      if (ev.key === 'ArrowRight') { ev.preventDefault(); player.step(1); }
      if (ev.key === 'ArrowLeft') { ev.preventDefault(); player.step(-1); }
    }
  });

  setSpeed();
  selectAlgo(algo);
  fillPuzzleList(0);
  loadPuzzle(SL.parsePuzzle(SL.puzzles[0]));
  setMode('user');
})(globalThis.SL);

(function (SL) {
  'use strict';
  const $ = (id) => document.getElementById(id);
  const renderer = new SL.Renderer($('board'));
  let run;
  const player = new SL.Player(draw);

  const lines = {};
  function showCode(code) {
    if ($('code').children.length) return;
    for (const [id, text] of code) {
      const li = document.createElement('li');
      li.textContent = text || ' ';
      $('code').appendChild(li);
      if (id) lines[id] = li;
    }
  }

  async function load(i) {
    player.pause();
    const puzzle = SL.parsePuzzle(SL.puzzles[i]);
    $('note').textContent = 'Running BT-1 in Java…';
    try {
      const data = await SL.debugRecord(puzzle);
      showCode(data.code);
      run = { board: new SL.Board(puzzle), steps: data.steps, capped: data.capped };
    } catch (err) {
      $('note').textContent = err.message;
      return;
    }
    renderer.setBoard(run.board);
    player.load(run.steps, run.board.E);
    player.speed = Number($('speed').value);
    draw();
  }

  function draw() {
    if (!run) return;
    const st = player.event, b = run.board;
    renderer.draw(player.state, st ? {
      active: st.conflict ? [] : st.active, conflict: st.conflict ? st.active || [] : [], cell: st.cell, vertex: st.vertex,
    } : {});

    for (const id in lines) lines[id].className = '';
    if (st) {
      const li = lines[st.line];
      li.className = st.conflict ? 'now bad' : 'now';
      const box = $('code');
      box.scrollTop = li.offsetTop - box.offsetTop - box.clientHeight / 2;
    }
    $('note').textContent = st ? st.note : 'Press STEP to run the first line.';
    $('note').className = 'banner' + (st && st.conflict ? ' bad' : '');

    const v = (st && st.vars) || {};
    const name = (e) => (e == null ? '—' : b.edgeName(e));
    const rows = [
      ['position', v.position], ['edgeNo', name(v.edgeNo)], ['choice', v.choice == null ? null : v.choice === 1 ? 'SELECTED' : 'EXCLUDED'],
      ['checkpoint', v.checkpoint], ['result', v.result], ['problem', v.problem], ['s.trail.size()', st ? st.trail.length : 0],
      ['nodes', st ? st.nodes : 0], ['prunes', st ? st.prunes : 0], ['backtracks', st ? st.backtracks : 0],
    ];
    $('vars').innerHTML = rows.map(([k, x]) => `<tr><th>${k}</th><td>${x == null ? '—' : x}</td></tr>`).join('');
    $('trail').textContent = st && st.trail.length ? '[ ' + st.trail.map((e) => b.edgeName(e)).join(', ') + ' ]' : '[ ]';
    $('calls').innerHTML = ((st && st.stack) || []).map((f, i) =>
      `<li>#${i + 1} backtrack(${f.pos})${f.e == null ? '' : ' — ' + name(f.e) + (f.value == null ? '' : ' = ' + (f.value === 1 ? 'line' : 'cross'))}</li>`).reverse().join('');

    $('pos').textContent = `step ${player.pos} of ${run.steps.length}` + (run.capped ? ' (recording capped)' : '');
    $('scrub').max = run.steps.length;
    $('scrub').value = player.pos;
    $('play').textContent = player.playing ? '❚❚ PAUSE' : '▶ PLAY';
  }

  /* jump to the next step that satisfies a test */
  function seekNext(test) {
    player.pause();
    for (let i = player.pos; i < run.steps.length; i++) if (test(run.steps[i])) return player.seek(i + 1);
    player.seek(run.steps.length);
  }

  SL.puzzles.forEach((p, i) => $('puzzle').add(new Option(p.name, i)));
  $('puzzle').onchange = () => load(Number($('puzzle').value));
  $('step').onclick = () => player.step(1);
  $('back').onclick = () => player.step(-1);
  $('rewind').onclick = () => player.step(-Infinity);
  $('play').onclick = () => (player.playing ? player.pause() : player.play());
  $('guess').onclick = () => seekNext((s) => s.branch);
  $('conflict').onclick = () => seekNext((s) => s.conflict);
  $('scrub').oninput = () => { player.pause(); player.seek(Number($('scrub').value)); };
  $('speed').onchange = () => { player.speed = Number($('speed').value); };
  document.addEventListener('keydown', (ev) => {
    if (/SELECT|INPUT/.test(ev.target.tagName)) return;
    if (ev.key === 'ArrowRight') { ev.preventDefault(); player.step(1); }
    if (ev.key === 'ArrowLeft') { ev.preventDefault(); player.step(-1); }
  });
  load(0);
})(globalThis.SL);

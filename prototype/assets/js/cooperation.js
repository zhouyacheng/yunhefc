(function () {
  const Y = window.YHFC;
  const $ = (selector, root) => (root || document).querySelector(selector);
  const esc = Y.escapeHtml;
  const BLOCK_SIZE = 11;

  document.addEventListener('DOMContentLoaded', () => {
    if (document.body.dataset.page === 'cooperation') initCooperation();
  });

  // 原型演示（02 §5.21 C20）：公开只读；Web C20 与小程序 MP22 使用 ECharts，原型用 CSS 近似。
  function initCooperation() {
    const host = $('#cooperation-content');
    if (!host) return;
    const roster = Y.DATA.cooperationPlayers || [];
    const rawCells = Y.DATA.cooperationCells || [];
    const byJersey = new Map(roster.map((player) => [player.jersey, player]));
    const rowAssists = new Map();
    const colAssisted = new Map();
    const counts = new Map();
    rawCells.forEach(([from, to, count]) => {
      if (!byJersey.has(from) || !byJersey.has(to)) return;
      rowAssists.set(from, (rowAssists.get(from) || 0) + count);
      colAssisted.set(to, (colAssisted.get(to) || 0) + count);
      counts.set(`${from}:${to}`, count);
    });
    const guestCells = Y.DATA.cooperationGuestCells || [];
    let guestCellAssists = 0;
    guestCells.forEach(([from, to, count]) => {
      guestCellAssists += count;
      if (byJersey.has(from)) rowAssists.set(from, (rowAssists.get(from) || 0) + count);
      if (byJersey.has(to)) colAssisted.set(to, (colAssisted.get(to) || 0) + count);
    });
    const players = roster
      .filter((player) => rowAssists.has(player.jersey) || colAssisted.has(player.jersey))
      .map((player) => ({
        ...player,
        assists: rowAssists.get(player.jersey) || 0,
        assistedGoals: colAssisted.get(player.jersey) || 0
      }))
      .sort((a, b) => (b.assists - a.assists)
        || (b.assistedGoals - a.assistedGoals)
        || (a.jersey - b.jersey));
    const totalAssists = rawCells.reduce((sum, cell) => sum + cell[2], 0) + guestCellAssists;
    const guestInvolved = guestCellAssists;
    const guestHint = guestInvolved > 0
      ? `另有 ${guestInvolved} 次助攻涉及外挂球员，已计入对应球员总计，不在矩阵与前 5 名球员中展示`
      : '';
    const guestHintHtml = guestHint ? `<p class="coop-hint">${esc(guestHint)}</p>` : '';
    if (!players.length) {
      host.innerHTML = `<section class="container section">
        <header class="section-head"><div><h2>相互配合</h2><p class="muted">全部已结束比赛 · 助攻配合矩阵与前 5 名球员</p></div></header>
        ${guestHintHtml}
        <div class="empty-state card"><p class="muted">暂无助攻配合数据</p></div>
      </section>`;
      return;
    }
    const rowChunks = chunk(players, BLOCK_SIZE);
    const columnChunks = rowChunks;
    const matrixHtml = rowChunks.map((rowPlayers, chunkIndex) => {
      const blocks = columnChunks.map((columns, blockIndex) => `
        <table class="coop-block">
          ${chunkIndex === 0 ? `<tr><th class="coop-band coop-band--to" colspan="${columns.length + (blockIndex === 0 ? 1 : 0)}">到<span class="coop-band__hint">进球者</span></th></tr>` : ''}
          <tr>${blockIndex === 0 ? '<th class="coop-corner"></th>' : ''}${columns.map((column) => `<th class="coop-jersey">${column.jersey}</th>`).join('')}</tr>
          ${rowPlayers.map((row) => `<tr>
            ${blockIndex === 0 ? `<th class="coop-row-label"><span class="coop-row-label__number">${row.jersey}</span>${esc(row.name)}</th>` : ''}
            ${columns.map((column) => {
              const self = row.jersey === column.jersey;
              const count = self ? 0 : (counts.get(`${row.jersey}:${column.jersey}`) || 0);
              const heat = self ? 0 : heatLevel(count);
              const title = self || !count ? '' : ` title="${esc(row.jersey)} ${esc(row.name)} 助攻 ${esc(column.jersey)} ${esc(column.name)} ${count} 次"`;
              return `<td class="coop-cell ${self ? 'coop-cell--self' : heat > 0 ? `coop-cell--heat-${heat}` : ''}"${title}>${count || ''}</td>`;
            }).join('')}
          </tr>`).join('')}
        </table>`).join('');
      const totals = `<table class="coop-block coop-total-column">
        ${chunkIndex === 0 ? '<tr><th class="coop-band coop-band--total">总计</th></tr><tr><th class="coop-jersey coop-jersey--empty"></th></tr>' : '<tr><th class="coop-jersey coop-jersey--empty"></th></tr>'}
        ${rowPlayers.map((row) => `<tr><td class="coop-cell coop-total-cell">${row.assists}</td></tr>`).join('')}
      </table>`;
      return `<div class="coop-block-row"><div class="coop-axis-label">从</div>${blocks}${totals}</div>`;
    }).join('');
    const totalsRow = `<div class="coop-block-row coop-total-row">
      <div class="coop-axis-label">总计</div>
      ${columnChunks.map((columns, chunkIndex) => `<table class="coop-block"><tr>${chunkIndex === 0 ? '<th class="coop-corner"></th>' : ''}${columns.map((column) => `<td class="coop-cell coop-total-cell">${column.assistedGoals}</td>`).join('')}</tr></table>`).join('')}
      <table class="coop-block coop-total-column"><tr><td class="coop-cell coop-grand-total">${totalAssists}</td></tr></table>
    </div>`;

    const topRows = [];
    for (let i = 0; i < players.length; i++) {
      for (let j = i + 1; j < players.length; j++) {
        const first = players[i];
        const second = players[j];
        const firstToSecond = counts.get(`${first.jersey}:${second.jersey}`) || 0;
        const secondToFirst = counts.get(`${second.jersey}:${first.jersey}`) || 0;
        const total = firstToSecond + secondToFirst;
        if (total > 0) {
          topRows.push({ first, second, total, firstToSecond, secondToFirst });
        }
      }
    }
    // 演示数据以球衣号作为球员唯一 ID，min/max jersey 同时承担 playerId 决胜。
    const minJersey = (row) => Math.min(row.first.jersey, row.second.jersey);
    const maxJersey = (row) => Math.max(row.first.jersey, row.second.jersey);
    topRows.sort((a, b) => (b.total - a.total)
      || (minJersey(a) - minJersey(b))
      || (maxJersey(a) - maxJersey(b)));
    const top5 = topRows.slice(0, 5);
    const maxTotal = Math.max(1, ...top5.map((row) => row.total));
    const chartHtml = top5.length ? top5.map((row) => {
      const width = Math.round((row.total / maxTotal) * 100);
      const forward = Math.round((row.firstToSecond / Math.max(1, row.total)) * 100);
      return `<div style="display:flex;align-items:center;gap:12px;margin:8px 0">
        <span style="flex:0 0 180px;font-size:12px">${row.first.jersey} ${esc(row.first.name)} ⇄ ${row.second.jersey} ${esc(row.second.name)}</span>
        <span style="flex:1;display:flex;height:16px;border-radius:4px;overflow:hidden;background:#eef2f7">
          <i title="→ 前者助攻后者 ${row.firstToSecond}" style="width:${(width * forward) / 100}%;background:#2a78d6"></i>
          <i title="← 后者助攻前者 ${row.secondToFirst}" style="width:${(width * (100 - forward)) / 100}%;background:#eb6834"></i>
        </span>
        <span class="muted small" style="flex:0 0 28px;text-align:right">${row.total}</span>
      </div>`;
    }).join('') : '';
    const topTable = top5.length ? `<table class="coop-top-table">
      <thead><tr><th>球员</th><th class="coop-num">总数</th><th class="coop-num"><i class="coop-dot coop-dot--forward"></i>→</th><th class="coop-num"><i class="coop-dot coop-dot--backward"></i>←</th></tr></thead>
      <tbody>${top5.map((row, index) => `<tr><th><span class="coop-rank ${index === 0 ? 'coop-rank--top' : ''}">${index + 1}</span>${esc(row.first.name)} ⇄ ${esc(row.second.name)}</th><td class="coop-num coop-num--total">${row.total}</td><td class="coop-num">${row.firstToSecond}</td><td class="coop-num">${row.secondToFirst}</td></tr>`).join('')}</tbody>
    </table>` : '<p class="muted">暂无前 5 组合数据</p>';

    host.innerHTML = `<section class="container section">
      <header class="section-head">
        <div>
          <h2>相互配合</h2>
          <p class="muted">全部已结束比赛 · 助攻配合矩阵与前 5 名球员</p>
          <p class="muted small">原型用 CSS 近似图表；Web C20 与小程序 MP22 使用 ECharts。</p>
        </div>
      </header>
      ${guestHintHtml}
      <div class="card coop-section">
        <div class="section-head coop-head">
          <div>
            <h2>相互配合矩阵</h2>
            <p class="muted small">行「从」= 助攻者 · 列「到」= 进球者</p>
          </div>
          <div class="coop-kpis"><span><b>${players.length}</b> 名球员</span><span><b>${totalAssists}</b> 次助攻</span></div>
        </div>
        <div class="coop-legend">
          <span class="coop-legend__title">配合次数</span>
          <span><i class="coop-swatch coop-swatch--1"></i>1–2</span>
          <span><i class="coop-swatch coop-swatch--2"></i>3–5</span>
          <span><i class="coop-swatch coop-swatch--3"></i>6–9</span>
          <span><i class="coop-swatch coop-swatch--4"></i>10+</span>
          <span><i class="coop-swatch coop-swatch--self"></i>自身</span>
          <span class="coop-legend__zero">空白 = 0</span>
        </div>
        <div class="coop-matrix">${matrixHtml}${totalsRow}</div>
      </div>
      <div class="card coop-section">
        <div class="section-head coop-head"><div><h2>相互配合前 5 名球员</h2><p class="muted small">双向助攻总数最高的 5 组搭档</p></div></div>
        ${top5.length ? `<div class="coop-chart-panel">${chartHtml}<p class="muted small coop-chart-legend"><i class="coop-dot coop-dot--forward"></i>→ 前者助攻后者 <i class="coop-dot coop-dot--backward"></i>← 后者助攻前者</p></div>` : ''}
        ${topTable}
      </div>
    </section>`;
  }

  function heatLevel(count) {
    if (count <= 0) return 0;
    if (count <= 2) return 1;
    if (count <= 5) return 2;
    if (count <= 9) return 3;
    return 4;
  }

  function chunk(items, size) {
    const chunks = [];
    for (let index = 0; index < items.length; index += size) {
      chunks.push(items.slice(index, index + size));
    }
    return chunks;
  }
})();

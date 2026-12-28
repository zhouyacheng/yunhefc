(function () {
  const Y = window.YHFC;
  const $ = (selector, root) => (root || document).querySelector(selector);
  const esc = Y.escapeHtml;
  const COLORS = ['#2a78d6', '#eb6834', '#1baf7a', '#eda100'];
  const POSITIONS = [
    { code: 'GOALKEEPER', label: '门将' },
    { code: 'DEFENDER', label: '后卫' },
    { code: 'MIDFIELDER', label: '中场' },
    { code: 'FORWARD', label: '前锋' }
  ];

  const sumGoalsAssists = (rows) => rows.reduce(
    (sum, row) => ({ goals: sum.goals + row.goals, assists: sum.assists + row.assists }),
    { goals: 0, assists: 0 }
  );

  document.addEventListener('DOMContentLoaded', () => {
    if (document.body.dataset.page === 'dashboard') initDashboard();
  });

  // 原型演示（02 §5.20 C19）：只读聚合；小程序/Web 正式实现使用 ECharts，原型用 CSS 近似。
  function initDashboard() {
    const host = $('#dashboard-content');
    if (!host) return;

    const canView = !Y.isVisitor() && !Y.isPending()
      && ['PLAYER', 'ADMIN'].includes(Y.userRole()) && Y.hasPermission('dashboard:view:any');
    if (!canView) {
      host.innerHTML = `<section class="container section">
        <div class="empty-state card"><h2>登录后查看球队看板</h2><p class="muted">球队看板仅持 dashboard:view:any 的正式球员与管理员可见。</p></div>
      </section>`;
      return;
    }

    const roster = Y.state.players.filter((player) => player.type === 'PLAYER' && player.status === 'ACTIVE');
    const guests = Y.state.players.filter((player) => player.type === 'GUEST' && player.status === 'ACTIVE');
    const seasonData = Y.DATA.dashboardSeasonGoalsAssists || [];
    const monthlyGoalsData = Y.DATA.dashboardMonthlyGoalsAssists || [];
    const ledger = Y.DATA.dashboardMonthlyLedger || [];
    const registrations = Y.DATA.dashboardMatchRegistrations || [];
    const windowText = ledger.length
      ? `${ledger[0].month} 至 ${ledger[ledger.length - 1].month}`
      : '近 12 个月';
    const seasonTotals = sumGoalsAssists(seasonData);
    const monthlyTotals = sumGoalsAssists(monthlyGoalsData);
    const totalGoals = seasonTotals.goals;
    const totalAssists = seasonTotals.assists;
    const monthlyGoals = monthlyTotals.goals;
    const monthlyAssists = monthlyTotals.assists;
    const totalIncome = ledger.reduce((sum, row) => sum + row.income, 0);
    const totalExpense = ledger.reduce((sum, row) => sum + row.expense, 0);
    const charts = (Y.state.settings && Y.state.settings.dashboardCharts) || {};
    const show = (key) => charts[key] !== false;
    const cards = [
      ['positions', () => positionCard(roster)],
      ['goals', () => monthlyCard('赛季进球 / 助攻', `进球 ${totalGoals} · 助攻 ${totalAssists}`, seasonData, 'goals', 'assists', '进球', '助攻', false, (row) => `${row.season}赛季`)],
      ['monthlyGoals', () => monthlyCard('月度进球 / 助攻', `近 12 个月 · 进球 ${monthlyGoals} · 助攻 ${monthlyAssists}`, monthlyGoalsData, 'goals', 'assists', '进球', '助攻', false)],
      ['registrations', () => registrationCard(registrations)],
      ['regions', () => regionCard(roster)],
      ['ledger', () => monthlyCard('每月账本收支', `收入 ¥${money(totalIncome)} · 支出 ¥${money(totalExpense)}`, ledger, 'income', 'expense', '收入', '支出', true)]
    ].filter(([key]) => show(key)).map(([, render]) => render()).join('');

    host.innerHTML = `<section class="container section">
      <header class="section-head">
        <div>
          <h2>球队看板</h2>
          <p class="muted">运营数据一览 · 近 12 个月统计窗口 ${esc(windowText)}</p>
          <p class="muted small">原型用 CSS 近似图表；Web C19 与小程序 MP21 使用 ECharts。</p>
        </div>
      </header>
      ${cards
        ? `<div style="display:grid;grid-template-columns:repeat(auto-fit,minmax(300px,1fr));gap:16px">${memberCard(roster.length, guests.length)}${cards}</div>`
        : `<div style="display:grid;grid-template-columns:repeat(auto-fit,minmax(300px,1fr));gap:16px">${memberCard(roster.length, guests.length)}</div>
           <div class="empty-state card" style="margin-top:16px"><p class="muted">管理员暂未开放看板图表</p></div>`}
    </section>`;
  }

  function memberCard(formalCount, guestCount) {
    const item = (label, count) => `<div style="flex:1;min-width:120px;padding:12px 14px;border-radius:10px;background:#f8fafc">
        <div class="muted small">${label}</div>
        <div style="margin-top:4px;font-size:22px;font-weight:600">${count} <span class="muted small">人</span></div>
      </div>`;
    return `<div style="grid-column:1/-1">${card('人员统计', '', `
      <div style="display:flex;gap:12px;flex-wrap:wrap">
        ${item('正式队员', formalCount)}
        ${item('外挂', guestCount)}
      </div>`)}</div>`;
  }

  function positionCard(roster) {
    const counts = POSITIONS.map((position) => ({
      ...position,
      count: roster.filter((player) => player.position === position.code).length
    }));
    const total = counts.reduce((sum, row) => sum + row.count, 0);
    if (!total) {
      return card('位置分布', '共 0 名正式球员', '<p class="muted">暂无在册正式球员</p>');
    }
    let acc = 0;
    const stops = counts.map((row, index) => {
      const start = (acc / total) * 100;
      acc += row.count;
      return `${COLORS[index]} ${start}% ${(acc / total) * 100}%`;
    });
    return card('位置分布', `共 ${total} 名正式球员`, `
      <div style="display:flex;align-items:center;gap:16px;flex-wrap:wrap">
        <div style="width:140px;height:140px;border-radius:50%;background:conic-gradient(${stops.join(',')});position:relative">
          <div style="position:absolute;inset:34px;border-radius:50%;background:#fff;display:flex;align-items:center;justify-content:center;font-weight:600">${total} 人</div>
        </div>
        <div style="display:flex;flex-direction:column;gap:6px">
          ${counts.map((row, index) => `<span class="muted small"><i style="display:inline-block;width:10px;height:10px;border-radius:50%;background:${COLORS[index]};margin-right:6px"></i>${row.label} ${row.count} 人</span>`).join('')}
        </div>
      </div>`);
  }

  function monthlyCard(title, summary, rows, firstKey, secondKey, firstLabel, secondLabel, isMoney, labelOf) {
    const max = Math.max(1, ...rows.map((row) => Math.max(row[firstKey], row[secondKey])));
    const body = rows.length ? `<div style="display:flex;align-items:flex-end;gap:6px;height:160px">
      ${rows.map((row) => `<div style="flex:1;display:flex;flex-direction:column;align-items:center;gap:2px">
        <div style="display:flex;align-items:flex-end;gap:2px;height:130px">
          <i title="${firstLabel} ${row[firstKey]}" style="width:8px;height:${(row[firstKey] / max) * 100}%;min-height:2px;background:${COLORS[0]};border-radius:3px 3px 0 0"></i>
          <i title="${secondLabel} ${row[secondKey]}" style="width:8px;height:${(row[secondKey] / max) * 100}%;min-height:2px;background:${COLORS[1]};border-radius:3px 3px 0 0"></i>
        </div>
        <span class="muted" style="font-size:10px">${labelOf ? labelOf(row) : `${Number(row.month.split('-')[1])}月`}</span>
      </div>`).join('')}
    </div>` : '<p class="muted">暂无数据</p>';
    const legend = `<div class="muted small" style="margin-top:6px"><i style="display:inline-block;width:10px;height:10px;border-radius:50%;background:${COLORS[0]};margin-right:4px"></i>${firstLabel} <i style="display:inline-block;width:10px;height:10px;border-radius:50%;background:${COLORS[1]};margin:0 4px 0 12px"></i>${secondLabel}${isMoney ? '（元）' : ''}</div>`;
    return card(title, summary, body + legend);
  }

  function registrationCard(rows) {
    const max = Math.max(1, ...rows.map((row) => row.formalCount + row.guestCount));
    const body = rows.length ? `<div style="display:flex;align-items:flex-end;gap:6px;height:160px">
      ${rows.map((row) => `<div style="flex:1;display:flex;flex-direction:column;align-items:center;gap:2px">
        <div style="display:flex;flex-direction:column;justify-content:flex-end;width:14px;height:130px">
          <i title="外挂 ${row.guestCount}" style="height:${(row.guestCount / max) * 100}%;min-height:${row.guestCount ? 2 : 0}px;background:${COLORS[1]};border-radius:3px 3px 0 0"></i>
          <i title="正式 ${row.formalCount}" style="height:${(row.formalCount / max) * 100}%;min-height:${row.formalCount ? 2 : 0}px;background:${COLORS[0]}"></i>
        </div>
        <span class="muted" style="font-size:10px">第${row.seasonMatchNo}场</span>
      </div>`).join('')}
    </div>` : '<p class="muted">暂无已结束比赛</p>';
    const formal = rows.reduce((sum, row) => sum + row.formalCount, 0);
    const guest = rows.reduce((sum, row) => sum + row.guestCount, 0);
    return card('每场报名人数', `近 ${rows.length} 场 · 正式 ${formal} / 外挂 ${guest}`, body
      + `<div class="muted small" style="margin-top:6px"><i style="display:inline-block;width:10px;height:10px;border-radius:50%;background:${COLORS[0]};margin-right:4px"></i>正式 <i style="display:inline-block;width:10px;height:10px;border-radius:50%;background:${COLORS[1]};margin:0 4px 0 12px"></i>外挂</div>`);
  }

  function regionCard(roster) {
    const counts = {};
    roster.forEach((player) => {
      const key = player.region || '未填写';
      counts[key] = (counts[key] || 0) + 1;
    });
    const rows = Object.entries(counts).sort((a, b) => b[1] - a[1] || a[0].localeCompare(b[0]));
    const max = Math.max(1, ...rows.map(([, count]) => count));
    const body = rows.length ? rows.map(([name, count]) => `<div style="display:flex;align-items:center;gap:8px;margin:6px 0">
      <span class="small" style="width:64px;text-align:right">${esc(name)}</span>
      <div style="flex:1;height:10px;background:#eef2f7;border-radius:5px;overflow:hidden"><i style="display:block;height:100%;width:${(count / max) * 100}%;background:${COLORS[0]};border-radius:5px"></i></div>
      <span class="muted small" style="width:40px">${count} 人</span>
    </div>`).join('') : '<p class="muted">暂无地区数据</p>';
    return card('地区分布', `覆盖 ${rows.length} 个地区`, body);
  }

  function card(title, summary, body) {
    return `<article class="card" style="padding:16px">
      <div style="display:flex;justify-content:space-between;gap:8px;align-items:baseline;flex-wrap:wrap">
        <b>${esc(title)}</b><span class="muted small">${esc(summary)}</span>
      </div>
      <div style="margin-top:12px">${body}</div>
    </article>`;
  }

  function money(value) {
    return Number(value).toFixed(2).replace(/\B(?=(\d{3})+(?!\d))/g, ',');
  }
})();

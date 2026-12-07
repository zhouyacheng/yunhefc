(function () {
  const Y = window.YHFC;
  const $ = (selector, root) => (root || document).querySelector(selector);
  const esc = Y.escapeHtml;
  const OUTFIELD = [
    { code: 'DEFENDER', label: '后卫' },
    { code: 'MIDFIELDER', label: '中场' },
    { code: 'FORWARD', label: '前锋' }
  ];

  document.addEventListener('DOMContentLoaded', () => {
    if (document.body.dataset.page === 'fixedgroup') initFixedGroup();
  });

  // 原型演示（02 §5.18 C17）：最新已公示季度固定小组，仅正式球员与管理员可见；
  // 一组…八组 + 机动池，四项统计为生成时快照；纯只读（P-191）。
  function initFixedGroup() {
    const host = $('#fixedgroup-content');
    if (!host) return;

    const canView = !Y.isVisitor() && !Y.isPending() && ['PLAYER', 'ADMIN'].includes(Y.userRole());
    if (!canView) {
      host.innerHTML = `<section class="container section">
        <div class="empty-state card"><h2>登录后查看固定小组</h2><p class="muted">季度固定小组仅对球队成员开放，仅正式球员与管理员可见。</p></div>
      </section>`;
      return;
    }

    const cycle = (Y.state.fixedGroupCycles || []).find((item) => Number(item.status) === 1);
    if (!cycle) {
      host.innerHTML = `<section class="container section">
        <div class="empty-state card"><h2>本季度分组尚未公示</h2><p class="muted">管理员公示后会展示在这里。</p></div>
      </section>`;
      return;
    }

    const groups = cycle.groups || [];
    const pool = cycle.pool || [];
    host.innerHTML = `<section class="container section">
      <header class="section-head">
        <div>
          <h2>季度固定小组 · ${esc(cycle.quarter)}</h2>
          <p class="muted">统计窗口 ${esc(cycle.statsWindow.start)} 至 ${esc(cycle.statsWindow.end)} · 公示于 ${esc(cycle.publishedAt)}</p>
          <p class="muted small">统计为生成时快照，不随球员后续资料变化</p>
        </div>
      </header>
      <div class="card" style="padding:12px 16px;margin-bottom:16px">
        <b>每季度重新分组，公示后锁定</b>
        <p class="muted small" style="margin:4px 0 0">成员展示姓名、号码、位置、四项统计与周期内排名；组内标注后卫/中场/前锋覆盖，位置缺口显示告警徽标。</p>
      </div>
      <div style="display:grid;grid-template-columns:repeat(auto-fit,minmax(240px,1fr));gap:12px">
        ${groups.map(groupCard).join('')}
      </div>
      <section style="margin-top:20px">
        <div class="section-head"><div><h2>机动池</h2><p class="muted">${pool.length} 人 · 按周期排名</p></div></div>
        <div class="card" style="padding:12px">
          ${pool.map(memberRow).join('') || '<span class="muted">无机动池成员</span>'}
        </div>
      </section>
      <p class="muted small" style="margin-top:12px">门将不要求每组一名；比赛选两组时按两队合计校验。固定小组成员公示后仅支持跨组等额互换。不生成分享链接。</p>
    </section>`;
  }

  function coverageOf(members) {
    const present = new Set(members.map((member) => member.position));
    return OUTFIELD.map((position) => ({
      ...position,
      present: present.has(position.code)
    }));
  }

  function groupCard(group) {
    const coverage = coverageOf(group.members);
    const missing = coverage.filter((item) => !item.present).map((item) => item.label);
    return `<article class="card" style="padding:12px">
      <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;margin-bottom:8px">
        <b>${esc(group.name)}</b>
        <span style="display:inline-flex;flex-wrap:wrap;gap:4px;align-items:center">
          ${coverage.filter((item) => item.present).map((item) => `<span class="badge badge-open">${item.label}</span>`).join('')}
          ${missing.length ? `<span class="badge" style="background:rgba(245,158,11,.16);color:#b45309">缺少${missing.join('、')}</span>` : ''}
        </span>
      </div>
      <p class="muted small" style="margin:0 0 4px">${group.members.length} 人</p>
      ${group.members.map(memberRow).join('')}
    </article>`;
  }

  function percent(value) {
    return value == null ? '—' : `${(Number(value) * 100).toFixed(1)}%`;
  }

  function rankText(member) {
    return `第${member.rankNo}名`;
  }

  function memberStats(member) {
    return `<span>${Y.stars(member.star)} ${Number(member.star).toFixed(2)}</span>
      <span>出勤 ${percent(member.attendanceRate)}</span>
      <span>胜率 ${percent(member.winRate)}</span>
      <span>进球+助攻 ${member.goals + member.assists}</span>`;
  }

  function memberRow(member) {
    return `<div style="display:grid;grid-template-columns:minmax(0,1fr) auto;gap:2px 12px;padding:8px 0;border-top:1px solid rgba(148,163,184,.15)">
      <span><b>${esc(member.name)}</b> <span class="muted small">#${member.jersey == null ? '—' : member.jersey} · ${esc(Y.positionLabel(member.position))}</span></span>
      <span class="muted small" style="text-align:right">${rankText(member)}</span>
      <span class="muted small" style="display:flex;flex-wrap:wrap;gap:4px 14px;align-items:center">${memberStats(member)}</span>
    </div>`;
  }
})();

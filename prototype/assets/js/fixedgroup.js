(function () {
  const Y = window.YHFC;
  const $ = (selector, root) => (root || document).querySelector(selector);
  const esc = Y.escapeHtml;

  document.addEventListener('DOMContentLoaded', () => {
    if (document.body.dataset.page === 'fixedgroup') initFixedGroup();
  });

  // 原型演示（02 §5.18 C17）：当前季度固定小组公示，仅正式球员与管理员可见；
  // 一组…八组 + 机动池，四项统计为生成时快照；纯只读（P-191）。
  function initFixedGroup() {
    const host = $('#fixedgroup-content');
    if (!host) return;

    const canView = !Y.isVisitor() && !Y.isPending() && ['PLAYER', 'ADMIN'].includes(Y.userRole());
    if (!canView) {
      host.innerHTML = `<section class="container section">
        <div class="empty-state card"><h2>仅正式球员与管理员可见</h2><p class="muted">请登录后查看季度固定小组。</p></div>
      </section>`;
      return;
    }

    const cycle = (Y.state.fixedGroupCycles || []).find((item) => item.status === 'PUBLISHED');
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
        </div>
      </header>
      <div class="card" style="padding:12px 16px;margin-bottom:16px">
        每季度重新分组，公示后锁定；比赛由两个固定组组合成一队，缺席从机动池按位置补位。
      </div>
      <div style="display:grid;grid-template-columns:repeat(auto-fit,minmax(240px,1fr));gap:12px">
        ${groups.map(groupCard).join('')}
      </div>
      <section style="margin-top:20px">
        <div class="section-head"><div><h2>机动池</h2><p class="muted">${pool.length} 人 · 按周期排名</p></div></div>
        <div class="card" style="padding:12px;display:grid;grid-template-columns:repeat(auto-fit,minmax(220px,1fr));gap:8px">
          ${pool.map(memberChip).join('') || '<span class="muted">无</span>'}
        </div>
      </section>
      <p class="muted small" style="margin-top:12px">统计口径：出勤率（PRESENT + TEMP_PRESENT）/ 窗口内在册期间已结束未取消的球队比赛；排序为出勤率 → 星级 → 胜率 → 进球+助攻。仅正式球员与管理员可见，不生成分享链接。</p>
    </section>`;
  }

  function groupCard(group) {
    const positions = group.members.map((member) => member.position);
    const warnings = [];
    if (!positions.includes('DEFENDER') || !positions.includes('MIDFIELDER') || !positions.includes('FORWARD')) {
      warnings.push('位置结构不完整');
    }
    return `<article class="card" style="padding:12px">
      <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:8px">
        <b>${esc(group.name)}</b><span class="muted small">${group.members.length} 人</span>
      </div>
      ${group.members.map(memberRow).join('')}
      ${warnings.length ? `<div class="muted small" style="margin-top:8px">⚠ ${warnings.join(' · ')}</div>` : ''}
    </article>`;
  }

  function percent(value) {
    return `${Math.round(Number(value) * 100)}%`;
  }

  function winText(value) {
    return value == null ? '胜—' : `胜${percent(value)}`;
  }

  function memberStats(member) {
    return `#${member.rankNo} · ${percent(member.attendanceRate)} · ★${Number(member.star).toFixed(2)} · ${winText(member.winRate)} · 进${member.goals}助${member.assists}`;
  }

  function memberRow(member) {
    return `<div style="display:flex;justify-content:space-between;gap:8px;padding:4px 0;border-top:1px solid rgba(148,163,184,.15)">
      <span>${esc(member.name)} #${member.jersey == null ? '—' : member.jersey} · ${esc(Y.positionLabel(member.position))}</span>
      <span class="muted small">${memberStats(member)}</span>
    </div>`;
  }

  function memberChip(member) {
    return `<span class="player-chip">${esc(member.name)} #${member.jersey == null ? '—' : member.jersey} · ${esc(Y.positionLabel(member.position))} <small>${memberStats(member)}</small></span>`;
  }
})();

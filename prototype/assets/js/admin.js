(function () {
  const Y = window.YHFC;
  const $ = (selector, root) => (root || document).querySelector(selector);
  const $$ = (selector, root) => Array.from((root || document).querySelectorAll(selector));
  const esc = Y.escapeHtml;
  const SYSTEM_CREATED_BY = 0;
  // 与后端 SET-02 / frontend/packages/shared/src/settings.ts 同口径（原型独立脚本，无法直接引用 TS 常量）。
  const MINIPROGRAM_VERSION_PATTERN = /^(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,2})$/;

  document.addEventListener('DOMContentLoaded', () => {
    if (document.body.dataset.page !== 'admin') return;
    if (!Y.canAccessAdmin()) {
      renderGate();
      return;
    }
    initAdmin();
  });

  function renderGate() {
    const app = $('#admin-app');
    app.innerHTML = `<div class="gate"><div class="card">
      <span class="brand-mark"><img src="assets/logo.png" alt="云河FC"></span>
      <h1>管理后台</h1>
      <p>这里需要管理员身份。原型里可以直接切换到管理员体验。</p>
      <button class="btn btn-primary" data-become-admin>以管理员身份进入</button>
      <p class="small" style="margin-top:14px"><a class="link" href="index.html">返回前台</a></p>
    </div></div>`;
    $('[data-become-admin]', app).addEventListener('click', () => Y.setUser(1));
  }

  function groupingRulesHtml() {
    // 规则数据与卡片 HTML 单源在 grouping.js，与 C21 分组规则页共用。
    return `<p class="muted small">${esc(Y.GROUPING_RULES_NOTE_TECHNICAL)}策略随分组落库，调整保持当前策略，切换策略须重新生成。</p>
      ${Y.GROUPING_STRATEGY_RULES_TECHNICAL.map((rule) => Y.groupingRuleCardHtml(rule, 'h4')).join('')}`;
  }

  function initAdmin() {
    const app = $('#admin-app');
    const params = new URLSearchParams(location.search);
    const firstMatch = Y.state.matches[0];
    let selectedMatchId = params.get('match') || (Y.state.matches.find((match) => match.status === 'SIGNUP_OPEN') || firstMatch || {}).id || '';
    let matchSelectionInitialized = Boolean(params.get('match'));
    let lineupSide = ['HOME', 'AWAY'].includes(params.get('side')) ? params.get('side') : null;
    let groupingMatchId = params.get('match') || (Y.state.matches.find((match) => Y.INTERNAL_TYPES.includes(match.type)) || firstMatch || {}).id || '';
    let groupingStrategyCode = 0;
    let selectedRoleCode = 'PLAYER';
    let selectedUserId = '3';
    let selectedBenchPlayerId = null;
    let playerFilters = { name: '', region: '', type: 'ALL', admin: 'ALL', status: 'ALL', position: 'ALL', skill: 'ALL' };
    let playerSort = 'default';
    let playerPage = 1;
    let playerPageSize = 10;
    let matchPage = 1;
    let matchPageSize = 10;
    let matchFilters = { status: 'ALL', type: 'ALL', season: '', start: '', end: '' };
    let matchSort = 'startAt:desc';
    let auditPage = 1;
    let auditPageSize = 10;
    let auditFilters = { actor: '', action: '', target: '' };
    let statsImportFilters = { season: '', source: '', keyword: '' };

    const navItems = [
      ['matches', '⚽', '比赛管理'],
      ['registrations', '✅', '报名 / 考勤'],
      ['events', '📋', '事件 / 比分'],
      ['votes', '🗳️', '投票管理'],
      ['sponsors', '🤝', '赞助管理'],
      ['messages', '📢', '消息中心'],
      ['statsimports', '📊', '历史排行榜'],
      ['lineup', '🧩', '阵容'],
      ['grouping', '⚖️', '队内分组'],
      ['fixedgroups', '🗂️', '季度固定小组'],
      ['players', '👥', '球员'],
      ['roles', '🔐', '角色权限'],
      ['invites', '✉️', '邀请管理'],
      ['settings', '⚙️', '系统设置'],
      ['jobs', '⏱️', '定时任务'],
      ['audit', '🧾', '操作日志']
    ];
    // 02 §2.4：侧栏按运营 / 战术 / 球队 / 系统分组。
    const navGroups = [
      ['运营', ['matches', 'registrations', 'events', 'votes', 'sponsors', 'messages']],
      ['战术', ['lineup', 'grouping', 'fixedgroups']],
      ['球队', ['players', 'roles']],
      ['系统', ['invites', 'settings', 'jobs', 'statsimports', 'audit']]
    ];
    const visibleNav = navItems.filter(([key]) => {
      const permission = Y.ADMIN_SECTION_PERMISSIONS[key];
      return !permission || Y.hasPermission(permission);
    });
    const visibleGroups = navGroups
      .map(([label, keys]) => [label, visibleNav.filter(([key]) => keys.includes(key))])
      .filter(([, items]) => items.length);
    const sections = visibleNav.map(([key]) => key);
    let section = sections.includes(params.get('section')) ? params.get('section') : sections[0];
    let settingsDirty = false;
    window.addEventListener('beforeunload', (event) => {
      if (!settingsDirty) return;
      event.preventDefault();
      event.returnValue = '';
    });
    document.addEventListener('keydown', (event) => {
      if (event.key !== 'Escape') return;
      const shell = app.querySelector('.admin-shell');
      if (shell?.classList.contains('nav-open')) shell.classList.remove('nav-open');
    });

    function matchPicker(selectedId, attr) {
      const groups = new Map();
      for (const match of Y.matchesByStartDesc()) {
        const season = match.season || '未分配';
        if (!groups.has(season)) groups.set(season, []);
        groups.get(season).push(match);
      }
      const options = [...groups]
        .map(([season, matches]) => `<optgroup label="${esc(season)} 赛季">${matches
          .map((match) => `<option value="${match.id}" ${match.id === selectedId ? 'selected' : ''}>第${match.seasonMatchNo}场（累计${match.totalMatchNo}场） · ${esc(match.title)} · ${Y.formatDate(match.start)}</option>`)
          .join('')}</optgroup>`)
        .join('');
      return `<select class="input input-sm" ${attr}>${options}</select>`;
    }

    function render() {
      renderShell();
      renderContent();
    }

    function renderShell() {
      app.innerHTML = `<div class="admin-shell">
        <aside class="admin-sidebar">
          <div class="admin-brand"><img class="admin-brand-logo" src="assets/logo.png" alt="云河FC"><div><strong>云河FC</strong><span>TEAM CONSOLE</span></div><button class="admin-nav-close" type="button" aria-label="关闭导航" data-nav-close>×</button></div>
          <nav class="admin-nav">${visibleGroups.map(([groupLabel, items]) => `<div class="admin-nav-group"><span class="admin-nav-group-title">${groupLabel}</span>${items.map(([key, icon, label]) => `<button data-nav="${key}" class="${section === key ? 'active' : ''}"><span>${icon}</span>${label}</button>`).join('')}</div>`).join('')}</nav>
          <div class="admin-side-foot"><a class="btn btn-ghost btn-sm" href="index.html">返回前台</a></div>
        </aside>
        <div class="admin-main">
          <header class="admin-topbar">
            <div>
              <button class="btn btn-ghost btn-sm admin-nav-toggle" type="button" aria-label="打开导航" data-nav-toggle>☰</button>
              <span class="badge badge-admin">${Y.roleLabel(Y.userRole())}</span>
            </div>
            <button class="btn btn-ghost btn-sm" data-proto-toggle>切换身份</button>
          </header>
          <main class="admin-content" id="admin-content"></main>
        </div>
        <div class="admin-nav-backdrop" data-nav-close></div>
      </div>`;
      const shell = app.querySelector('.admin-shell');
      $$('[data-nav-toggle]', app).forEach((button) => {
        button.addEventListener('click', () => shell.classList.add('nav-open'));
      });
      $$('[data-nav-close]', app).forEach((backdrop) => {
        backdrop.addEventListener('click', () => shell.classList.remove('nav-open'));
      });
      $$('[data-nav]', app).forEach((button) => {
        button.addEventListener('click', () => {
          const next = button.dataset.nav;
          if (next !== section && settingsDirty && !window.confirm('有未保存的修改，确定离开？未保存的修改将丢失。')) return;
          settingsDirty = false;
          section = next;
          render();
        });
      });
    }

    function renderContent() {
      const host = $('#admin-content');
      if (!host) return;
      if (!sections.includes(section)) section = sections[0];
      if (section !== 'settings') settingsDirty = false;
      try {
        if (section === 'matches') renderMatches(host);
        if (section === 'registrations') renderRegistrations(host);
        if (section === 'events') renderEvents(host);
        if (section === 'votes') renderVotes(host);
        if (section === 'sponsors') renderSponsors(host);
        if (section === 'messages') renderMessages(host);
        if (section === 'statsimports') renderStatsImports(host);
        if (section === 'lineup') renderLineup(host);
        if (section === 'grouping') renderGrouping(host);
        if (section === 'fixedgroups') renderFixedGroups(host);
        if (section === 'players') renderPlayers(host);
        if (section === 'roles') renderRoles(host);
        if (section === 'invites') renderInvites(host);
        if (section === 'settings') renderSettings(host);
        if (section === 'jobs') renderJobs(host);
        if (section === 'audit') renderAudit(host);
      } catch (error) {
        console.error(error);
        host.innerHTML = '<div class="empty-state card"><h2>页面加载失败</h2><p>请刷新重试；如果仍然失败，可点击“重置演示数据”。</p></div>';
      }
    }

    function bindGo(host) {
      $$('[data-go]', host).forEach((button) => {
        button.addEventListener('click', () => {
          section = button.dataset.go;
          if (button.dataset.matchId) {
            selectedMatchId = button.dataset.matchId;
            if (section === 'grouping') groupingMatchId = button.dataset.matchId;
          }
          render();
        });
      });
    }

    /* ---------------- Matches ---------------- */
    const MATCH_STATUS_CODES = ['SIGNUP_OPEN', 'SIGNUP_CLOSED', 'LOCKED', 'IN_PROGRESS', 'FINISHED', 'POSTPONED', 'CANCELLED'];

    function matchDateValue(iso) {
      const date = new Date(iso);
      return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
    }

    function matchSortMark(field) {
      const [sortField, direction] = matchSort.split(':');
      if (sortField !== field) return '';
      return direction === 'asc' ? ' ↑' : ' ↓';
    }

    function visibleMatches() {
      const list = (Y.state.matches || []).filter((match) => {
        if (matchFilters.status !== 'ALL' && match.status !== matchFilters.status) return false;
        if (matchFilters.type !== 'ALL' && Number(match.type) !== Number(matchFilters.type)) return false;
        if (matchFilters.season && String(match.season || '') !== matchFilters.season) return false;
        const dateValue = matchDateValue(match.start);
        if (matchFilters.start && dateValue < matchFilters.start) return false;
        if (matchFilters.end && dateValue > matchFilters.end) return false;
        return true;
      });
      const [field, direction] = matchSort.split(':');
      const factor = direction === 'asc' ? 1 : -1;
      const valueOf = (match) => {
        if (field === 'startAt') return new Date(match.start).getTime();
        if (field === 'endAt') return new Date(match.end).getTime();
        if (field === 'type') return Number(match.type);
        if (field === 'seasonMatchNo') return Number(match.seasonMatchNo) || 0;
        return String(match.season || '');
      };
      return list.slice().sort((a, b) => {
        const left = valueOf(a);
        const right = valueOf(b);
        if (left < right) return -factor;
        if (left > right) return factor;
        return Number(a.id) - Number(b.id);
      });
    }

    function renderMatches(host) {
      const list = visibleMatches();
      const paged = Y.paginate(list, matchPage, matchPageSize);
      matchPage = paged.page;
      const canEdit = Y.hasPermission('match:edit:any');
      const canStatus = Y.hasPermission('match:status:any');
      const canViewRoster = Y.hasPermission('attendance:view:any');
      const statusOptionsHtml = ['ALL', ...MATCH_STATUS_CODES]
        .map((code) => `<option value="${code}"${matchFilters.status === code ? ' selected' : ''}>${code === 'ALL' ? '全部状态' : Y.statusLabel(code)}</option>`)
        .join('');
      const typeOptionsHtml = ['ALL', '0', '1', '2', '3']
        .map((code) => `<option value="${code}"${matchFilters.type === code ? ' selected' : ''}>${code === 'ALL' ? '全部类型' : Y.typeLabel(Number(code))}</option>`)
        .join('');
      const seasonValues = [...new Set((Y.state.matches || [])
        .map((match) => String(match.season || ''))
        .filter(Boolean))].sort().reverse();
      host.innerHTML = `<div class="admin-section-head">
        <div><h1>比赛管理</h1><p class="muted">创建比赛、配置名额、变更状态。</p></div>
        ${Y.hasPermission('match:create:any') ? '<button class="btn btn-primary" data-action="create-match">+ 创建比赛</button>' : ''}
      </div>
      <form class="schedule-filters" data-match-filter-form>
        <label class="filter-field"><span>状态</span><select class="input input-sm" data-match-filter="status">${statusOptionsHtml}</select></label>
        <label class="filter-field"><span>类型</span><select class="input input-sm" data-match-filter="type">${typeOptionsHtml}</select></label>
        <label class="filter-field"><span>赛季</span><select class="input input-sm" data-match-filter="season"><option value="">全部赛季</option>${seasonValues.map((season) => `<option value="${esc(season)}"${matchFilters.season === season ? ' selected' : ''}>${esc(season)}</option>`).join('')}</select></label>
        <label class="filter-field"><span>开始日期</span><input class="input input-sm" type="date" data-match-filter="start" value="${esc(matchFilters.start)}"></label>
        <label class="filter-field"><span>结束日期</span><input class="input input-sm" type="date" data-match-filter="end" value="${esc(matchFilters.end)}"></label>
        <button type="button" class="btn btn-ghost btn-sm" data-match-reset>清空条件</button>
      </form>
      <div class="table-wrap"><table class="data-table">
        <thead><tr><th>ID</th><th class="sortable" data-match-sort="season">赛季${matchSortMark('season')}</th><th class="sortable" data-match-sort="seasonMatchNo">场次${matchSortMark('seasonMatchNo')}</th><th>比赛</th><th class="sortable" data-match-sort="type">类型${matchSortMark('type')}</th><th class="sortable" data-match-sort="startAt">开始时间${matchSortMark('startAt')}</th><th class="sortable" data-match-sort="endAt">结束时间${matchSortMark('endAt')}</th><th>状态</th><th>创建方式</th><th>创建人</th><th>状态控制</th><th>报名</th><th>创建时间</th><th>操作</th></tr></thead>
        <tbody>${paged.items.map((match) => {
          const statusCellHtml = !canStatus
            ? `<span class="badge">${Y.statusLabel(match.status)}</span>`
            : `<select class="input input-sm" data-match-status="${match.id}">${Y.statusOptions(match).map((option) => `<option value="${option.status}" ${match.status === option.status ? 'selected' : ''} ${option.disabled ? `disabled title="${option.reason}"` : ''}>${Y.statusLabel(option.status)}</option>`).join('')}</select>`;
          return `<tr>
          <td>${esc(String(match.id))}</td>
          <td>${esc(match.season ?? '—')}</td>
          <td>${match.seasonMatchNo != null ? esc(String(match.seasonMatchNo)) : '—'}</td>
          <td><div class="admin-match-title"><strong>${esc(match.title)}</strong><small>${esc(match.venue)}</small><small>${Y.matchOrdinalLabel(match)}</small></div></td>
          <td><span class="badge badge-type">${Y.typeLabel(match.type)}</span></td>
          <td>${Y.formatDateTime(match.start)}</td>
          <td>${Y.formatDateTime(match.end)}</td>
          <td>${statusCellHtml}</td>
          <td>${match.createdBy === SYSTEM_CREATED_BY ? '系统自动' : '管理员手动'}</td>
          <td>${esc(Y.creatorDisplayText({ name: match.createdByName, userId: match.createdBy, system: match.createdBy === SYSTEM_CREATED_BY }))}</td>
          <td>${match.manualStatus ? '手动' : '自动'}</td>
          <td>${match.status === 'CANCELLED'
            ? `${Y.confirmed(match).length} 条（已作废）`
            : `${Y.confirmed(match).length}/${match.capacity + match.guestCapacity}${Y.waitlisted(match, 'PLAYER').length ? ` <small class="muted">候补 ${Y.waitlisted(match, 'PLAYER').length}/${match.waitlistCapacity ?? Y.state.settings.maxWaitlist}</small>` : ''}`}</td>
          <td>${match.createdAt ? Y.formatDateTime(match.createdAt) : '—'}</td>
          <td><div class="table-actions">
            <a class="btn btn-ghost btn-sm" href="match.html?id=${match.id}">查看</a>
            ${canViewRoster ? `<button class="btn btn-ghost btn-sm" data-match-roster="${match.id}">名单</button>` : ''}
            ${canEdit ? `<button class="btn btn-ghost btn-sm" data-match-edit="${match.id}">编辑</button>` : ''}
            ${canEdit && match.status === 'POSTPONED' ? `<button class="btn btn-ghost btn-sm" data-match-reschedule="${match.id}">重新排期</button>` : ''}
            ${canEdit && !Y.isTerminalMatch(match) && match.status !== 'POSTPONED' ? `<button class="btn btn-ghost btn-sm" data-match-postpone="${match.id}">延期</button>` : ''}
            ${canStatus && !Y.isTerminalMatch(match) ? `<button class="btn btn-ghost btn-sm" data-match-cancel="${match.id}">取消</button>` : ''}
            ${canStatus && Y.isManualToggleStatus(match.status)
              ? match.manualStatus
                ? `<button class="btn btn-ghost btn-sm" data-match-auto="${match.id}">转为自动</button>`
                : `<button class="btn btn-ghost btn-sm" data-match-manual="${match.id}">转为手动</button>`
              : ''}
            ${canStatus ? `<button class="btn btn-ghost btn-sm" data-match-delete="${match.id}" style="color:#dc2626">删除</button>` : ''}
            <button class="btn btn-ghost btn-sm" data-go="registrations" data-match-id="${match.id}">报名</button>
            <button class="btn btn-ghost btn-sm" data-go="lineup" data-match-id="${match.id}">阵容</button>
          </div></td>
        </tr>`;
        }).join('')}</tbody>
      </table></div>
      ${Y.paginationHtml(paged.page, paged.totalPages, paged.total, matchPageSize)}`;
      $('[data-match-filter-form]', host).addEventListener('submit', (event) => event.preventDefault());
      $('[data-match-reset]', host).addEventListener('click', () => {
        matchFilters = { status: 'ALL', type: 'ALL', season: '', start: '', end: '' };
        matchSort = 'startAt:desc';
        matchPage = 1;
        render();
      });
      $$('[data-match-filter]', host).forEach((control) => {
        control.addEventListener('change', () => {
          matchFilters = {
            ...matchFilters,
            [control.dataset.matchFilter]: control.value.trim(),
          };
          matchPage = 1;
          render();
        });
      });
      $$('[data-match-sort]', host).forEach((header) => {
        header.addEventListener('click', () => {
          const field = header.dataset.matchSort;
          const [currentField, currentDirection] = matchSort.split(':');
          matchSort = currentField === field
            ? `${field}:${currentDirection === 'asc' ? 'desc' : 'asc'}`
            : `${field}:asc`;
          matchPage = 1;
          render();
        });
      });
      $$('[data-page]', host).forEach((button) => {
        button.addEventListener('click', () => {
          matchPage = Number(button.dataset.page);
          render();
        });
      });
      $('[data-page-size]', host).addEventListener('change', (event) => {
        matchPageSize = Number(event.target.value);
        matchPage = 1;
        render();
      });
      const createMatchButton = $('[data-action="create-match"]', host);
      if (createMatchButton) createMatchButton.addEventListener('click', openCreateMatch);
      $$('[data-match-status]', host).forEach((select) => {
        select.addEventListener('change', () => {
          const match = Y.matchById(select.dataset.matchStatus);
          const nextStatus = select.value;
          select.value = match.status;
          if (nextStatus === 'POSTPONED') {
            openPostponeModal(match, false);
            return;
          }
          if (nextStatus === 'CANCELLED') {
            openCancelModal(match);
            return;
          }
          const result = Y.setMatchStatus(match, nextStatus, Y.currentUser().name, { manual: true });
          Y.toast(result.message || '比赛状态已更新');
          render();
        });
      });
      $$('[data-match-edit]', host).forEach((button) => {
        button.addEventListener('click', () => openMatchModal(Y.matchById(button.dataset.matchEdit)));
      });
      $$('[data-match-postpone]', host).forEach((button) => {
        button.addEventListener('click', () => openPostponeModal(Y.matchById(button.dataset.matchPostpone), false));
      });
      $$('[data-match-reschedule]', host).forEach((button) => {
        button.addEventListener('click', () => openPostponeModal(Y.matchById(button.dataset.matchReschedule), true));
      });
      $$('[data-match-cancel]', host).forEach((button) => {
        button.addEventListener('click', () => openCancelModal(Y.matchById(button.dataset.matchCancel)));
      });
      $$('[data-match-delete]', host).forEach((button) => {
        button.addEventListener('click', () => {
          const match = Y.matchById(button.dataset.matchDelete);
          if (!match) return;
          if (!window.confirm(`确认删除「${match.title}」？删除后报名、考勤、事件、阵容、分组一并隐藏，比赛邀请失效，关联相册转为球队通用；不可恢复。`)) return;
          Y.state.matches = Y.state.matches.filter((item) => item.id !== match.id);
          Y.save();
          Y.addAudit(Y.currentUser().name, '删除比赛', match.title);
          Y.toast('比赛已删除');
          render();
        });
      });
      $$('[data-match-roster]', host).forEach((button) => {
        button.addEventListener('click', () => openRosterModal(Y.matchById(button.dataset.matchRoster)));
      });
      [
        {
          selector: 'data-match-auto',
          datasetKey: 'matchAuto',
          manual: false,
          confirm: '转为自动后，系统将按时间自动流转状态。确认？',
          toast: '已转为自动',
        },
        {
          selector: 'data-match-manual',
          datasetKey: 'matchManual',
          manual: true,
          confirm: '转为手动后停止自动流转，状态需手动维护。确认？',
          toast: '已转为手动',
        },
      ].forEach(({ selector, datasetKey, manual, confirm, toast }) => {
        $$(`[${selector}]`, host).forEach((button) => {
          button.addEventListener('click', () => {
            if (!window.confirm(confirm)) return;
            const match = Y.matchById(button.dataset[datasetKey]);
            const result = Y.setMatchStatus(match, match.status, Y.currentUser().name, { manual });
            Y.toast(result.ok ? toast : result.message);
            render();
          });
        });
      });
      bindGo(host);
    }

    function registrationAddable(match) {
      return Y.hasPermission('registration:remove:any')
        && ['SIGNUP_OPEN', 'SIGNUP_CLOSED', 'LOCKED'].includes(match.status);
    }

    function openRosterModal(match, page, pageSize) {
      if (!match) return;
      const size = pageSize || 10;
      // 与正式实现一致：只列已确认与候补，已取消/已移除外。
      const confirmed = match.registrations.filter((item) => item.status === 'CONFIRMED');
      const waitlist = match.registrations.filter((item) => item.status === 'WAITLISTED');
      const active = [...confirmed, ...waitlist];
      const totalPages = Math.max(1, Math.ceil(active.length / size));
      const current = Math.min(Math.max(page || 1, 1), totalPages);
      const paged = active.slice((current - 1) * size, current * size);
      const formal = confirmed.filter((item) => item.type === 'PLAYER').length;
      const guest = confirmed.filter((item) => item.type === 'GUEST').length;
      const canAddRegistration = registrationAddable(match);
      const statusText = { CONFIRMED: '已确认', WAITLISTED: '候补中' };
      const rowsHtml = paged.map((registration) => {
        const player = Y.playerById(registration.playerId) || { name: `#${registration.playerId}` };
        return `<tr>
          <td>${esc(player.name)}</td>
          <td>${player.jersey == null ? '—' : esc(String(player.jersey))}</td>
          <td>${esc(Y.positionShort(player.position))}</td>
          <td>${registration.type === 'PLAYER' ? '正式' : '外挂'}</td>
          <td>${statusText[registration.status] || '—'}</td>
          <td>${Y.formatDateTime(registration.at)}</td>
        </tr>`;
      }).join('');
      const body = `<p class="muted small">${esc(match.title)} · 正式 ${formal} / ${match.capacity} · 外挂 ${guest} / ${match.guestCapacity} · 候补 ${waitlist.length} / ${match.waitlistCapacity}</p>
        ${active.length
          ? `<div class="table-wrap"><table class="data-table"><thead><tr><th>姓名</th><th>号码</th><th>位置</th><th>类型</th><th>状态</th><th>报名时间</th></tr></thead><tbody>${rowsHtml}</tbody></table></div>${Y.paginationHtml(current, totalPages, active.length, size)}`
          : '<div class="empty-inline">暂无报名</div>'}`;
      const footer = `${canAddRegistration ? '<button class="btn btn-primary" data-add-registration>补录球员</button>' : ''}<button class="btn btn-ghost" data-close-modal>关闭</button>`;
      const modal = Y.openModal('比赛名单', body, footer);
      modal.querySelectorAll('[data-page]').forEach((button) => {
        button.addEventListener('click', () => {
          if (!button.disabled) openRosterModal(match, Number(button.dataset.page), size);
        });
      });
      const sizeSelect = modal.querySelector('[data-page-size]');
      if (sizeSelect) {
        sizeSelect.addEventListener('change', () => openRosterModal(match, 1, Number(sizeSelect.value)));
      }
      const addButton = modal.querySelector('[data-add-registration]');
      if (addButton) {
        addButton.addEventListener('click', () => openAddRegistrationDialog(match, addRegistrationCandidates(match), ({ status, confirmed, waitlist }) => {
          const targetPage = Math.max(1, Math.floor(
            (status === 'CONFIRMED' ? confirmed : confirmed + waitlist) / size,
          ) + 1);
          openRosterModal(match, targetPage, size);
        }));
      }
    }

    function addRegistrationCandidates(match) {
      const registeredIds = new Set(
        match.registrations
          .filter((item) => ['CONFIRMED', 'WAITLISTED'].includes(item.status))
          .map((item) => item.playerId)
      );
      return Y.state.players.filter((player) => player.type === 'PLAYER'
        && player.status === 'ACTIVE' && !registeredIds.has(player.id));
    }

    function openAddRegistrationDialog(match, candidates, onAdded) {
      if (!candidates.length) {
        Y.toast('没有可补录的球员');
        return;
      }
      const options = candidates.map((player) => `<option value="${player.id}">${esc(player.name)} #${player.jersey == null ? '—' : esc(String(player.jersey))} · ${esc(Y.positionShort(player.position))}</option>`).join('');
      const modal = Y.openModal('补录球员报名', `<form id="add-registration-form" class="form-stack">
        <label>球员<select name="playerId" required>${options}</select></label>
        <p class="muted small">仅可选择本队正式且账号正常的球员；已确认与候补球员不会列出。补录不受报名截止时间限制，名额满时自动进入候补。</p>
      </form>`, '<button class="btn btn-primary" data-add-registration-submit>补录</button><button class="btn btn-ghost" data-close-modal>取消</button>');
      modal.querySelector('[data-add-registration-submit]').addEventListener('click', () => {
        const form = modal.querySelector('#add-registration-form');
        if (!form.reportValidity()) return;
        const playerId = Number(new FormData(form).get('playerId'));
        const confirmed = match.registrations.filter((item) => item.status === 'CONFIRMED' && item.type === 'PLAYER').length;
        const waitlist = match.registrations.filter((item) => item.status === 'WAITLISTED' && item.type === 'PLAYER').length;
        let status;
        if (confirmed < match.capacity) {
          status = 'CONFIRMED';
        } else if (waitlist < match.waitlistCapacity) {
          status = 'WAITLISTED';
        } else {
          Y.toast('正式名额与候补均已满');
          return;
        }
        match.registrations.push({ playerId, type: 'PLAYER', status, at: new Date().toISOString() });
        Y.addAudit(Y.currentUser().name, 'REGISTRATION_ADD', `比赛 ${match.title}`, { playerId, status });
        Y.save();
        Y.closeModal();
        Y.toast('已补录报名');
        onAdded({ status, confirmed, waitlist });
      });
    }

    function localInput(date) {
      const pad = (value) => String(value).padStart(2, '0');
      return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
    }

    function dateTimeField(label, name, value, locked) {
      return `<label>${label}<span class="dt-field" data-dt-field><input type="hidden" name="${name}" value="${value}"><input class="input" type="text" value="${value.replace('T', ' ')}" readonly${locked ? '' : ' data-dt-open'} data-dt-display>${locked ? '' : '<button class="dt-trigger" type="button" data-dt-open aria-label="选择时间">📅</button>'}</span></label>`;
    }

    let dtPopover = null;

    function closeDtPopover() {
      if (!dtPopover) return;
      dtPopover.remove();
      dtPopover = null;
    }

    function openDtPopover(field) {
      closeDtPopover();
      const hidden = $('input[type="hidden"]', field);
      const display = $('[data-dt-display]', field);
      const initial = hidden.value ? new Date(hidden.value) : new Date();
      const pad = (value) => String(value).padStart(2, '0');
      let selected = hidden.value ? new Date(initial) : null;
      let viewYear = initial.getFullYear();
      let viewMonth = initial.getMonth();
      let hour = initial.getHours();
      let minute = initial.getMinutes();
      const root = document.getElementById('modal-root') || document.body;
      const pop = document.createElement('div');
      pop.className = 'dt-popover';
      root.appendChild(pop);
      pop.addEventListener('click', (event) => event.stopPropagation());
      dtPopover = pop;

      const sameDay = (a, b) => a && b && a.getFullYear() === b.getFullYear() && a.getMonth() === b.getMonth() && a.getDate() === b.getDate();
      const timeOptions = (count, current) => Array.from({ length: count }, (_, index) => `<option value="${index}" ${index === current ? 'selected' : ''}>${pad(index)}</option>`).join('');

      function paint() {
        const startOffset = new Date(viewYear, viewMonth, 1).getDay();
        const daysInMonth = new Date(viewYear, viewMonth + 1, 0).getDate();
        const today = new Date();
        const cells = [];
        for (let index = 0; index < startOffset; index += 1) cells.push('<span class="dt-day empty"></span>');
        for (let day = 1; day <= daysInMonth; day += 1) {
          const current = new Date(viewYear, viewMonth, day);
          cells.push(`<button type="button" class="dt-day ${sameDay(selected, current) ? 'active' : ''} ${sameDay(today, current) ? 'today' : ''}" data-dt-day="${day}">${day}</button>`);
        }
        pop.innerHTML = `<div class="dt-head">
            <button type="button" class="dt-nav" data-dt-prev>‹</button>
            <strong>${viewYear}年${viewMonth + 1}月</strong>
            <button type="button" class="dt-nav" data-dt-next>›</button>
          </div>
          <div class="dt-week">${['日', '一', '二', '三', '四', '五', '六'].map((day) => `<span>${day}</span>`).join('')}</div>
          <div class="dt-days">${cells.join('')}</div>
          <div class="dt-time">
            <select class="input input-sm" data-dt-hour>${timeOptions(24, hour)}</select>
            <span>:</span>
            <select class="input input-sm" data-dt-minute>${timeOptions(60, minute)}</select>
          </div>
          <div class="dt-foot">
            <button type="button" class="dt-link" data-dt-clear>清除</button>
            <button type="button" class="dt-link" data-dt-today>今天</button>
            <button type="button" class="btn btn-primary btn-sm" data-dt-confirm>确定</button>
          </div>`;
        $$('[data-dt-day]', pop).forEach((button) => {
          button.addEventListener('click', () => {
            selected = new Date(viewYear, viewMonth, Number(button.dataset.dtDay));
            paint();
          });
        });
        $('[data-dt-prev]', pop).addEventListener('click', () => {
          viewMonth -= 1;
          if (viewMonth < 0) { viewMonth = 11; viewYear -= 1; }
          paint();
        });
        $('[data-dt-next]', pop).addEventListener('click', () => {
          viewMonth += 1;
          if (viewMonth > 11) { viewMonth = 0; viewYear += 1; }
          paint();
        });
        $('[data-dt-hour]', pop).addEventListener('change', (event) => { hour = Number(event.target.value); });
        $('[data-dt-minute]', pop).addEventListener('change', (event) => { minute = Number(event.target.value); });
        $('[data-dt-today]', pop).addEventListener('click', () => {
          selected = new Date();
          viewYear = selected.getFullYear();
          viewMonth = selected.getMonth();
          paint();
        });
        $('[data-dt-clear]', pop).addEventListener('click', () => {
          hidden.value = '';
          display.value = '';
          closeDtPopover();
        });
        $('[data-dt-confirm]', pop).addEventListener('click', () => {
          if (!selected) {
            Y.toast('请选择日期');
            return;
          }
          const dateValue = `${selected.getFullYear()}-${pad(selected.getMonth() + 1)}-${pad(selected.getDate())}`;
          hidden.value = `${dateValue}T${pad(hour)}:${pad(minute)}`;
          display.value = `${dateValue} ${pad(hour)}:${pad(minute)}`;
          hidden.dispatchEvent(new Event('change', { bubbles: true }));
          closeDtPopover();
          Y.toast('时间已确定');
        });
      }

      paint();
      const rect = field.getBoundingClientRect();
      const left = Math.min(Math.max(12, rect.left), window.innerWidth - pop.offsetWidth - 12);
      pop.style.left = `${left}px`;
      pop.style.top = `${rect.bottom + 6}px`;
    }

    document.addEventListener('click', (event) => {
      if (!dtPopover) return;
      if (dtPopover.contains(event.target) || (event.target.closest && event.target.closest('[data-dt-open]'))) return;
      closeDtPopover();
    });

    function openCreateMatch() {
      openMatchModal(null);
    }

    function openMatchModal(existing) {
      const settings = Y.state.settings;
      const editing = Boolean(existing);
      const start = existing ? new Date(existing.start) : new Date();
      if (!editing) {
        start.setDate(start.getDate() + 1);
        start.setHours(20, 0, 0, 0);
      }
      const end = existing ? new Date(existing.end) : new Date(start.getTime() + 2 * 60 * 60 * 1000);
      const derived = Y.defaultDeadlines(start, settings);
      const deadline = new Date(existing && existing.signupDeadline ? existing.signupDeadline : derived.signupDeadline);
      const lock = new Date(existing && existing.cancelLock ? existing.cancelLock : derived.cancelLock);
      const type = existing ? existing.type : 'INTERNAL';
      const internal = Y.INTERNAL_TYPES.includes(type);
      const scoreHome = existing && existing.score ? (existing.score.home ?? '') : 0;
      const scoreAway = existing && existing.score ? (existing.score.away ?? '') : 0;
      const fallbackNames = existing ? Y.teamNames(existing) : null;
      const homeNameValue = existing ? (existing.homeTeamName || fallbackNames.home) : '橙队';
      const awayNameValue = existing ? (existing.awayTeamName || fallbackNames.away) : '兰队';
      const seasonValue = existing && existing.season ? existing.season : String(new Date().getFullYear());
      const sideValue = existing ? existing.ourSide : (Y.inferOurSide(homeNameValue, awayNameValue, type, existing ? existing.title : '') || 'HOME');
      const body = `<form id="match-form" class="form-grid">
        <label class="full">比赛名称<input class="input" name="title" value="${esc(existing ? existing.title : '橙队VS兰队')}" required></label>
        <label>比赛类型<select class="input" name="type"${editing ? ' disabled' : ''}>
          ${Y.MATCH_TYPES.map((value) => `<option value="${value}"${type === value ? ' selected' : ''}>${Y.typeLabel(value)}</option>`).join('')}
        </select></label>
        <label>赛制<select class="input" name="format"><option value="8人制">8 人制</option></select></label>
        ${dateTimeField('开始时间', 'start', localInput(start))}
        ${dateTimeField('结束时间', 'end', localInput(end))}
        ${editing ? `${dateTimeField('报名截止', 'signupDeadline', localInput(deadline), false)}
        ${dateTimeField('锁定', 'cancelLock', localInput(lock), false)}` : ''}
        <label>场地<input class="input" name="venue" value="${esc(existing ? existing.venue : '聚龙足球场')}"></label>
        <label>赛事<input class="input" name="competition" value="${esc(existing ? existing.competition || '' : '')}"></label>
        <label>主队<input class="input" name="homeTeamName" value="${esc(homeNameValue)}"></label>
        <label>客队<input class="input" name="awayTeamName" value="${esc(awayNameValue)}"></label>
        <label>我方主/客<select class="input" name="ourSide"${editing || internal ? ' disabled' : ''}>
          <option value="HOME"${sideValue === 'HOME' ? ' selected' : ''}>我方主队</option>
          <option value="AWAY"${sideValue === 'AWAY' ? ' selected' : ''}>我方客队</option>
        </select></label>
        <label>赛季<input class="input" name="season" value="${esc(seasonValue)}" maxlength="4" placeholder="四位年份，默认当前年份"></label>
        <label>正式名额<input class="input" type="number" name="capacity" value="${existing ? existing.capacity : settings.maxPlayers}" min="1"></label>
        <label>外挂名额<input class="input" type="number" name="guestCapacity" value="${existing ? existing.guestCapacity : (internal ? 0 : settings.maxGuests)}" min="0"></label>
        <label>候补上限<input class="input" type="number" name="waitlistCapacity" value="${existing ? existing.waitlistCapacity ?? settings.maxWaitlist : settings.maxWaitlist}" min="0"></label>
        ${editing ? '' : `<label>主队比分<input class="input" type="number" name="scoreHome" min="0" value="${scoreHome}"></label>
        <label>客队比分<input class="input" type="number" name="scoreAway" min="0" value="${scoreAway}"></label>`}
        <label class="checkline"><input type="checkbox" name="includeGuests" ${existing ? (existing.includeGuests ? 'checked' : '') : 'checked'}> 分组时包含外挂</label>
      </form>`;
      const modal = Y.openModal(editing ? '编辑比赛' : '创建比赛', body, `<button class="btn btn-primary" id="match-submit">${editing ? '保存' : '创建'}</button><button class="btn btn-ghost" data-close-modal>取消</button>`);
      modal.querySelectorAll('[data-dt-open]').forEach((trigger) => {
        trigger.addEventListener('click', () => openDtPopover(trigger.closest('[data-dt-field]')));
      });
      function setDateTime(name, date) {
        const hidden = modal.querySelector(`[data-dt-field] input[name="${name}"]`);
        if (!hidden) return;
        const display = hidden.parentElement.querySelector('[data-dt-display]');
        hidden.value = localInput(date);
        if (display) display.value = hidden.value.replace('T', ' ');
      }
      let deadlineTouched = false;
      let lockTouched = false;
      const deadlineHidden = modal.querySelector('[data-dt-field] input[name="signupDeadline"]');
      const lockHidden = modal.querySelector('[data-dt-field] input[name="cancelLock"]');
      if (editing && deadlineHidden && lockHidden) {
        deadlineHidden.addEventListener('change', () => { deadlineTouched = true; });
        lockHidden.addEventListener('change', () => { lockTouched = true; });
      }
      const startField = modal.querySelector('[data-dt-field] input[name="start"]');
      const endField = modal.querySelector('[data-dt-field] input[name="end"]');
      function syncUntouchedDeadlines() {
        const source = startField && startField.value ? startField.value : (editing ? existing.start : '');
        if (!source) return;
        const startValue = new Date(source);
        if (Number.isNaN(startValue.getTime())) return;
        const { signupDeadline, cancelLock } = Y.defaultDeadlines(startValue, settings);
        if (!deadlineTouched) setDateTime('signupDeadline', new Date(signupDeadline));
        if (!lockTouched) setDateTime('cancelLock', new Date(cancelLock));
      }
      startField.addEventListener('change', () => {
        if (!startField.value) return;
        const startValue = new Date(startField.value);
        setDateTime('end', new Date(startValue.getTime() + 2 * 60 * 60 * 1000));
        syncUntouchedDeadlines();
      });
      if (endField) {
        endField.addEventListener('change', () => {
          if (!endField.value) return;
          syncUntouchedDeadlines();
        });
      }
      const typeField = modal.querySelector('[name="type"]');
      typeField.addEventListener('change', () => {
        const internalType = Y.INTERNAL_TYPES.includes(typeField.value);
        const guestField = modal.querySelector('[name="guestCapacity"]');
        guestField.value = internalType ? 0 : settings.maxGuests;
        const sideField = modal.querySelector('[name="ourSide"]');
        if (sideField) sideField.disabled = internalType || editing;
      });
      modal.querySelector('#match-submit').addEventListener('click', () => {
        if (editing && !Y.hasPermission('match:edit:any')) {
          Y.toast('没有编辑比赛的权限');
          return;
        }
        if (!editing && !Y.hasPermission('match:create:any')) {
          Y.toast('没有创建比赛的权限');
          return;
        }
        const form = modal.querySelector('#match-form');
        if (!form.reportValidity()) return;
        const data = new FormData(form);
        const startDate = new Date(data.get('start'));
        const endDate = new Date(data.get('end'));
        const minutesOfDay = startDate.getHours() * 60 + startDate.getMinutes();
        if (minutesOfDay <= 1 * 60) {
          Y.toast('开赛时间必须晚于当天 01:00');
          return;
        }
        if (!(startDate < endDate)) {
          Y.toast('结束时间必须晚于开始时间');
          return;
        }
        const hours = (endDate - startDate) / (60 * 60 * 1000);
        if (hours < 2 || hours > 4) {
          Y.toast('开始时间与结束时间相差必须为 2–4 小时');
          return;
        }
        let deadline = null;
        let lock = null;
        if (editing) {
          deadline = new Date(data.get('signupDeadline'));
          lock = new Date(data.get('cancelLock'));
          if (Number.isNaN(deadline.getTime()) || Number.isNaN(lock.getTime())) {
            Y.toast('请选择报名截止与锁定时间');
            return;
          }
          if (deadline.getTime() > lock.getTime()) {
            Y.toast('报名截止时间不能晚于报名锁定时间');
            return;
          }
          if (!(lock < startDate)) {
            Y.toast('报名锁定时间必须早于开赛时间');
            return;
          }
        }
        const nextType = editing ? existing.type : String(data.get('type'));
        const nextInternal = Y.INTERNAL_TYPES.includes(nextType);
        const homeTeamName = String(data.get('homeTeamName') || '').trim()
          || (editing ? (existing.homeTeamName || fallbackNames.home) : '');
        const awayTeamName = String(data.get('awayTeamName') || '').trim()
          || (editing ? (existing.awayTeamName || fallbackNames.away) : '');
        const title = String(data.get('title')).trim();
        const seasonRaw = String(data.get('season') || '').trim();
        const seasonValue = seasonRaw || (editing ? '' : String(new Date().getFullYear()));
        if (!/^\d{4}$/.test(seasonValue)) {
          Y.toast('赛季须为四位年份');
          return;
        }
        const capacity = Number(data.get('capacity'));
        const guestCapacity = Number(data.get('guestCapacity'));
        const waitlistCapacity = Number(data.get('waitlistCapacity'));
        if (!Number.isFinite(capacity) || capacity < 1 || guestCapacity < 0 || waitlistCapacity < 0) {
          Y.toast('名额配置不合法');
          return;
        }
        if (editing) {
          const formalConfirmed = Y.confirmed(existing, 'PLAYER').length;
          const guestConfirmed = Y.confirmed(existing, 'GUEST').length;
          if (capacity < formalConfirmed) {
            Y.toast(`正式名额不能低于当前已确认人数 ${formalConfirmed}`);
            return;
          }
          if (guestCapacity < guestConfirmed) {
            Y.toast(`外挂名额不能低于当前已确认人数 ${guestConfirmed}`);
            return;
          }
        }
        const scoreHome = !editing && data.get('scoreHome') !== '' ? Math.max(0, Number(data.get('scoreHome'))) : null;
        const scoreAway = !editing && data.get('scoreAway') !== '' ? Math.max(0, Number(data.get('scoreAway'))) : null;
        const inferredSide = Y.inferOurSide(homeTeamName, awayTeamName, nextType, title);
        const selectedSide = editing ? existing.ourSide : String(data.get('ourSide') || '');
        const ourSide = nextInternal ? null : (editing ? existing.ourSide : (selectedSide || inferredSide || 'HOME'));
        const derivedOpponent = ourSide === 'AWAY' ? homeTeamName : awayTeamName;
        const opponent = nextInternal ? '' : (derivedOpponent || (editing ? existing.opponent || '' : ''));
        const scheduleChanged = editing && (
          startDate.getTime() !== new Date(existing.start).getTime()
          || endDate.getTime() !== new Date(existing.end).getTime()
        );
        const sendDeadline = editing && deadlineTouched;
        const sendLock = editing && lockTouched;
        const payload = {
          title,
          type: nextType,
          start: startDate.toISOString(),
          end: endDate.toISOString(),
          ...(sendDeadline ? { signupDeadline: deadline.toISOString() } : {}),
          ...(sendLock ? { cancelLock: lock.toISOString() } : {}),
          venue: String(data.get('venue') || ''),
          competition: nextInternal ? '' : String(data.get('competition') || ''),
          season: seasonValue,
          capacity,
          guestCapacity,
          waitlistCapacity,
          includeGuests: data.get('includeGuests') === 'on',
          manualStatus: editing ? existing.manualStatus : false,
          homeTeamName,
          awayTeamName,
          ourSide,
          opponent,
          ...(editing ? {} : { score: { home: scoreHome, away: scoreAway } })
        };
        if (editing) {
          const before = Y.matchSnapshot(existing);
          if (payload.season !== existing.season) {
            const others = Y.state.matches.filter((match) => match.id !== existing.id);
            existing.seasonMatchNo = Y.nextOrdinals(others, payload.season, payload.start).seasonMatchNo;
          }
          Object.assign(existing, payload);
          if (scheduleChanged) {
            const derivedNow = Y.defaultDeadlines(startDate, settings);
            if (!sendDeadline) existing.signupDeadline = derivedNow.signupDeadline;
            if (!sendLock) existing.cancelLock = derivedNow.cancelLock;
          }
          Y.save();
          Y.addAudit(Y.currentUser().name, '编辑比赛', payload.title, { before, after: Y.matchSnapshot(existing) });
          const terminalOrPostponed = Y.isTerminalMatch(existing) || existing.status === 'POSTPONED';
          if (!terminalOrPostponed && (before.start !== payload.start || before.venue !== payload.venue)) {
            Y.notifyRegistrants(existing, '比赛信息变更', `「${existing.title}」时间或场地已更新。`);
          }
          Y.toast('比赛已保存');
        } else {
          const ordinals = Y.nextOrdinals(Y.state.matches, payload.season, payload.start);
          const match = {
            id: 'm' + Date.now(),
            ...payload,
            ...Y.defaultDeadlines(startDate, settings),
            ...ordinals,
            format: '8人制',
            status: 'SIGNUP_OPEN',
            createdBy: Y.currentUser().id || 1,
            createdByName: Y.currentUser().name || '管理员',
            createdAt: new Date().toISOString(),
            registrations: [],
            attendance: [],
            events: [],
            lineups: {},
            grouping: null
          };
          Y.state.matches.unshift(match);
          Y.save();
          Y.addAudit(Y.currentUser().name, '创建比赛', match.title);
          Y.toast('比赛已创建');
          selectedMatchId = match.id;
          section = 'matches';
        }
        Y.closeModal();
        render();
      });
    }

    function openPostponeModal(match, rescheduling) {
      const start = new Date(match.start);
      const end = new Date(match.end);
      const defaults = Y.defaultDeadlines(start, Y.state.settings);
      const body = `<form id="postpone-form" class="form-grid">
        ${dateTimeField('新开始时间', 'start', localInput(start))}
        ${dateTimeField('新结束时间', 'end', localInput(end))}
        ${dateTimeField('报名截止', 'signupDeadline', localInput(new Date(defaults.signupDeadline)), true)}
        ${dateTimeField('锁定', 'cancelLock', localInput(new Date(defaults.cancelLock)), true)}
        <p class="muted small full">报名记录保留；报名截止与锁定按系统设置重算（开赛前一天）；${rescheduling ? '重新排期后回报名中并恢复自动流转。' : '延期后状态为已延期，等待重新排期。'}</p>
      </form>`;
      const modal = Y.openModal(rescheduling ? '重新排期' : '延期比赛', body, `<button class="btn btn-primary" id="postpone-submit">${rescheduling ? '确认重新排期' : '确认延期'}</button><button class="btn btn-ghost" data-close-modal>取消</button>`);
      modal.querySelectorAll('[data-dt-open]').forEach((trigger) => {
        trigger.addEventListener('click', () => openDtPopover(trigger.closest('[data-dt-field]')));
      });
      function setDateTime(name, date) {
        const hidden = modal.querySelector(`[data-dt-field] input[name="${name}"]`);
        if (!hidden) return;
        hidden.value = localInput(date);
        const display = hidden.parentElement.querySelector('[data-dt-display]');
        if (display) display.value = hidden.value.replace('T', ' ');
      }
      const startField = modal.querySelector('[data-dt-field] input[name="start"]');
      startField.addEventListener('change', () => {
        if (!startField.value) return;
        const startValue = new Date(startField.value);
        const { signupDeadline, cancelLock } = Y.defaultDeadlines(startValue, Y.state.settings);
        setDateTime('end', new Date(startValue.getTime() + 2 * 60 * 60 * 1000));
        setDateTime('signupDeadline', new Date(signupDeadline));
        setDateTime('cancelLock', new Date(cancelLock));
      });
      modal.querySelector('#postpone-submit').addEventListener('click', () => {
        const form = modal.querySelector('#postpone-form');
        if (!form.reportValidity()) return;
        const data = new FormData(form);
        const startDate = new Date(data.get('start'));
        const endDate = new Date(data.get('end'));
        if (startDate.getTime() <= Date.now()) {
          Y.toast('新开始时间必须晚于当前时间');
          return;
        }
        if (startDate.getHours() * 60 + startDate.getMinutes() <= 1 * 60) {
          Y.toast('开赛时间必须晚于当天 01:00');
          return;
        }
        if (!(startDate < endDate)) {
          Y.toast('结束时间必须晚于开始时间');
          return;
        }
        const hours = (endDate - startDate) / (60 * 60 * 1000);
        if (hours < 2 || hours > 4) {
          Y.toast('开始时间与结束时间相差必须为 2–4 小时');
          return;
        }
        const cancelLock = new Date(data.get('cancelLock'));
        if (!(cancelLock < startDate)) {
          Y.toast('锁定时间必须早于开赛时间');
          return;
        }
        const changes = {
          start: startDate.toISOString(),
          end: endDate.toISOString(),
          signupDeadline: new Date(data.get('signupDeadline')).toISOString(),
          cancelLock: cancelLock.toISOString()
        };
        const result = rescheduling
          ? Y.rescheduleMatch(match, changes, Y.currentUser().name)
          : Y.postponeMatch(match, changes, Y.currentUser().name);
        if (!result.ok) {
          Y.toast(result.message);
          return;
        }
        Y.toast(rescheduling ? '比赛已重新排期' : '比赛已延期');
        Y.closeModal();
        render();
      });
    }

    function openCancelModal(match) {
      const body = `<form id="cancel-form" class="form-grid">
        <label class="full">取消原因<textarea class="input" name="reason" rows="3" required placeholder="例如：场地临时关闭"></textarea></label>
        <p class="muted small full">取消后报名记录保留但作废，不计考勤；该操作需二次确认。</p>
      </form>`;
      const modal = Y.openModal('取消比赛', body, '<button class="btn btn-danger" id="cancel-submit">确认取消</button><button class="btn btn-ghost" data-close-modal>取消</button>');
      modal.querySelector('#cancel-submit').addEventListener('click', () => {
        const form = modal.querySelector('#cancel-form');
        if (!form.reportValidity()) return;
        const reason = String(new FormData(form).get('reason') || '').trim();
        if (!reason) { Y.toast('请填写取消原因'); return; }
        if (!window.confirm(`确认取消「${match.title}」？报名记录将作废。`)) return;
        const result = Y.cancelMatch(match, reason, Y.currentUser().name);
        if (!result.ok) { Y.toast(result.message); return; }
        Y.toast('比赛已取消');
        Y.closeModal();
        render();
      });
    }

    /* ---------------- Registrations / attendance ---------------- */
    function renderRegistrations(host) {
      if (!matchSelectionInitialized) {
        const latest = Y.matchesByStartDesc()[0];
        if (latest) selectedMatchId = latest.id;
        matchSelectionInitialized = true;
      }
      const match = Y.matchById(selectedMatchId) || Y.state.matches[0];
      if (!match) {
        host.innerHTML = '<div class="empty-state card"><h2>暂无比赛</h2><p>请先创建比赛后再管理报名与考勤。</p></div>';
        return;
      }
      selectedMatchId = match.id;
      const formal = Y.confirmed(match, 'PLAYER');
      const formalWait = Y.waitlisted(match, 'PLAYER');
      const guest = Y.confirmed(match, 'GUEST');
      const waitlistCapacity = match.waitlistCapacity ?? Y.state.settings.maxWaitlist;
      const bulkTargets = [...formal, ...guest].filter((reg) => !Y.attendanceOf(match, reg.playerId));
      const voided = ['CANCELLED', 'POSTPONED'].includes(match.status);
      const canMarkAttendance = Y.hasPermission('attendance:mark:any');
      const canAddRegistration = registrationAddable(match);
      host.innerHTML = `<div class="admin-section-head">
        <div><h1>报名 / 考勤</h1><p class="muted">移除已确认报名会自动递补；已结束比赛不递补，并清理该球员本场事件、阵容、分组与考勤。</p></div>
        <div class="table-actions">
          ${matchPicker(match.id, 'data-match-picker')}
          ${canMarkAttendance ? `<button class="btn btn-primary" data-action="bulk-att"${voided || !bulkTargets.length ? ' disabled' : ''}>一键签到</button>` : ''}
        </div>
      </div>
      <div class="stat-cards">
        <div class="stat-card"><span>正式报名</span><b>${formal.length}</b><small>${match.status === 'CANCELLED' ? '已作废' : `名额 ${match.capacity}`}</small></div>
        <div class="stat-card"><span>候补（正式）</span><b>${match.status === 'CANCELLED' ? `${formalWait.length} 条` : `${formalWait.length}/${waitlistCapacity}`}</b><small>${match.status === 'CANCELLED' ? '已作废' : '全场合计'}</small></div>
        <div class="stat-card"><span>外挂报名</span><b>${guest.length}</b><small>${match.status === 'CANCELLED' ? '已作废' : `名额 ${match.guestCapacity}`}</small></div>
      </div>
      ${match.status === 'CANCELLED' ? `<div class="banner banner-warn">${Y.CANCELLED_REGISTRATION_NOTICE}</div>` : ''}
      <div class="registration-admin-grid">
        <section class="registration-admin-column">
          <h3>正式球员</h3>
          ${formal.map((reg) => regAdminRow(match, reg, false)).join('') || '<div class="empty-inline">暂无正式球员报名</div>'}
          ${formalWait.map((reg) => regAdminRow(match, reg, true)).join('')}
        </section>
        <section class="registration-admin-column">
          <h3>外挂球员 · 不设候补</h3>
          ${guest.map((reg) => regAdminRow(match, reg, false)).join('') || '<div class="empty-inline">暂无外挂球员报名</div>'}
        </section>
      </div>
      ${canAddRegistration ? `<section class="admin-form-card" style="margin-top:14px">
        <div class="admin-section-head" style="margin-bottom:0">
          <h3>补录球员</h3>
          <button class="btn btn-ghost btn-sm" data-action="add-registration">补录球员</button>
        </div>
      </section>` : ''}`;
      $('[data-match-picker]', host).addEventListener('change', (event) => {
        selectedMatchId = event.target.value;
        render();
      });
      bindAttendance(host, match);
      const bulkButton = $('[data-action="bulk-att"]', host);
      if (bulkButton) bulkButton.addEventListener('click', () => {
        if (!window.confirm(`确认将 ${bulkTargets.length} 名未记录考勤的已确认报名球员（正式/外挂）标记为「正常」？已有考勤记录的球员不受影响。`)) return;
        let failed = 0;
        bulkTargets.forEach((reg) => {
          const result = Y.markAttendance(match, reg.playerId, 'PRESENT', 'ADMIN', Y.currentUser().name);
          if (!result.ok) failed += 1;
        });
        Y.toast(failed ? `已签到 ${bulkTargets.length - failed} 人，${failed} 人失败` : `已签到 ${bulkTargets.length} 人`);
        if (failed < bulkTargets.length) render();
      });
      const addRegistrationButton = $('[data-action="add-registration"]', host);
      if (addRegistrationButton) addRegistrationButton.addEventListener('click', () => openAddRegistrationFromAttendance(match));
    }

    function regAdminRow(match, reg, waitlist) {
      const player = Y.playerById(reg.playerId);
      const attendance = Y.attendanceOf(match, reg.playerId);
      const voided = ['CANCELLED', 'POSTPONED'].includes(match.status);
      const canMark = Y.hasPermission('attendance:mark:any');
      const canRemove = Y.hasPermission('registration:remove:any');
      const badge = Y.registrationBadgeMeta(match, reg);
      return `<div class="reg-admin-row">
        ${Y.avatar(player, 'sm')}
        <div class="grow"><strong>${esc(player?.name || '未知球员')}</strong><small>#${player?.jersey ?? '—'} · ${Y.positionLabel(player?.position)}</small></div>
        <span class="badge ${badge.cls}">${badge.label}</span>
        ${voided || waitlist || !canMark ? '' : `<div class="att-buttons">
          <button class="${attendance?.status === 'PRESENT' ? 'active' : ''}" data-att="PRESENT" data-player-id="${reg.playerId}">正常</button>
          <button class="absent ${attendance?.status === 'ABSENT' ? 'active' : ''}" data-att="ABSENT" data-player-id="${reg.playerId}">缺勤</button>
        </div>`}
        ${canRemove && match.status !== 'CANCELLED' ? `<button class="icon-btn danger" data-remove="${reg.playerId}" title="移除报名">×</button>` : ''}
      </div>`;
    }

    function bindAttendance(host, match) {
      $$('[data-att]', host).forEach((button) => {
        button.addEventListener('click', () => {
          const result = Y.markAttendance(match, Number(button.dataset.playerId), button.dataset.att, 'ADMIN', Y.currentUser().name);
          Y.toast(result.ok ? '考勤已更新' : result.message);
          if (result.ok) render();
        });
      });
      $$('[data-remove]', host).forEach((button) => {
        button.addEventListener('click', () => {
          const confirmMessage = match.status === 'FINISHED'
            ? '确认移除这名球员的报名？该比赛已结束，该球员本场事件、阵容与分组记录将一并删除，考勤一并清理，排行榜等统计将重新计算；不会触发候补递补。'
            : '确认移除这名球员的报名？若为已确认报名，候补会自动递补；若已记录本场考勤，考勤记录将一并删除。';
          if (!window.confirm(confirmMessage)) return;
          const result = Y.removeRegistration(match, Number(button.dataset.remove), Y.currentUser().name);
          Y.toast(result.ok ? (result.promoted ? '已移除，候补已递补' : '已移除') : result.message);
          if (result.ok) render();
        });
      });
    }

    function openAddRegistrationFromAttendance(match) {
      openAddRegistrationDialog(match, addRegistrationCandidates(match), () => render());
    }

    /* ---------------- Events / score ---------------- */
    function renderEvents(host) {
      const match = Y.matchById(selectedMatchId) || Y.state.matches[0];
      if (!match) {
        host.innerHTML = '<div class="empty-state card"><h2>暂无比赛</h2><p>请先创建比赛后再录入事件。</p></div>';
        return;
      }
      selectedMatchId = match.id;
      const names = Y.teamNames(match);
      const events = Y.activeEvents(match).slice().sort(Y.compareEvents);
      const derived = Y.derivedScore(match);
      const hasScoring = Y.hasScoringEvents(match);
      const readOnly = ['CANCELLED', 'POSTPONED'].includes(match.status);
      const scoreEditor = hasScoring
        ? `<div class="score-editor"><strong>${esc(names.home)} ${derived.home} : ${derived.away} ${esc(names.away)}</strong></div>
           <p class="muted small">已按进球/乌龙事件推导最终比分；如需修改，请编辑或删除计分事件。</p>`
        : `<div class="score-editor">
            <label>${esc(names.home)}<input class="input" type="number" min="0" data-score="home" value="${match.score.home ?? 0}"${readOnly ? ' disabled' : ''}></label>
            <span>:</span>
            <label>${esc(names.away)}<input class="input" type="number" min="0" data-score="away" value="${match.score.away ?? 0}"${readOnly ? ' disabled' : ''}></label>
            <button class="btn btn-primary btn-sm" data-action="save-score"${readOnly ? ' disabled' : ''}>保存比分</button>
          </div>`;
      host.innerHTML = `<div class="admin-section-head">
        <div><h1>事件 / 比分</h1><p class="muted">有进球/乌龙事件时比分按事件推导；无计分事件时可录入比分。</p></div>
        ${matchPicker(match.id, 'data-match-picker')}
      </div>
      <div class="events-admin-grid">
        <section class="admin-form-card">
          <h3>比分</h3>
          ${scoreEditor}
          ${Y.eventEntryOpen(match) ? '<button class="btn btn-ghost btn-sm" data-action="add-event">+ 录入事件</button>' : '<p class="muted small">仅进行中或已结束的比赛可录入事件。</p>'}
        </section>
        <section class="admin-form-card">
          <h3>事件时间线</h3>
          ${events.length ? Y.renderEventTimeline(match, events, { canDelete: () => !readOnly, canEdit: () => !readOnly }) : '<div class="empty-inline">暂无事件</div>'}
        </section>
      </div>`;

      $('[data-match-picker]', host).addEventListener('change', (event) => {
        selectedMatchId = event.target.value;
        render();
      });
      const saveScoreButton = $('[data-action="save-score"]', host);
      if (saveScoreButton) saveScoreButton.addEventListener('click', () => {
        if (readOnly) {
          Y.toast('已取消或已延期的比赛不能修改比分');
          return;
        }
        if (Y.hasScoringEvents(match)) {
          Y.toast('已有进球/乌龙事件，最终比分按事件推导');
          return;
        }
        const home = $('[data-score="home"]', host).value;
        const away = $('[data-score="away"]', host).value;
        match.score.home = home === '' ? null : Number(home);
        match.score.away = away === '' ? null : Number(away);
        Y.save();
        Y.addAudit(Y.currentUser().name, '修改比分', `${match.title} ${match.score.home ?? '-'}-${match.score.away ?? '-'}`);
        Y.toast('比分已保存');
        render();
      });
      const addEventButton = $('[data-action="add-event"]', host);
      if (addEventButton) addEventButton.addEventListener('click', () => Y.openEventModal(match, null, { onSaved: render }));
      $$('[data-delete-event]', host).forEach((button) => {
        button.addEventListener('click', () => {
          if (!window.confirm('确认删除这条事件？')) return;
          const result = Y.deleteEvent(match, button.dataset.deleteEvent, Y.currentUser().name);
          Y.toast(result.ok ? '事件已删除' : result.message);
          if (result.ok) render();
        });
      });
      $$('[data-edit-event]', host).forEach((button) => {
        button.addEventListener('click', () => {
          const event = Y.activeEvents(match).find((item) => item.id === button.dataset.editEvent);
          if (event) Y.openEventModal(match, event, { onSaved: render });
        });
      });
    }

/* ---------------- Lineup ---------------- */
    function renderLineup(host) {
      const match = Y.matchById(selectedMatchId) || Y.state.matches[0];
      if (!match) {
        host.innerHTML = '<div class="empty-state card"><h2>暂无比赛</h2><p>请先创建比赛后再排阵容。</p></div>';
        return;
      }
      if (match.id !== selectedMatchId) selectedBenchPlayerId = null;
      selectedMatchId = match.id;
      const internal = Y.INTERNAL_TYPES.includes(match.type);
      const sideNames = Y.teamNames(match);
      if (!['HOME', 'AWAY'].includes(lineupSide)) lineupSide = Y.ourLineupSide(match);
      if (!match.lineups) match.lineups = {};
      const opponentSide = Y.isOpponentLineup(match, lineupSide);
      let eligible = [];
      try {
        eligible = Y.lineupEligiblePlayers(match, lineupSide) || [];
      } catch (error) {
        eligible = [];
      }
      const registrations = Y.confirmed(match)
        .map((registration) => ({ registration, player: Y.playerById(registration.playerId) }))
        .filter((item) => item.player);
      const groupOfSide = (playerId, side) => {
        if (!internal || !match.grouping) return '';
        const ids = match.grouping[Y.groupingTeamForSide(side)] || [];
        return ids.map(Number).includes(Number(playerId)) ? side : '';
      };
      const eligibleAllIds = new Set(Y.groupingEligiblePlayers(match).map((player) => Number(player.id)));
      const ungrouped = registrations.filter(({ player }) => eligibleAllIds.has(Number(player.id)) && !groupOfSide(player.id, 'HOME') && !groupOfSide(player.id, 'AWAY'));
      const nonParticipating = registrations.filter(({ player }) => !eligibleAllIds.has(Number(player.id)) && player.status === 'ACTIVE' && player.type === 'GUEST' && !match.includeGuests);
      const lineupRosterRow = ({ registration, player }) => `<div class="reg-admin-row">${Y.avatar(player, 'sm')}<div class="grow"><strong>${esc(player.name)}</strong><small>#${player.jersey ?? '—'} · ${Y.positionShort(player.position)} · ${registration.type === 'GUEST' ? '外挂' : '正式球员'}</small></div></div>`;
      if (!match.lineups[lineupSide]) {
        match.lineups[lineupSide] = {
          formationId: Y.DATA.defaultFormationId,
          starters: {},
          bench: opponentSide ? [] : eligible.map((player) => player.id),
          version: 0
        };
      }
      const lineup = match.lineups[lineupSide];
      if (!Array.isArray(lineup.bench)) lineup.bench = [];
      if (!opponentSide) {
        const eligibleIds = new Set(eligible.map((player) => Number(player.id)));
        Object.keys(lineup.starters || {}).forEach((slot) => {
          if (lineup.starters[slot] && !eligibleIds.has(Number(lineup.starters[slot]))) delete lineup.starters[slot];
        });
        lineup.bench = lineup.bench.filter((id) => eligibleIds.has(Number(id)));
      }
      const formation = Y.currentFormation(lineup);
      const starters = lineup.starters || {};
      const starterIds = Object.values(starters).map(Number);
      const benchIds = lineup.bench.map(Number).filter((id) => eligible.some((player) => player.id === id));
      const unassigned = eligible.filter((player) => !starterIds.includes(player.id) && !benchIds.includes(player.id));
      const rosterDiff = internal && match.grouping ? Y.groupingRosterDiff(match, match.grouping) : null;
      const staleGrouping = Boolean(rosterDiff && rosterDiff.changed);
      const playerNameOf = (id) => Y.playerById(id)?.name || `#${id}`;
      const expectedVersion = Number(lineup.version) || 0;
      const benchPlayers = benchIds.map((id) => Y.playerById(id)).filter(Boolean);
      const formationOptions = Y.allFormations().map((item) => `<option value="${item.id}" ${item.id === formation.id ? 'selected' : ''}>${esc(item.name)}</option>`).join('');
      host.innerHTML = `<div class="admin-section-head">
        <div><h1>阵容</h1><p class="muted">拖拽或点击替补，再点球场位置；点击已占位置移回替补。</p></div>
        ${matchPicker(match.id, 'data-match-picker')}
      </div>
      ${staleGrouping ? `<div class="banner banner-warn">分组名单已变化：新增 ${rosterDiff.addedIds.map(playerNameOf).join('、') || '无'}；移除 ${rosterDiff.removedIds.map(playerNameOf).join('、') || '无'}。未分组球员不会出现在首发/替补，请先到 <a href="admin.html?section=grouping&match=${match.id}">队内分组</a> 重新生成并保存。</div>` : ''}
      ${!opponentSide && starterIds.filter(Boolean).length === 0 ? '<div class="banner">尚未安排首发：请从替补中拖拽 8 名球员到球场位置。</div>' : ''}
      <div class="lineup-layout">
        <section class="lineup-panel">
          <div class="formation-bar">
            <label>阵型 <select data-formation>${formationOptions}</select></label>
            <div class="chip-row">${['HOME', 'AWAY'].map((side) => `<button class="chip ${side === lineupSide ? 'active' : ''}" data-side="${side}">${side === 'HOME' ? sideNames.home : sideNames.away}</button>`).join('')}</div>
            ${opponentSide || !Y.hasPermission('lineup:edit:any') ? '' : '<button class="btn btn-ghost btn-sm" data-action="save-template">另存为模板</button>'}
            ${Y.hasPermission('lineup:edit:any') ? `<button class="btn btn-primary btn-sm" data-action="save-lineup"${Y.isTerminalMatch(match) || match.status === 'POSTPONED' ? ' disabled' : ''}>保存阵容</button>` : '<span class="muted small">只读</span>'}
          </div>
          ${Y.pitchHtml(lineup, opponentSide ? {} : Y.playerMap(), true)}
          <p class="muted small">当前 ${formation.name} · ${opponentSide ? '对手方仅记录阵型与占位槽位，不录入球员姓名' : `已排 ${Object.keys(starters).length}/8`}${!opponentSide && internal && !match.grouping ? ' · 尚未生成分组，暂用全部确认名单' : ''}${!opponentSide && internal && match.grouping ? ' · 仅显示当前分组球员' : ''}${!opponentSide ? ' · 修改需点击“保存阵容”生效' : ''}</p>
        </section>
        <section class="bench-panel">
          <h3>替补</h3>
          <div class="bench-list">${opponentSide ? '<div class="empty-inline">对手方不录入球员，仅记录阵型和占位槽位</div>' : (benchPlayers.map((player) => `<div class="bench-item ${selectedBenchPlayerId === player.id ? 'selected' : ''}" draggable="true" data-bench-player="${player.id}">${Y.avatar(player, 'xs')}<span>${esc(player.name)}</span><small>#${player.jersey ?? '—'} · ${Y.positionShort(player.position)}</small><button class="icon-btn" type="button" data-bench-remove="${player.id}" title="移出替补">×</button></div>`).join('') || '<div class="empty-inline">暂无替补</div>')}</div>
          ${opponentSide ? '' : `<h3 style="margin-top:14px">未分配</h3><div class="bench-list">${unassigned.map((player) => `<div class="bench-item"><span>${esc(player.name)}</span><small>#${player.jersey ?? '—'} · ${Y.positionShort(player.position)}</small><button class="btn btn-ghost btn-sm" type="button" data-bench-add="${player.id}">加入替补</button></div>`).join('') || '<div class="empty-inline">名单已全部分配</div>'}</div>`}
        </section>
      </div>
      <section class="card" style="margin-top:14px">
        <div class="card-head"><h2>报名球员</h2><span class="muted">${registrations.length} 人 · 按分组选择队伍</span></div>
        ${internal && match.grouping ? `<div class="group-admin-grid">${['HOME', 'AWAY'].map((side) => {
          const teamName = side === 'HOME' ? sideNames.home : sideNames.away;
          const list = registrations.filter(({ player }) => groupOfSide(player.id, side));
          return `<div class="group-column lineup-roster-column ${side === lineupSide ? 'active' : ''}" data-lineup-team="${side}"><div class="group-head"><strong>${esc(teamName)}</strong><span>${list.length} 人</span></div>${list.map(({ player }) => `<span class="player-chip">${Y.avatar(player, 'xs')}<span>${esc(player.name)}</span><small>#${player.jersey ?? '—'} · ${Y.positionShort(player.position)}</small></span>`).join('') || '<div class="empty-inline">该队暂无报名球员</div>'}</div>`;
        }).join('')}</div>${ungrouped.length ? `<div style="margin-top:12px"><h3>未分组（无法排入阵容）</h3><div class="group-roster-list">${ungrouped.map(lineupRosterRow).join('')}</div></div>` : ''}${nonParticipating.length ? `<div style="margin-top:12px"><h3>不参与（外挂）</h3><div class="group-roster-list">${nonParticipating.map(lineupRosterRow).join('')}</div></div>` : ''}
        <p class="muted small" style="margin-top:10px">点击橙队/兰队切换阵容；每队只能拖拽、移动和保存本队分组成员。</p>`
        : `<div class="group-roster-list">${registrations.map(lineupRosterRow).join('') || '<div class="empty-inline">本场暂无确认报名球员</div>'}</div>`}
      </section>`;
      $('[data-match-picker]', host).addEventListener('change', (event) => {
        selectedMatchId = event.target.value;
        selectedBenchPlayerId = null;
        const next = Y.matchById(selectedMatchId);
        lineupSide = Y.ourLineupSide(next);
        render();
      });
      const formationSelect = $('[data-formation]', host);
      formationSelect.addEventListener('change', () => {
        if (Object.keys(lineup.starters).length && !window.confirm('切换阵型会清空当前首发，确认继续？')) {
          formationSelect.value = lineup.formationId;
          return;
        }
        lineup.formationId = formationSelect.value;
        lineup.starters = {};
        lineup.bench = eligible.map((player) => player.id);
        selectedBenchPlayerId = null;
        Y.toast('阵型已切换，请重新安排首发并保存');
        render();
      });
      $$('[data-side]', host).forEach((button) => {
        button.addEventListener('click', () => {
          lineupSide = button.dataset.side;
          selectedBenchPlayerId = null;
          render();
        });
      });
      $$('[data-lineup-team]', host).forEach((column) => {
        column.addEventListener('click', () => {
          lineupSide = column.dataset.lineupTeam;
          selectedBenchPlayerId = null;
          render();
        });
      });
      const saveLineup = $('[data-action="save-lineup"]', host);
      if (saveLineup) saveLineup.addEventListener('click', () => {
        if (!Y.hasPermission('lineup:edit:any')) { Y.toast('没有编辑阵容的权限'); return; }
        const result = Y.commitLineup(match, lineupSide, expectedVersion, Y.currentUser().name);
        if (!result.ok) {
          Y.toast(result.message);
          return;
        }
        Y.toast('阵容已保存');
        render();
      });
      const templateButton = $('[data-action="save-template"]', host);
      if (templateButton) {
        templateButton.addEventListener('click', () => {
          const name = window.prompt('模板名称', `${formation.name} 变体`);
          if (!name || !name.trim()) return;
          const base = Y.currentFormation(lineup);
          Y.state.customFormations.push({
            id: 'cf_' + Date.now(),
            name: name.trim(),
            baseId: base.id,
            slots: base.slots.map((slot) => ({ ...slot })),
            createdAt: new Date().toISOString(),
            createdBy: Y.currentUser().name
          });
          const template = Y.state.customFormations[Y.state.customFormations.length - 1];
          Y.addAudit(Y.currentUser().name, '保存阵型模板', name.trim(),
            { after: { templateId: template.id, name: template.name } }, { save: false });
          Y.persistCatalogsAndAudit();
          Y.toast('模板已保存，可在阵型列表中选择');
          render();
        });
      }
      $$('[data-bench-player]', host).forEach((item) => {
        item.addEventListener('click', (event) => {
          if (event.target.closest('[data-bench-remove]')) return;
          selectedBenchPlayerId = Number(item.dataset.benchPlayer);
          render();
        });
        item.addEventListener('dragstart', (event) => {
          event.dataTransfer.setData('text/plain', item.dataset.benchPlayer);
          event.dataTransfer.effectAllowed = 'move';
        });
      });
      $$('[data-bench-remove]', host).forEach((button) => {
        button.addEventListener('click', () => {
          Y.removeFromBench(lineup, Number(button.dataset.benchRemove));
          selectedBenchPlayerId = null;
          render();
        });
      });
      $$('[data-bench-add]', host).forEach((button) => {
        button.addEventListener('click', () => {
          Y.addToBench(lineup, Number(button.dataset.benchAdd));
          render();
        });
      });
      $$('[data-slot]', host).forEach((slot) => {
        slot.addEventListener('click', () => {
          if (opponentSide) return;
          const slotId = slot.dataset.slot;
          if (selectedBenchPlayerId) {
            placePlayer(lineup, slotId, selectedBenchPlayerId);
            selectedBenchPlayerId = null;
            render();
          } else if (lineup.starters[slotId]) {
            const playerId = Number(lineup.starters[slotId]);
            delete lineup.starters[slotId];
            Y.addToBench(lineup, playerId);
            render();
          }
        });
        slot.addEventListener('dragover', (event) => {
          if (opponentSide) return;
          event.preventDefault();
          slot.classList.add('drag-over');
        });
        slot.addEventListener('dragleave', () => slot.classList.remove('drag-over'));
        slot.addEventListener('drop', (event) => {
          event.preventDefault();
          slot.classList.remove('drag-over');
          if (opponentSide) return;
          const slotId = slot.dataset.slot;
          const starterSlot = event.dataTransfer.getData('application/x-starter-slot');
          if (starterSlot) {
            const from = lineup.starters[starterSlot];
            const to = lineup.starters[slotId];
            if (from) {
              lineup.starters[slotId] = from;
              if (to) lineup.starters[starterSlot] = to;
              else delete lineup.starters[starterSlot];
              render();
            }
            return;
          }
          const playerId = Number(event.dataTransfer.getData('text/plain'));
          if (!playerId) return;
          placePlayer(lineup, slotId, playerId);
          render();
        });
      });
      $$('[data-drag-starter]', host).forEach((slot) => {
        slot.addEventListener('dragstart', (event) => {
          event.dataTransfer.setData('application/x-starter-slot', slot.dataset.dragStarter);
          event.dataTransfer.effectAllowed = 'move';
        });
      });
    }

    function placePlayer(lineup, slotId, playerId) {
      Object.keys(lineup.starters).forEach((key) => {
        if (Number(lineup.starters[key]) === Number(playerId)) delete lineup.starters[key];
      });
      const displaced = lineup.starters[slotId];
      lineup.starters[slotId] = Number(playerId);
      if (displaced) Y.addToBench(lineup, displaced);
      Y.removeFromBench(lineup, playerId);
    }

    /* ---------------- Grouping ---------------- */
    function fixedSideText(side, refs) {
      return refs && refs.length ? `${side} = ${refs.map((group) => group.name).join(' + ')}` : '';
    }

    function renderGrouping(host) {
      const candidates = Y.state.matches.filter((match) => Y.INTERNAL_TYPES.includes(match.type));
      if (!candidates.length) {
        host.innerHTML = '<div class="empty-state card"><h2>没有队内赛/训练赛</h2><p>对外比赛不参与队内分组。</p></div>';
        return;
      }
      let match = Y.matchById(groupingMatchId);
      if (!match || !Y.INTERNAL_TYPES.includes(match.type)) {
        match = candidates[0];
        groupingMatchId = match.id;
      }
      const grouping = match.grouping;
      const currentStrategy = Y.normalizeGroupingStrategy(grouping ? grouping.strategy : groupingStrategyCode);
      const fixedCycle = (Y.state.fixedGroupCycles || []).find((item) => Number(item.status) === 1);
      const fixedGroups = fixedCycle ? fixedCycle.groups || [] : [];
      const defaultFixedGroupNos = { A: [1, 5], B: [2, 6] }; // 1-based 组号
      const fixedGroupOptions = (side, index) => {
        const selected = defaultFixedGroupNos[side][index - 1];
        if (!fixedGroups.length) return '<option value="">未公示</option>';
        return '<option value="">不选</option>' + fixedGroups.map((group) => `<option value="${group.groupNo}" ${Number(group.groupNo) === selected ? 'selected' : ''}>${esc(group.name)}</option>`).join('');
      };
      const locked = match.status === 'LOCKED';
      const canGenerate = Y.hasPermission('grouping:generate:any');
      const summary = grouping ? Y.groupingSummary(match, grouping) : null;
      const rosterDiff = summary ? summary.rosterDiff : { changed: false, addedIds: [], removedIds: [] };
      const eligibleCount = Y.groupingEligiblePlayers(match).length;
      const registrations = Y.confirmed(match)
        .map((registration) => ({ registration, player: Y.playerById(registration.playerId) }))
        .filter((item) => item.player);
      const groupOf = (playerId) => {
        if (!grouping) return '';
        if ((grouping.A || []).includes(Number(playerId))) return 'A';
        if ((grouping.B || []).includes(Number(playerId))) return 'B';
        return '';
      };
      const ungrouped = registrations.filter(({ player }) => !groupOf(player.id));
      const rosterRow = ({ registration, player }) => {
        const group = groupOf(player.id);
        const groupLabel = group ? Y.groupingTeamName(match, group) : (registration.type === 'GUEST' && !match.includeGuests ? '外挂（本场不参与）' : '未分组');
        return `<div class="reg-admin-row">${Y.avatar(player, 'sm')}<div class="grow"><strong>${esc(player.name)}</strong><small>#${player.jersey ?? '—'} · ${Y.positionLabel(player.position)} · ${registration.type === 'GUEST' ? '外挂' : '正式球员'} · ${Y.stars(player.skill)} ${Number(player.skill).toFixed(2)}</small></div><span class="badge ${group ? 'badge-open' : 'badge-muted'}">${groupLabel}</span></div>`;
      };
      const nameOf = (id) => Y.playerById(id)?.name || `#${id}`;
      const warnings = Y.combinedWarnings(grouping, summary);
      host.innerHTML = `<div class="admin-section-head">
        <div><h1>队内分组</h1><p class="muted">按所选策略均衡；仅锁定状态可生成、调整和保存。</p></div>
        <div class="table-actions">
          <select class="input input-sm" data-group-match>${candidates.map((item) => `<option value="${item.id}" ${item.id === match.id ? 'selected' : ''}>第${item.seasonMatchNo}场（累计${item.totalMatchNo}场） · ${esc(item.title)} · ${Y.formatDate(item.start)}</option>`).join('')}</select>
          <button class="btn btn-ghost btn-sm" data-action="grouping-rules">规则说明</button>
          ${canGenerate ? `<select class="input input-sm" data-group-strategy title="分组策略">${[0, 1, 2].map((code) => `<option value="${code}" ${(grouping ? Number(grouping.strategy) : groupingStrategyCode) === code ? 'selected' : ''}>${Y.groupingStrategyLabel(code)}${code === 0 ? '（默认）' : ''}</option>`).join('')}</select>` : ''}
          ${canGenerate ? `<button class="btn btn-primary btn-sm" data-action="generate-grouping"${locked ? '' : ' disabled title="仅锁定状态可生成/重新分组"'}>${grouping ? '重新分组' : '生成分组'}</button>${grouping ? `<button class="btn btn-ghost btn-sm" data-action="clear-grouping"${locked ? '' : ' disabled title="仅锁定状态可清除分组"'}>清除分组</button>` : ''}` : '<span class="muted small">只读</span>'}
        </div>
      </div>
      ${canGenerate ? `<div class="card" data-fg-selector style="margin-top:12px;display:${currentStrategy === 2 ? 'block' : 'none'};padding:10px 12px">
        <div class="muted small" style="margin-bottom:8px">按固定小组：每队选择 1–4 个固定组（当前季度已公示；两侧互不重叠，缺席从机动池自动补位）</div>
        <div style="display:flex;gap:8px;flex-wrap:wrap">
          ${['A', 'B'].map((side) => `<div style="display:flex;gap:6px;align-items:center">${side} 队
            ${[1, 2, 3, 4].map((index) => `<select class="input input-sm" data-fg-${side.toLowerCase()}${index}>${fixedGroupOptions(side, index)}</select>`).join('')}
          </div>`).join('')}
        </div>
      </div>` : ''}
      ${locked ? '' : '<div class="banner banner-warn">只有锁定状态才能进行分组；如需清除或重新分组，请先把比赛状态重置为“锁定”。</div>'}
      ${rosterDiff.changed ? `<div class="banner banner-warn">名单已变化，建议重新生成。新增：${rosterDiff.addedIds.map(nameOf).join('、') || '无'}；移除：${rosterDiff.removedIds.map(nameOf).join('、') || '无'}。</div>` : ''}
      ${warnings.length ? `<div class="banner banner-warn">${warnings.map(esc).join('；')}</div>` : ''}
      <p class="muted small">参与分组 ${eligibleCount} 人 · 策略：${Y.groupingStrategyLabel(currentStrategy)}${summary ? ` · 总分差 ${summary.diff.toFixed(2)}` : ''}${grouping && currentStrategy === 2 && grouping.fixedGroups ? ` · ${fixedSideText('A', grouping.fixedGroups.A)} · ${fixedSideText('B', grouping.fixedGroups.B)}` : ''}</p>
      ${grouping && grouping.fills && grouping.fills.length ? `<div class="banner">自动补位（机动池）：${grouping.fills.map((fill) => `${fill.groupNo}：${esc(fill.name)}（${esc(fill.positionLabel)} · ${fill.reason === 'POSITION_MATCH' ? '位置补位' : '较少补入'}）`).join('；')}</div>` : ''}
      ${grouping
        ? `<div class="group-admin-grid">${['A', 'B'].map((team) => groupAdminColumn(match, team, summary, grouping)).join('')}</div>
           <div class="card" style="margin-top:14px"><div class="between"><span class="muted small">保存后不随报名变化自动重算；名单变化时提示重新生成。</span>${canGenerate ? `<button class="btn btn-primary btn-sm" data-action="save-grouping"${locked ? '' : ' disabled'}>保存分组</button>` : '<span class="muted small">只读</span>'}</div></div>`
        : `<div class="empty-state card"><h2>尚未生成</h2><p>${locked ? '点击右上角“生成分组”，按确认名单自动分成两队。' : '比赛锁定后才能生成分组。'}</p></div>`}
      <section class="card" style="margin-top:14px">
        <div class="card-head"><h2>本场报名球员</h2><span class="muted">${registrations.length} 人 · 正式球员 / 外挂</span></div>
        ${grouping ? `<div class="group-admin-grid">
          ${['A', 'B'].map((team) => `<div class="group-column"><div class="group-head"><strong>${Y.groupingTeamName(match, team)}</strong><span>${registrations.filter(({ player }) => groupOf(player.id) === team).length} 人</span></div>${registrations.filter(({ player }) => groupOf(player.id) === team).map(rosterRow).join('') || '<div class="empty-inline">该队暂无球员</div>'}</div>`).join('')}
        </div>
        ${ungrouped.length ? `<div style="margin-top:12px"><h3>未分组 / 不参与</h3><div class="group-roster-list">${ungrouped.map(rosterRow).join('')}</div></div>` : ''}`
        : `<div class="group-roster-list">${registrations.map(rosterRow).join('') || '<div class="empty-inline">本场暂无确认报名球员</div>'}</div>`}
      </section>`;
      $('[data-action="grouping-rules"]', host).addEventListener('click', () => {
        Y.openModal('分组规则说明', groupingRulesHtml());
      });
      $('[data-group-match]', host).addEventListener('change', (event) => {
        groupingMatchId = event.target.value;
        const nextMatch = Y.matchById(groupingMatchId);
        groupingStrategyCode = nextMatch && nextMatch.grouping
          ? Y.normalizeGroupingStrategy(nextMatch.grouping.strategy) : 0;
        render();
      });
      // P-193：两侧固定组互斥，选中对侧已用的组时提示并清空（演示级，提交时 buildFixedGrouping 再校验）。
      const fixedSelects = Array.from(host.querySelectorAll(
        '[data-fg-a1],[data-fg-a2],[data-fg-a3],[data-fg-a4],' +
        '[data-fg-b1],[data-fg-b2],[data-fg-b3],[data-fg-b4]'));
      fixedSelects.forEach((select) => {
        select.addEventListener('change', () => {
          if (!select.value) return;
          if (fixedSelects.some((item) => item !== select && item.value === select.value)) {
            Y.toast('同一固定组不能同时出现在 A/B 两侧');
            select.value = '';
          }
        });
      });
      const strategySelect = $('[data-group-strategy]', host);
      if (strategySelect) {
        strategySelect.addEventListener('change', (event) => {
          groupingStrategyCode = Y.normalizeGroupingStrategy(event.target.value);
          const selector = $('[data-fg-selector]', host);
          if (selector) selector.style.display = groupingStrategyCode === 2 ? 'block' : 'none';
        });
      }
      const generate = $('[data-action="generate-grouping"]', host);
      if (generate) {
        generate.addEventListener('click', () => {
          if (!locked) {
            Y.toast('只有锁定状态才能进行分组');
            return;
          }
          if (match.grouping && !window.confirm('重新生成会覆盖当前分组，继续？')) return;
          const strategyCode = Y.normalizeGroupingStrategy($('[data-group-strategy]', host)?.value);
          const result = strategyCode === 2
            ? Y.buildFixedGrouping(
              match,
              [1, 2, 3, 4].map((index) => Number($(`[data-fg-a${index}]`, host)?.value)).filter((value) => value > 0),
              [1, 2, 3, 4].map((index) => Number($(`[data-fg-b${index}]`, host)?.value)).filter((value) => value > 0)
            )
            : Y.buildGrouping(match, strategyCode);
          if (!result.ok) {
            Y.toast(result.message);
            return;
          }
          groupingStrategyCode = strategyCode;
          match.grouping = result.grouping;
          Y.save();
          Y.addAudit(Y.currentUser().name, '生成分组', match.title, { after: { warnings: result.grouping.warnings } });
          Y.toast(result.grouping.warnings[0] || '分组已生成');
          render();
        });
      }
      const save = $('[data-action="save-grouping"]', host);
      if (save) {
        save.addEventListener('click', () => {
          if (!locked) {
            Y.toast('只有锁定状态才能保存分组');
            return;
          }
          const warningText = warnings.length ? `（${warnings.join('；')}）` : '';
          if ((rosterDiff.changed || warnings.length) &&
            !window.confirm(`名单已变化或存在约束问题${warningText}，仍要保存当前分组？`)) return;
          const result = Y.saveGroupingSnapshot(match, Y.currentUser().name);
          Y.toast(result.ok ? '分组已保存' : result.message);
          if (result.ok) render();
        });
      }
      const clear = $('[data-action="clear-grouping"]', host);
      if (clear) {
        clear.addEventListener('click', () => {
          if (!locked) { Y.toast('只有锁定状态才能清除分组'); return; }
          if (!window.confirm('清除当前分组后可重新生成，确认继续？')) return;
          match.grouping = null;
          Y.save();
          Y.addAudit(Y.currentUser().name, '清除分组', match.title);
          Y.toast('分组已清除，可重新生成');
          render();
        });
      }
      $$('[data-group-captain-pick]', host).forEach((item) => {
        item.addEventListener('click', () => {
          if (!locked || !canGenerate) return;
          const team = item.dataset.groupCaptainPick;
          const groupedMatch = Y.matchById(groupingMatchId);
          if (!groupedMatch || !groupedMatch.grouping) return;
          const grouping = groupedMatch.grouping;
          const captains = grouping.captains || { A: null, B: null };
          const ids = grouping[team] || [];
          const modal = Y.openModal(`分配 ${team} 队队长`, `
            <div class="form-grid">
              <label><input type="radio" name="group-captain" value="" ${captains[team] == null ? 'checked' : ''}> 不设队长</label>
              ${ids.map((id) => {
                const player = Y.playerById(id);
                if (!player) return '';
                return `<label><input type="radio" name="group-captain" value="${player.id}" ${Number(captains[team]) === Number(player.id) ? 'checked' : ''}> ${esc(player.name)} #${player.jersey ?? '—'} · ${Y.positionLabel(player.position)}</label>`;
              }).join('')}
            </div>`, '<button class="btn btn-primary btn-sm" id="group-captain-confirm">确定</button><button class="btn btn-ghost btn-sm" data-close-modal>取消</button>');
          modal.querySelector('#group-captain-confirm').addEventListener('click', () => {
            if (grouping.savedAt &&
              !window.confirm('当前分组已保存；修改队长后将回到草稿状态，需要再次保存。是否继续？')) return;
            const checked = modal.querySelector('input[name="group-captain"]:checked');
            const playerId = checked && checked.value ? Number(checked.value) : null;
            grouping.captains = { A: captains.A, B: captains.B };
            grouping.captains[team] = playerId;
            grouping.savedAt = null;
            grouping.snapshot = null;
            Y.save();
            Y.closeModal();
            render();
          });
        });
      });
      $$('[data-group-player]', host).forEach((item) => {
        item.addEventListener('dragstart', (event) => {
          if (!locked) {
            event.preventDefault();
            return;
          }
          event.dataTransfer.setData('application/x-group-player', item.dataset.groupPlayer);
          event.dataTransfer.setData('application/x-group-from', item.dataset.from);
          event.dataTransfer.effectAllowed = 'move';
        });
      });
      $$('[data-drop-team]', host).forEach((column) => {
        column.addEventListener('dragover', (event) => {
          event.preventDefault();
          column.classList.add('drag-over');
        });
        column.addEventListener('dragleave', () => column.classList.remove('drag-over'));
        column.addEventListener('drop', (event) => {
          event.preventDefault();
          column.classList.remove('drag-over');
          if (!locked) {
            Y.toast('只有锁定状态才能调整分组');
            return;
          }
          const playerId = Number(event.dataTransfer.getData('application/x-group-player'));
          const from = event.dataTransfer.getData('application/x-group-from');
          const to = column.dataset.dropTeam;
          if (!playerId || !from || from === to) return;
          const groupedMatch = Y.matchById(groupingMatchId);
          groupedMatch.grouping[from] = groupedMatch.grouping[from].filter((id) => id !== playerId);
          groupedMatch.grouping[to].push(playerId);
          if (groupedMatch.grouping.captains && Number(groupedMatch.grouping.captains[from]) === playerId) {
            groupedMatch.grouping.captains[from] = null;
          }
          groupedMatch.grouping.savedAt = null;
          groupedMatch.grouping.snapshot = null;
          Y.save();
          render();
        });
      });
    }

    function groupAdminColumn(match, team, summary, grouping) {
      const ids = (grouping && grouping[team]) || [];
      const players = ids.map((id) => Y.playerById(id)).filter(Boolean);
      const captains = (grouping && grouping.captains) || { A: null, B: null };
      const editable = Y.hasPermission('grouping:generate:any') && match.status === 'LOCKED';
      const total = team === 'A' ? (summary ? summary.totalA : 0) : (summary ? summary.totalB : 0);
      const pos = team === 'A' ? (summary ? summary.posA : {}) : (summary ? summary.posB : {});
      const posText = Y.GROUP_POSITIONS
        .map((key) => `${Y.positionLabel(key)} ${pos[key] || 0}`).join(' · ');
      const scoreOf = (id) => (grouping && grouping.scores && grouping.scores[id]) || null;
      return `<div class="group-admin-column" data-drop-team="${team}">
        <div class="group-admin-head"><div class="group-title"><strong>${Y.groupingTeamName(match, team)}</strong>${editable ? `<div style="margin-top:6px"><button class="btn btn-ghost btn-sm" type="button" data-group-captain-pick="${team}"${players.length ? '' : ' disabled'}>分配队长</button></div>` : ''}</div><span>${players.length} 人 · 总分 ${total.toFixed(2)}</span><small>${posText}</small></div>
        ${players.map((player) => {
          const score = scoreOf(player.id);
          const starLevel = score && score.final != null ? Number(score.final) : Number(player.skill);
          const detail = score
            ? `${Y.stars(starLevel)} · ${Number(score.final).toFixed(2)}`
            : `${Y.stars(starLevel)}`;
          const isCaptain = Number(captains[team]) === Number(player.id);
          return `<div class="group-player" draggable="true" data-group-player="${player.id}" data-from="${team}">${Y.avatar(player, 'xs')}<span>${esc(player.name)} #${player.jersey ?? '—'} · ${Y.positionLabel(player.position)}</span>${isCaptain ? '<span class="badge badge-open">队长</span>' : ''}<small>${detail}</small></div>`;
        }).join('') || '<div class="empty-inline">拖球员到这里</div>'}
      </div>`;
    }

    /* ---------------- Players ---------------- */
    function hasJerseyConflict(candidateJersey, excludeId, { activeOnly = false } = {}) {
      if (candidateJersey == null) return false;
      const jersey = Number(candidateJersey);
      return Y.state.players.some((item) =>
        item.id !== excludeId && item.type === 'PLAYER' && item.jersey != null
        && (!activeOnly || item.status === 'ACTIVE')
        && Number(item.jersey) === jersey);
    }

    function renderPlayers(host) {
      const jerseyRank = (player) => (player.jersey == null ? -1 : Number(player.jersey));
      const players = Y.state.players.slice().sort((a, b) => {
        if (a.type !== b.type) return a.type === 'PLAYER' ? -1 : 1;
        return jerseyRank(a) - jerseyRank(b);
      });
      const selected = (field, value) => playerFilters[field] === value ? ' selected' : '';
      host.innerHTML = `<div class="admin-section-head">
        <div><h1>球员</h1><p class="muted">新增、审核、外挂转正、转为外挂、注销与恢复；历史数据保留。</p></div>
        ${Y.hasPermission('player:edit:any') ? '<button class="btn btn-primary btn-sm" data-player-create>新增球员</button>' : ''}
      </div>
      <form class="schedule-filters" data-player-filter-form>
        <label class="filter-field grow"><span>姓名</span><input class="input input-sm" data-player-filter="name" placeholder="搜索球员姓名" value="${esc(playerFilters.name)}"></label>
        <label class="filter-field"><span>地区</span><input class="input input-sm" data-player-filter="region" placeholder="搜索地区" value="${esc(playerFilters.region)}"></label>
        <label class="filter-field"><span>类型</span><select class="input input-sm" data-player-filter="type"><option value="ALL">全部</option><option value="PLAYER"${selected('type', 'PLAYER')}>正式</option><option value="GUEST"${selected('type', 'GUEST')}>外挂</option></select></label>
        <label class="filter-field"><span>管理员</span><select class="input input-sm" data-player-filter="admin"><option value="ALL">全部</option><option value="YES"${selected('admin', 'YES')}>是</option><option value="NO"${selected('admin', 'NO')}>否</option></select></label>
        <label class="filter-field"><span>状态</span><select class="input input-sm" data-player-filter="status"><option value="ALL">全部</option><option value="ACTIVE"${selected('status', 'ACTIVE')}>正常</option><option value="PENDING"${selected('status', 'PENDING')}>待审核</option><option value="DISABLED"${selected('status', 'DISABLED')}>已注销</option></select></label>
        <label class="filter-field"><span>位置</span><select class="input input-sm" data-player-filter="position"><option value="ALL">全部</option>${Y.GROUP_POSITIONS.map((code) => `<option value="${code}"${selected('position', code)}>${Y.positionLabel(code)}</option>`).join('')}</select></label>
        <label class="filter-field"><span>星级</span><select class="input input-sm" data-player-filter="skill"><option value="ALL">全部</option>${[['1', '1 星'], ['2', '1 星半'], ['3', '2 星'], ['4', '2 星半'], ['5', '3 星'], ['6', '3 星半'], ['7', '4 星'], ['8', '4 星半'], ['9', '5 星']].map(([value, label]) => `<option value="${value}"${selected('skill', value)}>${label}</option>`).join('')}</select></label>
        <label class="filter-field"><span>排序</span><select class="input input-sm" data-player-sort>
          ${[['default', '默认（待审核→正式→外挂）'], ['jersey:asc', '号码 ↑'], ['jersey:desc', '号码 ↓'], ['skill:desc', '星级 ↓'], ['skill:asc', '星级 ↑'], ['position:asc', '位置 ↑'], ['position:desc', '位置 ↓'], ['region:asc', '地区 ↑'], ['region:desc', '地区 ↓'], ['type:asc', '类型 ↑'], ['type:desc', '类型 ↓'], ['status:asc', '状态 ↑'], ['status:desc', '状态 ↓'], ['admin:asc', '管理员 ↑'], ['admin:desc', '管理员 ↓']].map(([value, label]) => `<option value="${value}"${playerSort === value ? ' selected' : ''}>${label}</option>`).join('')}
        </select></label>
        <button class="btn btn-primary btn-sm" type="submit" data-player-search>搜索</button>
        <button class="btn btn-ghost btn-sm" type="button" data-player-reset>重置</button>
      </form>
      <div class="table-wrap" data-players-table></div>`;

      function renderTable() {
        const term = playerFilters.name.trim().toLowerCase();
        const list = players.filter((player) => {
          if (term && !player.name.toLowerCase().includes(term)) return false;
          if (playerFilters.region.trim() && !(player.region || '').toLowerCase().includes(playerFilters.region.trim().toLowerCase())) return false;
          if (playerFilters.type !== 'ALL' && player.type !== playerFilters.type) return false;
          if (playerFilters.admin !== 'ALL' && (Y.rolesOf(player).includes('ADMIN') ? 'YES' : 'NO') !== playerFilters.admin) return false;
          if (playerFilters.status !== 'ALL' && player.status !== playerFilters.status) return false;
          if (playerFilters.position !== 'ALL' && player.position !== playerFilters.position) return false;
          if (playerFilters.skill !== 'ALL') {
            const level = Number(playerFilters.skill);
            const value = Number(player.skill);
            if (level === 9 ? value !== 5 : !(value >= 1 + 0.5 * (level - 1) && value < 1 + 0.5 * level)) return false;
          }
          return true;
        });
        const [sortKey, sortDir] = playerSort.split(':');
        const defaultGroup = (player) => player.status === 'PENDING' ? 0 : player.status === 'ACTIVE' ? (player.type === 'PLAYER' ? 1 : 2) : 3;
        const jerseyOrder = (a, b) => a.jersey == null ? (b.jersey == null ? 0 : 1) : b.jersey == null ? -1 : Number(a.jersey) - Number(b.jersey);
        if (sortKey === 'default') list.sort((a, b) => defaultGroup(a) - defaultGroup(b) || jerseyOrder(a, b) || Number(a.id) - Number(b.id));
        else if (sortKey === 'jersey') list.sort((a, b) => jerseyRank(a) - jerseyRank(b));
        else if (sortKey === 'skill') list.sort((a, b) => a.skill - b.skill || Y.positionRank(a.position) - Y.positionRank(b.position));
        else if (sortKey === 'position') list.sort((a, b) => Y.positionRank(a.position) - Y.positionRank(b.position));
        else if (sortKey === 'region') list.sort((a, b) => (a.region || '').localeCompare(b.region || '', 'zh-CN'));
        else if (sortKey === 'type') list.sort((a, b) => (a.type === 'GUEST' ? 0 : 1) - (b.type === 'GUEST' ? 0 : 1));
        else if (sortKey === 'status') list.sort((a, b) => ['PENDING', 'ACTIVE', 'DISABLED'].indexOf(a.status) - ['PENDING', 'ACTIVE', 'DISABLED'].indexOf(b.status));
        else if (sortKey === 'admin') list.sort((a, b) => Number(Y.rolesOf(a).includes('ADMIN')) - Number(Y.rolesOf(b).includes('ADMIN')));
        else list.sort((a, b) => jerseyRank(a) - jerseyRank(b));
        if (sortDir === 'desc') list.reverse();
        const paged = Y.paginate(list, playerPage, playerPageSize);
        playerPage = paged.page;
        const canEdit = Y.hasPermission('player:edit:any');
        const canApprove = Y.hasPermission('user:approve:any');
        $('[data-players-table]', host).innerHTML = `<table class="data-table">
          <thead><tr><th>号码</th><th>头像</th><th>姓名</th><th>地区</th><th>备注</th><th>类型</th><th>管理员</th><th>状态</th><th>位置</th><th>星级</th><th>微信</th><th>操作</th></tr></thead>
          <tbody>${paged.items.map((player) => `<tr>
            <td>${player.jersey == null ? '—' : `#${player.jersey}`}</td>
            <td>${Y.avatar(player, 'sm')}</td>
            <td><strong>${esc(player.name)}</strong></td>
            <td>${esc(player.region || '—')}</td>
            <td>${esc(player.remark || '—')}</td>
            <td><span class="badge ${player.type === 'PLAYER' ? 'badge-formal' : 'badge-muted'}">${player.type === 'PLAYER' ? '正式' : '外挂'}</span></td>
            <td>${Y.rolesOf(player).includes('ADMIN') ? '是' : ''}</td>
            <td><span class="badge ${player.status === 'ACTIVE' ? 'badge-open' : player.status === 'PENDING' ? 'badge-postponed' : 'badge-cancelled'}">${player.status === 'ACTIVE' ? '正常' : player.status === 'PENDING' ? '待审核' : '已注销'}</span></td>
            <td>${Y.positionLabel(player.position)}</td>
            <td>${Y.stars(player.skill)}</td>
            <td>${player.wechat ? '已绑定' : '未绑定'}</td>
            <td><div class="table-actions">
              ${canEdit ? `<button class="btn btn-ghost btn-sm" data-player-action="edit" data-player-id="${player.id}">编辑</button>` : ''}
              ${canEdit && player.wechat ? `<button class="btn btn-ghost btn-sm" data-player-action="wechat-unbind" data-player-id="${player.id}">解绑微信</button>` : ''}
              ${canApprove && player.status === 'PENDING' ? `<button class="btn btn-primary btn-sm" data-player-action="approve" data-player-id="${player.id}">通过</button>` : ''}
              ${canEdit && player.type === 'GUEST' && player.status === 'ACTIVE' ? `<button class="btn btn-ghost btn-sm" data-player-action="convert" data-player-id="${player.id}">转正</button>` : ''}
              ${canEdit && player.type === 'PLAYER' && player.status === 'ACTIVE' ? `<button class="btn btn-ghost btn-sm" data-player-action="demote" data-player-id="${player.id}">转为外挂</button>` : ''}
              ${canEdit && player.status === 'ACTIVE' ? `<button class="btn btn-ghost btn-sm" data-player-action="disable" data-player-id="${player.id}">注销</button>` : ''}
              ${canEdit && player.status === 'DISABLED' ? `<button class="btn btn-ghost btn-sm" data-player-action="restore" data-player-id="${player.id}">恢复</button>` : ''}
            </div></td>
          </tr>`).join('') || '<tr><td colspan="12" class="muted">没有符合条件的球员</td></tr>'}</tbody>
        </table>${Y.paginationHtml(paged.page, paged.totalPages, paged.total, playerPageSize)}`;
        $$('[data-players-table] [data-page]', host).forEach((button) => {
          button.addEventListener('click', () => {
            playerPage = Number(button.dataset.page);
            renderTable();
          });
        });
        $('[data-players-table] [data-page-size]', host).addEventListener('change', (event) => {
          playerPageSize = Number(event.target.value);
          playerPage = 1;
          renderTable();
        });
        $$('[data-player-action]', host).forEach((button) => {
          button.addEventListener('click', () => {
            const player = Y.playerById(Number(button.dataset.playerId));
            const action = button.dataset.playerAction;
            if (!player) return;
            if (action === 'approve' && !Y.hasPermission('user:approve:any')) { Y.toast('没有审核用户的权限'); return; }
            if (action !== 'approve' && !Y.hasPermission('player:edit:any')) { Y.toast('没有编辑球员的权限'); return; }
            if (action === 'edit') {
              openPlayerEditor(player);
              return;
            }
            if (action === 'restore') {
              openPlayerRestore(player);
              return;
            }
            let auditDetail = '';
            if (action === 'approve') {
              if (player.status !== 'PENDING') { Y.toast('仅待审核账号可通过审核'); return; }
              player.status = 'ACTIVE';
              Y.notify(player.id, '审核通过', '你的账号已审核通过，现在可以报名和签到。');
            }
            if (action === 'convert') {
              if (player.status !== 'ACTIVE' || player.type !== 'GUEST') { Y.toast('仅正常状态的外挂球员可转正'); return; }
              const duplicateJersey = hasJerseyConflict(player.jersey, player.id, { activeOnly: true });
              if (duplicateJersey) { Y.toast('球衣号已被正式球员占用，请先修改号码'); return; }
              player.type = 'PLAYER';
              player.roles = ['PLAYER'];
              player.admin = false;
            }
            if (action === 'demote') {
              if (player.status !== 'ACTIVE' || player.type !== 'PLAYER') { Y.toast('仅正常状态的正式球员可转为外挂'); return; }
              if (Y.rolesOf(player).includes('ADMIN')) { Y.toast('该账号为管理员，请先在 B08 移除管理员角色'); return; }
              const reason = window.prompt('请填写转为外挂原因（写入审计）');
              if (reason === null) return;
              if (!reason.trim()) { Y.toast('转为外挂原因不能为空'); return; }
              if (reason.trim().length > 200) { Y.toast('转为外挂原因不能超过 200 字'); return; }
              const keptRoles = Y.rolesOf(player).filter((code) => code !== 'PLAYER' && code !== 'GUEST' && code !== 'ADMIN');
              player.type = 'GUEST';
              player.roles = ['GUEST', ...keptRoles];
              player.admin = false;
              auditDetail = reason.trim();
              Y.notify(player.id, '角色变更', `你的角色已更新：${JSON.stringify(player.roles)}`);
            }
            if (action === 'disable') {
              if (player.status !== 'ACTIVE') { Y.toast('仅正常状态账号可注销'); return; }
              const activeManagers = Y.state.players.filter((item) => Y.isActiveManager(item));
              const isManager = Y.isActiveManager(player);
              if (isManager && activeManagers.length <= 1) {
                Y.toast('不能注销最后一个管理员');
                return;
              }
              const reason = window.prompt('请填写注销原因（写入审计）');
              if (reason === null) return;
              if (!reason.trim()) { Y.toast('注销原因不能为空'); return; }
              player.status = 'DISABLED';
              player.disableReason = reason.trim();
              auditDetail = player.disableReason;
              player.wechat = false;
              Y.cancelPlayerRegistrations(player.id, Y.currentUser().name);
              Y.notify(player.id, '账号已注销', '你的账号已被注销，不能继续登录或报名。');
              if (Number(Y.currentUser().id) === Number(player.id)) Y.setUser(0);
            }
            if (action === 'wechat-unbind') {
              if (!window.confirm('确认解绑该球员的微信？解绑后需重新授权才能绑定。')) return;
              player.wechat = false;
            }
            const labels = { approve: '审核通过', convert: '外挂转正', demote: '转为外挂', disable: '注销球员', restore: '恢复球员', 'wechat-unbind': '解绑微信' };
            Y.save();
            Y.addAudit(Y.currentUser().name, labels[action] || action, player.name + (auditDetail ? ` / ${auditDetail}` : ''));
            Y.toast(action === 'demote' ? '已转为外挂' : '已更新');
            render();
          });
        });
      }

      $('[data-player-filter-form]', host).addEventListener('submit', (event) => {
        event.preventDefault();
        $$('[data-player-filter]', host).forEach((control) => {
          playerFilters[control.dataset.playerFilter] = control.value;
        });
        playerSort = $('[data-player-sort]', host).value;
        playerPage = 1;
        renderTable();
      });
      $('[data-player-reset]', host).addEventListener('click', () => {
        playerFilters = { name: '', region: '', type: 'ALL', admin: 'ALL', status: 'ALL', position: 'ALL', skill: 'ALL' };
        playerSort = 'default';
        playerPage = 1;
        render();
      });
      const createButton = $('[data-player-create]', host);
      if (createButton) createButton.addEventListener('click', openPlayerCreator);
      renderTable();
    }

    function openPlayerCreator() {
      if (!Y.hasPermission('player:edit:any')) { Y.toast('没有编辑球员的权限'); return; }
      const positions = Y.GROUP_POSITIONS.map((code) => [code, Y.positionLabel(code)]);
      const body = `<form id="player-create-form" class="form-grid">
        <label>手机号<input class="input" name="phone" maxlength="11" placeholder="11 位手机号" required></label>
        <label>初始密码<input class="input" type="password" name="password" maxlength="64" placeholder="8–64 位，含字母和数字" required></label>
        <label>类型<select class="input" name="type"><option value="PLAYER" selected>正式</option><option value="GUEST">外挂</option></select></label>
        <label>姓名<input class="input" name="name" maxlength="32" required></label>
        <label>号码<input class="input" type="number" name="jersey" min="0" max="65535" placeholder="选填；正式球员唯一"></label>
        <label>地区<input class="input" name="region" maxlength="64"></label>
        <label class="full">备注<textarea class="input" name="remark" maxlength="200" rows="2"></textarea></label>
        <label>第一位置<select class="input" name="position">${positions.map(([value, label]) => `<option value="${value}"${value === 'DEFENDER' ? ' selected' : ''}>${label}</option>`).join('')}</select></label>
        <label>第二位置<select class="input" name="secondary"><option value="">无</option>${positions.map(([value, label]) => `<option value="${value}">${label}</option>`).join('')}</select></label>
        <label>第三位置<select class="input" name="third"><option value="">无</option>${positions.map(([value, label]) => `<option value="${value}">${label}</option>`).join('')}</select></label>
        <label>星级<input class="input" type="number" name="skill" min="1" max="5" step="0.01" value="3.00"></label>
        <div class="full muted small">创建后账号即为正常状态、免审核；初始密码请线下告知球员，头像可在创建后通过编辑上传。</div>
      </form>`;
      const modal = Y.openModal('新增球员', body, '<button class="btn btn-primary" id="player-create-submit">创建球员</button><button class="btn btn-ghost" data-close-modal>取消</button>');
      const form = modal.querySelector('#player-create-form');
      const syncPositions = () => Y.syncPositionSelects(form);
      ['position', 'secondary', 'third'].forEach((name) => {
        form.querySelector(`[name="${name}"]`).addEventListener('change', syncPositions);
      });
      syncPositions();
      modal.querySelector('#player-create-submit').addEventListener('click', () => {
        if (!form.reportValidity()) return;
        const data = new FormData(form);
        const phone = String(data.get('phone') || '').trim();
        const password = String(data.get('password') || '');
        if (!/^1\d{10}$/.test(phone)) { Y.toast('手机号格式不正确'); return; }
        if (!/^(?=.*[A-Za-z])(?=.*\d).{8,64}$/.test(password)) { Y.toast('密码需为 8–64 位且同时包含字母和数字'); return; }
        const duplicatePhone = Y.state.players.find((item) => item.phone && item.phone === phone);
        if (duplicatePhone && duplicatePhone.status !== 'DISABLED') { Y.toast('手机号已注册'); return; }
        const type = String(data.get('type'));
        const jersey = String(data.get('jersey') || '').trim() === '' ? null : Number(data.get('jersey'));
        const name = String(data.get('name') || '').trim();
        const duplicate = type === 'PLAYER' && hasJerseyConflict(jersey, duplicatePhone?.id);
        if (duplicate) { Y.toast('球衣号已被其他正式球员占用，请修改号码'); return; }
        const skill = Number(data.get('skill'));
        if (!(skill >= 1 && skill <= 5) || Number(skill.toFixed(2)) !== skill) { Y.toast('星级必须为 1.00–5.00，最多两位小数'); return; }
        if (duplicatePhone) {
          Object.assign(duplicatePhone, {
            name,
            jersey,
            position: String(data.get('position')),
            secondary: String(data.get('secondary') || '') || null,
            third: String(data.get('third') || '') || null,
            region: String(data.get('region') || '').trim(),
            remark: String(data.get('remark') || '').trim(),
            type,
            status: 'ACTIVE',
            skill,
            avatar: '',
            color: type === 'PLAYER' ? '#0f766e' : '#7c2d12',
            admin: false,
            roles: [type === 'PLAYER' ? 'PLAYER' : 'GUEST'],
            wechat: false
          });
          Y.save();
          Y.addAudit(Y.currentUser().name, '恢复球员', `${name} / 管理员手动添加`);
          Y.closeModal();
          Y.toast('已恢复并更新球员');
          render();
          return;
        }
        const nextId = Math.max(0, ...Y.state.players.map((player) => Number(player.id))) + 1;
        Y.state.players.push({
          id: nextId,
          phone,
          name,
          jersey,
          position: String(data.get('position')),
          secondary: String(data.get('secondary') || '') || null,
          third: String(data.get('third') || '') || null,
          region: String(data.get('region') || '').trim(),
          remark: String(data.get('remark') || '').trim(),
          type,
          status: 'ACTIVE',
          skill,
          appearances: 0,
          goals: 0,
          assists: 0,
          color: type === 'PLAYER' ? '#0f766e' : '#7c2d12',
          admin: false,
          wechat: false
        });
        Y.save();
        Y.addAudit(Y.currentUser().name, '新增球员', name);
        Y.closeModal();
        Y.toast('球员已添加');
        render();
      });
    }

    function openPlayerRestore(player) {
      if (!Y.hasPermission('player:edit:any')) { Y.toast('没有编辑球员的权限'); return; }
      if (player.status !== 'DISABLED') { Y.toast('仅已注销账号可恢复'); return; }
      const positions = Y.GROUP_POSITIONS.map((code) => [code, Y.positionLabel(code)]);
      const secondary = player.secondary || '';
      const third = player.third || '';
      const body = `<form id="player-restore-form" class="form-grid">
        <label>手机号<input class="input" name="phone" value="${esc(player.phone || '')}" readonly></label>
        <label>类型<select class="input" name="type"><option value="PLAYER"${player.type === 'PLAYER' ? ' selected' : ''}>正式</option><option value="GUEST"${player.type === 'GUEST' ? ' selected' : ''}>外挂</option></select></label>
        <label>初始密码<input class="input" type="password" name="password" maxlength="64" placeholder="留空沿用旧密码"></label>
        <label>姓名<input class="input" name="name" maxlength="32" value="${esc(player.name || '')}" required></label>
        <label>号码<input class="input" type="number" name="jersey" min="0" max="65535" value="${player.jersey ?? ''}" placeholder="选填；正式球员唯一"></label>
        <label>地区<input class="input" name="region" maxlength="64" value="${esc(player.region || '')}"></label>
        <label class="full">备注<textarea class="input" name="remark" maxlength="200" rows="2">${esc(player.remark || '')}</textarea></label>
        <label>第一位置<select class="input" name="position">${positions.map(([value, label]) => `<option value="${value}"${player.position === value ? ' selected' : ''}>${label}</option>`).join('')}</select></label>
        <label>第二位置<select class="input" name="secondary"><option value="">无</option>${positions.map(([value, label]) => `<option value="${value}"${secondary === value ? ' selected' : ''}>${label}</option>`).join('')}</select></label>
        <label>第三位置<select class="input" name="third"><option value="">无</option>${positions.map(([value, label]) => `<option value="${value}"${third === value ? ' selected' : ''}>${label}</option>`).join('')}</select></label>
        <label>星级<input class="input" type="number" name="skill" min="1" max="5" step="0.01" value="${Number(player.skill || 3).toFixed(2)}"></label>
        <label class="full">恢复原因<input class="input" name="reason" maxlength="200" placeholder="写入审计" required></label>
        <div class="full muted small">恢复后账号为正常状态；旧角色清空并按目标类型重授；档案按本次提交更新，头像清空，历史数据保留；不发通知。</div>
      </form>`;
      const modal = Y.openModal('恢复球员', body, '<button class="btn btn-primary" id="player-restore-submit">确认恢复</button><button class="btn btn-ghost" data-close-modal>取消</button>');
      const form = modal.querySelector('#player-restore-form');
      const syncPositions = () => Y.syncPositionSelects(form);
      ['position', 'secondary', 'third'].forEach((name) => {
        form.querySelector(`[name="${name}"]`).addEventListener('change', syncPositions);
      });
      syncPositions();
      modal.querySelector('#player-restore-submit').addEventListener('click', () => {
        if (!form.reportValidity()) return;
        const data = new FormData(form);
        const password = String(data.get('password') || '');
        if (password && !/^(?=.*[A-Za-z])(?=.*\d).{8,64}$/.test(password)) { Y.toast('密码需为 8–64 位且同时包含字母和数字'); return; }
        const reason = String(data.get('reason') || '').trim();
        if (!reason) { Y.toast('恢复原因不能为空'); return; }
        const type = String(data.get('type'));
        const jersey = String(data.get('jersey') || '').trim() === '' ? null : Number(data.get('jersey'));
        const name = String(data.get('name') || '').trim();
        const duplicate = type === 'PLAYER' && hasJerseyConflict(jersey, player.id);
        if (duplicate) { Y.toast('球衣号已被其他正式球员占用，请修改号码'); return; }
        const skill = Number(data.get('skill'));
        if (!(skill >= 1 && skill <= 5) || Number(skill.toFixed(2)) !== skill) { Y.toast('星级必须为 1.00–5.00，最多两位小数'); return; }
        if (!window.confirm(`确认恢复「${player.name}」？恢复后账号为正常状态，旧角色清空并按目标类型重授，头像清空；历史数据保留，该账号需重新登录。`)) return;
        Object.assign(player, {
          name,
          jersey,
          position: String(data.get('position')),
          secondary: String(data.get('secondary') || '') || null,
          third: String(data.get('third') || '') || null,
          region: String(data.get('region') || '').trim(),
          remark: String(data.get('remark') || '').trim(),
          type,
          status: 'ACTIVE',
          skill,
          avatar: '',
          color: type === 'PLAYER' ? '#0f766e' : '#7c2d12',
          admin: false,
          roles: [type === 'PLAYER' ? 'PLAYER' : 'GUEST'],
          wechat: false,
          disableReason: ''
        });
        Y.save();
        Y.addAudit(Y.currentUser().name, '恢复球员', `${name} / ${reason}`);
        Y.closeModal();
        Y.toast('球员已恢复');
        render();
      });
    }

    function openPlayerEditor(player) {
      const positions = Y.GROUP_POSITIONS.map((code) => [code, Y.positionLabel(code)]);
      const secondary = player.secondary || '';
      const third = player.third || '';
      let pendingAvatar = player.avatar || '';
      const body = `<form id="player-form" class="form-grid">
        <div class="full table-actions">
          <span data-avatar-preview>${Y.avatar(player, 'xl')}</span>
          <label class="btn btn-ghost btn-sm">上传头像<input type="file" accept="image/*" data-avatar-file hidden></label>
          <button type="button" class="btn btn-ghost btn-sm" data-avatar-remove>移除头像</button>
          <span class="muted small">支持 JPG/PNG/WebP，最大 5MB，自动压缩</span>
        </div>
        <label>姓名<input class="input" name="name" value="${esc(player.name)}" required></label>
        <label>号码<input class="input" type="number" name="jersey" min="0" max="65535" value="${player.jersey ?? ''}" placeholder="选填；留空即清除号码"></label>
        <label>地区<input class="input" name="region" value="${esc(player.region || '')}"></label>
        <label>备注<textarea class="input" name="remark" maxlength="200" rows="2">${esc(player.remark || '')}</textarea></label>
        <label>第一位置<select class="input" name="position">${positions.map(([value, label]) => `<option value="${value}"${player.position === value ? ' selected' : ''}>${label}</option>`).join('')}</select></label>
        <label>第二位置<select class="input" name="secondary"><option value=""${secondary === '' ? ' selected' : ''}>无</option>${positions.map(([value, label]) => `<option value="${value}"${secondary === value ? ' selected' : ''}>${label}</option>`).join('')}</select></label>
        <label>第三位置<select class="input" name="third"><option value=""${third === '' ? ' selected' : ''}>无</option>${positions.map(([value, label]) => `<option value="${value}"${third === value ? ' selected' : ''}>${label}</option>`).join('')}</select></label>
        <label>星级<input class="input" type="number" name="skill" min="1" max="5" step="0.01" value="${Number(player.skill).toFixed(2)}"></label>
        <div class="full muted small">1.00–5.00，最多两位小数。显示规则：小数部分 0.00–0.49 记为整星，0.50–0.99 记为半星。</div>
      </form>`;
      const modal = Y.openModal('编辑球员', body, '<button class="btn btn-primary" id="player-submit">保存</button><button class="btn btn-ghost" data-close-modal>取消</button>');
      const form = modal.querySelector('#player-form');
      const syncPositions = () => Y.syncPositionSelects(form);
      ['position', 'secondary', 'third'].forEach((name) => {
        form.querySelector(`[name="${name}"]`).addEventListener('change', syncPositions);
      });
      syncPositions();
      const preview = modal.querySelector('[data-avatar-preview]');
      const paintPreview = () => { preview.innerHTML = Y.avatar({ ...player, avatar: pendingAvatar }, 'xl'); };
      modal.querySelector('[data-avatar-file]').addEventListener('change', async (event) => {
        const file = event.target.files && event.target.files[0];
        if (!file) return;
        try {
          pendingAvatar = await Y.readAvatarFile(file);
          paintPreview();
        } catch (error) {
          Y.toast(error.message || '头像上传失败');
        }
      });
      modal.querySelector('[data-avatar-remove]').addEventListener('click', () => {
        pendingAvatar = '';
        paintPreview();
      });
      modal.querySelector('#player-submit').addEventListener('click', () => {
        const form = modal.querySelector('#player-form');
        if (!form.reportValidity()) return;
        const data = new FormData(form);
        const rawJersey = String(data.get('jersey') || '').trim();
        const jersey = rawJersey === '' ? null : Number(rawJersey);
        const duplicate = player.type === 'PLAYER' && hasJerseyConflict(jersey, player.id);
        if (duplicate) {
          Y.toast('球衣号已被其他正式球员占用，请修改号码');
          return;
        }
        const result = Y.updatePlayer(player.id, {
          name: String(data.get('name')),
          jersey,
          region: String(data.get('region') || ''),
          remark: String(data.get('remark') || ''),
          position: String(data.get('position')),
          secondary: String(data.get('secondary') || '') || null,
          third: String(data.get('third') || '') || null,
          skill: Number(data.get('skill')),
          avatar: pendingAvatar
        }, Y.currentUser().name);
        if (!result.ok) {
          Y.toast(result.message);
          return;
        }
        Y.closeModal();
        Y.toast('球员已更新');
        render();
      });
    }

    /* ---------------- Roles / permissions ---------------- */
    function renderRoles(host) {
      const roles = Y.state.roles;
      if (!roles.some((role) => role.code === selectedRoleCode)) selectedRoleCode = roles[0].code;
      const role = roles.find((item) => item.code === selectedRoleCode);
      const users = Y.state.players.filter((player) => player.status === 'ACTIVE');
      if (!users.some((user) => String(user.id) === String(selectedUserId))) selectedUserId = String(users[0].id);
      const user = users.find((item) => String(item.id) === String(selectedUserId));
      const userRoles = Y.rolesOf(user);
      const canManage = Y.hasPermission('role:manage:any');
      const groups = {};
      Y.state.permissions.forEach((permission) => {
        (groups[permission.group] = groups[permission.group] || []).push(permission);
      });
      host.innerHTML = `<div class="admin-section-head">
        <div><h1>角色权限</h1><p class="muted">默认角色不可删；管理员必须叠加正式球员；外挂与正式互斥。</p></div>
        <span class="badge badge-soon">原型以角色身份模拟权限</span>
      </div>
      <div class="role-layout">
        <aside class="role-list">
          ${canManage ? '<button class="btn btn-ghost btn-sm" data-action="create-role" style="margin-bottom:8px">+ 新建角色</button>' : ''}
          ${roles.map((item) => `<button class="role-item ${item.code === selectedRoleCode ? 'active' : ''}" data-role="${item.code}">
          <span><strong>${item.name}</strong><small>${item.code}${item.isDefault ? ' · 默认' : ' · 自定义'}</small></span>
          <span class="badge ${item.isDefault ? 'badge-open' : 'badge-muted'}">${item.isDefault ? '默认' : '自定义'}</span>
        </button>`).join('')}</aside>
        <section class="permission-panel">
          <div class="card-head"><h2>${role.name} 的权限</h2>
            <div class="table-actions">
              ${canManage ? `<button class="btn btn-ghost btn-sm" data-action="rename-role">重命名</button>${role.isDefault ? '' : '<button class="btn btn-ghost btn-sm" data-action="delete-role">删除</button>'}` : ''}
              ${canManage ? '<button class="btn btn-primary btn-sm" data-action="save-role">保存权限</button>' : '<span class="muted small">只读</span>'}
            </div>
          </div>
          <div class="permission-groups">${Object.entries(groups).map(([group, items]) => `<div class="permission-group">
            <h4>${group}</h4>
            ${items.map((permission) => `<label class="permission-item"><input type="checkbox" value="${permission.code}" data-permission ${role.permissions.includes(permission.code) ? 'checked' : ''}${canManage ? '' : ' disabled'}><span>${permission.label}<br><code>${permission.code}</code></span></label>`).join('')}
          </div>`).join('')}</div>
          <div class="user-role-box">
            <label>给用户分配角色
              <select class="input" data-user-select>${users.map((item) => `<option value="${item.id}" ${String(item.id) === String(selectedUserId) ? 'selected' : ''}>${esc(item.name)}（${Y.roleLabel(Y.userRole(item))}）</option>`).join('')}</select>
            </label>
            <div>
              <div class="role-checks">${roles.map((item) => `<label><input type="checkbox" value="${item.code}" data-user-role ${userRoles.includes(item.code) ? 'checked' : ''}${canManage ? '' : ' disabled'}>${item.name}</label>`).join('')}</div>
              ${canManage ? '<button class="btn btn-primary btn-sm" data-action="save-user-roles" style="margin-top:10px">保存用户角色</button>' : '<p class="muted small" style="margin-top:10px">只读：没有管理角色的权限。</p>'}
            </div>
          </div>
        </section>
      </div>`;
      $$('[data-role]', host).forEach((button) => {
        button.addEventListener('click', () => {
          selectedRoleCode = button.dataset.role;
          render();
        });
      });
      const createRole = $('[data-action="create-role"]', host);
      if (createRole) createRole.addEventListener('click', () => {
        if (!Y.hasPermission('role:manage:any')) { Y.toast('没有管理角色的权限'); return; }
        const modal = Y.openModal('新建角色', `<form id="role-form" class="form-grid">
          <label>角色编码<input class="input" name="code" placeholder="例如 COACH" required></label>
          <label>角色名称<input class="input" name="name" placeholder="例如 教练" required></label>
          <p class="muted small full">编码仅限大写字母、数字和下划线；新角色默认无权限，创建后在右侧勾选。</p>
        </form>`, '<button class="btn btn-primary" id="role-create-submit">创建</button><button class="btn btn-ghost" data-close-modal>取消</button>');
        modal.querySelector('#role-create-submit').addEventListener('click', () => {
          const form = modal.querySelector('#role-form');
          if (!form.reportValidity()) return;
          const data = new FormData(form);
          const code = String(data.get('code') || '').trim().toUpperCase();
          const name = String(data.get('name') || '').trim();
          if (!/^[A-Z][A-Z0-9_]*$/.test(code)) {
            Y.toast('角色编码仅限大写字母、数字和下划线');
            return;
          }
          if (Y.state.roles.some((item) => item.code === code)) {
            Y.toast('角色编码已存在');
            return;
          }
          Y.state.roles.push({ code, name, isDefault: false, permissions: [] });
          selectedRoleCode = code;
          Y.save();
          Y.addAudit(Y.currentUser().name, '新建角色', `${code} / ${name}`);
          Y.closeModal();
          Y.toast('角色已创建');
          render();
        });
      });
      const renameRoleButton = $('[data-action="rename-role"]', host);
      if (renameRoleButton) renameRoleButton.addEventListener('click', () => {
        if (!Y.hasPermission('role:manage:any')) { Y.toast('没有管理角色的权限'); return; }
        const name = window.prompt('角色名称', role.name);
        if (!name || !name.trim()) return;
        const before = role.name;
        role.name = name.trim();
        Y.save();
        Y.addAudit(Y.currentUser().name, '重命名角色', `${role.code}：${before} → ${role.name}`, { before: { name: before }, after: { name: role.name } });
        Y.toast('角色已重命名');
        render();
      });
      const deleteRoleButton = $('[data-action="delete-role"]', host);
      if (deleteRoleButton) deleteRoleButton.addEventListener('click', () => {
        if (!Y.hasPermission('role:manage:any')) { Y.toast('没有管理角色的权限'); return; }
        if (role.isDefault) {
          Y.toast('默认角色不可删除');
          return;
        }
        if (!window.confirm(`确认删除角色“${role.name}”？`)) return;
        const assigned = Y.state.players.some((player) => Y.rolesOf(player).includes(role.code));
        if (assigned) {
          Y.toast('仍有用户拥有该角色，不能删除');
          return;
        }
        Y.state.roles = Y.state.roles.filter((item) => item.code !== role.code);
        Y.state.players.forEach((player) => {
          if (!Array.isArray(player.roles)) return;
          player.roles = player.roles.filter((code) => code !== role.code);
          if (!player.roles.length) player.roles = [player.type === 'GUEST' ? 'GUEST' : 'PLAYER'];
          player.admin = player.roles.includes('ADMIN');
        });
        selectedRoleCode = Y.state.roles[0].code;
        Y.save();
        Y.addAudit(Y.currentUser().name, '删除角色', role.code);
        Y.toast('角色已删除');
        render();
      });
      $('[data-user-select]', host).addEventListener('change', (event) => {
        selectedUserId = event.target.value;
        render();
      });
      const saveRole = $('[data-action="save-role"]', host);
      if (saveRole) saveRole.addEventListener('click', () => {
        if (!Y.hasPermission('role:manage:any')) { Y.toast('没有管理角色的权限'); return; }
        const checked = role.code === 'ADMIN'
          ? Y.state.permissions.map((permission) => permission.code)
          : $$('[data-permission]', host).filter((input) => input.checked).map((input) => input.value);
        const previous = role.permissions.slice();
        role.permissions = checked;
        const managers = Y.state.players.filter((player) => Y.isActiveManager(player));
        if (!managers.length) {
          role.permissions = previous;
          Y.toast('系统必须至少保留一个拥有 role:manage 权限的用户');
          return;
        }
        Y.save();
        Y.addAudit(Y.currentUser().name, '调整角色权限', role.code);
        Y.toast('权限已保存');
        render();
      });
      const saveUserRoles = $('[data-action="save-user-roles"]', host);
      if (saveUserRoles) saveUserRoles.addEventListener('click', () => {
        if (!Y.hasPermission('role:manage:any')) { Y.toast('没有管理角色的权限'); return; }
        const checked = $$('[data-user-role]', host).filter((input) => input.checked).map((input) => input.value);
        if (!checked.length) {
          Y.toast('用户至少需要一个角色');
          return;
        }
        if (checked.includes('GUEST') && checked.includes('PLAYER')) {
          Y.toast('外挂与正式球员互斥');
          return;
        }
        if (checked.includes('ADMIN') && !checked.includes('PLAYER')) {
          Y.toast('管理员必须同时拥有正式球员角色');
          return;
        }
        if (checked.includes('PLAYER')) {
          const duplicateJersey = hasJerseyConflict(user.jersey, user.id, { activeOnly: true });
          if (duplicateJersey) {
            Y.toast('该球员号码已被其他正式球员占用，不能授予 PLAYER 角色');
            return;
          }
        }
        const remainingManagers = Y.state.players.filter((item) =>
          Y.isActiveManager(item, item.id === user.id ? checked : undefined)
        );
        if (!remainingManagers.length) {
          Y.toast('系统必须至少保留一个拥有 role:manage 权限的用户');
          return;
        }
        user.roles = checked;
        user.admin = checked.includes('ADMIN');
        user.type = checked.includes('GUEST') && !checked.includes('PLAYER') ? 'GUEST' : 'PLAYER';
        Y.save();
        Y.notify(user.id, '角色变更', `你的角色已更新为：${checked.join(' / ')}`);
        Y.addAudit(Y.currentUser().name, '分配用户角色', `${user.name} → ${checked.join(' / ')}`);
        Y.toast('用户角色已保存');
        render();
      });
    }

    /* ---------------- Settings ---------------- */
    function renderInvites(host) {
      if (!Y.hasPermission('invite:manage:any')) {
        host.innerHTML = '<div class="card"><div class="empty-inline">没有管理邀请的权限。</div></div>';
        return;
      }
      if (!Array.isArray(Y.state.invites)) Y.state.invites = [];
      const rows = Y.state.invites.slice().sort((a, b) => new Date(b.createdAt) - new Date(a.createdAt));
      host.innerHTML = `<div class="admin-section-head">
        <div><h1>邀请管理</h1><p class="muted">入队邀请与比赛邀请；默认 7 天有效，默认不限次数。</p></div>
        <button class="btn btn-primary" data-action="create-invite">+ 创建邀请</button>
      </div>
      <div class="table-wrap"><table class="data-table">
        <thead><tr><th>类型</th><th>关联比赛</th><th>邀请人</th><th>有效期至</th><th>有效期（天）</th><th>已用/上限</th><th>状态</th><th>操作</th></tr></thead>
        <tbody>${rows.map((invite) => {
          const match = invite.matchId ? Y.matchById(invite.matchId) : null;
          // 与正式实现同口径：赛季为空或标题缺失时不展示场次文案。
          const ordinal = match && match.season && match.seasonMatchNo != null && match.totalMatchNo != null
            ? Y.matchOrdinalLabel(match) : '';
          const validityDays = Y.inviteValidityDaysText(invite);
          return `<tr>
            <td>${invite.type === 'TEAM' ? '入队邀请' : '比赛邀请'}</td>
            <td>${match && match.title ? `${ordinal}${esc(match.title)}` : '—'}</td>
            <td>${esc(invite.inviter || '—')}</td>
            <td>${Y.formatDateTime(invite.expiresAt)}</td>
            <td>${validityDays}</td>
            <td>${invite.usedCount || 0}/${invite.maxUses == null ? '不限' : invite.maxUses}</td>
            <td><span class="badge ${invite.status === 'ACTIVE' ? 'badge-open' : 'badge-cancelled'}">${invite.status === 'ACTIVE' ? '有效' : '已撤销'}</span></td>
            <td><div class="table-actions">
              ${invite.status === 'ACTIVE' ? `<button class="btn btn-ghost btn-sm" data-invite-copy="${invite.id}">复制链接</button><button class="btn btn-ghost btn-sm" data-invite-revoke="${invite.id}">撤销</button>` : '—'}
            </div></td>
          </tr>`;
        }).join('') || '<tr><td colspan="8"><div class="empty-inline">暂无邀请</div></td></tr>'}</tbody>
      </table></div>`;
      $('[data-action="create-invite"]', host).addEventListener('click', openInviteModal);
      $$('[data-invite-copy]', host).forEach((button) => {
        button.addEventListener('click', async () => {
          const invite = Y.state.invites.find((item) => item.id === button.dataset.inviteCopy);
          if (!invite) return;
          const url = `invite.html?token=${encodeURIComponent(invite.token)}`;
          try { await navigator.clipboard.writeText(url); Y.toast('邀请链接已复制'); }
          catch { Y.toast(url); }
        });
      });
      $$('[data-invite-revoke]', host).forEach((button) => {
        button.addEventListener('click', () => {
          if (!window.confirm('确认撤销该邀请？撤销后立即失效。')) return;
          const invite = Y.state.invites.find((item) => item.id === button.dataset.inviteRevoke);
          if (!invite) return;
          invite.status = 'REVOKED';
          Y.save();
          Y.addAudit(Y.currentUser().name, '撤销邀请', invite.id);
          Y.toast('邀请已撤销');
          render();
        });
      });
    }

    function openInviteModal() {
      const matchOptions = Y.matchesByStartDesc()
        .filter((match) => ['SIGNUP_OPEN', 'SIGNUP_CLOSED', 'LOCKED'].includes(match.status))
        .map((match) => `<option value="${match.id}">${esc(match.title)} · ${Y.formatDate(match.start)}</option>`).join('');
      const body = `<form id="invite-form" class="form-grid">
        <label>邀请类型<select class="input" name="type"><option value="TEAM">入队邀请</option><option value="MATCH">比赛邀请</option></select></label>
        <label>关联比赛<select class="input" name="matchId"><option value="">—</option>${matchOptions}</select></label>
        <label>有效期（天）<input class="input" type="number" name="expiresDays" value="7" min="1" max="30"></label>
        <label>使用上限<input class="input" type="number" name="maxUses" min="1" placeholder="留空表示不限"></label>
        <p class="muted small full">入队邀请注册免审为 PLAYER；比赛邀请只引导报名，不改变账号状态。</p>
      </form>`;
      const modal = Y.openModal('创建邀请', body, '<button class="btn btn-primary" id="invite-submit">创建</button><button class="btn btn-ghost" data-close-modal>取消</button>');
      modal.querySelector('#invite-submit').addEventListener('click', () => {
        const form = modal.querySelector('#invite-form');
        if (!form.reportValidity()) return;
        const data = new FormData(form);
        const type = String(data.get('type'));
        const matchId = type === 'MATCH' ? String(data.get('matchId') || '') : '';
        if (type === 'MATCH' && !matchId) { Y.toast('比赛邀请必须选择比赛'); return; }
        const days = Number(data.get('expiresDays'));
        const maxUses = data.get('maxUses') === '' ? null : Number(data.get('maxUses'));
        const expiresAt = new Date(Date.now() + Math.max(1, days) * 24 * 60 * 60 * 1000).toISOString();
        const invite = {
          id: 'inv' + Date.now(),
          type,
          matchId: matchId || null,
          inviter: Y.currentUser().name,
          expiresAt,
          maxUses,
          usedCount: 0,
          status: 'ACTIVE',
          token: Math.random().toString(36).slice(2) + Date.now().toString(36),
          createdAt: new Date().toISOString()
        };
        Y.state.invites.push(invite);
        Y.save();
        Y.addAudit(Y.currentUser().name, '创建邀请', `${type} / ${invite.id}`);
        Y.closeModal();
        Y.toast('邀请已创建');
        render();
      });
    }

    function renderSettings(host) {
      const settings = Y.state.settings;
      const templateDefaults = {
        autoCreateMatchTitle: '橙队VS兰队',
        autoCreateMatchVenue: '聚龙足球场',
        autoCreateMatchHomeTeam: '橙队',
        autoCreateMatchAwayTeam: '兰队',
        autoCreateMatchFormat: '8人制',
        autoCreateMatchType: 1,
        autoCreateMatchIncludeGuests: true,
        autoCreateMatchScoreHome: 0,
        autoCreateMatchScoreAway: 0
      };
      const templateSetting = (key) => settings[key] ?? templateDefaults[key];
      const charts = settings.dashboardCharts || {};
      const chartLabels = { members: '人员统计', positions: '位置分布', goals: '赛季进球 / 助攻', monthlyGoals: '月度进球 / 助攻', registrations: '每场报名人数', regions: '地区分布', ledger: '每月账本收支' };
      const chartRow = (key) => `<label style="display:flex;align-items:center;gap:8px"><input type="checkbox" data-chart="${key}" ${charts[key] !== false ? 'checked' : ''}> ${chartLabels[key]}</label>`;
      const menus = settings.homeMenus || {};
      const menuLabels = { activities: '活动', ledger: '账本', posts: '动态', sponsors: '赞助', votes: '投票', dashboard: '看板', leaderboards: '排行榜', cooperation: '相互配合', fixedGroups: '固定小组', groupingRules: '分组规则' };
      const menuRow = (key) => `<label style="display:flex;align-items:center;gap:8px"><input type="checkbox" data-menu="${key}" ${menus[key] !== false ? 'checked' : ''}> ${menuLabels[key]}</label>`;
      host.innerHTML = `<div class="admin-section-head">
        <div><h1>系统设置</h1><p class="muted">报名默认参数、比赛报名截止/锁定时刻、自动建赛与模板字段、自动分组、首页功能菜单、球队看板图表显隐与小程序最低版本；报名默认值在新建比赛时自动带入，可在比赛里覆盖。</p></div>
      </div>
      <p class="muted small" data-settings-dirty style="display:none;background:#fff7e6;border:1px solid #f0c36d;color:#8a5a00;padding:8px 12px;border-radius:6px;margin:0 0 12px">系统设置已修改，尚未保存</p>
      <section class="admin-form-card" style="max-width:760px">
        <div class="admin-form-row">
          <label>正式球员报名上限<input class="input" type="number" min="1" data-setting="maxPlayers" value="${settings.maxPlayers}"></label>
          <label>外挂球员报名上限<input class="input" type="number" min="0" data-setting="maxGuests" value="${settings.maxGuests}"></label>
          <label>候补上限<input class="input" type="number" min="0" data-setting="maxWaitlist" value="${settings.maxWaitlist}"></label>
        </div>
        <p class="muted small" style="margin-top:10px">候补上限按全场合计；报名参数与比赛截止/锁定修改只影响之后新建比赛与调整开赛时间后的重算，已创建比赛保持原参数。分组直接使用球员星级，不再配置权重。</p>
        <div class="admin-form-row" style="margin-top:14px">
          <label>报名截止时刻（开赛前一天）<input class="input" type="time" data-setting-clock="signupDeadlineTime" value="${settings.signupDeadlineTime || '20:00'}"></label>
          <label>报名锁定时刻（开赛前一天）<input class="input" type="time" data-setting-clock="cancelLockTime" value="${settings.cancelLockTime || '20:01'}"></label>
        </div>
        <p class="muted small" style="margin-top:6px">默认 20:00 / 20:01，报名截止不得晚于锁定；单场比赛可在编辑中单独覆盖。</p>
        <label style="display:flex;align-items:center;gap:8px;margin-top:14px"><input type="checkbox" data-switch="autoCreateMatch" ${settings.autoCreateMatch !== false ? 'checked' : ''}> 每周一 09:00 自动创建本周六 16:00–18:00 的比赛</label>
        <div class="admin-form-row" style="margin-top:10px">
          <label>比赛类型<select class="input" data-auto-template="autoCreateMatchType">
            <option value="1" ${templateSetting('autoCreateMatchType') === 2 ? '' : 'selected'}>队内赛</option>
            <option value="2" ${templateSetting('autoCreateMatchType') === 2 ? 'selected' : ''}>训练赛</option>
          </select></label>
          <label>比赛名称<input class="input" type="text" maxlength="128" data-auto-text="autoCreateMatchTitle" value="${esc(templateSetting('autoCreateMatchTitle') || '')}"></label>
          <label>场地<input class="input" type="text" maxlength="128" data-auto-text="autoCreateMatchVenue" value="${esc(templateSetting('autoCreateMatchVenue') || '')}"></label>
        </div>
        <div class="admin-form-row" style="margin-top:10px">
          <label>主队名称<input class="input" type="text" maxlength="64" data-auto-text="autoCreateMatchHomeTeam" value="${esc(templateSetting('autoCreateMatchHomeTeam') || '')}"></label>
          <label>客队名称<input class="input" type="text" maxlength="64" data-auto-text="autoCreateMatchAwayTeam" value="${esc(templateSetting('autoCreateMatchAwayTeam') || '')}"></label>
          <label>赛制<input class="input" type="text" maxlength="16" data-auto-text="autoCreateMatchFormat" value="${esc(templateSetting('autoCreateMatchFormat') || '')}"></label>
        </div>
        <div class="admin-form-row" style="margin-top:10px">
          <label style="display:flex;align-items:center;gap:8px"><input type="checkbox" data-auto-switch="autoCreateMatchIncludeGuests" ${templateSetting('autoCreateMatchIncludeGuests') !== false ? 'checked' : ''}> 含外挂</label>
          <label>主队比分<input class="input" type="number" min="0" max="255" data-auto-number="autoCreateMatchScoreHome" value="${templateSetting('autoCreateMatchScoreHome')}"></label>
          <label>客队比分<input class="input" type="number" min="0" max="255" data-auto-number="autoCreateMatchScoreAway" value="${templateSetting('autoCreateMatchScoreAway')}"></label>
        </div>
        <p class="muted small" style="margin-top:6px">字段取以上配置（赛季取周六年份、报名默认值取本页配置）；该开赛时间已有比赛或补跑时已过开赛时间则跳过；修改只影响之后自动创建的比赛。</p>
        <p class="muted small" style="margin-top:14px">自动分组</p>
        <div class="admin-form-row" style="margin-top:8px">
          <label style="display:flex;align-items:center;gap:8px"><input type="checkbox" data-switch="autoGrouping" ${settings.autoGrouping !== false ? 'checked' : ''}> 每周六自动分组</label>
        </div>
        <p class="muted small" style="margin-top:6px">开启后每周六 12:00 为已锁定且未分组的队内赛/训练赛按「按球员星级均衡」规则自动生成并保存分组；已有分组不覆盖，候选不足 2 人的比赛跳过；关闭后定时任务不再自动分组，已生成分组不受影响。</p>
        <p class="muted small" style="margin-top:14px">小程序版本</p>
        <div class="admin-form-row" style="margin-top:8px">
          <label>小程序最低版本<input class="input" type="text" data-setting-text="miniprogramMinVersion" maxlength="11" placeholder="如 1.2.0，留空表示不限制" value="${settings.miniprogramMinVersion || ''}"></label>
        </div>
        <p class="muted small" style="margin-top:6px">低于该版本的小程序启动时会提示强制更新；格式为三段版本号（如 1.2.0），留空表示不限制。</p>
        <p class="muted small" style="margin-top:14px">首页功能菜单（控制 Web 用户端与小程序首页入口的展示/隐藏；「动态」开关控制首页最近动态区块；小程序不提供投票入口，该开关仅影响 Web；隐藏仅影响首页展示，不改变页面直达与接口权限）</p>
        <div class="admin-form-row" style="margin-top:8px">
          ${menuRow('activities')}
          ${menuRow('ledger')}
          ${menuRow('posts')}
          ${menuRow('sponsors')}
          ${menuRow('votes')}
          ${menuRow('dashboard')}
          ${menuRow('leaderboards')}
          ${menuRow('cooperation')}
          ${menuRow('fixedGroups')}
          ${menuRow('groupingRules')}
        </div>
        <p class="muted small" style="margin-top:14px">球队看板图表</p>
        <p class="muted small">人员统计与 6 张图表独立开关；6 张图表全部关闭时图表区显示「管理员暂未开放看板图表」空态，首页入口保留</p>
        <div class="admin-form-row" style="margin-top:8px">
          ${chartRow('members')}
          ${chartRow('positions')}
          ${chartRow('goals')}
          ${chartRow('monthlyGoals')}
          ${chartRow('registrations')}
          ${chartRow('regions')}
          ${chartRow('ledger')}
        </div>
        ${Y.hasPermission('settings:manage:any') ? '<button class="btn btn-primary btn-sm" data-action="save-settings" style="margin-top:12px">保存设置</button>' : '<p class="muted small" style="margin-top:12px">只读：没有管理系统设置的权限。</p>'}
      </section>`;
      const settingsSnapshotOf = () => JSON.stringify({
        numbers: $$('[data-setting]', host).map((input) => input.value),
        autoCreateMatch: $('[data-switch="autoCreateMatch"]', host).checked,
        autoGrouping: $('[data-switch="autoGrouping"]', host).checked,
        autoCreateTemplate: $$('[data-auto-template]', host).map((input) => input.value),
        autoCreateTexts: $$('[data-auto-text]', host).map((input) => input.value),
        autoCreateGuests: $('[data-auto-switch="autoCreateMatchIncludeGuests"]', host).checked,
        autoCreateScores: $$('[data-auto-number]', host).map((input) => input.value),
        clocks: $$('[data-setting-clock]', host).map((input) => input.value),
        miniprogramMinVersion: $('[data-setting-text="miniprogramMinVersion"]', host).value,
        charts: $$('[data-chart]', host).map((input) => input.checked),
        menus: $$('[data-menu]', host).map((input) => input.checked)
      });
      let settingsBaseline = settingsSnapshotOf();
      const saveSettings = $('[data-action="save-settings"]', host);
      const dirtyBanner = $('[data-settings-dirty]', host);
      const settingsCard = $('.admin-form-card', host);
      const syncSettingsDirty = () => {
        settingsDirty = settingsSnapshotOf() !== settingsBaseline;
        if (dirtyBanner) dirtyBanner.style.display = settingsDirty ? '' : 'none';
        if (saveSettings) saveSettings.style.boxShadow = settingsDirty ? '0 0 0 3px rgba(230, 162, 60, 0.35)' : '';
      };
      if (settingsCard) {
        settingsCard.addEventListener('input', syncSettingsDirty);
        settingsCard.addEventListener('change', syncSettingsDirty);
      }
      if (saveSettings) saveSettings.addEventListener('click', () => {
        if (!Y.hasPermission('settings:manage:any')) { Y.toast('没有管理系统设置的权限'); return; }
        const next = {};
        $$('[data-setting]', host).forEach((input) => {
          next[input.dataset.setting] = Number(input.value);
        });
        if (Object.values(next).some((value) => !Number.isInteger(value))) {
          Y.toast('参数必须为整数');
          return;
        }
        if (next.maxPlayers < 1 || next.maxPlayers > 99 ||
          next.maxGuests < 0 || next.maxGuests > 99 ||
          next.maxWaitlist < 0 || next.maxWaitlist > 99) {
          Y.toast('报名参数不合法');
          return;
        }
        const autoCreateMatch = !!$('[data-switch="autoCreateMatch"]', host).checked;
        const autoGrouping = !!$('[data-switch="autoGrouping"]', host).checked;
        const autoCreateTemplate = {};
        const autoTextRules = {
          autoCreateMatchTitle: { label: '比赛名称', max: 128 },
          autoCreateMatchVenue: { label: '场地', max: 128 },
          autoCreateMatchHomeTeam: { label: '主队名称', max: 64 },
          autoCreateMatchAwayTeam: { label: '客队名称', max: 64 },
          autoCreateMatchFormat: { label: '赛制', max: 16 }
        };
        let autoTextError = '';
        for (const input of $$('[data-auto-text]', host)) {
          const key = input.dataset.autoText;
          const rule = autoTextRules[key];
          const value = input.value.trim();
          if (!value) {
            autoTextError = `${rule.label}不能为空`;
            break;
          }
          if (value.length > rule.max) {
            autoTextError = `${rule.label}不能超过 ${rule.max} 个字符`;
            break;
          }
          autoCreateTemplate[key] = value;
        }
        if (autoTextError) {
          Y.toast(autoTextError);
          return;
        }
        const autoCreateMatchType = Number($('[data-auto-template="autoCreateMatchType"]', host).value);
        if (autoCreateMatchType !== 1 && autoCreateMatchType !== 2) {
          Y.toast('自动建赛比赛类型仅支持队内赛或训练赛');
          return;
        }
        const autoCreateMatchIncludeGuests = !!$('[data-auto-switch="autoCreateMatchIncludeGuests"]', host).checked;
        const scoreLabels = { autoCreateMatchScoreHome: '主队比分', autoCreateMatchScoreAway: '客队比分' };
        for (const key of Object.keys(scoreLabels)) {
          const raw = $(`[data-auto-number="${key}"]`, host).value.trim();
          const value = Number(raw);
          if (raw === '' || !Number.isInteger(value) || value < 0 || value > 255) {
            Y.toast(`${scoreLabels[key]}必须在 0-255 之间`);
            return;
          }
          autoCreateTemplate[key] = value;
        }
        autoCreateTemplate.autoCreateMatchType = autoCreateMatchType;
        autoCreateTemplate.autoCreateMatchIncludeGuests = autoCreateMatchIncludeGuests;
        const signupDeadlineTime = $('[data-setting-clock="signupDeadlineTime"]', host).value;
        const cancelLockTime = $('[data-setting-clock="cancelLockTime"]', host).value;
        const timePattern = /^([01]\d|2[0-3]):[0-5]\d$/;
        if (!timePattern.test(signupDeadlineTime) || !timePattern.test(cancelLockTime)) {
          Y.toast('报名截止/锁定时刻格式须为 HH:mm');
          return;
        }
        if (signupDeadlineTime > cancelLockTime) {
          Y.toast('报名截止时刻不能晚于报名锁定时刻');
          return;
        }
        const miniprogramMinVersion = $('[data-setting-text="miniprogramMinVersion"]', host).value;
        if (miniprogramMinVersion && !MINIPROGRAM_VERSION_PATTERN.test(miniprogramMinVersion)) {
          Y.toast('小程序最低版本必须为 x.y.z 格式（如 1.2.0），留空表示不限制');
          return;
        }
        const dashboardCharts = {};
        $$('[data-chart]', host).forEach((input) => {
          dashboardCharts[input.dataset.chart] = input.checked;
        });
        const homeMenus = {};
        $$('[data-menu]', host).forEach((input) => {
          homeMenus[input.dataset.menu] = input.checked;
        });
        const hidden = Object.keys(dashboardCharts).filter((key) => !dashboardCharts[key]);
        const hiddenMenus = Object.keys(homeMenus).filter((key) => !homeMenus[key]);
        Y.state.settings = { ...Y.state.settings, ...next, autoCreateMatch, autoGrouping, ...autoCreateTemplate, signupDeadlineTime, cancelLockTime, miniprogramMinVersion, dashboardCharts, homeMenus };
        Y.save();
        Y.addAudit(Y.currentUser().name, '修改系统设置',
          `报名 ${next.maxPlayers}/${next.maxGuests}/候补 ${next.maxWaitlist}；报名截止/锁定 ${signupDeadlineTime}/${cancelLockTime}；自动建赛${autoCreateMatch ? '开启' : '关闭'}（${autoCreateTemplate.autoCreateMatchType === 2 ? '训练赛' : '队内赛'} ${autoCreateTemplate.autoCreateMatchTitle}）；自动分组${autoGrouping ? '开启' : '关闭'}；小程序最低版本${miniprogramMinVersion || '不限制'}；首页菜单${hiddenMenus.length ? '隐藏 ' + hiddenMenus.map((key) => menuLabels[key]).join('、') : '全部展示'}；看板图表${hidden.length ? '隐藏 ' + hidden.map((key) => chartLabels[key]).join('、') : '全部展示'}`);
        Y.toast('设置已保存');
        settingsBaseline = settingsSnapshotOf();
        syncSettingsDirty();
      });
    }

    /* ---------------- Jobs ---------------- */
    let demoJobs = [
      { jobName: 'matchAutoStatusJob', title: '比赛状态自动流转', description: '每分钟推进比赛报名、开赛、结束等状态。', jobClass: 'MatchAutoStatusJob', cron: '0 * * * * ?', enabled: true, last: '2026-12-09 10:20', next: '2026-12-09 10:21' },
      { jobName: 'attendanceAbsenceJob', title: '缺勤判定', description: '每 10 分钟判定结束 6 小时后仍未签到的报名球员。', jobClass: 'AttendanceAbsenceJob', cron: '0 0/10 * * * ?', enabled: true, last: '2026-12-09 10:20', next: '2026-12-09 10:30' },
      { jobName: 'inviteExpiryJob', title: '邀请过期', description: '每日将到期邀请置为已过期。', jobClass: 'InviteExpiryJob', cron: '0 0 3 * * ?', enabled: true, last: '2026-12-09 03:00', next: '2026-12-10 03:00' },
      { jobName: 'outboxRelayJob', title: 'Outbox 事件分发', description: '按固定间隔投递审计与通知事件；只支持启用/停用。', jobClass: 'OutboxRelayJob', cron: '固定间隔 60 秒', cronEditable: false, enabled: true, last: '2026-12-09 10:20', next: '2026-12-09 10:21' },
      { jobName: 'statsRollupJob', title: '统计汇总刷新', description: '每分钟重算球员统计与排行榜缓存。', jobClass: 'StatsRollupJob', cron: '0 * * * * ?', enabled: true, last: '2026-12-09 10:20', next: '2026-12-09 10:21' },
      { jobName: 'dataRetentionJob', title: '数据保留清理', description: '每日清理过期通知、邀请、Outbox 等数据。', jobClass: 'DataRetentionJob', cron: '0 30 3 * * ?', enabled: true, last: '2026-12-09 03:30', next: '2026-12-10 03:30' },
      { jobName: 'auditExportJob', title: '审计年度导出', description: '每年将上一自然年审计日志导出到 OSS。', jobClass: 'AuditExportJob', cron: '0 0 0 1 1 ?', enabled: true, last: '—', next: '2027-01-01 00:00' },
      { jobName: 'fixedGroupDraftJob', title: '固定小组草稿生成', description: '每季度前一个月 15 日生成下一自然季度草稿。', jobClass: 'FixedGroupDraftJob', cron: '0 0 0 15 3,6,9,12 ?', enabled: true, last: '—', next: '2027-03-15 00:00' },
      { jobName: 'voteAutoCloseJob', title: '投票截止自动终态', description: '每分钟关闭已到截止时间的投票。', jobClass: 'VoteAutoCloseJob', cron: '0 * * * * ?', enabled: true, last: '2026-12-09 10:20', next: '2026-12-09 10:21' },
      { jobName: 'matchAutoCreateJob', title: '自动创建周赛', description: '每周一 09:00 创建本周六的队内赛。', jobClass: 'MatchAutoCreateJob', cron: '0 0 9 ? * MON', enabled: true, last: '2026-12-07 09:00', next: '2026-12-14 09:00' },
      { jobName: 'cooperationStatsJob', title: '相互配合统计刷新', description: '每 5 分钟重算相互配合统计并刷新统计表与缓存。', jobClass: 'CooperationStatsJob', cron: '0 0/5 * * * ?', enabled: true, last: '2026-12-21 10:00', next: '2026-12-21 10:05' },
      { jobName: 'groupingAutoJob', title: '自动分组', description: '每周六 12:00 按球员星级均衡为已锁定且未开赛的队内赛/训练赛自动生成并保存分组。', jobClass: 'GroupingAutoJob', cron: '0 0 12 ? * SAT', enabled: true, last: '—', next: '2026-12-26 12:00' },
      { jobName: 'activityAutoStatusJob', title: '活动状态自动流转', description: '每日 0 点按报名截止与结束时间推进活动状态。', jobClass: 'ActivityAutoStatusJob', cron: '0 0 0 * * ?', enabled: true, last: '—', next: '2027-01-02 00:00' }
    ];

    /* ---------------- 消息中心（P-224） ---------------- */
    function renderMessages(host) {
      const canManage = Y.hasPermission('message:manage:any');
      const statusText = (status) => ({ 0: '草稿', 1: '已发布', 2: '已下架' }[status] || '未知');
      const messages = (Y.state.messages || []).slice()
        .sort((a, b) => new Date(b.createdAt) - new Date(a.createdAt));
      const rows = messages.map((message) => `<tr>
        <td><strong>${Y.escapeHtml(message.title)}</strong><div class="muted small">${Y.escapeHtml(message.content.length > 40 ? `${message.content.slice(0, 40)}…` : message.content)}</div></td>
        <td><span class="badge ${message.status === 1 ? 'badge-open' : ''}">${statusText(message.status)}</span></td>
        <td class="muted small">${Y.escapeHtml(message.publishedAt || '—')}</td>
        <td class="muted small">${Y.escapeHtml(message.createdAt || '—')}</td>
        <td class="muted small">${Y.escapeHtml(Y.creatorDisplayText({ name: message.createdByName, userId: message.createdBy }))}</td>
        <td>${canManage ? `<button class="btn btn-ghost btn-sm" data-message-edit="${message.id}">编辑</button>
          <button class="btn btn-ghost btn-sm" data-message-toggle="${message.id}">${message.status === 1 ? '下架' : '发布'}</button>
          <button class="btn btn-ghost btn-sm" data-message-delete="${message.id}">删除</button>` : '<span class="muted small">只读</span>'}</td>
      </tr>`).join('');
      host.innerHTML = `<div class="admin-section-head">
        <div><h1>消息中心</h1><p class="muted">公共消息发布后出现在 C 端与小程序全部页面顶部公告条；仅登录用户可见，不弹窗、不记录已读。</p></div>
        ${canManage ? '<button class="btn btn-primary btn-sm" data-message-create>新建消息</button>' : ''}
      </div>
      <div class="table-wrap"><table class="data-table">
        <thead><tr><th>标题 / 正文</th><th>状态</th><th>发布时间</th><th>创建时间</th><th>创建人</th><th>操作</th></tr></thead>
        <tbody>${rows || '<tr><td colspan="6" class="muted">暂无消息</td></tr>'}</tbody>
      </table></div>`;

      const now = () => new Date().toISOString().slice(0, 16).replace('T', ' ');

      function openForm(editing, message) {
        if (!canManage) return;
        const allowedStatuses = editing
          ? (message.status === 0 ? [0, 1] : message.status === 1 ? [1, 2] : [2, 1])
          : [0, 1];
        const options = allowedStatuses
          .map((status) => `<option value="${status}" ${message && message.status === status ? 'selected' : ''}>${statusText(status)}</option>`)
          .join('');
        const modal = Y.openModal(editing ? '编辑消息' : '新建消息', `<form class="form-stack">
          <label>标题<input class="input" id="message-title" maxlength="128" value="${Y.escapeHtml(message ? message.title : '')}"></label>
          <label>正文<textarea class="input" id="message-content" rows="6" maxlength="2000">${Y.escapeHtml(message ? message.content : '')}</textarea></label>
          <label>状态<select class="input" id="message-status">${options}</select></label>
        </form>`, '<button class="btn btn-primary" id="message-submit">保存</button><button class="btn btn-ghost" data-close-modal>取消</button>');
        $('#message-submit', modal).addEventListener('click', () => {
          const title = $('#message-title', modal).value.trim();
          const content = $('#message-content', modal).value.trim();
          const status = Number($('#message-status', modal).value);
          if (!title) { Y.toast('请输入消息标题'); return; }
          if (!content) { Y.toast('请输入消息正文'); return; }
          if (!editing && status === 2) { Y.toast('新建只能保存为草稿或直接发布'); return; }
          const timestamp = now();
          if (editing) {
            message.title = title;
            message.content = content;
            message.status = status;
            if (status === 1 && !message.publishedAt) message.publishedAt = timestamp;
            message.updatedAt = timestamp;
          } else {
            const id = Math.max(2100, ...(Y.state.messages || []).map((item) => Number(item.id) || 0)) + 1;
            Y.state.messages.push({
              id,
              title,
              content,
              status,
              publishedAt: status === 1 ? timestamp : null,
              createdBy: Y.currentUser().id || 1,
              createdByName: Y.currentUser().name || '管理员',
              createdAt: timestamp,
              updatedAt: timestamp
            });
          }
          Y.save();
          Y.addAudit(Y.currentUser().name, editing ? '编辑公共消息' : '创建公共消息', title);
          Y.closeModal();
          Y.toast('消息已保存');
          renderMessages(host);
        });
      }

      const create = $('[data-message-create]', host);
      if (create) create.addEventListener('click', () => openForm(false, null));

      $$('[data-message-edit]', host).forEach((button) => button.addEventListener('click', () => {
        const message = Y.state.messages.find((item) => Number(item.id) === Number(button.dataset.messageEdit));
        if (message) openForm(true, message);
      }));

      $$('[data-message-toggle]', host).forEach((button) => button.addEventListener('click', () => {
        if (!canManage) return;
        const message = Y.state.messages.find((item) => Number(item.id) === Number(button.dataset.messageToggle));
        if (!message) return;
        const target = message.status === 1 ? 2 : 1;
        if (target === 2 && !window.confirm(`下架「${message.title}」？下架后将从全站公告条移除。`)) return;
        message.status = target;
        if (target === 1) message.publishedAt = now();
        message.updatedAt = now();
        Y.save();
        Y.addAudit(Y.currentUser().name, target === 1 ? '发布公共消息' : '下架公共消息', message.title);
        Y.toast(target === 1 ? '消息已发布' : '消息已下架');
        renderMessages(host);
      }));

      $$('[data-message-delete]', host).forEach((button) => button.addEventListener('click', () => {
        if (!canManage) return;
        const message = Y.state.messages.find((item) => Number(item.id) === Number(button.dataset.messageDelete));
        if (!message || !window.confirm(`删除「${message.title}」？删除后首页与列表均不再展示。`)) return;
        Y.state.messages = Y.state.messages.filter((item) => Number(item.id) !== Number(message.id));
        Y.save();
        Y.addAudit(Y.currentUser().name, '删除公共消息', message.title);
        Y.toast('消息已删除');
        renderMessages(host);
      }));
    }


    function renderStatsImports(host) {
      const canManage = Y.hasPermission('stats:manage:any');
      const playerOf = (id) => Y.state.players.find((player) => Number(player.id) === Number(id));
      const playerText = (row) => {
        const player = playerOf(row.playerId);
        if (!player) return `球员 #${row.playerId}`;
        return player.jersey == null ? player.name : `${player.name} #${player.jersey}`;
      };
      const seasonText = (season) => season === 'HIST' ? 'HIST（2024–2025 合并历史）' : season;
      const keyword = statsImportFilters.keyword.trim().toLowerCase();
      const rows = (Y.state.statsImports || []).filter((row) => {
        if (row.is_deleted) return false;
        const player = playerOf(row.playerId);
        if (statsImportFilters.season.trim() && row.season !== statsImportFilters.season.trim()) return false;
        if (statsImportFilters.source.trim() && row.source !== statsImportFilters.source.trim()) return false;
        if (!keyword) return true;
        return String(row.legacyPlayerId).toLowerCase().includes(keyword)
          || (player && player.name.toLowerCase().includes(keyword));
      }).slice().sort((a, b) => String(b.season).localeCompare(String(a.season))
        || Number(a.playerId) - Number(b.playerId) || Number(a.id) - Number(b.id));
      const body = rows.map((row) => `<tr>
        <td><strong>${Y.escapeHtml(playerText(row))}</strong><div class="muted small">ID ${row.playerId}</div></td>
        <td>${Y.escapeHtml(seasonText(row.season))}</td>
        <td>${Y.escapeHtml(row.source)}</td>
        <td>${Y.escapeHtml(row.legacyPlayerId)}</td>
        <td class="muted">${row.appearances}</td>
        <td class="muted">${row.goals}</td>
        <td class="muted">${row.assists}</td>
        <td class="muted small">${Y.escapeHtml(row.importedAt || '—')}</td>
        <td class="muted small">${Y.escapeHtml(Y.creatorDisplayText({ name: row.createdByName, userId: row.createdBy }))}</td>
        <td class="muted small">${Y.escapeHtml(row.updatedAt || '—')}</td>
        <td>${canManage ? `<button class="btn btn-ghost btn-sm" data-stats-import-edit="${row.id}">编辑</button>
          <button class="btn btn-ghost btn-sm" data-stats-import-delete="${row.id}">删除</button>` : '<span class="muted small">只读</span>'}</td>
      </tr>`).join('');
      host.innerHTML = `<div class="admin-section-head">
        <div><h1>历史排行榜</h1><p class="muted">维护旧系统导入的排行榜基线；仅在排行榜读取时叠加，不影响球队页、看板与其他统计入口。</p></div>
        ${canManage ? '<button class="btn btn-primary btn-sm" data-stats-import-create>新增数据</button>' : ''}
      </div>
      <div class="filter-row">
        <input class="input input-sm" id="stats-import-season" placeholder="赛季（2026 或 HIST）" value="${Y.escapeHtml(statsImportFilters.season)}">
        <input class="input input-sm" id="stats-import-source" placeholder="来源" value="${Y.escapeHtml(statsImportFilters.source)}">
        <input class="input input-sm" id="stats-import-keyword" placeholder="球员姓名或旧系统球员 ID" value="${Y.escapeHtml(statsImportFilters.keyword)}">
        <button class="btn btn-primary btn-sm" id="stats-import-search">搜索</button>
      </div>
      <div class="table-wrap"><table class="data-table">
        <thead><tr><th>球员</th><th>赛季</th><th>来源</th><th>旧系统球员 ID</th><th>出场</th><th>进球</th><th>助攻</th><th>导入时间</th><th>创建人</th><th>更新时间</th><th>操作</th></tr></thead>
        <tbody>${body || '<tr><td colspan="11" class="muted">暂无历史排行榜数据</td></tr>'}</tbody>
      </table></div>`;

      const search = () => {
        statsImportFilters = {
          season: $('#stats-import-season', host).value,
          source: $('#stats-import-source', host).value,
          keyword: $('#stats-import-keyword', host).value
        };
        renderStatsImports(host);
      };
      $('#stats-import-search', host).addEventListener('click', search);
      ['stats-import-season', 'stats-import-source', 'stats-import-keyword'].forEach((id) => {
        $('#' + id, host).addEventListener('keydown', (event) => { if (event.key === 'Enter') search(); });
      });
      const create = $('[data-stats-import-create]', host);
      if (create) create.addEventListener('click', () => openStatsImportForm(false, null));

      function openStatsImportForm(editing, row) {
        if (!canManage) return;
        const candidates = (Y.state.players || []).filter((player) => player.type === 'PLAYER' && player.status === 'ACTIVE');
        if (editing && !candidates.some((player) => Number(player.id) === Number(row.playerId))) {
          const current = playerOf(row.playerId);
          candidates.push(current || { id: row.playerId, name: `球员 #${row.playerId}`, jersey: null });
        }
        const players = candidates.map((player) => `<option value="${player.id}" ${row && Number(row.playerId) === Number(player.id) ? 'selected' : ''}>${Y.escapeHtml(player.name)}${player.jersey == null ? '' : ` #${player.jersey}`}</option>`).join('');
        const modal = Y.openModal(editing ? '编辑历史排行榜数据' : '新增历史排行榜数据', `<form class="form-stack">
          <label>球员<select class="input" id="stats-player">${players}</select></label>
          <label>赛季<input class="input" id="stats-season" maxlength="4" placeholder="2026 或 HIST" value="${Y.escapeHtml(row ? row.season : '')}"></label>
          <label>来源<input class="input" id="stats-source" maxlength="64" placeholder="legacy_leaderboard_2024_2026" value="${Y.escapeHtml(row ? row.source : '')}"></label>
          <label>旧系统球员 ID<input class="input" id="stats-legacy" maxlength="255" value="${Y.escapeHtml(row ? row.legacyPlayerId : '')}"></label>
          <label>出场次数<input class="input" id="stats-appearances" type="number" min="0" step="1" value="${row ? row.appearances : 0}"></label>
          <label>进球<input class="input" id="stats-goals" type="number" min="0" step="1" value="${row ? row.goals : 0}"></label>
          <label>助攻<input class="input" id="stats-assists" type="number" min="0" step="1" value="${row ? row.assists : 0}"></label>
        </form>`, '<button class="btn btn-primary" id="stats-import-submit">保存</button><button class="btn btn-ghost" data-close-modal>取消</button>');
        $('#stats-import-submit', modal).addEventListener('click', () => {
          const playerId = Number($('#stats-player', modal).value);
          const season = $('#stats-season', modal).value;
          const source = $('#stats-source', modal).value;
          const legacyPlayerId = $('#stats-legacy', modal).value;
          const appearances = Number($('#stats-appearances', modal).value);
          const goals = Number($('#stats-goals', modal).value);
          const assists = Number($('#stats-assists', modal).value);
          if (!/^(\d{4}|HIST)$/.test(season)) { Y.toast('赛季必须为四位年份或 HIST'); return; }
          if (!/^[A-Za-z0-9_.-]{1,64}$/.test(source)) { Y.toast('来源格式不正确'); return; }
          if (!legacyPlayerId.trim()) { Y.toast('请输入旧系统球员 ID'); return; }
          if (legacyPlayerId !== legacyPlayerId.trim()) { Y.toast('旧系统球员 ID 不能包含首尾空白'); return; }
          if ([appearances, goals, assists].some((value) => !Number.isInteger(value) || value < 0 || value > 1000000)) { Y.toast('出场/进球/助攻必须为非负整数'); return; }
          const timestamp = new Date().toISOString().slice(0, 16).replace('T', ' ');
          const existing = (Y.state.statsImports || []).find((item) => Number(item.playerId) === playerId && item.season === season && item.source === source);
          if (editing) {
            if (existing && existing.id !== row.id) { Y.toast('该球员在该赛季与来源下已有历史排行榜数据'); return; }
            Object.assign(row, { playerId, season, source, legacyPlayerId, appearances, goals, assists, updatedAt: timestamp });
          } else if (existing && !existing.is_deleted) {
            Y.toast('该球员在该赛季与来源下已有历史排行榜数据');
            return;
          } else if (existing) {
            Object.assign(existing, { playerId, season, source, legacyPlayerId, appearances, goals, assists, importedAt: timestamp, createdBy: Y.currentUser().id || 1, createdByName: Y.currentUser().name || '管理员', updatedAt: timestamp, is_deleted: false });
          } else {
            const id = Math.max(0, ...(Y.state.statsImports || []).map((item) => Number(item.id) || 0)) + 1;
            Y.state.statsImports.push({ id, playerId, season, source, legacyPlayerId, appearances, goals, assists, importedAt: timestamp, createdBy: Y.currentUser().id || 1, createdByName: Y.currentUser().name || '管理员', createdAt: timestamp, updatedAt: timestamp, is_deleted: false });
          }
          Y.save();
          Y.addAudit(Y.currentUser().name, editing ? '编辑历史排行榜数据' : '创建历史排行榜数据', `${playerText({ playerId })} · ${season}`);
          Y.closeModal();
          Y.toast('数据已保存');
          renderStatsImports(host);
        });
      }

      $$('[data-stats-import-edit]', host).forEach((button) => button.addEventListener('click', () => {
        const row = (Y.state.statsImports || []).find((item) => Number(item.id) === Number(button.dataset.statsImportEdit));
        if (row) openStatsImportForm(true, row);
      }));
      $$('[data-stats-import-delete]', host).forEach((button) => button.addEventListener('click', () => {
        if (!canManage) return;
        const row = (Y.state.statsImports || []).find((item) => Number(item.id) === Number(button.dataset.statsImportDelete) && !item.is_deleted);
        if (!row || !window.confirm('删除该条历史排行榜数据？删除后不再叠加到排行榜。')) return;
        row.is_deleted = true;
        row.updatedAt = new Date().toISOString().slice(0, 16).replace('T', ' ');
        Y.save();
        Y.addAudit(Y.currentUser().name, '删除历史排行榜数据', `${playerText(row)} · ${row.season}`);
        Y.toast('数据已删除');
        renderStatsImports(host);
      }));
    }

    function renderJobs(host) {
      const canManage = Y.hasPermission('job:manage:any');
      const rows = demoJobs.map((job) => `<tr>
        <td><strong>${Y.escapeHtml(job.title)}</strong><div class="muted small">${Y.escapeHtml(job.description)}</div><div class="muted small mono">${Y.escapeHtml(job.jobName)} · ${Y.escapeHtml(job.jobClass)}</div></td>
        <td>${job.enabled ? '<span class="badge badge-open">正常</span>' : '<span class="badge">已停用</span>'}</td>
        <td>${job.cronEditable === false ? `<span class="muted">${Y.escapeHtml(job.cron)}</span>` : `<code>${Y.escapeHtml(job.cron)}</code>`}<div class="muted small">Asia/Shanghai</div></td>
        <td class="muted small">${esc(Y.creatorDisplayText({ system: true }))}</td>
        <td class="muted small">${Y.escapeHtml(job.last)}</td>
        <td class="muted small">${Y.escapeHtml(job.next)}</td>
        <td>
          ${canManage ? `${job.cronEditable === false ? '' : `<button class="btn btn-ghost btn-sm" data-job-edit="${Y.escapeHtml(job.jobName)}">编辑</button>`}
          <button class="btn btn-ghost btn-sm" data-job-toggle="${Y.escapeHtml(job.jobName)}">${job.enabled ? '停用' : '启用'}</button>` : '<span class="muted small">只读</span>'}
        </td>
      </tr>`).join('');
      host.innerHTML = `<div class="admin-section-head">
        <div><h1>定时任务</h1><p class="muted">系统内置任务按设定时间自动执行。可调整执行时间，或暂停/恢复任务；暂停只暂时停止执行，可随时重新开启。</p></div>
        ${canManage ? '<button class="btn btn-primary btn-sm" data-action="new-job">新建任务</button>' : ''}
      </div>
      <div class="table-wrap"><table class="data-table">
        <thead><tr><th>任务</th><th>状态</th><th>cron</th><th>创建人</th><th>上次执行</th><th>下次执行</th><th>操作</th></tr></thead>
        <tbody>${rows}</tbody>
      </table></div>
      <p class="muted small" style="margin-top:10px">「新建」= 从当前停用的内置任务中选择并设置 cron 后启用；「删除」= 停用。任务类型固定，不支持新增任务类型或物理删除。</p>`;

      $$('[data-job-edit]', host).forEach((button) => button.addEventListener('click', () => {
        if (!canManage) return;
        const job = demoJobs.find((item) => item.jobName === button.dataset.jobEdit);
        if (!job) return;
        const cron = window.prompt('cron 表达式（6 段式，Asia/Shanghai）', job.cron);
        if (!cron || !cron.trim()) return;
        job.cron = cron.trim();
        Y.addAudit(Y.currentUser().name, '编辑定时任务', `${job.title} → ${job.cron}`);
        Y.toast('执行计划已更新');
        renderJobs(host);
      }));

      $$('[data-job-toggle]', host).forEach((button) => button.addEventListener('click', () => {
        if (!canManage) return;
        const job = demoJobs.find((item) => item.jobName === button.dataset.jobToggle);
        if (!job) return;
        if (job.enabled && !window.confirm(`停用后「${job.title}」将不再触发，可随时启用；不会删除任务定义。`)) return;
        job.enabled = !job.enabled;
        job.last = job.enabled ? job.last : '—';
        job.next = job.enabled ? job.next : '—';
        Y.addAudit(Y.currentUser().name, job.enabled ? '启用定时任务' : '停用定时任务', job.title);
        Y.toast(job.enabled ? '任务已启用' : '任务已停用');
        renderJobs(host);
      }));

      const newJob = $('[data-action="new-job"]', host);
      if (newJob) newJob.addEventListener('click', () => {
        if (!canManage) return;
        const candidates = demoJobs.filter((item) => !item.enabled && item.cronEditable !== false);
        if (!candidates.length) { Y.toast('没有可启用的 cron 任务'); return; }
        const options = candidates.map((item, index) => `${index + 1}. ${item.title}`).join('\n');
        const choice = window.prompt(`选择要启用的任务：\n${options}`, '1');
        if (!choice) return;
        const job = candidates[Number(choice) - 1];
        if (!job) { Y.toast('选择无效'); return; }
        const cron = window.prompt(`为「${job.title}」设置 cron 表达式`, job.cron);
        if (!cron || !cron.trim()) return;
        job.cron = cron.trim();
        job.enabled = true;
        Y.addAudit(Y.currentUser().name, '新建定时任务', `${job.title} → ${job.cron}`);
        Y.toast('任务已启用');
        renderJobs(host);
      });
    }

    /* ---------------- Audit ---------------- */
    function renderAudit(host) {
      const term = (value) => value.trim().toLowerCase();
      const filtered = Y.state.audit.filter((item) =>
        (!auditFilters.actor || String(item.actor || '').toLowerCase().includes(term(auditFilters.actor)))
        && (!auditFilters.action || String(item.action || '').toLowerCase().includes(term(auditFilters.action)))
        && (!auditFilters.target || String(item.target || '').toLowerCase().includes(term(auditFilters.target))));
      const sorted = filtered.slice().sort((a, b) => new Date(b.at) - new Date(a.at));
      const paged = Y.paginate(sorted, auditPage, auditPageSize);
      auditPage = paged.page;
      host.innerHTML = `<div class="admin-section-head">
        <div><h1>操作日志</h1><p class="muted">关键操作留痕，按时间倒序。</p></div>
        <span class="badge badge-soon">演示数据</span>
      </div>
      <form class="schedule-filters" data-audit-filter-form>
        <label class="filter-field"><span>操作人</span><input class="input input-sm" data-audit-filter="actor" placeholder="姓名或用户ID" value="${esc(auditFilters.actor)}"></label>
        <label class="filter-field"><span>动作</span><input class="input input-sm" data-audit-filter="action" placeholder="如 变更比赛状态" value="${esc(auditFilters.action)}"></label>
        <label class="filter-field grow"><span>对象</span><input class="input input-sm" data-audit-filter="target" placeholder="对象名称或ID" value="${esc(auditFilters.target)}"></label>
        <button class="btn btn-primary btn-sm" type="submit">搜索</button>
        <button class="btn btn-ghost btn-sm" type="button" data-audit-reset>重置</button>
      </form>
      <div class="audit-list">${paged.items.map((item) => `<div class="audit-row">
        <span class="actor">${esc(item.actor)}</span>
        <span class="action">${esc(item.action)}</span>
        <span class="target">${esc(item.target)}</span>
        <span class="time">创建 ${Y.formatDateTime(item.at)}</span>
        <span class="time">操作 ${item.operateAt ? Y.formatDateTime(item.operateAt) : '—'}</span>
        ${item.before || item.after ? `<details class="audit-detail"><summary>变更详情</summary><pre>${esc(JSON.stringify({ before: item.before, after: item.after }, null, 2))}</pre></details>` : ''}
      </div>`).join('') || '<div class="empty-inline">暂无日志</div>'}</div>
      ${Y.paginationHtml(paged.page, paged.totalPages, paged.total, auditPageSize)}`;
      $('[data-audit-filter-form]', host).addEventListener('submit', (event) => {
        event.preventDefault();
        $$('[data-audit-filter]', host).forEach((control) => {
          auditFilters[control.dataset.auditFilter] = control.value;
        });
        auditPage = 1;
        render();
      });
      $('[data-audit-reset]', host).addEventListener('click', () => {
        auditFilters = { actor: '', action: '', target: '' };
        auditPage = 1;
        render();
      });
      $$('[data-page]', host).forEach((button) => {
        button.addEventListener('click', () => {
          auditPage = Number(button.dataset.page);
          render();
        });
      });
      $('[data-page-size]', host).addEventListener('change', (event) => {
        auditPageSize = Number(event.target.value);
        auditPage = 1;
        render();
      });
    }

    /* ---------------- Votes（B14，P-175 设计冻结口径演示） ---------------- */
    const VOTE_NOW = new Date('2026-11-28T15:00:00+08:00');
    const demoVotes = [
      {
        id: 1, title: '下赛季球衣主色选哪个？', description: '赞助商给了三个配色方案，队内实名投票，截止后按票数定稿，并列由领队裁定。',
        status: 'ONGOING', deadline: '2026-12-02 20:00', maxChoices: 1, createdAt: '2026-11-26 21:00', createdBy: '管理员',
        options: [{ id: 11, label: '深绿 + 金', image: false }, { id: 12, label: '藏青 + 白', image: false }, { id: 13, label: '墨黑 + 橙', image: true }],
        ballots: { '陈子昂': [12], '王浩': [11], '李岩': [11], '赵鹏': [13] }
      },
      {
        id: 2, title: '赛季收官聚餐候选时间（可多选）', description: '两个候选时间都能参加的优先，最多选 2 项。',
        status: 'ONGOING', deadline: '2026-11-27 18:00', maxChoices: 2, createdAt: '2026-11-22 12:30', createdBy: '管理员',
        options: [{ id: 21, label: '周五晚 18:30', image: false }, { id: 22, label: '周六午 12:00', image: false }, { id: 23, label: '周六晚 18:00', image: false }],
        ballots: { '陈子昂': [21, 22], '王浩': [22], '李岩': [23] }
      },
      {
        id: 3, title: '年度队内评选：最佳进步球员', description: '每人限投 1 人，票数并列时由管理组线下裁定后在动态公布。',
        status: 'CLOSED', deadline: '2026-11-25 20:00', maxChoices: 1, createdAt: '2026-11-18 09:00', createdBy: '管理员',
        options: [{ id: 31, label: '孙磊', image: true }, { id: 32, label: '周凯', image: false }, { id: 33, label: '吴迪', image: false }],
        ballots: { '陈子昂': [31], '王浩': [32], '李岩': [31], '赵鹏': [33], '孙磊': [32], '周凯': [31] }
      },
      {
        id: 4, title: '征集：训练歌单主题', description: '管理员进行中途取消的投票：保留只读留痕，重投需新建。',
        status: 'CANCELLED', deadline: '2026-12-10 20:00', maxChoices: 2, createdAt: '2026-11-20 15:00', createdBy: '管理员',
        options: [{ id: 41, label: '摇滚', image: false }, { id: 42, label: '电子', image: false }, { id: 43, label: '民谣', image: false }],
        ballots: { '王浩': [41] }
      }
    ];
    let voteNextId = 10;
    let voteNextOptionId = 100;

    function voteEffStatus(vote) {
      if (vote.status !== 'ONGOING') return vote.status;
      return new Date(vote.deadline.replace(' ', 'T') + ':00+08:00') <= VOTE_NOW ? 'CLOSED' : 'ONGOING';
    }

    function voteStatusLabel(status) {
      return status === 'ONGOING' ? '进行中' : status === 'CLOSED' ? '已结束' : '已取消';
    }

    function voteOptionVotes(vote, optionId) {
      return Object.values(vote.ballots).filter((ids) => ids.includes(optionId)).length;
    }

    function voteVotedCount(vote) {
      return Object.values(vote.ballots).filter((ids) => ids.length > 0).length;
    }

    function voteEligible() {
      return Y.state.players.filter((player) => player.type === 'PLAYER' && player.status === 'ACTIVE').length;
    }

    function voteOptionForm(options, containerId) {
      return options.map((option, index) => `
        <div style="display:flex;gap:8px;align-items:center;margin-top:8px" data-vote-option-row="${option.id}">
          <span class="muted small">${index + 1}.</span>
          <input class="input" data-vote-option-label value="${esc(option.label)}">
          ${option.image ? '<span class="muted small">🖼 图已锁定（发布后只读）</span>' : '<span class="muted small">无图</span>'}
        </div>`).join('');
    }

    function openVoteDetailModal(vote) {
      const rows = Object.entries(vote.ballots)
        .sort((a, b) => a[0].localeCompare(b[0], 'zh-CN'))
        .map(([name, ids]) => {
          const labels = ids.map((id) => (vote.options.find((option) => option.id === id) || {}).label || '?').join('、');
          return `<tr><td>${esc(name)}</td><td>${esc(labels)}</td><td class="muted small">2026-11-${String(20 + (name.length % 6)).padStart(2, '0')}（演示）</td></tr>`;
        }).join('');
      const body = `
        <p class="muted small">实名明细仅 vote:manage:any 可见；普通投票人在 C15 只见票数与本人选择（P-175）。</p>
        ${rows ? `<table class="table"><thead><tr><th>投票人</th><th>选择</th><th>最近投票时间</th></tr></thead><tbody>${rows}</tbody></table>` : '<p class="muted">尚无人投票</p>'}`;
      Y.openModal(`${esc(vote.title)} · 实名明细`, body, '<button class="btn btn-ghost" data-close-modal>关闭</button>');
    }

    function openVoteForm(vote) {
      const editing = Boolean(vote);
      const body = editing ? `
        <label class="field"><span>标题（1–64 字，进行中可修正错别字）</span><input class="input" id="vf-title" maxlength="64" value="${esc(vote.title)}"></label>
        <label class="field"><span>描述（≤500 字，可选）</span><textarea class="input" id="vf-desc" rows="2" maxlength="500">${esc(vote.description)}</textarea></label>
        <p class="muted small">选项文字仅进行中可修正；选项不可增删、图不可换/补/删：</p>
        <div id="vf-options">${voteOptionForm(vote.options)}</div>` : `
        <label class="field"><span>标题（1–64 字）</span><input class="input" id="vf-title" maxlength="64" placeholder="如：下赛季球衣主色"></label>
        <label class="field"><span>描述（≤500 字，可选）</span><textarea class="input" id="vf-desc" rows="2" maxlength="500"></textarea></label>
        <label class="field"><span>截止时间（必填，晚于当前）</span><input class="input" id="vf-deadline" type="datetime-local"></label>
        <label class="field"><span>maxChoices（1–选项数）</span><input class="input" id="vf-max" type="number" value="1" min="1"></label>
        <div id="vf-options">${voteOptionForm([{ id: -1, label: '', image: false }, { id: -2, label: '', image: false }])}</div>
        <button class="btn btn-ghost btn-sm" id="vf-add" style="margin-top:8px">+ 添加选项（最多 10 个）</button>
        <p class="muted small" style="margin-top:8px">每选项至多 1 图（≤5 MiB，原型略）；创建即发布，广播通知 15。</p>`;
      const modal = Y.openModal(editing ? '编辑投票文字（VOT-07）' : '创建投票（VOT-06）', body,
        `<button class="btn btn-primary" id="vf-submit">${editing ? '保存' : '创建并发布'}</button><button class="btn btn-ghost" data-close-modal>取消</button>`);
      if (!editing) {
        modal.querySelector('#vf-add').addEventListener('click', () => {
          const boxes = modal.querySelectorAll('[data-vote-option-label]');
          if (boxes.length >= 10) { Y.toast('选项最多 10 个'); return; }
          const row = document.createElement('div');
          row.style.cssText = 'display:flex;gap:8px;align-items:center;margin-top:8px';
          row.innerHTML = `<span class="muted small">${boxes.length + 1}.</span><input class="input" data-vote-option-label placeholder="选项 ${boxes.length + 1}">`;
          modal.querySelector('#vf-options').appendChild(row);
        });
      }
      modal.querySelector('#vf-submit').addEventListener('click', () => {
        const title = modal.querySelector('#vf-title').value.trim();
        if (!title || title.length > 64) { Y.toast('标题需 1–64 字'); return; }
        if (editing) {
          if (voteEffStatus(vote) !== 'ONGOING') { Y.toast('终态投票整体只读'); return; }
          vote.title = title;
          vote.description = modal.querySelector('#vf-desc').value.trim();
          modal.querySelectorAll('[data-vote-option-row]').forEach((row) => {
            const id = Number(row.dataset.voteOptionRow);
            const label = row.querySelector('[data-vote-option-label]').value.trim();
            const option = vote.options.find((item) => item.id === id);
            if (!option || !label) { Y.toast('选项文字不能为空'); return; }
            option.label = label;
          });
          Y.closeModal();
          Y.toast('文字已修正（选项与图不可动）');
          render();
          return;
        }
        const deadline = modal.querySelector('#vf-deadline').value;
        const maxChoices = Number(modal.querySelector('#vf-max').value || '1');
        const labels = Array.from(modal.querySelectorAll('[data-vote-option-label]')).map((x) => x.value.trim()).filter(Boolean);
        if (!deadline) { Y.toast('截止时间必填'); return; }
        if (new Date(deadline) <= VOTE_NOW) { Y.toast('截止时间须晚于当前'); return; }
        if (labels.length < 2 || labels.length > 10) { Y.toast('选项需 2–10 个'); return; }
        if (maxChoices < 1 || maxChoices > labels.length) { Y.toast('maxChoices 须在 1–选项数之间'); return; }
        demoVotes.unshift({
          id: voteNextId++, title,
          description: modal.querySelector('#vf-desc').value.trim(),
          status: 'ONGOING', deadline: deadline.replace('T', ' '), maxChoices,
          createdAt: '2026-11-28 15:00', createdBy: Y.currentUser().name,
          options: labels.map((label) => ({ id: voteNextOptionId++, label, image: false })),
          ballots: {}
        });
        Y.closeModal();
        Y.toast('已创建并发布，通知 15 已发（演示）');
        render();
      });
    }

    function openVoteDeadline(vote) {
      const body = `
        <label class="field"><span>新截止时间（须晚于当前）</span><input class="input" id="vd-deadline" type="datetime-local" value="${vote.deadline.replace(' ', 'T')}"></label>
        <p class="muted small">仅进行中可改；可提前或推后。改后仍可正常投票/改票/撤票。</p>`;
      const modal = Y.openModal(`改截止时间 · ${esc(vote.title)}`, body, '<button class="btn btn-primary" id="vd-submit">保存</button><button class="btn btn-ghost" data-close-modal>取消</button>');
      modal.querySelector('#vd-submit').addEventListener('click', () => {
        const value = modal.querySelector('#vd-deadline').value;
        if (!value || new Date(value) <= VOTE_NOW) { Y.toast('截止时间须晚于当前'); return; }
        if (voteEffStatus(vote) !== 'ONGOING') { Y.toast('终态投票不可改截止'); return; }
        vote.deadline = value.replace('T', ' ');
        Y.closeModal();
        Y.toast('截止时间已更新（通知不变）');
        render();
      });
    }

    function renderVotes(host) {
      const list = demoVotes.slice().sort((a, b) => (a.createdAt < b.createdAt ? 1 : -1));
      const eligible = voteEligible();
      host.innerHTML = `<div class="admin-section-head">
        <div><h2>投票管理</h2><p class="muted">分区 \`votes\`，准入 \`vote:manage:any\`；仅管理员可发起与管理（P-175）。</p></div>
        <button class="btn btn-primary btn-sm" data-vote-create>创建投票</button>
      </div>
      <table class="table">
        <thead><tr><th>标题</th><th>状态</th><th>选项</th><th>已投/应投</th><th>截止时间</th><th>创建</th><th>操作</th></tr></thead>
        <tbody>${list.map((vote) => {
          const status = voteEffStatus(vote);
          const cls = status === 'ONGOING' ? 'badge-open' : status === 'CLOSED' ? 'badge-muted' : 'badge-cancelled';
          return `<tr>
            <td><b>${esc(vote.title)}</b><div class="muted small">${vote.maxChoices === 1 ? '单选' : `最多选 ${vote.maxChoices} 项`}</div></td>
            <td><span class="badge ${cls}">${voteStatusLabel(status)}${status !== vote.status ? '（自动）' : ''}</span></td>
            <td>${vote.options.length}</td>
            <td>${voteVotedCount(vote)} / ${eligible}</td>
            <td class="muted small">${esc(vote.deadline)}${vote.options.some((option) => option.image) ? ' · 含图' : ''}</td>
            <td class="muted small">${esc(vote.createdBy)} · ${esc(vote.createdAt)}</td>
            <td style="white-space:nowrap">
              <button class="btn btn-ghost btn-sm" data-vote-detail="${vote.id}">明细</button>
              ${status === 'ONGOING' ? `<button class="btn btn-ghost btn-sm" data-vote-edit="${vote.id}">改文字</button>
              <button class="btn btn-ghost btn-sm" data-vote-deadline="${vote.id}">改截止</button>
              <button class="btn btn-ghost btn-sm" data-vote-cancel="${vote.id}" style="color:#dc2626">取消</button>` : ''}
              <button class="btn btn-ghost btn-sm" data-vote-delete="${vote.id}" style="color:#dc2626">删除</button>
            </td>
          </tr>`;
        }).join('')}</tbody>
      </table>
      <p class="muted small" style="margin-top:10px">创建即发布并广播通知 15；取消（进行中）广播通知 16；到达截止自动置已结束，终态不可重开（重投走新建）；已取消保留只读留痕。C 端（C15）普通投票人只见票数与本人选择。</p>`;
      $('[data-vote-create]', host).addEventListener('click', () => openVoteForm(null));
      $$('[data-vote-detail]', host).forEach((button) => button.addEventListener('click', () => {
        const vote = demoVotes.find((item) => item.id === Number(button.dataset.voteDetail));
        if (vote) openVoteDetailModal(vote);
      }));
      $$('[data-vote-edit]', host).forEach((button) => button.addEventListener('click', () => {
        const vote = demoVotes.find((item) => item.id === Number(button.dataset.voteEdit));
        if (vote) openVoteForm(vote);
      }));
      $$('[data-vote-deadline]', host).forEach((button) => button.addEventListener('click', () => {
        const vote = demoVotes.find((item) => item.id === Number(button.dataset.voteDeadline));
        if (vote) openVoteDeadline(vote);
      }));
      $$('[data-vote-cancel]', host).forEach((button) => button.addEventListener('click', () => {
        const vote = demoVotes.find((item) => item.id === Number(button.dataset.voteCancel));
        if (!vote) return;
        const modal = Y.openModal('取消投票', `<p>取消「${esc(vote.title)}」？取消后进入终态、只读留痕、不可重开，全体正式球员与管理员收到通知 16。</p>`,
          '<button class="btn btn-primary" id="vc-ok" style="background:#dc2626;border-color:#dc2626">确认取消</button><button class="btn btn-ghost" data-close-modal>再想想</button>');
        modal.querySelector('#vc-ok').addEventListener('click', () => {
          vote.status = 'CANCELLED';
          Y.closeModal();
          Y.toast('已取消（通知 16 已发，演示）');
          render();
        });
      }));
      $$('[data-vote-delete]', host).forEach((button) => button.addEventListener('click', () => {
        const index = demoVotes.findIndex((item) => item.id === Number(button.dataset.voteDelete));
        if (index < 0) return;
        const modal = Y.openModal('删除投票', `<p>伪删除「${esc(demoVotes[index].title)}」？选项与投票选择一并伪删除；历史唯一键不释放。</p>`,
          '<button class="btn btn-primary" id="vd2-ok" style="background:#dc2626;border-color:#dc2626">删除</button><button class="btn btn-ghost" data-close-modal>取消</button>');
        modal.querySelector('#vd2-ok').addEventListener('click', () => {
          demoVotes.splice(index, 1);
          Y.closeModal();
          Y.toast('已伪删除（演示）');
          render();
        });
      }));
    }

    /* ---------------- Sponsors (B15) ---------------- */
    function sponsorRows() {
      return (Y.state.sponsors || []).slice().sort((a, b) => Number(a.tier) - Number(b.tier)
        || Number(a.sortOrder) - Number(b.sortOrder)
        || Number(a.id) - Number(b.id));
    }

    function sponsorLogoHtml(sponsor, extraClass) {
      if (sponsor.logoUrl) {
        return `<img class="sponsor-logo-img ${extraClass || ''}" src="${esc(sponsor.logoUrl)}" alt="${esc(sponsor.name)}">`;
      }
      return `<span class="sponsor-logo-text ${extraClass || ''}" style="color:${esc(sponsor.logoColor || '#0f766e')}">${esc(sponsor.logoText || sponsor.name)}</span>`;
    }

    function sponsorMaxSort(tier) {
      return Math.max(0, ...(Y.state.sponsors || [])
        .filter((item) => Number(item.tier) === Number(tier))
        .map((item) => Number(item.sortOrder) + 1));
    }

    function renderSponsors(host) {
      let tierFilter = 'ALL';
      let keyword = '';

      function visibleSponsors() {
        const key = keyword.trim();
        return sponsorRows().filter((sponsor) => {
          if (tierFilter !== 'ALL' && Number(sponsor.tier) !== Number(tierFilter)) return false;
          if (key && !String(sponsor.name || '').includes(key)) return false;
          return true;
        });
      }

      function draw() {
        const rows = visibleSponsors();
        const searching = Boolean(keyword.trim());
        host.innerHTML = `
          <div class="admin-page-head">
            <div><h2>赞助管理</h2><p class="muted">分区 \`sponsors\`，准入 \`sponsor:manage:any\`；公开赞助墙，三级「白金赞助 / 黄金赞助 / 特别支持」（P-187）。</p></div>
            <button class="btn btn-primary btn-sm" data-sponsor-create>新增赞助商</button>
          </div>
          <div class="toolbar" style="display:flex;gap:8px;margin-bottom:12px;flex-wrap:wrap">
            <select class="input input-sm" data-sponsor-tier>
              <option value="ALL">全部等级</option>
              ${Y.SPONSOR_TIERS.map((tier) => `<option value="${tier.code}" ${tierFilter === String(tier.code) ? 'selected' : ''}>${esc(tier.label)}</option>`).join('')}
            </select>
            <input class="input input-sm" data-sponsor-keyword placeholder="按名称搜索" value="${esc(keyword)}">
          </div>
          ${rows.length ? `<table class="table">
            <thead><tr><th>Logo</th><th>名称</th><th>等级</th><th>简介</th><th>创建人</th><th>操作</th></tr></thead>
            <tbody>${rows.map((sponsor) => `<tr>
              <td>${sponsorLogoHtml(sponsor, 'sm')}</td>
              <td><b>${esc(sponsor.name)}</b></td>
              <td><span class="badge badge-type">${esc(Y.sponsorTierLabel(sponsor.tier))}</span></td>
              <td class="muted small">${esc(String(sponsor.description || '').slice(0, 40) || '—')}</td>
              <td class="muted small">${esc(sponsor.createdBy || '管理员')}</td>
              <td style="white-space:nowrap">
                <button class="btn btn-ghost btn-sm" data-sponsor-move="up" data-sponsor-id="${sponsor.id}" ${searching ? 'disabled' : ''}>上移</button>
                <button class="btn btn-ghost btn-sm" data-sponsor-move="down" data-sponsor-id="${sponsor.id}" ${searching ? 'disabled' : ''}>下移</button>
                <button class="btn btn-ghost btn-sm" data-sponsor-edit="${sponsor.id}">编辑</button>
                <button class="btn btn-ghost btn-sm" data-sponsor-delete="${sponsor.id}" style="color:#dc2626">删除</button>
              </td>
            </tr>`).join('')}</tbody>
          </table>` : '<div class="empty-state card"><p>暂无赞助商</p></div>'}
          <p class="muted small" style="margin-top:10px">赞助墙公开可见，首页入口在「账本」下方且始终展示；名称与 Logo 必填、简介可选（非空即展示）；删除为伪删除，不发通知${searching ? '；名称搜索生效时禁用上移/下移' : ''}。</p>`;
        bind();
      }

      function bind() {
        $('[data-sponsor-create]', host).addEventListener('click', () => openSponsorForm(null));
        $('[data-sponsor-tier]', host).addEventListener('change', (event) => {
          tierFilter = event.target.value;
          draw();
        });
        $('[data-sponsor-keyword]', host).addEventListener('input', (event) => {
          keyword = event.target.value;
          draw();
          const next = $('[data-sponsor-keyword]', host);
          if (next) {
            next.focus();
            next.setSelectionRange(keyword.length, keyword.length);
          }
        });
        $$('[data-sponsor-move]', host).forEach((button) => button.addEventListener('click', () => {
          moveSponsor(Number(button.dataset.sponsorId), button.dataset.sponsorMove);
        }));
        $$('[data-sponsor-edit]', host).forEach((button) => button.addEventListener('click', () => {
          const sponsor = (Y.state.sponsors || []).find((item) => Number(item.id) === Number(button.dataset.sponsorEdit));
          if (sponsor) openSponsorForm(sponsor);
        }));
        $$('[data-sponsor-delete]', host).forEach((button) => button.addEventListener('click', () => {
          const sponsor = (Y.state.sponsors || []).find((item) => Number(item.id) === Number(button.dataset.sponsorDelete));
          if (sponsor) openSponsorDelete(sponsor);
        }));
      }

      function moveSponsor(id, direction) {
        const sponsor = (Y.state.sponsors || []).find((item) => Number(item.id) === id);
        if (!sponsor) return;
        const peers = sponsorRows().filter((item) => Number(item.tier) === Number(sponsor.tier));
        const index = peers.findIndex((item) => Number(item.id) === id);
        const target = direction === 'up' ? index - 1 : index + 1;
        if (target < 0 || target >= peers.length) {
          Y.toast('已到边界');
          return;
        }
        const ordered = peers.slice();
        const [moved] = ordered.splice(index, 1);
        ordered.splice(target, 0, moved);
        ordered.forEach((item, order) => { item.sortOrder = order; });
        Y.save();
        Y.toast('已调整顺序');
        draw();
      }

      function openSponsorDelete(sponsor) {
        const modal = Y.openModal('删除赞助商', `<p>伪删除「${esc(sponsor.name)}」？删除后赞助墙与管理列表不再展示，Logo 对象 best-effort 清理。</p>`,
          '<button class="btn btn-primary" id="sponsor-delete-ok" style="background:#dc2626;border-color:#dc2626">删除</button><button class="btn btn-ghost" data-close-modal>取消</button>');
        modal.querySelector('#sponsor-delete-ok').addEventListener('click', () => {
          Y.state.sponsors = (Y.state.sponsors || []).filter((item) => Number(item.id) !== Number(sponsor.id));
          Y.save();
          Y.closeModal();
          Y.toast('已伪删除（演示）');
          draw();
        });
      }

      function openSponsorForm(sponsor) {
        const editing = Boolean(sponsor);
        let logoUrl = sponsor ? sponsor.logoUrl || '' : '';
        const tierValue = sponsor ? Number(sponsor.tier) : 0;
        const currentLogo = logoUrl
          ? `<img src="${esc(logoUrl)}" alt="Logo">`
          : (sponsor
            ? `<span style="color:${esc(sponsor.logoColor || '#0f766e')}">${esc(sponsor.logoText || sponsor.name)}</span>`
            : '<span class="muted small">未选择 Logo（演示可用文字 Logo）</span>');
        const modal = Y.openModal(editing ? '编辑赞助商' : '新增赞助商', `
          <form id="sponsor-form" class="form">
            <label>名称<input class="input" name="sponsor-name" maxlength="50" value="${esc(sponsor ? sponsor.name : '')}" placeholder="1–50 字"></label>
            <label>等级<select class="input" name="sponsor-tier">${Y.SPONSOR_TIERS.map((tier) => `<option value="${tier.code}" ${tierValue === tier.code ? 'selected' : ''}>${esc(tier.label)}</option>`).join('')}</select></label>
            <label>简介（可选，≤500 字）<textarea class="input" name="sponsor-description" maxlength="500" rows="3">${esc(sponsor ? sponsor.description || '' : '')}</textarea></label>
            <label>Logo（必填，≤5 MiB，JPEG/PNG/WebP）<input type="file" accept="image/jpeg,image/png,image/webp" data-sponsor-file><div class="sponsor-logo-preview" data-sponsor-preview>${currentLogo}</div></label>
            <p class="form-error" data-sponsor-error></p>
          </form>`,
          '<button class="btn btn-primary" id="sponsor-save">保存</button><button class="btn btn-ghost" data-close-modal>取消</button>');
        const errorHost = modal.querySelector('[data-sponsor-error]');
        const preview = modal.querySelector('[data-sponsor-preview]');
        const fileInput = modal.querySelector('[data-sponsor-file]');
        const showError = (message) => { errorHost.textContent = message; };
        fileInput.addEventListener('change', () => {
          const file = fileInput.files && fileInput.files[0];
          if (!file) return;
          if (!['image/jpeg', 'image/png', 'image/webp'].includes(file.type)) {
            showError('Logo 仅支持 JPEG/PNG/WebP');
            fileInput.value = '';
            return;
          }
          if (file.size > 5 * 1024 * 1024) {
            showError('Logo 不能超过 5MB');
            fileInput.value = '';
            return;
          }
          const reader = new FileReader();
          reader.onload = () => {
            logoUrl = String(reader.result || '');
            preview.innerHTML = `<img src="${esc(logoUrl)}" alt="Logo">`;
            showError('');
          };
          reader.readAsDataURL(file);
        });
        modal.querySelector('#sponsor-save').addEventListener('click', () => {
          const name = modal.querySelector('[name="sponsor-name"]').value.trim();
          const tier = Number(modal.querySelector('[name="sponsor-tier"]').value);
          const description = modal.querySelector('[name="sponsor-description"]').value.trim();
          const hasLogo = Boolean(logoUrl) || Boolean(sponsor && (sponsor.logoUrl || sponsor.logoText));
          if (!name) {
            showError('请填写赞助商名称');
            return;
          }
          if (name.length > 50) {
            showError('名称不能超过 50 字');
            return;
          }
          if (description.length > 500) {
            showError('简介不能超过 500 字');
            return;
          }
          if (!hasLogo) {
            showError('请上传 Logo');
            return;
          }
          if (editing) {
            const tierChanged = Number(sponsor.tier) !== tier;
            sponsor.name = name;
            sponsor.tier = tier;
            sponsor.description = description;
            if (logoUrl) sponsor.logoUrl = logoUrl;
            if (!sponsor.logoUrl) sponsor.logoText = name;
            if (tierChanged) sponsor.sortOrder = sponsorMaxSort(tier);
          } else {
            const id = Math.max(0, ...(Y.state.sponsors || []).map((item) => Number(item.id))) + 1;
            Y.state.sponsors.push({
              id,
              name,
              tier,
              description,
              logoUrl,
              logoText: name,
              logoColor: '#0f766e',
              sortOrder: sponsorMaxSort(tier),
              createdBy: Y.currentUser().name || '管理员',
              createdAt: new Date().toISOString().slice(0, 16).replace('T', ' ')
            });
          }
          Y.save();
          Y.closeModal();
          Y.toast(editing ? '已保存' : '已新增');
          draw();
        });
      }

      draw();
    }

    /* ---------------- Quarterly fixed groups (B16) ---------------- */
    function fixedGroupStatusLabel(status) {
      return Number(status) === 1 ? '已公示' : '草稿';
    }

    function nextQuarter(quarter) {
      const match = /^(\d{4})Q([1-4])$/.exec(String(quarter || ''));
      if (!match) return '';
      const year = Number(match[1]);
      const index = Number(match[2]);
      return index === 4 ? `${year + 1}Q1` : `${year}Q${index + 1}`;
    }

    function fixedPercent(value) {
      return value == null ? '—' : `${(Number(value) * 100).toFixed(1)}%`;
    }

    function fixedGroupHelpBody() {
      return `<article class="card" style="padding:12px;margin-bottom:10px">
          <b>随机种子</b>
          <p class="muted small">排名完全并列时用来决定先后的随机数来源，保证同一份数据得到同样的结果。</p>
          <ul class="muted small" style="margin:0;padding-left:18px;line-height:1.7">
            <li>周期排名先按季度出场数（考勤到场次数）→ 出勤率 → 星级 → 胜率 → 进球+助攻 → 进球数降序；以上六项完全相同时，由种子生成随机数决定先后。</li>
            <li>统计口径与种子相同时，排名与分组结果完全一致，便于核对、复现与审计。</li>
            <li>重新生成草稿会生成新的种子并覆盖旧值；周期公示后锁定，不再变化。</li>
          </ul>
        </article>
        <article class="card" style="padding:12px">
          <b>名单指纹</b>
          <p class="muted small">生成时正式球员名单的摘要，用来判断名单是否已经发生变化。</p>
          <ul class="muted small" style="margin:0;padding-left:18px;line-height:1.7">
            <li>计算方式：取正式（ACTIVE）球员 ID，去重、升序后用逗号连接，做 SHA-256，得到 64 位十六进制字符串。</li>
            <li>调整草稿时会校验该指纹；与当前名单不一致将被拒绝，需要重新生成。公示后的等额互换不校验指纹。</li>
            <li>名单指纹在生成时写入，用于追溯这份分组基于哪份名单产生；公示后名单变化不影响已公示分组，直到下一次生成。</li>
          </ul>
        </article>`;
    }

    function fixedPositionsComplete(member) {
      const positions = [member.position, member.secondaryPosition, member.thirdPosition].filter(Boolean);
      return positions.length === 3 && new Set(positions).size === 3;
    }

    function fixedMemberRole(member) {
      return [
        member.positionLabel || Y.positionLabel(member.position),
        member.secondaryPosition ? Y.positionLabel(member.secondaryPosition) : '',
        member.thirdPosition ? Y.positionLabel(member.thirdPosition) : ''
      ].filter(Boolean).join('/');
    }

    function fixedMemberStats(member) {
      return `出勤 ${fixedPercent(member.attendanceRate)}（${member.attendancePresent}/${member.attendanceTotal}） · ★${Number(member.star).toFixed(2)} · 胜率 ${fixedPercent(member.winRate)} · 进球+助攻 ${member.goals + member.assists} · 排名 ${member.rankNo}`;
    }

    function fixedMemberCard(member, selected) {
      return `<div class="reg-admin-row" data-fg-player="${member.playerId}" style="cursor:pointer;${selected ? 'outline:2px solid var(--brand);border-radius:8px' : ''}">
        <div class="grow"><strong>${esc(member.name)}</strong><small>#${member.jersey == null ? '—' : member.jersey} · ${esc(fixedMemberRole(member))}</small></div>
        <span class="badge ${fixedPositionsComplete(member) ? 'badge-muted' : 'badge-type'}">${fixedPositionsComplete(member) ? '三级位置齐全' : '三级位置未齐'}</span>
      </div>
      <div class="muted small" style="padding:0 0 6px 4px">${fixedMemberStats(member)}</div>`;
    }

    function removeFixedMember(cycle, playerId) {
      let found = null;
      (cycle.groups || []).forEach((group) => {
        group.members = group.members.filter((member) => {
          if (Number(member.playerId) === Number(playerId)) {
            found = member;
            return false;
          }
          return true;
        });
      });
      cycle.pool = (cycle.pool || []).filter((member) => {
        if (Number(member.playerId) === Number(playerId)) {
          found = member;
          return false;
        }
        return true;
      });
      return found;
    }

    function addFixedMember(cycle, member, targetGroupNo) {
      if (targetGroupNo === null) {
        cycle.pool = [...(cycle.pool || []), member].sort((a, b) => a.rankNo - b.rankNo);
        return;
      }
      const group = (cycle.groups || []).find((item) => Number(item.groupNo) === Number(targetGroupNo));
      if (!group) return;
      group.members = [...group.members, member].sort((a, b) => a.rankNo - b.rankNo);
    }

    function renderFixedGroups(host) {
      const cycles = Y.state.fixedGroupCycles || [];
      let selectedId = cycles[0] ? cycles[0].id : null;
      let selectedPlayerId = null;
      let statusFilter = '';
      let quarterFilter = '';
      let page = 1;
      const pageSize = 10;

      function selected() {
        return cycles.find((item) => Number(item.id) === Number(selectedId)) || cycles[0] || null;
      }

      function filteredCycles() {
        const quarter = quarterFilter.trim().toUpperCase();
        return cycles
          .filter((item) => !statusFilter || Number(item.status) === Number(statusFilter))
          .filter((item) => !quarter || String(item.quarter).toUpperCase() === quarter)
          .sort((a, b) => String(b.quarter).localeCompare(String(a.quarter)));
      }

      function draw() {
        const cycle = selected();
        const filtered = filteredCycles();
        const totalPages = Math.max(1, Math.ceil(filtered.length / pageSize));
        page = Math.min(page, totalPages);
        const list = filtered.slice((page - 1) * pageSize, page * pageSize);
        host.innerHTML = `
          <div class="admin-page-head">
            <div><h2>季度固定小组</h2><p class="muted">分区 \`fixedgroups\`，准入 \`fixedgroup:manage:any\`；每季度重新分组，公示即锁定（P-191）。</p></div>
            <button class="btn btn-primary btn-sm" data-fg-generate>生成下一季度草稿</button>
          </div>
          <div class="toolbar" style="display:flex;flex-wrap:wrap;gap:8px;align-items:center;margin-bottom:10px">
            <select class="input input-sm" data-fg-filter-status>
              <option value="">全部状态</option>
              <option value="0" ${statusFilter === '0' ? 'selected' : ''}>草稿</option>
              <option value="1" ${statusFilter === '1' ? 'selected' : ''}>已公示</option>
            </select>
            <input class="input input-sm" data-fg-filter-quarter placeholder="季度筛选，如 2027Q1" value="${esc(quarterFilter)}">
            <button class="btn btn-ghost btn-sm" data-fg-filter-apply>查询</button>
            <button class="btn btn-ghost btn-sm" data-fg-filter-reset>重置</button>
            <span class="muted small">共 ${filtered.length} 条 · 第 ${page}/${totalPages} 页</span>
            <button class="btn btn-ghost btn-sm" data-fg-page="prev" ${page <= 1 ? 'disabled' : ''}>上一页</button>
            <button class="btn btn-ghost btn-sm" data-fg-page="next" ${page >= totalPages ? 'disabled' : ''}>下一页</button>
          </div>
          ${list.length ? `<table class="table">
            <thead><tr><th>季度</th><th>状态</th><th>统计窗口</th><th>创建人</th><th>生成时间</th><th>公示时间</th><th>操作</th></tr></thead>
            <tbody>${list.map((item) => `<tr>
              <td><b>${esc(item.quarter)}</b></td>
              <td><span class="badge ${Number(item.status) === 1 ? 'badge-open' : 'badge-type'}">${fixedGroupStatusLabel(item.status)}</span></td>
              <td class="muted small">${esc(item.statsWindow.start)} ~ ${esc(item.statsWindow.end)}</td>
              <td class="muted small">${esc(Y.creatorDisplayText({ name: item.generatedByName, userId: item.generatedBy, system: item.generatedBy == null }))}</td>
              <td class="muted small">${esc(item.generatedAt || '—')}</td>
              <td class="muted small">${esc(item.publishedAt || '—')}</td>
              <td><button class="btn btn-ghost btn-sm" data-fg-view="${item.id}">${Number(item.status) === 0 ? '编辑草稿' : '查看'}</button></td>
            </tr>`).join('')}</tbody>
          </table>` : `<div class="empty-state card"><p>${cycles.length ? '当前筛选下暂无周期' : '暂无季度分组，点击右上角生成草稿。'}</p></div>`}
          ${cycle ? cycleDetail(cycle) : ''}
        `;
        bind();
      }

      function cycleDetail(cycle) {
        const groups = cycle.groups || [];
        const pool = cycle.pool || [];
        const draft = Number(cycle.status) === 0;
        const missing = groups.flatMap((group) => group.members).filter((member) => !fixedPositionsComplete(member));
        const warnings = [...(cycle.warnings || [])];
        if (missing.length) warnings.push(`固定组成员三级位置未齐：${missing.map((member) => member.name).join('、')}`);
        const snapshot = [...groups.flatMap((group) => group.members.map((member) => ({ ...member, groupLabel: group.name })))]
          .concat(pool.map((member) => ({ ...member, groupLabel: '机动池' })))
          .sort((a, b) => a.rankNo - b.rankNo || a.playerId - b.playerId);
        const pairings = (Y.state.fixedGroupPairings || []).filter((item) => Number(item.cycleId) === Number(cycle.id));
        return `<section style="margin-top:16px">
          <div class="section-head">
            <div><h2>${esc(cycle.quarter)} · ${fixedGroupStatusLabel(cycle.status)}</h2>
              <p class="muted small">统计窗口 ${esc(cycle.statsWindow.start)} ~ ${esc(cycle.statsWindow.end)} · 生成 ${esc(cycle.generatedAt || '—')} · 公示 ${esc(cycle.publishedAt || '—')} · 随机种子 ${esc(cycle.seed)} · 名单指纹 ${esc(cycle.rosterFingerprint)}</p>
            </div>
            <div style="display:flex;gap:8px">
              <button class="btn btn-ghost btn-sm" data-fg-help>详细说明</button>
              ${draft
                ? '<button class="btn btn-ghost btn-sm" data-fg-regenerate>重新生成</button><button class="btn btn-ghost btn-sm" data-fg-save>保存草稿</button><button class="btn btn-primary btn-sm" data-fg-publish>公示</button>'
                : '<button class="btn btn-ghost btn-sm" data-fg-swap>等额互换</button>'}
            </div>
          </div>
          ${warnings.length ? `<div class="banner banner-warn" style="margin-bottom:12px">${warnings.map(esc).join('；')}</div>` : ''}
          ${draft ? `<p class="muted small">点选球员后点目标组（或机动池）调整；保存需覆盖全部固定组与机动池，公示后锁定。</p>` : ''}
          <div style="display:grid;grid-template-columns:repeat(auto-fit,minmax(220px,1fr));gap:10px">
            ${groups.map((group) => `<article class="card" data-fg-group="${group.groupNo}" style="padding:10px;${draft ? 'cursor:pointer;' : ''}">
              <div style="display:flex;justify-content:space-between"><b>${esc(group.name)}</b><span class="muted small">${group.members.length} 人</span></div>
              ${group.members.map((member) => fixedMemberCard(member, selectedPlayerId === Number(member.playerId))).join('') || '<div class="muted small">暂无成员</div>'}
            </article>`).join('')}
          </div>
          <article class="card" data-fg-pool style="padding:10px;margin-top:10px;${draft ? 'cursor:pointer;' : ''}">
            <div style="display:flex;justify-content:space-between"><b>机动池</b><span class="muted small">${pool.length} 人</span></div>
            <p class="muted small">比赛选组时按缺位位置与较少补入优先从机动池自动补位。</p>
            ${pool.map((member) => fixedMemberCard(member, selectedPlayerId === Number(member.playerId))).join('') || '<div class="muted small">机动池为空</div>'}
          </article>
          <h3 style="margin:16px 0 8px">统计快照</h3>
          <table class="table">
            <thead><tr><th>排名</th><th>球员</th><th>组别</th><th>出勤率</th><th>星级</th><th>胜率</th><th>进球+助攻</th></tr></thead>
            <tbody>${snapshot.map((member) => `<tr>
              <td>${member.rankNo}</td>
              <td>${esc(member.name)}${member.jersey == null ? '' : ` #${member.jersey}`}</td>
              <td>${esc(member.groupLabel)}</td>
              <td>${fixedPercent(member.attendanceRate)} <span class="muted small">（${member.attendancePresent}/${member.attendanceTotal}）</span></td>
              <td>${Number(member.star).toFixed(2)}</td>
              <td>${fixedPercent(member.winRate)}</td>
              <td>${member.goals + member.assists}</td>
            </tr>`).join('')}</tbody>
          </table>
          <h3 style="margin:16px 0 8px">组对历史</h3>
          ${pairings.length ? `<p class="muted small">本季度已用组对：${pairings.map((item) => `${esc(item.matchTitle)}（${item.sideA.map((no) => `${no}组`).join('+')} vs ${item.sideB.map((no) => `${no}组`).join('+')}）`).join('；')}</p>` : '<p class="muted small">本季度暂无组对记录。</p>'}
        </section>`;
      }

      function bind() {
        const statusSelect = $('[data-fg-filter-status]', host);
        if (statusSelect) statusSelect.addEventListener('change', (event) => {
          statusFilter = event.target.value;
          page = 1;
          draw();
        });
        const quarterInput = $('[data-fg-filter-quarter]', host);
        const applyFilter = () => {
          quarterFilter = quarterInput ? quarterInput.value : '';
          page = 1;
          draw();
        };
        const applyButton = $('[data-fg-filter-apply]', host);
        if (applyButton) applyButton.addEventListener('click', applyFilter);
        if (quarterInput) quarterInput.addEventListener('keydown', (event) => {
          if (event.key === 'Enter') applyFilter();
        });
        const resetButton = $('[data-fg-filter-reset]', host);
        if (resetButton) resetButton.addEventListener('click', () => {
          statusFilter = '';
          quarterFilter = '';
          page = 1;
          draw();
        });
        $$('[data-fg-page]', host).forEach((button) => button.addEventListener('click', () => {
          page += button.dataset.fgPage === 'next' ? 1 : -1;
          draw();
        }));
        $$('[data-fg-view]', host).forEach((button) => button.addEventListener('click', () => {
          selectedId = Number(button.dataset.fgView);
          selectedPlayerId = null;
          draw();
        }));
        const helpButton = $('[data-fg-help]', host);
        if (helpButton) helpButton.addEventListener('click', () => {
          Y.openModal('字段说明', fixedGroupHelpBody(), '<button class="btn btn-ghost" data-close-modal>关闭</button>');
        });
        $$('[data-fg-player]', host).forEach((row) => row.addEventListener('click', (event) => {
          event.stopPropagation();
          const cycle = selected();
          if (!cycle || Number(cycle.status) !== 0) return;
          const playerId = Number(row.dataset.fgPlayer);
          selectedPlayerId = selectedPlayerId === playerId ? null : playerId;
          draw();
        }));
        $$('[data-fg-group]', host).forEach((card) => card.addEventListener('click', () => {
          const cycle = selected();
          if (!cycle || Number(cycle.status) !== 0 || !selectedPlayerId) return;
          const member = removeFixedMember(cycle, selectedPlayerId);
          if (member) addFixedMember(cycle, member, Number(card.dataset.fgGroup));
          selectedPlayerId = null;
          Y.save();
          Y.toast('草稿已调整（演示）');
          draw();
        }));
        const pool = $('[data-fg-pool]', host);
        if (pool) pool.addEventListener('click', () => {
          const cycle = selected();
          if (!cycle || Number(cycle.status) !== 0 || !selectedPlayerId) return;
          const member = removeFixedMember(cycle, selectedPlayerId);
          if (member) addFixedMember(cycle, member, null);
          selectedPlayerId = null;
          Y.save();
          Y.toast('已移入机动池（演示）');
          draw();
        });
        const generate = $('[data-fg-generate]', host);
        if (generate) generate.addEventListener('click', () => {
          const base = cycles.find((item) => Number(item.status) === 1) || cycles[0];
          if (!base) { Y.toast('暂无可复制的分组'); return; }
          const targetQuarter = nextQuarter(base.quarter);
          if (!targetQuarter) { Y.toast('季度格式无法推导下一季度'); return; }
          if (cycles.some((item) => item.quarter === targetQuarter)) {
            Y.toast(`${targetQuarter} 草稿或公示已存在`);
            return;
          }
          const draft = JSON.parse(JSON.stringify(base));
          draft.id = Math.max(0, ...cycles.map((item) => Number(item.id))) + 1;
          draft.quarter = targetQuarter;
          draft.status = 0;
          draft.statusLabel = '草稿';
          draft.generatedBy = Y.currentUser().id || 1;
          draft.generatedByName = Y.currentUser().name || '管理员';
          draft.generatedAt = new Date().toISOString().slice(0, 16).replace('T', ' ');
          draft.publishedAt = null;
          draft.warnings = [];
          cycles.push(draft);
          selectedId = draft.id;
          Y.save();
          Y.toast(`已生成 ${targetQuarter} 草稿（演示）`);
          draw();
        });
        const regenerate = $('[data-fg-regenerate]', host);
        if (regenerate) regenerate.addEventListener('click', () => {
          const cycle = selected();
          if (!cycle) return;
          if (!window.confirm(`将按当前在册名单重新统计并覆盖「${cycle.quarter}」草稿，是否继续？`)) return;
          Y.toast('已重新生成草稿（演示，统计快照不变）');
        });
        const save = $('[data-fg-save]', host);
        if (save) save.addEventListener('click', () => { Y.save(); Y.toast('草稿已保存（演示）'); });
        const publish = $('[data-fg-publish]', host);
        if (publish) publish.addEventListener('click', () => {
          const cycle = selected();
          if (!cycle) return;
          const missing = (cycle.groups || []).flatMap((group) => group.members).filter((member) => !fixedPositionsComplete(member));
          if (missing.length) {
            Y.openModal('无法公示', `<p class="muted small">以下固定组成员三级位置未齐，无法公示：${missing.map((member) => esc(member.name)).join('、')}</p>`, '<button class="btn btn-primary" data-close-modal>知道了</button>');
            return;
          }
          if (!window.confirm(`公示「${cycle.quarter}」后名单锁定，仅允许固定组梯队内跨组等额互换，并通知全体正式球员与管理员。是否继续？`)) return;
          cycle.status = 1;
          cycle.statusLabel = '已公示';
          cycle.publishedAt = new Date().toISOString().slice(0, 16).replace('T', ' ');
          Y.save();
          Y.toast('已公示并广播通知 17（演示）');
          draw();
        });
        const swap = $('[data-fg-swap]', host);
        if (swap) swap.addEventListener('click', () => openSwap(selected()));
      }

      function openSwap(cycle) {
        if (!cycle) return;
        const groups = cycle.groups || [];
        const groupOptions = groups.map((group) => `<option value="${group.groupNo}">${esc(group.name)}</option>`).join('');
        const defaultIn = groups[1] ? groups[1].groupNo : (groups[0] ? groups[0].groupNo : '');
        const modal = Y.openModal('等额互换', `<form class="form">
          <label>换出固定组<select class="input" data-fg-swap-out-group>${groupOptions}</select></label>
          <label>换出球员<select class="input" data-fg-swap-out></select></label>
          <label>换入固定组<select class="input" data-fg-swap-in-group>${groupOptions}</select></label>
          <label>换入球员<select class="input" data-fg-swap-in></select></label>
          <p class="muted small">仅固定组梯队内跨组互换：两个不同固定组各出一人，交换所属组；管理员代录并留痕，不发通知（演示）。</p>
        </form>`, '<button class="btn btn-primary" id="fg-swap-ok">确认互换</button><button class="btn btn-ghost" data-close-modal>取消</button>');
        const outGroupSelect = modal.querySelector('[data-fg-swap-out-group]');
        const inGroupSelect = modal.querySelector('[data-fg-swap-in-group]');
        const outSelect = modal.querySelector('[data-fg-swap-out]');
        const inSelect = modal.querySelector('[data-fg-swap-in]');
        function membersOf(groupNo) {
          const group = groups.find((item) => String(item.groupNo) === String(groupNo));
          return group ? group.members : [];
        }
        function fillPlayers() {
          outSelect.innerHTML = membersOf(outGroupSelect.value).map((member) => `<option value="${member.playerId}">${esc(member.name)}</option>`).join('');
          inSelect.innerHTML = membersOf(inGroupSelect.value).map((member) => `<option value="${member.playerId}">${esc(member.name)}</option>`).join('');
        }
        if (defaultIn !== '') inGroupSelect.value = String(defaultIn);
        outGroupSelect.addEventListener('change', fillPlayers);
        inGroupSelect.addEventListener('change', fillPlayers);
        fillPlayers();
        modal.querySelector('#fg-swap-ok').addEventListener('click', () => {
          if (String(outGroupSelect.value) === String(inGroupSelect.value)) {
            Y.toast('请选择两个不同的固定组');
            return;
          }
          const outGroup = groups.find((item) => String(item.groupNo) === String(outGroupSelect.value));
          const inGroup = groups.find((item) => String(item.groupNo) === String(inGroupSelect.value));
          if (!outGroup || !inGroup) return;
          const outIndex = outGroup.members.findIndex((member) => String(member.playerId) === String(outSelect.value));
          const inIndex = inGroup.members.findIndex((member) => String(member.playerId) === String(inSelect.value));
          if (outIndex < 0 || inIndex < 0) { Y.toast('请选择两名球员'); return; }
          const outMember = outGroup.members[outIndex];
          outGroup.members[outIndex] = inGroup.members[inIndex];
          inGroup.members[inIndex] = outMember;
          Y.save();
          Y.closeModal();
          Y.toast('已跨组等额互换并留痕（演示）');
          draw();
        });
      }

      draw();
    }

    render();
  }
})();

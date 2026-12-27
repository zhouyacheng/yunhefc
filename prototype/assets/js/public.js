(function () {
  const Y = window.YHFC;
  const $ = (selector, root) => (root || document).querySelector(selector);
  const $$ = (selector, root) => Array.from((root || document).querySelectorAll(selector));
  const esc = Y.escapeHtml;
  /** 首页「最近动态」展示条数，与 shared/小程序 HOME_RECENT_POST_LIMIT 镜像。 */
  const HOME_RECENT_POST_LIMIT = 3;

  document.addEventListener('DOMContentLoaded', () => {
    const page = document.body.dataset.page;
    if (page === 'home') initHome();
    if (page === 'matches') initMatches();
    if (page === 'match') initMatch();
    if (page === 'team') initTeam();
    if (page === 'leaderboard') initLeaderboard();
    if (page === 'activity') initActivity();
    if (page === 'ledger') initLedger();
    if (page === 'login') initLogin();
    if (page === 'profile') initProfile();
    if (page === 'invite') initInvite();
  });

  function initHome() {
    const host = $('#home-content');
    if (!host) return;
    const upcoming = Y.state.matches
      .filter((match) => ['SIGNUP_OPEN', 'SIGNUP_CLOSED', 'LOCKED', 'IN_PROGRESS', 'POSTPONED'].includes(match.status)
        && new Date(match.end).getTime() > Date.now())
      .sort((a, b) => new Date(a.start) - new Date(b.start));
    const byStartDesc = Y.state.matches.slice().sort((a, b) => new Date(b.start) - new Date(a.start));
    const next = byStartDesc[0] || null;
    const finished = Y.state.matches.filter((match) => match.status === 'FINISHED');
    const recent = byStartDesc.slice(1, 4);
    // 动态不再作为入口：可查看内容的账号在「最近比赛」下方直接看到最近 3 条动态（受首页功能菜单「动态」开关控制）；
    // P-134：活动入口常驻；P-175 转正（实施票 05）：投票入口可见性与动态同口径；
    // P-187：赞助入口公开常驻，位于账本下方、投票上方；
    // 排行榜与固定小组入口从球队页迁移到首页，位于投票下方。
    const homeUser = Y.currentUser();
    const canViewFixedGroups = !Y.isVisitor() && !Y.isPending() && Y.hasPermission('fixedgroup:view:any');
    // P-232：首页功能菜单受系统设置 homeMenus 控制（默认全部展示）；隐藏仅影响入口，不影响页面直达与权限。
    const homeMenus = Y.state.settings.homeMenus || {};
    const menuVisible = (key) => homeMenus[key] !== false;
    const homeEntryLinks = [
      ...(menuVisible('activities') ? [{ icon: '🎉', title: '活动', href: 'activity.html' }] : []),
      ...(menuVisible('ledger') && Boolean(homeUser.id) && Y.userRole(homeUser) !== 'GUEST'
        ? [{ icon: '💰', title: '账本', href: 'ledger.html' }]
        : []),
      ...(menuVisible('sponsors') ? [{ icon: '🤝', title: '赞助', href: 'sponsor.html' }] : []),
      ...(menuVisible('votes') && Y.hasPermission('vote:view:any')
        ? [{ icon: '🗳️', title: '投票', href: 'vote.html' }]
        : []),
      ...(menuVisible('dashboard') && Y.hasPermission('dashboard:view:any')
        ? [{ icon: '📊', title: '看板', href: 'dashboard.html' }]
        : []),
      ...(menuVisible('leaderboards')
        ? [{ icon: '🏅', title: '排行榜', href: 'leaderboard.html' }]
        : []),
      ...(menuVisible('cooperation')
        ? [{ icon: '🔗', title: '相互配合', href: 'cooperation.html' }]
        : []),
      ...(menuVisible('fixedGroups') && canViewFixedGroups
        ? [{ icon: '👥', title: '固定小组', href: 'fixed-group.html' }]
        : []),
      ...(menuVisible('groupingRules')
        ? [{ icon: '📋', title: '分组规则', href: 'grouping-rules.html' }]
        : []),
    ];
    const albums = Y.state.albums || [];
    const recentPosts = menuVisible('posts') && Y.hasPermission('content:view:any')
      ? (Y.state.posts || [])
        .slice()
        .sort((a, b) => (a.createdAt < b.createdAt ? 1 : a.createdAt > b.createdAt ? -1 : 0))
        .slice(0, HOME_RECENT_POST_LIMIT)
      : [];
    const recentPostsHtml = recentPosts.length
      ? `<section class="container section home-posts">
          <div class="section-head"><h2>最近动态</h2><a class="link" href="content.html">全部动态 →</a></div>
          <div class="home-post-list">${recentPosts.map((post) => {
            const album = post.albumId ? albums.find((item) => item.id === Number(post.albumId)) : null;
            const coverUrl = album ? ((album.photos || []).map((photo) => photo.url).find(Boolean) || '') : '';
            return `<a class="card home-post" href="content.html?post=${post.id}">
              <div class="home-post__head"><span class="home-post__avatar">${esc(String(post.author || '?').slice(0, 1))}</span><b class="home-post__author">${esc(post.author)}</b><span class="home-post__time">${esc(post.createdAt)}</span></div>
              <p class="home-post__text">${esc(post.content)}</p>
              ${album ? `<div class="home-post__album"><span class="home-post__cover">${coverUrl ? `<img src="${esc(coverUrl)}" alt="" loading="lazy" onerror="this.parentNode.textContent='相册'">` : '相册'}</span><span class="home-post__album-title">${esc(album.title)}</span></div>` : ''}
            </a>`;
          }).join('')}</div>
        </section>`
      : '';
    const homeEntries = homeEntryLinks.length
      ? `<section class="container section"><div class="section-head"><h2>更多</h2></div><div style="display:flex;flex-direction:column;gap:12px">${homeEntryLinks.map(({ icon, title, href }) => `<a class="card between" href="${href}" style="text-decoration:none;color:inherit"><span>${icon} ${title}</span><span class="link">查看 →</span></a>`).join('')}</div></section>`
      : '';
    // P-224：公共消息公告条仅登录可见，多条 5 秒轮播；不弹窗、无已读。
    // 关闭仅对本次页面会话生效，不落本地，重新进入后再次展示。
    const noticeMessages = (Y.state.messages || [])
      .filter((message) => message.status === 1 && message.publishedAt)
      .sort((a, b) => new Date(b.publishedAt) - new Date(a.publishedAt))
      .slice(0, 10);
    const noticeBar = homeUser.id && noticeMessages.length
      ? `<section class="notice-band" id="home-notice"><div class="container notice-band__inner"><div class="notice-band__head"><span class="notice-band__label"><span class="notice-band__rule"></span>公告</span><span class="notice-band__actions">${noticeMessages.length > 1 ? `<span class="notice-band__counter" id="home-notice-counter">1 / ${noticeMessages.length}</span>` : ''}<button class="notice-band__close" type="button" data-close-notice aria-label="关闭公告">✕</button></span></div><div class="muted" id="home-notice-text">${noticeMessages[0].content}</div></div></section>`
      : '';
    if (!next) {
      host.innerHTML = `${noticeBar}<section class="container section"><div class="empty-state card"><h2>暂无比赛</h2><p class="muted">还没有比赛记录，等管理员排期后这里会显示最近一场。</p><a class="btn btn-primary" href="matches.html">查看比赛</a></div></section>${recentPostsHtml}${homeEntries}`;
      initNotice(noticeMessages);
      return;
    }
    const nextConfirmed = Y.confirmed(next, 'PLAYER').length;
    const nextCapacity = next.capacity;
    const nextGuestConfirmed = Y.confirmed(next, 'GUEST').length;
    const nextWaitlist = Y.waitlisted(next, 'PLAYER').length;
    const nextWaitlistCapacity = next.waitlistCapacity ?? Y.state.settings.maxWaitlist;
    const names = Y.teamNames(next);
    const user = Y.currentUser();
    const registration = Y.registrationOf(next, user.id);
    const signupGate = Y.signupGate(next, user);
    const myType = Y.identityType(user);
    const formalFull = nextConfirmed >= nextCapacity;
    const guestFull = nextGuestConfirmed >= next.guestCapacity;
    const waitlistFull = nextWaitlist >= nextWaitlistCapacity;
    const capacityCta = myType === 'GUEST'
      ? (guestFull ? '外挂名额已满' : '立即报名')
      : (formalFull ? (waitlistFull ? '名额与候补已满' : '名额已满，加入候补') : '立即报名');
    const cta = Y.isVisitor() ? '登录后报名' : Y.isPending() ? '账号待审核' : registration ? '已报名 / 查看' : signupGate.ok ? capacityCta : signupGate.message;
    const ctaDisabled = Boolean(user.id && !registration && (!signupGate.ok || (myType === 'GUEST' ? guestFull : (formalFull && waitlistFull))));
    const adminAction = Y.canAccessAdmin(user)
      ? '<div class="hero-actions"><a class="btn btn-primary" href="admin.html">管理后台</a></div>'
      : '';

    host.innerHTML = `${noticeBar}<section class="hero">
      <div class="container hero-grid">
        <div class="hero-copy">
          <div class="hero-copy-main">
            <span class="eyebrow">YUNHE FC · 2026</span>
            <h1>云河FC</h1>
            ${adminAction}
            <p class="hero-note">当前身份：${Y.roleLabel(Y.userRole())} · 数据保存在本地浏览器</p>
          </div>
          <img class="hero-crest" src="assets/crest.png" alt="云河FC队徽">
        </div>
        <div class="hero-match card">
          <div class="hero-match-head">
            <span>最近一场</span>
            <span class="hero-match-tags">
              <span class="badge badge-type">${Y.typeLabel(next.type)}</span>
              <span class="badge ${Y.statusClass(next.status)}">${Y.statusLabel(next.status)}</span>
            </span>
          </div>
          <div class="hero-teams">
            <span>${esc(names.home)}</span>
            <span class="hero-score">${Y.scoreText(next)}</span>
            <span>${esc(names.away)}</span>
          </div>
          <div class="hero-meta">${Y.formatDateTime(next.start)} · ${esc(next.venue)}</div>
          ${Y.matchOrdinalLabel(next) ? `<div class="hero-ordinal">${Y.matchOrdinalLabel(next)}</div>` : ''}
          <div class="hero-progress">
            <div class="between"><span>报名队列</span><b>${nextConfirmed}/${nextCapacity}</b></div>
            <div class="progress"><i style="width:${Math.min(100, (nextConfirmed / Math.max(1, nextCapacity)) * 100)}%"></i></div>
          </div>
          <div class="hero-progress">
            <div class="between"><span>外挂队列</span><b>${nextGuestConfirmed}/${next.guestCapacity}</b></div>
            <div class="progress"><i style="width:${Math.min(100, (nextGuestConfirmed / Math.max(1, next.guestCapacity)) * 100)}%"></i></div>
          </div>
          <div class="hero-progress">
            <div class="between"><span>候补队列</span><b>${nextWaitlist}/${nextWaitlistCapacity}</b></div>
            <div class="progress"><i style="width:${Math.min(100, (nextWaitlist / Math.max(1, nextWaitlistCapacity)) * 100)}%"></i></div>
          </div>
          <button class="btn btn-primary btn-block" data-signup-next${ctaDisabled ? ' disabled' : ''}>${cta}</button>
          <a class="btn btn-ghost btn-block" href="match.html?id=${next.id}">查看比赛详情</a>
        </div>
      </div>
    </section>
    ${recent.length ? `<section class="container section">
      <div class="section-head"><div><h2>最近比赛</h2><p class="muted">已结束 ${finished.length} 场 · 报名中 ${upcoming.filter((match) => match.status === 'SIGNUP_OPEN').length} 场</p></div><a class="link" href="matches.html">全部比赛 →</a></div>
      <div class="match-grid">${recent.map(Y.renderMatchCard).join('')}</div>
    </section>` : ''}
    ${recentPostsHtml}
    ${homeEntries}
    <section class="container section">
      <div class="section-head"><div><h2>球队火力</h2><p class="muted">二期能力占位，首版不展示数据</p></div><a class="link" href="team.html">查看球队 →</a></div>
      <div class="card"><div class="empty-inline">球队火力将在二期上线。</div></div>
    </section>
    <section class="container section">
      <div class="section-head"><div><h2>二期能力</h2><p class="muted">球队数据与运营能力将在二期上线</p></div><span class="badge badge-soon">规划中</span></div>
      <div class="feature-grid">
        ${[
          ['🏆', '资产与荣誉', '器材台账、球队里程碑', '二期']
        ].map(([icon, title, text, badge]) => {
          const inner = `<span class="feature-icon">${icon}</span><h3>${title}</h3><p>${text}</p><span class="badge badge-soon">${badge}</span>`;
          return `<div class="feature-card card">${inner}</div>`;
        }).join('')}
      </div>
    </section>`;

    const button = $('[data-signup-next]', host);
    if (button) {
      button.addEventListener('click', () => {
        const user = Y.currentUser();
        if (!user.id) {
          location.href = 'login.html?redirect=' + encodeURIComponent('index.html');
          return;
        }
        if (user.status !== 'ACTIVE') {
          Y.toast('账号待审核，暂不能报名');
          return;
        }
        const existingRegistration = Y.registrationOf(next, user.id);
        if (existingRegistration) {
          location.href = 'match.html?id=' + next.id;
          return;
        }
        const result = Y.signup(next);
        Y.toast(result.ok ? (result.status === 'CONFIRMED' ? '报名成功' : '名额已满，已进入候补') : result.message);
        if (result.ok) setTimeout(() => location.reload(), 600);
      });
    }
    initNotice(noticeMessages);
  }

  let noticeRotationTimer = null;

  function initNotice(messages) {
    startNoticeRotation(messages);
    bindNoticeClose();
  }

  function startNoticeRotation(messages) {
    if (noticeRotationTimer) {
      clearInterval(noticeRotationTimer);
      noticeRotationTimer = null;
    }
    if (!messages || messages.length <= 1) return;
    const text = document.getElementById('home-notice-text');
    const counter = document.getElementById('home-notice-counter');
    if (!text) return;
    let index = 0;
    noticeRotationTimer = setInterval(() => {
      index = (index + 1) % messages.length;
      text.textContent = messages[index].content;
      if (counter) counter.textContent = `${index + 1} / ${messages.length}`;
    }, 5000);
  }

  function bindNoticeClose() {
    const close = document.querySelector('[data-close-notice]');
    if (!close) return;
    close.addEventListener('click', () => {
      if (noticeRotationTimer) {
        clearInterval(noticeRotationTimer);
        noticeRotationTimer = null;
      }
      const section = close.closest('.notice-band');
      if (section) section.remove();
    });
  }

  function sortMatches(a, b) {
    return new Date(b.start) - new Date(a.start);
  }

  function initMatches() {
    const host = $('#matches-content');
    if (!host) return;
    const currentMonth = () => {
      const now = new Date();
      return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`;
    };
    const emptyApplied = () => ({
      type: 'ALL',
      venue: '',
      status: 'ALL',
      month: 'ALL',
      startDate: '',
      endDate: '',
    });
    // form 是草稿（月份预填当月），applied 才是实际过滤条件；首屏不按预填月份筛选。
    const form = {
      type: 'ALL',
      venue: '',
      status: 'ALL',
      month: currentMonth(),
      startDate: '',
      endDate: '',
    };
    const applied = emptyApplied();
    let page = 1;
    let pageSize = 10;
    const types = Y.MATCH_TYPES.map((value) => [value, Y.typeLabel(value)]);
    const statuses = Y.MATCH_STATUSES;

    host.innerHTML = `<div class="container section">
      <div class="page-head">
        <div><span class="eyebrow">MATCHDAY</span><h1>比赛</h1><p class="muted">按比赛类型、地点、状态、月份、自定义时间筛选，条件变更即生效；胜队名称以红色高亮</p></div>
      </div>
      <form class="schedule-filters" data-filter-form>
        <label class="filter-field"><span>比赛类型</span><select class="input input-sm" data-filter="type"><option value="ALL">全部</option>${types.map(([value, label]) => `<option value="${value}">${label}</option>`).join('')}</select></label>
        <label class="filter-field grow"><span>地点</span><input class="input input-sm" data-filter="venue" placeholder="搜索比赛地点"></label>
        <label class="filter-field"><span>比赛状态</span><select class="input input-sm" data-filter="status"><option value="ALL">全部</option>${statuses.map((value) => `<option value="${value}">${Y.statusLabel(value)}</option>`).join('')}</select></label>
        <label class="filter-field"><span>月份</span><input class="input input-sm" type="month" data-filter="month"></label>
        <label class="filter-field"><span>自定义时间（起）</span><input class="input input-sm" type="date" data-filter="startDate"></label>
        <label class="filter-field"><span>自定义时间（止）</span><input class="input input-sm" type="date" data-filter="endDate"></label>
        <button class="btn btn-ghost btn-sm" type="button" data-reset-filters>重置</button>
      </form>
      <div class="match-grid" data-match-grid></div>
      <div class="empty-state" data-empty hidden><p>没有符合条件的比赛</p></div>
      <div data-pagination></div>
    </div>`;

    function dayStart(value) {
      if (!value) return null;
      const [year, month, day] = value.split('-').map(Number);
      return new Date(year, month - 1, day);
    }

    function filtered() {
      const term = applied.venue.trim().toLowerCase();
      const rangeStart = dayStart(applied.startDate);
      const rangeEnd = dayStart(applied.endDate);
      return Y.state.matches.filter((match) => {
        const date = new Date(match.start);
        if (applied.type !== 'ALL' && match.type !== applied.type) return false;
        if (applied.status !== 'ALL' && match.status !== applied.status) return false;
        if (applied.month !== 'ALL') {
          const month = `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}`;
          if (month !== applied.month) return false;
        }
        if (rangeStart && rangeEnd) {
          const endExclusive = new Date(
            rangeEnd.getFullYear(),
            rangeEnd.getMonth(),
            rangeEnd.getDate() + 1,
          );
          if (date < rangeStart || date >= endExclusive) return false;
        }
        if (term && !(match.venue || '').toLowerCase().includes(term)) return false;
        return true;
      }).sort(sortMatches);
    }

    function paint() {
      const list = filtered();
      const paged = Y.paginate(list, page, pageSize);
      page = paged.page;
      $('[data-match-grid]', host).innerHTML = paged.items.map(Y.renderMatchCard).join('');
      $('[data-empty]', host).hidden = list.length > 0;
      const pager = $('[data-pagination]', host);
      pager.innerHTML = Y.paginationHtml(paged.page, paged.totalPages, paged.total, pageSize);
      $$('[data-page]', pager).forEach((button) => {
        button.addEventListener('click', () => {
          page = Number(button.dataset.page);
          paint();
        });
      });
      $('[data-page-size]', pager).addEventListener('change', (event) => {
        pageSize = Number(event.target.value);
        page = 1;
        paint();
      });
    }

    function sync() {
      Object.keys(form).forEach((key) => {
        $(`[data-filter="${key}"]`, host).value = form[key];
      });
      paint();
    }

    let applyTimer = null;

    // 条件变更即生效：把表单草稿合入实际过滤条件并回到第 1 页。
    function applyFilters() {
      if (applyTimer !== null) {
        window.clearTimeout(applyTimer);
        applyTimer = null;
      }
      Object.keys(form).forEach((key) => {
        form[key] = $(`[data-filter="${key}"]`, host).value;
      });
      Object.assign(applied, form);
      // 清空月份表示全部时间，与正式实现的 month=all 等价。
      if (!applied.month) {
        applied.month = 'ALL';
      }
      if (applied.startDate && applied.endDate) {
        // 自定义时间优先，与月份互斥。
        applied.month = 'ALL';
      } else {
        applied.startDate = '';
        applied.endDate = '';
      }
      page = 1;
      paint();
    }

    // 地点/日期输入防抖，避免逐字符重绘。
    function scheduleApply() {
      if (applyTimer !== null) {
        window.clearTimeout(applyTimer);
      }
      applyTimer = window.setTimeout(() => {
        applyTimer = null;
        applyFilters();
      }, 300);
    }

    $('[data-filter-form]', host).addEventListener('submit', (event) => {
      event.preventDefault();
      applyFilters();
    });
    $('[data-filter-form]', host).addEventListener('input', scheduleApply);
    $('[data-filter-form]', host).addEventListener('change', scheduleApply);
    // 地点回车立即生效，不等防抖。
    $('[data-filter="venue"]', host).addEventListener('keydown', (event) => {
      if (event.key === 'Enter') {
        event.preventDefault();
        applyFilters();
      }
    });
    $('[data-reset-filters]', host).addEventListener('click', () => {
      if (applyTimer !== null) {
        window.clearTimeout(applyTimer);
        applyTimer = null;
      }
      Object.assign(applied, emptyApplied());
      Object.assign(form, emptyApplied(), { month: currentMonth() });
      page = 1;
      sync();
    });
    // 月份与自定义时间互斥：选择任一侧即清空另一侧输入。
    $('[data-filter="month"]', host).addEventListener('change', (event) => {
      if (event.target.value) {
        $('[data-filter="startDate"]', host).value = '';
        $('[data-filter="endDate"]', host).value = '';
      }
    });
    $('[data-filter="startDate"]', host).addEventListener('change', () => {
      $('[data-filter="month"]', host).value = '';
    });
    $('[data-filter="endDate"]', host).addEventListener('change', () => {
      $('[data-filter="month"]', host).value = '';
    });
    sync();
  }

  function initMatch() {
    const host = $('#match-content');
    if (!host) return;
    const id = new URLSearchParams(location.search).get('id');
    const match = (id ? Y.matchById(id) : Y.state.matches[0]);
    if (!match) {
      host.innerHTML = '<div class="container section"><div class="empty-state"><h2>比赛不存在</h2></div></div>';
      return;
    }
    let tab = 'overview';
    let lineupSide = Y.ourLineupSide(match);

    /** 比赛详情内球员统一跳 player.html 并携带本场赛季；仅正式 ACTIVE 球员（外挂不进入公开球员页）。 */
    function playerDetailHref(playerId) {
      const player = Y.playerById(playerId);
      if (!player || player.type !== 'PLAYER' || player.status !== 'ACTIVE') return null;
      const season = Y.seasonKeyOf(match);
      return `player.html?id=${player.id}&season=${encodeURIComponent(season)}`;
    }

    function detailScoreText() {
      return Y.scoreText(match);
    }

    function tabs() {
      const items = [
        { key: 'overview', label: '概览' },
        { key: 'events', label: '事件' }
      ];
      if (Y.hasPermission('lineup:view:any')) items.push({ key: 'lineup', label: '阵容' });
      if (Y.hasPermission('grouping:view:any') && Y.INTERNAL_TYPES.includes(match.type)) {
        items.push({ key: 'grouping', label: '分组' });
      }
      return items;
    }

    function render() {
      const items = tabs();
      if (!items.some((item) => item.key === tab)) tab = items[0].key;
      const names = Y.teamNames(match);
      const winner = Y.winnerName(match);
      const result = Y.resultOf(match);
      const myInviteRegistration = Y.registrationOf(match, Y.currentUser().id);
      const canInviteTeammate = Y.hasPermission('invite:create:match')
        && ['SIGNUP_OPEN', 'SIGNUP_CLOSED'].includes(match.status)
        && (Y.hasPermission('match:edit:any') || myInviteRegistration?.status === 'CONFIRMED');
      host.innerHTML = `<div class="container section">
        <div class="match-hero">
          <div class="match-hero-top">
            <span class="badge badge-type">${Y.typeLabel(match.type)}</span>
            <span class="badge ${Y.statusClass(match.status)}">${Y.statusLabel(match.status)}</span>
            ${result.label !== '—' ? `<span class="result ${result.cls}">${result.label}</span>` : ''}
          </div>
          <div class="match-scoreboard">
            <div class="score-team ${winner === names.home ? 'winner' : ''}">${esc(names.home)}</div>
            <div class="score-number">${detailScoreText()}</div>
            <div class="score-team ${winner === names.away ? 'winner' : ''}">${esc(names.away)}</div>
          </div>
          <div class="match-meta-grid">
            <span>📅 ${Y.formatMatchDay(match.start)}</span>
            <span>🕐 ${Y.formatTime(match.start)}–${Y.formatTime(match.end)}</span>
            <span>⏰ 报名截止 ${Y.formatDateTime(match.signupDeadline)}</span>
            <span>🔒 报名锁定 ${Y.formatDateTime(match.cancelLock)}</span>
            ${Y.matchOrdinalLabel(match) ? `<span>⚽ ${Y.matchOrdinalLabel(match)}</span>` : ''}
            <span>📍 ${esc(match.venue)}</span>
          </div>
          <div class="match-hero-actions">
            ${Y.hasPermission('content:view:any') ? `<a class="btn btn-ghost btn-sm" href="content.html?matchId=${match.id}">照片</a>` : ''}
            ${canInviteTeammate ? '<button class="btn btn-ghost btn-sm" data-action="invite-teammate">邀请队友</button>' : ''}
            ${Y.hasPermission('match:status:any') ? `<select class="input input-sm" data-action="c-status" aria-label="修改比赛状态">${Y.statusOptions(match).map((option) => `<option value="${option.status}" ${match.status === option.status ? 'selected' : ''} ${option.disabled ? `disabled title="${option.reason}"` : ''}>${Y.statusLabel(option.status)}</option>`).join('')}</select>` : ''}
          </div>
        </div>
        <div class="tabs">${items.map((item) => `<button class="tab ${item.key === tab ? 'active' : ''}" data-tab="${item.key}">${item.label}</button>`).join('')}</div>
        <div class="tab-panel">${renderTab(tab)}</div>
      </div>`;
      bind();
    }

    function renderTab(key) {
      if (key === 'overview') return renderOverview();
      if (key === 'events') return renderEvents();
      if (key === 'lineup') return renderLineup();
      if (key === 'grouping') return renderGrouping();
      return '';
    }

    function renderOverview() {
      const formalConfirmed = Y.confirmed(match, 'PLAYER').length;
      const guestConfirmed = Y.confirmed(match, 'GUEST').length;
      const totalConfirmed = formalConfirmed + guestConfirmed;
      const totalCapacity = match.capacity + match.guestCapacity;
      const totalWaitlist = Y.waitlisted(match, 'PLAYER').length;
      const waitlistCapacity = match.waitlistCapacity ?? Y.state.settings.maxWaitlist;
      const voided = match.status === 'CANCELLED';
      return `<div class="overview-grid overview-grid-single">
        <section class="card">
          <div class="card-head"><h2>报名概况</h2><span class="badge ${Y.statusClass(match.status)}">${Y.statusLabel(match.status)}</span></div>
          ${voided ? `<div class="banner banner-warn">${Y.CANCELLED_REGISTRATION_NOTICE}</div>` : ''}
          ${voided ? '' : `<div class="progress-row"><div class="between"><span>正式球员</span><b>${formalConfirmed}/${match.capacity}</b></div><div class="progress"><i style="width:${Math.min(100, (formalConfirmed / Math.max(1, match.capacity)) * 100)}%"></i></div></div>
          <div class="progress-row"><div class="between"><span>外挂球员</span><b>${guestConfirmed}/${match.guestCapacity}</b></div><div class="progress"><i style="width:${Math.min(100, (guestConfirmed / Math.max(1, match.guestCapacity)) * 100)}%"></i></div></div>`}
          <div class="meta-list">
            <div><span>${voided ? '历史报名' : '总报名'}</span><b>${voided ? `${totalConfirmed} 条` : `${totalConfirmed}/${totalCapacity}`}</b></div>
            <div><span>${voided ? '历史候补' : '候补人数'}</span><b>${voided ? `${totalWaitlist} 条` : `${totalWaitlist}/${waitlistCapacity}`}</b></div>
            <div><span>报名截止</span><b>${Y.formatDateTime(match.signupDeadline)}</b></div>
            <div><span>锁定</span><b>${Y.formatDateTime(match.cancelLock)}</b></div>
          </div>
        </section>
      </div>${renderRegistration()}`;
    }

    function renderRegistration() {
      const user = Y.currentUser();
      if (!user.id) {
        return `<div class="empty-state card"><h2>登录后报名</h2><p>公开访客可以查看比赛信息，报名需要先登录。</p><a class="btn btn-primary" href="login.html?redirect=${encodeURIComponent('match.html?id=' + match.id)}">去登录</a></div>`;
      }
      if (user.status !== 'ACTIVE') {
        return `<div class="banner banner-warn">账号待审核：可以浏览比赛，暂不能报名或签到。</div>`;
      }
      const registration = Y.registrationOf(match, user.id);
      const voided = match.status === 'CANCELLED';
      const postponed = match.status === 'POSTPONED';
      const attendance = Y.attendanceOf(match, user.id);
      const formalConfirmed = Y.confirmed(match, 'PLAYER');
      const formalWaitlist = Y.waitlisted(match, 'PLAYER');
      const guestConfirmed = Y.confirmed(match, 'GUEST');
      const waitlistCapacity = match.waitlistCapacity ?? Y.state.settings.maxWaitlist;
      const totalWaitlist = formalWaitlist.length;
      const formalFull = formalConfirmed.length >= match.capacity;
      const guestFull = guestConfirmed.length >= match.guestCapacity;
      const waitlistFull = totalWaitlist >= waitlistCapacity;
      const myType = Y.identityType(user);
      const gate = Y.signupGate(match, user);
      const capacityLabel = myType === 'GUEST'
        ? (guestFull ? '外挂名额已满' : '立即报名')
        : (formalFull ? (waitlistFull ? '名额与候补已满' : '名额已满，加入候补') : '立即报名');
      const signupLabel = gate.ok ? capacityLabel : gate.message;
      const signupDisabled = !registration && (!gate.ok || (myType === 'GUEST' ? guestFull : (formalFull && waitlistFull)));
      const cancelGate = registration ? Y.cancelGate(match, registration) : { ok: false, message: '' };
      const canShowList = Y.hasPermission('attendance:view:any');
      const myBadge = registration ? Y.registrationBadgeMeta(match, registration) : { label: '未报名', cls: 'badge-muted' };
      const tempPresent = canShowList && !['CANCELLED', 'POSTPONED'].includes(match.status)
        ? (match.attendance || []).filter((item) => item.status === 'TEMP_PRESENT' &&
          ![...formalConfirmed, ...guestConfirmed].some((reg) => Number(reg.playerId) === Number(item.playerId)))
        : [];
      return `<div class="registration-layout">
        ${postponed ? '<div class="banner banner-warn">比赛已延期，等待管理员重新排期；报名记录保留。</div>' : ''}
        <section class="card">
          <div class="card-head"><h2>我的报名</h2><span class="badge ${myBadge.cls}">${myBadge.label}</span></div>
          ${voided ? '' : `<div class="progress-row"><div class="between"><span>正式名额</span><b>${formalConfirmed.length}/${match.capacity}</b></div><div class="progress"><i style="width:${Math.min(100, (formalConfirmed.length / Math.max(1, match.capacity)) * 100)}%"></i></div></div>
          <div class="progress-row"><div class="between"><span>外挂名额</span><b>${guestConfirmed.length}/${match.guestCapacity}</b></div><div class="progress"><i style="width:${Math.min(100, (guestConfirmed.length / Math.max(1, match.guestCapacity)) * 100)}%"></i></div></div>
          <div class="progress-row"><div class="between"><span>候补</span><b>${totalWaitlist}/${waitlistCapacity}</b></div><div class="progress"><i style="width:${Math.min(100, (totalWaitlist / Math.max(1, waitlistCapacity)) * 100)}%"></i></div></div>`}
          <div class="registration-actions">
            ${registration
              ? (voided
                ? '<p class="muted small">比赛已取消，报名作废</p>'
                : `<button class="btn btn-ghost btn-block" data-action="cancel" ${cancelGate.ok ? '' : 'disabled'}>${registration.status === 'CONFIRMED' ? '取消报名' : '取消候补'}</button>
                 ${cancelGate.ok ? '' : `<p class="muted small">${cancelGate.message}</p>`}`)
              : `<button class="btn btn-primary btn-block" data-action="signup" ${signupDisabled ? 'disabled' : ''}>${signupLabel}</button>`}
          </div>
          ${registration && registration.status === 'CONFIRMED' && !['CANCELLED', 'POSTPONED'].includes(match.status)
            ? `<div class="checkin-box">
                <div><strong>签到</strong><p class="muted small">窗口：比赛当天 00:00 起（不早于报名截止与锁定）至当天 23:59</p></div>
                ${attendance
                  ? `<span class="badge ${attendance.status === 'PRESENT' ? 'badge-open' : 'badge-cancelled'}">${attendance.status === 'PRESENT' ? '已签到' : '已标记'}</span>`
                  : `<button class="btn btn-primary btn-sm" data-action="checkin" ${Y.checkInWindow(match).ok ? '' : 'disabled'}>${Y.checkInWindow(match).ok ? '签到' : '不在签到时间'}</button>`}
              </div>` : ''}
          <p class="muted small">报名截止：${Y.formatDateTime(match.signupDeadline)} · 锁定：${Y.formatDateTime(match.cancelLock)}</p>
        </section>
        <section class="card">
          <div class="card-head"><h2>报名名单</h2><span class="muted">${canShowList ? '正式球员/管理员可见' : '仅显示自己的状态'}</span>${Y.hasPermission('registration:remove:any') ? `<a class="link small" href="admin.html?section=registrations&match=${match.id}">去后台管理 →</a>` : ''}</div>
          ${canShowList
            ? `<div class="pool-title"><span>正式球员</span><span>${formalConfirmed.length} 确认 · ${formalWaitlist.length} 候补</span></div>
               ${formalConfirmed.map((reg) => registrationRow(reg)).join('') || '<div class="empty-inline">暂无正式球员报名</div>'}
               ${formalWaitlist.map((reg) => registrationRow(reg, true)).join('')}
               <div class="pool-title"><span>外挂球员</span><span>${guestConfirmed.length} 确认 · 不设候补</span></div>
               ${guestConfirmed.map((reg) => registrationRow(reg)).join('') || '<div class="empty-inline">暂无外挂球员报名</div>'}`
            : '<div class="empty-inline">报名名单仅正式球员和管理员可见。</div>'}
        </section>
        ${!['CANCELLED', 'POSTPONED'].includes(match.status) && (canShowList || registration) ? `<section class="card">
          <div class="card-head"><h2>考勤</h2><span class="muted">${canShowList ? '正式球员/管理员可见' : '仅显示本人'}</span></div>
          ${(canShowList ? [...formalConfirmed, ...guestConfirmed] : [registration]).map((reg) => {
            const player = Y.playerById(reg.playerId);
            const attendance = Y.attendanceOf(match, reg.playerId);
            const label = attendance
              ? (Y.ATTENDANCE_STATUS_META[attendance.status] || {}).label || attendance.status
              : '未记录';
            return `<div class="registration-row">${Y.avatar(player, 'sm')}<div class="registration-main"><strong>${esc(player?.name || '未知球员')}</strong><small>#${player?.jersey ?? '—'} · ${Y.positionLabel(player?.position)}</small></div><span class="badge ${attendance && attendance.status === 'PRESENT' ? 'badge-open' : attendance && attendance.status === 'ABSENT' ? 'badge-cancelled' : 'badge-muted'}">${label}</span></div>`;
          }).join('') || (tempPresent.length ? '' : '<div class="empty-inline">暂无考勤记录</div>')}
          ${tempPresent.map((item) => {
            const player = Y.playerById(item.playerId);
            return `<div class="registration-row">${Y.avatar(player, 'sm')}<div class="registration-main"><strong>${esc(player?.name || '未知球员')}</strong><small>#${player?.jersey ?? '—'} · ${Y.positionLabel(player?.position)}</small></div><span class="badge badge-postponed">临时到场</span></div>`;
          }).join('')}
        </section>` : ''}
      </div>`;
    }

    function registrationRow(reg, waitlist) {
      const player = Y.playerById(reg.playerId);
      const badge = Y.registrationBadgeMeta(match, reg);
      const inner = `${Y.avatar(player, 'sm')}
        <div class="registration-main"><strong>${esc(player?.name || '未知球员')}</strong><small>#${player?.jersey ?? '—'} · ${Y.positionLabel(player?.position)}</small></div>
        <span class="badge ${badge.cls}">${badge.label}</span>`;
      const href = playerDetailHref(reg.playerId);
      if (href) {
        return `<a class="registration-row registration-row--link" href="${href}" aria-label="${esc(player.name)} 的比赛数据">${inner}</a>`;
      }
      return `<div class="registration-row">${inner}</div>`;
    }

    function renderEvents() {
      const events = Y.activeEvents(match).slice().sort(Y.compareEvents);
      const goals = events.filter((event) => event.type === 'GOAL').length;
      const cards = events.filter((event) => event.type.includes('CARD')).length;
      const subs = events.filter((event) => event.type === 'SUBSTITUTION').length;
      const hasEventPermission = Y.hasPermission('event:create:own') || Y.hasPermission('event:edit:any');
      const eventOpen = Y.eventEntryOpen(match);
      const withinWindow = Y.hasPermission('event:edit:any') || Date.now() <= Y.eventEditWindowEndsAt(match);
      const canAdd = hasEventPermission && eventOpen && withinWindow;
      const eventDisabledReason = !eventOpen
        ? (['CANCELLED', 'POSTPONED'].includes(match.status) ? '已取消/已延期的比赛不可录入事件' : '仅进行中或已结束的比赛可录入事件')
        : (!withinWindow ? '已超过赛后 24 小时可编辑窗口' : '');
      const eventActionHidden = ['CANCELLED', 'POSTPONED'].includes(match.status);
      const addEventAction = eventActionHidden || !hasEventPermission ? '' : (canAdd
        ? '<button class="btn btn-primary btn-sm" data-action="add-event">录入事件</button>'
        : `<button class="btn btn-primary btn-sm" disabled title="${eventDisabledReason}">录入事件</button>`);
      const actions = `${addEventAction}${Y.canAccessAdmin() ? `<a class="btn btn-ghost btn-sm" href="admin.html?section=events&match=${match.id}">去管理后台</a>` : ''}`;
      return `<div class="events-tab">
        <section class="card">
          <div class="card-head"><h2>比赛事件</h2><span class="muted">${events.length} 条</span></div>
          <div class="stat-grid">
            <div><b>${goals}</b><span>进球</span></div>
            <div><b>${cards}</b><span>牌</span></div>
            <div><b>${subs}</b><span>换人</span></div>
          </div>
        </section>
        <section class="card">
          ${actions ? `<div class="event-actions">${actions}</div>` : ''}
          ${events.length ? Y.renderEventTimeline(match, events, {
            canDelete: () => !['CANCELLED', 'POSTPONED'].includes(match.status) && Y.hasPermission('event:delete:any'),
            canEdit: (event) => !['CANCELLED', 'POSTPONED'].includes(match.status) && Y.canEditEvent(match, event, Y.currentUser())
          }) : '<div class="empty-inline">还没有事件记录</div>'}
        </section>
      </div>`;
    }

    function renderLineup() {
      const sides = ['HOME', 'AWAY'];
      const side = sides.includes(lineupSide) ? lineupSide : Y.ourLineupSide(match);
      const lineup = (match.lineups || {})[side];
      const sideNames = Y.teamNames(match);
      const opponentLineup = Y.isOpponentLineup(match, side);
      return `<div class="card">
        <div class="card-head"><h2>阵容</h2>${Y.hasPermission('lineup:edit:any') ? `<a class="link" href="admin.html?section=lineup&match=${match.id}&side=${side}">去编辑 →</a>` : '<span class="muted">仅管理员可编辑</span>'}</div>
        <div class="chip-row">${sides.map((item) => `<button class="chip ${item === side ? 'active' : ''}" data-public-side="${item}">${item === 'HOME' ? sideNames.home : sideNames.away}</button>`).join('')}</div>
        ${lineup
          ? `<p class="muted">${Y.currentFormation(lineup).name} · ${opponentLineup ? '对手方仅记录阵型与占位槽位，不录入球员姓名' : `首发 ${Object.keys(lineup.starters || {}).length}/8`}</p>${Y.pitchHtml(lineup, opponentLineup ? {} : Y.playerMap(), false, opponentLineup ? null : playerDetailHref)}${opponentLineup ? '' : `<div class="bench"><strong>替补</strong>${(lineup.bench || []).map((id) => playerChip(Y.playerById(id), playerDetailHref)).join('') || '<span class="muted">暂无替补</span>'}</div>`}`
          : '<div class="empty-inline">尚未排阵容</div>'}
      </div>`;
    }

    function renderGrouping() {
      if (!Y.INTERNAL_TYPES.includes(match.type)) {
        return `<div class="empty-state card"><h2>仅队内赛/训练赛支持分组</h2><p>对外比赛只有主队我方阵容，客队仅记录阵型。</p></div>`;
      }
      const grouping = match.grouping;
      const summary = grouping ? Y.groupingSummary(match, grouping) : null;
      const rosterDiff = summary ? summary.rosterDiff : { changed: false, addedIds: [], removedIds: [] };
      const warnings = grouping ? Y.combinedWarnings(grouping, summary) : [];
      const nameOf = (id) => Y.playerById(id)?.name || `#${id}`;
      return `<div class="card">
        <div class="card-head"><h2>队内分组</h2>${Y.hasPermission('grouping:generate:any') ? `<a class="link" href="admin.html?section=grouping&match=${match.id}">去生成/调整 →</a>` : '<span class="muted">管理员生成，球员只读</span>'}</div>
        ${grouping
          ? `${rosterDiff.changed ? `<div class="banner banner-warn">名单已变化，建议重新生成。新增：${rosterDiff.addedIds.map(nameOf).join('、') || '无'}；移除：${rosterDiff.removedIds.map(nameOf).join('、') || '无'}。</div>` : ''}
             ${warnings.length ? `<div class="banner banner-warn">${warnings.map(esc).join('；')}</div>` : ''}
             <div class="group-grid">${['A', 'B'].map((team) => groupColumn(team, grouping[team] || [], summary, grouping)).join('')}</div>
             <p class="muted small">策略 ${Y.groupingStrategyLabel(grouping.strategy)} · 总分差 ${summary.diff.toFixed(2)}${grouping.savedAt ? ` · 保存于 ${Y.formatDateTime(grouping.savedAt)}` : ''}${grouping.snapshot ? ' · 已保存快照' : ''}</p>`
          : '<div class="empty-inline">尚未生成分组</div>'}
      </div>`;
    }

    function groupColumn(team, ids, summary, grouping) {
      const players = ids.map((id) => Y.playerById(id)).filter(Boolean);
      const captainId = grouping.captains && grouping.captains[team] != null
        ? Number(grouping.captains[team])
        : null;
      const total = team === 'A' ? summary.totalA : summary.totalB;
      const pos = team === 'A' ? summary.posA : summary.posB;
      const posText = Y.GROUP_POSITIONS
        .map((key) => `${Y.positionLabel(key)} ${pos[key] || 0}`).join(' · ');
      const teamName = Y.groupingTeamName(match, team);
      const metaOf = (player) => {
        const score = grouping.scores && grouping.scores[player.id];
        return score && score.final != null
          ? `${Y.stars(Number(score.final))} ${Number(score.final).toFixed(2)}`
          : '—';
      };
      return `<div class="group-column"><div class="group-head"><strong>${teamName}</strong><span>${players.length} 人 · 总分 ${total.toFixed(2)}</span><small>${posText}</small></div>${players.map((player) => playerChipHtml(player, `${Y.avatar(player, 'xs')}<span>${esc(player.name)} #${player.jersey ?? '—'} · ${Y.positionLabel(player.position)}</span>${captainId === Number(player.id) ? '<span class="badge badge-open">队长</span>' : ''}<small>${metaOf(player)}</small>`, playerDetailHref)).join('')}</div>`;
    }

    function playerChipHtml(player, inner, playerHref) {
      if (!player) return '';
      const href = playerHref ? playerHref(player.id) : null;
      return href
        ? `<a class="player-chip" href="${href}" aria-label="${esc(player.name)} 的比赛数据">${inner}</a>`
        : `<span class="player-chip">${inner}</span>`;
    }

    function playerChip(player, playerHref) {
      return playerChipHtml(player, `${Y.avatar(player, 'xs')}<span>${esc(player.name)}</span><small>#${player.jersey}</small>`, playerHref);
    }

    function localDateTimeValue(date) {
      const value = new Date(date);
      const pad = (number) => String(number).padStart(2, '0');
      return `${value.getFullYear()}-${pad(value.getMonth() + 1)}-${pad(value.getDate())}T${pad(value.getHours())}:${pad(value.getMinutes())}`;
    }

    function openCCancelModal() {
      const body = `<form id="c-cancel-form" class="form-grid">
        <label class="full">取消原因<textarea class="input" name="reason" rows="3" required placeholder="例如：场地临时关闭"></textarea></label>
        <p class="muted small full">取消后报名记录保留但作废，不计考勤。</p>
      </form>`;
      const modal = Y.openModal('取消比赛', body, '<button class="btn btn-danger" id="c-cancel-submit">确认取消</button><button class="btn btn-ghost" data-close-modal>取消</button>');
      modal.querySelector('#c-cancel-submit').addEventListener('click', () => {
        const form = modal.querySelector('#c-cancel-form');
        if (!form.reportValidity()) return;
        const reason = String(new FormData(form).get('reason') || '').trim();
        if (!reason) { Y.toast('请填写取消原因'); return; }
        const result = Y.cancelMatch(match, reason, Y.currentUser().name);
        if (!result.ok) { Y.toast(result.message); return; }
        Y.closeModal();
        Y.toast('比赛已取消');
        render();
      });
    }

    function openCPostponeModal() {
      const defaultStart = new Date(Math.max(Date.now() + 24 * 60 * 60 * 1000, new Date(match.start).getTime()));
      defaultStart.setHours(20, 0, 0, 0);
      const defaultEnd = new Date(defaultStart.getTime() + 2 * 60 * 60 * 1000);
      const body = `<form id="c-postpone-form" class="form-grid">
        <label>新开始时间<input class="input" type="datetime-local" name="start" value="${localDateTimeValue(defaultStart)}" required></label>
        <label>新结束时间<input class="input" type="datetime-local" name="end" value="${localDateTimeValue(defaultEnd)}" required></label>
        <p class="muted small full">报名记录保留；延期后状态为“已延期”，需在后台重新排期回报名中。</p>
      </form>`;
      const modal = Y.openModal('延期比赛', body, '<button class="btn btn-primary" id="c-postpone-submit">确认延期</button><button class="btn btn-ghost" data-close-modal>取消</button>');
      modal.querySelector('#c-postpone-submit').addEventListener('click', () => {
        const form = modal.querySelector('#c-postpone-form');
        if (!form.reportValidity()) return;
        const data = new FormData(form);
        const start = new Date(data.get('start'));
        const end = new Date(data.get('end'));
        if (start.getHours() * 60 + start.getMinutes() <= 1 * 60) { Y.toast('开赛时间必须晚于当天 01:00'); return; }
        if (!(start < end)) { Y.toast('结束时间必须晚于开始时间'); return; }
        const hours = (end - start) / (60 * 60 * 1000);
        if (hours < 2 || hours > 4) { Y.toast('开始时间与结束时间相差必须为 2–4 小时'); return; }
        const deadlines = Y.defaultDeadlines(start, Y.state.settings);
        const result = Y.postponeMatch(match, {
          start: start.toISOString(), end: end.toISOString(),
          signupDeadline: deadlines.signupDeadline, cancelLock: deadlines.cancelLock
        }, Y.currentUser().name);
        if (!result.ok) { Y.toast(result.message); return; }
        Y.closeModal();
        Y.toast('比赛已延期');
        render();
      });
    }

    function bind() {
      $$('[data-tab]', host).forEach((button) => {
        button.addEventListener('click', () => {
          tab = button.dataset.tab;
          render();
        });
      });
      $$('[data-public-side]', host).forEach((button) => {
        button.addEventListener('click', () => {
          lineupSide = button.dataset.publicSide;
          render();
        });
      });
      const cStatus = $('[data-action="c-status"]', host);
      if (cStatus) {
        cStatus.addEventListener('change', () => {
          const nextStatus = cStatus.value;
          cStatus.value = match.status;
          if (nextStatus === 'POSTPONED') { openCPostponeModal(); return; }
          if (nextStatus === 'CANCELLED') { openCCancelModal(); return; }
          const result = Y.setMatchStatus(match, nextStatus, Y.currentUser().name, { manual: true });
          Y.toast(result.ok ? '比赛状态已更新' : result.message);
          render();
        });
      }
      const inviteTeammate = $('[data-action="invite-teammate"]', host);
      if (inviteTeammate) {
        inviteTeammate.addEventListener('click', async () => {
          if (!Y.hasPermission('invite:create:match')) { Y.toast('没有创建比赛邀请的权限'); return; }
          const invite = {
            id: 'inv' + Date.now(),
            type: 'MATCH',
            matchId: match.id,
            inviter: Y.currentUser().name,
            expiresAt: new Date(Date.now() + 7 * 24 * 60 * 60 * 1000).toISOString(),
            maxUses: null,
            usedCount: 0,
            status: 'ACTIVE',
            token: Math.random().toString(36).slice(2) + Date.now().toString(36),
            createdAt: new Date().toISOString()
          };
          if (!Array.isArray(Y.state.invites)) Y.state.invites = [];
          Y.state.invites.push(invite);
          Y.save();
          Y.addAudit(Y.currentUser().name, '创建比赛邀请', `${match.title} / ${invite.id}`);
          const url = `invite.html?token=${encodeURIComponent(invite.token)}`;
          try { await navigator.clipboard.writeText(url); Y.toast('比赛邀请链接已复制'); }
          catch { Y.toast(url); }
        });
      }
      const signup = $('[data-action="signup"]', host);
      if (signup) {
        signup.addEventListener('click', () => {
          const result = Y.signup(match);
          Y.toast(result.ok ? (result.status === 'CONFIRMED' ? '报名成功' : '名额已满，已进入候补') : result.message);
          if (result.ok) render();
        });
      }
      const cancel = $('[data-action="cancel"]', host);
      if (cancel) {
        cancel.addEventListener('click', () => {
          const result = Y.cancelSignup(match, Y.currentUser().id);
          Y.toast(result.ok ? '已取消报名' : result.message);
          if (result.ok) render();
        });
      }
      const checkin = $('[data-action="checkin"]', host);
      if (checkin) {
        checkin.addEventListener('click', () => {
          const result = Y.checkIn(match, Y.currentUser().id);
          Y.toast(result.ok ? '签到成功' : result.message);
          if (result.ok) render();
        });
      }
      const addEvent = $('[data-action="add-event"]', host);
      if (addEvent) {
        addEvent.addEventListener('click', () => Y.openEventModal(match, null, { onSaved: render }));
      }
      $$('[data-edit-event]', host).forEach((button) => {
        button.addEventListener('click', () => {
          const event = Y.activeEvents(match).find((item) => item.id === button.dataset.editEvent);
          if (!event) return;
          if (!Y.canEditEvent(match, event, Y.currentUser())) {
            Y.toast('没有权限修改该事件或已超过可编辑时间');
            return;
          }
          Y.openEventModal(match, event, { onSaved: render });
        });
      });
      $$('[data-delete-event]', host).forEach((button) => {
        button.addEventListener('click', () => {
          if (!window.confirm('确认删除这条事件？')) return;
          const result = Y.deleteEvent(match, button.dataset.deleteEvent, Y.currentUser().name);
          Y.toast(result.ok ? '事件已删除' : result.message);
          if (result.ok) render();
        });
      });
    }

render();
  }

  function initTeam() {
    const host = $('#team-content');
    if (!host) return;
    const formal = Y.state.players.filter((player) => player.type === 'PLAYER' && player.status === 'ACTIVE');
    const positionOrder = ['FORWARD', 'MIDFIELDER', 'DEFENDER', 'GOALKEEPER'];
    const currentSeason = Y.currentSeason();
    const requested = new URLSearchParams(location.search).get('season') || '';
    let season = /^\d{4}$/.test(requested) ? requested : currentSeason;

    function seasonOptions() {
      const seasons = new Set([currentSeason, season]);
      (Y.state.teamSeasons || []).forEach((item) => {
        if (/^\d{4}$/.test(item)) seasons.add(item);
      });
      (Y.state.matches || []).forEach((match) => {
        seasons.add(Y.seasonKeyOf(match));
      });
      return Array.from(seasons).sort().reverse();
    }

    function statsFor(player) {
      const row = ((Y.state.teamSeasonStats || {})[season] || {})[player.id];
      if (row) return row;
      if (season === currentSeason) {
        return { appearances: player.appearances, goals: player.goals, assists: player.assists };
      }
      return { appearances: 0, goals: 0, assists: 0 };
    }

    // 与 C18/MP20 列表一致：所选赛季本人 CONFIRMED 且已结束的报名场次数。
    function matchCountFor(player, selectedSeason) {
      return (Y.state.matches || []).filter(
        (match) =>
          match.status === 'FINISHED' &&
          Y.seasonKeyOf(match) === selectedSeason &&
          (match.registrations || []).some(
            (registration) =>
              registration.playerId === player.id && registration.status === 'CONFIRMED'
          )
      ).length;
    }

    function syncUrl() {
      const url = new URL(location.href);
      if (season === currentSeason) url.searchParams.delete('season');
      else url.searchParams.set('season', season);
      history.replaceState(null, '', url);
    }

    function render() {
      const groups = positionOrder.map((position) => ({
        position,
        label: Y.positionLabel(position),
        players: formal
          .filter((player) => player.position === position)
          .sort((a, b) => matchCountFor(b, season) - matchCountFor(a, season) || (Number(a.jersey) || 0) - (Number(b.jersey) || 0))
      })).filter((group) => group.players.length);
      host.innerHTML = `<div class="container section">
        <div class="page-head">
          <div><span class="eyebrow">SQUAD</span><h1>球队</h1><p class="muted">${formal.length} 名正式球员 · 按位置分组 · 组内${season}赛季出场（列表场次数）降序 → 号码升序</p></div>
          <div class="team-season">
            <label class="muted small" for="team-season">赛季</label>
            <select id="team-season" aria-label="赛季">${seasonOptions().map((item) => `<option value="${item}"${item === season ? ' selected' : ''}>${item}</option>`).join('')}</select>
            <span class="badge badge-open">${season} 赛季数据 · 最多延迟 1 分钟</span>
          </div>
        </div>
        ${groups.length ? groups.map((group) => `<section class="team-position">
            <div class="section-head"><div><h2>${group.label}</h2><p class="muted">${group.players.length} 人</p></div></div>
            <div class="player-grid">${group.players.map((player) => playerCard(player, statsFor(player), season)).join('')}</div>
          </section>`).join('') : '<div class="empty-state"><p>暂无正式球员</p></div>'}
        <p class="muted small">公开字段：姓名、号码、位置、地区、头像、星级；手机号、考勤、账本、战术不公开。外挂球员默认不进入球队页。</p>
      </div>`;
      const select = $('#team-season', host);
      if (select) {
        select.addEventListener('change', () => {
          season = select.value;
          syncUrl();
          render();
        });
      }
    }

    render();
  }

  function playerCard(player, stats, season) {
    const row = stats || player;
    return `<a class="player-card" href="player.html?id=${player.id}&season=${encodeURIComponent(season)}" aria-label="${esc(player.name)} 的比赛数据">
      <div class="player-card-top">${Y.avatar(player, 'md')}<span class="jersey">#${player.jersey}</span></div>
      <h3>${esc(player.name)}</h3>
      <p class="muted">${esc(player.region || '—')} · ${Y.positionLabel(player.position)}</p>
      ${player.remark ? `<p class="muted small">${esc(player.remark)}</p>` : ''}
      <div class="player-stars">${Y.stars(player.skill)}</div>
      <div class="player-stats">
        <span><b>${matchCountFor(player, season)}</b><small>出场</small></span>
        <span><b>${Number(row.goals) || 0}</b><small>进球</small></span>
        <span><b>${Number(row.assists) || 0}</b><small>助攻</small></span>
      </div>
    </a>`;
  }

  function initLeaderboard() {
    const host = $('#leaderboard-content');
    if (!host) return;
    const formal = Y.state.players.filter((player) => player.type === 'PLAYER' && player.status === 'ACTIVE');
    const currentSeason = Y.currentSeason();
    const params = new URLSearchParams(location.search);
    const requested = params.get('season') || '';
    let season = /^\d{4}$/.test(requested) ? requested : currentSeason;
    const boards = [
      { key: 'appearances', label: '出场', main: (e) => e.appearances, secondary: (e) => e.goals, value: (e) => `${e.appearances}`, eligible: () => true },
      { key: 'goals', label: '进球', main: (e) => e.goals, secondary: (e) => e.assists, value: (e) => `${e.goals}`, eligible: () => true },
      { key: 'assists', label: '助攻', main: (e) => e.assists, secondary: (e) => e.goals, value: (e) => `${e.assists}`, eligible: () => true },
      { key: 'goalsPerMatch', label: '场均进球', main: (e) => (e.appearances ? e.goals / e.appearances : -1), secondary: (e) => e.goals, value: (e) => (e.appearances ? (e.goals / e.appearances).toFixed(2) : '0.00'), eligible: (e) => e.appearances > 0 },
      { key: 'assistsPerMatch', label: '场均助攻', main: (e) => (e.appearances ? e.assists / e.appearances : -1), secondary: (e) => e.assists, value: (e) => (e.appearances ? (e.assists / e.appearances).toFixed(2) : '0.00'), eligible: (e) => e.appearances > 0 },
      { key: 'winRate', label: '胜率', main: (e) => (e.internalAppearances ? e.internalWins / e.internalAppearances : -1), secondary: (e) => e.internalWins, value: (e) => (e.internalAppearances ? `${((e.internalWins / e.internalAppearances) * 100).toFixed(1)}%` : '—'), eligible: (e) => e.internalAppearances > 0 },
      { key: 'ownGoals', label: '乌龙', main: (e) => e.ownGoals, secondary: (e) => e.appearances, value: (e) => `${e.ownGoals}`, eligible: () => true }
    ];
    let boardKey = boards.some((item) => item.key === params.get('board')) ? params.get('board') : 'appearances';

    function seasonOptions() {
      const seasons = new Set([currentSeason, season]);
      (Y.state.matches || []).forEach((match) => {
        seasons.add(Y.seasonKeyOf(match));
      });
      return Array.from(seasons).sort().reverse();
    }

    function statsForSeason(player, seasonKey) {
      const row = ((Y.state.teamSeasonStats || {})[seasonKey] || {})[player.id];
      const base = row || (seasonKey === currentSeason
        ? { appearances: player.appearances, goals: player.goals, assists: player.assists }
        : { appearances: 0, goals: 0, assists: 0 });
      const appearances = Number(base.appearances) || 0;
      const internalAppearances = Math.round(appearances * 0.6);
      const rate = Math.min(0.85, Math.max(0.2, (Number(player.skill) || 3) / 6));
      return {
        appearances,
        goals: Number(base.goals) || 0,
        assists: Number(base.assists) || 0,
        ownGoals: player.id % 4 === 0 ? 1 : 0,
        internalAppearances,
        internalWins: Math.round(internalAppearances * rate)
      };
    }

    function statsFor(player) {
      const selected = statsForSeason(player, season);
      const current = statsForSeason(player, currentSeason);
      const history = historyFor(player);
      const career = {
        appearances: history.appearances + current.appearances,
        goals: history.goals + current.goals,
        assists: history.assists + current.assists,
        ownGoals: history.ownGoals + current.ownGoals,
        internalAppearances: history.internalAppearances + current.internalAppearances,
        internalWins: history.internalWins + current.internalWins
      };
      return {
        player,
        ...selected,
        career,
        history
      };
    }

    function historyFor(player) {
      const store = Y.state.teamSeasonStats || {};
      const totals = {
        appearances: 0,
        goals: 0,
        assists: 0,
        ownGoals: 0,
        internalAppearances: 0,
        internalWins: 0
      };
      Object.keys(store)
        .filter((item) => /^\d{4}$/.test(item) && Number(item) < Number(currentSeason))
        .forEach((item) => {
          if (!store[item][player.id]) return;
          const stats = statsForSeason(player, item);
          totals.appearances += stats.appearances;
          totals.goals += stats.goals;
          totals.assists += stats.assists;
          totals.ownGoals += stats.ownGoals;
          totals.internalAppearances += stats.internalAppearances;
          totals.internalWins += stats.internalWins;
        });
      return totals;
    }


    function ranked(board) {
      const sorted = formal.map(statsFor).filter(board.eligible).sort((a, b) =>
        board.main(b) - board.main(a)
        || board.secondary(b) - board.secondary(a)
        || (Number(a.player.jersey) || 999) - (Number(b.player.jersey) || 999)
        || a.player.id - b.player.id);
      let prev = null;
      let prevRank = 0;
      return sorted.map((entry, index) => {
        const value = board.main(entry);
        const rank = prev !== null && value === prev ? prevRank : index + 1;
        prev = value;
        prevRank = rank;
        return { entry, rank };
      });
    }

    function syncUrl() {
      const url = new URL(location.href);
      url.searchParams.delete('scope');
      if (season === currentSeason) url.searchParams.delete('season');
      else url.searchParams.set('season', season);
      if (boardKey === 'appearances') url.searchParams.delete('board');
      else url.searchParams.set('board', boardKey);
      history.replaceState(null, '', url);
    }

    function render() {
      const board = boards.find((item) => item.key === boardKey);
      const rows = ranked(board);
      const mainHeader = season === currentSeason ? '当前赛季' : `${season} 赛季`;
      host.innerHTML = `<div class="container section">
        <div class="page-head">
          <div><span class="eyebrow">LEADERBOARD</span><h1>排行榜</h1><p class="muted">${formal.length} 名正式球员 · ${season} 赛季 · 最多延迟 1 分钟 · 点击球员姓名查看个人比赛数据</p></div>
          <div class="team-season">
            <label class="muted small" for="leaderboard-season">赛季</label>
            <select id="leaderboard-season" aria-label="赛季筛选">
              ${seasonOptions().map((item) => `<option value="${item}"${item === season ? ' selected' : ''}>${item}</option>`).join('')}
            </select>
            <a class="link" href="team.html?season=${season}">← 返回球队</a>
          </div>
        </div>
        <div class="tabs">${boards.map((item) => `<button class="tab${item.key === boardKey ? ' active' : ''}" data-board="${item.key}">${item.label}</button>`).join('')}</div>
        ${rows.length ? `<div class="table-wrap"><table class="data-table">
          <thead><tr><th aria-hidden="true"></th><th>球员</th><th>${mainHeader}</th><th>历史累计</th><th>生涯累计</th></tr></thead>
          <tbody>${rows.map(({ entry, rank }) => `<tr>
            <td>${rank}</td>
            <td><a class="link" href="player.html?id=${entry.player.id}&season=${encodeURIComponent(season)}">${esc(entry.player.name)}</a></td>
            <td><b>${board.value(entry)}</b></td>
            <td><b>${board.value(entry.history)}</b></td>
            <td><b>${board.value(entry.career)}</b></td>
          </tr>`).join('')}</tbody>
        </table></div>` : '<div class="empty-state"><p>当前窗口暂无符合条件的球员</p></div>'}
        <div class="muted small">
          <p><b>注：</b></p>
          <p>出场为已结束比赛的确认报名场次（临时到场与缺勤不计），不含取消比赛；乌龙单列且不抵进球。胜率只统计队内赛，且仅统计本人确认报名、有分组归属的场次；并列采用标准竞赛排名（1、1、3）。</p>
          <p>生涯累计汇总当前赛季与历史累计（不晚于当前自然年，未来赛季不计），历史累计只汇总早于当前年份的赛季（不含当前赛季）；两者固定不随所选赛季与榜单变化。原型数据为演示值。</p>
        </div>
      </div>`;
      $$('[data-board]', host).forEach((button) => {
        button.addEventListener('click', () => {
          boardKey = button.dataset.board;
          syncUrl();
          render();
        });
      });
      const select = $('#leaderboard-season', host);
      if (select) {
        select.addEventListener('change', () => {
          if (!select.value) return;
          season = select.value;
          syncUrl();
          render();
        });
      }
    }

    render();
  }

  function initInvite() {
    const host = $('#invite-content');
    if (!host) return;
    const token = new URLSearchParams(location.search).get('token') || '';
    const invite = (Y.state.invites || []).find((item) => item.token === token);
    const activityTypeLabels = { DINNER: '聚餐', ANNUAL_MEETING: '年会', OTHER: '其他' };
    const revoked = Boolean(invite && invite.status === 'REVOKED');
    const expired = Boolean(
      invite
      && !revoked
      && (invite.status === 'EXPIRED' || new Date(invite.expiresAt).getTime() < Date.now()),
    );
    const exhausted = Boolean(
      invite && invite.maxUses != null && Number(invite.usedCount) >= Number(invite.maxUses),
    );
    const invalid = !invite || invite.status !== 'ACTIVE' || expired || exhausted;
    if (invalid) {
      const isMatch = Boolean(invite && invite.type === 'MATCH');
      const isActivity = Boolean(invite && invite.type === 'ACTIVITY');
      const match = isMatch && invite.matchId ? Y.matchById(invite.matchId) : null;
      const activity = isActivity ? invite.activity : null;
      const reason = expired
        ? '该邀请已过期'
        : revoked
          ? '该邀请已被撤销'
          : exhausted
            ? '该邀请的使用次数已用完'
            : '该邀请已失效';
      const title = isActivity && activity ? activity.title : (isMatch && match ? match.title : '云河FC');
      const kind = isActivity ? '活动邀请' : (isMatch ? '比赛邀请' : (invite && invite.type === 'TEAM' ? '入队邀请' : '邀请'));
      const kindTone = isActivity ? 'activity' : (isMatch ? 'external' : (invite && invite.type === 'TEAM' ? 'internal' : 'muted'));
      const when = isActivity && activity
        ? `${Y.formatMatchDay(activity.startAt)} ${Y.formatTime(activity.startAt)}–${Y.formatTime(activity.endAt)}`
        : (isMatch && match
          ? `${Y.formatMatchDay(match.start)} ${Y.formatTime(match.start)}–${Y.formatTime(match.end)}`
          : '');
      const season = isActivity && activity
        ? (activityTypeLabels[activity.type] || '')
        : (isMatch && match ? (Y.matchOrdinalLabel(match) || '') : '');
      const where = isActivity && activity ? esc(activity.location) : (isMatch && match ? esc(match.venue) : '');
      const meta = invite
        ? `邀请人 ${esc(invite.inviter || '未知')} · 有效期至 ${Y.formatDateTime(invite.expiresAt)}`
        : '';
      host.innerHTML = `<section class="container section invite-landing">
        <article class="invalid-ticket">
          <header class="invalid-ticket__hero">
            <div class="invalid-ticket__top">
              <span class="invalid-ticket__kind invalid-ticket__kind--${kindTone}">${kind}</span>
            </div>
            <h2 class="invalid-ticket__title">${esc(title)}</h2>
            ${when ? `<p class="invalid-ticket__when">${when}</p>` : ''}
            ${season ? `<p class="invalid-ticket__season">${season}</p>` : ''}
            ${where ? `<p class="invalid-ticket__venue">${where}</p>` : ''}
          </header>
          <div class="invalid-ticket__stub">
            <p class="invalid-ticket__reason">${reason}</p>
            ${meta ? `<p class="invalid-ticket__meta">${meta}</p>` : ''}
            <div class="invalid-ticket__actions"><a class="btn btn-primary" href="index.html">返回首页</a></div>
          </div>
        </article>
      </section>`;
      return;
    }
    const user = Y.currentUser();
    const match = invite.matchId ? Y.matchById(invite.matchId) : null;
    const isActivity = invite.type === 'ACTIVITY';
    const activity = isActivity ? invite.activity : null;
    const isMember = user.id && user.type === 'PLAYER' && user.status === 'ACTIVE';
    const action = invite.type === 'TEAM'
      ? (isMember
        ? '<a class="btn btn-primary" href="index.html">已是成员，返回首页</a>'
        : `<button class="btn btn-primary" data-accept-invite${user.id ? '' : ' data-need-login'}>${user.id ? '接受邀请' : '登录后接受邀请'}</button>`)
      : (isActivity
        ? (activity
          ? `<a class="btn btn-primary" href="activity.html?id=${invite.activityId}">查看活动</a>`
          : '<span class="muted">活动信息暂不可用</span>')
        : (match
          ? `<a class="btn btn-primary" href="match.html?id=${match.id}">查看比赛并报名</a>`
          : '<span class="muted">关联比赛不存在</span>'));
    host.innerHTML = `<section class="container section invite-landing">
      <div class="card">
        <span class="badge badge-type">${invite.type === 'TEAM' ? '入队邀请' : (isActivity ? '活动邀请' : '比赛邀请')}</span>
        <h1>${invite.type === 'TEAM' ? '加入云河FC' : (isActivity ? '云河FC 活动邀请' : '云河FC 比赛邀请')}</h1>
        ${invite.type === 'TEAM'
          ? `<p class="muted">邀请人：${esc(invite.inviter || '—')} · 有效期至 ${Y.formatDateTime(invite.expiresAt)}</p>
            <p>接受后将直接加入球队（免审核）。已有账号也可使用此链接完成入队。</p>`
          : (isActivity
            ? (activity
              ? `<p>${esc(activity.title)}</p>
                <div class="invite-hero">
                  <p class="invite-hero__date">📅 ${Y.formatDateTime(activity.startAt)}</p>
                  <p class="invite-hero__time">🕐 ${Y.formatTime(activity.startAt)}–${Y.formatTime(activity.endAt)}</p>
                </div>
                <div class="invite-facts">
                  <div class="invite-fact"><span>🎉 活动类型</span><strong>${activityTypeLabels[activity.type] || '—'}</strong></div>
                  <div class="invite-fact"><span>⏰ 报名截止</span><strong>${Y.formatDateTime(activity.signupDeadline)}</strong></div>
                  <div class="invite-fact"><span>📍 地点</span><strong>${esc(activity.location)}</strong></div>
                  <div class="invite-fact"><span>🎫 人数</span><strong>${Number(activity.signupCount) || 0} / ${Number(activity.capacity) || 0}</strong></div>
                  <div class="invite-fact"><span>🤝 邀请人</span><strong>${esc(invite.inviter || '—')}</strong></div>
                  <div class="invite-fact"><span>⏳ 有效期至</span><strong>${Y.formatDateTime(invite.expiresAt)}</strong></div>
                </div>`
              : '')
            : (match
              ? `<p>${esc(match.title)}</p>
                <div class="invite-hero">
                  <p class="invite-hero__date">📅 ${Y.formatMatchDay(match.start)}</p>
                  <p class="invite-hero__time">🕐 ${Y.formatTime(match.start)}–${Y.formatTime(match.end)}</p>
                </div>
                <div class="invite-facts">
                  <div class="invite-fact"><span>⏰ 报名截止</span><strong>${Y.formatDateTime(match.signupDeadline)}</strong></div>
                  <div class="invite-fact"><span>🔒 报名锁定</span><strong>${Y.formatDateTime(match.cancelLock)}</strong></div>
                  <div class="invite-fact"><span>⚽ 赛季场次</span><strong>${Y.matchOrdinalLabel(match) || '—'}</strong></div>
                  <div class="invite-fact"><span>📍 场地</span><strong>${esc(match.venue)}</strong></div>
                  <div class="invite-fact"><span>🎫 名额</span><strong>${Y.confirmed(match, 'PLAYER').length} / ${Number(match.capacity) || 0}</strong></div>
                  <div class="invite-fact"><span>🤝 邀请人</span><strong>${esc(invite.inviter || '—')}</strong></div>
                  <div class="invite-fact"><span>⏳ 有效期至</span><strong>${Y.formatDateTime(invite.expiresAt)}</strong></div>
                </div>
                <p class="muted">比赛邀请只引导报名，不改变账号状态。</p>`
              : ''))}
        <div class="hero-actions">${action}</div>
      </div>
    </section>`;
    const accept = $('[data-accept-invite]', host);
    if (accept) accept.addEventListener('click', () => {
      if (!user.id) {
        location.href = 'login.html?redirect=' + encodeURIComponent(`invite.html?token=${encodeURIComponent(token)}`);
        return;
      }
      if (user.status === 'DISABLED') { Y.toast('注销账号不能接受邀请'); return; }
      user.status = 'ACTIVE';
      user.type = 'PLAYER';
      user.roles = (user.roles || []).filter((code) => code !== 'GUEST');
      if (!user.roles.includes('PLAYER')) user.roles.push('PLAYER');
      invite.usedCount = Number(invite.usedCount || 0) + 1;
      Y.save();
      Y.addAudit(user.name, '接受入队邀请', invite.id);
      Y.notify(user.id, '已加入球队', '你已通过邀请加入云河FC。');
      Y.toast('已加入球队');
      location.href = 'index.html';
    });
  }

  function initLogin() {
    const host = $('#login-content');
    if (!host) return;
    let mode = 'login';
    const requestedRedirect = new URLSearchParams(location.search).get('redirect') || 'profile.html';
    const redirect = /^[A-Za-z0-9._-]+\.html(?:\?[A-Za-z0-9._=&%-]*)?$/.test(requestedRedirect) ? requestedRedirect : 'profile.html';
    const demos = Y.DATA.demoUsers
      .filter((item) => item.id > 0)
      .map((item) => ({ id: item.id, label: item.label, desc: Y.roleLabel(item.role) }));

    function render() {
      host.innerHTML = `<div class="auth-shell">
        <div class="auth-card card">
          <div class="auth-head"><span class="brand-mark"><img src="assets/logo.png" alt="云河FC"></span><div><h1>云河FC</h1><p class="muted">登录或注册球队账号</p></div></div>
          <div class="tabs auth-tabs">
            <button class="tab ${mode === 'login' ? 'active' : ''}" data-mode="login">登录</button>
            <button class="tab ${mode === 'register' ? 'active' : ''}" data-mode="register">注册</button>
          </div>
          ${mode === 'login' ? loginForm() : registerForm()}
          <div class="demo-accounts">
            <p class="muted small">快速体验（不需要密码）</p>
            <div class="demo-grid">${demos.map((item) => `<button class="demo-account" data-demo-id="${item.id}"><strong>${item.label}</strong><small>${item.desc}</small></button>`).join('')}</div>
          </div>
          <p class="form-note">原型演示：验证码固定 123456，不会发送真实短信。</p>
        </div>
      </div>`;
      bind();
    }

    function loginForm() {
      return `<form class="form-stack" data-login-form>
        <label>手机号<input class="input" name="phone" placeholder="演示账号：13800000000" autocomplete="tel"></label>
        <label>密码<input class="input" type="password" name="password" placeholder="任意密码" autocomplete="current-password"></label>
        <button class="btn btn-primary btn-block" type="submit">登录</button>
      </form>`;
    }

    function registerForm() {
      return `<form class="form-stack" data-register-form>
        <label>手机号<input class="input" name="phone" placeholder="请输入手机号" autocomplete="tel"></label>
        <label>验证码<div class="input-row"><input class="input" name="code" placeholder="123456"><button type="button" class="btn btn-ghost btn-sm" data-send-code>发送验证码</button></div></label>
        <label>密码<input class="input" type="password" name="password" placeholder="8–64 位，含字母和数字"></label>
        <label>姓名<input class="input" name="name" placeholder="例如 陈子昂"></label>
        <label>第一位置<select class="input" name="position"><option value="MIDFIELDER">中场</option><option value="FORWARD">前锋</option><option value="DEFENDER">后卫</option><option value="GOALKEEPER">门将</option></select></label>
        <button class="btn btn-primary btn-block" type="submit">注册并进入</button>
        <p class="muted small">自助注册会进入待审核状态；邀请链接注册可免审（原型不展开）。</p>
      </form>`;
    }

    function bind() {
      $$('[data-mode]', host).forEach((button) => {
        button.addEventListener('click', () => {
          mode = button.dataset.mode;
          render();
        });
      });
      $$('[data-demo-id]', host).forEach((button) => {
        button.addEventListener('click', () => {
          Y.setUser(Number(button.dataset.demoId), redirect);
        });
      });
      const loginFormElement = $('[data-login-form]', host);
      if (loginFormElement) {
        loginFormElement.addEventListener('submit', (event) => {
          event.preventDefault();
          const data = new FormData(loginFormElement);
          const phone = String(data.get('phone') || '').trim();
          const matched = Object.entries(Y.DEMO_PHONES).find(([, value]) => value === phone);
          if (matched) {
            Y.setUser(Number(matched[0]), redirect);
            return;
          }
          const registered = Y.state.players.find((player) => player.phone === phone);
          if (registered) {
            Y.setUser(registered.id, redirect);
            return;
          }
          Y.toast('账号不存在，请用下方快速体验或注册');
        });
      }
      const registerFormElement = $('[data-register-form]', host);
      if (registerFormElement) {
        registerFormElement.addEventListener('submit', (event) => {
          event.preventDefault();
          const data = new FormData(registerFormElement);
          const phone = String(data.get('phone') || '').trim();
          const code = String(data.get('code') || '').trim();
          const password = String(data.get('password') || '');
          const name = String(data.get('name') || '').trim();
          if (!/^1[3-9]\d{9}$/.test(phone)) {
            Y.toast('请输入正确的手机号');
            return;
          }
          if (code !== '123456') {
            Y.toast('验证码错误（演示验证码 123456）');
            return;
          }
          if (password.length < 8 || password.length > 64 || !/[A-Za-z]/.test(password) || !/\d/.test(password)) {
            Y.toast('密码需为 8–64 位，且包含字母和数字');
            return;
          }
          const existing = Y.state.players.find((player) => player.phone === phone);
          if (Object.values(Y.DEMO_PHONES).includes(phone) || (existing && existing.status !== 'DISABLED')) {
            Y.toast('手机号已注册');
            return;
          }
          if (existing) {
            existing.name = name || existing.name;
            existing.position = String(data.get('position') || 'MIDFIELDER');
            existing.secondary = null;
            existing.third = null;
            existing.jersey = null;
            existing.region = '';
            existing.remark = '';
            existing.avatar = '';
            existing.skill = 3;
            existing.type = 'GUEST';
            existing.status = 'PENDING';
            existing.roles = ['GUEST'];
            existing.admin = false;
            existing.wechat = false;
            Y.save();
            Y.addAudit(name || existing.name, '重新入队（自助注册）', phone);
            Y.setUser(existing.id, redirect);
            return;
          }
          const newId = Math.max(...Y.state.players.map((player) => player.id)) + 1;
          Y.state.players.push({
            id: newId,
            name: name || '新球员',
            phone,
            jersey: 30 + (newId % 10),
            position: String(data.get('position') || 'MIDFIELDER'),
            secondary: null,
            third: null,
            region: '上海',
            type: 'GUEST',
            status: 'PENDING',
            skill: 3,
            appearances: 0,
            goals: 0,
            assists: 0,
            color: '#0f766e'
          });
          Y.save();
          Y.addAudit(name || '新球员', '自助注册', phone);
          Y.setUser(newId, redirect);
        });
      }
      const sendCode = $('[data-send-code]', host);
      if (sendCode) {
        sendCode.addEventListener('click', () => {
          Y.toast('验证码已发送（演示验证码 123456）');
        });
      }
    }

    render();
  }

  function openProfileEditor(user) {
    const positions = Y.GROUP_POSITIONS.map((code) => [code, Y.positionLabel(code)]);
    const secondary = user.secondary || '';
    const third = user.third || '';
    let pendingAvatar = user.avatar || '';
    const body = `<form id="profile-form" class="form-grid">
      <div class="full table-actions">
        <span data-avatar-preview>${Y.avatar(user, 'xl')}</span>
        <label class="btn btn-ghost btn-sm">上传头像<input type="file" accept="image/*" data-avatar-file hidden></label>
        <button type="button" class="btn btn-ghost btn-sm" data-avatar-remove>移除头像</button>
        <span class="muted small">支持 JPG/PNG/WebP，最大 5MB，自动压缩</span>
      </div>
      <label>姓名<input class="input" name="name" value="${esc(user.name)}" required></label>
      <label>地区<input class="input" name="region" value="${esc(user.region || '')}"></label>
      <label class="full">备注<textarea class="input" name="remark" maxlength="200" rows="2">${esc(user.remark || '')}</textarea></label>
      <label>第一位置<select class="input" name="position">${positions.map(([value, label]) => `<option value="${value}"${user.position === value ? ' selected' : ''}>${label}</option>`).join('')}</select></label>
      <label>第二位置<select class="input" name="secondary"><option value=""${secondary === '' ? ' selected' : ''}>无</option>${positions.map(([value, label]) => `<option value="${value}"${secondary === value ? ' selected' : ''}>${label}</option>`).join('')}</select></label>
      <label>第三位置<select class="input" name="third"><option value=""${third === '' ? ' selected' : ''}>无</option>${positions.map(([value, label]) => `<option value="${value}"${third === value ? ' selected' : ''}>${label}</option>`).join('')}</select></label>
      <p class="muted small full">号码、星级和角色由管理员维护。</p>
    </form>`;
    const modal = Y.openModal('编辑资料', body, '<button class="btn btn-primary" id="profile-submit">保存</button><button class="btn btn-ghost" data-close-modal>取消</button>');
    const form = modal.querySelector('#profile-form');
    const syncPositions = () => Y.syncPositionSelects(form);
    ['position', 'secondary', 'third'].forEach((name) => {
      form.querySelector(`[name="${name}"]`).addEventListener('change', syncPositions);
    });
    syncPositions();
    const preview = modal.querySelector('[data-avatar-preview]');
    const paintPreview = () => { preview.innerHTML = Y.avatar({ ...user, avatar: pendingAvatar }, 'xl'); };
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
    modal.querySelector('#profile-submit').addEventListener('click', () => {
      const form = modal.querySelector('#profile-form');
      if (!form.reportValidity()) return;
      const data = new FormData(form);
      const result = Y.updateProfile(user.id, {
        name: String(data.get('name')),
        region: String(data.get('region') || ''),
        remark: String(data.get('remark') || ''),
        position: String(data.get('position')),
        secondary: String(data.get('secondary') || '') || null,
        third: String(data.get('third') || '') || null,
        avatar: pendingAvatar
      });
      if (!result.ok) {
        Y.toast(result.message);
        return;
      }
      Y.closeModal();
      Y.toast('资料已更新');
      location.reload();
    });
  }

  function initProfile() {
    const host = $('#profile-content');
    if (!host) return;
    const user = Y.currentUser();
    if (!user.id) {
      host.innerHTML = `<div class="container section"><div class="empty-state card"><h2>还没有登录</h2><p>登录后查看个人资料、通知和报名记录。</p><a class="btn btn-primary" href="login.html">去登录</a></div></div>`;
      return;
    }
    const role = Y.userRole(user);
    const notifications = Y.state.notifications
      .filter((notification) => notification.userId === user.id)
      .sort((a, b) => new Date(b.at) - new Date(a.at));
    const allRegistrations = Y.state.matches
      .map((match) => {
        const records = (match.registrations || [])
          .filter((registration) => Number(registration.playerId) === Number(user.id))
          .sort((a, b) => new Date(b.at || 0) - new Date(a.at || 0));
        return records[0] ? { match, registration: records[0] } : null;
      })
      .filter(Boolean);
    const activeRegistrations = allRegistrations.filter(({ match, registration }) =>
      !Y.isTerminalMatch(match) && ['CONFIRMED', 'WAITLISTED'].includes(registration.status));
    const historyRegistrations = allRegistrations.filter((item) => !activeRegistrations.includes(item));
    const phone = user.phone || Y.DEMO_PHONES[user.id] || '';
    host.innerHTML = `<div class="container section">
      ${user.status === 'PENDING' ? '<div class="banner banner-warn">账号待审核：可以浏览公开内容，暂不能报名、签到或录事件。</div>' : ''}
      <div class="profile-grid">
        <section class="card profile-card">
          <div class="profile-top">${Y.avatar(user, 'xl')}<div><h1>${esc(user.name)}</h1><p class="muted">${Y.roleLabel(role)} · ${user.status === 'ACTIVE' ? '正常' : user.status === 'PENDING' ? '待审核' : '已注销'}</p></div></div>
          <div class="profile-fields">
            <div><span>手机号</span><b>${Y.maskPhone(phone)}</b></div>
            <div><span>球衣号</span><b>#${user.jersey ?? '—'}</b></div>
            <div><span>第一位置</span><b>${Y.positionLabel(user.position)}</b></div>
            <div><span>地区</span><b>${esc(user.region || '—')}</b></div>
            <div><span>备注</span><b>${esc(user.remark || '—')}</b></div>
            <div><span>星级</span><b>${Y.stars(user.skill)}</b></div>
            <div><span>角色</span><b>${Y.rolesOf(user).map(Y.roleLabel).join(' / ')}</b></div>
          </div>
          <button class="btn btn-primary btn-block" data-edit-profile>编辑资料</button>
          <button class="btn btn-ghost btn-block" data-logout>退出登录</button>
        </section>
        <section class="card">
          <div class="card-head"><h2>通知</h2><button class="btn btn-ghost btn-sm" data-read-all>全部已读</button></div>
          ${notifications.length
            ? notifications.map((notification) => `<div class="notice ${notification.read ? 'read' : ''}"><div><strong>${esc(notification.title)}</strong><p>${esc(notification.body)}</p></div><small>${Y.formatRelative(notification.at)}</small>${notification.read ? '' : `<button class="btn btn-ghost btn-sm" data-read-notice="${notification.id}">已读</button>`}</div>`).join('')
            : '<div class="empty-inline">暂无通知</div>'}
        </section>
        <section class="card">
          <div class="card-head"><h2>我的报名</h2><span class="muted">${allRegistrations.length} 场</span></div>
          <div class="pool-title"><span>进行中</span><span>${activeRegistrations.length} 场</span></div>
          ${activeRegistrations.length
            ? activeRegistrations.map(({ match, registration }) => {
              const badge = Y.registrationBadgeMeta(match, registration);
              return `<a class="registration-row" href="match.html?id=${match.id}"><div><strong>${esc(match.title)}</strong><p class="muted small">${Y.formatDateTime(match.start)} · ${esc(match.venue)}</p></div><span class="badge ${badge.cls}">${badge.label}</span></a>`;
            }).join('')
            : '<div class="empty-inline">暂无进行中的报名</div>'}
          <div class="pool-title"><span>历史</span><span>${historyRegistrations.length} 场</span></div>
          ${historyRegistrations.length
            ? historyRegistrations.map(({ match, registration }) => {
              const badge = Y.registrationBadgeMeta(match, registration);
              return `<a class="registration-row" href="match.html?id=${match.id}"><div><strong>${esc(match.title)}</strong><p class="muted small">${Y.formatDateTime(match.start)} · ${esc(match.venue)}</p></div><span class="badge ${badge.cls}">${badge.label}</span></a>`;
            }).join('')
            : '<div class="empty-inline">暂无历史报名</div>'}
        </section>
        <section class="card">
          <div class="card-head"><h2>账号与安全</h2></div>
          <div class="profile-fields">
            <div><span>微信</span><b>${user.wechat ? '已绑定' : '未绑定'}</b></div>
          </div>
          <p class="muted small">微信绑定与解绑在小程序中完成；解绑请联系管理员。</p>
        </section>
      </div>
    </div>`;
    const editProfile = $('[data-edit-profile]', host);
    if (editProfile) {
      editProfile.addEventListener('click', () => openProfileEditor(user));
    }
    const logout = $('[data-logout]', host);
    if (logout) {
      logout.addEventListener('click', () => {
        Y.setUser(0);
      });
    }
    $$('[data-read-notice]', host).forEach((button) => {
      button.addEventListener('click', () => {
        const notice = Y.state.notifications.find((item) => item.id === button.dataset.readNotice);
        if (!notice) return;
        notice.read = true;
        Y.save();
        location.reload();
      });
    });
    const readAll = $('[data-read-all]', host);
    if (readAll) {
      readAll.addEventListener('click', () => {
        Y.state.notifications.forEach((notification) => {
          if (notification.userId === user.id) notification.read = true;
        });
        Y.save();
        Y.toast('已全部标记为已读');
        initProfile();
      });
    }
  }

  function initActivity() {
    const host = $('#activity-content');
    if (!host) return;
    const typeLabels = { DINNER: '聚餐', ANNUAL_MEETING: '年会', OTHER: '其他' };
    const statusLabels = { SIGNUP_OPEN: '报名中', SIGNUP_CLOSED: '报名截止', FINISHED: '已结束', CANCELLED: '已取消' };
    const scopeLabels = { LATEST: '最近活动', FINISHED: '已结束活动', ALL: '全部' };
    const typeOptions = { ALL: '全部', ...typeLabels };
    const statusOptions = { ALL: '全部', ...statusLabels };
    const activities = [
      { id: 1, title: '赛季收官聚餐', type: 'DINNER', startAt: '2026-12-06T18:30:00+08:00', deadline: '2026-12-04T20:00:00+08:00', location: '老地方火锅（体育中心店）', cost: 120, capacity: 20, signed: 12, status: 'SIGNUP_OPEN', mine: false, familyAllowed: true, family: false, imageCount: 2 },
      { id: 2, title: '2026 年度年会', type: 'ANNUAL_MEETING', startAt: '2027-01-17T17:00:00+08:00', deadline: '2027-01-10T20:00:00+08:00', location: '云河酒店 3 楼宴会厅', cost: 260, capacity: 50, signed: 8, status: 'SIGNUP_OPEN', mine: true, familyAllowed: true, family: true, imageCount: 0 },
      { id: 3, title: '客场远征拼车协调', type: 'OTHER', startAt: '2026-11-29T07:30:00+08:00', deadline: '2026-11-27T18:00:00+08:00', location: '球队停车场集合', cost: null, capacity: 12, signed: 12, status: 'SIGNUP_CLOSED', mine: false, familyAllowed: false, family: false, imageCount: 1 }
    ];
    let typeFilter = 'ALL';
    let statusFilter = 'ALL';
    let scopeFilter = 'ALL';
    // P-128：月份与自定义时间按活动开始时间筛选，默认不筛选，二者互斥。
    let monthFilter = '';
    let startDateFilter = '';
    let endDateFilter = '';

    function pastDeadline(item) {
      return new Date(item.deadline).getTime() <= Date.now();
    }

    function signupOpen(item) {
      if (item.status !== 'SIGNUP_OPEN') return false;
      return !pastDeadline(item) && item.signed < item.capacity;
    }

    function ctaLabel(item) {
      if (item.status !== 'SIGNUP_OPEN' || pastDeadline(item)) return '已截止';
      if (item.signed >= item.capacity) return '已满';
      return '报名';
    }

    function gateReason(item) {
      if (item.status === 'SIGNUP_CLOSED' || pastDeadline(item)) return '报名已截止';
      if (item.signed >= item.capacity) return '名额已满';
      return '当前不可报名';
    }

    const activityStatusFlow = ['SIGNUP_OPEN', 'SIGNUP_CLOSED', 'FINISHED', 'CANCELLED'];

    // 报名中与报名截止可互转（P-111）；已结束可重新开放（P-110）、已取消可恢复（P-114）。
    const activityStatusTargets = {
      SIGNUP_OPEN: ['SIGNUP_CLOSED', 'FINISHED', 'CANCELLED'],
      SIGNUP_CLOSED: ['SIGNUP_OPEN', 'FINISHED', 'CANCELLED'],
      FINISHED: ['SIGNUP_OPEN', 'SIGNUP_CLOSED'],
      CANCELLED: ['SIGNUP_OPEN', 'SIGNUP_CLOSED']
    };

    function activityStatusDisabled(item, next) {
      if (next === item.status) return false;
      return !activityStatusTargets[item.status].includes(next);
    }

    function openActivityCancelModal(item) {
      const body = `<form id="activity-cancel-form" class="form-grid">
        <label class="full">取消原因<textarea class="input" name="reason" rows="3" maxlength="255"></textarea></label>
        <p class="muted small full">取消后已报名记录保留但不再有效，可再恢复为报名中/报名截止。</p>
      </form>`;
      const modal = Y.openModal('取消活动', body, '<button class="btn btn-danger" id="activity-cancel-submit">确认取消</button><button class="btn btn-ghost" data-close-modal>取消</button>');
      modal.querySelector('#activity-cancel-submit').addEventListener('click', () => {
        const form = modal.querySelector('#activity-cancel-form');
        if (!form.reportValidity()) return;
        item.status = 'CANCELLED';
        Y.closeModal();
        Y.toast('活动已取消');
        render();
      });
    }

    function filterSelect(id, label, options, current) {
      return `<label class="muted small" for="${id}">${label}
        <select id="${id}">
          ${Object.keys(options).map((key) => `<option value="${key}"${key === current ? ' selected' : ''}>${options[key]}</option>`).join('')}
        </select>
      </label>`;
    }

    function dayStart(value) {
      if (!value) return null;
      const [year, month, day] = value.split('-').map(Number);
      return new Date(year, month - 1, day);
    }

    function render() {
      const rangeStart = dayStart(startDateFilter);
      const rangeEnd = dayStart(endDateFilter);
      const filtered = activities.filter((item) => {
        const start = new Date(item.startAt);
        if (typeFilter !== 'ALL' && item.type !== typeFilter) return false;
        if (statusFilter !== 'ALL' && item.status !== statusFilter) return false;
        if (monthFilter) {
          const month = `${start.getFullYear()}-${String(start.getMonth() + 1).padStart(2, '0')}`;
          if (month !== monthFilter) return false;
        }
        if (rangeStart && rangeEnd) {
          const endExclusive = new Date(
            rangeEnd.getFullYear(),
            rangeEnd.getMonth(),
            rangeEnd.getDate() + 1,
          );
          if (start < rangeStart || start >= endExclusive) return false;
        }
        return true;
      }).sort((a, b) => new Date(b.startAt) - new Date(a.startAt) || b.id - a.id);
      // P-127：C11 不提供「历史」范围，历史活动经「全部」查看。
      const list = scopeFilter === 'LATEST'
        ? filtered.filter((item) => item.status === 'SIGNUP_OPEN')
        : scopeFilter === 'FINISHED'
          ? filtered.filter((item) => item.status === 'FINISHED' || item.status === 'CANCELLED')
          : filtered;
      host.innerHTML = `<div class="container section">
        <div class="page-head">
          <div><span class="eyebrow">ACTIVITY</span><h1>活动</h1><p class="muted">聚餐、年会与队内其他活动；报名受状态、截止时间与人数上限约束，满员不设候补</p></div>
        </div>
        <div class="card" style="padding:12px;display:flex;gap:12px;flex-wrap:wrap;align-items:end">
          ${filterSelect('activity-scope', '范围', scopeLabels, scopeFilter)}
          ${filterSelect('activity-type', '类型', typeOptions, typeFilter)}
          ${filterSelect('activity-status', '状态', statusOptions, statusFilter)}
          <label class="muted small" for="activity-month">月份
            <input class="input input-sm" type="month" id="activity-month" value="${monthFilter}">
          </label>
          <label class="muted small" for="activity-start-date">自定义时间（起）
            <input class="input input-sm" type="date" id="activity-start-date" value="${startDateFilter}">
          </label>
          <label class="muted small" for="activity-end-date">自定义时间（止）
            <input class="input input-sm" type="date" id="activity-end-date" value="${endDateFilter}">
          </label>
        </div>
        ${list.length ? `<div style="display:grid;gap:12px;grid-template-columns:repeat(auto-fill,minmax(300px,1fr));margin-top:12px">
          ${list.map((item) => {
            const open = signupOpen(item);
            const closed = item.status === 'CANCELLED' || item.status === 'FINISHED';
            return `<article class="card" style="padding:14px">
              <div class="card-head" style="display:flex;justify-content:space-between;align-items:center">
                <b>${esc(item.title)}</b><span class="badge">${statusLabels[item.status]}</span>
              </div>
              <p class="muted small">${typeLabels[item.type]} · ${new Date(item.startAt).toLocaleString('zh-CN', { month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit' })} · ${esc(item.location)}</p>
              <p class="muted small">报名截止 ${new Date(item.deadline).toLocaleString('zh-CN', { month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit' })} · 已报 ${item.signed} / ${item.capacity} 人${item.cost === null ? '' : ` · 人均 ¥${item.cost}`}${item.familyAllowed ? ' · 可携带家属' : ''} · 场地环境图 ${item.imageCount} 张</p>
              <div style="display:flex;gap:8px;margin-top:8px;align-items:center">
                ${closed
                  ? `<button class="btn btn-ghost btn-sm" disabled>${statusLabels[item.status]}</button>`
                  : item.mine
                    ? (item.status === 'SIGNUP_OPEN' && !pastDeadline(item)
                        ? '<button class="btn btn-ghost btn-sm" data-cancel-activity="' + item.id + '">取消报名</button>'
                        : '<button class="btn btn-ghost btn-sm" disabled>已截止</button>')
                    : `<button class="btn btn-primary btn-sm" data-signup-activity="${item.id}"${open ? '' : ' disabled'}>${ctaLabel(item)}</button>`}
                <button class="btn btn-ghost btn-sm" data-share-activity="${item.id}">分享</button>
                ${Y.hasPermission('content:view:any') ? `<a class="btn btn-ghost btn-sm" href="content.html?activityId=${item.id}">照片</a>` : ''}
                ${Y.hasPermission('activity:manage:any') ? `<select class="input input-sm" data-activity-status="${item.id}" aria-label="修改活动状态">${activityStatusFlow.map((next) => `<option value="${next}"${next === item.status ? ' selected' : ''}${activityStatusDisabled(item, next) ? ' disabled' : ''}>${statusLabels[next]}</option>`).join('')}</select>` : ''}
                ${item.familyAllowed && !closed ? `<label class="muted small" style="display:flex;align-items:center;gap:4px"><input type="checkbox" data-family-toggle="${item.id}"${item.family ? ' checked' : ''}> 携带家属</label>` : ''}
              </div>
              ${item.mine && item.family ? '<p class="muted small">已勾选携带家属（原型演示）</p>' : ''}
            </article>`;
          }).join('')}
        </div>` : '<div class="empty-state card" style="margin-top:12px"><p>暂无符合条件的活动</p></div>'}
        <div class="muted small" style="margin-top:12px">
          <p><b>注：</b>活动为独立实体，不复用比赛；报名截止只作硬门禁，状态由管理员流转；已结束与已取消均可恢复为报名中/报名截止，重新组织也可走后台「复制活动」新建；最近活动只展示报名中的活动（不论是否已过截止或满员），按活动时间倒序；已结束活动展示已结束与已取消（按状态，不论活动时间）；满员直接拒绝、不设候补；人数上限必填、默认 50，不提供无上限；详情公开可读，报名队列登录后可见（仅正式球员与管理员，按报名时间升序）。活动可设置是否允许携带家属，关闭时报名不展示家属选项；场地环境图片最多 10 张、每张不超过 5MB，详情按顺序轮播。管理员（activity:manage:any）可在详情改状态；原型以列表卡片的下拉演示同一合法集，取消原因可选，已结束与已取消均可恢复为报名中/报名截止。</p>
        </div>
      </div>`;

      $('#activity-type', host).addEventListener('change', (event) => {
        typeFilter = event.target.value;
        render();
      });
      $('#activity-status', host).addEventListener('change', (event) => {
        statusFilter = event.target.value;
        render();
      });
      $('#activity-scope', host).addEventListener('change', (event) => {
        scopeFilter = event.target.value;
        render();
      });
      // 月份与自定义时间互斥：选择任一侧即清空另一侧。
      $('#activity-month', host).addEventListener('change', (event) => {
        monthFilter = event.target.value;
        if (monthFilter) {
          startDateFilter = '';
          endDateFilter = '';
        }
        render();
      });
      $('#activity-start-date', host).addEventListener('change', (event) => {
        startDateFilter = event.target.value;
        monthFilter = '';
        render();
      });
      $('#activity-end-date', host).addEventListener('change', (event) => {
        endDateFilter = event.target.value;
        monthFilter = '';
        render();
      });
      $$('[data-family-toggle]', host).forEach((input) => {
        input.addEventListener('change', () => {
          const item = activities.find((entry) => String(entry.id) === input.dataset.familyToggle);
          if (item) item.family = input.checked;
        });
      });
      $$('[data-signup-activity]', host).forEach((button) => {
        button.addEventListener('click', () => {
          const item = activities.find((entry) => String(entry.id) === button.dataset.signupActivity);
          if (!item) return;
          if (!signupOpen(item)) { Y.toast(gateReason(item)); return; }
          item.mine = true;
          item.signed += 1;
          Y.toast('报名成功');
          render();
        });
      });
      $$('[data-cancel-activity]', host).forEach((button) => {
        button.addEventListener('click', () => {
          const item = activities.find((entry) => String(entry.id) === button.dataset.cancelActivity);
          if (!item) return;
          item.mine = false;
          item.family = false;
          item.signed = Math.max(0, item.signed - 1);
          Y.toast('已取消报名');
          render();
        });
      });
      $$('[data-share-activity]', host).forEach((button) => {
        button.addEventListener('click', () => {
          const item = activities.find((entry) => String(entry.id) === button.dataset.shareActivity);
          if (!item) return;
          const modal = Y.openModal('分享活动', `<form id="activity-share-form" class="form-grid">
            <label class="full">有效期（天）<input class="input" type="number" name="days" min="1" max="30" value="7" required></label>
            <p class="muted small full">默认 7 天有效。链接创建后只展示一次。</p>
          </form>`, '<button class="btn btn-primary" id="activity-share-submit">创建邀请</button><button class="btn btn-ghost" data-close-modal>取消</button>');
          modal.querySelector('#activity-share-submit').addEventListener('click', async () => {
            const form = modal.querySelector('#activity-share-form');
            if (!form.reportValidity()) return;
            const days = Number(new FormData(form).get('days'));
            if (!Number.isInteger(days) || days < 1 || days > 30) { Y.toast('有效期必须为 1–30 天'); return; }
            const user = Y.currentUser();
            if (!user.id) { Y.toast('请先登录后分享活动'); Y.closeModal(); return; }
            if (user.status === 'PENDING') { Y.toast('账号待审核，暂不可分享活动'); return; }
            const invite = {
              id: 'av' + Date.now(),
              type: 'ACTIVITY',
              activityId: item.id,
              activity: {
                id: item.id,
                title: item.title,
                type: item.type,
                startAt: item.startAt,
                endAt: new Date(new Date(item.startAt).getTime() + 2 * 60 * 60 * 1000).toISOString(),
                signupDeadline: item.deadline,
                capacity: item.capacity,
                signupCount: item.signed,
                location: item.location,
                status: item.status
              },
              inviter: user.name,
              expiresAt: new Date(Date.now() + days * 24 * 60 * 60 * 1000).toISOString(),
              maxUses: null,
              usedCount: 0,
              status: 'ACTIVE',
              token: Math.random().toString(36).slice(2) + Date.now().toString(36),
              createdAt: new Date().toISOString()
            };
            if (!Array.isArray(Y.state.invites)) Y.state.invites = [];
            Y.state.invites.push(invite);
            Y.save();
            Y.addAudit(user.name, '创建活动邀请', `${item.title} / ${invite.id}`);
            const url = `invite.html?token=${encodeURIComponent(invite.token)}`;
            Y.closeModal();
            try { await navigator.clipboard.writeText(url); Y.toast('活动邀请链接已复制'); }
            catch { Y.toast(url); }
          });
        });
      });
      $$('[data-activity-status]', host).forEach((select) => {
        select.addEventListener('change', () => {
          const item = activities.find((entry) => String(entry.id) === select.dataset.activityStatus);
          if (!item) return;
          const next = select.value;
          select.value = item.status;
          if (activityStatusDisabled(item, next) || next === item.status) return;
          if (next === 'CANCELLED') { openActivityCancelModal(item); return; }
          item.status = next;
          Y.toast('活动状态已更新');
          render();
        });
      });
    }

    render();
  }

  function initLedger() {
    const host = $('#ledger-content');
    if (!host) return;
    const categoryLabels = { MEMBERSHIP_FEE: '队费', VENUE: '场地', EQUIPMENT: '装备', ACTIVITY: '活动', CATERING: '餐饮', SPONSORSHIP: '赞助', OTHER: '其他' };
    const entries = [
      { at: '2026-11-25T18:20:00+08:00', type: 'EXPENSE', category: 'CATERING', amount: 20.7, note: '赛后简餐', player: null },
      { at: '2026-11-25T12:50:00+08:00', type: 'EXPENSE', category: 'CATERING', amount: 16.9, note: '训练补给', player: null },
      { at: '2026-11-25T12:17:00+08:00', type: 'EXPENSE', category: 'EQUIPMENT', amount: 5.6, note: '护腿板', player: null },
      { at: '2026-11-25T06:09:00+08:00', type: 'INCOME', category: 'SPONSORSHIP', amount: 0.02, note: '赞助利息', player: null },
      { at: '2026-11-20T20:10:00+08:00', type: 'EXPENSE', category: 'VENUE', amount: 800, note: '11 月场地费（4 场）', player: null },
      { at: '2026-11-18T21:00:00+08:00', type: 'INCOME', category: 'MEMBERSHIP_FEE', amount: 300, note: '11 月队费', player: '张伟' },
      { at: '2026-11-12T19:40:00+08:00', type: 'INCOME', category: 'MEMBERSHIP_FEE', amount: 300, note: '11 月队费', player: '李强' },
      { at: '2026-11-08T15:20:00+08:00', type: 'EXPENSE', category: 'EQUIPMENT', amount: 240, note: '比赛用球 2 个', player: null },
      { at: '2026-11-02T12:00:00+08:00', type: 'INCOME', category: 'SPONSORSHIP', amount: 2000, note: '本地商家赞助', player: null },
      { at: '2026-10-20T19:00:00+08:00', type: 'EXPENSE', category: 'VENUE', amount: 700, note: '10 月场地费（3 场）', player: null }
    ];
    const WEEKDAYS = ['星期日', '星期一', '星期二', '星期三', '星期四', '星期五', '星期六'];
    let tab = 'detail';
    let typeFilter = 'ALL';
    let month = '2026-11';
    let fromDate = '';
    let toDate = '';
    let keyword = '';
    let statsPeriod = 'month';
    let statsDirection = 'expense';
    let statsAnchor = '2026-11-15';
    let statsFrom = '';
    let statsTo = '';

    function pad(n) { return String(n).padStart(2, '0'); }
    function money(value) { return value.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 }); }
    function moneyText(value) { return value < 0 ? `−¥${money(Math.abs(value))}` : `¥${money(value)}`; }
    function parseDay(key) { const [y, m, d] = key.split('-').map(Number); return new Date(Date.UTC(y, m - 1, d)); }
    function iso(date) { return `${date.getUTCFullYear()}-${pad(date.getUTCMonth() + 1)}-${pad(date.getUTCDate())}`; }
    function monthBounds(key) {
      const [y, m] = key.split('-').map(Number);
      return { from: `${key}-01`, to: `${y}-${pad(m)}-${pad(new Date(Date.UTC(y, m, 0)).getUTCDate())}` };
    }
    function monthLabel(key) { const [y, m] = key.split('-'); return `${y}年${Number(m)}月`; }
    function dayLabel(key) {
      const date = parseDay(key);
      return `${date.getUTCMonth() + 1}月${date.getUTCDate()}日 ${WEEKDAYS[date.getUTCDay()]}`;
    }
    function shiftMonthValue(key, delta) {
      const [y, m] = key.split('-').map(Number);
      const date = new Date(Date.UTC(y, m - 1 + delta, 1));
      if (date.getUTCFullYear() < 2000 || date.getUTCFullYear() > 2100) return key;
      return `${date.getUTCFullYear()}-${pad(date.getUTCMonth() + 1)}`;
    }
    function shiftAnchorValue(anchor, period, delta) {
      const [year, month] = anchor.split('-').map(Number);
      if (period === 'week') {
        const date = parseDay(anchor);
        date.setUTCDate(date.getUTCDate() + delta * 7);
        return iso(date);
      }
      // 月/年切换固定取 15 日：避免 29–31 日跨月溢出，且切到周时落在目标月内。
      if (period === 'month') return iso(new Date(Date.UTC(year, month - 1 + delta, 15)));
      return iso(new Date(Date.UTC(year + delta, month - 1, 15)));
    }
    function addDays(key, days) { const date = parseDay(key); date.setUTCDate(date.getUTCDate() + days); return iso(date); }
    function daySpan(from, to) { return Math.round((parseDay(to) - parseDay(from)) / 86400000) + 1; }

    function activeRange() {
      if (fromDate && toDate) return { from: fromDate, to: toDate };
      return monthBounds(month);
    }
    function statsRange() {
      if (statsPeriod === 'custom') {
        return statsFrom && statsTo ? { from: statsFrom, to: statsTo } : null;
      }
      const anchor = parseDay(statsAnchor);
      if (statsPeriod === 'week') {
        const offset = anchor.getUTCDay() === 0 ? -6 : 1 - anchor.getUTCDay();
        const start = new Date(anchor); start.setUTCDate(anchor.getUTCDate() + offset);
        const end = new Date(start); end.setUTCDate(start.getUTCDate() + 6);
        return { from: iso(start), to: iso(end) };
      }
      if (statsPeriod === 'year') {
        return { from: `${anchor.getUTCFullYear()}-01-01`, to: `${anchor.getUTCFullYear()}-12-31` };
      }
      return monthBounds(`${anchor.getUTCFullYear()}-${pad(anchor.getUTCMonth() + 1)}`);
    }
    function previousRange(range, period) {
      if (period === 'custom') {
        const span = daySpan(range.from, range.to);
        return { from: addDays(range.from, -span), to: addDays(range.from, -1) };
      }
      if (period === 'week') return { from: addDays(range.from, -7), to: addDays(range.to, -7) };
      if (period === 'year') {
        const y = Number(range.from.slice(0, 4));
        return { from: `${y - 1}-01-01`, to: `${y - 1}-12-31` };
      }
      const [y, m] = range.from.slice(0, 7).split('-').map(Number);
      const prevMonth = new Date(Date.UTC(y, m - 2, 1));
      return monthBounds(`${prevMonth.getUTCFullYear()}-${pad(prevMonth.getUTCMonth() + 1)}`);
    }
    function inRange(item, range) {
      const day = item.at.slice(0, 10);
      return day >= range.from && day <= range.to;
    }
    function sum(list, type) { return list.filter((item) => item.type === type).reduce((total, item) => total + item.amount, 0); }
    function count(list, type) { return list.filter((item) => item.type === type).length; }
    function periodLabel(period, range) {
      if (period === 'month') return monthLabel(range.from.slice(0, 7));
      if (period === 'year') return `${range.from.slice(0, 4)}年`;
      const head = dayLabel(range.from).split(' ')[0];
      const tail = dayLabel(range.to).split(' ')[0];
      return `${head}–${tail}`;
    }
    function comparisonText(period, current, previous) {
      const noun = { week: '上周', month: '上月', year: '去年', custom: '上期' }[period] || '上期';
      if (previous === null) return `${noun}无数据`;
      const delta = current - previous;
      if (delta === 0) return `与${noun}持平`;
      return `比${noun}${delta > 0 ? '增加' : '减少'} ${moneyText(Math.abs(delta))}`;
    }
    function balanceComparisonText(period, current, previous) {
      const currentNoun = { week: '本周', month: '本月', year: '本年', custom: '本期' }[period] || '本期';
      const noun = { week: '上周', month: '上月', year: '去年', custom: '上期' }[period] || '上期';
      const head = `${currentNoun}结余 ${moneyText(current)}`;
      if (previous === null) return `${head}，${noun}无数据`;
      const delta = current - previous;
      if (delta === 0) return `${head}，与${noun}持平`;
      return `${head}，相比${noun}${delta > 0 ? '增加' : '减少'} ${moneyText(Math.abs(delta))}`;
    }

    function summaryHtml() {
      const range = activeRange();
      const scoped = entries.filter((item) => inRange(item, range)
        && (typeFilter === 'ALL' || item.type === typeFilter));
      const income = sum(scoped, 'INCOME');
      const expense = sum(scoped, 'EXPENSE');
      const balance = income - expense;
      const filtered = typeFilter !== 'ALL' || Boolean(fromDate && toDate);
      return `<div class="card" style="padding:20px 22px;margin-bottom:14px;background:radial-gradient(circle at 100% 0%, rgba(37,99,235,0.08), transparent 42%), #fff">
        <div style="display:flex;align-items:center;gap:6px;margin-bottom:16px">
          <button id="ledger-prev-month" type="button" aria-label="上一个月" style="width:30px;height:30px;border:0;border-radius:50%;background:#f1f5f9;cursor:pointer">‹</button>
          <input id="ledger-month" type="month" aria-label="选择月份" value="${month}" style="border:0;background:transparent;font-size:20px;font-weight:700;letter-spacing:-0.02em">
          <button id="ledger-next-month" type="button" aria-label="下一个月" style="width:30px;height:30px;border:0;border-radius:50%;background:#f1f5f9;cursor:pointer">›</button>
          ${filtered ? '<span style="margin-left:6px;padding:2px 8px;border-radius:999px;background:#dbeafe;color:#1d4ed8;font-size:11px">筛选合计</span>' : ''}
        </div>
        <div style="display:grid;grid-template-columns:1fr 1fr;gap:16px">
          <div><p class="muted small" style="margin:0">支出(元)</p><p style="margin:6px 0 0;font-size:32px;font-weight:700;letter-spacing:-0.02em">${moneyText(expense)}</p></div>
          <div style="text-align:right;padding-left:16px;border-left:1px solid #e2e8f0"><p class="muted small" style="margin:0">收入(元)</p><p style="margin:6px 0 0;font-size:32px;font-weight:700;letter-spacing:-0.02em">${moneyText(income)}</p></div>
        </div>
        <p class="muted small" style="margin:16px 0 0;padding-top:10px;border-top:1px dashed #e2e8f0;display:flex;gap:8px;align-items:baseline">
          <span>${fromDate && toDate ? '区间' : monthLabel(month)}结余</span>
          <b style="font-size:14px;color:${balance < 0 ? '#dc2626' : '#475569'}">${moneyText(balance)}</b>
        </p>
      </div>`;
    }

    function detailHtml() {
      const keywordText = keyword.trim();
      const range = activeRange();
      const list = entries.filter((item) => inRange(item, range)
        && (typeFilter === 'ALL' || item.type === typeFilter)
        && (!keywordText || item.note.includes(keywordText)));
      const groups = [];
      const byKey = new Map();
      list.forEach((item) => {
        const key = item.at.slice(0, 10);
        let group = byKey.get(key);
        if (!group) {
          group = { key, items: [] };
          byKey.set(key, group);
          groups.push(group);
        }
        group.items.push(item);
      });
      const dayHtml = groups.map((group) => {
        const dayIncome = sum(group.items, 'INCOME');
        const dayExpense = sum(group.items, 'EXPENSE');
        const rows = group.items.map((item, index) => `
          <div style="display:flex;gap:12px;align-items:center;padding:14px 0${index ? ';border-top:1px solid #e2e8f0' : ''}">
            <span style="display:inline-flex;align-items:center;justify-content:center;width:38px;height:38px;border-radius:12px;background:${item.type === 'INCOME' ? '#dcfce7' : '#dbeafe'};color:${item.type === 'INCOME' ? '#166534' : '#1d4ed8'};font-size:17px">${item.category === 'VENUE' ? '🏟' : item.category === 'CATERING' ? '🍜' : item.category === 'EQUIPMENT' ? '🎽' : item.category === 'MEMBERSHIP_FEE' ? '💰' : item.category === 'SPONSORSHIP' ? '🤝' : '🧾'}</span>
            <div style="flex:1;min-width:0">
              <p style="margin:0;font-size:15px;font-weight:600;color:#0f172a">${esc(item.note)}</p>
              <p class="muted small" style="margin:2px 0 0">${item.at.slice(11, 16)} · ${categoryLabels[item.category]}${item.player ? ` · 归属 ${esc(item.player)}` : ''}</p>
            </div>
            <b style="flex:none;width:120px;text-align:right;font-variant-numeric:tabular-nums;color:${item.type === 'INCOME' ? '#166534' : '#dc2626'}"><span style="font-size:0.7em">${item.type === 'INCOME' ? '+' : '−'}</span>${money(item.amount)}</b>
          </div>`).join('');
        return `<section style="margin-top:18px">
          <header style="display:flex;justify-content:space-between;align-items:baseline;padding:0 4px 8px">
            <span style="font-size:13px;font-weight:600;color:#475569">${dayLabel(group.key)}</span>
            <span class="muted small">支 ${money(dayExpense)}　收 ${money(dayIncome)}</span>
          </header>
          <div class="card" style="padding:0 16px">${rows}</div>
        </section>`;
      }).join('');
      return `<div style="display:flex;align-items:center;gap:12px;margin-bottom:12px;flex-wrap:wrap">
        <input id="ledger-keyword" value="${esc(keyword)}" placeholder="搜索摘要" aria-label="搜索流水" style="flex:1;min-width:180px;padding:8px 14px;border:1px solid #e2e8f0;border-radius:999px;background:#f8fafc">
        <select id="ledger-type" aria-label="收支方向" style="padding:8px 12px;border:1px solid #e2e8f0;border-radius:10px">
          <option value="ALL">全部方向</option>
          <option value="INCOME"${typeFilter === 'INCOME' ? ' selected' : ''}>收入</option>
          <option value="EXPENSE"${typeFilter === 'EXPENSE' ? ' selected' : ''}>支出</option>
        </select>
        <label class="muted small">自定义时间
          <input type="date" id="ledger-from" value="${fromDate}" aria-label="开始日期">
          <input type="date" id="ledger-to" value="${toDate}" aria-label="结束日期">
        </label>
        <button id="ledger-reset" type="button" style="padding:8px 14px;border:1px solid #e2e8f0;border-radius:10px;background:#fff;cursor:pointer">重置</button>
      </div>
      ${fromDate && toDate ? `<p class="muted small" style="margin:0 0 8px">自定义区间 ${fromDate} 至 ${toDate}；与月份互斥，点击月份切换即恢复整月。</p>` : ''}
      ${groups.length ? dayHtml : '<div class="empty-state card" style="margin-top:12px"><p>该筛选下暂无流水</p></div>'}`;
    }

    function statsHtml() {
      const range = statsRange();
      const customRangeHtml = statsPeriod === 'custom'
        ? `<div class="card" style="margin-bottom:14px;padding:14px 18px;display:flex;gap:16px;flex-wrap:wrap;align-items:center">
            <b>自定义统计时间</b>
            <label class="muted small">开始 <input type="date" id="stats-from" value="${statsFrom}"></label>
            <label class="muted small">结束 <input type="date" id="stats-to" value="${statsTo}"></label>
          </div>`
        : '';
      if (!range) {
        return `${customRangeHtml}<div class="card" style="padding:20px"><p class="muted">请选择开始与结束日期；统计区间与明细筛选相互独立。</p></div>`;
      }
      const current = entries.filter((item) => inRange(item, range));
      const previousRange = previousRange(range, statsPeriod);
      const previous = entries.filter((item) => inRange(item, previousRange));
      const income = sum(current, 'INCOME');
      const expense = sum(current, 'EXPENSE');
      const balance = income - expense;
      const previousIncome = sum(previous, 'INCOME');
      const previousExpense = sum(previous, 'EXPENSE');
      const previousBalance = previousIncome - previousExpense;
      const hasPrevious = previous.length > 0;
      const value = statsDirection === 'expense' ? expense : income;
      const previousValue = statsDirection === 'expense' ? previousExpense : previousIncome;
      const total = statsDirection === 'expense' ? count(current, 'EXPENSE') : count(current, 'INCOME');
      const label = statsDirection === 'expense' ? '支出' : '收入';
      const periodLabelText = periodLabel(statsPeriod, range);
      const granularity = statsPeriod === 'year' || daySpan(range.from, range.to) > 62 ? 'month' : 'day';
      const buckets = new Map();
      current.forEach((item) => {
        const key = granularity === 'month' ? `${item.at.slice(0, 7)}-01` : item.at.slice(0, 10);
        const bucket = buckets.get(key) || { start: key, income: 0, expense: 0 };
        if (item.type === 'INCOME') bucket.income += item.amount; else bucket.expense += item.amount;
        buckets.set(key, bucket);
      });
      const bars = [];
      if (granularity === 'day') {
        for (let day = range.from; day <= range.to; day = addDays(day, 1)) {
          const bucket = buckets.get(day) || { start: day, income: 0, expense: 0 };
          bars.push(bucket);
        }
      } else {
        const [y, m] = range.from.slice(0, 7).split('-').map(Number);
        const end = range.to.slice(0, 7);
        let cursor = new Date(Date.UTC(y, m - 1, 1));
        while (iso(cursor).slice(0, 7) <= end) {
          const key = iso(cursor);
          const bucket = buckets.get(key) || { start: key, income: 0, expense: 0 };
          bars.push(bucket);
          cursor = new Date(Date.UTC(cursor.getUTCFullYear(), cursor.getUTCMonth() + 1, 1));
        }
      }
      const values = bars.map((bucket) => statsDirection === 'expense' ? bucket.expense : bucket.income);
      const max = Math.max(0, ...values);
      const trend = values.some((item) => item > 0) ? `<div style="display:flex;align-items:flex-end;gap:3px;height:150px">${bars.map((bucket, index) => {
        const percent = max > 0 ? Math.max(1, Math.round((values[index] / max) * 100)) : 0;
        const labelText = granularity === 'month' ? `${Number(bucket.start.slice(5, 7))}月` : `${Number(bucket.start.slice(8, 10))}日`;
        const showLabel = bars.length <= 12 || index === 0 || index === bars.length - 1 || index % 5 === 0;
        return `<div style="display:flex;flex:1;flex-direction:column;justify-content:flex-end;gap:6px;height:100%">
          <div style="display:flex;align-items:flex-end;height:110px;background:linear-gradient(to top,#f8fafc,transparent);border-radius:4px"><i style="display:block;width:100%;height:${values[index] > 0 ? percent : 0}%;background:linear-gradient(to top,#2563eb,#60a5fa);border-radius:4px 4px 0 0"></i></div>
          ${showLabel ? `<span class="muted" style="font-size:10px;text-align:center">${labelText}</span>` : ''}
        </div>`;
      }).join('')}</div>` : '<div class="empty-state"><p>该周期暂无流水</p></div>';
      return `${customRangeHtml}<div style="display:flex;gap:8px;flex-wrap:wrap;margin-bottom:12px">
        ${[['week', '按周'], ['month', '按月'], ['year', '按年'], ['custom', '自定义时间']].map(([valueKey, text]) => `<button type="button" class="stats-period" data-period="${valueKey}" style="padding:7px 16px;border-radius:999px;border:1px solid ${statsPeriod === valueKey ? 'transparent' : '#e2e8f0'};background:${statsPeriod === valueKey ? '#dbeafe' : '#fff'};color:${statsPeriod === valueKey ? '#1d4ed8' : '#475569'};cursor:pointer">${text}</button>`).join('')}
      </div>
      <div class="card" style="padding:18px 22px;margin-bottom:14px">
        <div style="display:flex;align-items:center;gap:8px">
          <button id="stats-prev" type="button" style="border:0;background:transparent;cursor:pointer" ${statsPeriod === 'custom' ? 'disabled' : ''}>◀</button>
          <span style="font-weight:600">${periodLabelText}</span>
          <button id="stats-next" type="button" style="border:0;background:transparent;cursor:pointer" ${statsPeriod === 'custom' ? 'disabled' : ''}>▶</button>
          <div style="display:flex;gap:2px;margin-left:auto;padding:3px;background:#f1f5f9;border-radius:999px">
            <button type="button" class="stats-direction" data-direction="expense" style="padding:5px 16px;border:0;border-radius:999px;cursor:pointer;background:${statsDirection === 'expense' ? '#fff' : 'transparent'};color:${statsDirection === 'expense' ? '#1d4ed8' : '#64748b'}">支出</button>
            <button type="button" class="stats-direction" data-direction="income" style="padding:5px 16px;border:0;border-radius:999px;cursor:pointer;background:${statsDirection === 'income' ? '#fff' : 'transparent'};color:${statsDirection === 'income' ? '#1d4ed8' : '#64748b'}">收入</button>
          </div>
        </div>
        <p style="margin:18px 0 12px;font-size:38px;font-weight:700;letter-spacing:-0.02em;color:#1d4ed8">${moneyText(value)}</p>
        <p class="muted small" style="margin:0">${label}${total}笔，总计 ${moneyText(value)}，${comparisonText(statsPeriod, value, hasPrevious ? previousValue : null)}</p>
        <p class="muted small" style="margin:2px 0 0">${balanceComparisonText(statsPeriod, balance, hasPrevious ? previousBalance : null)}</p>
      </div>
      <div class="card" style="padding:18px 22px">
        <div style="display:flex;justify-content:space-between;margin-bottom:12px"><b>收支趋势</b><span class="muted small">${label}</span></div>
        ${trend}
      </div>`;
    }

    function render() {
      host.innerHTML = `<div class="container section">
        <div class="page-head">
          <div><span class="eyebrow">LEDGER</span><h1>账本</h1></div>
        </div>
        ${summaryHtml()}
        <nav style="display:flex;gap:22px;align-items:center;border-bottom:1px solid #e2e8f0;margin-bottom:14px">
          <button type="button" class="ledger-tab" data-tab="detail" style="padding:10px 2px;border:0;border-bottom:3px solid ${tab === 'detail' ? '#2563eb' : 'transparent'};background:transparent;color:${tab === 'detail' ? '#0f172a' : '#64748b'};font-size:16px;font-weight:600;cursor:pointer">明细</button>
          <button type="button" class="ledger-tab" data-tab="stats" style="padding:10px 2px;border:0;border-bottom:3px solid ${tab === 'stats' ? '#2563eb' : 'transparent'};background:transparent;color:${tab === 'stats' ? '#0f172a' : '#64748b'};font-size:16px;font-weight:600;cursor:pointer">统计</button>
        </nav>
        ${tab === 'detail' ? detailHtml() : statsHtml()}
        <div class="muted small" style="margin-top:16px">
          <p><b>注：</b>金额存正数、方向表达收支；分类为独立实体，管理员可自定义与停用（原型未演示管理入口）；余额 = 收入 − 支出，不设期初余额；统计按周/月/年/自定义周期聚合，不做预算与分类占比。原型数据为演示值。</p>
        </div>
      </div>`;

      $('#ledger-prev-month', host).addEventListener('click', () => { month = shiftMonthValue(month, -1); fromDate = ''; toDate = ''; statsAnchor = `${month}-15`; render(); });
      $('#ledger-next-month', host).addEventListener('click', () => { month = shiftMonthValue(month, 1); fromDate = ''; toDate = ''; statsAnchor = `${month}-15`; render(); });
      $('#ledger-month', host).addEventListener('change', (event) => { month = event.target.value || month; fromDate = ''; toDate = ''; statsAnchor = `${month}-15`; render(); });
      $$('.ledger-tab', host).forEach((button) => button.addEventListener('click', () => { tab = button.dataset.tab; render(); }));
      const keywordInput = $('#ledger-keyword', host);
      if (keywordInput) {
        keywordInput.addEventListener('change', (event) => { keyword = event.target.value; render(); });
      }
      const typeSelect = $('#ledger-type', host);
      if (typeSelect) {
        typeSelect.addEventListener('change', (event) => { typeFilter = event.target.value; render(); });
      }
      const fromInput = $('#ledger-from', host);
      if (fromInput) {
        fromInput.addEventListener('change', (event) => { fromDate = event.target.value; render(); });
      }
      const toInput = $('#ledger-to', host);
      if (toInput) {
        toInput.addEventListener('change', (event) => { toDate = event.target.value; render(); });
      }
      const resetButton = $('#ledger-reset', host);
      if (resetButton) {
        resetButton.addEventListener('click', () => { typeFilter = 'ALL'; keyword = ''; fromDate = ''; toDate = ''; month = '2026-11'; render(); });
      }
      $$('.stats-period', host).forEach((button) => button.addEventListener('click', () => {
        statsPeriod = button.dataset.period;
        render();
      }));
      const statsFromInput = $('#stats-from', host);
      if (statsFromInput) {
        statsFromInput.addEventListener('change', (event) => { statsFrom = event.target.value; render(); });
      }
      const statsToInput = $('#stats-to', host);
      if (statsToInput) {
        statsToInput.addEventListener('change', (event) => { statsTo = event.target.value; render(); });
      }
      $$('.stats-direction', host).forEach((button) => button.addEventListener('click', () => { statsDirection = button.dataset.direction; render(); }));
      const prev = $('#stats-prev', host);
      if (prev) {
        prev.addEventListener('click', () => { statsAnchor = shiftAnchorValue(statsAnchor, statsPeriod, -1); render(); });
      }
      const next = $('#stats-next', host);
      if (next) {
        next.addEventListener('click', () => { statsAnchor = shiftAnchorValue(statsAnchor, statsPeriod, 1); render(); });
      }
    }

    render();
  }
})();

(function () {
  const Y = window.YHFC;
  const $ = (selector, root) => (root || document).querySelector(selector);
  const $$ = (selector, root) => Array.from((root || document).querySelectorAll(selector));
  const esc = Y.escapeHtml;

  document.addEventListener('DOMContentLoaded', () => {
    if (document.body.dataset.page === 'vote') initVotes();
  });

  // 原型演示（02 §5.16 C15）：队内投票，仅登录的正式球员与管理员可见可投；
  // 实名分级可见——普通投票人只见票数与本人选择；截止即终态不可重开。
  const NOW = new Date('2026-11-28T15:00:00+08:00');

  const votes = [
    {
      id: 1,
      title: '下赛季球衣主色选哪个？',
      description: '赞助商给了三个配色方案，队内实名投票，截止后按票数定稿，并列由领队裁定。',
      status: 'ONGOING',
      deadline: '2026-12-02 20:00',
      maxChoices: 1,
      createdAt: '2026-11-26 21:00',
      options: [
        { id: 11, label: '深绿 + 金', image: false },
        { id: 12, label: '藏青 + 白', image: false },
        { id: 13, label: '墨黑 + 橙', image: true }
      ],
      ballots: { '陈子昂': [12], '王浩': [11], '李岩': [11], '赵鹏': [13] }
    },
    {
      id: 2,
      title: '赛季收官聚餐候选时间（可多选）',
      description: '两个候选时间都能参加的优先，最多选 2 项。截止时间已过，自动结束。',
      status: 'ONGOING',
      deadline: '2026-11-27 18:00',
      maxChoices: 2,
      createdAt: '2026-11-22 12:30',
      options: [
        { id: 21, label: '周五晚 18:30', image: false },
        { id: 22, label: '周六午 12:00', image: false },
        { id: 23, label: '周六晚 18:00', image: false }
      ],
      ballots: { '陈子昂': [21, 22], '王浩': [22], '李岩': [23] }
    },
    {
      id: 3,
      title: '年度队内评选：最佳进步球员',
      description: '每人限投 1 人，票数并列时由管理组线下裁定后在动态公布。',
      status: 'CLOSED',
      deadline: '2026-11-25 20:00',
      maxChoices: 1,
      createdAt: '2026-11-18 09:00',
      options: [
        { id: 31, label: '孙磊', image: true },
        { id: 32, label: '周凯', image: false },
        { id: 33, label: '吴迪', image: false }
      ],
      ballots: { '陈子昂': [31], '王浩': [32], '李岩': [31], '赵鹏': [33], '孙磊': [32], '周凯': [31] }
    },
    {
      id: 4,
      title: '征集：训练歌单主题（已取消示例）',
      description: '管理员进行中途取消的投票：保留只读留痕，重投需新建。',
      status: 'CANCELLED',
      deadline: '2026-12-10 20:00',
      maxChoices: 2,
      createdAt: '2026-11-20 15:00',
      options: [
        { id: 41, label: '摇滚', image: false },
        { id: 42, label: '电子', image: false },
        { id: 43, label: '民谣', image: false }
      ],
      ballots: { '王浩': [41] }
    }
  ];

  let nextVoteId = 10;
  let nextOptionId = 100;

  function role() { return Y.userRole(); }
  function isAdmin() { return role() === 'ADMIN'; }
  function me() { return Y.currentUser(); }
  function canView() { return role() === 'PLAYER' || role() === 'ADMIN'; }

  function effStatus(vote) {
    if (vote.status !== 'ONGOING') return vote.status;
    return new Date(vote.deadline.replace(' ', 'T') + ':00+08:00') <= NOW ? 'CLOSED' : 'ONGOING';
  }

  function statusLabel(status) {
    return status === 'ONGOING' ? '进行中' : status === 'CLOSED' ? '已结束' : '已取消';
  }

  function statusBadge(vote) {
    const cls = effStatus(vote) === 'ONGOING' ? 'badge-open' : effStatus(vote) === 'CLOSED' ? 'badge-muted' : 'badge-cancelled';
    return `<span class="badge ${cls}">${statusLabel(effStatus(vote))}</span>`;
  }

  function optionVotes(vote, optionId) {
    return Object.values(vote.ballots).filter((ids) => ids.includes(optionId)).length;
  }

  function votedCount(vote) {
    return Object.values(vote.ballots).filter((ids) => ids.length > 0).length;
  }

  function eligibleCount() {
    return Y.state.players.filter((p) => p.type === 'PLAYER' && p.status === 'ACTIVE').length;
  }

  function myBallot(vote) {
    const name = me().name;
    return vote.ballots[name] && vote.ballots[name].length ? vote.ballots[name] : null;
  }

  function myStateLabel(vote) {
    const ballot = myBallot(vote);
    return ballot ? '已投' : '未投';
  }

  function gateHtml() {
    if (role() === 'VISITOR') {
      return `<div class="empty-state card"><h2>登录后查看投票</h2><p class="muted">投票仅对球队成员开放。</p><a class="btn btn-primary" href="login.html?redirect=${encodeURIComponent('vote.html')}">去登录</a></div>`;
    }
    const tip = role() === 'PENDING' ? '账号待审核，暂不能查看投票。' : '投票仅正式球员与管理员可见。';
    return `<div class="empty-state card"><h2>暂无权限</h2><p class="muted">${tip}</p><a class="btn btn-ghost" href="index.html">返回首页</a></div>`;
  }

  function initVotes() {
    const host = $('#vote-content');
    if (!host) return;
    let scope = 'ongoing';
    // P-178：状态按有效状态筛选；月份与自定义时间按截止时间，二者互斥。
    let statusFilter = 'ALL';
    let monthFilter = '';
    let startDateFilter = '';
    let endDateFilter = '';
    let openId = Number(new URLSearchParams(location.search).get('id') || 0);

    function voteById(id) { return votes.find((v) => v.id === id) || null; }

    function listHtml() {
      let list = votes.slice();
      if (scope === 'ongoing') list = list.filter((v) => effStatus(v) === 'ONGOING');
      if (scope === 'finished') list = list.filter((v) => effStatus(v) !== 'ONGOING');
      if (statusFilter !== 'ALL') list = list.filter((v) => effStatus(v) === statusFilter);
      if (monthFilter) list = list.filter((v) => v.deadline.slice(0, 7) === monthFilter);
      if (startDateFilter && endDateFilter) {
        list = list.filter((v) => v.deadline.slice(0, 10) >= startDateFilter
          && v.deadline.slice(0, 10) <= endDateFilter);
      }
      list.sort((a, b) => scope === 'ongoing'
        ? (a.deadline > b.deadline ? 1 : -1)
        : (a.createdAt < b.createdAt ? 1 : -1));
      if (!list.length) return '<div class="empty-state card"><p>暂无投票</p></div>';
      return list.map((vote) => `
        <article class="card" style="padding:14px;margin-bottom:12px">
          <div class="between"><b>${esc(vote.title)}</b>${statusBadge(vote)}</div>
          <p class="muted small" style="margin:6px 0">截止 ${esc(vote.deadline)} · 创建 ${esc(vote.createdAt)} · ${vote.options.length} 个选项</p>
          <div class="between">
            <span class="muted small">已投 ${votedCount(vote)} / 应投 ${eligibleCount()}${canView() ? ` · 我的投票：${myStateLabel(vote)}` : ''}</span>
            <button class="btn btn-primary btn-sm" data-open="${vote.id}">${effStatus(vote) === 'ONGOING' ? '去投票' : '看结果'}</button>
          </div>
        </article>`).join('');
    }

    function detailHtml(vote) {
      const status = effStatus(vote);
      const ballot = myBallot(vote);
      const total = Math.max(votedCount(vote), 1);
      const options = vote.options.map((option, index) => {
        const votes_ = optionVotes(vote, option.id);
        const share = Math.round((votes_ / total) * 1000) / 10;
        const picked = ballot ? ballot.includes(option.id) : false;
        return `
          <div style="padding:10px 0;border-top:1px solid #eef1f6">
            <div class="between">
              <span>${index + 1}. ${esc(option.label)} ${option.image ? '🖼<span class="muted small" title="选项图发布后完全只读">（图已锁定）</span>' : ''}</span>
              <b>${votes_} 票 <span class="muted small">${share}%</span>${picked ? ' · <span style="color:#0f7a4d">我的选择</span>' : ''}</b>
            </div>
            <div style="height:6px;background:#f1f4f9;border-radius:4px;margin-top:6px"><div style="height:6px;width:${share}%;background:#16a34a;border-radius:4px"></div></div>
          </div>`;
      }).join('');
      const actions = status !== 'ONGOING'
        ? `<p class="muted small" style="margin-top:10px">投票已结束或已取消，不可再投票、改票或撤票${vote.status === 'CLOSED' ? '；并列结果由管理员裁定' : ''}。</p>`
        : `<div style="display:flex;gap:8px;margin-top:12px;flex-wrap:wrap">
            <button class="btn btn-primary btn-sm" data-ballot="${vote.id}">${ballot ? '改票' : '投票'}</button>
            ${ballot ? '<button class="btn btn-ghost btn-sm" data-withdraw="' + vote.id + '" style="color:#dc2626">撤票</button>' : ''}
          </div>`;
      return `
        <div class="card" style="padding:16px">
          <div class="between"><h2 style="margin:0">${esc(vote.title)}</h2>${statusBadge(vote)}</div>
          <p class="muted small" style="margin:8px 0">${esc(vote.description)}</p>
          <p class="muted small">截止 ${esc(vote.deadline)} · ${vote.maxChoices === 1 ? '单选' : `最多选 ${vote.maxChoices} 项`} · 已投 ${votedCount(vote)} / 应投 ${eligibleCount()}</p>
          ${options}
          ${actions}
          ${isAdmin() ? '<div style="margin-top:12px"><a class="btn btn-ghost btn-sm" href="admin.html?section=votes">管理投票（B14）</a></div>' : ''}
          <div style="margin-top:12px"><a class="link" href="vote.html">← 返回投票列表</a></div>
        </div>`;
  }

    function openBallot(vote) {
      const ballot = myBallot(vote) || [];
      let picked = ballot.slice();
      const inputType = vote.maxChoices === 1 ? 'radio' : 'checkbox';
      const body = `
        <p class="muted small">${vote.maxChoices === 1 ? '单选' : `最多选 ${vote.maxChoices} 项`}</p>
        ${vote.options.map((option) => `
          <label style="display:flex;gap:8px;align-items:center;padding:8px 0;border-top:1px solid #eef1f6;cursor:pointer">
            <input type="${inputType}" name="vote-option" value="${option.id}" ${picked.includes(option.id) ? 'checked' : ''}>
            ${esc(option.label)} ${option.image ? '🖼' : ''}
          </label>`).join('')}
        <p class="muted small" style="margin-top:8px">发布后选项与选项图不可增删、不可换；投票截止前可改票与撤票。</p>`;
      const modal = Y.openModal(vote.title, body, '<button class="btn btn-primary" id="vote-submit">提交投票</button><button class="btn btn-ghost" data-close-modal>取消</button>');
      modal.querySelectorAll('input[name="vote-option"]').forEach((input) => {
        input.addEventListener('change', () => {
          const id = Number(input.value);
          if (input.checked) {
            if (vote.maxChoices === 1) picked = [id];
            else if (!picked.includes(id)) {
              if (picked.length >= vote.maxChoices) { Y.toast(`最多选 ${vote.maxChoices} 项`); input.checked = false; return; }
              picked.push(id);
            }
          } else {
            picked = picked.filter((x) => x !== id);
          }
        });
      });
      modal.querySelector('#vote-submit').addEventListener('click', () => {
        if (!picked.length) { Y.toast('请至少选择 1 个选项'); return; }
        if (picked.length > vote.maxChoices) { Y.toast(`最多选 ${vote.maxChoices} 项`); return; }
        vote.ballots[me().name] = picked.slice();
        Y.closeModal();
        Y.toast(ballot.length ? '投票已更新' : '投票成功');
        render();
      });
    }

    function confirmWithdraw(vote) {
      const modal = Y.openModal('撤回投票', '<p>撤回后本次投票不再计入你的选票，截止前还可重新投票。确认撤回？</p>',
        '<button class="btn btn-primary" id="withdraw-ok" style="background:#dc2626;border-color:#dc2626">撤回</button><button class="btn btn-ghost" data-close-modal>取消</button>');
      modal.querySelector('#withdraw-ok').addEventListener('click', () => {
        delete vote.ballots[me().name];
        Y.closeModal();
        Y.toast('已撤票');
        render();
      });
    }

    function openCreate() {
      // 原型演示：仅管理员入口；正式口径为 B14 发起（VOT-06）。
      const body = `
        <label class="field"><span>标题（1–64 字）</span><input class="input" id="vc-title" maxlength="64" placeholder="如：下赛季球衣主色"></label>
        <label class="field"><span>描述（≤500 字，可选）</span><textarea class="input" id="vc-desc" maxlength="500" rows="2"></textarea></label>
        <label class="field"><span>截止时间</span><input class="input" id="vc-deadline" type="datetime-local"></label>
        <label class="field"><span>最多可选（maxChoices）</span><input class="input" id="vc-max" type="number" value="1" min="1"></label>
        <div id="vc-options">
          <input class="input" data-vc-option placeholder="选项 1">
          <input class="input" data-vc-option placeholder="选项 2">
        </div>
        <button class="btn btn-ghost btn-sm" id="vc-add" style="margin-top:8px">+ 添加选项（最多 10 个）</button>
        <p class="muted small" style="margin-top:8px">选项图每选项至多 1 张（≤5 MiB，原型略）；创建即发布并通知全体正式球员与管理员（通知 15）。</p>`;
      const modal = Y.openModal('发起投票（演示，正式入口在 B14）', body,
        '<button class="btn btn-primary" id="vc-submit">创建并发布</button><button class="btn btn-ghost" data-close-modal>取消</button>');
      const optionBoxes = () => modal.querySelectorAll('[data-vc-option]');
      modal.querySelector('#vc-add').addEventListener('click', () => {
        if (optionBoxes().length >= 10) { Y.toast('选项最多 10 个'); return; }
        const input = document.createElement('input');
        input.className = 'input';
        input.placeholder = `选项 ${optionBoxes().length + 1}`;
        input.dataset.vcOption = '1';
        input.style.marginTop = '8px';
        modal.querySelector('#vc-options').appendChild(input);
      });
      modal.querySelector('#vc-submit').addEventListener('click', () => {
        const title = modal.querySelector('#vc-title').value.trim();
        const deadline = modal.querySelector('#vc-deadline').value;
        const maxChoices = Number(modal.querySelector('#vc-max').value || '1');
        const labels = Array.from(optionBoxes()).map((x) => x.value.trim()).filter(Boolean);
        if (!title) { Y.toast('标题不能为空'); return; }
        if (!deadline) { Y.toast('截止时间必填'); return; }
        if (labels.length < 2 || labels.length > 10) { Y.toast('选项需 2–10 个'); return; }
        if (maxChoices < 1 || maxChoices > labels.length) { Y.toast('maxChoices 须在 1–选项数之间'); return; }
        votes.unshift({
          id: nextVoteId++,
          title,
          description: modal.querySelector('#vc-desc').value.trim(),
          status: 'ONGOING',
          deadline: deadline.replace('T', ' '),
          maxChoices,
          createdAt: '2026-11-28 15:00',
          options: labels.map((label) => ({ id: nextOptionId++, label, image: false })),
          ballots: {}
        });
        Y.closeModal();
        Y.toast('已创建并发布，通知 15 已发（演示）');
        scope = 'ongoing';
        openId = 0;
        render();
      });
    }

    function render() {
      const vote = openId ? voteById(openId) : null;
      const isDetail = Boolean(vote);
      const filters = `
        <div class="schedule-filters" style="margin-bottom:12px">
          <label class="filter-field"><span>范围</span><select class="input input-sm" data-vote-filter="scope">
            ${[['ongoing', '进行中'], ['finished', '已结束'], ['all', '全部']].map(([key, label]) =>
              `<option value="${key}"${scope === key ? ' selected' : ''}>${label}</option>`).join('')}
          </select></label>
          <label class="filter-field"><span>状态</span><select class="input input-sm" data-vote-filter="status">
            ${[['ALL', '全部'], ['ONGOING', '进行中'], ['CLOSED', '已结束'], ['CANCELLED', '已取消']].map(([key, label]) =>
              `<option value="${key}"${statusFilter === key ? ' selected' : ''}>${label}</option>`).join('')}
          </select></label>
          <label class="filter-field"><span>月份</span><input class="input input-sm" type="month" data-vote-filter="month" value="${monthFilter}"></label>
          <label class="filter-field"><span>自定义时间（起）</span><input class="input input-sm" type="date" data-vote-filter="startDate" value="${startDateFilter}"></label>
          <label class="filter-field"><span>自定义时间（止）</span><input class="input input-sm" type="date" data-vote-filter="endDate" value="${endDateFilter}"></label>
        </div>`;
      host.innerHTML = `
        <div class="container section">
          <div class="between"><div><h1 style="margin:0">投票</h1><p class="muted">队内征集与评选 · 实名投票 · 截止即终态</p></div>
            ${isAdmin() ? '<button class="btn btn-primary btn-sm" data-create>发起投票</button>' : ''}</div>
        </div>
        <div class="container section">
          ${canView() ? (isDetail ? detailHtml(vote) : filters + listHtml()) : gateHtml()}
        </div>`;
      const scopeFilter = $('[data-vote-filter="scope"]', host);
      if (scopeFilter) {
        scopeFilter.addEventListener('change', () => {
          scope = scopeFilter.value;
          openId = 0;
          render();
        });
      }
      const statusSelect = $('[data-vote-filter="status"]', host);
      if (statusSelect) {
        statusSelect.addEventListener('change', () => {
          statusFilter = statusSelect.value;
          openId = 0;
          render();
        });
      }
      const monthInput = $('[data-vote-filter="month"]', host);
      if (monthInput) {
        monthInput.addEventListener('change', () => {
          monthFilter = monthInput.value;
          // 月份与自定义时间互斥：选择月份即清空日期范围。
          startDateFilter = '';
          endDateFilter = '';
          openId = 0;
          render();
        });
      }
      const startInput = $('[data-vote-filter="startDate"]', host);
      if (startInput) {
        startInput.addEventListener('change', () => {
          startDateFilter = startInput.value;
          monthFilter = '';
          openId = 0;
          render();
        });
      }
      const endInput = $('[data-vote-filter="endDate"]', host);
      if (endInput) {
        endInput.addEventListener('change', () => {
          endDateFilter = endInput.value;
          monthFilter = '';
          openId = 0;
          render();
        });
      }
      $$('[data-open]', host).forEach((button) => button.addEventListener('click', () => {
        openId = Number(button.dataset.open);
        render();
      }));
      $$('[data-ballot]', host).forEach((button) => button.addEventListener('click', () => {
        const target = voteById(Number(button.dataset.ballot));
        if (target && effStatus(target) === 'ONGOING') openBallot(target);
      }));
      $$('[data-withdraw]', host).forEach((button) => button.addEventListener('click', () => {
        const target = voteById(Number(button.dataset.withdraw));
        if (target && effStatus(target) === 'ONGOING') confirmWithdraw(target);
      }));
      const create = $('[data-create]', host);
      if (create) create.addEventListener('click', openCreate);
    }

    render();
  }
})();

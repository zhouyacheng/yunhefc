(function () {
  const Y = window.YHFC;
  const $ = (selector, root) => (root || document).querySelector(selector);
  const esc = Y.escapeHtml;

  document.addEventListener('DOMContentLoaded', () => {
    if (document.body.dataset.page === 'player') initPlayer();
  });

  // 原型演示（02 §5.19 C18 / P-202）：球员个人比赛数据，公开只读。
  function initPlayer() {
    const host = $('#player-content');
    if (!host) return;

    const params = new URLSearchParams(location.search);
    const playerId = Number(params.get('id'));
    const player = Y.state.players.find(
      (item) => item.id === playerId && item.type === 'PLAYER' && item.status === 'ACTIVE'
    );
    if (!player) {
      host.innerHTML = `<div class="container section">
        <div class="empty-state card"><h2>球员不存在或未公开</h2><p class="muted">请从球队页重新选择球员。</p><a class="btn btn-secondary" href="team.html">返回球队</a></div>
      </div>`;
      return;
    }

    const currentYear = Y.currentSeason();
    const requested = params.get('season') || '';
    let season = /^\d{4}$/.test(requested) ? requested : currentYear;

    function seasonOptions() {
      const seasons = new Set([currentYear, season]);
      (Y.state.matches || []).forEach((match) => {
        seasons.add(Y.seasonKeyOf(match));
      });
      return Array.from(seasons).sort().reverse();
    }

    function seasonOf(match) {
      return Y.seasonKeyOf(match);
    }

    function rows() {
      return (Y.state.matches || [])
        .filter(
          (match) =>
            match.status === 'FINISHED' &&
            seasonOf(match) === season &&
            (match.registrations || []).some(
              (registration) =>
                registration.playerId === player.id && registration.status === 'CONFIRMED'
            )
        )
        .sort((a, b) => (new Date(b.start) - new Date(a.start))
          || Number(String(b.id).replace(/\D/g, '')) - Number(String(a.id).replace(/\D/g, '')))
        .map((match) => {
          const events = match.events || [];
          const goals = events.filter(
            (event) => event.type === 'GOAL' && event.playerId === player.id
          ).length;
          const assists = events.filter(
            (event) => event.type === 'GOAL' && event.assistId === player.id
          ).length;
          const names = Y.teamNames(match);
          const score = Y.effectiveScore(match);
          const hasScore = score.home !== null && score.home !== undefined
            && score.away !== null && score.away !== undefined;
          return {
            match,
            dateText: String(match.start || '').slice(0, 10) || '—',
            infoText: Y.matchOrdinalLabel(match),
            homeName: names.home,
            awayName: names.away,
            scoreValue: hasScore ? `${score.home} : ${score.away}` : 'VS',
            scoreText: hasScore
              ? `${names.home} ${score.home}:${score.away} ${names.away}`
              : `${names.home} VS ${names.away}`,
            goals,
            assists
          };
        });
    }

    function syncUrl() {
      const url = new URL(location.href);
      if (season === currentYear) url.searchParams.delete('season');
      else url.searchParams.set('season', season);
      history.replaceState(null, '', url);
    }

    function render() {
      const items = rows();
      host.innerHTML = `<div class="container section player-detail">
        <a class="back-link" href="team.html?season=${encodeURIComponent(season)}">← 返回球队</a>
        <div class="player-detail__head card">
          <div class="player-detail__identity">
            ${Y.avatar(player, 'xl')}
            <div>
              <span class="eyebrow">PLAYER</span>
              <h1>${esc(player.name)}</h1>
              <p class="muted">#${player.jersey ?? '—'} · ${Y.positionLabel(player.position)} · ${esc(player.region || '—')}</p>
              <div class="player-stars">${Y.stars(player.skill)}</div>
              ${player.remark ? `<p class="muted small">${esc(player.remark)}</p>` : ''}
            </div>
          </div>
          <div class="player-stats player-detail__stats">
            <span><b>${items.length}</b><small>出场</small></span>
            <span><b>${items.reduce((sum, row) => sum + row.goals, 0)}</b><small>进球</small></span>
            <span><b>${items.reduce((sum, row) => sum + row.assists, 0)}</b><small>助攻</small></span>
          </div>
        </div>
        <div class="section-head player-log__head">
          <h2>比赛信息</h2>
          <div class="season-switch">
            <label class="season-switch__label" for="player-season">赛季</label>
            <span class="season-switch__control">
              <select id="player-season">${seasonOptions().map((item) => `<option value="${item}"${item === season ? ' selected' : ''}>${item}</option>`).join('')}</select>
              <span class="season-switch__chevron" aria-hidden="true"></span>
            </span>
          </div>
        </div>
        ${items.length ? `<div class="player-match-table">
          <div class="player-match-table__head muted small" aria-hidden="true"><span>日期</span><span>对阵</span><span>进球</span><span>助攻</span></div>
          ${items.map((row) => `<a class="player-match-row" href="match.html?id=${row.match.id}">
            <div class="player-match-row__info"><strong>${row.dateText}</strong><span class="muted small">${esc(row.infoText)}</span></div>
            <div class="match-card-teams player-match-row__fixture">
              <span class="team-name">${esc(row.homeName)}</span>
              <span class="match-score">${esc(row.scoreValue)}</span>
              <span class="team-name">${esc(row.awayName)}</span>
            </div>
            <div class="player-match-row__stat">${row.goals}</div>
            <div class="player-match-row__stat">${row.assists}</div>
          </a>`).join('')}
        </div>` : ''}
      </div>`;
      const select = $('#player-season', host);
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
})();

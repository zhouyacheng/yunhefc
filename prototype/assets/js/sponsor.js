(function () {
  const Y = window.YHFC;
  const $ = (selector, root) => (root || document).querySelector(selector);
  const esc = Y.escapeHtml;

  document.addEventListener('DOMContentLoaded', () => {
    if (document.body.dataset.page === 'sponsor') initSponsors();
  });

  // 原型演示（02 §5.17 C16）：公开赞助墙，免登录；三级固定、组内手动排序；
  // 白金为整行大卡、黄金为整行卡、特别支持为两列小卡；简介非空即展示；纯展示无跳转（P-187）。
  function initSponsors() {
    const host = $('#sponsor-content');
    if (!host) return;
    Y.renderHeader();

    function render() {
      const sponsors = (Y.state.sponsors || [])
        .slice()
        .sort((a, b) => Number(a.tier) - Number(b.tier)
          || Number(a.sortOrder) - Number(b.sortOrder)
          || Number(a.id) - Number(b.id));
      const groups = Y.SPONSOR_TIERS
        .map((tier) => ({ ...tier, items: sponsors.filter((item) => Number(item.tier) === tier.code) }))
        .filter((group) => group.items.length);

      host.innerHTML = `<section class="container section sponsor-page">
        <header class="sponsor-head"><h1>赞助商</h1></header>
        ${groups.length
          ? groups.map((group) => `
            <section class="sponsor-group">
              <span class="sponsor-tier sponsor-tier--${group.code}">${esc(group.label)}</span>
              <div class="sponsor-grid sponsor-grid--${group.code}">
                ${group.items.map((item) => sponsorCard(item, group.code)).join('')}
              </div>
            </section>`).join('')
          : '<div class="empty-state card"><h2>暂无赞助商</h2><p class="muted">管理员在后台添加赞助商后会展示在这里。</p></div>'}
      </section>`;
    }

    function sponsorCard(item, tier) {
      const description = String(item.description || '').trim();
      const logo = item.logoUrl
        ? `<img src="${esc(item.logoUrl)}" alt="${esc(item.name)}">`
        : `<span style="color:${esc(item.logoColor || '#0f766e')}">${esc(item.logoText || item.name)}</span>`;
      return `<article class="sponsor-card sponsor-card--${tier}">
        <div class="sponsor-logo">${logo}</div>
        <h3>${esc(item.name)}</h3>
        ${description ? `<p class="sponsor-desc">${esc(description)}</p>` : ''}
      </article>`;
    }

    render();
  }
})();

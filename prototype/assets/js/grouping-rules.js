(function () {
  const Y = window.YHFC;
  const $ = (selector, root) => (root || document).querySelector(selector);
  const esc = Y.escapeHtml;

  // 原型演示（02 §5.22 C21、06 §303）：公开只读；口语化规则数据与卡片 HTML 单源在 grouping.js（管理端 B06 规则说明使用同文件技术口径数据）。
  document.addEventListener('DOMContentLoaded', () => {
    if (document.body.dataset.page !== 'grouping-rules') return;
    const host = $('#grouping-rules-content');
    if (!host) return;
    host.innerHTML = `<div class="container section">
      <header class="section-head"><div><span class="eyebrow">GROUPING RULES</span><h1>分组规则</h1><p class="muted">队内分组可选的三种规则与计算方式</p></div></header>
      <p class="card muted small" style="line-height:1.7">${esc(Y.GROUPING_RULES_NOTE)}</p>
      ${Y.GROUPING_STRATEGY_RULES.map((rule) => Y.groupingRuleCardHtml(rule, 'h3')).join('')}
    </div>`;
  });
})();

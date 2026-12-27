<script setup lang="ts">
import {
  GROUPING_RULES_NOTE,
  GROUPING_STRATEGY_RULES,
  GROUPING_STRATEGY_TEXT,
} from '@yunhefc/shared';

/** C21 分组规则（02 §5.22、06 §303）：公开只读静态说明，不做登录门禁、不提供分享与导出。 */
</script>

<template>
  <section class="page">
    <header class="page-head">
      <p class="eyebrow">GROUPING RULES</p>
      <h1>分组规则</h1>
      <p class="muted">队内分组可选的三种规则与计算方式</p>
    </header>

    <p class="card grouping-rules__note" data-testid="grouping-rules-note">{{ GROUPING_RULES_NOTE }}</p>

    <div class="grouping-rules">
      <article
        v-for="rule in GROUPING_STRATEGY_RULES"
        :key="rule.code"
        class="card grouping-rule"
        :data-strategy="rule.code"
      >
        <header class="grouping-rule__head">
          <h2>{{ GROUPING_STRATEGY_TEXT[rule.code] }}</h2>
          <span v-if="rule.isDefault" class="grouping-rule__default">
            默认
          </span>
        </header>
        <p class="grouping-rule__summary">{{ rule.summary }}</p>
        <ul class="grouping-rule__points">
          <li v-for="point in rule.points" :key="point">{{ point }}</li>
        </ul>
        <ol class="grouping-rule__steps">
          <li v-for="(step, index) in rule.steps" :key="step.title" class="grouping-rule__step">
            <span class="grouping-rule__index" aria-hidden="true">{{ index + 1 }}</span>
            <div>
              <strong>{{ step.title }}</strong>
              <p class="muted small">{{ step.detail }}</p>
            </div>
          </li>
        </ol>
      </article>
    </div>
  </section>
</template>

<style scoped>
.grouping-rules__note {
  margin-bottom: 16px;
  color: var(--yh-muted);
  font-size: 13px;
  line-height: 1.7;
}

.grouping-rules {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.grouping-rule__head {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
}

.grouping-rule__head h2 {
  margin: 0;
  font-size: 17px;
}

.grouping-rule__default {
  padding: 2px 8px;
  border: 1px solid var(--yh-green);
  border-radius: 999px;
  color: var(--yh-green);
  font-size: 12px;
  font-weight: 600;
}

.grouping-rule__summary {
  margin: 8px 0 10px;
  font-size: 14px;
  font-weight: 600;
}

.grouping-rule__points {
  margin: 0 0 14px;
  padding-left: 18px;
  color: var(--yh-muted);
  font-size: 13px;
  line-height: 1.7;
}

.grouping-rule__steps {
  display: flex;
  flex-direction: column;
  gap: 10px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.grouping-rule__step {
  display: flex;
  gap: 10px;
  align-items: flex-start;
}

.grouping-rule__index {
  display: inline-flex;
  flex: none;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  border-radius: 50%;
  background: var(--yh-green-soft);
  color: var(--yh-green-ink);
  font-size: 12px;
  font-weight: 700;
}

.grouping-rule__step strong {
  font-size: 14px;
}

.grouping-rule__step p {
  margin: 2px 0 0;
  line-height: 1.6;
}
</style>

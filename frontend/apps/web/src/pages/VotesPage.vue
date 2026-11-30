<script setup lang="ts">
import type { VoteSummary } from '@yunhefc/shared';
import { formatDateTime } from '@yunhefc/shared';
import { usePagedFeed } from '@yunhefc/shared/use-paged-feed';
import { Button, Empty, Loading, Pagination, Tag } from 'vant';
import { onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';

import AccessGate from '../components/AccessGate.vue';
import MonthRangeFilter from '../components/MonthRangeFilter.vue';
import type { TimeForm } from '../features/common/time-filter';
import { listVotes } from '../features/vote/api';
import {
  VOTE_PAGE_SIZE_OPTIONS,
  VOTE_SCOPE_OPTIONS,
  VOTE_STATUS_FILTER_OPTIONS,
  ballotStateText,
  voteBadgeText,
  voteBadgeTone,
  voteScopeFromQuery,
  voteStatusFilterOf,
  type VoteScope,
  type VoteStatusFilter,
} from '../features/vote/presentation';
import { useVoteAccess } from '../features/vote/useVoteAccess';

const route = useRoute();
const router = useRouter();
const { state: access, ensureLoaded } = useVoteAccess();

const scope = ref<VoteScope>(voteScopeFromQuery(route.query.scope));
const statusFilter = ref<VoteStatusFilter>('');
const timeFilter = ref<TimeForm>({ month: '', startDate: '', endDate: '' });

/** P-178：范围 + 有效状态 + 截止时间（月份与自定义时间互斥由 MonthRangeFilter 保证）。 */
function currentFilters() {
  return {
    scope: scope.value,
    ...(statusFilter.value === '' ? {} : { status: statusFilter.value }),
    ...(timeFilter.value.month ? { month: timeFilter.value.month } : {}),
    ...(timeFilter.value.startDate && timeFilter.value.endDate
      ? { startDate: timeFilter.value.startDate, endDate: timeFilter.value.endDate }
      : {}),
  };
}

/** 筛选 token：key 变更触发清空重取；fetchPage 读 live 筛选。 */
function filtersKey(): string {
  return JSON.stringify([scope.value, statusFilter.value, timeFilter.value]);
}

const feed = usePagedFeed<VoteSummary>({
  fetchPage: ({ page, pageSize }) => listVotes({ ...currentFilters(), page, pageSize }),
  initialKey: filtersKey(),
  pageSize: VOTE_PAGE_SIZE_OPTIONS[0],
  pageSizes: [...VOTE_PAGE_SIZE_OPTIONS],
  errorText: '投票加载失败，请稍后重试',
});
const { items, page, pageSize, total, loading, error } = feed;

function reload(): void {
  feed.setKey(filtersKey());
}

/** 范围写回 URL（默认进行中省略），刷新与前进后退保持一致。 */
function syncQuery(): void {
  const query: Record<string, string> = {};
  if (scope.value !== 0) {
    query.scope = String(scope.value);
  }
  void router.replace({ path: '/votes', query });
}

/** 响应浏览器前进/后退：URL 变化后回填范围并重取数据。 */
function applyRouteState(): void {
  const next = voteScopeFromQuery(route.query.scope);
  if (next === scope.value) {
    return;
  }
  scope.value = next;
  if (access.value === 'ok') {
    feed.setKey(filtersKey());
  }
}

watch(
  () => route.query.scope,
  () => applyRouteState(),
);

function selectScope(next: VoteScope): void {
  if (scope.value === next) {
    return;
  }
  scope.value = next;
  syncQuery();
  feed.setKey(filtersKey());
}

function onScopeChange(event: Event): void {
  selectScope(voteScopeFromQuery((event.target as HTMLSelectElement).value));
}

function onStatusChange(event: Event): void {
  statusFilter.value = voteStatusFilterOf((event.target as HTMLSelectElement).value);
  reload();
}

function onPageChange(next: number): void {
  void feed.setPage(next);
}

function onPageSizeChange(event: Event): void {
  void feed.setPageSize(Number((event.target as HTMLSelectElement).value));
}

function openVote(vote: VoteSummary): void {
  void router.push(`/votes/${vote.id}`);
}

async function boot(): Promise<void> {
  await ensureLoaded();
  if (access.value === 'ok') {
    await feed.reload();
  }
}

onMounted(boot);
</script>

<template>
  <section class="page">
    <header class="page-head">
      <p class="eyebrow">VOTE</p>
      <h1>投票</h1>
      <p class="muted">队内征集与评选 · 实名投票 · 截止即终态</p>
    </header>

    <AccessGate
      :state="access"
      noun="投票"
      scope-text="投票"
      test-id-prefix="vote-list"
      @retry="boot"
    />

    <template v-if="access === 'ok'">
      <section class="schedule-filters">
        <label class="schedule-filter">
          <span>范围</span>
          <select :value="scope" aria-label="投票范围" @change="onScopeChange">
            <option
              v-for="option in VOTE_SCOPE_OPTIONS"
              :key="option.value"
              :value="option.value"
            >
              {{ option.label }}
            </option>
          </select>
        </label>
        <label class="schedule-filter">
          <span>状态</span>
          <select :value="statusFilter" aria-label="投票状态" @change="onStatusChange">
            <option
              v-for="option in VOTE_STATUS_FILTER_OPTIONS"
              :key="option.label"
              :value="option.value"
            >
              {{ option.label }}
            </option>
          </select>
        </label>
        <MonthRangeFilter v-model="timeFilter" @change="reload" />
      </section>

      <div v-if="loading" class="state"><Loading size="24">加载中…</Loading></div>

      <div v-else-if="error" class="state">
        <p class="muted">{{ error }}</p>
        <Button size="small" type="primary" @click="feed.reload()">重试</Button>
      </div>

      <Empty v-else-if="!items.length" description="暂无投票" />

      <template v-else>
        <article
          v-for="vote in items"
          :key="vote.id"
          class="card vote-card"
          :data-vote-id="vote.id"
        >
          <div class="vote-card__head">
            <b>{{ vote.title }}</b>
            <Tag
              class="status-tag"
              :class="`status-tag--${voteBadgeTone(vote.status, vote.closed)}`"
            >
              {{ voteBadgeText(vote.status, vote.closed) }}
            </Tag>
          </div>
          <p class="muted small vote-card__meta">
            截止 {{ formatDateTime(vote.deadlineAt) }} · 创建
            {{ formatDateTime(vote.createdAt) }} · {{ vote.optionCount }} 个选项
          </p>
          <div class="vote-card__foot">
            <span class="muted small">
              已投 {{ vote.votedCount }} / 应投 {{ vote.eligibleCount }} · 我的投票：{{
                ballotStateText(vote.ballotState)
              }}
            </span>
            <Button size="small" type="primary" @click="openVote(vote)">
              {{ vote.status === 0 && !vote.closed ? '去投票' : '看结果' }}
            </Button>
          </div>
        </article>

        <footer class="page-footer">
          <label class="page-size">
            每页
            <select :value="pageSize" aria-label="投票每页条数" @change="onPageSizeChange">
              <option v-for="size in VOTE_PAGE_SIZE_OPTIONS" :key="size" :value="size">
                {{ size }}
              </option>
            </select>
            条
          </label>
          <Pagination
            :model-value="page"
            mode="simple"
            :total-items="total"
            :items-per-page="pageSize"
            @change="onPageChange"
          />
        </footer>
      </template>
    </template>
  </section>
</template>

<style scoped>
.vote-card {
  padding: 14px;
  margin-bottom: 12px;
}

.vote-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.vote-card__meta {
  margin: 6px 0;
}

.vote-card__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
</style>

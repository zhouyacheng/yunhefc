<script setup lang="ts">
import type { MatchSummary, Page } from '@yunhefc/shared';
import { usePagedFeed } from '@yunhefc/shared/use-paged-feed';
import { Button, Empty, Icon, Loading, Pagination, Popup } from 'vant';
import { onActivated, onBeforeUnmount, onDeactivated, onMounted, ref, watch } from 'vue';
import type { LocationQuery } from 'vue-router';
import { useRoute, useRouter } from 'vue-router';

import { api } from '../api/client';
import MatchCard from '../components/MatchCard.vue';
import ScheduleFilters from '../components/ScheduleFilters.vue';
import type { ScheduleForm, ScheduleQuery } from '../features/schedule/query';
import {
  PAGE_SIZE_OPTIONS,
  fromScheduleForm,
  parseScheduleQuery,
  resetScheduleQuery,
  serializeScheduleQuery,
  toMatchListQuery,
  toScheduleForm,
  withPage,
  withPageSize,
  withScheduleFilters,
} from '../features/schedule/query';

defineOptions({ name: 'SchedulePage' });

const route = useRoute();
const router = useRouter();

const appliedQuery = ref<ScheduleQuery>(parseScheduleQuery(route.query));
const form = ref<ScheduleForm>(toScheduleForm(appliedQuery.value));
/** 最近一次由 URL 决定的表单快照；用于区分用户编辑与程序性回写。 */
let appliedForm: ScheduleForm = { ...form.value };
/** URL 是筛选与分页的唯一事实源；fetchPage 读 appliedQuery，页码由响应回写 feed。 */
const listFeed = usePagedFeed<MatchSummary>({
  fetchPage: () =>
    api.get<Page<MatchSummary>>('/matches', { query: toMatchListQuery(appliedQuery.value) }),
  errorText: '加载失败，请稍后重试',
});
const { items: rows, total, loading, error } = listFeed;
const drawerOpen = ref(false);
const mobileQuery = window.matchMedia('(max-width: 760px)');
const isMobile = ref(mobileQuery.matches);
const AUTO_SEARCH_DELAY = 300;
let autoSearchTimer: number | undefined;

function syncViewport(event: MediaQueryListEvent): void {
  isMobile.value = event.matches;
  if (!isMobile.value) {
    drawerOpen.value = false;
  }
}

function isSameQuery(current: LocationQuery, next: Record<string, string>): boolean {
  const keys = Object.keys(current);
  if (keys.length !== Object.keys(next).length) {
    return false;
  }
  return keys.every((key) => current[key] === next[key]);
}

/** URL 是筛选与分页的唯一事实源；值未变化时不重复请求。 */
function navigate(next: ScheduleQuery): void {
  const query = serializeScheduleQuery(next);
  if (isSameQuery(route.query, query)) {
    return;
  }
  void router.replace({ query });
}

function sameForm(a: ScheduleForm, b: ScheduleForm): boolean {
  return (
    a.type === b.type &&
    a.venue === b.venue &&
    a.status === b.status &&
    a.month === b.month &&
    a.startDate === b.startDate &&
    a.endDate === b.endDate
  );
}

function cancelAutoSearch(): void {
  if (autoSearchTimer !== undefined) {
    window.clearTimeout(autoSearchTimer);
    autoSearchTimer = undefined;
  }
}

/** 条件变更即生效；移动端抽屉保持打开，由遮罩关闭。 */
function applyFilters(): void {
  navigate(withScheduleFilters(appliedQuery.value, fromScheduleForm(form.value)));
}

/** 回车立即生效，取消待执行的防抖。 */
function search(): void {
  cancelAutoSearch();
  applyFilters();
}

function reset(): void {
  const next = resetScheduleQuery(appliedQuery.value.pageSize);
  const nextForm = toScheduleForm(next);
  // URL 已是默认值时 navigate 不会进入 watcher，需同步清空未提交的表单草稿。
  appliedForm = nextForm;
  form.value = { ...nextForm };
  navigate(next);
}

function changePage(page: number): void {
  navigate(withPage(appliedQuery.value, page));
}

function changePageSize(event: Event): void {
  navigate(withPageSize(appliedQuery.value, Number((event.target as HTMLSelectElement).value)));
}

let active = true;
let activatedOnce = false;

function syncFromRoute(raw: Record<string, unknown>): void {
  cancelAutoSearch();
  appliedQuery.value = parseScheduleQuery(raw);
  const nextForm = toScheduleForm(appliedQuery.value);
  appliedForm = nextForm;
  form.value = { ...nextForm };
  void listFeed.reload();
}

function sameRouteQuery(raw: Record<string, unknown>): boolean {
  return (
    JSON.stringify(serializeScheduleQuery(parseScheduleQuery(raw))) ===
    JSON.stringify(serializeScheduleQuery(appliedQuery.value))
  );
}

watch(
  () => route.query,
  (raw) => {
    if (!active || route.path !== '/matches') {
      return;
    }
    syncFromRoute(raw);
  },
  { immediate: true },
);

onActivated(() => {
  active = true;
  const first = !activatedOnce;
  activatedOnce = true;
  if (first || route.path !== '/matches') {
    return;
  }
  // Tab 保活返回比赛页：URL 条件未变时直接复用已渲染列表，避免回到加载态。
  if (!sameRouteQuery(route.query)) {
    syncFromRoute(route.query);
  }
});

onDeactivated(() => {
  active = false;
  cancelAutoSearch();
  drawerOpen.value = false;
});

// 只有用户改动草稿才自动搜索；路由回写与重置只更新基线，不触发查询。
watch(
  form,
  () => {
    cancelAutoSearch();
    if (sameForm(form.value, appliedForm)) {
      return;
    }
    autoSearchTimer = window.setTimeout(() => {
      autoSearchTimer = undefined;
      applyFilters();
    }, AUTO_SEARCH_DELAY);
  },
  { deep: true },
);

onMounted(() => {
  mobileQuery.addEventListener('change', syncViewport);
});

onBeforeUnmount(() => {
  mobileQuery.removeEventListener('change', syncViewport);
});
</script>

<template>
  <section class="page">
    <header class="page-head">
      <p class="eyebrow">MATCHDAY</p>
      <h1>比赛</h1>
      <p class="muted">共 {{ total }} 场比赛 · 按开赛时间降序</p>
    </header>

    <Button
      v-if="isMobile"
      class="schedule-filters__trigger"
      size="small"
      icon="filter-o"
      @click="drawerOpen = true"
    >
      筛选
    </Button>

    <ScheduleFilters v-else v-model="form" @search="search" @reset="reset" />

    <Popup v-if="isMobile" v-model:show="drawerOpen" position="bottom" round>
      <div class="schedule-filters__drawer">
        <div class="card-head">
          <h2>筛选</h2>
        </div>
        <ScheduleFilters v-model="form" @search="search" @reset="reset" />
      </div>
    </Popup>

    <div v-if="loading" class="state"><Loading size="24">加载中…</Loading></div>

    <div v-else-if="error" class="state">
      <p class="muted">{{ error }}</p>
      <Button size="small" type="primary" @click="listFeed.reload()">重试</Button>
    </div>

    <div v-else-if="rows.length === 0" class="state schedule-empty">
      <Empty description="暂无符合条件的比赛" />
      <Button size="small" type="primary" plain @click="reset">重置筛选</Button>
    </div>

    <div v-else class="match-list">
      <RouterLink
        v-for="match in rows"
        :key="match.id"
        class="match-card-link"
        :to="`/matches/${match.id}`"
      >
        <MatchCard :match="match" />
      </RouterLink>
    </div>

    <footer v-if="!loading && !error && total > 0" class="match-pagination">
      <span class="match-pagination__total">共 {{ total }} 条</span>
      <label class="match-pagination__size">
        <select
          :value="appliedQuery.pageSize"
          name="pageSize"
          aria-label="每页条数"
          @change="changePageSize"
        >
          <option v-for="size in PAGE_SIZE_OPTIONS" :key="size" :value="size">
            {{ size }}条/页
          </option>
        </select>
      </label>
      <Pagination
        class="match-pagination__pager"
        :model-value="appliedQuery.page"
        mode="multi"
        :total-items="total"
        :items-per-page="appliedQuery.pageSize"
        @change="changePage"
      >
        <template #prev-text>
          <Icon name="arrow-left" aria-hidden="true" />
          <span class="sr-only">上一页</span>
        </template>
        <template #next-text>
          <Icon name="arrow" aria-hidden="true" />
          <span class="sr-only">下一页</span>
        </template>
      </Pagination>
    </footer>
  </section>
</template>

<style scoped>
/* 分页样式对齐管理端 Element Plus：总数、每页条数、页码与前后翻页居中一行。 */
.match-pagination {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  justify-content: center;
  margin-top: 20px;
  font-size: 12px;
  color: var(--yh-muted);
}

.match-pagination__total {
  color: var(--yh-muted);
  font-size: 12px;
  white-space: nowrap;
}

.match-pagination__size {
  display: inline-flex;
  align-items: center;
}

.match-pagination__size select {
  min-height: 32px;
  padding: 2px 8px;
  font-size: 12px;
  color: var(--yh-muted);
  background: var(--yh-surface-soft);
  border: 0;
  border-radius: 8px;
}

.match-pagination__pager {
  --van-pagination-font-size: 12px;
  --van-pagination-height: 32px;
  --van-pagination-item-width: 32px;
  --van-pagination-item-default-color: var(--yh-muted);
  --van-pagination-item-disabled-color: var(--yh-muted);
  --van-pagination-item-disabled-background: transparent;
  --van-pagination-disabled-opacity: 0.4;
}

.match-pagination__pager :deep(.van-pagination__items) {
  gap: 8px;
  justify-content: center;
}

.match-pagination__pager :deep(.van-pagination__item) {
  flex: none;
  min-width: 32px;
  height: 32px;
  padding: 0;
  color: var(--yh-muted);
  background: transparent;
  border-radius: 8px;
}

.match-pagination__pager :deep(.van-pagination__item)::after {
  display: none;
}

.match-pagination__pager :deep(.van-pagination__item button) {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: inherit;
  font-size: 12px;
  background: transparent;
}

.match-pagination__pager :deep(.van-pagination__item--active),
.match-pagination__pager :deep(.van-pagination__item--active:active) {
  color: var(--yh-green-ink);
  font-weight: 700;
  background: var(--yh-green-soft);
}

.match-pagination__pager :deep(.van-pagination__item:active) {
  color: var(--yh-green-ink);
  background: var(--yh-green-soft);
}

.match-pagination__pager :deep(.van-pagination__item--disabled),
.match-pagination__pager :deep(.van-pagination__item--disabled:active) {
  color: var(--yh-muted);
  background: transparent;
  opacity: 0.4;
}

.sr-only {
  position: absolute;
  width: 1px;
  height: 1px;
  padding: 0;
  margin: -1px;
  overflow: hidden;
  clip: rect(0, 0, 0, 0);
  white-space: nowrap;
  border: 0;
}

@media (max-width: 760px) {
  .match-pagination {
    gap: 6px;
  }

  .match-pagination__size {
    padding: 6px 0;
  }

  .match-pagination__pager {
    --van-pagination-height: 30px;
    --van-pagination-item-width: 28px;
    flex-basis: 100%;
  }

  .match-pagination__pager :deep(.van-pagination__items) {
    gap: 3px;
  }

  .match-pagination__pager :deep(.van-pagination__item) {
    min-width: 28px;
    height: 30px;
  }
}
</style>

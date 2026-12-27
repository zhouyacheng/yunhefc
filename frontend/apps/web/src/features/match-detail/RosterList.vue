<script setup lang="ts">
import type { RosterEntry, RosterSections } from './roster';
import { ATTENDANCE_STATUS_TEXT, attendanceSourceText, positionText } from '@yunhefc/shared';
import { Button, Loading } from 'vant';
import { computed } from 'vue';
import { RouterLink } from 'vue-router';

import { matchPlayerLinkProps } from './player-link';
import { guestPlayerIdSet } from './roster';

const props = defineProps<{
  sections: RosterSections;
  loading: boolean;
  error: string;
  attendanceError: string;
  adminUrl: string | null;
  season: string;
}>();

const emit = defineEmits<{
  retry: [];
  adminClick: [];
}>();

interface RosterGroupView {
  key: string;
  title: string;
  entries: RosterEntry[];
  empty: string;
  testid: string;
  linkable: boolean;
}

const groups = computed<RosterGroupView[]>(() => [
  {
    key: 'formal',
    title: '正式球员',
    entries: props.sections.formalConfirmed,
    empty: '暂无正式球员报名',
    testid: 'roster-formal',
    linkable: true,
  },
  {
    key: 'waitlist',
    title: '候补',
    entries: props.sections.formalWaitlist,
    empty: '暂无候补',
    testid: 'roster-waitlist',
    linkable: true,
  },
  {
    key: 'guest',
    title: '外挂',
    entries: props.sections.guestConfirmed,
    empty: '暂无外挂报名',
    testid: 'roster-guest',
    linkable: false,
  },
]);

const guestPlayerIds = computed(() => guestPlayerIdSet(props.sections));

function jerseyText(entry: RosterEntry): string {
  const jersey = entry.row.player.jersey;
  return jersey === null || jersey === undefined ? '—' : `#${jersey}`;
}

function attendanceText(entry: RosterEntry): string {
  if (!entry.attendance) {
    return '未记录';
  }
  const status = ATTENDANCE_STATUS_TEXT[entry.attendance.status] ?? entry.attendance.status;
  const source = attendanceSourceText(entry.attendance.status, entry.attendance.source);
  return source ? `${status} · ${source}` : `${status}`;
}

/** 外挂不进入公开球员页（PLR-10 仅返回正式且 ACTIVE），保持纯展示。 */
function rowLinkProps(entry: RosterEntry) {
  return matchPlayerLinkProps(entry.row.player, {
    season: props.season,
    guestIds: guestPlayerIds.value,
  });
}
</script>

<template>
  <section class="card roster-card">
    <div class="card-head">
      <h2>名单与考勤</h2>
      <span class="muted small">{{ sections.total }} 人</span>
    </div>

    <div class="roster-toolbar">
      <span class="muted small">按报名时间排序</span>
      <a
        v-if="adminUrl && !loading && !error"
        class="ghost-link"
        data-testid="roster-admin-link"
        :href="adminUrl"
        @click.prevent="emit('adminClick')"
      >
        管理报名
      </a>
    </div>

    <div v-if="loading" class="state state--inline">
      <Loading size="20">名单加载中…</Loading>
    </div>

    <div v-else-if="error" class="state state--inline">
      <p class="muted">{{ error }}</p>
      <Button size="small" @click="emit('retry')">重试</Button>
    </div>

    <template v-else>
      <p v-if="attendanceError" class="roster-warning">{{ attendanceError }}</p>

      <div
        v-for="group in groups"
        :key="group.key"
        class="roster-section"
        :class="`roster-section--${group.key}`"
        :data-testid="group.testid"
      >
        <div class="roster-section__head">
          <strong>{{ group.title }}</strong>
          <span class="muted small">{{ group.entries.length }} 人</span>
        </div>

        <component
          :is="group.linkable ? RouterLink : 'div'"
          v-for="entry in group.entries"
          :key="entry.row.player.id"
          class="roster-row"
          :class="{ 'roster-row--link': group.linkable }"
          v-bind="rowLinkProps(entry)"
          data-testid="roster-row"
          :data-player-id="entry.row.player.id"
        >
          <div class="roster-row__main">
            <strong>
              {{ entry.row.player.name }}
              <small class="muted">{{ jerseyText(entry) }}</small>
            </strong>
            <span class="muted small">{{ positionText(entry.row.player.position) }}</span>
          </div>
          <span v-if="entry.waitlistOrder" class="roster-order">
            候补第 {{ entry.waitlistOrder }} 顺位
          </span>
          <span class="roster-attendance" data-testid="roster-attendance">
            {{ attendanceText(entry) }}
          </span>
        </component>

        <p v-if="!group.entries.length" class="muted small">{{ group.empty }}</p>
      </div>
    </template>
  </section>
</template>

<style scoped>
.roster-card {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.roster-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.roster-warning {
  padding: 9px 10px;
  margin: 0;
  color: var(--yh-amber-ink);
  font-size: 13px;
  background: var(--yh-amber-soft);
  border-radius: var(--yh-radius-sm);
}

.roster-section {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding-top: 8px;
  border-top: 1px solid var(--yh-line);
}

.roster-section__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.roster-row {
  display: flex;
  gap: 10px;
  align-items: center;
  min-height: 44px;
  padding: 9px 10px;
  background: var(--yh-surface-soft);
  border-radius: var(--yh-radius-sm);
}

.roster-row__main {
  display: flex;
  flex: 1;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.roster-row__main strong {
  display: flex;
  gap: 6px;
  align-items: baseline;
}

.roster-order {
  color: var(--yh-amber);
  font-size: 12px;
  white-space: nowrap;
}

.roster-attendance {
  color: var(--yh-muted);
  font-size: 12px;
  text-align: right;
}
</style>

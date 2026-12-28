<script setup lang="ts">
import { ERROR_CODES, isApiError } from '@yunhefc/api-client';
import type { PlayerMatchesView } from '@yunhefc/shared';
import { positionText } from '@yunhefc/shared';
import { Button, Loading } from 'vant';
import { computed, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';

import { api } from '../api/client';
import SkillStars from '../components/SkillStars.vue';
import { toPositiveId } from '../features/common/ids';
import {
  buildPlayerMatchRows,
  type PlayerMatchRowView,
} from '../features/team/player-matches';
import { teamPath } from '../features/team/query';
import { useTeamSeason } from '../features/team/use-season';
import { avatarInitial, avatarSrc } from '../features/team/merge-stats';

const route = useRoute();
const router = useRouter();

const playerId = computed(() => toPositiveId(route.params.playerId));
const { season, seasonOptions, syncSeason, changeSeason } = useTeamSeason();
const view = ref<PlayerMatchesView | null>(null);
const loading = ref(true);
const error = ref('');
const avatarFailed = ref(false);
let requestSeq = 0;

const rows = computed<PlayerMatchRowView[]>(() => buildPlayerMatchRows(view.value));
const summary = computed(() =>
  rows.value.reduce(
    (total, row) => ({
      goals: total.goals + (Number(row.goals) || 0),
      assists: total.assists + (Number(row.assists) || 0),
    }),
    { goals: 0, assists: 0 },
  ),
);
const backPath = computed(() => teamPath(season.value));
const avatar = computed(() => (avatarFailed.value ? null : avatarSrc(view.value?.player.avatarUrl)));
const initial = computed(() => avatarInitial(view.value?.player.name ?? '?'));

async function load(): Promise<void> {
  const id = playerId.value;
  if (id === null) {
    void router.replace('/404');
    return;
  }
  const seq = ++requestSeq;
  const requestedSeason = season.value;
  loading.value = true;
  error.value = '';
  view.value = null;
  avatarFailed.value = false;

  try {
    const result = await api.get<PlayerMatchesView>(`/team/players/${id}/matches`, {
      query: { season: requestedSeason },
      redirectOnUnauthorized: false,
    });
    if (seq !== requestSeq || requestedSeason !== season.value) {
      return;
    }
    view.value = result;
  } catch (caught) {
    if (seq !== requestSeq || requestedSeason !== season.value) {
      return;
    }
    if (isApiError(caught) && caught.code === ERROR_CODES.NOT_FOUND) {
      void router.replace('/404');
      return;
    }
    error.value = isApiError(caught) ? caught.message : '加载失败，请稍后重试';
  } finally {
    if (seq === requestSeq) {
      loading.value = false;
    }
  }
}

watch(
  [() => route.params.playerId, () => route.query.season],
  () => {
    syncSeason(route.query.season);
    void load();
  },
  { immediate: true },
);
</script>

<template>
  <section class="page player-page">
    <div class="player-toolbar">
      <RouterLink class="back-link" :to="backPath">
        <span class="back-link__arrow" aria-hidden="true">←</span>
        返回球队
      </RouterLink>
    </div>

    <header v-if="view" class="player-detail-card">
      <div class="player-card__top">
        <img
          v-if="avatar"
          class="player-card__avatar player-card__avatar--lg"
          :src="avatar"
          alt=""
          loading="lazy"
          decoding="async"
          @error="avatarFailed = true"
        />
        <span
          v-else
          class="player-card__avatar player-card__avatar--fallback player-card__avatar--lg"
        >
          {{ initial }}
        </span>
        <span class="player-card__jersey player-card__jersey--lg">
          #{{ view.player.jersey ?? '—' }}
        </span>
      </div>

      <div class="player-card__body">
        <h1 class="player-card__name player-card__name--lg">{{ view.player.name }}</h1>
        <div class="player-card__meta muted small">
          <span>{{ positionText(view.player.position) }}</span>
          <span v-if="view.player.region">{{ view.player.region }}</span>
        </div>
        <p v-if="view.player.remark" class="player-card__remark">{{ view.player.remark }}</p>
        <div class="player-card__stars">
          <SkillStars :skill="view.player.skill" />
        </div>
        <div class="player-card__stats small">
          <span>出场 {{ rows.length }}</span>
          <span>进球 {{ summary.goals }}</span>
          <span>助攻 {{ summary.assists }}</span>
        </div>
      </div>
    </header>

    <section class="player-log" aria-labelledby="player-log-title">
      <div class="section-head player-log__head">
        <h2 id="player-log-title">比赛信息</h2>
        <div class="season-switch">
          <label class="season-switch__label" for="player-season">赛季</label>
          <span class="season-switch__control">
            <select id="player-season" :value="season" @change="changeSeason">
              <option v-for="option in seasonOptions" :key="option" :value="option">
                {{ option }}
              </option>
            </select>
            <span class="season-switch__chevron" aria-hidden="true"></span>
          </span>
        </div>
      </div>

      <div v-if="loading" class="state">
        <Loading size="24">加载中…</Loading>
      </div>

      <div v-else-if="error" class="state card">
        <p class="muted">{{ error }}</p>
        <Button size="small" type="primary" @click="load()">重试</Button>
      </div>

      <ol v-else-if="rows.length > 0" class="player-match-list">
        <li v-for="row in rows" :key="row.matchId">
          <RouterLink class="player-match-row" :to="`/matches/${row.matchId}`">
            <div class="player-match-row__when">
              <time :datetime="row.startAt">{{ row.dateText }}</time>
              <span class="muted small">{{ row.seasonText }}</span>
            </div>

            <div class="match-card__teams player-match-row__fixture">
              <span class="sr-only">{{ row.scoreText }}</span>
              <span aria-hidden="true">{{ row.homeTeamName }}</span>
              <strong aria-hidden="true">{{ row.scoreValue }}</strong>
              <span aria-hidden="true">{{ row.awayTeamName }}</span>
            </div>

            <div class="player-match-row__stats">
              <span class="stat" :class="{ 'stat--zero': row.goalsText === '0' }">
                <b>{{ row.goalsText }}</b>
                <small>进球</small>
              </span>
              <span class="stat" :class="{ 'stat--zero': row.assistsText === '0' }">
                <b>{{ row.assistsText }}</b>
                <small>助攻</small>
              </span>
            </div>
          </RouterLink>
        </li>
      </ol>
    </section>
  </section>
</template>

<style scoped>
.player-page {
  display: flex;
  flex-direction: column;
  gap: 18px;
  width: min(820px, 100%);
  margin: 0 auto;
}

.player-toolbar {
  display: flex;
}

.back-link {
  display: inline-flex;
  gap: 6px;
  align-items: center;
  min-height: 44px;
  color: var(--yh-green);
  font-size: 14px;
  font-weight: 600;
  text-decoration: none;
}

.back-link__arrow {
  font-size: 16px;
  line-height: 1;
}

.back-link:hover,
.back-link:focus-visible {
  text-decoration: underline;
}

.player-log__head {
  flex-wrap: wrap;
  align-items: center;
}

.season-switch {
  display: inline-flex;
  gap: 8px;
  align-items: center;
  height: 44px;
  padding: 0 12px 0 14px;
  color: var(--yh-muted);
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
  background: var(--yh-surface);
  border: 1px solid var(--yh-line);
  border-radius: 999px;
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.04);
  transition: border-color 0.15s ease, box-shadow 0.15s ease;
}

.season-switch:hover {
  border-color: var(--yh-green);
}

.season-switch:focus-within {
  border-color: var(--yh-green);
  box-shadow: var(--yh-focus-shadow);
}

.season-switch__label {
  padding-right: 8px;
  line-height: 1;
  cursor: pointer;
  border-right: 1px solid var(--yh-line);
}

.season-switch__control {
  position: relative;
  display: inline-flex;
  align-items: center;
}

.season-switch select {
  height: 44px;
  padding: 0 20px 0 0;
  color: var(--yh-ink);
  font: inherit;
  font-size: 13px;
  font-weight: 800;
  font-variant-numeric: tabular-nums;
  cursor: pointer;
  background: transparent;
  border: 0;
  border-radius: 999px;
  outline: none;
  appearance: none;
}

.season-switch:hover select,
.season-switch:focus-within select {
  color: var(--yh-green);
}

.season-switch__chevron {
  position: absolute;
  right: 2px;
  width: 6px;
  height: 6px;
  margin-top: -3px;
  pointer-events: none;
  border-right: 1.5px solid var(--yh-muted);
  border-bottom: 1.5px solid var(--yh-muted);
  transform: rotate(45deg);
}

.season-switch:hover .season-switch__chevron,
.season-switch:focus-within .season-switch__chevron {
  border-color: var(--yh-green);
}

.player-detail-card {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 16px;
  background: var(--yh-surface);
  border: 1px solid var(--yh-line);
  border-radius: var(--yh-radius);
  box-shadow: var(--yh-shadow-sm);
}

.player-card__top {
  display: flex;
  gap: 8px;
  align-items: center;
  justify-content: space-between;
}

.player-card__avatar {
  flex: none;
  width: 40px;
  height: 40px;
  border-radius: 50%;
  object-fit: cover;
  background: var(--yh-slate-soft);
}

.player-card__avatar--lg {
  width: 56px;
  height: 56px;
}

.player-card__avatar--fallback {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: var(--yh-green);
  font-weight: 800;
}

.player-card__avatar--fallback.player-card__avatar--lg {
  font-size: 20px;
}

.player-card__jersey {
  color: var(--yh-line);
  font-size: 24px;
  font-weight: 900;
  letter-spacing: -0.05em;
}

.player-card__jersey--lg {
  font-size: 32px;
}

.player-card__body {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
}

.player-card__name {
  margin: 0;
  font-size: 15px;
}

.player-card__name--lg {
  font-size: 22px;
  letter-spacing: -0.02em;
}

.player-card__meta {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 8px;
}

.player-card__remark {
  margin: 8px 0 0;
  color: var(--yh-muted);
  font-size: 13px;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.player-card__stars {
  color: var(--yh-gold);
  font-size: 12px;
  letter-spacing: 1px;
}

.player-card__stats {
  display: flex;
  gap: 12px;
  padding-top: 10px;
  margin-top: auto;
  color: var(--yh-muted);
  border-top: 1px dashed var(--yh-line);
}

.player-log {
  display: flex;
  flex-direction: column;
}

.player-match-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 0;
  margin: 0;
  list-style: none;
}

.player-match-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  gap: 10px 16px;
  padding: 14px 16px;
  color: inherit;
  text-decoration: none;
  background: var(--yh-surface);
  border: 1px solid var(--yh-line);
  border-radius: var(--yh-radius);
  box-shadow: var(--yh-shadow-sm);
  transition: border-color 0.15s ease;
}

.player-match-row:hover,
.player-match-row:focus-visible {
  border-color: var(--yh-green);
}

.player-match-row:focus-visible {
  outline: none;
  box-shadow: 0 0 0 3px rgba(22, 163, 74, 0.14);
}

.player-match-row__when {
  display: flex;
  grid-column: 1 / -1;
  gap: 8px;
  align-items: baseline;
  justify-content: space-between;
  min-width: 0;
}

.player-match-row__when time {
  font-size: 14px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}

.player-match-row__when span {
  overflow-wrap: anywhere;
  font-size: 11px;
}

.player-match-row__fixture {
  min-width: 0;
  margin: 0;
}

.player-match-row__stats {
  display: flex;
  gap: 16px;
  align-items: center;
}

.stat {
  display: flex;
  flex-direction: column;
  gap: 1px;
  align-items: center;
  min-width: 36px;
}

.stat b {
  font-size: 17px;
  font-weight: 800;
  font-variant-numeric: tabular-nums;
}

.stat small {
  color: var(--yh-muted);
  font-size: 10px;
}

.stat--zero b {
  color: var(--yh-muted);
  font-weight: 600;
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

@media (min-width: 640px) {
  .player-match-row {
    grid-template-columns: 160px minmax(0, 1fr) auto;
    align-items: center;
  }

  .player-match-row__when {
    grid-column: auto;
    flex-direction: column;
    align-items: flex-start;
    gap: 2px;
  }
}

@media (max-width: 420px) {
  .player-detail-card {
    padding: 14px;
  }

  .player-card__avatar--lg {
    width: 50px;
    height: 50px;
  }

  .player-card__jersey--lg {
    font-size: 28px;
  }

  .player-card__name--lg {
    font-size: 20px;
  }

  .player-match-row {
    gap: 8px 12px;
    padding: 12px 14px;
  }

  .stat {
    min-width: 30px;
  }
}
</style>

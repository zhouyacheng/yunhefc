<script setup lang="ts">
import { isApiError } from '@yunhefc/api-client';
import type { PlayerStats, TeamStats } from '@yunhefc/shared';
import { positionText } from '@yunhefc/shared';
import { Button, Empty, Loading } from 'vant';
import { computed, onActivated, onDeactivated, ref, watch } from 'vue';
import { useRoute } from 'vue-router';

import { api } from '../api/client';
import SeasonSwitch from '../components/SeasonSwitch.vue';
import SkillStars from '../components/SkillStars.vue';
import {
  avatarInitial,
  avatarSrc,
  groupByPosition,
  mergeTeamStats,
  type TeamPlayer,
  type TeamPlayersView,
} from '../features/team/merge-stats';
import { playerMatchesPath } from '../features/team/query';
import { useTeamSeason } from '../features/team/use-season';

defineOptions({ name: 'TeamPage' });

const route = useRoute();
const { season, seasonOptions, syncSeason, changeSeason } = useTeamSeason();
const roster = ref<TeamPlayer[]>([]);
const stats = ref<PlayerStats[]>([]);
const loading = ref(true);
const error = ref('');
const failedAvatars = ref<number[]>([]);
let requestSeq = 0;
let hasLoaded = false;
let active = true;
let activatedOnce = false;

const groups = computed(() => groupByPosition(mergeTeamStats(roster.value, stats.value)));

async function load(silent = false): Promise<void> {
  const seq = ++requestSeq;
  const requestedSeason = season.value;
  if (!silent) {
    loading.value = true;
    error.value = '';
    failedAvatars.value = [];
    stats.value = [];
  }

  // 统计允许延迟：不参与首屏等待，缺失时降级为 PLR-01 场次数与「—」。
  const statsRequest = api
    .get<TeamStats>('/team/stats', {
      query: { season: requestedSeason },
      redirectOnUnauthorized: false,
    })
    .catch(() => null);

  try {
    const players = await api.get<TeamPlayersView>('/team/players', {
      query: { all: true, season: requestedSeason },
      redirectOnUnauthorized: false,
    });
    if (seq !== requestSeq || requestedSeason !== season.value) {
      return;
    }
    roster.value = players.items;
    hasLoaded = true;
    loading.value = false;
    void statsRequest.then((view) => {
      if (seq === requestSeq && requestedSeason === season.value && view) {
        stats.value = view.items;
      }
    });
  } catch (caught) {
    if (seq !== requestSeq || requestedSeason !== season.value) {
      return;
    }
    // 静默刷新失败保留已展示名单；首次加载或切赛季失败进入错误态。
    if (!silent) {
      roster.value = [];
      stats.value = [];
      error.value = isApiError(caught) ? caught.message : '加载失败，请稍后重试';
    }
  } finally {
    if (seq === requestSeq) {
      loading.value = false;
    }
  }
}

watch(
  () => route.query.season,
  (raw) => {
    if (!active || route.path !== '/team') {
      return;
    }
    syncSeason(raw);
    void load();
  },
  { immediate: true },
);

onActivated(() => {
  active = true;
  const first = !activatedOnce;
  activatedOnce = true;
  if (first || route.path !== '/team') {
    return;
  }
  // 首次加载仍在途时不重复发起，让首屏请求正常完成。
  if (!hasLoaded && loading.value) {
    return;
  }
  // Tab 保活返回球队页：保留已展示名单静默刷新；赛季变化时正常加载新赛季。
  const previousSeason = season.value;
  syncSeason(route.query.season);
  if (season.value !== previousSeason) {
    void load();
  } else {
    void load(hasLoaded);
  }
});

onDeactivated(() => {
  active = false;
});

function onAvatarError(playerId: number): void {
  if (!failedAvatars.value.includes(playerId)) {
    failedAvatars.value = [...failedAvatars.value, playerId];
  }
}

function showAvatar(player: TeamPlayer): boolean {
  return avatarSrc(player.avatarUrl) !== null && !failedAvatars.value.includes(player.id);
}

</script>

<template>
  <section class="page">
    <header class="page-head team-head">
      <div>
        <p class="eyebrow">SQUAD</p>
        <h1>球队</h1>
      </div>
      <div class="team-head__side">
        <SeasonSwitch
          id="team-season"
          :value="season"
          :options="seasonOptions"
          @change="changeSeason"
        />
      </div>
    </header>

    <div v-if="loading" class="state"><Loading size="24">加载中…</Loading></div>

    <div v-else-if="error" class="state">
      <p class="muted">{{ error }}</p>
      <Button size="small" type="primary" @click="load()">重试</Button>
    </div>

    <div v-else-if="groups.length === 0" class="state">
      <Empty description="暂无球员" />
    </div>

    <template v-else>
      <div class="team-groups">
        <section v-for="group in groups" :key="group.position" class="team-group">
          <div class="team-group__head">
            <h2 class="team-group__title">
              <span>{{ positionText(group.position) }}</span>
              <span class="muted small">{{ group.players.length }} 人</span>
            </h2>
          </div>

          <div class="team-roster">
            <RouterLink
              v-for="player in group.players"
              :key="player.id"
              class="player-card"
              :to="playerMatchesPath(player.id, season)"
              :aria-label="`${player.name} 的比赛数据`"
            >
              <div class="player-card__top">
                <img
                  v-if="showAvatar(player)"
                  class="player-card__avatar"
                  :src="avatarSrc(player.avatarUrl) ?? undefined"
                  alt=""
                  loading="lazy"
                  decoding="async"
                  @error="onAvatarError(player.id)"
                />
                <span v-else class="player-card__avatar player-card__avatar--fallback">
                  {{ avatarInitial(player.name) }}
                </span>
                <span class="player-card__jersey">#{{ player.jersey ?? '—' }}</span>
              </div>

              <div class="player-card__body">
                <h3 class="player-card__name">{{ player.name }}</h3>

                <div class="player-card__meta muted small">
                  <span>{{ positionText(player.position) }}</span>
                  <span>{{ player.region || '—' }}</span>
                </div>

                <p v-if="player.remark" class="player-card__remark">{{ player.remark }}</p>

                <div class="player-card__stars">
                  <SkillStars :skill="player.skill" />
                </div>

                <div class="player-card__stats small">
                  <span>出场 {{ player.matchCount }}</span>
                  <span>进球 {{ player.goals ?? '—' }}</span>
                  <span>助攻 {{ player.assists ?? '—' }}</span>
                </div>
              </div>
            </RouterLink>
          </div>
        </section>
      </div>
    </template>
  </section>
</template>

<style scoped>
.team-head {
  display: flex;
  flex-wrap: wrap;
  gap: 12px 24px;
  align-items: flex-end;
  justify-content: space-between;
}

.team-head__side {
  display: flex;
  flex-direction: column;
  gap: 8px;
  align-items: flex-end;
}

.team-groups {
  display: flex;
  flex-direction: column;
  gap: 32px;
}

.team-group {
  display: block;
}

.team-group__head {
  display: flex;
  gap: 12px;
  align-items: baseline;
  justify-content: space-between;
  margin-bottom: 14px;
}

.team-group__title {
  display: flex;
  gap: 8px;
  align-items: baseline;
  margin: 0;
  font-size: 22px;
  letter-spacing: -0.02em;
}

.team-roster {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
}

.player-card {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 16px;
  color: inherit;
  text-decoration: none;
  cursor: pointer;
  background: var(--yh-surface);
  border: 1px solid var(--yh-line);
  border-radius: var(--yh-radius);
  box-shadow: var(--yh-shadow-sm);
}

.player-card:hover,
.player-card:focus-visible {
  border-color: var(--yh-green);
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

.player-card__avatar--fallback {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: var(--yh-green);
  font-weight: 800;
}

.player-card__jersey {
  color: var(--yh-line);
  font-size: 24px;
  font-weight: 900;
  letter-spacing: -0.05em;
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

@media (max-width: 1000px) {
  .team-roster {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}

@media (max-width: 760px) {
  .team-roster {
    grid-template-columns: 1fr;
  }
}
</style>

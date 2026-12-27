<script setup lang="ts">
import { isApiError, newIdempotencyKey } from '@yunhefc/api-client';
import { LEDGER_VIEW_ANY, hasBackendPermission, hasPermission } from '@yunhefc/permissions';
import type {
  ContentPost,
  HomeMenuKey,
  HomeMenuVisibility,
  MatchDetail,
  MatchSummary,
  MessagePublic,
  Page,
  Registration,
} from '@yunhefc/shared';
import {
  HOME_RECENT_POST_FETCH_PAGE_SIZE,
  HOME_RECENT_POST_LIMIT,
  allHomeMenusVisible,
  formatDayStartTime,
  matchStatusText,
  matchTypeText,
  seasonMatchText,
} from '@yunhefc/shared';
import { Button, Empty, Loading, Tag } from 'vant';
import { computed, onMounted, onUnmounted, ref, watch } from 'vue';
import { useRouter } from 'vue-router';

import crestUrl from '../assets/crest.png';
import { api } from '../api/client';
import ContentPostItem from '../components/ContentPostItem.vue';
import HomeNoticeBar from '../components/HomeNoticeBar.vue';
import MatchCard from '../components/MatchCard.vue';
import { adminUrl, openAdmin } from '../features/admin-handoff/admin-handoff';
import { isPending } from '../features/auth/user-status';
import { contentVisible } from '../features/content/access';
import { listPosts } from '../features/content/api';
import { dashboardVisible } from '../features/dashboard/access';
import { fixedGroupVisible } from '../features/fixedgroup/access';
import { homeCta, type HomeCtaResult } from '../features/home/cta';
import { loadHomeMenus } from '../features/home/menus';
import { listHomeMessages } from '../features/message/api';
import { queuePercent, scoreText, statusTone, winnerSide } from '../features/matches/presentation';
import { voteVisible } from '../features/vote/access';
import { useSessionStore } from '../stores/session';

const FEATURES = [{ icon: '🏆', title: '资产与荣誉', text: '器材台账、球队里程碑', badge: '二期' }];

const session = useSessionStore();
const router = useRouter();

/** 后台入口仅对具备任一后台权限的账号显示；与顶部导航入口共用同一套票据跳转。 */
const canEnterAdmin = computed(
  () => session.isAuthenticated && hasBackendPermission(session.permissions, session.user?.roles),
);
const adminEntryUrl = computed(() => adminUrl({ path: '/' }));
/** 最近动态（与 C14 同门禁）：仅登录的正式球员与管理员可见，待审核与外挂不展示。 */
const canViewContent = computed(() => contentVisible(session.user, session.permissions));
/** 投票入口：与动态同口径，仅登录的正式球员与管理员可见（P-175 转正，06 §198）。 */
const canViewVotes = computed(() => voteVisible(session.user, session.permissions));
/** 球队看板入口：仅持 dashboard:view:any 的正式球员与管理员可见（P-210）。 */
const canViewDashboard = computed(() => dashboardVisible(session.user, session.permissions));
/** 固定小组入口：仅登录的正式球员与管理员可见；从 C04 球队页迁移到首页（投票下方）。 */
const canViewFixedGroups = computed(() =>
  fixedGroupVisible(session.user, session.permissions),
);
/** 账本入口与 MP06 同口径：仅具备 ledger:view:any 且非待审核的账号显示。 */
const canViewLedger = computed(
  () =>
    !isPending(session.user?.status ?? 1) && hasPermission(session.permissions, LEDGER_VIEW_ANY),
);

/** 首页功能菜单显隐（P-232）：初始与读取失败时按全部展示兜底；loaded 用于等待 SET-03 后再决定是否请求最近动态。 */
const homeMenus = ref<HomeMenuVisibility>(allHomeMenusVisible());
const homeMenusLoaded = ref(false);

interface HomeEntry {
  key: HomeMenuKey;
  to: string;
  icon: string;
  title: string;
  allowed: boolean;
}

/** 最近比赛与最近动态之后依次为活动、账本、赞助、投票、看板、排行榜、相互配合、固定小组、分组规则入口；受 B09 首页功能菜单配置控制。 */
const homeEntries = computed(() => {
  const menus = homeMenus.value;
  const entries: HomeEntry[] = [
    { key: 'activities', to: '/activities', icon: '🎉', title: '活动', allowed: true },
    { key: 'ledger', to: '/ledger', icon: '💰', title: '账本', allowed: canViewLedger.value },
    { key: 'sponsors', to: '/sponsors', icon: '🤝', title: '赞助', allowed: true },
    { key: 'votes', to: '/votes', icon: '🗳️', title: '投票', allowed: canViewVotes.value },
    { key: 'dashboard', to: '/dashboard', icon: '📊', title: '看板', allowed: canViewDashboard.value },
    { key: 'leaderboards', to: '/leaderboards', icon: '🏅', title: '排行榜', allowed: true },
    { key: 'cooperation', to: '/cooperation', icon: '🔗', title: '相互配合', allowed: true },
    { key: 'fixedGroups', to: '/fixed-groups', icon: '👥', title: '固定小组', allowed: canViewFixedGroups.value },
    { key: 'groupingRules', to: '/grouping-rules', icon: '📋', title: '分组规则', allowed: true },
  ];
  return entries
    .filter((entry) => menus[entry.key] && entry.allowed)
    .map(({ to, icon, title }) => ({ to, icon, title }));
});

function onAdminEntry(event: MouseEvent): void {
  event.preventDefault();
  void openAdmin({ path: '/' });
}

const matches = ref<MatchSummary[]>([]);
const hero = ref<MatchDetail | null>(null);
const loading = ref(true);
const error = ref('');
const actionError = ref('');
const actionMessage = ref('');
const refreshFailed = ref(false);
const registering = ref(false);
const now = ref(Date.now());
let requestSeq = 0;
let deadlineTimer: ReturnType<typeof setInterval> | null = null;
const messages = ref<MessagePublic[]>([]);
let messageSeq = 0;
const recentPosts = ref<ContentPost[]>([]);
let postSeq = 0;

/** 最近动态仅对可查看内容的账号展示，并受 B09「动态」首页菜单开关控制；SET-03 加载完成前不请求，失败静默隐藏。 */
async function loadRecentPosts(): Promise<void> {
  const seq = ++postSeq;
  if (!homeMenusLoaded.value || !canViewContent.value || !homeMenus.value.posts) {
    recentPosts.value = [];
    return;
  }
  try {
    const result = await listPosts({ page: 1, pageSize: HOME_RECENT_POST_FETCH_PAGE_SIZE });
    if (seq !== postSeq) {
      return;
    }
    recentPosts.value = result.items.slice(0, HOME_RECENT_POST_LIMIT);
  } catch {
    if (seq === postSeq) {
      recentPosts.value = [];
    }
  }
}

watch(
  () => [homeMenusLoaded.value, canViewContent.value, homeMenus.value.posts] as const,
  () => {
    void loadRecentPosts();
  },
  { immediate: true },
);

/** 公告条仅登录可见：会话就绪后拉取，未登录不请求；失败静默。 */
async function loadMessages(): Promise<void> {
  const seq = ++messageSeq;
  try {
    const result = await listHomeMessages();
    if (seq !== messageSeq) {
      return;
    }
    messages.value = result.items;
  } catch {
    if (seq === messageSeq) {
      messages.value = [];
    }
  }
}

watch(
  () => session.isAuthenticated,
  (authenticated) => {
    if (!authenticated) {
      messageSeq += 1;
      messages.value = [];
      return;
    }
    void loadMessages();
  },
  { immediate: true },
);

const cta = computed<HomeCtaResult | null>(() => {
  const detail = hero.value;
  if (!detail) {
    return null;
  }
  return homeCta({
    authenticated: session.isAuthenticated,
    userStatus: session.user?.status ?? null,
    playerType: session.player?.type ?? null,
    matchStatus: detail.status,
    now: now.value,
    signupDeadline: detail.signupDeadline,
    queue: detail,
    myRegistration: detail.myRegistration ?? null,
  });
});

const heroWinner = computed(() => (hero.value ? winnerSide(hero.value) : null));

/** 仅清除静默刷新失败留下的错误，避免吞掉报名业务错误。 */
function clearRefreshError(): void {
  if (refreshFailed.value) {
    refreshFailed.value = false;
    actionError.value = '';
  }
}

/** silent=true 用于报名后的静默刷新，不打断当前 Hero。 */
async function load(silent = false): Promise<void> {
  const seq = ++requestSeq;
  if (!silent) {
    loading.value = true;
    error.value = '';
  }
  now.value = Date.now();

  try {
    const [page, menus] = await Promise.all([
      api.get<Page<MatchSummary>>('/matches', {
        query: { sort: 'startAt:desc', pageSize: 4 },
      }),
      loadHomeMenus(),
    ]);
    if (seq !== requestSeq) {
      return;
    }
    homeMenus.value = menus;
    homeMenusLoaded.value = true;
    // Hero 取全部比赛里开赛时间最大的一条；最近比赛取其后 3 场，不重复展示 Hero。
    const [first] = page.items;
    matches.value = page.items.filter((match) => match.id !== first?.id).slice(0, 3);
    if (!first) {
      hero.value = null;
      clearRefreshError();
      return;
    }

    const detail = await api.get<MatchDetail>(`/matches/${first.id}`);
    if (seq !== requestSeq) {
      return;
    }
    hero.value = detail;
    clearRefreshError();
  } catch (caught) {
    if (seq !== requestSeq) {
      return;
    }
    const message = isApiError(caught) ? caught.message : '加载失败，请稍后重试';
    if (silent) {
      actionError.value = message;
      refreshFailed.value = true;
    } else {
      error.value = message;
      matches.value = [];
      hero.value = null;
    }
  } finally {
    if (seq === requestSeq && !silent) {
      loading.value = false;
    }
  }
}

async function register(): Promise<void> {
  const detail = hero.value;
  if (!detail || registering.value) {
    return;
  }

  registering.value = true;
  actionError.value = '';
  actionMessage.value = '';
  refreshFailed.value = false;
  try {
    const result = await api.post<{ registration: Registration }>(
      `/matches/${detail.id}/registrations`,
      undefined,
      { idempotencyKey: newIdempotencyKey() },
    );
    actionMessage.value = result.registration.status === 1 ? '已加入候补' : '报名成功';
    await load(true);
  } catch (caught) {
    // 40902/40903/40905/42901 等业务错误原样展示后端 message。
    actionError.value = isApiError(caught) ? caught.message : '报名失败，请稍后重试';
  } finally {
    registering.value = false;
  }
}

function onCtaClick(): void {
  const current = cta.value;
  if (!current || current.disabled || registering.value) {
    return;
  }
  if (current.action === 'login') {
    void router.push({ name: 'login', query: { redirect: '/' } });
  } else if (current.action === 'view-detail' && hero.value) {
    void router.push(`/matches/${hero.value.id}`);
  } else if (current.action === 'register') {
    void register();
  }
}

onMounted(() => {
  void load();
  deadlineTimer = setInterval(() => {
    now.value = Date.now();
  }, 30_000);
});

onUnmounted(() => {
  if (deadlineTimer !== null) {
    clearInterval(deadlineTimer);
  }
});
</script>

<template>
  <section class="page">
    <HomeNoticeBar v-if="messages.length > 0" :messages="messages" />

    <div v-if="loading" class="state"><Loading size="24">加载中…</Loading></div>

    <div v-else-if="error" class="state">
      <p class="muted">{{ error }}</p>
      <Button size="small" type="primary" @click="load()">重试</Button>
    </div>

    <template v-else>
      <section v-if="hero && cta" class="home-hero">
        <div class="home-hero__inner">
          <div class="home-hero__copy">
            <div class="home-hero__copy-main">
              <p class="eyebrow">YUNHE FC · 2026</p>
              <h1>云河FC</h1>
              <div v-if="canEnterAdmin" class="home-hero__actions">
                <a data-testid="hero-admin-entry" :href="adminEntryUrl" @click="onAdminEntry">
                  <Button type="primary">管理后台</Button>
                </a>
              </div>
            </div>
            <img class="home-hero__crest" :src="crestUrl" alt="云河FC队徽" />
          </div>

          <article class="home-hero__card">
            <div class="home-hero__meta-row">
              <span class="home-hero__eyebrow">{{ matchTypeText(hero.type) }}</span>
              <Tag class="status-tag" :class="`status-tag--${statusTone(hero.status)}`">
                {{ matchStatusText(hero.status) }}
              </Tag>
            </div>

            <div class="home-hero__teams">
              <span :class="{ 'team-name--winner': heroWinner === 0 }">
                {{ hero.homeTeamName }}
              </span>
              <strong>{{ scoreText(hero) }}</strong>
              <span :class="{ 'team-name--winner': heroWinner === 1 }">
                {{ hero.awayTeamName }}
              </span>
            </div>

            <div class="home-hero__meta">
              <span>{{ formatDayStartTime(hero.startAt) }} · {{ hero.venue }}</span>
              <span class="home-hero__ordinal">{{ seasonMatchText(hero) }}</span>
            </div>

            <div class="hero-queue">
              <div class="hero-queue__item">
                <div class="hero-queue__row">
                  <span>正式</span>
                  <b>{{ hero.confirmedCount }} / {{ hero.capacity }}</b>
                </div>
                <div class="progress">
                  <i :style="{ width: `${queuePercent(hero.confirmedCount, hero.capacity)}%` }" />
                </div>
              </div>
              <div class="hero-queue__item">
                <div class="hero-queue__row">
                  <span>外挂</span>
                  <b>{{ hero.guestCount }} / {{ hero.guestCapacity }}</b>
                </div>
                <div class="progress">
                  <i :style="{ width: `${queuePercent(hero.guestCount, hero.guestCapacity)}%` }" />
                </div>
              </div>
              <div class="hero-queue__item">
                <div class="hero-queue__row">
                  <span>候补</span>
                  <b>{{ hero.waitlistCount }} / {{ hero.waitlistCapacity }}</b>
                </div>
                <div class="progress">
                  <i
                    :style="{
                      width: `${queuePercent(hero.waitlistCount, hero.waitlistCapacity)}%`,
                    }"
                  />
                </div>
              </div>
            </div>

            <Button
              type="primary"
              block
              :disabled="cta.disabled || registering"
              :loading="registering"
              @click="onCtaClick"
            >
              {{ cta.label }}
            </Button>

            <p v-if="cta.reason" class="hint">{{ cta.reason }}</p>
            <p v-if="actionMessage" class="hint">{{ actionMessage }}</p>
            <p v-if="actionError" class="action-error">
              {{ actionError }}
              <Button v-if="refreshFailed" size="mini" type="primary" plain @click="load(true)">
                重试刷新
              </Button>
            </p>

            <RouterLink class="ghost-link" :to="`/matches/${hero.id}`">查看比赛详情 →</RouterLink>
          </article>
        </div>
      </section>

      <div v-else class="card home-empty">
        <Empty description="暂无比赛" />
        <p class="muted small">还没有比赛记录，等管理员排期后这里会显示最近一场。</p>
        <RouterLink to="/matches">
          <Button size="small" type="primary">去比赛</Button>
        </RouterLink>
      </div>

      <section v-if="matches.length > 0" class="home-section">
        <div class="card-head">
          <h2>最近比赛</h2>
          <RouterLink class="ghost-link" to="/matches">全部比赛 →</RouterLink>
        </div>

        <div class="match-list">
          <RouterLink
            v-for="match in matches"
            :key="match.id"
            class="match-card-link"
            :to="`/matches/${match.id}`"
          >
            <MatchCard :match="match" />
          </RouterLink>
        </div>
      </section>

      <section v-if="recentPosts.length > 0" class="home-section home-posts">
        <div class="card-head">
          <h2>最近动态</h2>
          <RouterLink class="ghost-link" to="/posts">全部动态 →</RouterLink>
        </div>

        <div class="home-post-list">
          <RouterLink
            v-for="post in recentPosts"
            :key="post.id"
            class="card home-post"
            :to="`/posts?post=${post.id}`"
          >
            <ContentPostItem :post="post" compact />
          </RouterLink>
        </div>
      </section>

      <section v-if="homeEntries.length > 0" class="home-section home-entries">
        <div class="card-head">
          <h2>更多</h2>
        </div>

        <div class="home-entry-list">
          <RouterLink
            v-for="entry in homeEntries"
            :key="entry.to"
            class="card home-entry"
            :to="entry.to"
          >
            <span class="home-entry__icon" aria-hidden="true">{{ entry.icon }}</span>
            <span class="home-entry__title">{{ entry.title }}</span>
            <span class="home-entry__arrow" aria-hidden="true">→</span>
          </RouterLink>
        </div>
      </section>

      <section class="home-firepower">
        <div class="section-head">
          <div>
            <h2>二期能力</h2>
            <p>球队数据与运营能力将在二期上线。</p>
          </div>
        </div>

        <div class="feature-grid">
          <article v-for="feature in FEATURES" :key="feature.title" class="feature-card card">
            <span class="feature-icon" aria-hidden="true">{{ feature.icon }}</span>
            <h3>{{ feature.title }}</h3>
            <p>{{ feature.text }}</p>
            <Tag class="status-tag status-tag--soon">{{ feature.badge }}</Tag>
          </article>
        </div>
      </section>
    </template>
  </section>
</template>

<script setup lang="ts">
import { ERROR_CODES, isApiError } from '@yunhefc/api-client';
import type { MatchDetail } from '@yunhefc/shared';
import {
  formatDateTime,
  formatDateWithYear,
  formatTimeRange,
  inviteTypeText,
  seasonMatchText,
} from '@yunhefc/shared';
import { Button, Loading, Tag } from 'vant';
import { computed, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';

import { api } from '../api/client';
import logoUrl from '../assets/logo.png';
import {
  INVITE_TYPE,
  type InviteLandingState,
  activityIdOf,
  buildInviteActivityView,
  inviteInvalidText,
  inviteLandingState,
  matchInviteHint,
  remainingUsesText,
} from '../features/invite/invite-state';
import type { InviteAcceptResult, InviteLandingView } from '../features/invite/types';
import { toBrowserPath } from '../router';
import { hasSessionHint } from '../stores/session-hint';
import { useSessionStore } from '../stores/session';

const route = useRoute();
const router = useRouter();
const session = useSessionStore();

const token = computed(() => String(route.params.token ?? ''));
const invite = ref<InviteLandingView | null>(null);
const matchDetail = ref<MatchDetail | null>(null);
const loading = ref(true);
const error = ref('');
const actionError = ref('');
const accepting = ref(false);
const accepted = ref(false);
const invalidated = ref(false);
let requestSeq = 0;

const state = computed<InviteLandingState>(() =>
  invalidated.value
    ? 'invalid'
    : inviteLandingState({
        invite: invite.value,
        member: accepted.value || session.player?.type === 1,
      }),
);
const invalidText = computed(() => inviteInvalidText(invite.value));
const isMatchInvite = computed(() => invite.value?.type === INVITE_TYPE.MATCH);
const isActivityInvite = computed(() => invite.value?.type === INVITE_TYPE.ACTIVITY);
const activityView = computed(() =>
  invite.value ? buildInviteActivityView(invite.value) : null,
);
const matchTitle = computed(() => invite.value?.match?.title ?? matchDetail.value?.title ?? '比赛');
const matchStartAt = computed(
  () => invite.value?.match?.startAt ?? matchDetail.value?.startAt ?? undefined,
);
const matchEndAt = computed(
  () => invite.value?.match?.endAt ?? matchDetail.value?.endAt ?? undefined,
);
const matchVenue = computed(() => invite.value?.match?.venue ?? matchDetail.value?.venue ?? '待定');
const invalidTicket = computed(() => {
  const view = invite.value;
  if (!view) {
    return { title: '', when: '', season: '', where: '', meta: '' };
  }
  const meta = `邀请人 ${view.inviter?.name ?? '未知'} · 有效期至 ${formatDateTime(view.expiresAt)}`;
  if (isActivityInvite.value) {
    const activity = activityView.value;
    return {
      title: activity?.title ?? '活动',
      when: activity ? `${activity.dateText} ${activity.timeRangeText}` : '',
      season: activity?.typeText ?? '',
      where: activity?.location ?? '',
      meta,
    };
  }
  const match = isMatchInvite.value;
  return {
    title: match ? matchTitle.value : (view.team?.name ?? '云河FC'),
    when:
      match && matchStartAt.value
        ? `${formatDateWithYear(matchStartAt.value)} ${formatTimeRange(matchStartAt.value, matchEndAt.value)}`
        : '',
    season: match ? seasonMatchText(view.match) || seasonMatchText(matchDetail.value) : '',
    where: match ? matchVenue.value : '',
    meta,
  };
});
const matchHintText = computed(() => {
  const hint = matchInviteHint(matchDetail.value, Date.now());
  if (hint === 'closed') {
    return '报名已截止';
  }
  if (hint === 'full') {
    return '名额已满，接受后可进入比赛查看候补';
  }
  return '';
});

async function loadMatch(matchId: number, seq: number): Promise<void> {
  try {
    const detail = await api.get<MatchDetail>(`/matches/${matchId}`, {
      redirectOnUnauthorized: false,
    });
    if (seq === requestSeq) {
      matchDetail.value = detail;
    }
  } catch {
    // 名额、报名截止/锁定与赛季场次只是补充信息；失败时保留 INV-01 的时间与地点。
  }
}

async function load(): Promise<void> {
  const seq = ++requestSeq;
  loading.value = true;
  error.value = '';
  actionError.value = '';
  accepted.value = false;
  invalidated.value = false;
  invite.value = null;
  matchDetail.value = null;

  try {
    if (hasSessionHint() && !session.loaded) {
      await session.ensureLoaded().catch(() => undefined);
    }
    const result = await api.get<InviteLandingView>(`/invites/${encodeURIComponent(token.value)}`, {
      redirectOnUnauthorized: false,
    });
    if (seq !== requestSeq) {
      return;
    }
    invite.value = result;
    const matchId = result.matchId ?? result.match?.id ?? null;
    if (result.type === 1 && matchId !== null) {
      void loadMatch(matchId, seq);
    }
  } catch (caught) {
    if (seq !== requestSeq) {
      return;
    }
    if (isApiError(caught) && caught.code === ERROR_CODES.NOT_FOUND) {
      await router.replace('/404');
      return;
    }
    error.value = isApiError(caught) ? caught.message : '加载失败，请稍后重试';
  } finally {
    if (seq === requestSeq) {
      loading.value = false;
    }
  }
}

async function accept(): Promise<void> {
  const view = invite.value;
  if (!view || accepting.value) {
    return;
  }
  accepting.value = true;
  actionError.value = '';
  try {
    const result = await api.post<InviteAcceptResult>(
      `/invites/${encodeURIComponent(token.value)}/accept`,
    );
    accepted.value = true;
    const target = result.matchId ?? view.matchId;
    if (target !== null) {
      await router.push(`/matches/${target}`);
      return;
    }
    await session.refresh().catch(() => undefined);
  } catch (caught) {
    if (isApiError(caught)) {
      if (caught.code === ERROR_CODES.NOT_FOUND) {
        await router.replace('/404');
        return;
      }
      if (caught.code === ERROR_CODES.INVITE_UNAVAILABLE) {
        invalidated.value = true;
        return;
      }
      if (caught.code === ERROR_CODES.ACCOUNT_PENDING) {
        actionError.value = '账号待审核，暂无法接受邀请';
        return;
      }
    }
    actionError.value = isApiError(caught) ? caught.message : '接受邀请失败，请稍后重试';
  } finally {
    accepting.value = false;
  }
}

function goLogin(): void {
  void router.push({ name: 'login', query: { redirect: toBrowserPath(route.fullPath) } });
}

function goRegister(): void {
  void router.push({
    name: 'login',
    query: {
      mode: 'register',
      redirect: toBrowserPath(route.fullPath),
      inviteToken: token.value,
    },
  });
}

function goHome(): void {
  void router.push('/');
}

function goActivity(): void {
  const target = invite.value ? activityIdOf(invite.value) : null;
  if (target) {
    void router.push(`/activities/${target}`);
    return;
  }
  void router.push('/');
}

watch(token, () => void load(), { immediate: true });
</script>

<template>
  <section class="page">
    <header class="page-head">
      <p class="eyebrow">INVITE</p>
      <h1>邀请</h1>
      <p class="muted">通过邀请加入云河FC</p>
    </header>

    <div v-if="loading" class="state"><Loading size="24">加载中…</Loading></div>

    <div v-else-if="error" class="state">
      <p class="muted">{{ error }}</p>
      <Button size="small" type="primary" @click="load">重试</Button>
    </div>

    <template v-else-if="invite">
      <div class="invite-landing">
        <article
          v-if="state === 'invalid'"
          class="invalid-ticket"
          data-testid="invite-invalid"
          aria-labelledby="invite-invalid-title"
        >
          <header class="invalid-ticket__hero">
            <div class="invalid-ticket__top">
              <Tag
                class="match-type-tag"
                :class="
                  isMatchInvite
                    ? 'match-type-tag--external'
                    : isActivityInvite
                      ? 'match-type-tag--activity'
                      : 'match-type-tag--internal'
                "
              >
                {{ inviteTypeText(invite.type) }}
              </Tag>
            </div>
            <h2 id="invite-invalid-title" class="invalid-ticket__title">
              {{ invalidTicket.title }}
            </h2>
            <p v-if="invalidTicket.when" class="invalid-ticket__when">{{ invalidTicket.when }}</p>
            <p v-if="invalidTicket.season" class="invalid-ticket__season">
              {{ invalidTicket.season }}
            </p>
            <p v-if="invalidTicket.where" class="invalid-ticket__venue">{{ invalidTicket.where }}</p>
          </header>
          <div class="invalid-ticket__stub">
            <p class="invalid-ticket__reason">{{ invalidText }}</p>
            <p v-if="invalidTicket.meta" class="invalid-ticket__meta">{{ invalidTicket.meta }}</p>
            <div class="invalid-ticket__actions">
              <Button type="primary" block @click="goHome">返回首页</Button>
            </div>
          </div>
        </article>

        <div v-else-if="state === 'member'" class="card" data-testid="invite-member">
          <div class="card-head">
            <div class="invite-team-title">
              <img class="invite-team-logo" :src="logoUrl" alt="" />
              <h2>{{ invite.team?.name ?? '云河FC' }}</h2>
            </div>
            <Tag class="status-tag status-tag--type">{{ inviteTypeText(invite.type) }}</Tag>
          </div>
          <p class="muted">你已是球队成员，无需重复加入</p>
          <div class="invite-actions">
            <Button type="primary" block @click="goHome">返回首页</Button>
          </div>
        </div>

        <div v-else-if="state === 'team'" class="card" data-testid="invite-team">
          <div class="card-head">
            <div class="invite-team-title">
              <img class="invite-team-logo" :src="logoUrl" alt="" />
              <h2>{{ invite.team?.name ?? '未知球队' }}</h2>
            </div>
            <Tag class="status-tag status-tag--type">{{ inviteTypeText(invite.type) }}</Tag>
          </div>
          <div class="invite-facts" data-testid="invite-facts">
            <div class="invite-fact">
              <span>🤝 邀请人</span>
              <strong>{{ invite.inviter?.name ?? '未知' }}</strong>
            </div>
            <div class="invite-fact">
              <span>⏳ 有效期至</span>
              <strong>{{ formatDateTime(invite.expiresAt) }}</strong>
            </div>
            <div class="invite-fact">
              <span>🔁 剩余次数</span>
              <strong>{{ remainingUsesText(invite) }}</strong>
            </div>
          </div>
          <p v-if="actionError" class="action-error">{{ actionError }}</p>

          <div class="invite-actions">
            <Button
              v-if="session.isAuthenticated"
              type="primary"
              block
              :loading="accepting"
              @click="accept"
            >
              加入球队
            </Button>
            <template v-else>
              <p class="muted">登录或注册后即可加入球队</p>
              <Button type="primary" block @click="goLogin">登录</Button>
              <Button block @click="goRegister">注册</Button>
            </template>
          </div>
        </div>

        <div v-else-if="state === 'activity'" class="card" data-testid="invite-activity">
          <template v-if="activityView">
            <div class="card-head">
              <h2>{{ activityView.title }}</h2>
              <Tag class="status-tag status-tag--type">{{ inviteTypeText(invite.type) }}</Tag>
            </div>
            <div class="invite-hero">
              <p class="invite-hero__date">📅 {{ activityView.dateText }}</p>
              <p class="invite-hero__time">🕐 {{ activityView.timeRangeText }}</p>
            </div>
            <div class="invite-facts" data-testid="invite-facts">
              <div
                v-for="fact in activityView.facts"
                :key="fact.label"
                class="invite-fact"
              >
                <span>{{ fact.icon }} {{ fact.label }}</span>
                <strong>{{ fact.value }}</strong>
              </div>
            </div>
            <p v-if="activityView.hintText" class="invite-hint">⚠ {{ activityView.hintText }}</p>
            <div class="invite-actions">
              <Button
                type="primary"
                block
                data-testid="activity-invite-go"
                @click="goActivity"
              >
                查看活动
              </Button>
            </div>
          </template>
          <template v-else>
            <div class="card-head">
              <h2>活动</h2>
              <Tag class="status-tag status-tag--type">{{ inviteTypeText(invite.type) }}</Tag>
            </div>
            <p class="muted">活动信息暂不可用</p>
            <div class="invite-actions">
              <Button type="primary" block @click="goHome">返回首页</Button>
            </div>
          </template>
        </div>

        <div v-else class="card" data-testid="invite-match">
          <div class="card-head">
            <h2>{{ matchTitle }}</h2>
            <Tag class="status-tag status-tag--type">{{ inviteTypeText(invite.type) }}</Tag>
          </div>
          <div class="invite-hero">
            <p class="invite-hero__date">📅 {{ formatDateWithYear(matchStartAt) }}</p>
            <p class="invite-hero__time">🕐 {{ formatTimeRange(matchStartAt, matchEndAt) }}</p>
          </div>

          <div class="invite-facts" data-testid="invite-facts">
            <div class="invite-fact">
              <span>⏰ 报名截止</span>
              <strong>{{ formatDateTime(matchDetail?.signupDeadline) }}</strong>
            </div>
            <div class="invite-fact">
              <span>🔒 报名锁定</span>
              <strong>{{ formatDateTime(matchDetail?.cancelLock) }}</strong>
            </div>
            <div class="invite-fact">
              <span>⚽ 赛季场次</span>
              <strong>{{ seasonMatchText(matchDetail) || '—' }}</strong>
            </div>
            <div class="invite-fact">
              <span>📍 场地</span>
              <strong>{{ matchVenue }}</strong>
            </div>
            <div class="invite-fact">
              <span>🎫 名额</span>
              <strong>
                {{ matchDetail ? `${matchDetail.confirmedCount} / ${matchDetail.capacity}` : '—' }}
              </strong>
            </div>
            <div class="invite-fact">
              <span>🤝 邀请人</span>
              <strong>{{ invite.inviter?.name ?? '未知' }}</strong>
            </div>
            <div class="invite-fact">
              <span>⏳ 有效期至</span>
              <strong>{{ formatDateTime(invite.expiresAt) }}</strong>
            </div>
            <div class="invite-fact">
              <span>🔁 剩余次数</span>
              <strong>{{ remainingUsesText(invite) }}</strong>
            </div>
          </div>

          <p v-if="matchHintText" class="invite-hint">⚠ {{ matchHintText }}</p>
          <p v-if="actionError" class="action-error">{{ actionError }}</p>

          <div class="invite-actions">
            <template v-if="accepted">
              <p class="muted">邀请已接受，比赛信息暂不可用。</p>
              <Button type="primary" block @click="goHome">返回首页</Button>
            </template>
            <Button
              v-else-if="session.isAuthenticated"
              type="primary"
              block
              :loading="accepting"
              @click="accept"
            >
              去比赛
            </Button>
            <template v-else>
              <p class="muted">登录或注册后即可前往比赛</p>
              <Button type="primary" block @click="goLogin">登录</Button>
              <Button block @click="goRegister">注册</Button>
            </template>
          </div>
        </div>
      </div>
    </template>
  </section>
</template>

<style scoped>
.invite-landing {
  width: min(560px, 100%);
  margin: 0 auto;
}

.invite-team-title {
  display: flex;
  gap: 8px;
  align-items: center;
  min-width: 0;
}

.invite-team-logo {
  width: 28px;
  height: 28px;
  object-fit: cover;
  background: var(--yh-surface);
  border-radius: 50%;
  box-shadow: inset 0 0 0 1px rgba(15, 23, 42, 0.12);
}

.invite-hero {
  padding: 2px 0 16px;
}

.invite-hero__date {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
}

.invite-hero__time {
  margin: 4px 0 0;
  color: var(--yh-muted);
  font-size: 15px;
}

.invite-facts {
  border-top: 1px solid var(--yh-line);
}

.invite-fact {
  display: flex;
  justify-content: space-between;
  gap: 24px;
  padding: 11px 0;
  border-bottom: 1px solid var(--yh-line);
  font-size: 15px;
}

.invite-fact span {
  color: var(--yh-muted);
  white-space: nowrap;
}

.invite-fact strong {
  font-weight: 500;
  text-align: right;
}

.invite-hint {
  margin: 14px 0 0;
  padding: 10px 12px;
  border-radius: var(--yh-radius-sm);
  background: var(--yh-amber-soft);
  color: var(--yh-amber-ink);
  font-size: 14px;
}

.invite-actions {
  display: grid;
  gap: 10px;
  margin-top: 16px;
}

.invite-actions p {
  margin: 0;
}

/* 失效邀请：作废的比赛球票。深色球场票头保留比赛身份，白色票根给出原因与下一步。 */
.invalid-ticket {
  overflow: hidden;
  background: var(--yh-surface);
  border-radius: 20px;
  box-shadow: 0 18px 40px rgba(15, 23, 42, 0.14);
}

.invalid-ticket__hero {
  position: relative;
  padding: 22px 22px 32px;
  overflow: hidden;
  color: #fff;
  background:
    radial-gradient(circle at 112% -30%, rgba(22, 163, 74, 0.55), transparent 52%),
    linear-gradient(135deg, var(--yh-navy) 0%, #102a24 100%);
}

.invalid-ticket__hero::before,
.invalid-ticket__hero::after {
  position: absolute;
  content: '';
  pointer-events: none;
}

.invalid-ticket__hero::before {
  top: 0;
  right: 92px;
  bottom: 0;
  width: 1px;
  background: rgba(255, 255, 255, 0.1);
}

.invalid-ticket__hero::after {
  right: 18px;
  bottom: -62px;
  width: 150px;
  height: 150px;
  border: 1px solid rgba(255, 255, 255, 0.14);
  border-radius: 50%;
}

.invalid-ticket__hero > * {
  position: relative;
  z-index: 1;
}

.invalid-ticket__top {
  display: flex;
  gap: 16px;
  align-items: flex-start;
  justify-content: space-between;
}

.invalid-ticket__title {
  margin: 18px 0 0;
  font-size: 24px;
  font-weight: 800;
  line-height: 1.25;
  letter-spacing: -0.02em;
  overflow-wrap: anywhere;
}

.invalid-ticket__when {
  margin: 10px 0 0;
  color: rgba(255, 255, 255, 0.88);
  font-size: 14px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.invalid-ticket__season {
  margin: 6px 0 0;
  color: rgba(255, 255, 255, 0.76);
  font-size: 13px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.invalid-ticket__venue {
  margin: 4px 0 0;
  color: rgba(255, 255, 255, 0.64);
  font-size: 13px;
  line-height: 1.5;
}

.invalid-ticket__stub {
  position: relative;
  padding: 28px 22px 22px;
  background: var(--yh-surface);
}

.invalid-ticket__stub::before {
  position: absolute;
  top: 0;
  right: 22px;
  left: 22px;
  content: '';
  border-top: 2px dashed var(--yh-line);
}

.invalid-ticket__reason {
  margin: 0;
  color: var(--yh-ink);
  font-size: 16px;
  font-weight: 700;
}

.invalid-ticket__meta {
  padding-top: 10px;
  margin: 12px 0 0;
  color: var(--yh-muted);
  font-size: 12px;
  line-height: 1.5;
  border-top: 1px solid var(--yh-line);
}

.invalid-ticket__actions {
  margin-top: 18px;
}

@media (max-width: 420px) {
  .invalid-ticket__hero {
    padding: 20px 18px 28px;
  }

  .invalid-ticket__title {
    font-size: 21px;
  }

  .invalid-ticket__stub {
    padding: 26px 18px 20px;
  }

  .invalid-ticket__stub::before {
    right: 18px;
    left: 18px;
  }
}
</style>

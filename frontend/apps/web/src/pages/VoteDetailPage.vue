<script setup lang="ts">
import { describeError, ERROR_CODES, isApiError, resolveWriteConflict } from '@yunhefc/api-client';
import { VOTE_MANAGE_ANY, hasPermission } from '@yunhefc/permissions';
import type { VoteDetail } from '@yunhefc/shared';
import { formatDateTime } from '@yunhefc/shared';
import { Button, Empty, Loading, Popup, Tag, showToast } from 'vant';
import { computed, onMounted, onUnmounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';

import AccessGate from '../components/AccessGate.vue';
import { openAdmin } from '../features/admin-handoff/admin-handoff';
import { confirmAction } from '../features/common/confirm';
import { toPositiveId } from '../features/content/presentation';
import { submitBallot, voteDetail, withdrawBallot } from '../features/vote/api';
import {
  ballotSubmitError,
  canBallot,
  closedNotice,
  toggleBallotOption,
  voteBadgeText,
  voteBadgeTone,
  voteChoiceText,
  voteCountdownText,
} from '../features/vote/presentation';
import { useVoteAccess } from '../features/vote/useVoteAccess';
import { useSessionStore } from '../stores/session';

const route = useRoute();
const router = useRouter();
const session = useSessionStore();
const { state: access, ensureLoaded } = useVoteAccess();

const voteId = computed(() => toPositiveId(route.params.id));
const detail = ref<VoteDetail | null>(null);
const loading = ref(false);
const error = ref('');
const notFound = ref(false);
let requestSeq = 0;

const now = ref(Date.now());
let nowTimer: ReturnType<typeof setInterval> | null = null;

const canManage = computed(() => hasPermission(session.permissions, VOTE_MANAGE_ANY));

/** 客户端截止兜底：倒计时归零即按终态展示，静默刷新取服务端 closed 确认。 */
const effectiveClosed = computed(() => {
  const current = detail.value;
  if (!current) {
    return false;
  }
  return current.closed || new Date(current.deadlineAt).getTime() <= now.value;
});
const ballotWindow = computed(() => (detail.value ? canBallot(detail.value, now.value) : false));
const countdown = computed(() => {
  const current = detail.value;
  return current && current.status === 0 && !effectiveClosed.value
    ? voteCountdownText(current.deadlineAt, now.value)
    : null;
});
const notice = computed(() =>
  detail.value ? closedNotice(detail.value.status, effectiveClosed.value) : null,
);
const myChoices = computed(() => new Set(detail.value?.myChoiceOptionIds ?? []));

const ballotOpen = ref(false);
const picked = ref<number[]>([]);
const pickError = ref('');
const submitting = ref(false);
const withdrawing = ref(false);

/** 选项图签名 URL 失败时显示占位；按 URL 键控（同 MP17），刷新拿到新签名即自动重试。 */
const brokenImages = ref<Record<string, true>>({});

function markBroken(url: string | null): void {
  if (url) {
    brokenImages.value[url] = true;
  }
}

async function load(silent = false): Promise<void> {
  const id = voteId.value;
  if (id === null) {
    notFound.value = true;
    return;
  }
  const seq = ++requestSeq;
  if (!silent) {
    loading.value = true;
    error.value = '';
    notFound.value = false;
  }
  try {
    const result = await voteDetail(id);
    if (seq !== requestSeq) {
      return;
    }
    detail.value = result;
    now.value = Date.now();
  } catch (caught) {
    if (seq !== requestSeq) {
      return;
    }
    if (isApiError(caught) && caught.code === ERROR_CODES.NOT_FOUND) {
      notFound.value = true;
      detail.value = null;
      return;
    }
    if (!silent) {
      detail.value = null;
      error.value = describeError(caught, '投票加载失败，请稍后重试');
    }
  } finally {
    if (seq === requestSeq && !silent) {
      loading.value = false;
    }
  }
}

/** 倒计时归零：静默刷新详情，取读侧 closed 兜底派生终态。 */
watch(countdown, (value, previous) => {
  if (value === null && previous !== null && detail.value?.status === 0) {
    void load(true);
  }
});

watch(voteId, () => {
  detail.value = null;
  ballotOpen.value = false;
  brokenImages.value = {};
  if (access.value === 'ok') {
    void load();
  }
});

function openBallot(): void {
  if (!detail.value || !ballotWindow.value) {
    return;
  }
  picked.value = [...detail.value.myChoiceOptionIds];
  pickError.value = '';
  ballotOpen.value = true;
}

function pickOption(optionId: number): void {
  if (!detail.value) {
    return;
  }
  const result = toggleBallotOption(picked.value, optionId, detail.value.maxChoices);
  picked.value = result.picked;
  pickError.value = result.error ?? '';
  if (result.error) {
    showToast(result.error);
  }
}

async function submit(): Promise<void> {
  const current = detail.value;
  if (!current || submitting.value) {
    return;
  }
  const validation = ballotSubmitError(picked.value);
  if (validation) {
    pickError.value = validation;
    return;
  }
  submitting.value = true;
  pickError.value = '';
  const updating = current.myChoiceOptionIds.length > 0;
  try {
    const result = await submitBallot(current.id, picked.value);
    detail.value = result;
    now.value = Date.now();
    ballotOpen.value = false;
    showToast(updating ? '投票已更新' : '投票成功');
  } catch (caught) {
    await reportBallotWriteError(caught);
  } finally {
    submitting.value = false;
  }
}

async function withdraw(): Promise<void> {
  const current = detail.value;
  if (!current || withdrawing.value) {
    return;
  }
  if (
    !(await confirmAction(
      '撤回投票',
      '撤回后本次投票不再计入你的选票，截止前还可重新投票。确认撤回？',
      '撤回',
    ))
  ) {
    return;
  }
  withdrawing.value = true;
  try {
    await withdrawBallot(current.id);
    showToast('已撤票');
    // 撤票后必须取回最新详情：静默刷新失败会让 UI 停留在「已投」，与事实不符。
    await load();
  } catch (caught) {
    await reportBallotWriteError(caught);
  } finally {
    withdrawing.value = false;
  }
}

/**
 * 投票写冲突统一口径（vote 域）：resolveWriteConflict 恰好刷新一次详情（02 §5.16）。
 * 刷新失败进入可重试错误态，避免终态冲突后仍展示可投按钮；
 * 版本冲突在 C 端契约不可达（VOT-03/04 无 version），防御性统一刷新与提示。
 */
async function reportBallotWriteError(caught: unknown): Promise<void> {
  const conflict = await resolveWriteConflict(caught, 'vote', load);
  if (conflict) {
    ballotOpen.value = false;
    showToast(
      conflict.kind === 'version'
        ? describeError(caught, '投票数据已变化，已刷新')
        : '投票已结束或已取消',
    );
    return;
  }
  showToast(describeError(caught, '操作失败，请稍后重试'));
}

/** 管理员「管理」入口跳 B14；C 端不提供创建与管理操作（PQ-16）。 */
function goAdmin(): void {
  void openAdmin({ path: '/votes' });
}

function backToList(): void {
  void router.push('/votes');
}

async function boot(): Promise<void> {
  await ensureLoaded();
  if (access.value === 'ok') {
    await load();
  }
}

onMounted(() => {
  void boot();
  nowTimer = setInterval(() => {
    now.value = Date.now();
  }, 1000);
});

onUnmounted(() => {
  if (nowTimer !== null) {
    clearInterval(nowTimer);
  }
});
</script>

<template>
  <section class="page">
    <AccessGate
      :state="access"
      noun="投票"
      scope-text="投票"
      test-id-prefix="vote-detail"
      @retry="boot"
    />

    <template v-if="access === 'ok'">
      <div v-if="loading" class="state"><Loading size="24">加载中…</Loading></div>

      <div v-else-if="error" class="state">
        <p class="muted">{{ error }}</p>
        <Button size="small" type="primary" @click="load()">重试</Button>
      </div>

      <div v-else-if="notFound" class="state card">
        <Empty description="投票不存在或已删除" />
        <Button size="small" type="primary" @click="backToList">返回投票列表</Button>
      </div>

      <article v-else-if="detail" class="card vote-detail" data-testid="vote-detail">
        <div class="vote-detail__head">
          <h1>{{ detail.title }}</h1>
          <Tag
            class="status-tag"
            :class="`status-tag--${voteBadgeTone(detail.status, effectiveClosed)}`"
          >
            {{ voteBadgeText(detail.status, effectiveClosed) }}
          </Tag>
        </div>

        <p v-if="detail.description" class="muted vote-detail__description">
          {{ detail.description }}
        </p>
        <p class="muted small">
          截止 {{ formatDateTime(detail.deadlineAt) }} · {{ voteChoiceText(detail.maxChoices) }} ·
          已投 {{ detail.votedCount }} / 应投
          {{ detail.eligibleCount }}（应投为当前正式球员数，纯展示）
        </p>
        <p v-if="countdown" class="vote-countdown" data-testid="vote-countdown">
          距截止 {{ countdown }}
        </p>
        <p class="muted small">实名投票 · 分级可见：你只能看到各选项票数与自己的选择</p>

        <div
          v-for="(option, index) in detail.options"
          :key="option.id"
          class="vote-option"
          :class="{ 'vote-option--picked': myChoices.has(option.id) }"
          :data-option-id="option.id"
        >
          <div class="vote-option__head">
            <span class="vote-option__label">{{ index + 1 }}. {{ option.label }}</span>
            <b class="vote-option__votes">
              {{ option.votes }} 票 <span class="muted small">{{ option.share }}%</span>
              <span v-if="myChoices.has(option.id)" class="vote-option__mine">我的选择</span>
            </b>
          </div>
          <img
            v-if="option.imageUrl && !brokenImages[option.imageUrl]"
            class="vote-option__image"
            :src="option.imageUrl"
            alt=""
            @error="markBroken(option.imageUrl)"
          />
          <span v-else-if="option.imageUrl" class="vote-option__broken">图片加载失败</span>
          <div class="progress vote-option__bar"><i :style="{ width: `${option.share}%` }" /></div>
        </div>

        <div v-if="ballotWindow" class="vote-actions">
          <Button type="primary" size="small" data-testid="vote-ballot-open" @click="openBallot">
            {{ detail.myChoiceOptionIds.length ? '改票' : '投票' }}
          </Button>
          <Button
            v-if="detail.myChoiceOptionIds.length"
            plain
            size="small"
            type="danger"
            data-testid="vote-withdraw"
            :loading="withdrawing"
            @click="withdraw"
          >
            撤回投票
          </Button>
        </div>
        <p v-else-if="notice" class="muted small vote-closed" data-testid="vote-closed-notice">
          {{ notice }}
        </p>

        <div class="vote-detail__footer">
          <Button
            v-if="canManage"
            plain
            size="small"
            data-testid="vote-admin-entry"
            @click="goAdmin"
          >
            管理
          </Button>
          <button type="button" class="inline-retry" @click="backToList">← 返回投票列表</button>
        </div>
      </article>
    </template>

    <Popup v-model:show="ballotOpen" round position="bottom" class="ballot-popup">
      <div v-if="detail" class="ballot-popup__inner">
        <h2>{{ detail.title }}</h2>
        <p class="muted small">{{ voteChoiceText(detail.maxChoices) }}</p>
        <button
          v-for="option in detail.options"
          :key="option.id"
          type="button"
          class="ballot-option"
          :class="{ 'ballot-option--picked': picked.includes(option.id) }"
          :role="detail.maxChoices === 1 ? 'radio' : 'checkbox'"
          :aria-checked="picked.includes(option.id)"
          :data-option-id="option.id"
          @click="pickOption(option.id)"
        >
          <span class="ballot-option__mark" aria-hidden="true">
            {{ picked.includes(option.id) ? '✓' : '' }}
          </span>
          <span>{{ option.label }}</span>
        </button>
        <p v-if="pickError" class="action-error">{{ pickError }}</p>
        <p class="muted small">发布后选项与选项图不可增删、不可换；投票截止前可改票与撤票。</p>
        <div class="ballot-popup__actions">
          <Button type="primary" :loading="submitting" data-testid="vote-submit" @click="submit">
            {{ detail.myChoiceOptionIds.length ? '更新投票' : '提交投票' }}
          </Button>
          <Button plain @click="ballotOpen = false">取消</Button>
        </div>
      </div>
    </Popup>
  </section>
</template>

<style scoped>
.vote-detail {
  padding: 16px;
}

.vote-detail__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 8px;
}

.vote-detail__head h1 {
  margin: 0;
  font-size: 20px;
}

.vote-detail__description {
  margin: 8px 0;
}

.vote-countdown {
  margin: 6px 0;
  color: var(--yh-green-ink);
  font-size: 13px;
  font-weight: 600;
}

.vote-option {
  padding: 10px 0;
  border-top: 1px solid var(--yh-line);
}

.vote-option--picked .vote-option__label {
  color: var(--yh-green-ink);
  font-weight: 700;
}

.vote-option__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.vote-option__mine {
  margin-left: 6px;
  color: var(--yh-green-ink);
  font-size: 12px;
  font-weight: 600;
}

.vote-option__image {
  display: block;
  max-width: 160px;
  max-height: 120px;
  margin-top: 6px;
  border-radius: 8px;
  object-fit: cover;
}

.vote-option__broken {
  display: inline-block;
  margin-top: 6px;
  padding: 8px 12px;
  color: var(--yh-muted);
  font-size: 12px;
  background: var(--yh-slate-soft);
  border-radius: 8px;
}

.vote-option__bar {
  margin-top: 6px;
}

.vote-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 12px;
}

.vote-closed {
  margin-top: 10px;
}

.vote-detail__footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: 12px;
}

.ballot-popup__inner {
  padding: 20px 16px 24px;
}

.ballot-popup__inner h2 {
  margin: 0 0 4px;
  font-size: 17px;
}

.ballot-option {
  display: flex;
  gap: 8px;
  align-items: center;
  width: 100%;
  padding: 10px 0;
  color: var(--yh-ink);
  font: inherit;
  text-align: left;
  background: transparent;
  border: 0;
  border-top: 1px solid var(--yh-line);
  cursor: pointer;
}

.ballot-option__mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: none;
  width: 20px;
  height: 20px;
  color: #ffffff;
  font-size: 12px;
  border: 1px solid var(--yh-line);
  border-radius: 50%;
}

.ballot-option--picked .ballot-option__mark {
  background: var(--yh-green);
  border-color: var(--yh-green);
}

.ballot-popup__actions {
  display: flex;
  gap: 8px;
  margin-top: 12px;
}
</style>

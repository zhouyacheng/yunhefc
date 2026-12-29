<script setup lang="ts">
import type { MessagePublic } from '@yunhefc/shared';
import { computed, onUnmounted, ref, watch } from 'vue';
import { useRoute } from 'vue-router';

import { listHomeMessages } from '../features/message/api';
import {
  cachedNoticeFor,
  noticeOnEnter,
  storeNotice,
} from '../features/message/notice-cache';
import { useSessionStore } from '../stores/session';

const session = useSessionStore();
const route = useRoute();

const messages = ref<MessagePublic[]>([]);
const currentIndex = ref(0);
/** 关闭仅对本次页面会话生效，不落本地；切换页面或刷新后重新展示。 */
const hidden = ref(false);
let timer: ReturnType<typeof setInterval> | null = null;
let messageSeq = 0;

const current = computed(() =>
  hidden.value ? null : (messages.value[currentIndex.value] ?? null),
);
const rotationKey = computed(
  () =>
    `${route.path}|${hidden.value ? 'hidden' : 'shown'}|${messages.value.map((message) => message.id).join(',')}`,
);

function resetTimer(): void {
  if (timer !== null) {
    clearInterval(timer);
    timer = null;
  }
  if (hidden.value || messages.value.length <= 1) {
    return;
  }
  timer = setInterval(() => {
    currentIndex.value = (currentIndex.value + 1) % messages.value.length;
  }, 5_000);
}

function currentUserId(): number | null {
  return session.user?.id ?? null;
}

/** 登录后在每个页面进入时拉取（MSC-01）；未登录不请求；失败静默保留已渲染缓存。 */
async function loadMessages(): Promise<void> {
  const seq = ++messageSeq;
  const userId = currentUserId();
  if (userId === null) {
    return;
  }
  try {
    const result = await listHomeMessages();
    if (seq !== messageSeq || currentUserId() !== userId) {
      return;
    }
    messages.value = result.items;
    storeNotice(userId, result.items);
  } catch {
    if (seq === messageSeq) {
      messages.value = cachedNoticeFor(currentUserId());
    }
  }
}

function dismissAll(): void {
  messageSeq += 1;
  messages.value = [];
  hidden.value = true;
}

/** 每次进入页面（路径切换或登录态变化）重置展示并重新拉取；仅 query 变化视为同页状态切换。 */
function enterPage(): void {
  hidden.value = false;
  messageSeq += 1;
  const userId = currentUserId();
  if (userId === null) {
    messages.value = [];
    return;
  }
  // 先用缓存渲染首帧，请求返回后再静默更新，避免公告条消失再出现。
  messages.value = noticeOnEnter(userId, route.name === 'login');
  if (route.name === 'login') {
    return;
  }
  void loadMessages();
}

watch(
  () => currentUserId(),
  (userId) => {
    if (userId === null) {
      messageSeq += 1;
      messages.value = [];
      hidden.value = false;
      return;
    }
    // 登出与换号的公告缓存清理由 session store 统一负责。
    enterPage();
  },
  { immediate: true },
);

watch(() => route.path, enterPage);

watch(
  rotationKey,
  () => {
    currentIndex.value = 0;
    resetTimer();
  },
  { immediate: true },
);

onUnmounted(() => {
  messageSeq += 1;
  if (timer !== null) {
    clearInterval(timer);
  }
});
</script>

<template>
  <div v-if="current" class="site-notice" role="status" aria-live="polite">
    <div class="site-notice__inner">
      <div class="site-notice__head">
        <span class="site-notice__label">
          <span class="site-notice__rule" aria-hidden="true"></span>
          公告
        </span>
        <span class="site-notice__actions">
          <span v-if="messages.length > 1" class="site-notice__counter">
            {{ currentIndex + 1 }} / {{ messages.length }}
          </span>
          <button
            class="site-notice__close"
            type="button"
            aria-label="关闭公告"
            @click="dismissAll"
          >
            ✕
          </button>
        </span>
      </div>
      <span class="site-notice__text">{{ current.content }}</span>
    </div>
  </div>
</template>

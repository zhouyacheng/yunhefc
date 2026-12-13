<script setup lang="ts">
import type { MessagePublic } from '@yunhefc/shared';
import { computed, onUnmounted, ref, watch } from 'vue';

const props = defineProps<{ messages: MessagePublic[] }>();

const currentIndex = ref(0);
/** 关闭仅对本次页面会话生效，不落本地；再次进入首页重新展示。 */
const hidden = ref(false);
let timer: ReturnType<typeof setInterval> | null = null;

const messagesToShow = computed(() => (hidden.value ? [] : props.messages));
const current = computed(() => messagesToShow.value[currentIndex.value] ?? null);
const visibleIds = computed(() => messagesToShow.value.map((message) => message.id).join(','));

function resetTimer(): void {
  if (timer !== null) {
    clearInterval(timer);
    timer = null;
  }
  if (messagesToShow.value.length <= 1) {
    return;
  }
  timer = setInterval(() => {
    currentIndex.value = (currentIndex.value + 1) % messagesToShow.value.length;
  }, 4_000);
}

function dismissAll(): void {
  // 可见列表清空由 watch 负责重置下标与计时器。
  hidden.value = true;
}

watch(
  visibleIds,
  () => {
    currentIndex.value = 0;
    resetTimer();
  },
  { immediate: true },
);

onUnmounted(() => {
  if (timer !== null) {
    clearInterval(timer);
  }
});
</script>

<template>
  <div v-if="current" class="home-notice" role="status" aria-live="polite">
    <div class="home-notice__inner">
      <div class="home-notice__head">
        <span class="home-notice__label">
          <span class="home-notice__rule" aria-hidden="true"></span>
          公告
        </span>
        <span class="home-notice__actions">
          <span v-if="messagesToShow.length > 1" class="home-notice__counter">
            {{ currentIndex + 1 }} / {{ messagesToShow.length }}
          </span>
          <button class="home-notice__close" type="button" aria-label="关闭公告" @click="dismissAll">
            ✕
          </button>
        </span>
      </div>
      <span class="home-notice__text">{{ current.content }}</span>
    </div>
  </div>
</template>

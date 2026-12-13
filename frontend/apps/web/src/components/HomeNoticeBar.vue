<script setup lang="ts">
import type { MessagePublic } from '@yunhefc/shared';
import { computed, onUnmounted, ref, watch } from 'vue';

const props = defineProps<{ messages: MessagePublic[] }>();

const currentIndex = ref(0);
let timer: ReturnType<typeof setInterval> | null = null;

const current = computed(() => props.messages[currentIndex.value] ?? null);

function resetTimer(): void {
  if (timer !== null) {
    clearInterval(timer);
    timer = null;
  }
  if (props.messages.length <= 1) {
    return;
  }
  timer = setInterval(() => {
    currentIndex.value = (currentIndex.value + 1) % props.messages.length;
  }, 4_000);
}

watch(
  () => props.messages.map((message) => message.id).join(','),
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
    <span class="home-notice__icon" aria-hidden="true">🔔</span>
    <div class="home-notice__body">
      <strong class="home-notice__title">{{ current.title }}</strong>
      <span class="home-notice__text">{{ current.content }}</span>
    </div>
  </div>
</template>

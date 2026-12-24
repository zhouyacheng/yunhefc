<script setup lang="ts">
import type { InviteCreated } from '@yunhefc/shared';
import { formatDateTime } from '@yunhefc/shared';
import { Button, Popup } from 'vant';
import { ref, watch } from 'vue';

import { DEFAULT_INVITE_DAYS, inviteFormError, invitePayload } from './invite';
import type { InvitePayload } from './invite';

const props = withDefaults(
  defineProps<{
    show: boolean;
    submitting: boolean;
    result: InviteCreated | null;
    error: string;
    title?: string;
    showMaxUses?: boolean;
  }>(),
  { title: '邀请队友', showMaxUses: true },
);

const emit = defineEmits<{
  'update:show': [value: boolean];
  submit: [payload: InvitePayload];
  copy: [url: string];
}>();

const days = ref(String(DEFAULT_INVITE_DAYS));
const maxUses = ref('');
const formError = ref('');
const copied = ref(false);

watch(
  () => props.show,
  (show) => {
    if (!show) {
      return;
    }
    if (!props.result) {
      days.value = String(DEFAULT_INVITE_DAYS);
      maxUses.value = '';
    }
    formError.value = '';
    copied.value = false;
  },
);

watch(
  () => props.result,
  () => {
    copied.value = false;
  },
);

watch(
  () => props.error,
  (message) => {
    if (message) {
      copied.value = false;
    }
  },
);

function close(): void {
  if (props.submitting) {
    return;
  }
  emit('update:show', false);
}

function submit(): void {
  if (props.submitting) {
    return;
  }
  const maxUsesInput = props.showMaxUses ? maxUses.value : null;
  const message = inviteFormError({ expiresInDays: days.value, maxUses: maxUsesInput });
  if (message) {
    formError.value = message;
    return;
  }
  formError.value = '';
  emit('submit', invitePayload({ expiresInDays: days.value, maxUses: maxUsesInput }));
}

function copy(): void {
  if (!props.result) {
    return;
  }
  copied.value = true;
  emit('copy', props.result.inviteUrl);
}

function selectAll(event: Event): void {
  const input = event.target as HTMLInputElement;
  input.select();
}
</script>

<template>
  <Popup
    :show="show"
    position="bottom"
    round
    :close-on-click-overlay="!submitting"
    :style="{ maxHeight: '90%' }"
    @update:show="emit('update:show', $event)"
  >
    <div class="invite-dialog">
      <div class="card-head">
        <h2>{{ title }}</h2>
        <button type="button" class="invite-close" data-testid="invite-close" @click="close">
          关闭
        </button>
      </div>

      <template v-if="result">
        <p class="invite-notice">链接仅显示一次，请立即复制并发送给受邀人。</p>
        <input
          class="invite-link"
          data-testid="invite-link"
          :value="result.inviteUrl"
          readonly
          aria-label="邀请链接"
          @focus="selectAll"
        />
        <p class="muted small">有效期至 {{ formatDateTime(result.expiresAt) }}</p>
        <p v-if="error" class="invite-error" data-testid="invite-error">{{ error }}</p>
        <Button type="primary" block data-testid="invite-copy" @click="copy">
          {{ copied ? '已复制' : '复制链接' }}
        </Button>
      </template>

      <template v-else>
        <label class="invite-field">
          <span>有效期（天）</span>
          <input
            v-model="days"
            data-testid="invite-days"
            type="number"
            min="1"
            max="30"
            inputmode="numeric"
            aria-label="有效期天数"
          />
        </label>
        <label v-if="showMaxUses" class="invite-field">
          <span>使用次数</span>
          <input
            v-model="maxUses"
            data-testid="invite-max-uses"
            type="number"
            min="1"
            inputmode="numeric"
            placeholder="留空表示不限"
            aria-label="使用次数上限"
          />
        </label>
        <p class="muted small">
          {{ showMaxUses ? '默认 7 天有效；次数留空表示不限。链接创建后只展示一次。' : '默认 7 天有效。链接创建后只展示一次。' }}
        </p>
        <p v-if="formError" class="invite-error" data-testid="invite-form-error">{{ formError }}</p>
        <p v-if="error" class="invite-error" data-testid="invite-error">{{ error }}</p>
        <Button
          type="primary"
          block
          data-testid="invite-submit"
          :loading="submitting"
          :disabled="submitting"
          @click="submit"
        >
          创建邀请
        </Button>
      </template>
    </div>
  </Popup>
</template>

<style scoped>
.invite-dialog {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 18px 18px max(28px, env(safe-area-inset-bottom));
}

.invite-close {
  padding: 4px 8px;
  color: var(--yh-muted);
  font: inherit;
  font-size: 13px;
  background: none;
  border: 0;
  cursor: pointer;
}

.invite-notice {
  padding: 9px 10px;
  margin: 0;
  color: var(--yh-amber-ink);
  font-size: 13px;
  background: var(--yh-amber-soft);
  border-radius: var(--yh-radius-sm);
}

.invite-link {
  width: 100%;
  padding: 10px;
  color: var(--yh-ink);
  font: inherit;
  font-size: 13px;
  background: var(--yh-surface-soft);
  border: 1px solid var(--yh-line);
  border-radius: var(--yh-radius-sm);
  word-break: break-all;
}

.invite-field {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  font-size: 14px;
}

.invite-field > span {
  flex: 0 0 96px;
  color: var(--yh-muted);
}

.invite-field input {
  flex: 1;
  min-height: 42px;
  padding: 9px 10px;
  color: var(--yh-ink);
  font: inherit;
  background: var(--yh-surface);
  border: 1px solid var(--yh-line);
  border-radius: 9px;
}

.invite-field input:focus {
  border-color: var(--yh-green);
  outline: none;
  box-shadow: var(--yh-focus-shadow);
}

.invite-error {
  margin: 0;
  color: var(--yh-red-ink);
  font-size: 13px;
}

@media (max-width: 760px) {
  .invite-field input {
    min-height: 44px;
    font-size: 16px;
  }
}
</style>

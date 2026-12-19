<script setup lang="ts">
defineProps<{
  side: 'home' | 'away';
  typeText: string;
  detailText: string;
  teamText: string;
  canEdit: boolean;
  canDelete: boolean;
  readOnly: boolean;
  deleting?: boolean;
}>();

defineEmits<{
  edit: [];
  delete: [];
}>();
</script>

<template>
  <div class="event-card" :class="`event-card--${side}`">
    <div class="event-card__head">
      <strong>{{ typeText }}</strong>
      <span class="event-card__actions">
        <el-button
          v-if="canEdit"
          link
          size="small"
          type="primary"
          :disabled="readOnly"
          @click="$emit('edit')"
        >
          编辑
        </el-button>
        <el-button
          v-if="canDelete"
          link
          size="small"
          type="danger"
          :disabled="readOnly || deleting"
          :loading="deleting"
          @click="$emit('delete')"
        >
          删除
        </el-button>
      </span>
    </div>
    <p>{{ detailText }}</p>
    <small class="muted">{{ teamText }}</small>
  </div>
</template>

<style scoped>
.event-card {
  width: 100%;
  max-width: 240px;
  padding: 10px 12px;
  font-size: 13px;
  background: var(--yh-surface-soft);
  border: 1px solid var(--yh-line);
  border-radius: 12px;
}

.event-card--home {
  border-right: 3px solid var(--yh-event-home);
}

.event-card--away {
  border-left: 3px solid var(--yh-blue);
}

.event-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
}

.event-card p {
  margin: 6px 0 2px;
  line-height: 1.4;
}

.event-card__actions {
  display: inline-flex;
  align-items: center;
  gap: 10px;
}
</style>

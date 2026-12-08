<script setup lang="ts">
defineProps<{
  side: 'home' | 'away';
  typeText: string;
  detailText: string;
  teamText: string;
  canEdit: boolean;
  canDelete: boolean;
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
        <button v-if="canEdit" type="button" class="event-edit" @click="$emit('edit')">编辑</button>
        <button
          v-if="canDelete"
          type="button"
          class="event-delete"
          :disabled="deleting"
          @click="$emit('delete')"
        >
          删除
        </button>
      </span>
    </div>
    <p>{{ detailText }}</p>
    <small class="muted">{{ teamText }}</small>
  </div>
</template>

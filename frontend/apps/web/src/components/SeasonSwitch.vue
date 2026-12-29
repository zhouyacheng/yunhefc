<script setup lang="ts">
defineProps<{
  id: string;
  value: string;
  options: string[];
}>();

const emit = defineEmits<{ change: [event: Event] }>();
</script>

<template>
  <div class="season-switch">
    <label class="season-switch__label" :for="id">赛季</label>
    <span class="season-switch__control">
      <select :id="id" :value="value" @change="emit('change', $event)">
        <option v-for="option in options" :key="option" :value="option">{{ option }}</option>
      </select>
      <span class="season-switch__chevron" aria-hidden="true"></span>
    </span>
  </div>
</template>

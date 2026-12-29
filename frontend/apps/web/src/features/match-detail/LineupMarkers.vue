<script setup lang="ts">
import type { LineupPlayerMarkers } from '@yunhefc/shared';

defineProps<{
  markers: LineupPlayerMarkers;
}>();
</script>

<template>
  <span class="lineup-markers" role="img" :aria-label="markers.label" :title="markers.label">
    <span
      v-for="icon in markers.icons"
      :key="icon.key"
      class="lineup-marker"
      :class="`lineup-marker--${icon.kind}`"
      aria-hidden="true"
      >{{ icon.icon
      }}<small v-if="icon.text" class="lineup-marker__text">{{ icon.text }}</small></span
    >
  </span>
</template>

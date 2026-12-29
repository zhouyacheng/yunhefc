<script setup lang="ts">
import type { LineupMarkerKind, LineupPlayerMarkers } from '@yunhefc/shared';

import assistUrl from '../../assets/lineup/assist.svg?no-inline';
import goalUrl from '../../assets/lineup/goal.svg?no-inline';
import owgoalUrl from '../../assets/lineup/owgoal.svg?no-inline';
import penaltyUrl from '../../assets/lineup/penalty.svg?no-inline';

defineProps<{
  markers: LineupPlayerMarkers;
}>();

const MARKER_ICON_SRC: Record<LineupMarkerKind, string> = {
  goal: goalUrl,
  penalty: penaltyUrl,
  'own-goal': owgoalUrl,
  assist: assistUrl,
};
</script>

<template>
  <span class="lineup-markers" role="img" :aria-label="markers.label" :title="markers.label">
    <span
      v-for="icon in markers.icons"
      :key="icon.key"
      class="lineup-marker"
      :class="`lineup-marker--${icon.kind}`"
      aria-hidden="true"
    >
      <img class="lineup-marker__img" :src="MARKER_ICON_SRC[icon.kind]" alt="" draggable="false" />
    </span>
  </span>
</template>

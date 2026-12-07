<script setup lang="ts">
import SkillStars from '../../components/SkillStars.vue';
import type { FixedGroupMemberRow } from './presentation';

defineProps<{ member: FixedGroupMemberRow }>();
</script>

<template>
  <article class="fixed-member" :data-player-id="member.playerId">
    <div class="fixed-member__id">
      <b>{{ member.name }}</b>
      <span class="muted small">{{ member.jerseyText }} · {{ member.positionText }}</span>
    </div>
    <span class="fixed-member__rank muted small">{{ member.rankText }}</span>
    <div class="fixed-member__stats small">
      <span class="fixed-member__stars">
        <SkillStars :skill="member.star" />
        {{ member.star.toFixed(2) }}
      </span>
      <span>出勤 {{ member.attendanceText }}</span>
      <span>胜率 {{ member.winRateText }}</span>
      <span>进球+助攻 {{ member.goalsAssistsText }}</span>
    </div>
  </article>
</template>

<style scoped>
.fixed-member {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  gap: 4px 12px;
  padding: 10px 0;
  border-top: 1px solid var(--yh-line);
}

.fixed-member__id {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 8px;
  align-items: baseline;
}

.fixed-member__rank {
  grid-row: 1;
  grid-column: 2;
}

.fixed-member__stats {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 14px;
  align-items: center;
  color: var(--yh-muted);
}

.fixed-member__stars {
  display: inline-flex;
  gap: 4px;
  align-items: center;
  color: var(--yh-ink);
}
</style>

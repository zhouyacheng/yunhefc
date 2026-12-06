<script setup lang="ts">
import type { SponsorPublic, SponsorTierGroup } from '@yunhefc/shared';
import { hasSponsorDescription, sponsorTierName } from '@yunhefc/shared';
import { Button, Empty, Loading } from 'vant';
import { onMounted, ref } from 'vue';

import { listSponsors } from '../features/sponsor/api';

const groups = ref<SponsorTierGroup[]>([]);
const loading = ref(true);
const error = ref('');
const brokenLogos = ref<Set<number>>(new Set());

async function load(): Promise<void> {
  loading.value = true;
  error.value = '';
  try {
    const data = await listSponsors();
    groups.value = data.groups;
  } catch {
    error.value = '赞助商加载失败，请稍后重试';
  } finally {
    loading.value = false;
  }
}

function onLogoError(id: number): void {
  brokenLogos.value = new Set(brokenLogos.value).add(id);
}

function logoBroken(item: SponsorPublic): boolean {
  return brokenLogos.value.has(item.id);
}

onMounted(load);
</script>

<template>
  <div class="container section sponsor-wall">
    <h1 class="sponsor-wall__title">赞助商</h1>
    <div v-if="loading" class="state"><Loading size="24">加载中…</Loading></div>
    <div v-else-if="error" class="state">
      <p class="muted">{{ error }}</p>
      <Button size="small" type="primary" @click="load">重试</Button>
    </div>
    <Empty v-else-if="!groups.length" description="暂无赞助商" />
    <template v-else>
      <section v-for="group in groups" :key="group.tier" class="sponsor-group">
        <span class="sponsor-tier" :class="`sponsor-tier--${group.tier}`">
          {{ sponsorTierName(group.tier) }}
        </span>
        <div class="sponsor-grid" :class="`sponsor-grid--${group.tier}`">
          <article
            v-for="item in group.items"
            :key="item.id"
            class="sponsor-card"
            :class="`sponsor-card--${group.tier}`"
          >
            <div class="sponsor-logo">
              <img
                v-if="!logoBroken(item)"
                :src="item.logoUrl"
                :alt="item.name"
                @error="onLogoError(item.id)"
              />
              <span v-else>{{ item.name }}</span>
            </div>
            <h3>{{ item.name }}</h3>
            <p v-if="hasSponsorDescription(item)" class="sponsor-desc">{{ item.description }}</p>
          </article>
        </div>
      </section>
    </template>
  </div>
</template>

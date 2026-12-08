import { onMounted, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';

import { api } from '../../api/client';
import { mergeSeasonOptions, parseTeamSeason, serializeTeamSeason } from './query';

/** 球队页与球员详情页共用的赛季选择：URL 解析、选项加载、切换写回。 */
export function useTeamSeason() {
  const route = useRoute();
  const router = useRouter();
  const season = ref(parseTeamSeason(route.query.season));
  const seasonOptions = ref(mergeSeasonOptions([], season.value));

  async function loadSeasonOptions(): Promise<void> {
    try {
      const result = await api.get<{ items: string[] }>('/matches/seasons', {
        redirectOnUnauthorized: false,
      });
      seasonOptions.value = mergeSeasonOptions(result.items, season.value);
    } catch {
      // 选项失败不阻塞名单/列表；至少保留当前年份与已选赛季。
      seasonOptions.value = mergeSeasonOptions([], season.value);
    }
  }

  function syncSeason(raw: unknown): void {
    const next = parseTeamSeason(raw);
    season.value = next;
    if (!seasonOptions.value.includes(next)) {
      seasonOptions.value = mergeSeasonOptions(seasonOptions.value, next);
    }
  }

  function changeSeason(event: Event): void {
    const next = (event.target as HTMLSelectElement).value;
    if (next === season.value) {
      return;
    }
    void router.replace({ query: serializeTeamSeason(next) });
  }

  onMounted(() => {
    void loadSeasonOptions();
  });

  return { season, seasonOptions, syncSeason, changeSeason };
}

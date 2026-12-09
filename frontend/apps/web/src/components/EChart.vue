<script setup lang="ts">
import { BarChart, PieChart } from 'echarts/charts';
import { GridComponent, LegendComponent, TooltipComponent } from 'echarts/components';
import type { EChartsCoreOption, EChartsType } from 'echarts/core';
import { init, use } from 'echarts/core';
import { CanvasRenderer } from 'echarts/renderers';
import { onBeforeUnmount, onMounted, ref, watch } from 'vue';

// 仅注册看板用到的图表与组件，避免把整包 ECharts 打进路由 chunk。
use([BarChart, PieChart, GridComponent, LegendComponent, TooltipComponent, CanvasRenderer]);

const props = withDefaults(
  defineProps<{
    option: EChartsCoreOption;
    height?: string;
    ariaLabel?: string;
  }>(),
  { height: '220px', ariaLabel: '统计图表' },
);

const el = ref<HTMLDivElement | null>(null);
let chart: EChartsType | null = null;
let observer: ResizeObserver | null = null;

onMounted(() => {
  if (!el.value) {
    return;
  }
  chart = init(el.value, undefined, { renderer: 'canvas' });
  chart.setOption(props.option);
  observer = new ResizeObserver(() => chart?.resize());
  observer.observe(el.value);
});

watch(
  () => props.option,
  (option) => chart?.setOption(option, true),
  { deep: true },
);

onBeforeUnmount(() => {
  observer?.disconnect();
  observer = null;
  chart?.dispose();
  chart = null;
});
</script>

<template>
  <div
    ref="el"
    class="echart"
    :style="{ height: props.height }"
    role="img"
    :aria-label="props.ariaLabel"
    data-testid="echart"
  />
</template>

<style scoped>
.echart {
  width: 100%;
}
</style>

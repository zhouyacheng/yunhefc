import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

import { describe, expect, it, vi } from 'vitest';

import {
  applyChartUpdate,
  type EcCanvasComponent,
} from '../miniprogram/packageDashboard/utils/ec-canvas';

// 回归守护：MP21 图表空白的两个根因都出在组件壳构建产物上。
// 1) 必须首帧就渲染 2d canvas，否则懒加载 init 时可能命中旧 canvas（node 为空）。
// 2) ECharts 5 会调用 addEventListener/removeEventListener，组件壳需补齐。
const componentDir = '../miniprogram/packageDashboard/components/ec-canvas/';
const wxmlPath = fileURLToPath(new URL(`${componentDir}ec-canvas.wxml`, import.meta.url));
const jsPath = fileURLToPath(new URL(`${componentDir}ec-canvas.js`, import.meta.url));

describe('ec-canvas 组件壳', () => {
  const wxml = readFileSync(wxmlPath, 'utf8');
  const js = readFileSync(jsPath, 'utf8');

  it('只渲染一个 type="2d" 的 canvas', () => {
    expect(wxml.match(/<canvas/g)).toHaveLength(1);
    expect(wxml).toContain('type="2d"');
  });

  it('不再保留旧 canvas 分支', () => {
    expect(wxml).not.toContain('wx:else');
    expect(wxml).not.toContain('isUseNewCanvas');
  });

  it('为 ECharts 5 的 zrender 补齐 DOM 事件监听方法', () => {
    expect(js).toContain('WxCanvas.prototype.addEventListener');
    expect(js).toContain('WxCanvas.prototype.removeEventListener');
  });
});

describe('applyChartUpdate', () => {
  it('requests init when no chart exists yet', () => {
    const component: EcCanvasComponent = { init: vi.fn() };

    expect(applyChartUpdate(component, { series: [] }, false)).toBe(true);
  });

  it('reuses the existing chart when recreate is false', () => {
    const setOption = vi.fn();
    const dispose = vi.fn();
    const component: EcCanvasComponent = {
      chart: { setOption, dispose },
      init: vi.fn(),
    };

    expect(applyChartUpdate(component, { series: [1] }, false)).toBe(false);
    expect(setOption).toHaveBeenCalledWith({ series: [1] }, true);
    expect(dispose).not.toHaveBeenCalled();
    expect(component.chart).toBeDefined();
  });

  it('disposes the old chart and requests init when recreate is true', () => {
    const dispose = vi.fn();
    const component: EcCanvasComponent = {
      chart: { setOption: vi.fn(), dispose },
      init: vi.fn(),
    };

    expect(applyChartUpdate(component, { series: [1] }, true)).toBe(true);
    expect(dispose).toHaveBeenCalledTimes(1);
    expect(component.chart).toBeUndefined();
  });
});

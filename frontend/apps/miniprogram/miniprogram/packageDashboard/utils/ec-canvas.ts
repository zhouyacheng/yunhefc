// packageDashboard 分包内 ec-canvas 初始化复用（MP21 看板与 MP22 相互配合共用）。
// 复用已建实例只更新配置，避免重复 init 叠加与泄漏；画布高度档位变化时由调用方传
// recreate=true 销毁旧实例并按新尺寸重建；单图异常不外抛、不影响其余图表。

export interface EcCanvasComponent {
  chart?: {
    setOption: (option: Record<string, unknown>, notMerge?: boolean) => void;
    dispose: () => void;
  };
  init: (
    callback: (
      canvas: { setChart: (chart: unknown) => void },
      width: number,
      height: number,
      dpr: number,
    ) => unknown,
  ) => void;
}

interface EchartsLike {
  init: (
    canvas: unknown,
    theme: null,
    opts: { width: number; height: number; devicePixelRatio: number },
  ) => {
    setOption: (option: Record<string, unknown>) => void;
  };
}

let echartsLib: EchartsLike | null = null;

function loadEcharts(): EchartsLike {
  if (!echartsLib) {
    // eslint-disable-next-line @typescript-eslint/no-require-imports
    echartsLib = require('../components/ec-canvas/echarts').default as EchartsLike;
  }
  return echartsLib;
}

/**
 * 应用新配置：已有实例且无需重建时原位 setOption；画布尺寸档位变化（recreate）
 * 时销毁旧实例并返回 true，由调用方按新尺寸重新 init。返回 true 表示需要初始化。
 */
export function applyChartUpdate(
  component: EcCanvasComponent,
  option: Record<string, unknown>,
  recreate: boolean,
): boolean {
  if (!component.chart) {
    return true;
  }
  if (!recreate) {
    component.chart.setOption(option, true);
    return false;
  }
  component.chart.dispose();
  component.chart = undefined;
  return true;
}

export function renderEcChart(
  selector: string,
  component: EcCanvasComponent | null,
  option: Record<string, unknown>,
  label: string,
  recreate = false,
): void {
  if (!component) {
    return;
  }
  try {
    if (!applyChartUpdate(component, option, recreate)) {
      return;
    }
    const echarts = loadEcharts();
    component.init(
      (
        canvas: { setChart: (chart: unknown) => void },
        width: number,
        height: number,
        dpr: number,
      ) => {
        try {
          // WeChat Canvas 2D 物理像素上限 1365×1365，超出会静默空白；DPR 封顶 2 留足余量。
          const safeDpr = Math.min(dpr, 2);
          const chart = echarts.init(canvas, null, {
            width,
            height,
            devicePixelRatio: safeDpr,
          });
          canvas.setChart(chart);
          chart.setOption(option);
          return chart;
        } catch (error) {
          console.error(`${label}图表绘制失败`, selector, error);
          return undefined;
        }
      },
    );
  } catch (error) {
    console.error(`${label}图表初始化失败`, selector, error);
  }
}

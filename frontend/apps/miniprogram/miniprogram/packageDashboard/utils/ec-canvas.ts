// packageDashboard 分包内 ec-canvas 初始化复用（MP21 看板与 MP22 相互配合共用）。
// 复用已建实例只更新配置，避免重复 init 叠加与泄漏；单图异常不外抛、不影响其余图表。
// eslint-disable-next-line @typescript-eslint/no-require-imports
const echarts = require('../components/ec-canvas/echarts').default;

export interface EcCanvasComponent {
  chart?: { setOption: (option: Record<string, unknown>, notMerge?: boolean) => void };
  init: (
    callback: (
      canvas: { setChart: (chart: unknown) => void },
      width: number,
      height: number,
      dpr: number,
    ) => unknown,
  ) => void;
}

export function renderEcChart(
  selector: string,
  component: EcCanvasComponent | null,
  option: Record<string, unknown>,
  label: string,
): void {
  if (!component) {
    return;
  }
  try {
    if (component.chart) {
      component.chart.setOption(option, true);
      return;
    }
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

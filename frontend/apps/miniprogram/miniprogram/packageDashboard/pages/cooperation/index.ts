// MP22 相互配合（助攻）统计（02 §5.21、05 §3.24 COOP-01）：公开只读，全部已结束比赛。
import { fetchCooperation } from '../../../utils/api-client';
import {
  buildCooperationBoard,
  buildCooperationTopPairsOption,
  type CooperationBoard,
} from '../../../utils/cooperation';
import {
  createGuardedLoads,
  refreshGuard,
  type GuardedLoads,
} from '../../../utils/guarded-load';
import { enableShareMenu, staticPageShare } from '../../../utils/share';
import { PAGE_PATHS } from '../../../utils/routes';
import { renderEcChart, type EcCanvasComponent } from '../../utils/ec-canvas';

interface CooperationPageData {
  loading: boolean;
  error: string;
  board: CooperationBoard | null;
  ec: { lazyLoad: boolean };
  /** 单元格点击提示文案；空串表示不展示。 */
  cellTip: string;
}

/** 组件刚挂载时 selectComponent 可能取不到，短暂重试后再放弃。 */
const CHART_INIT_MAX_RETRIES = 5;
const CHART_INIT_RETRY_DELAY = 50;
/** 单元格提示展示时长（毫秒）。 */
const CELL_TIP_DURATION = 2000;

Page({
  ...staticPageShare('相互配合 · 云河FC', PAGE_PATHS.cooperation),

  data: {
    loading: true,
    error: '',
    board: null,
    ec: { lazyLoad: true },
    cellTip: '',
  } as CooperationPageData,

  chartOption: null as Record<string, unknown> | null,
  /** 上次绘制时的画布高度档位；null 表示尚未绘制，跨过加高阈值（6 行）时需重建图表。 */
  chartTier: null as boolean | null,
  /** 上次绘制时的配置签名；静默刷新数据未变时跳过重绘，避免切页图表闪烁。 */
  chartSignature: '',
  /** 是否已成功加载过数据；静默刷新失败时据此保留旧内容。 */
  hasLoaded: false,
  chartRetryTimer: null as ReturnType<typeof setTimeout> | null,
  cellTipTimer: null as ReturnType<typeof setTimeout> | null,
  /** 主加载的代次登记表；随页面实例回收（guarded-load module）。 */
  loadRegistry: null as GuardedLoads | null,

  guardedLoads(): GuardedLoads {
    if (!this.loadRegistry) {
      this.loadRegistry = createGuardedLoads((patch, callback) => this.setData(patch, callback));
    }
    return this.loadRegistry;
  },

  onLoad() {
    enableShareMenu();
  },

  onShow() {
    void this.load(this.hasLoaded);
  },

  onUnload() {
    this.clearChartRetry();
    this.clearCellTip();
    this.guardedLoads().dispose();
  },

  onPullDownRefresh() {
    void this.load().then(() => wx.stopPullDownRefresh());
  },

  async load(silent = false): Promise<void> {
    this.clearChartRetry();
    await this.guardedLoads().run({
      key: '',
      errorText: '相互配合加载失败，请稍后重试',
      // onShow 静默刷新保留旧矩阵与图表，不把整页打回 loading 骨架；失败时也保留旧内容并 toast。
      ...refreshGuard({
        silent,
        loaded: this.hasLoaded,
        state: this.data,
        notify: (message) => wx.showToast({ title: message, icon: 'none' }),
        onReset: () => {
          this.chartOption = null;
          this.chartSignature = '';
          this.hasLoaded = false;
        },
        fallback: { board: null },
      }),
      fetch: () => fetchCooperation(),
      map: (view) => {
        const board = buildCooperationBoard(view);
        this.chartOption =
          board.topRows.length > 0 ? buildCooperationTopPairsOption(board.topRows) : null;
        this.hasLoaded = true;
        return { board, error: '' };
      },
      // loading=false 写入并渲染完成且仍为当前代次时再初始化，确保 wx:else 内的 ec-canvas 已挂载。
      afterRender: () => this.initChart(),
    });
  },

  retry() {
    void this.load();
  },

  /** 矩阵单元格点击展示「A 助攻 B N 次」（小程序无原生 title 提示，用自定义浮层避免 toast 截断）。 */
  onCellTap(event: WechatMiniprogram.BaseEvent) {
    const title = (event.currentTarget.dataset as { title?: string }).title;
    if (!title) {
      return;
    }
    this.clearCellTip();
    this.setData({ cellTip: title });
    this.cellTipTimer = setTimeout(() => this.hideCellTip(), CELL_TIP_DURATION);
  },

  hideCellTip() {
    this.clearCellTip();
    if (this.data.cellTip) {
      this.setData({ cellTip: '' });
    }
  },

  clearCellTip() {
    if (this.cellTipTimer !== null) {
      clearTimeout(this.cellTipTimer);
      this.cellTipTimer = null;
    }
  },

  clearChartRetry() {
    if (this.chartRetryTimer !== null) {
      clearTimeout(this.chartRetryTimer);
      this.chartRetryTimer = null;
    }
  },

  initChart(retry = 0) {
    this.clearChartRetry();
    const option = this.chartOption;
    const board = this.data.board;
    if (!option || !board || board.topRows.length === 0) {
      return;
    }
    const component = this.selectComponent('#top-pairs') as unknown as EcCanvasComponent | null;
    if (!component) {
      if (retry < CHART_INIT_MAX_RETRIES) {
        this.chartRetryTimer = setTimeout(
          () => this.initChart(retry + 1),
          CHART_INIT_RETRY_DELAY,
        );
      } else {
        console.warn('相互配合图表组件未找到：#top-pairs');
      }
      return;
    }
    const recreate = this.chartTier !== null && this.chartTier !== board.tallChart;
    const signature = `${board.tallChart ? 'tall' : 'normal'}|${JSON.stringify(option)}`;
    this.chartTier = board.tallChart;
    // 静默刷新后配置未变且实例仍在时跳过重绘；实例被卸载重建或高度档位变化时仍需绘制。
    if (component.chart && !recreate && signature === this.chartSignature) {
      return;
    }
    this.chartSignature = signature;
    renderEcChart('#top-pairs', component, option, '相互配合', recreate);
  },
});

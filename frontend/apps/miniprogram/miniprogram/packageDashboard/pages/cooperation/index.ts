// MP22 相互配合（助攻）统计（02 §5.21、05 §3.24 COOP-01）：公开只读，全部已结束比赛。
import { fetchCooperation } from '../../../utils/api-client';
import {
  buildCooperationBoard,
  buildCooperationTopPairsOption,
  type CooperationBoard,
} from '../../../utils/cooperation';
import { createGuardedLoads, type GuardedLoads } from '../../../utils/guarded-load';
import { renderEcChart, type EcCanvasComponent } from '../../utils/ec-canvas';

interface CooperationPageData {
  loading: boolean;
  error: string;
  board: CooperationBoard | null;
  ec: { lazyLoad: boolean };
}

Page({
  data: {
    loading: true,
    error: '',
    board: null,
    ec: { lazyLoad: true },
  } as CooperationPageData,

  chartOption: null as Record<string, unknown> | null,
  /** 上次绘制时的画布高度档位；null 表示尚未绘制，跨过加高阈值（6 行）时需重建图表。 */
  chartTier: null as boolean | null,
  /** 主加载的代次登记表；随页面实例回收（guarded-load module）。 */
  loadRegistry: null as GuardedLoads | null,

  guardedLoads(): GuardedLoads {
    if (!this.loadRegistry) {
      this.loadRegistry = createGuardedLoads((patch, callback) => this.setData(patch, callback));
    }
    return this.loadRegistry;
  },

  onLoad() {
    wx.hideShareMenu();
  },

  onShow() {
    void this.load();
  },

  onUnload() {
    this.guardedLoads().dispose();
  },

  onPullDownRefresh() {
    void this.load().then(() => wx.stopPullDownRefresh());
  },

  async load(): Promise<void> {
    await this.guardedLoads().run({
      key: '',
      errorText: '相互配合加载失败，请稍后重试',
      fetch: () => fetchCooperation(),
      map: (view) => {
        const board = buildCooperationBoard(view);
        this.chartOption =
          board.topRows.length > 0 ? buildCooperationTopPairsOption(board.topRows) : null;
        return { board };
      },
      fallback: () => {
        this.chartOption = null;
        return { board: null };
      },
      // loading=false 写入并渲染完成且仍为当前代次时再初始化，确保 wx:else 内的 ec-canvas 已挂载。
      afterRender: () => this.initChart(),
    });
  },

  retry() {
    void this.load();
  },

  initChart() {
    const option = this.chartOption;
    const board = this.data.board;
    if (!option || !board || board.topRows.length === 0) {
      return;
    }
    const component = this.selectComponent('#top-pairs') as unknown as EcCanvasComponent | null;
    if (!component) {
      console.warn('相互配合图表组件未找到：#top-pairs');
      return;
    }
    const recreate = this.chartTier !== null && this.chartTier !== board.tallChart;
    this.chartTier = board.tallChart;
    renderEcChart('#top-pairs', component, option, '相互配合', recreate);
  },
});

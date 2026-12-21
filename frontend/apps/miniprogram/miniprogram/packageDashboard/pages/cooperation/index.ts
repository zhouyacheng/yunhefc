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
  /** 主加载的代次登记表；随页面实例回收（guarded-load module）。 */
  loadRegistry: null as GuardedLoads | null,

  guardedLoads(): GuardedLoads {
    if (!this.loadRegistry) {
      this.loadRegistry = createGuardedLoads((patch) => this.setData(patch));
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
      after: () => {
        // setData 回调在视图层渲染完成后触发，确保 wx:else 内的 ec-canvas 已挂载；
        // wx.nextTick 可能早于组件挂载，导致 selectComponent 返回 null 而图表空白。
        this.setData({}, () => this.initChart());
      },
    });
  },

  retry() {
    void this.load();
  },

  initChart(retry = 0) {
    const option = this.chartOption;
    if (!option || !this.data.board || this.data.board.topRows.length === 0) {
      return;
    }
    const component = this.selectComponent('#top-pairs') as unknown as EcCanvasComponent | null;
    if (!component) {
      if (retry < 5) {
        setTimeout(() => this.initChart(retry + 1), 50);
      }
      return;
    }
    renderEcChart('#top-pairs', component, option, '相互配合');
  },
});

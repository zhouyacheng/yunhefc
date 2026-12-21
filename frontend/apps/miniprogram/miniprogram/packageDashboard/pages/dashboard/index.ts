// MP21 球队看板（02 §5.20、05 §3.22 DBD-01）：只读聚合，仅持 dashboard:view:any 的正式球员与管理员可见。
import { fetchTeamDashboard } from '../../../utils/api-client';
import {
  buildDashboardBoard,
  buildDashboardOptions,
  dashboardAccessState,
  type DashboardAccessState,
  type DashboardBoardView,
  type DashboardChartOptions,
} from '../../../utils/dashboard';
import { getPermissions, getUser, sessionReady } from '../../../utils/session';
import { renderEcChart, type EcCanvasComponent } from '../../utils/ec-canvas';

interface DashboardPageData {
  access: DashboardAccessState | 'loading';
  loading: boolean;
  error: string;
  board: DashboardBoardView | null;
  ec: { lazyLoad: boolean };
}

Page({
  data: {
    access: 'loading',
    loading: true,
    error: '',
    board: null,
    ec: { lazyLoad: true },
  } as DashboardPageData,

  chartOptions: null as DashboardChartOptions | null,
  requestSeq: 0,

  onLoad() {
    wx.hideShareMenu();
  },

  onShow() {
    void this.bootstrap();
  },

  onPullDownRefresh() {
    if (this.data.access !== 'ok') {
      wx.stopPullDownRefresh();
      return;
    }
    void this.load(true).then(() => wx.stopPullDownRefresh());
  },

  async bootstrap() {
    await sessionReady();
    const access = dashboardAccessState(getUser(), getPermissions());
    this.setData({ access });
    if (access === 'ok') {
      await this.load(false);
    }
  },

  async load(silent: boolean): Promise<void> {
    const seq = ++this.requestSeq;
    if (!silent) {
      this.setData({ loading: true, error: '' });
    }
    try {
      const view = await fetchTeamDashboard();
      if (seq !== this.requestSeq) {
        return;
      }
      this.chartOptions = buildDashboardOptions(view);
      this.setData(
        {
          loading: false,
          error: '',
          board: buildDashboardBoard(view),
        },
        () => this.initCharts(),
      );
    } catch {
      if (seq !== this.requestSeq) {
        return;
      }
      this.setData({ loading: false, error: '球队看板加载失败，请稍后重试' });
    }
  },

  retry() {
    void this.load(false);
  },

  goLogin() {
    wx.navigateTo({ url: '/pages/login/index' });
  },

  initCharts() {
    const options = this.chartOptions;
    const board = this.data.board;
    if (!options || !board) {
      return;
    }
    const charts: Array<[string, Record<string, unknown>, boolean]> = [
      ['#positions', options.positions, board.charts.positions],
      ['#goals', options.goals, board.charts.goals],
      ['#monthly-goals', options.monthlyGoals, board.charts.monthlyGoals],
      ['#registrations', options.registrations, board.charts.registrations],
      ['#regions', options.regions, board.charts.regions],
      ['#ledger', options.ledger, board.charts.ledger],
    ];
    for (const [selector, option, visible] of charts) {
      if (!visible) {
        continue;
      }
      const component = this.selectComponent(selector) as unknown as EcCanvasComponent | null;
      renderEcChart(selector, component, option, '看板');
    }
  },
});

// P-212：本页路由已在 app.json 取消注册，文件暂保留但不可达。
import type { VoteDetail } from '../../types/api';
import { fetchVote, submitVoteBallot, withdrawVoteBallot } from '../../utils/api-client';
import {
  errorMessage,
  NOT_FOUND,
  shouldRefreshAfterVoteConflict,
  VOTE_ALREADY_CLOSED,
} from '../../utils/api-errors';
import { confirmDialog } from '../../utils/confirm';
import { formatDateTime } from '../../utils/datetime';
import { createGuardedLoads, type GuardedLoads } from '../../utils/guarded-load';
import { invalidate } from '../../utils/invalidation';
import { ApiError } from '../../utils/request';
import { getPermissions, getUser } from '../../utils/session';
import {
  buildVoteOptionRows,
  toggleVoteSelection,
  voteAccessState,
  voteActable,
  voteChoiceText,
  voteClosedText,
  voteCountdownText,
  voteDisplayTone,
  voteIdFromQuery,
  voteStatusLabel,
  voteSubmitLabel,
  voteTieHintVisible,
  type VoteAccessState,
  type VoteOptionRow,
} from '../../utils/vote';

function isNotFound(error: unknown): boolean {
  return error instanceof ApiError && (error.code === NOT_FOUND || error.statusCode === 404);
}

Page({
  data: {
    id: 0,
    access: 'loading' as 'loading' | VoteAccessState,
    notFound: false,
    detail: null as VoteDetail | null,
    detailLoading: true,
    detailError: '',
    options: [] as VoteOptionRow[],
    selectedIds: [] as number[],
    statusText: '',
    statusTone: 'open',
    deadlineText: '',
    choiceText: '',
    progressText: '',
    countdownText: '',
    actable: false,
    closedText: '',
    tieHint: false,
    submitLabel: '提交投票',
    canWithdraw: false,
    submitting: false,
    withdrawing: false,
    brokenImages: {} as Record<string, true>,
  },

  /** 门禁、详情加载与 30 秒周期共用的代次登记表；随页面实例回收。 */
  loadRegistry: null as GuardedLoads | null,

  guardedLoads(): GuardedLoads {
    if (!this.loadRegistry) {
      this.loadRegistry = createGuardedLoads((patch) => this.setData(patch));
    }
    return this.loadRegistry;
  },

  onLoad(options: Record<string, string | undefined>) {
    // 投票不对外公开，不提供右上角转发入口（02 MP17）。
    wx.hideShareMenu();
    const loads = this.guardedLoads();
    loads.every(30_000, () => this.syncCountdown());
    const id = voteIdFromQuery(options.id) ?? 0;
    this.setData({ id });
    if (!id) {
      this.setData({ access: 'ok', notFound: true, detailLoading: false });
      return;
    }
    void loads.boot({
      pending: { access: 'loading' },
      resolve: () => ({ access: voteAccessState(getUser(), getPermissions()) }),
      after: async (patch) => {
        if (patch.access !== 'ok') {
          return;
        }
        await this.loadDetail();
      },
    });
  },

  onShow() {
    // 首帧由 onLoad 负责，避免重复请求。
    const loads = this.guardedLoads();
    loads.show();
    void loads.refresh();
  },

  onHide() {
    this.guardedLoads().hide();
  },

  onUnload() {
    this.guardedLoads().dispose();
  },

  onPullDownRefresh() {
    if (this.data.access !== 'ok' || !this.data.id) {
      wx.stopPullDownRefresh();
      return;
    }
    void this.loadDetail(true).then(() => wx.stopPullDownRefresh());
  },

  goLogin() {
    void wx.navigateTo({ url: '/pages/login/index' });
  },

  goBack() {
    wx.navigateBack({
      fail: () => wx.redirectTo({ url: '/pages/votes/index' }),
    });
  },

  /** 详情 → 展示字段补丁；客户端截止兜底：过截止即按终态展示徽标（同 Web effectiveClosed），不必等服务端落库。 */
  detailPatch(detail: VoteDetail): Record<string, unknown> {
    const now = Date.now();
    const closed = detail.closed || now >= Date.parse(detail.deadlineAt);
    return {
      detail,
      detailLoading: false,
      detailError: '',
      notFound: false,
      selectedIds: detail.myChoiceOptionIds,
      options: buildVoteOptionRows(detail.options, detail.myChoiceOptionIds),
      statusText: voteStatusLabel(detail.status, closed),
      statusTone: voteDisplayTone(detail.status, closed),
      deadlineText: formatDateTime(detail.deadlineAt) || '—',
      choiceText: voteChoiceText(detail.maxChoices),
      progressText: `已投 ${detail.votedCount} / 应投 ${detail.eligibleCount}`,
      countdownText: detail.status === 0 ? voteCountdownText(detail.deadlineAt, now) : '',
      actable: voteActable(detail, now),
      closedText: voteClosedText(detail, now),
      tieHint: voteTieHintVisible(detail, now),
      submitLabel: voteSubmitLabel(detail),
      canWithdraw: detail.myChoiceOptionIds.length > 0,
    };
  },

  applyDetail(detail: VoteDetail): void {
    this.setData(this.detailPatch(detail));
  },

  /** silent=true（下拉刷新）失败保留旧详情仅提示；写后刷新失败进入可重试错误态（同 Web C15）。 */
  async loadDetail(silent = false): Promise<void> {
    if (!this.data.id) {
      return;
    }
    await this.guardedLoads().run({
      key: 'detail',
      errorText: '投票加载失败，请稍后重试',
      begin: () =>
        this.data.detail ? { detailLoading: false, detailError: this.data.detailError } : {},
      fetch: () => fetchVote(this.data.id),
      map: (detail) => this.detailPatch(detail),
      fail: (error, message) => {
        if (isNotFound(error)) {
          return { notFound: true, detail: null };
        }
        if (silent && this.data.detail) {
          wx.showToast({ title: message, icon: 'none' });
          return { detailError: message };
        }
        // 撤票/冲突后刷新失败不能停留旧「已投」态：清空详情进入错误态，提供重试入口。
        return { detailError: message, detail: null };
      },
    });
  },

  retryDetail() {
    void this.loadDetail();
  },

  /** 30 秒同步倒计时、徽标与本地截止门禁；过截止即隐藏操作，写操作仍由服务端兜底。 */
  syncCountdown(): void {
    const detail = this.data.detail;
    if (!detail) {
      return;
    }
    const now = Date.now();
    const closed = detail.closed || now >= Date.parse(detail.deadlineAt);
    const statusText = voteStatusLabel(detail.status, closed);
    const statusTone = voteDisplayTone(detail.status, closed);
    const countdownText = detail.status === 0 ? voteCountdownText(detail.deadlineAt, now) : '';
    const actable = voteActable(detail, now);
    const closedText = voteClosedText(detail, now);
    const tieHint = voteTieHintVisible(detail, now);
    if (
      statusText !== this.data.statusText ||
      statusTone !== this.data.statusTone ||
      countdownText !== this.data.countdownText ||
      actable !== this.data.actable ||
      closedText !== this.data.closedText ||
      tieHint !== this.data.tieHint
    ) {
      this.setData({ statusText, statusTone, countdownText, actable, closedText, tieHint });
    }
  },

  selectOption(event: WechatMiniprogram.BaseEvent) {
    const detail = this.data.detail;
    if (!detail || !this.data.actable || this.data.submitting || this.data.withdrawing) {
      return;
    }
    const id = Number(event.currentTarget.dataset.id);
    if (!id) {
      return;
    }
    const { ids, error } = toggleVoteSelection(this.data.selectedIds, id, detail.maxChoices);
    if (error) {
      wx.showToast({ title: error, icon: 'none' });
      return;
    }
    this.setData({ selectedIds: ids, options: buildVoteOptionRows(detail.options, ids) });
  },

  async submit(): Promise<void> {
    const detail = this.data.detail;
    if (!detail || this.data.submitting || this.data.withdrawing) {
      return;
    }
    if (!this.data.actable) {
      this.syncCountdown();
      return;
    }
    if (this.data.selectedIds.length === 0) {
      wx.showToast({ title: '请至少选择 1 个选项', icon: 'none' });
      return;
    }
    const wasBalloted = detail.myChoiceOptionIds.length > 0;
    this.setData({ submitting: true });
    try {
      const next = await submitVoteBallot(detail.id, this.data.selectedIds);
      this.applyDetail(next);
      invalidate('votes');
      wx.showToast({ title: wasBalloted ? '投票已更新' : '投票成功', icon: 'none' });
    } catch (error) {
      await this.handleWriteError(error, '投票失败，请稍后重试');
    } finally {
      this.setData({ submitting: false });
    }
  },

  async withdraw(): Promise<void> {
    const detail = this.data.detail;
    if (!detail || this.data.submitting || this.data.withdrawing || !this.data.canWithdraw) {
      return;
    }
    if (!this.data.actable) {
      this.syncCountdown();
      return;
    }
    if (
      !(await confirmDialog(
        '撤回投票',
        '撤回后本次投票不再计入你的选票，截止前还可重新投票。确认撤回？',
      ))
    ) {
      return;
    }
    this.setData({ withdrawing: true });
    try {
      await withdrawVoteBallot(detail.id);
      invalidate('votes');
      wx.showToast({ title: '已撤票', icon: 'none' });
      await this.loadDetail();
    } catch (error) {
      await this.handleWriteError(error, '撤票失败，请稍后重试');
    } finally {
      this.setData({ withdrawing: false });
    }
  },

  /** 40921 提示「投票已结束或已取消」；冲突后刷新详情（02 §5.16）。 */
  async handleWriteError(error: unknown, fallback: string): Promise<void> {
    if (error instanceof ApiError && error.code === VOTE_ALREADY_CLOSED) {
      wx.showToast({ title: '投票已结束或已取消', icon: 'none' });
    } else {
      wx.showToast({ title: errorMessage(error, fallback), icon: 'none' });
    }
    if (shouldRefreshAfterVoteConflict(error)) {
      await this.loadDetail();
    }
  },

  /** 按 URL 键控（同 MP14）：刷新拿到新签名 URL 即自动重试，不永久占位。 */
  onImageError(event: WechatMiniprogram.BaseEvent) {
    const url = String(event.currentTarget.dataset.url ?? '');
    if (!url) {
      return;
    }
    this.setData({ brokenImages: { ...this.data.brokenImages, [url]: true } });
  },
});

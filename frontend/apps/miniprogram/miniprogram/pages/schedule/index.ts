import { errorMessage } from '../../utils/api-errors';
import { currentShanghaiMonth } from '../../utils/datetime';
import { filterDrawerHandlers } from '../../utils/filter-drawer';
import { listMatches } from '../../utils/api-client';
import { enableShareMenu, staticPageShare } from '../../utils/share';
import { flushWebviewPreload, scheduleWebviewPreload } from '../../utils/webview-preload';
import { PAGE_PATHS } from '../../utils/routes';
import {
  TIME_FILTER_MAX,
  TIME_FILTER_MIN,
  patchMonth,
  patchRange,
  rangeError,
} from '../../utils/time-filter';
import { buildMatchCard, type MatchCardView } from '../../utils/match-view';
import {
  PAGE_SIZE_LABELS,
  PAGE_SIZE_OPTIONS,
  createPagerState,
  pageNumbersOf,
  type PagerState,
} from '../../utils/pager';
import {
  DEFAULT_PAGE_SIZE,
  STATUS_OPTIONS,
  TYPE_OPTIONS,
  emptyScheduleFilters,
  fromScheduleForm,
  sameForm,
  scheduleFeedKey,
  toAppliedForm,
  toScheduleForm,
  type ScheduleForm,
} from '../../utils/schedule-query';

const AUTO_APPLY_DELAY = 300;
const ERROR_TEXT = '加载失败，请稍后重试';

type ScheduleFormExtras = Partial<{
  typeIndex: number;
  statusIndex: number;
  monthPickerValue: string;
  rangeDraftStart: string;
  rangeDraftEnd: string;
  rangeOpen: boolean;
  filtersOpen: boolean;
}>;

/** replace 清空列表展示加载态；refresh 保留下拉刷新前的列表，失败时仅提示并可重试。 */
type PageLoadMode = 'replace' | 'refresh';

let requestSeq = 0;
let unloading = false;
let autoTimer: ReturnType<typeof setTimeout> | undefined;
/** 当前列表对应的已生效筛选串；用于同筛选重复应用时避免多余请求。 */
let appliedFilterKey = '';

function cancelAutoApply(): void {
  if (autoTimer !== undefined) {
    clearTimeout(autoTimer);
    autoTimer = undefined;
  }
}

Page({
  ...filterDrawerHandlers,
  ...staticPageShare('赛程 · 云河FC', PAGE_PATHS.schedule),

  data: {
    pager: createPagerState<MatchCardView>(DEFAULT_PAGE_SIZE) as PagerState<MatchCardView>,
    pageSizeLabels: PAGE_SIZE_LABELS as readonly string[],
    form: toScheduleForm(emptyScheduleFilters()) as ScheduleForm,
    appliedForm: toAppliedForm(emptyScheduleFilters()) as ScheduleForm,
    typeOptions: TYPE_OPTIONS,
    statusOptions: STATUS_OPTIONS,
    typeIndex: 0,
    statusIndex: 0,
    venueVisible: true,
    timeFilterMin: TIME_FILTER_MIN,
    timeFilterMax: TIME_FILTER_MAX,
    monthPickerValue: `${toScheduleForm(emptyScheduleFilters()).month}-01`,
    rangeDraftStart: '',
    rangeDraftEnd: '',
    rangeOpen: false,
    filtersOpen: false,
  },

  onLoad() {
    enableShareMenu();
    unloading = false;
    requestSeq += 1;
    const filters = emptyScheduleFilters();
    const form = toScheduleForm(filters);
    const applied = toAppliedForm(filters);
    appliedFilterKey = scheduleFeedKey(fromScheduleForm(applied));
    this.setData({
      form,
      appliedForm: applied,
      monthPickerValue: `${form.month}-01`,
    });
    void this.fetchPage(1, 'replace');
  },

  onShow() {
    scheduleWebviewPreload();
  },

  onHide() {
    flushWebviewPreload();
  },

  onPullDownRefresh() {
    void this.fetchPage(this.pager().page, 'refresh').then(() => wx.stopPullDownRefresh());
  },

  onUnload() {
    cancelAutoApply();
    unloading = true;
    requestSeq += 1;
  },

  pager(): PagerState<MatchCardView> {
    return this.data.pager as PagerState<MatchCardView>;
  },

  async fetchPage(page: number, mode: PageLoadMode) {
    const seq = ++requestSeq;
    const current = this.pager();
    const filters = fromScheduleForm(this.data.appliedForm as ScheduleForm);
    const targetPage = Math.max(1, Math.floor(page) || 1);
    this.setData({
      pager: {
        ...current,
        loading: true,
        error: '',
        page: targetPage,
        ...(mode === 'replace' ? { items: [], loaded: false } : {}),
      },
    });
    try {
      const result = await listMatches({
        filters,
        page: targetPage,
        pageSize: current.pageSize,
      });
      if (seq !== requestSeq || unloading) {
        return;
      }
      if (result.totalPages > 0 && targetPage > result.totalPages) {
        await this.fetchPage(result.totalPages, mode);
        return;
      }
      this.setData({
        pager: {
          ...this.pager(),
          items: result.items.map(buildMatchCard),
          page: result.page,
          total: result.total,
          totalPages: result.totalPages,
          pageNumbers: pageNumbersOf(result.page, result.totalPages),
          loading: false,
          loaded: true,
          error: '',
        },
      });
    } catch (error) {
      if (seq !== requestSeq || unloading) {
        return;
      }
      const message = errorMessage(error, ERROR_TEXT);
      this.setData({
        pager: {
          ...this.pager(),
          loading: false,
          loaded: true,
          error: message,
        },
      });
      if (mode === 'refresh' && this.pager().items.length > 0) {
        wx.showToast({ title: message, icon: 'none' });
      }
    }
  },

  patchForm(patch: Partial<ScheduleForm>, extra: ScheduleFormExtras = {}) {
    const form = { ...(this.data.form as ScheduleForm), ...patch };
    this.setData({ form, ...extra });
    this.scheduleAutoApply(form);
  },

  scheduleAutoApply(form: ScheduleForm) {
    cancelAutoApply();
    if (sameForm(form, this.data.appliedForm as ScheduleForm)) {
      return;
    }
    autoTimer = setTimeout(() => {
      autoTimer = undefined;
      this.applyFilters(form);
    }, AUTO_APPLY_DELAY);
  },

  applyNow() {
    cancelAutoApply();
    this.applyFilters(this.data.form as ScheduleForm);
  },

  applyFilters(form: ScheduleForm) {
    const filters = fromScheduleForm(form);
    const key = scheduleFeedKey(filters);
    this.setData({ appliedForm: { ...form } });
    if (key === appliedFilterKey) {
      if (this.pager().page > 1) {
        void wx.pageScrollTo({ scrollTop: 0 });
        void this.fetchPage(1, 'replace');
      }
      return;
    }
    appliedFilterKey = key;
    void wx.pageScrollTo({ scrollTop: 0 });
    void this.fetchPage(1, 'replace');
  },

  onTypeChange(event: WechatMiniprogram.PickerChange) {
    const index = Number(event.detail.value);
    const option = TYPE_OPTIONS[index];
    this.patchForm({ type: option ? option.value : '' }, { typeIndex: index });
  },

  onStatusChange(event: WechatMiniprogram.PickerChange) {
    const index = Number(event.detail.value);
    const option = STATUS_OPTIONS[index];
    this.patchForm({ status: option ? option.value : '' }, { statusIndex: index });
  },

  onVenueInput(event: WechatMiniprogram.Input) {
    this.patchForm({ venue: event.detail.value });
  },

  onVenueConfirm() {
    this.applyNow();
  },

  onMonthChange(event: WechatMiniprogram.PickerChange) {
    const month = String(event.detail.value).slice(0, 7);
    this.patchForm(patchMonth(month), {
      monthPickerValue: `${month}-01`,
      rangeDraftStart: '',
      rangeDraftEnd: '',
    });
  },

  clearMonth() {
    this.patchForm({ month: '' }, { monthPickerValue: `${currentShanghaiMonth()}-01` });
  },

  /** 清空后原生 picker 默认停在当月，重复确认不会触发 change；提供显式恢复入口。 */
  selectCurrentMonth() {
    const month = currentShanghaiMonth();
    this.patchForm(patchMonth(month), { monthPickerValue: `${month}-01` });
  },

  openRange() {
    const form = this.data.form as ScheduleForm;
    this.setData({
      rangeOpen: true,
      rangeDraftStart: form.startDate,
      rangeDraftEnd: form.endDate,
    });
  },

  closeRange() {
    this.setData({ rangeOpen: false });
  },

  onRangeStartChange(event: WechatMiniprogram.PickerChange) {
    this.setData({ rangeDraftStart: String(event.detail.value) });
  },

  onRangeEndChange(event: WechatMiniprogram.PickerChange) {
    this.setData({ rangeDraftEnd: String(event.detail.value) });
  },

  confirmRange() {
    const { rangeDraftStart: startDate, rangeDraftEnd: endDate } = this.data;
    const error = rangeError(startDate, endDate);
    if (error) {
      wx.showToast({ title: error, icon: 'none' });
      return;
    }
    this.patchForm(patchRange(startDate, endDate), { rangeOpen: false });
  },

  clearRange() {
    this.patchForm(
      { startDate: '', endDate: '' },
      { rangeOpen: false, rangeDraftStart: '', rangeDraftEnd: '' },
    );
  },

  resetFilters() {
    cancelAutoApply();
    const filters = emptyScheduleFilters();
    const form = toScheduleForm(filters);
    const key = scheduleFeedKey(filters);
    this.setData({
      form,
      appliedForm: toAppliedForm(filters),
      typeIndex: 0,
      statusIndex: 0,
      monthPickerValue: `${form.month}-01`,
      rangeDraftStart: '',
      rangeDraftEnd: '',
    });
    void wx.pageScrollTo({ scrollTop: 0 });
    const pager = this.pager();
    const canKeepCurrent =
      key === appliedFilterKey &&
      pager.page === 1 &&
      pager.loaded &&
      !pager.error &&
      pager.items.length > 0;
    if (canKeepCurrent) {
      return;
    }
    appliedFilterKey = key;
    void this.fetchPage(1, 'replace');
  },

  retry() {
    void this.fetchPage(this.pager().page, 'replace');
  },

  goToPage(event: WechatMiniprogram.BaseEvent) {
    const pager = this.pager();
    const page = Number(event.currentTarget.dataset.page);
    if (
      !Number.isInteger(page) ||
      page < 1 ||
      page > pager.totalPages ||
      page === pager.page ||
      pager.loading
    ) {
      return;
    }
    void wx.pageScrollTo({ scrollTop: 0 });
    void this.fetchPage(page, 'replace');
  },

  onPageSizeChange(event: WechatMiniprogram.PickerChange) {
    const index = Number(event.detail.value);
    const size = PAGE_SIZE_OPTIONS[index];
    const pager = this.pager();
    if (!size || size === pager.pageSize) {
      return;
    }
    this.setData({
      pager: { ...pager, pageSize: size, pageSizeIndex: index, page: 1 },
    });
    void wx.pageScrollTo({ scrollTop: 0 });
    void this.fetchPage(1, 'replace');
  },

  /** wx.navigateTo 返回时页面实例保留当前页与筛选，不设 onShow 重载。 */
  goDetail(event: WechatMiniprogram.BaseEvent) {
    const id = event.currentTarget.dataset.id as number;
    void wx.navigateTo({ url: `/pages/match-detail/index?id=${id}` });
  },
});

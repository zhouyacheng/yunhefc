// MP17 投票筛选的唯一编码口径：状态/时间选项与 feed key 互转集中在此（P-178、P-180）。
// 小程序不设范围分段：状态默认「进行中」，由筛选抽屉切换；进行中按截止升序，其余按创建倒序。
import type { VoteStatus } from '../types/api';
import { normalizeTimeRange, timeRangeEntries, timeRangeParams } from './time-filter';
import type { MonthRange } from './time-filter';

export interface VoteFilters extends MonthRange {
  status: VoteStatus | '';
}

export interface VoteStatusFilterOption {
  value: VoteStatus | '';
  label: string;
}

/** 状态按有效状态筛选（进行中含未过截止；已结束含已过截止未落库）。 */
export const VOTE_STATUS_FILTER_OPTIONS: VoteStatusFilterOption[] = [
  { value: '', label: '全部' },
  { value: 0, label: '进行中' },
  { value: 1, label: '已结束' },
  { value: 2, label: '已取消' },
];

/** 默认进行中；下标与 VOTE_STATUS_FILTER_OPTIONS 对齐。 */
export const DEFAULT_VOTE_STATUS_INDEX = 1;

export const DEFAULT_VOTE_FILTERS: VoteFilters = {
  status: 0,
  month: '',
  startDate: '',
  endDate: '',
};

/** 有效日期范围优先于月份；两者互斥，非法值回落为空。 */
function normalizeVoteTime(filters: VoteFilters): VoteFilters {
  const time = normalizeTimeRange(filters);
  return {
    ...filters,
    month: time.month ?? '',
    startDate: time.startDate ?? '',
    endDate: time.endDate ?? '',
  };
}

/** key = 状态 + 非空时间条件（如 `status=1&month=2026-11`），同时用作 PagedFeed 的 key。 */
export function voteFeedKey(filters: VoteFilters): string {
  const normalized = normalizeVoteTime(filters);
  return [`status=${normalized.status}`, ...timeRangeEntries(normalized)].join('&');
}

export const DEFAULT_VOTE_KEY = voteFeedKey(DEFAULT_VOTE_FILTERS);

/** 页面控件状态；statusIndex 对应抽屉下拉选项下标。 */
export interface VoteFilterState {
  statusIndex: number;
  month: string;
  startDate: string;
  endDate: string;
}

export function voteFiltersFromState(state: VoteFilterState): VoteFilters {
  return {
    status: VOTE_STATUS_FILTER_OPTIONS[state.statusIndex]?.value ?? '',
    month: state.month,
    startDate: state.startDate,
    endDate: state.endDate,
  };
}

function parseStatus(value: string | undefined): VoteStatus | '' {
  if (value === undefined) {
    return DEFAULT_VOTE_FILTERS.status;
  }
  if (value === '') {
    return '';
  }
  const code = Number(value);
  return VOTE_STATUS_FILTER_OPTIONS.some((option) => option.value === code)
    ? (code as VoteStatus)
    : DEFAULT_VOTE_FILTERS.status;
}

function parseParams(key: string): Record<string, string> {
  const params: Record<string, string> = {};
  for (const part of key.split('&')) {
    const index = part.indexOf('=');
    if (index > 0) {
      params[part.slice(0, index)] = part.slice(index + 1);
    }
  }
  return params;
}

export function parseVoteFeedKey(key: string): VoteFilters {
  const params = parseParams(key);
  return normalizeVoteTime({
    status: parseStatus(params.status),
    month: params.month ?? '',
    startDate: params.startDate ?? '',
    endDate: params.endDate ?? '',
  });
}

export interface VoteListParams {
  scope: number;
  status?: VoteStatus;
  month?: string;
  startDate?: string;
  endDate?: string;
}

/**
 * VOT-01 参数：空值不下发。
 * 进行中沿用 scope=0（按截止时间升序）；其余状态与「全部」用 scope=2，排序按创建时间倒序。
 */
export function voteListQuery(filters: VoteFilters): VoteListParams {
  const normalized = normalizeVoteTime(filters);
  const query: VoteListParams = {
    scope: normalized.status === 0 ? 0 : 2,
    ...timeRangeParams(normalized),
  };
  // 进行中由 scope=0 表达，不重复下发 status=0。
  if (normalized.status !== '' && normalized.status !== 0) {
    query.status = normalized.status;
  }
  return query;
}

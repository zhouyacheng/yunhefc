/**
 * 写冲突协议 module（05 §2.3）：域→码集注册表 + 分类 + 刷新编排。
 * 各页分叉的 REFRESH_CONFLICT_CODES / needsRefresh / handleBallotConflict 收拢于此；
 * UX 渲染（关对话框/回填/toast/inline）与 version 取数留页面。
 * 语义例外不入域集：LED-10 分类保存的 40901（名称重复复用码）、
 * ACTIVITY_SIGNUP_BUSY 40919（刷新无意义）、40915 结果未知重试编排。
 */
import { ERROR_CODES, isApiError } from './errors';

export type WriteConflictKind = 'version' | 'state' | 'refresh';

export type WriteConflictDomain =
  | 'match'
  | 'activity'
  | 'vote'
  | 'event'
  | 'lineup'
  | 'grouping'
  | 'ledger'
  | 'fixedgroup';

export interface WriteConflict {
  kind: WriteConflictKind;
  /** 命中的业务码：域内多码同 kind 时页面据此分支，避免再判 caught。 */
  code: number;
  /** 仅 40901 payload data.currentVersion 存在时为数字（05 §2.3）。 */
  currentVersion?: number;
}

type DomainRegistry = Readonly<Record<number, WriteConflictKind>>;

const DOMAINS: Readonly<Record<WriteConflictDomain, DomainRegistry>> = {
  match: {
    [ERROR_CODES.VERSION_CONFLICT]: 'version',
    [ERROR_CODES.DUPLICATE_ACTIVE_REGISTRATION]: 'refresh',
    [ERROR_CODES.CAPACITY_FULL]: 'refresh',
    [ERROR_CODES.MATCH_STATE_CONFLICT]: 'state',
  },
  activity: {
    [ERROR_CODES.VERSION_CONFLICT]: 'version',
    [ERROR_CODES.ACTIVITY_SIGNUP_CONFLICT]: 'state',
    [ERROR_CODES.ACTIVITY_STATE_CONFLICT]: 'state',
    [ERROR_CODES.ACTIVITY_FULL]: 'state',
  },
  vote: {
    [ERROR_CODES.VERSION_CONFLICT]: 'version',
    [ERROR_CODES.VOTE_ALREADY_CLOSED]: 'state',
  },
  event: {
    [ERROR_CODES.VERSION_CONFLICT]: 'version',
    [ERROR_CODES.MATCH_STATE_CONFLICT]: 'state',
  },
  lineup: {
    [ERROR_CODES.VERSION_CONFLICT]: 'version',
    [ERROR_CODES.MATCH_STATE_CONFLICT]: 'state',
  },
  grouping: {
    [ERROR_CODES.MATCH_STATE_CONFLICT]: 'state',
    [ERROR_CODES.GROUPING_FINGERPRINT_CONFLICT]: 'state',
  },
  ledger: {
    [ERROR_CODES.VERSION_CONFLICT]: 'version',
  },
  fixedgroup: {
    [ERROR_CODES.FIXED_GROUP_LOCKED]: 'state',
    [ERROR_CODES.FIXED_GROUP_SWAP_INVALID]: 'state',
    [ERROR_CODES.FIXED_GROUP_ROSTER_INVALID]: 'state',
  },
};

/** 纯分类器（Lineup 等不自动刷新的页面消费）；非冲突返回 null。 */
export function writeConflict(
  caught: unknown,
  domain: WriteConflictDomain,
): WriteConflict | null {
  if (!isApiError(caught)) {
    return null;
  }
  const kind = DOMAINS[domain][caught.code];
  if (!kind) {
    return null;
  }
  const data = caught.data as { currentVersion?: unknown } | null | undefined;
  const currentVersion =
    caught.code === ERROR_CODES.VERSION_CONFLICT && typeof data?.currentVersion === 'number'
      ? data.currentVersion
      : undefined;
  return currentVersion === undefined
    ? { kind, code: caught.code }
    : { kind, code: caught.code, currentVersion };
}

/** 分类 + 恰好一次 await refresh；refresh 由页面注入（feed 刷新/picker 重载/详情 load）。 */
export async function resolveWriteConflict(
  caught: unknown,
  domain: WriteConflictDomain,
  refresh: () => Promise<void>,
): Promise<WriteConflict | null> {
  const conflict = writeConflict(caught, domain);
  if (!conflict) {
    return null;
  }
  await refresh();
  return conflict;
}

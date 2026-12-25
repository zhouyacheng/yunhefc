import type { DashboardChartVisibility } from './dashboard';
import type { HomeMenuVisibility } from './home-menu';

/** SET-01/SET-02 的系统配置（05 §3.12）。 */
export interface SystemSettings {
  maxPlayers: number;
  maxGuests: number;
  maxWaitlist: number;
  /** 每周一自动创建本周六的队内赛；缺失时后端按 true 返回。 */
  autoCreateMatch: boolean;
  /** 每周六 12:00 按球员星级均衡自动分组；缺失时后端按 true 返回。 */
  autoGrouping: boolean;
  /** 自动建赛字段模板；缺失或非法字段按默认值返回。 */
  autoCreateMatchTitle: string;
  autoCreateMatchVenue: string;
  autoCreateMatchHomeTeam: string;
  autoCreateMatchAwayTeam: string;
  autoCreateMatchFormat: string;
  /** 自动建赛比赛类型，仅支持 1-队内赛 / 2-训练赛。 */
  autoCreateMatchType: number;
  /** 自动建赛比赛类型标签（只读派生）。 */
  autoCreateMatchTypeLabel: string;
  autoCreateMatchIncludeGuests: boolean;
  autoCreateMatchScoreHome: number;
  autoCreateMatchScoreAway: number;
  /** 比赛报名截止时刻（开赛前一天 HH:mm）；缺失或非法时后端按 20:00 返回。 */
  signupDeadlineTime: string;
  /** 比赛报名锁定时刻（开赛前一天 HH:mm）；缺失或非法时后端按 20:01 返回。 */
  cancelLockTime: string;
  dashboardCharts: DashboardChartVisibility;
  homeMenus: HomeMenuVisibility;
  /** 小程序最低可用版本（x.y.z）；空字符串表示不限制。 */
  miniprogramMinVersion: string;
}

export const DEFAULT_SIGNUP_DEADLINE_TIME = '20:00';
export const DEFAULT_CANCEL_LOCK_TIME = '20:01';

export const SETTINGS_KEYS = ['maxPlayers', 'maxGuests', 'maxWaitlist'] as const;

export type SettingsKey = (typeof SETTINGS_KEYS)[number];

export const SETTINGS_TIME_KEYS = ['signupDeadlineTime', 'cancelLockTime'] as const;

export type SettingsTimeKey = (typeof SETTINGS_TIME_KEYS)[number];

export const SETTINGS_TIME_LABELS: Record<SettingsTimeKey, string> = {
  signupDeadlineTime: '报名截止时刻',
  cancelLockTime: '报名锁定时刻',
};

/** 报名数值可能因清空输入而为 null，提交前必须为整数；其余为布尔开关。 */
export interface SettingsForm {
  maxPlayers: number | null;
  maxGuests: number | null;
  maxWaitlist: number | null;
  autoCreateMatch: boolean;
  autoGrouping: boolean;
  autoCreateMatchTitle: string;
  autoCreateMatchVenue: string;
  autoCreateMatchHomeTeam: string;
  autoCreateMatchAwayTeam: string;
  autoCreateMatchFormat: string;
  autoCreateMatchType: number;
  autoCreateMatchIncludeGuests: boolean;
  autoCreateMatchScoreHome: number | null;
  autoCreateMatchScoreAway: number | null;
  signupDeadlineTime: string;
  cancelLockTime: string;
  dashboardCharts: DashboardChartVisibility;
  homeMenus: HomeMenuVisibility;
  miniprogramMinVersion: string;
}

export type AutoCreateMatchTemplateKey =
  | 'autoCreateMatchTitle'
  | 'autoCreateMatchVenue'
  | 'autoCreateMatchHomeTeam'
  | 'autoCreateMatchAwayTeam'
  | 'autoCreateMatchFormat'
  | 'autoCreateMatchType'
  | 'autoCreateMatchScoreHome'
  | 'autoCreateMatchScoreAway';

export type SettingsErrors = Partial<
  Record<SettingsKey | SettingsTimeKey | AutoCreateMatchTemplateKey | 'miniprogramMinVersion', string>
>;

export const AUTO_CREATE_MATCH_TEMPLATE_LABELS: Record<AutoCreateMatchTemplateKey, string> = {
  autoCreateMatchTitle: '比赛名称',
  autoCreateMatchVenue: '场地',
  autoCreateMatchHomeTeam: '主队名称',
  autoCreateMatchAwayTeam: '客队名称',
  autoCreateMatchFormat: '赛制',
  autoCreateMatchType: '比赛类型',
  autoCreateMatchScoreHome: '主队比分',
  autoCreateMatchScoreAway: '客队比分',
};

/** 文本长度上限与后端 `AutoCreateMatchTemplate` 及 `team_match` 列长度一致。 */
export const AUTO_CREATE_MATCH_TEXT_LIMITS = {
  autoCreateMatchTitle: 128,
  autoCreateMatchVenue: 128,
  autoCreateMatchHomeTeam: 64,
  autoCreateMatchAwayTeam: 64,
  autoCreateMatchFormat: 16,
} as const;

export type AutoCreateMatchTextKey = keyof typeof AUTO_CREATE_MATCH_TEXT_LIMITS;

export const AUTO_CREATE_MATCH_TEXT_KEYS = [
  'autoCreateMatchTitle',
  'autoCreateMatchVenue',
  'autoCreateMatchHomeTeam',
  'autoCreateMatchAwayTeam',
  'autoCreateMatchFormat',
] as const satisfies readonly AutoCreateMatchTextKey[];

export const AUTO_CREATE_MATCH_SCORE_KEYS = [
  'autoCreateMatchScoreHome',
  'autoCreateMatchScoreAway',
] as const;

export const AUTO_CREATE_MATCH_TYPE_OPTIONS = [
  { value: 1, label: '队内赛' },
  { value: 2, label: '训练赛' },
] as const;

export type AutoCreateMatchTemplateForm = Pick<
  SettingsForm,
  | 'autoCreateMatchTitle'
  | 'autoCreateMatchVenue'
  | 'autoCreateMatchHomeTeam'
  | 'autoCreateMatchAwayTeam'
  | 'autoCreateMatchFormat'
  | 'autoCreateMatchType'
  | 'autoCreateMatchIncludeGuests'
  | 'autoCreateMatchScoreHome'
  | 'autoCreateMatchScoreAway'
>;

/** 从设置响应提取模板字段，供表单回填；字段清单只维护在此处。 */
export function autoCreateMatchTemplateOf(settings: SystemSettings): AutoCreateMatchTemplateForm {
  return {
    autoCreateMatchTitle: settings.autoCreateMatchTitle,
    autoCreateMatchVenue: settings.autoCreateMatchVenue,
    autoCreateMatchHomeTeam: settings.autoCreateMatchHomeTeam,
    autoCreateMatchAwayTeam: settings.autoCreateMatchAwayTeam,
    autoCreateMatchFormat: settings.autoCreateMatchFormat,
    autoCreateMatchType: settings.autoCreateMatchType,
    autoCreateMatchIncludeGuests: settings.autoCreateMatchIncludeGuests,
    autoCreateMatchScoreHome: settings.autoCreateMatchScoreHome,
    autoCreateMatchScoreAway: settings.autoCreateMatchScoreAway,
  };
}

/** 与后端 `AutoCreateMatchTemplate.DEFAULT` 同口径。 */
export const DEFAULT_AUTO_CREATE_MATCH_TEMPLATE = {
  autoCreateMatchTitle: '橙队VS兰队',
  autoCreateMatchVenue: '聚龙足球场',
  autoCreateMatchHomeTeam: '橙队',
  autoCreateMatchAwayTeam: '兰队',
  autoCreateMatchFormat: '8人制',
  autoCreateMatchType: 1,
  autoCreateMatchIncludeGuests: true,
  autoCreateMatchScoreHome: 0,
  autoCreateMatchScoreAway: 0,
} as const;

export const AUTO_CREATE_MATCH_TYPE_ERROR = '自动建赛比赛类型仅支持队内赛或训练赛';

export const AUTO_CREATE_MATCH_SCORE_MIN = 0;
export const AUTO_CREATE_MATCH_SCORE_MAX = 255;

export interface SettingsFieldRule {
  /** 页面展示用标签（与原型一致）。 */
  label: string;
  /** 错误文案中的主语，与后端 40001 的 `requireRange` 标签一致。 */
  messageLabel: string;
  min: number;
  max: number;
}

/** 范围规则与后端 `SettingsApplicationService.validate` 保持一致。 */
export const SETTINGS_FIELD_RULES: Record<SettingsKey, SettingsFieldRule> = {
  maxPlayers: { label: '正式球员报名上限', messageLabel: '报名默认人数', min: 1, max: 99 },
  maxGuests: { label: '外挂球员报名上限', messageLabel: '外挂默认上限', min: 0, max: 99 },
  maxWaitlist: { label: '候补上限', messageLabel: '候补默认上限', min: 0, max: 99 },
};

export const SETTINGS_REGISTRATION_KEYS = [
  'maxPlayers',
  'maxGuests',
  'maxWaitlist',
] as const satisfies readonly SettingsKey[];

/** SET-02 请求体不包含只读派生字段 `autoCreateMatchTypeLabel`。 */
export type SettingsPayload = Omit<SystemSettings, 'autoCreateMatchTypeLabel'>;

/** 校验通过后把表单转成 SET-02 的完整请求体。 */
export function toSettingsPayload(form: SettingsForm): SettingsPayload {
  const integer = (value: number | null): number => {
    if (value === null) {
      throw new Error('settings form must be validated before building payload');
    }
    return value;
  };
  return {
    maxPlayers: integer(form.maxPlayers),
    maxGuests: integer(form.maxGuests),
    maxWaitlist: integer(form.maxWaitlist),
    autoCreateMatch: form.autoCreateMatch,
    autoGrouping: form.autoGrouping,
    autoCreateMatchTitle: form.autoCreateMatchTitle,
    autoCreateMatchVenue: form.autoCreateMatchVenue,
    autoCreateMatchHomeTeam: form.autoCreateMatchHomeTeam,
    autoCreateMatchAwayTeam: form.autoCreateMatchAwayTeam,
    autoCreateMatchFormat: form.autoCreateMatchFormat,
    autoCreateMatchType: form.autoCreateMatchType,
    autoCreateMatchIncludeGuests: form.autoCreateMatchIncludeGuests,
    autoCreateMatchScoreHome: integer(form.autoCreateMatchScoreHome),
    autoCreateMatchScoreAway: integer(form.autoCreateMatchScoreAway),
    signupDeadlineTime: form.signupDeadlineTime,
    cancelLockTime: form.cancelLockTime,
    dashboardCharts: { ...form.dashboardCharts },
    homeMenus: { ...form.homeMenus },
    miniprogramMinVersion: form.miniprogramMinVersion,
  };
}

function isPresent(value: number | null | undefined): value is number {
  return value !== null && value !== undefined;
}

const TIME_PATTERN = /^([01]\d|2[0-3]):[0-5]\d$/;

/** 三段 0–999 非负整数、无前导零（如 1.2.0）；与后端 `MiniprogramVersionRules`、小程序 `utils/version.ts` 同口径。 */
const MINIPROGRAM_VERSION_PATTERN = /^(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,2})$/;

export const MINIPROGRAM_MIN_VERSION_ERROR =
  '小程序最低版本必须为 x.y.z 格式（如 1.2.0），留空表示不限制';

export function isValidMiniprogramMinVersion(value: string | null | undefined): value is string {
  return typeof value === 'string' && (value === '' || MINIPROGRAM_VERSION_PATTERN.test(value));
}

export function isValidSettingsTime(value: string | null | undefined): value is string {
  return typeof value === 'string' && TIME_PATTERN.test(value);
}

export interface SettingsValidationInput {
  maxPlayers?: number | null;
  maxGuests?: number | null;
  maxWaitlist?: number | null;
  autoCreateMatchTitle: string;
  autoCreateMatchVenue: string;
  autoCreateMatchHomeTeam: string;
  autoCreateMatchAwayTeam: string;
  autoCreateMatchFormat: string;
  autoCreateMatchType: number;
  autoCreateMatchScoreHome?: number | null;
  autoCreateMatchScoreAway?: number | null;
  signupDeadlineTime?: string | null;
  cancelLockTime?: string | null;
  miniprogramMinVersion: string;
}

/** 与 SET-02 的 40001 校验同口径：字段范围逐项校验，并校验时刻格式与先后顺序。 */
export function settingsErrors(input: SettingsValidationInput): SettingsErrors {
  const errors: SettingsErrors = {};
  for (const key of SETTINGS_KEYS) {
    const value = input[key];
    const rule = SETTINGS_FIELD_RULES[key];
    if (!isPresent(value)) {
      errors[key] = '必须填写整数';
    } else if (!Number.isInteger(value)) {
      errors[key] = '必须为整数';
    } else if (value < rule.min || value > rule.max) {
      errors[key] = `${rule.messageLabel}必须在 ${rule.min}-${rule.max} 之间`;
    }
  }
  for (const key of SETTINGS_TIME_KEYS) {
    const value = input[key];
    const label = SETTINGS_TIME_LABELS[key];
    if (!isValidSettingsTime(value)) {
      errors[key] = `${label}必须为 HH:mm 格式`;
    }
  }
  if (!errors.signupDeadlineTime && !errors.cancelLockTime) {
    const signup = input.signupDeadlineTime ?? '';
    const lock = input.cancelLockTime ?? '';
    if (signup > lock) {
      errors.signupDeadlineTime = '报名截止时刻不能晚于报名锁定时刻';
    }
  }
  for (const key of AUTO_CREATE_MATCH_TEXT_KEYS) {
    const value = input[key].trim();
    const label = AUTO_CREATE_MATCH_TEMPLATE_LABELS[key];
    if (value.length === 0) {
      errors[key] = `${label}不能为空`;
    } else if (value.length > AUTO_CREATE_MATCH_TEXT_LIMITS[key]) {
      errors[key] = `${label}不能超过 ${AUTO_CREATE_MATCH_TEXT_LIMITS[key]} 个字符`;
    }
  }
  if (input.autoCreateMatchType !== 1 && input.autoCreateMatchType !== 2) {
    errors.autoCreateMatchType = AUTO_CREATE_MATCH_TYPE_ERROR;
  }
  for (const key of AUTO_CREATE_MATCH_SCORE_KEYS) {
    const value = input[key];
    const label = AUTO_CREATE_MATCH_TEMPLATE_LABELS[key];
    if (
      !isPresent(value) ||
      !Number.isInteger(value) ||
      value < AUTO_CREATE_MATCH_SCORE_MIN ||
      value > AUTO_CREATE_MATCH_SCORE_MAX
    ) {
      errors[key] = `${label}必须在 ${AUTO_CREATE_MATCH_SCORE_MIN}-${AUTO_CREATE_MATCH_SCORE_MAX} 之间`;
    }
  }
  if (!isValidMiniprogramMinVersion(input.miniprogramMinVersion)) {
    errors.miniprogramMinVersion = MINIPROGRAM_MIN_VERSION_ERROR;
  }
  return errors;
}

import type { DashboardChartVisibility } from './dashboard';
import type { HomeMenuVisibility } from './home-menu';

/** SET-01/SET-02 的系统配置（05 §3.12）。 */
export interface SystemSettings {
  maxPlayers: number;
  maxGuests: number;
  maxWaitlist: number;
  /** 每周一自动创建本周六的队内赛；缺失时后端按 true 返回。 */
  autoCreateMatch: boolean;
  /** 比赛报名截止时刻（开赛前一天 HH:mm）；缺失或非法时后端按 20:00 返回。 */
  signupDeadlineTime: string;
  /** 比赛报名锁定时刻（开赛前一天 HH:mm）；缺失或非法时后端按 20:01 返回。 */
  cancelLockTime: string;
  dashboardCharts: DashboardChartVisibility;
  homeMenus: HomeMenuVisibility;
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
  signupDeadlineTime: string;
  cancelLockTime: string;
  dashboardCharts: DashboardChartVisibility;
  homeMenus: HomeMenuVisibility;
}

export type SettingsErrors = Partial<Record<SettingsKey | SettingsTimeKey, string>>;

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

/** 校验通过后把表单转成 SET-02 的完整请求体。 */
export function toSettingsPayload(form: SettingsForm): SystemSettings {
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
    signupDeadlineTime: form.signupDeadlineTime,
    cancelLockTime: form.cancelLockTime,
    dashboardCharts: { ...form.dashboardCharts },
    homeMenus: { ...form.homeMenus },
  };
}

function isPresent(value: number | null | undefined): value is number {
  return value !== null && value !== undefined;
}

const TIME_PATTERN = /^([01]\d|2[0-3]):[0-5]\d$/;

export function isValidSettingsTime(value: string | null | undefined): value is string {
  return typeof value === 'string' && TIME_PATTERN.test(value);
}

export interface SettingsValidationInput {
  maxPlayers?: number | null;
  maxGuests?: number | null;
  maxWaitlist?: number | null;
  signupDeadlineTime?: string | null;
  cancelLockTime?: string | null;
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
  return errors;
}

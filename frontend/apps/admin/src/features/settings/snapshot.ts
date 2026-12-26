import {
  AUTO_CREATE_MATCH_TEXT_KEYS,
  DASHBOARD_CHART_KEYS,
  HOME_MENU_KEYS,
  SETTINGS_KEYS,
  SETTINGS_TIME_KEYS,
  type SettingsForm,
} from '@yunhefc/shared';

/** 设置表单快照：字段顺序固定，仅用于比较保存前后是否有改动。 */
export function settingsSnapshot(form: SettingsForm): string {
  return JSON.stringify({
    registration: SETTINGS_KEYS.map((key) => form[key]),
    times: SETTINGS_TIME_KEYS.map((key) => form[key]),
    autoCreateMatch: form.autoCreateMatch,
    autoGrouping: form.autoGrouping,
    autoCreateTemplate: AUTO_CREATE_MATCH_TEXT_KEYS.map((key) => form[key]),
    autoCreateMatchType: form.autoCreateMatchType,
    autoCreateMatchIncludeGuests: form.autoCreateMatchIncludeGuests,
    autoCreateMatchScoreHome: form.autoCreateMatchScoreHome,
    autoCreateMatchScoreAway: form.autoCreateMatchScoreAway,
    dashboardCharts: DASHBOARD_CHART_KEYS.map((key) => form.dashboardCharts[key]),
    homeMenus: HOME_MENU_KEYS.map((key) => form.homeMenus[key]),
    miniprogramMinVersion: form.miniprogramMinVersion,
  });
}

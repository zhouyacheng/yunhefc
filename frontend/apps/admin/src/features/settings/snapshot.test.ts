import {
  DASHBOARD_CHART_KEYS,
  HOME_MENU_KEYS,
  SETTINGS_KEYS,
  type DashboardChartVisibility,
  type HomeMenuVisibility,
  type SettingsForm,
} from '@yunhefc/shared';
import { describe, expect, it } from 'vitest';

import { settingsSnapshot } from './snapshot';

function baseForm(): SettingsForm {
  const dashboardCharts = Object.fromEntries(
    DASHBOARD_CHART_KEYS.map((key) => [key, true]),
  ) as unknown as DashboardChartVisibility;
  const homeMenus = Object.fromEntries(
    HOME_MENU_KEYS.map((key) => [key, true]),
  ) as unknown as HomeMenuVisibility;
  return {
    maxPlayers: 20,
    maxGuests: 5,
    maxWaitlist: 8,
    autoCreateMatch: true,
    signupDeadlineTime: '20:00',
    cancelLockTime: '20:01',
    dashboardCharts,
    homeMenus,
    miniprogramMinVersion: '',
  };
}

describe('settingsSnapshot', () => {
  it('相同配置生成相同快照', () => {
    expect(settingsSnapshot(baseForm())).toBe(settingsSnapshot(baseForm()));
  });

  it('修改任一报名默认值改变快照', () => {
    const base = settingsSnapshot(baseForm());
    for (const key of SETTINGS_KEYS) {
      const form = baseForm();
      form[key] = (form[key] ?? 0) + 1;
      expect(settingsSnapshot(form)).not.toBe(base);
    }
  });

  it('修改时刻与自动建赛开关改变快照', () => {
    const base = settingsSnapshot(baseForm());
    expect(settingsSnapshot({ ...baseForm(), signupDeadlineTime: '19:00' })).not.toBe(base);
    expect(settingsSnapshot({ ...baseForm(), cancelLockTime: '20:30' })).not.toBe(base);
    expect(settingsSnapshot({ ...baseForm(), autoCreateMatch: false })).not.toBe(base);
    expect(settingsSnapshot({ ...baseForm(), miniprogramMinVersion: '1.2.0' })).not.toBe(base);
  });

  it('修改任一菜单与图表开关改变快照', () => {
    for (const key of DASHBOARD_CHART_KEYS) {
      const form = baseForm();
      form.dashboardCharts[key] = false;
      expect(settingsSnapshot(form)).not.toBe(settingsSnapshot(baseForm()));
    }
    for (const key of HOME_MENU_KEYS) {
      const form = baseForm();
      form.homeMenus[key] = false;
      expect(settingsSnapshot(form)).not.toBe(settingsSnapshot(baseForm()));
    }
  });
});

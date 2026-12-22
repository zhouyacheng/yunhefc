import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

const mocks = vi.hoisted(() => ({
  fetchAppVersion: vi.fn(),
}));

vi.mock('../miniprogram/utils/api-client', () => ({
  fetchAppVersion: mocks.fetchAppVersion,
}));

import {
  APP_VERSION,
  compareVersions,
  currentAppVersion,
  isForceUpdateRequired,
  isValidVersion,
} from '../miniprogram/utils/version';
import { checkMinVersion } from '../miniprogram/utils/version-check';

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('版本号校验与比较', () => {
  it('只接受三段 0–999 版本号', () => {
    expect(isValidVersion('1.0.0')).toBe(true);
    expect(isValidVersion('999.12.0')).toBe(true);
    for (const value of ['', '1.2', 'v1.2.0', '1.02.0', '1.2.3.4', '1.1000.0', null, 1]) {
      expect(isValidVersion(value)).toBe(false);
    }
  });

  it('各运行时版本号正则与后端保持同口径', () => {
    const patternText = '^(0|[1-9]\\d{0,2})\\.(0|[1-9]\\d{0,2})\\.(0|[1-9]\\d{0,2})$';
    // Java 字符串字面量需对反斜杠二次转义；其余运行时为 JS 正则字面量。
    const javaPatternText = patternText.split('\\').join('\\\\');
    const sources = [
      { path: '../../../packages/shared/src/settings.ts', expected: patternText },
      {
        path: '../../../../backend/src/main/java/com/yunhefc/settings/application/MiniprogramVersionRules.java',
        expected: javaPatternText,
      },
      { path: '../../../../prototype/assets/js/admin.js', expected: patternText },
    ];
    for (const source of sources) {
      const content = readFileSync(fileURLToPath(new URL(source.path, import.meta.url)), 'utf8');
      expect(content).toContain(source.expected);
    }
  });

  it('包内 APP_VERSION 与 package.json 版本一致', () => {
    const packageJson = JSON.parse(
      readFileSync(fileURLToPath(new URL('../package.json', import.meta.url)), 'utf8'),
    ) as { version: string };
    expect(APP_VERSION).toBe(packageJson.version);
    expect(isValidVersion(packageJson.version)).toBe(true);
  });

  it('按数值逐段比较版本号', () => {
    expect(compareVersions('1.2.0', '1.2.0')).toBe(0);
    expect(compareVersions('1.2.0', '1.10.0')).toBe(-1);
    expect(compareVersions('2.0.0', '1.99.99')).toBe(1);
    expect(compareVersions('1.2.1', '1.2.0')).toBe(1);
  });

  it('仅在当前版本低于最低版本时判定强制更新', () => {
    expect(isForceUpdateRequired('1.0.0', '1.2.0')).toBe(true);
    expect(isForceUpdateRequired('1.2.0', '1.2.0')).toBe(false);
    expect(isForceUpdateRequired('1.10.0', '1.2.0')).toBe(false);
    expect(isForceUpdateRequired('1.0.0', '')).toBe(false);
    expect(isForceUpdateRequired('1.0.0', 'bad')).toBe(false);
  });
});

describe('当前版本取值', () => {
  it('优先使用微信线上版本号', () => {
    vi.stubGlobal('wx', {
      getAccountInfoSync: () => ({ miniProgram: { version: '2.1.0' } }),
    });
    expect(currentAppVersion()).toBe('2.1.0');
  });

  it('开发版/体验版为空或接口异常时回退包内版本', () => {
    vi.stubGlobal('wx', { getAccountInfoSync: () => ({ miniProgram: { version: '' } }) });
    expect(currentAppVersion()).toBe(APP_VERSION);

    vi.stubGlobal('wx', {
      getAccountInfoSync: () => {
        throw new Error('boom');
      },
    });
    expect(currentAppVersion()).toBe(APP_VERSION);
  });
});

describe('启动最低版本检测', () => {
  const showModal = vi.fn();

  beforeEach(() => {
    mocks.fetchAppVersion.mockReset();
    showModal.mockReset();
    vi.stubGlobal('wx', {
      getAccountInfoSync: () => ({ miniProgram: { version: '1.0.0' } }),
      showModal,
    });
  });

  it('低于最低版本时弹出不可取消的更新提示', async () => {
    mocks.fetchAppVersion.mockResolvedValue({ minVersion: '1.2.0' });

    await checkMinVersion();
    expect(showModal).toHaveBeenCalledTimes(1);
    expect(showModal.mock.calls[0]?.[0]).toMatchObject({
      title: '需要更新',
      showCancel: false,
      content: expect.stringContaining('1.2.0'),
    });
  });

  it('达到最低版本或未配置最低版本时不弹窗', async () => {
    mocks.fetchAppVersion.mockResolvedValue({ minVersion: '1.0.0' });
    await checkMinVersion();
    expect(showModal).not.toHaveBeenCalled();

    mocks.fetchAppVersion.mockResolvedValue({ minVersion: '' });
    await checkMinVersion();
    expect(showModal).not.toHaveBeenCalled();
  });

  it('接口失败时静默跳过，不阻断启动', async () => {
    mocks.fetchAppVersion.mockRejectedValue(new Error('network'));

    await checkMinVersion();
    expect(showModal).not.toHaveBeenCalled();
  });

});

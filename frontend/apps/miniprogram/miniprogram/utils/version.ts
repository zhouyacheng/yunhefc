// 小程序版本号工具：本地兜底版本与线上版本号一致（发版时同步修改）。
export const APP_VERSION = '1.0.0';

/**
 * 三段 0–999 非负整数、无前导零（如 1.2.0）。
 * 移植自 frontend/packages/shared/src/settings.ts 的 MINIPROGRAM_VERSION_PATTERN（小程序不依赖 workspace 包），与后端 SET-02 同口径。
 */
const VERSION_PATTERN = /^(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,2})$/;

export function isValidVersion(value: unknown): value is string {
  return typeof value === 'string' && VERSION_PATTERN.test(value);
}

/** 按数值逐段比较两个已校验版本号；相等返回 0。 */
export function compareVersions(left: string, right: string): number {
  const leftParts = left.split('.').map(Number);
  const rightParts = right.split('.').map(Number);
  for (let index = 0; index < 3; index += 1) {
    const diff = (leftParts[index] ?? 0) - (rightParts[index] ?? 0);
    if (diff !== 0) {
      return diff > 0 ? 1 : -1;
    }
  }
  return 0;
}

/** 优先取微信线上版本号；开发版/体验版为空或异常时回退 APP_VERSION。 */
export function currentAppVersion(): string {
  try {
    if (typeof wx !== 'undefined' && typeof wx.getAccountInfoSync === 'function') {
      const version: unknown = wx.getAccountInfoSync().miniProgram?.version;
      if (isValidVersion(version)) {
        return version;
      }
    }
  } catch {
    // 账号信息不可用时使用包内版本号兜底。
  }
  return APP_VERSION;
}

/** 当前版本低于后端配置的最低可用版本时需要强制更新；任一方非法则不拦截。 */
export function isForceUpdateRequired(current: string, minVersion: string): boolean {
  if (!isValidVersion(current) || !isValidVersion(minVersion)) {
    return false;
  }
  return compareVersions(current, minVersion) < 0;
}

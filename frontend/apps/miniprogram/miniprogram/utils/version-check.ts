import { fetchAppVersion } from './api-client';
import { currentAppVersion, isForceUpdateRequired } from './version';

/**
 * 启动时读取后端最低可用版本（SET-04）：低于最低版本时弹出不可取消的强制更新弹窗。
 * 接口失败、版本未配置或格式非法时静默跳过，不阻断启动。
 */
export async function checkMinVersion(): Promise<void> {
  let minVersion: string;
  try {
    const result = await fetchAppVersion();
    minVersion = typeof result?.minVersion === 'string' ? result.minVersion : '';
  } catch {
    return;
  }
  const current = currentAppVersion();
  if (!isForceUpdateRequired(current, minVersion)) {
    return;
  }
  try {
    wx.showModal({
      title: '需要更新',
      content: `当前版本 ${current} 已停止使用，请更新至 ${minVersion} 或更高版本后继续使用。`,
      showCancel: false,
      confirmText: '我知道了',
    });
  } catch {
    // 弹窗异常不阻断启动。
  }
}

import type { HomeMenuVisibility, HomeMenusResponse } from '@yunhefc/shared';
import { allHomeMenusVisible } from '@yunhefc/shared';

import { api } from '../../api/client';

/** SET-03：公开读取首页功能菜单显隐；失败按全部展示兜底（与小程序同口径）。 */
export async function loadHomeMenus(): Promise<HomeMenuVisibility> {
  try {
    const result = await api.get<HomeMenusResponse>('/home/menus');
    return { ...allHomeMenusVisible(), ...result.homeMenus };
  } catch {
    return allHomeMenusVisible();
  }
}

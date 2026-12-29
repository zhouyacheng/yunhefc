import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

import { describe, expect, it } from 'vitest';

// P-212：投票列表与详情页已取消注册；页面文件暂保留，防止误恢复路由。
describe('app 路由注册', () => {
  const appJson = JSON.parse(
    readFileSync(fileURLToPath(new URL('../miniprogram/app.json', import.meta.url)), 'utf8'),
  ) as { pages: string[] };

  it('不注册投票列表页与投票详情页', () => {
    expect(appJson.pages).not.toContain('pages/votes/index');
    expect(appJson.pages).not.toContain('pages/vote-detail/index');
  });
});

describe('相互配合页注册', () => {
  const appJson = JSON.parse(
    readFileSync(fileURLToPath(new URL('../miniprogram/app.json', import.meta.url)), 'utf8'),
  ) as { subPackages: Array<{ root: string; pages: string[] }> };

  it('在 packageDashboard 分包注册相互配合页（复用 ec-canvas）', () => {
    const dashboardPackage = appJson.subPackages.find((item) => item.root === 'packageDashboard');
    expect(dashboardPackage?.pages).toContain('pages/cooperation/index');
  });
});

describe('页面导航栏配置', () => {
  const appJson = JSON.parse(
    readFileSync(fileURLToPath(new URL('../miniprogram/app.json', import.meta.url)), 'utf8'),
  ) as {
    pages: string[];
    subPackages: Array<{ root: string; pages: string[] }>;
    window: {
      navigationBarBackgroundColor: string;
      navigationBarTextStyle: string;
      backgroundColor: string;
      backgroundColorContent: string;
    };
  };

  const pagePaths = [
    ...appJson.pages,
    ...appJson.subPackages.flatMap((item) => item.pages.map((page) => `${item.root}/${page}`)),
  ];

  it('全部已注册页面显式声明与全局一致的深色导航栏，避免切页首帧闪白', () => {
    expect(pagePaths.length).toBe(23);
    for (const pagePath of pagePaths) {
      const pageJson = JSON.parse(
        readFileSync(
          fileURLToPath(new URL(`../miniprogram/${pagePath}.json`, import.meta.url)),
          'utf8',
        ),
      ) as {
        navigationBarBackgroundColor?: string;
        navigationBarTextStyle?: string;
        backgroundColor?: string;
        backgroundColorContent?: string;
      };
      expect(pageJson.navigationBarBackgroundColor, pagePath).toBe(
        appJson.window.navigationBarBackgroundColor,
      );
      expect(pageJson.navigationBarTextStyle, pagePath).toBe(appJson.window.navigationBarTextStyle);
      expect(pageJson.backgroundColorContent, pagePath).toBe(appJson.window.backgroundColorContent);
      if (pageJson.backgroundColor !== undefined) {
        expect(pageJson.backgroundColor, pagePath).toBe(appJson.window.backgroundColor);
      }
    }
  });
});

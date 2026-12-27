import { describe, expect, it } from 'vitest';

import { currentShanghaiSeason } from '../team/query';
import { isPublicPlayer, matchPlayerLinkProps } from './player-link';

describe('matchPlayerLinkProps', () => {
  const current = currentShanghaiSeason();

  it('正式球员携带本场赛季跳转 C18，当前赛季省略参数', () => {
    expect(
      matchPlayerLinkProps(
        { id: 1002, name: '测试后卫01' },
        { season: current, guestIds: new Set([1016]) },
      ),
    ).toEqual({ to: '/team/1002', 'aria-label': '测试后卫01 的比赛数据' });
  });

  it('历史赛季保留 season 参数', () => {
    expect(
      matchPlayerLinkProps(
        { id: 1002, name: '测试后卫01' },
        { season: '2025', guestIds: new Set() },
      ).to,
    ).toBe('/team/1002?season=2025');
  });

  it('赛季为空时回退当前上海赛季', () => {
    expect(
      matchPlayerLinkProps({ id: 1002, name: '测试后卫01' }, { season: '', guestIds: new Set() })
        .to,
    ).toBe('/team/1002');
  });

  it('外挂返回空对象', () => {
    expect(
      matchPlayerLinkProps(
        { id: 1016, name: '测试外挂01' },
        { season: current, guestIds: new Set([1016]) },
      ),
    ).toEqual({});
  });
});

describe('isPublicPlayer', () => {
  it('排除外挂', () => {
    expect(isPublicPlayer(new Set([1016]), 1002)).toBe(true);
    expect(isPublicPlayer(new Set([1016]), 1016)).toBe(false);
  });
});

import { describe, expect, it } from 'vitest';

import type { PlayerMatchesView } from '../miniprogram/types/api';
import {
  buildPlayerMatchRows,
  playerMatchDateText,
  playerMatchScoreText,
  playerMatchesUrl,
} from '../miniprogram/utils/player-matches';
import { matchDetailUrl } from '../miniprogram/utils/routes';

describe('playerMatchDateText', () => {
  it('取 ISO 日期部分', () => {
    expect(playerMatchDateText('2026-11-02T04:00:00+08:00')).toBe('2026-11-02');
  });

  it('异常值降级为 —', () => {
    expect(playerMatchDateText('')).toBe('—');
    expect(playerMatchDateText(null)).toBe('—');
    expect(playerMatchDateText('2026/11/02')).toBe('—');
  });
});

describe('playerMatchScoreText', () => {
  it('渲染双方与比分', () => {
    expect(
      playerMatchScoreText({
        homeTeamName: '橙队',
        awayTeamName: '兰队',
        scoreHome: 1,
        scoreAway: 0,
      }),
    ).toBe('橙队 1:0 兰队');
  });

  it('比分缺失降级为 VS', () => {
    expect(
      playerMatchScoreText({
        homeTeamName: '橙队',
        awayTeamName: '兰队',
        scoreHome: null,
        scoreAway: null,
      }),
    ).toBe('橙队 VS 兰队');
  });
});

describe('buildPlayerMatchRows', () => {
  it('映射日期、赛季场次、比分与进球/助攻', () => {
    const view: PlayerMatchesView = {
      player: { id: 1002, name: '测试后卫01', jersey: 22, position: 1, positionLabel: 'DEFENDER', skill: 4.25 },
      season: '2026',
      items: [
        {
          matchId: 1002,
          startAt: '2026-11-02T04:00:00+08:00',
          season: '2026',
          seasonMatchNo: 2,
          totalMatchNo: 2,
          homeTeamName: '橙队',
          awayTeamName: '兰队',
          scoreHome: 2,
          scoreAway: 2,
          goals: 2,
          assists: 0,
        },
      ],
    };

    expect(buildPlayerMatchRows(view)).toEqual([
      {
        matchId: 1002,
        startAt: '2026-11-02T04:00:00+08:00',
        season: '2026',
        seasonMatchNo: 2,
        totalMatchNo: 2,
        homeTeamName: '橙队',
        awayTeamName: '兰队',
        scoreHome: 2,
        scoreAway: 2,
        goals: 2,
        assists: 0,
        dateText: '2026-11-02',
        seasonText: '2026赛季第2场（累计2场）',
        scoreText: '橙队 2:2 兰队',
        scoreValue: '2 : 2',
        goalsText: '2',
        assistsText: '0',
      },
    ]);
  });

  it('无数据返回空数组', () => {
    expect(buildPlayerMatchRows(null)).toEqual([]);
  });

});

describe('playerMatchesUrl', () => {
  it('保留球员与所选赛季', () => {
    expect(playerMatchesUrl(1036, '2025')).toBe(
      '/pages/team-player/index?playerId=1036&season=2025',
    );
  });
});

describe('matchDetailUrl', () => {
  it('指向对应比赛详情', () => {
    expect(matchDetailUrl(1002)).toBe('/pages/match-detail/index?id=1002');
  });
});

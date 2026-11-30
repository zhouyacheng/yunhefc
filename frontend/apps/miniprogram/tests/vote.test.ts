import { describe, expect, it } from 'vitest';

import type { AuthUser, VoteDetail, VoteOptionView, VoteSummary } from '../miniprogram/types/api';
import {
  buildVoteCard,
  buildVoteOptionRows,
  DEFAULT_VOTE_SCOPE,
  isVoteScopeKey,
  toggleVoteSelection,
  VOTE_SCOPES,
  voteAccessState,
  voteActable,
  voteBallotStateText,
  voteChoiceText,
  voteClosedText,
  voteCountdownText,
  voteIdFromQuery,
  voteScopeParam,
  voteStatusLabel,
  voteStatusText,
  voteStatusTone,
  voteSubmitLabel,
  voteTieHintVisible,
  voteVisible,
} from '../miniprogram/utils/vote';

const user: AuthUser = {
  id: 7,
  name: '张三',
  phoneMasked: '139****0000',
  status: 1,
  statusLabel: 'ACTIVE',
  roles: ['PLAYER'],
  createdAt: '2026-11-01T10:00:00+08:00',
  wechatBound: true,
};

function summary(overrides: Partial<VoteSummary> = {}): VoteSummary {
  return {
    id: 1,
    title: '球衣配色选型',
    status: 0,
    statusLabel: 'ONGOING',
    deadlineAt: '2026-12-02T20:00:00+08:00',
    maxChoices: 1,
    optionCount: 3,
    votedCount: 5,
    eligibleCount: 18,
    closed: false,
    balloted: false,
    ballotState: 0,
    ballotStateLabel: 'NOT_VOTED',
    ...overrides,
  };
}

function detail(overrides: Partial<VoteDetail> = {}): VoteDetail {
  return {
    ...summary(),
    description: '赞助商给了三个配色方案',
    myChoiceOptionIds: [],
    options: [],
    version: 1,
    createdAt: '2026-11-28T10:00:00+08:00',
    ...overrides,
  };
}

function option(id: number, overrides: Partial<VoteOptionView> = {}): VoteOptionView {
  return { id, label: `选项 ${id}`, imageUrl: null, votes: 0, share: 0, ...overrides };
}

describe('访问门禁（02 §2.3：仅登录的正式球员与管理员）', () => {
  it('未登录为 guest，待审核为 pending，无权限为 blocked', () => {
    expect(voteAccessState(null, null)).toBe('guest');
    expect(voteAccessState({ ...user, status: 0 }, ['vote:view:any'])).toBe('pending');
    expect(voteAccessState(user, [])).toBe('blocked');
    expect(voteAccessState(user, ['content:view:any'])).toBe('blocked');
  });

  it('持有 vote:view:any 的正常账号可见可投', () => {
    expect(voteAccessState(user, ['vote:view:any'])).toBe('ok');
    expect(voteVisible(user, ['vote:view:any'])).toBe(true);
    expect(voteVisible(null, ['vote:view:any'])).toBe(false);
    expect(voteVisible({ ...user, status: 0 }, ['vote:view:any'])).toBe(false);
    expect(voteVisible(user, [])).toBe(false);
  });
});

describe('状态与三态文案（服务端 label 是英文枚举名）', () => {
  it('按 code 映射中文，未知状态回落占位符', () => {
    expect(voteStatusText(0)).toBe('进行中');
    expect(voteStatusText(1)).toBe('已结束');
    expect(voteStatusText(2)).toBe('已取消');
    expect(voteStatusText(9 as never)).toBe('—');
    expect(voteBallotStateText(0)).toBe('未投');
    expect(voteBallotStateText(1)).toBe('已投');
    expect(voteBallotStateText(2)).toBe('已撤');
    expect(voteBallotStateText(9)).toBe('—');
  });

  it('进行中但已过截止按已结束展示（C 端三态，无 B14「自动」标注）', () => {
    expect(voteStatusLabel(0, false)).toBe('进行中');
    expect(voteStatusLabel(0, true)).toBe('已结束');
    expect(voteStatusLabel(1, true)).toBe('已结束');
    expect(voteStatusLabel(2, false)).toBe('已取消');
  });

  it('徽标 tone 复用既有 status-pill 样式', () => {
    expect(voteStatusTone(0)).toBe('open');
    expect(voteStatusTone(1)).toBe('finished');
    expect(voteStatusTone(2)).toBe('cancelled');
  });
});

describe('范围分段（PQ-15：进行中/已结束/全部，默认进行中）', () => {
  it('三个分段映射 VOT-01 scope 0/1/2', () => {
    expect(DEFAULT_VOTE_SCOPE).toBe('ongoing');
    expect(VOTE_SCOPES.map((item) => item.key)).toEqual(['ongoing', 'finished', 'all']);
    expect(VOTE_SCOPES.map((item) => item.label)).toEqual(['进行中', '已结束', '全部']);
    expect(voteScopeParam('ongoing')).toBe(0);
    expect(voteScopeParam('finished')).toBe(1);
    expect(voteScopeParam('all')).toBe(2);
  });

  it('非法分段码回落默认值', () => {
    expect(isVoteScopeKey('ongoing')).toBe(true);
    expect(isVoteScopeKey('history')).toBe(false);
    expect(isVoteScopeKey(undefined)).toBe(false);
  });
});

describe('列表卡派生态', () => {
  it('展示标题、状态、截止、已投/应投、选项数与本人三态', () => {
    const card = buildVoteCard(summary({ ballotState: 1, balloted: true }));
    expect(card).toMatchObject({
      id: 1,
      title: '球衣配色选型',
      statusText: '进行中',
      statusTone: 'open',
      deadlineText: '截止 2026/12/02 20:00',
      progressText: '已投 5 / 应投 18',
      optionCountText: '3 个选项',
      ballotState: 1,
      ballotStateText: '已投',
      ballotTone: 'open',
    });
  });

  it('读侧终态按已结束徽标与未投/已撤文案', () => {
    const card = buildVoteCard(summary({ status: 0, closed: true, ballotState: 2 }));
    expect(card.statusText).toBe('已结束');
    expect(card.statusTone).toBe('finished');
    expect(card.ballotStateText).toBe('已撤');
    expect(card.ballotTone).toBe('muted');
  });
});

describe('倒计时（进行中详情）', () => {
  const deadline = '2026-12-02T20:00:00+08:00';
  const deadlineMs = Date.parse(deadline);

  it('按天/时/分展示剩余，零值单位省略', () => {
    expect(voteCountdownText(deadline, deadlineMs - (2 * 86400 + 3 * 3600 + 5 * 60) * 1000)).toBe(
      '剩余 2 天 3 小时 5 分',
    );
    expect(voteCountdownText(deadline, deadlineMs - (3 * 3600 + 5 * 60) * 1000)).toBe(
      '剩余 3 小时 5 分',
    );
    expect(voteCountdownText(deadline, deadlineMs - 5 * 60 * 1000)).toBe('剩余 5 分');
  });

  it('不足 1 分钟与已截止各有文案，无效时间返回空串', () => {
    expect(voteCountdownText(deadline, deadlineMs - 30 * 1000)).toBe('剩余不足 1 分钟');
    expect(voteCountdownText(deadline, deadlineMs)).toBe('已截止');
    expect(voteCountdownText(deadline, deadlineMs + 1000)).toBe('已截止');
    expect(voteCountdownText('', deadlineMs)).toBe('');
  });
});

describe('选项行派生态（分级可见：只有票数与本人选择）', () => {
  it('本人选择高亮，占比保留服务端一位小数', () => {
    const rows = buildVoteOptionRows(
      [option(11, { votes: 4, share: 33.3 }), option(12, { votes: 8, share: 66.7 })],
      [12],
    );
    expect(rows[0]).toMatchObject({ id: 11, selected: false, votes: 4, shareText: '33.3%' });
    expect(rows[1]).toMatchObject({ id: 12, selected: true, votes: 8, shareText: '66.7%' });
  });

  it('无票选项占比为 0%，无图保持 null', () => {
    const rows = buildVoteOptionRows([option(11)], []);
    expect(rows[0]).toMatchObject({ shareText: '0%', imageUrl: null, selected: false });
  });
});

describe('点选/勾选（单选点选、多选 ≤maxChoices）', () => {
  it('单选点选整批替换，重复点选保持选中', () => {
    expect(toggleVoteSelection([], 11, 1)).toEqual({ ids: [11], error: '' });
    expect(toggleVoteSelection([11], 12, 1)).toEqual({ ids: [12], error: '' });
    expect(toggleVoteSelection([11], 11, 1)).toEqual({ ids: [11], error: '' });
  });

  it('多选可勾选与取消，超限拒绝并提示', () => {
    expect(toggleVoteSelection([], 11, 2)).toEqual({ ids: [11], error: '' });
    expect(toggleVoteSelection([11], 12, 2)).toEqual({ ids: [11, 12], error: '' });
    expect(toggleVoteSelection([11, 12], 13, 2)).toEqual({
      ids: [11, 12],
      error: '最多选 2 项',
    });
    expect(toggleVoteSelection([11, 12], 11, 2)).toEqual({ ids: [12], error: '' });
  });
});

describe('操作门禁与文案（截止即终态）', () => {
  const deadlineMs = Date.parse('2026-12-02T20:00:00+08:00');

  it('进行中且未过截止才可投票/改票/撤票', () => {
    expect(voteActable(detail(), deadlineMs - 1000)).toBe(true);
    expect(voteActable(detail(), deadlineMs)).toBe(false);
    expect(voteActable(detail({ closed: true }), deadlineMs - 1000)).toBe(false);
    expect(voteActable(detail({ status: 1 }), deadlineMs - 1000)).toBe(false);
    expect(voteActable(detail({ status: 2 }), deadlineMs - 1000)).toBe(false);
  });

  it('终态隐藏操作并区分已结束/已取消', () => {
    expect(voteClosedText(detail(), deadlineMs - 1000)).toBe('');
    expect(voteClosedText(detail(), deadlineMs)).toBe('投票已结束');
    expect(voteClosedText(detail({ closed: true }), deadlineMs - 1000)).toBe('投票已结束');
    expect(voteClosedText(detail({ status: 1 }), deadlineMs - 1000)).toBe('投票已结束');
    expect(voteClosedText(detail({ status: 2 }), deadlineMs - 1000)).toBe('投票已取消');
  });

  it('已投展示更新投票，未投展示提交投票', () => {
    expect(voteSubmitLabel(detail())).toBe('提交投票');
    expect(voteSubmitLabel(detail({ myChoiceOptionIds: [11] }))).toBe('更新投票');
    expect(voteChoiceText(1)).toBe('单选');
    expect(voteChoiceText(3)).toBe('最多选 3 项');
  });

  it('并列裁定提示只在结束态展示，已取消不展示', () => {
    expect(voteTieHintVisible(detail({ status: 1 }), deadlineMs)).toBe(true);
    expect(voteTieHintVisible(detail({ closed: true }), deadlineMs)).toBe(true);
    expect(voteTieHintVisible(detail({ status: 2 }), deadlineMs)).toBe(false);
    expect(voteTieHintVisible(detail(), deadlineMs - 1000)).toBe(false);
  });
});

describe('路由参数', () => {
  it('只接受正整数 id', () => {
    expect(voteIdFromQuery('12')).toBe(12);
    expect(voteIdFromQuery('0')).toBeNull();
    expect(voteIdFromQuery('-1')).toBeNull();
    expect(voteIdFromQuery('1.5')).toBeNull();
    expect(voteIdFromQuery('abc')).toBeNull();
    expect(voteIdFromQuery(undefined)).toBeNull();
  });
});

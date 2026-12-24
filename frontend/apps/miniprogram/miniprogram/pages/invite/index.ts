import type { InviteLanding, MatchDetail } from '../../types/api';
import { INVITE_UNAVAILABLE, NOT_FOUND, errorMessage } from '../../utils/api-errors';
import { acceptInvite, fetchInvite, fetchMatchDetail } from '../../utils/api-client';
import { formatDateTimeWithYear } from '../../utils/datetime';
import {
  INVITE_TYPE,
  activityIdOf,
  buildInviteActivityView,
  buildInviteMatchView,
  inviteInvalidText,
  inviteLandingPath,
  inviteLandingTokenFromQuery,
  inviteLoginPath,
  isInviteUsable,
  matchIdOf,
  type InviteActivityView,
  type InviteMatchView,
} from '../../utils/invite';
import { ApiError } from '../../utils/request';
import { getUser, sessionReady } from '../../utils/session';
import { isPending } from '../../utils/permissions';
import { seasonMatchText } from '../../utils/presentation';
import {
  ACTIVITY_SHARE_COVER_FALLBACK,
  ACTIVITY_TIMELINE_COVER,
} from '../../utils/activity-share-cover';
import {
  MATCH_TIMELINE_COVER,
  SHARE_COVER_FALLBACK,
} from '../../utils/match-invite-cover';
import {
  activityShareCoverUrl,
  enableShareMenu,
  encodeShareQuery,
  matchShareCoverUrl,
  shareToFriend,
  shareToTimeline,
  type ShareCoverRatio,
} from '../../utils/share';

interface InvalidTicketFields {
  invalidText: string;
  invalidTitle: string;
  invalidWhen: string;
  invalidSeason: string;
  invalidWhere: string;
  invalidMeta: string;
}

function notFoundPayload(): InvalidTicketFields & {
  notFound: true;
  invite: null;
  matchView: null;
  activityView: null;
  isActivityInvite: false;
} {
  return {
    notFound: true,
    invite: null,
    matchView: null,
    activityView: null,
    isActivityInvite: false,
    invalidText: inviteInvalidText(null),
    invalidTitle: '云河FC',
    invalidWhen: '这条邀请不存在或已被删除',
    invalidSeason: '',
    invalidWhere: '',
    invalidMeta: '',
  };
}

/** 失效票根字段：Web C07 与小程序 MP13 同口径。 */
function invalidTicketFields(
  invite: InviteLanding,
  detail: MatchDetail | null,
): InvalidTicketFields & {
  matchView: InviteMatchView | null;
  activityView: InviteActivityView | null;
  isActivityInvite: boolean;
} {
  const isMatchInvite = invite.type === INVITE_TYPE.MATCH;
  const isActivityInvite = invite.type === INVITE_TYPE.ACTIVITY;
  const matchView = isMatchInvite ? buildInviteMatchView(invite, detail) : null;
  const activityView = isActivityInvite ? buildInviteActivityView(invite) : null;
  const startAt = invite.match?.startAt ?? detail?.startAt;
  return {
    matchView,
    activityView,
    isActivityInvite,
    invalidText: inviteInvalidText(invite),
    invalidTitle: isMatchInvite
      ? (matchView?.title ?? invite.match?.title ?? '比赛')
      : isActivityInvite
        ? (activityView?.title ?? '活动')
        : (invite.team?.name ?? '云河FC'),
    invalidWhen: isMatchInvite && startAt && matchView
      ? `${matchView.dateText} ${matchView.timeRangeText}`
      : isActivityInvite && activityView
        ? `${activityView.dateText} ${activityView.timeRangeText}`
        : '',
    invalidSeason: isMatchInvite
      ? (seasonMatchText(invite.match) || seasonMatchText(detail))
      : isActivityInvite
        ? (activityView?.typeText ?? '')
        : '',
    invalidWhere: isMatchInvite
      ? (invite.match?.venue ?? detail?.venue ?? '待定')
      : isActivityInvite
        ? (activityView?.location ?? '')
        : '',
    invalidMeta: `邀请人 ${invite.inviter?.name ?? '未知'} · 有效期至 ${formatDateTimeWithYear(invite.expiresAt)}`,
  };
}

Page({
  data: {
    token: '',
    loading: true,
    error: '',
    notFound: false,
    invite: null as InviteLanding | null,
    matchView: null as InviteMatchView | null,
    isMatchInvite: false,
    isActivityInvite: false,
    activityView: null as InviteActivityView | null,
    usable: false,
    invalidText: '',
    invalidTitle: '云河FC',
    invalidWhen: '',
    invalidSeason: '',
    invalidWhere: '',
    invalidMeta: '',
    authenticated: false,
    pending: false,
    accepting: false,
    accepted: false,
    actionError: '',
  },

  onLoad(query: Record<string, string | undefined>) {
    enableShareMenu();
    const token = inviteLandingTokenFromQuery(query);
    if (!token) {
      this.setData({ loading: false, ...notFoundPayload() });
      return;
    }
    this.setData({ token });
    void this.load();
  },

  async load(): Promise<void> {
    this.setData({ loading: true, error: '', notFound: false, accepted: false, actionError: '' });
    await sessionReady();
    const user = getUser();
    const authenticated = user !== null;
    const pending = isPending(user?.status);
    try {
      const invite = await fetchInvite(this.data.token);
      const matchId = matchIdOf(invite);
      let detail: MatchDetail | null = null;
      if (invite.type === INVITE_TYPE.MATCH && matchId !== null) {
        // 报名截止/锁定、赛季场次与名额只是补充信息；失败时保留 INV-01 摘要。
        detail = await fetchMatchDetail(matchId).catch(() => null);
      }
      this.setData({
        loading: false,
        invite,
        isMatchInvite: invite.type === INVITE_TYPE.MATCH,
        usable: isInviteUsable(invite),
        ...invalidTicketFields(invite, detail),
        authenticated,
        pending,
      });
    } catch (error) {
      if (error instanceof ApiError && error.code === NOT_FOUND) {
        this.setData({ loading: false, ...notFoundPayload() });
        return;
      }
      this.setData({ loading: false, error: errorMessage(error, '加载失败，请稍后重试') });
    }
  },

  retry() {
    void this.load();
  },

  /** 接受失败后重新读取 INV-01，按最新状态给出过期/撤销/用尽原因。 */
  async refreshInvalidReason(): Promise<void> {
    const latest = await fetchInvite(this.data.token).catch(() => null);
    const invite = latest ?? this.data.invite;
    if (!invite) {
      this.setData({ usable: false, ...notFoundPayload() });
      return;
    }
    const matchId = matchIdOf(invite);
    const detail =
      invite.type === INVITE_TYPE.MATCH && matchId !== null
        ? await fetchMatchDetail(matchId).catch(() => null)
        : null;
    this.setData({
      usable: false,
      invite,
      isMatchInvite: invite.type === INVITE_TYPE.MATCH,
      ...invalidTicketFields(invite, detail),
    });
  },

  goLogin() {
    void wx.redirectTo({ url: inviteLoginPath(this.data.token) });
  },

  goHome() {
    void wx.switchTab({ url: '/pages/home/index' });
  },

  goActivity() {
    const invite = this.data.invite;
    const activityId = invite ? activityIdOf(invite) : null;
    if (activityId === null) {
      this.goHome();
      return;
    }
    void wx.navigateTo({ url: `/pages/activity-detail/index?id=${activityId}` });
  },

  /** 比赛邀请不自动报名；接受后进入 MP04，由报名卡决定报名或候补。 */
  async accept(): Promise<void> {
    if (this.data.accepting) {
      return;
    }
    const invite = this.data.invite;
    if (!invite) {
      return;
    }
    this.setData({ accepting: true, actionError: '' });
    try {
      const result = await acceptInvite(this.data.token);
      const matchId = result.matchId ?? matchIdOf(invite);
      if (matchId === null) {
        this.setData({
          accepted: true,
          actionError: '邀请已接受，但比赛信息暂不可用',
        });
        return;
      }
      void wx.navigateTo({ url: `/pages/match-detail/index?id=${matchId}` });
    } catch (error) {
      if (error instanceof ApiError && error.code === INVITE_UNAVAILABLE) {
        await this.refreshInvalidReason();
        return;
      }
      if (error instanceof ApiError && error.code === NOT_FOUND) {
        this.setData(notFoundPayload());
        return;
      }
      this.setData({ actionError: errorMessage(error, '接受邀请失败，请稍后重试') });
    } finally {
      this.setData({ accepting: false });
    }
  },

  shareTitle(): string {
    if (this.data.isActivityInvite) {
      return `${this.data.activityView?.title ?? '活动'} · 活动邀请`;
    }
    return `${this.data.matchView?.title ?? '比赛'} · 比赛邀请`;
  },

  /** 邀请关联比赛/活动的动态封面（SHR-01/SHR-02）；未加载返回 null 走站点静态兜底。 */
  shareCoverUrl(ratio: ShareCoverRatio): string | null {
    const invite = this.data.invite;
    if (!invite) {
      return null;
    }
    if (this.data.isActivityInvite) {
      const activityId = activityIdOf(invite);
      return activityId === null ? null : activityShareCoverUrl(activityId, ratio);
    }
    const matchId = matchIdOf(invite);
    return matchId === null ? null : matchShareCoverUrl(matchId, ratio);
  },

  onShareAppMessage(): WechatMiniprogram.Page.ICustomShareContent {
    const fallback = this.data.isActivityInvite
      ? ACTIVITY_SHARE_COVER_FALLBACK
      : SHARE_COVER_FALLBACK;
    return shareToFriend({
      title: this.shareTitle(),
      path: inviteLandingPath(this.data.token),
      imageUrl: this.shareCoverUrl('5x4') ?? fallback,
    });
  },

  onShareTimeline(): WechatMiniprogram.Page.ICustomTimelineContent {
    const fallback = this.data.isActivityInvite ? ACTIVITY_TIMELINE_COVER : MATCH_TIMELINE_COVER;
    return shareToTimeline({
      title: this.shareTitle(),
      query: encodeShareQuery({ token: this.data.token }),
      imageUrl: this.shareCoverUrl('1x1') ?? fallback,
    });
  },
});

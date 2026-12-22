// 活动分享封面：按当前活动绘制 5:4 PNG（500×400），失败时页面回退静态品牌图。
// 活动分享沿用稳定详情 URL，不引入邀请 token；封面只使用公开活动信息。
import type { ActivityDetail } from '../types/api';
import { formatDateWithYear, formatDateTime, formatTimeRange } from './datetime';
import { shareAsset } from './config';
import { renderShareCoverFrame, textOr } from './share-cover';
import { ACTIVITY_COVER_PALETTE } from './share-cover-palette';

/** Canvas 生成失败时的静态 5:4 活动品牌封面（HTTPS 直链，用于转发给朋友兜底）。 */
export const ACTIVITY_SHARE_COVER_FALLBACK = shareAsset('share-activity-invite-5x4.png');

/** 活动详情分享到朋友圈的静态 1:1 封面（HTTPS 直链，微信朋友圈卡片为 1:1）。 */
export const ACTIVITY_TIMELINE_COVER = shareAsset('share-activity-invite-1x1.png');

export interface ActivityShareCoverData {
  title: string;
  dateText: string;
  timeRangeText: string;
  locationText: string;
  quotaText: string;
  deadlineText: string;
  costText: string;
  hintText: string;
}

type ActivityShareSource = Pick<
  ActivityDetail,
  | 'title'
  | 'startAt'
  | 'endAt'
  | 'location'
  | 'signupCount'
  | 'capacity'
  | 'signupDeadline'
  | 'costPerPerson'
  | 'signupOpen'
>;

/** 分享封面只依赖活动详情；已截止/满员/终态活动不再引导报名。 */
export function buildActivityShareCoverData(activity: ActivityShareSource): ActivityShareCoverData {
  return {
    title: activity.title || '活动邀请',
    dateText: textOr(formatDateWithYear(activity.startAt)),
    timeRangeText: textOr(formatTimeRange(activity.startAt, activity.endAt)),
    locationText: `地点 · ${activity.location || '待定'}`,
    quotaText: `已报名 ${activity.signupCount} / ${activity.capacity} 人`,
    deadlineText: `报名截止 ${textOr(formatDateTime(activity.signupDeadline))}`,
    costText: activity.costPerPerson === null ? '' : `人均 ¥${activity.costPerPerson.toFixed(2)}`,
    hintText: activity.signupOpen ? '查看活动详情，报名参加' : '查看活动详情',
  };
}

/** 把当前活动画到隐藏 canvas 并导出临时 PNG；任一步失败由调用方回退静态图。 */
export async function renderActivityShareCover(
  canvas: WechatMiniprogram.Canvas,
  data: ActivityShareCoverData,
): Promise<string> {
  return renderShareCoverFrame(
    canvas,
    {
      headerLabel: '活动邀请',
      title: data.title,
      meta: {
        dateText: data.dateText,
        timeRangeText: data.timeRangeText,
        placeText: data.locationText,
        quotaText: `${data.quotaText} · ${data.deadlineText}`,
        extraText: data.costText,
      },
      hint: data.hintText,
    },
    ACTIVITY_COVER_PALETTE,
  );
}

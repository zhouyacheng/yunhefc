/** B16 周期详情「字段说明」弹窗文案；口径与 FixedGroupRanking / FixedGroupFingerprint 保持一致。 */
export interface FixedGroupFieldHelp {
  title: string;
  summary: string;
  points: string[];
}

export const FIXED_GROUP_FIELD_HELP: readonly FixedGroupFieldHelp[] = [
  {
    title: '随机种子',
    summary: '排名完全并列时用来决定先后的随机数来源，保证同一份数据得到同样的结果。',
    points: [
      '周期排名先按季度出场数（考勤到场次数）→ 出勤率 → 星级 → 胜率 → 进球+助攻 → 进球数降序；以上六项完全相同时，由种子生成随机数决定先后。',
      '统计口径与种子相同时，排名与分组结果完全一致，便于核对、复现与审计。',
      '重新生成草稿会生成新的种子并覆盖旧值；周期公示后锁定，不再变化。',
    ],
  },
  {
    title: '名单指纹',
    summary: '生成时正式球员名单的摘要，用来判断名单是否已经发生变化。',
    points: [
      '计算方式：取正式（ACTIVE）球员 ID，去重、升序后用逗号连接，做 SHA-256，得到 64 位十六进制字符串。',
      '调整草稿时会校验该指纹；与当前名单不一致将被拒绝，需要重新生成。公示后的等额互换不校验指纹。',
      '名单指纹在生成时写入，用于追溯这份分组基于哪份名单产生；公示后名单变化不影响已公示分组，直到下一次生成。',
    ],
  },
];

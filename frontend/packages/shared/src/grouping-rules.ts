/** 分组规则说明文案（06 §213/§303）：B06 规则说明弹窗与 C21/MP23 分组规则页共用，口径与 grouping 域算法一致。 */
import type { GroupingStrategy } from './match';

/** 规则总说明（B06 规则说明弹窗在末尾追加管理端策略落库说明）。 */
export const GROUPING_RULES_NOTE =
  '分数口径为球员星级快照，不使用出场率、进球、助攻或权重配置。星级均衡与位置均衡共用四阶段流程，差异在「有效位置」的取法与目标优先级；按固定小组沿已公示固定组选组并从机动池补位。';

export interface GroupingStrategyStep {
  title: string;
  detail: string;
}

export interface GroupingStrategyRule {
  code: GroupingStrategy;
  /** 是否默认策略（仅按球员星级均衡）。 */
  isDefault: boolean;
  summary: string;
  points: string[];
  steps: GroupingStrategyStep[];
}

function snakeStep(positionBasis: string): GroupingStrategyStep {
  return {
    title: '逐位置蛇形',
    detail: `按${positionBasis}依次处理门将→后卫→中场→前锋；位置内按「星级 + 噪声」降序，以 A,B,B,A 蛇形分入两队，起始队随机。`,
  };
}

/** 三策略规则说明；C21/MP23 按数组顺序展示，管理端 B06 同源。 */
export const GROUPING_STRATEGY_RULES: readonly GroupingStrategyRule[] = [
  {
    code: 0,
    isDefault: true,
    summary: '以球员星级为主要依据，让两队整体实力尽量接近。',
    points: [
      '有效位置直接取第一位置，不按第二/第三位置补位。',
      '位置内排序使用「星级 + 小幅随机噪声」，星级差明显大于噪声时星级起决定作用，近似同分的球员顺序随机。',
      '目标优先级：缺门将（候选池 ≥ 2 名门将时判定）→ 人数差 > 1 → 两队星级总分差 → 外场位置差（后卫/中场/前锋）。',
    ],
    steps: [
      snakeStep('第一位置'),
      {
        title: '人数修平',
        detail:
          '两队人数差 > 1 时，从人多一队移走最低分外场球员直到差 ≤ 1；门将仅在无外场球员可移时才移动。',
      },
      {
        title: '门将修复',
        detail: '候选池 ≥ 2 名门将时交换保证每队至少 1 名；0/1 名门将只提示不阻断。',
      },
      {
        title: '局部搜索',
        detail:
          '反复取使目标严格变优的最优跨队交换，直到无改进或达到轮数上限；只交换不移动，人数差保持不变。',
      },
    ],
  },
  {
    code: 1,
    isDefault: false,
    summary: '以第一位置分桶，用第二/第三位置补位，让两队各位置对位尽量齐全。',
    points: [
      '有效位置仍以第一位置为准；某位置不足 2 人时，从第二/第三位置包含该位置、且当前所在位置人数 ≥ 3 的球员中补位。',
      '补位按门将→后卫→中场→前锋顺序，第二位置优先于第三位置，同级按球员 ID 升序；每名球员最多改派一次。',
      '目标优先级：缺门将（候选池 ≥ 2 名门将时判定）→ 人数差 > 1 → 位置差（含门将）→ 两队星级总分差。',
    ],
    steps: [
      {
        title: '有效位置计算',
        detail:
          '先按第一位置统计各位置人数；不足 2 人的位置从第二/第三位置补位，补位后的有效位置用于后续全部阶段。',
      },
      snakeStep('有效位置'),
      {
        title: '修平与门将修复',
        detail: '人数差 > 1 时移动最低分外场球员；候选池 ≥ 2 名门将时保证每队至少 1 名。',
      },
      {
        title: '局部搜索',
        detail:
          '以「位置差优先于总分差」的比较顺序反复取最优跨队交换，直到无严格更优或达到轮数上限；只交换不移动，人数差保持不变。',
      },
    ],
  },
  {
    code: 2,
    isDefault: false,
    summary: '沿用已公示的季度固定小组：每队选 1–4 组，缺席成员从机动池自动补位。',
    points: [
      '仅队内赛/训练赛且比赛开赛日所在季度固定小组已公示时可用。',
      'A/B 两侧各选 1–4 个固定组，两侧互不重叠；组对历史只做提示，不阻止选择。',
      '固定组成员缺席时，从机动池按缺位的外场位置优先补入，其次补入次数少者，最后按周期排名。',
      '生成后仍按球员级 A/B 调整与保存；侧别映射只用于展示补位来源。',
    ],
    steps: [
      { title: '选择固定组', detail: '为 A/B 各选 1–4 个已公示固定组，两侧互不重叠。' },
      { title: '缺席判定', detail: '按本场确认名单判定固定组成员是否在场。' },
      { title: '机动池补位', detail: '按缺位位置、较少被补入与周期排名依次从机动池补入。' },
      { title: '调整与保存', detail: '可拖拽调整补位球员；保存仍写球员级 A/B 与侧别映射。' },
    ],
  },
];

/** 默认分组策略：取规则数据中标注 `isDefault` 的项（06 §212/§303）；修改默认策略只改规则数据。 */
export const DEFAULT_GROUPING_STRATEGY: GroupingStrategy =
  GROUPING_STRATEGY_RULES.find((rule) => rule.isDefault)?.code ?? 0;

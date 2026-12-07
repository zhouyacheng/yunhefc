import { describe, expect, it } from 'vitest';

import { groupingFillRows, groupingSideRefs } from './grouping';

describe('groupingSideRefs', () => {
  it('renders A/B side fixed groups for strategy 2', () => {
    expect(
      groupingSideRefs({
        A: [
          { id: 1, groupNo: 1, name: '一组' },
          { id: 5, groupNo: 5, name: '五组' },
        ],
        B: [{ id: 2, groupNo: 2, name: '二组' }],
      }),
    ).toEqual(['A = 一组 + 五组', 'B = 二组']);
  });

  it('stays empty for strategies 0/1', () => {
    expect(groupingSideRefs(null)).toEqual([]);
    expect(groupingSideRefs(undefined)).toEqual([]);
    expect(groupingSideRefs({ A: [], B: [] })).toEqual([]);
  });
});

describe('groupingFillRows', () => {
  it('describes auto-fill sources with reasons', () => {
    expect(
      groupingFillRows([
        {
          playerId: 9,
          name: '张三',
          position: 3,
          positionLabel: '前锋',
          groupNo: 'B',
          reason: 'POSITION_MATCH',
        },
        {
          playerId: 10,
          name: '李四',
          position: 2,
          positionLabel: '中场',
          groupNo: 'A',
          reason: 'LEAST_FILLED',
        },
      ]),
    ).toEqual(['B：张三（前锋 · 位置补位）', 'A：李四（中场 · 较少补入）']);
  });

  it('stays empty when fills are absent', () => {
    expect(groupingFillRows(null)).toEqual([]);
    expect(groupingFillRows([])).toEqual([]);
  });
});

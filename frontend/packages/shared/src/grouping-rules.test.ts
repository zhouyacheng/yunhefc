import { describe, expect, it } from 'vitest';

import {
  DEFAULT_GROUPING_STRATEGY,
  GROUPING_RULES_NOTE,
  GROUPING_RULES_NOTE_TECHNICAL,
  GROUPING_STRATEGY_RULES,
  GROUPING_STRATEGY_RULES_TECHNICAL,
  GROUPING_STRATEGY_TEXT,
} from './index';

describe('grouping rules', () => {
  it('covers the three strategies in code order with the star balance as default', () => {
    expect(DEFAULT_GROUPING_STRATEGY).toBe(0);
    expect(GROUPING_STRATEGY_RULES.map((rule) => rule.code)).toEqual([0, 1, 2]);
    expect(GROUPING_STRATEGY_RULES.map((rule) => rule.isDefault)).toEqual([true, false, false]);
    for (const rule of GROUPING_STRATEGY_RULES) {
      expect(GROUPING_STRATEGY_TEXT[rule.code]).toBeTruthy();
      expect(rule.summary.length).toBeGreaterThan(0);
      expect(rule.points.length).toBeGreaterThan(0);
      expect(rule.steps).toHaveLength(4);
    }
  });

  it('provides the plain-language note used by C21/MP23', () => {
    expect(GROUPING_RULES_NOTE).toContain('不看出场率、进球、助攻');
    expect(GROUPING_RULES_NOTE).toContain('按固定小组');
  });

  it('keeps the technical copy for admin B06', () => {
    expect(GROUPING_RULES_NOTE_TECHNICAL).toContain('球员星级快照');
    expect(GROUPING_RULES_NOTE_TECHNICAL).toContain('按固定小组');
    expect(GROUPING_STRATEGY_RULES_TECHNICAL.map((rule) => rule.code)).toEqual([0, 1, 2]);
    expect(GROUPING_STRATEGY_RULES_TECHNICAL.map((rule) => rule.isDefault)).toEqual([
      true,
      false,
      false,
    ]);
    expect(GROUPING_STRATEGY_RULES_TECHNICAL.map((rule) => [rule.code, rule.isDefault])).toEqual(
      GROUPING_STRATEGY_RULES.map((rule) => [rule.code, rule.isDefault]),
    );
    for (const rule of GROUPING_STRATEGY_RULES_TECHNICAL) {
      expect(rule.points.length).toBeGreaterThan(0);
      expect(rule.steps).toHaveLength(4);
    }
  });
});

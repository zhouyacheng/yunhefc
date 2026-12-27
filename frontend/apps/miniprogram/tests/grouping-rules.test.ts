import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

import { describe, expect, it, vi } from 'vitest';

import { GROUPING_RULES_NOTE, GROUPING_STRATEGY_RULES } from '../miniprogram/utils/grouping-rules';
import { GROUPING_STRATEGY_TEXT } from '../miniprogram/utils/grouping-view';

function readSource(path: string): string {
  return readFileSync(fileURLToPath(new URL(path, import.meta.url)), 'utf8');
}

/** 提取源码中带中文的字符串字面量（单引号、双引号与模板字符串），用于跨包文案防漂移。 */
function chineseLiterals(source: string): string[] {
  const literals: string[] = [];
  for (const match of source.matchAll(/'([^'\n]+)'|"([^"\n]+)"|`([^`\n]+)`/g)) {
    const value = match[1] ?? match[2] ?? match[3] ?? '';
    if (/[\u4e00-\u9fff]/.test(value)) {
      literals.push(value);
    }
  }
  return literals.sort();
}

describe('MP23 分组规则', () => {
  it('按策略顺序展示三种规则，仅按球员星级均衡标注默认', () => {
    expect(GROUPING_STRATEGY_RULES.map((rule) => rule.code)).toEqual([0, 1, 2]);
    expect(GROUPING_STRATEGY_RULES.map((rule) => rule.isDefault)).toEqual([true, false, false]);
    expect(GROUPING_STRATEGY_RULES.map((rule) => GROUPING_STRATEGY_TEXT[rule.code])).toEqual([
      '按球员星级均衡',
      '按位置均衡',
      '按固定小组',
    ]);
    for (const rule of GROUPING_STRATEGY_RULES) {
      expect(rule.points.length).toBeGreaterThan(0);
      expect(rule.steps).toHaveLength(4);
    }
    expect(GROUPING_RULES_NOTE).toContain('不看出场率、进球、助攻');
  });

  it('文案与 shared 同值（防漂移）', () => {
    const sharedRules = readSource('../../../packages/shared/src/grouping-rules.ts');
    const sharedMatch = readSource('../../../packages/shared/src/match.ts');
    const mpRules = readSource('../miniprogram/utils/grouping-rules.ts');
    const mpView = readSource('../miniprogram/utils/grouping-view.ts');
    const sharedLiterals = chineseLiterals(sharedRules);
    expect(sharedLiterals.length).toBeGreaterThan(20);
    expect(chineseLiterals(mpRules)).toEqual(sharedLiterals);
    for (const label of Object.values(GROUPING_STRATEGY_TEXT)) {
      expect(sharedMatch).toContain(`'${label}'`);
      expect(mpView).toContain(`'${label}'`);
    }
  });

  it('原型 grouping.js 同步口语化与技术口径两套文案（防漂移）', () => {
    const prototype = readSource('../../../../prototype/assets/js/grouping.js');
    const sharedRules = readSource('../../../packages/shared/src/grouping-rules.ts');
    const sharedTechnical = readSource('../../../packages/shared/src/grouping-rules-technical.ts');
    const literals = [...chineseLiterals(sharedRules), ...chineseLiterals(sharedTechnical)];
    expect(literals.length).toBeGreaterThan(30);
    for (const literal of literals) {
      expect(prototype, literal).toContain(literal);
    }
  });

  it('页面注册三规则与总说明数据', async () => {
    let pageConfig: Record<string, unknown> = {};
    vi.stubGlobal('Page', (config: Record<string, unknown>) => {
      pageConfig = config;
    });
    await import('../miniprogram/pages/grouping-rules/index');
    vi.unstubAllGlobals();

    const data = pageConfig.data as {
      note: string;
      rules: Array<{ title: string; isDefault: boolean }>;
    };
    expect(data.note).toBe(GROUPING_RULES_NOTE);
    expect(data.rules.map((rule) => rule.title)).toEqual([
      '按球员星级均衡',
      '按位置均衡',
      '按固定小组',
    ]);
    expect(data.rules.map((rule) => rule.isDefault)).toEqual([true, false, false]);
  });

  it('wxml 渲染规则说明与步骤列表', () => {
    const wxml = readSource('../miniprogram/pages/grouping-rules/index.wxml');
    expect(wxml).toContain('{{note}}');
    expect(wxml).toContain('wx:for="{{rules}}"');
    expect(wxml).toContain('{{rule.isDefault}}');
    expect(wxml).toContain('wx:for="{{rule.steps}}"');
  });
});

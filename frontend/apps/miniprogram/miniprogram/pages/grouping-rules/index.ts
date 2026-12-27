import {
  GROUPING_RULES_NOTE,
  GROUPING_STRATEGY_RULES,
  type GroupingRuleView,
} from '../../utils/grouping-rules';
import { GROUPING_STRATEGY_TEXT } from '../../utils/grouping-view';

interface GroupingRuleRow extends GroupingRuleView {
  title: string;
}

const RULES: GroupingRuleRow[] = GROUPING_STRATEGY_RULES.map((rule) => ({
  ...rule,
  title: GROUPING_STRATEGY_TEXT[rule.code],
}));

/** MP23 分组规则（02 §5.8、06 §303）：公开只读静态说明，不做登录门禁与分享。 */
Page({
  data: {
    note: GROUPING_RULES_NOTE,
    rules: RULES,
  },
});

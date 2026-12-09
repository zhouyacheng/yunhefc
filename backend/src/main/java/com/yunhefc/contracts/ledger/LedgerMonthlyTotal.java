package com.yunhefc.contracts.ledger;

import java.math.BigDecimal;
import java.time.YearMonth;

/**
 * 账本按自然月汇总的收支合计；供球队看板等跨域只读组合使用。
 */
public record LedgerMonthlyTotal(
        YearMonth month,
        BigDecimal income,
        BigDecimal expense) {
}

package com.yunhefc.contracts.ledger;

import java.time.YearMonth;
import java.util.List;

/**
 * 账本只读端口：按自然月读取球队收支合计，仅含存在流水的月份（由调用方零填充）。
 */
public interface LedgerReadPort {

    List<LedgerMonthlyTotal> findMonthlyTotals(
            Long teamId, YearMonth fromInclusive, YearMonth toInclusive);
}

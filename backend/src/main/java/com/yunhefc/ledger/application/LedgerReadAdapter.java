package com.yunhefc.ledger.application;

import com.yunhefc.contracts.ledger.LedgerMonthlyTotal;
import com.yunhefc.contracts.ledger.LedgerReadPort;
import com.yunhefc.ledger.domain.LedgerType;
import com.yunhefc.ledger.infrastructure.LedgerTrendRow;
import com.yunhefc.ledger.infrastructure.TeamLedgerEntryMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.List;

/**
 * 账本只读端口实现：复用账本按月趋势查询，供球队看板等跨域只读组合使用。
 */
@Service
@RequiredArgsConstructor
public class LedgerReadAdapter implements LedgerReadPort {

    private final TeamLedgerEntryMapper entryMapper;

    @Override
    public List<LedgerMonthlyTotal> findMonthlyTotals(
            Long teamId, YearMonth fromInclusive, YearMonth toInclusive) {
        List<LedgerTrendRow> rows = entryMapper.selectMonthlyTrend(teamId,
                LedgerType.INCOME.code(), LedgerType.EXPENSE.code(),
                fromInclusive.atDay(1).atStartOfDay(),
                toInclusive.plusMonths(1).atDay(1).atStartOfDay());
        return rows.stream()
                .map(row -> new LedgerMonthlyTotal(
                        YearMonth.from(row.getBucketStart()),
                        money(row.getIncome()),
                        money(row.getExpense())))
                .toList();
    }

    private static BigDecimal money(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value).setScale(2, RoundingMode.HALF_UP);
    }
}

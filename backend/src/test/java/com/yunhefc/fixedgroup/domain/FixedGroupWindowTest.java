package com.yunhefc.fixedgroup.domain;

import com.yunhefc.common.error.BusinessException;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FixedGroupWindowTest {

    @Test
    void derivesWindowFromTargetQuarter() {
        assertWindow(FixedGroupWindow.ofQuarter("2027Q1"),
                "2027Q1", LocalDate.of(2026, 10, 1), LocalDate.of(2026, 12, 15));
        assertWindow(FixedGroupWindow.ofQuarter("2027Q2"),
                "2027Q2", LocalDate.of(2027, 1, 1), LocalDate.of(2027, 3, 15));
        assertWindow(FixedGroupWindow.ofQuarter("2027Q3"),
                "2027Q3", LocalDate.of(2027, 4, 1), LocalDate.of(2027, 6, 15));
        assertWindow(FixedGroupWindow.ofQuarter("2027Q4"),
                "2027Q4", LocalDate.of(2027, 7, 1), LocalDate.of(2027, 9, 15));
    }

    @Test
    void derivesTargetQuarterFromStatsDate() {
        assertWindow(FixedGroupWindow.ofStatsDate(LocalDate.of(2026, 12, 15)),
                "2027Q1", LocalDate.of(2026, 10, 1), LocalDate.of(2026, 12, 15));
        assertWindow(FixedGroupWindow.ofStatsDate(LocalDate.of(2027, 3, 15)),
                "2027Q2", LocalDate.of(2027, 1, 1), LocalDate.of(2027, 3, 15));
        assertWindow(FixedGroupWindow.ofStatsDate(LocalDate.of(2027, 6, 15)),
                "2027Q3", LocalDate.of(2027, 4, 1), LocalDate.of(2027, 6, 15));
        assertWindow(FixedGroupWindow.ofStatsDate(LocalDate.of(2027, 9, 15)),
                "2027Q4", LocalDate.of(2027, 7, 1), LocalDate.of(2027, 9, 15));
    }

    @Test
    void derivesNextQuarterFromArbitraryDate() {
        assertWindow(FixedGroupWindow.ofNextQuarter(LocalDate.of(2026, 12, 7)),
                "2027Q1", LocalDate.of(2026, 10, 1), LocalDate.of(2026, 12, 15));
        assertWindow(FixedGroupWindow.ofNextQuarter(LocalDate.of(2027, 1, 5)),
                "2027Q2", LocalDate.of(2027, 1, 1), LocalDate.of(2027, 3, 15));
        assertWindow(FixedGroupWindow.ofNextQuarter(LocalDate.of(2027, 9, 30)),
                "2027Q4", LocalDate.of(2027, 7, 1), LocalDate.of(2027, 9, 15));
    }

    @Test
    void derivesQuarterOfDate() {
        assertThat(FixedGroupWindow.quarterOf(LocalDate.of(2026, 10, 1))).isEqualTo("2026Q4");
        assertThat(FixedGroupWindow.quarterOf(LocalDate.of(2026, 12, 31))).isEqualTo("2026Q4");
        assertThat(FixedGroupWindow.quarterOf(LocalDate.of(2027, 1, 1))).isEqualTo("2027Q1");
        assertThat(FixedGroupWindow.quarterOf(LocalDate.of(2027, 3, 31))).isEqualTo("2027Q1");
        assertThatThrownBy(() -> FixedGroupWindow.quarterOf(null))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void exposesTargetQuarterBoundaries() {
        FixedGroupWindow window = FixedGroupWindow.ofQuarter("2027Q1");

        assertThat(window.quarterStart()).isEqualTo(LocalDate.of(2027, 1, 1));
        assertThat(window.quarterEnd()).isEqualTo(LocalDate.of(2027, 3, 31));
    }

    @Test
    void containsIncludesBothWindowBoundaries() {
        FixedGroupWindow window = FixedGroupWindow.ofQuarter("2027Q1");

        assertThat(window.contains(LocalDate.of(2026, 9, 30))).isFalse();
        assertThat(window.contains(LocalDate.of(2026, 10, 1))).isTrue();
        assertThat(window.contains(LocalDate.of(2026, 12, 15))).isTrue();
        assertThat(window.contains(LocalDate.of(2026, 12, 16))).isFalse();
        assertThat(window.contains(null)).isFalse();
    }

    @Test
    void rejectsInvalidQuarterFormat() {
        assertThatThrownBy(() -> FixedGroupWindow.ofQuarter(null))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> FixedGroupWindow.ofQuarter("2027Q0"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> FixedGroupWindow.ofQuarter("2027Q5"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> FixedGroupWindow.ofQuarter("2027-Q1"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> FixedGroupWindow.ofQuarter("27Q1"))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void rejectsStatsDateOutsidePreQuarterDays() {
        assertThatThrownBy(() -> FixedGroupWindow.ofStatsDate(null))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> FixedGroupWindow.ofStatsDate(LocalDate.of(2026, 12, 14)))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> FixedGroupWindow.ofStatsDate(LocalDate.of(2026, 11, 15)))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> FixedGroupWindow.ofStatsDate(LocalDate.of(2027, 1, 15)))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void constructorEnforcesWindowAndQuarterInvariants() {
        assertThatThrownBy(() -> new FixedGroupWindow("2027Q1",
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 15)))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> new FixedGroupWindow("2027Q2",
                LocalDate.of(2026, 10, 1), LocalDate.of(2026, 12, 15)))
                .isInstanceOf(BusinessException.class);
    }

    private static void assertWindow(FixedGroupWindow window, String quarter,
                                     LocalDate windowStart, LocalDate statsDate) {
        assertThat(window.quarter()).isEqualTo(quarter);
        assertThat(window.windowStart()).isEqualTo(windowStart);
        assertThat(window.statsDate()).isEqualTo(statsDate);
    }
}

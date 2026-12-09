package com.yunhefc.common.time;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Date;

class ShanghaiTimeTest {

    private static final LocalDateTime EXPECTED = LocalDateTime.of(2026, 11, 12, 20, 0);

    @Test
    void formatsWithShanghaiOffset() {
        assertThat(ShanghaiTime.formatIso(EXPECTED)).isEqualTo("2026-11-12T20:00:00+08:00");
    }

    @Test
    void parsesUtcOffsetShanghaiOffsetAndLocalTime() {
        assertThat(ShanghaiTime.parseLenient("2026-11-12T12:00:00Z")).isEqualTo(EXPECTED);
        assertThat(ShanghaiTime.parseLenient("2026-11-12T20:00:00+08:00")).isEqualTo(EXPECTED);
        assertThat(ShanghaiTime.parseLenient("2026-11-12T20:00:00")).isEqualTo(EXPECTED);
    }

    @Test
    void roundTripsQuartzDateInShanghaiZone() {
        LocalDateTime value = LocalDateTime.of(2026, 12, 9, 21, 30, 15, 123_000_000);

        Date date = ShanghaiTime.toDate(value);

        assertThat(ShanghaiTime.fromDate(date)).isEqualTo(value);
    }
}

package com.yunhefc.player.dto;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PatchPositionTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    record Holder(PatchPosition secondary) {
    }

    @Test
    void distinguishesAbsentFromExplicitNullAndValue() throws Exception {
        Holder absent = objectMapper.readValue("{}", Holder.class);
        assertThat(absent.secondary()).isNull();

        Holder explicitNull = objectMapper.readValue("{\"secondary\":null}", Holder.class);
        assertThat(explicitNull.secondary()).isNotNull();
        assertThat(explicitNull.secondary().value()).isNull();

        Holder value = objectMapper.readValue("{\"secondary\":2}", Holder.class);
        assertThat(value.secondary()).isNotNull();
        assertThat(value.secondary().value()).isEqualTo(2);
    }
}

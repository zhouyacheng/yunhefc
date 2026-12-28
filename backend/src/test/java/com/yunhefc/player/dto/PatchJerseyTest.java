package com.yunhefc.player.dto;

import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PatchJerseyTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    record Holder(PatchJersey jersey) {
    }

    @Test
    void distinguishesAbsentFromExplicitNullAndValue() throws Exception {
        Holder absent = objectMapper.readValue("{}", Holder.class);
        assertThat(absent.jersey()).isNull();

        Holder explicitNull = objectMapper.readValue("{\"jersey\":null}", Holder.class);
        assertThat(explicitNull.jersey()).isNotNull();
        assertThat(explicitNull.jersey().value()).isNull();

        Holder value = objectMapper.readValue("{\"jersey\":9}", Holder.class);
        assertThat(value.jersey()).isNotNull();
        assertThat(value.jersey().value()).isEqualTo(9);
    }

    @Test
    void rejectsNonIntegerAndLeavesRangeToApplicationValidation() throws Exception {
        assertThatThrownBy(() -> objectMapper.readValue("{\"jersey\":\"9\"}", Holder.class))
                .isInstanceOf(JsonMappingException.class);

        Holder outOfRange = objectMapper.readValue("{\"jersey\":65536}", Holder.class);
        assertThat(outOfRange.jersey().value()).isEqualTo(65536);
    }
}

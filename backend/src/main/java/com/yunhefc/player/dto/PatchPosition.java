package com.yunhefc.player.dto;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;

/**
 * PATCH 位置字段：区分「字段缺省」（记录为 null）与「显式 JSON null」（包装存在、value 为 null）。
 */
@JsonDeserialize(using = PatchPosition.Deserializer.class)
public record PatchPosition(Integer value) {

    public static final class Deserializer extends NullableIntPatchDeserializer<PatchPosition> {

        public Deserializer() {
            super(PatchPosition.class, "位置必须为整数");
        }

        @Override
        protected PatchPosition wrap(Integer value) {
            return new PatchPosition(value);
        }
    }
}

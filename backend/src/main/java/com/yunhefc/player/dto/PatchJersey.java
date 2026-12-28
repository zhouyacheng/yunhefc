package com.yunhefc.player.dto;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;

/**
 * PATCH 号码字段：区分「字段缺省」（记录为 null）与「显式 JSON null」（包装存在、value 为 null，表示清空）。
 */
@JsonDeserialize(using = PatchJersey.Deserializer.class)
public record PatchJersey(Integer value) {

    public static final class Deserializer extends NullableIntPatchDeserializer<PatchJersey> {

        public Deserializer() {
            super(PatchJersey.class, "号码必须为整数");
        }

        @Override
        protected PatchJersey wrap(Integer value) {
            return new PatchJersey(value);
        }
    }
}

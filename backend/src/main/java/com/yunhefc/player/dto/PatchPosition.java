package com.yunhefc.player.dto;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;

import java.io.IOException;

/**
 * PATCH 位置字段：区分「字段缺省」（记录为 null）与「显式 JSON null」（包装存在、value 为 null）。
 */
@JsonDeserialize(using = PatchPosition.Deserializer.class)
public record PatchPosition(Integer value) {

    public static final class Deserializer extends JsonDeserializer<PatchPosition> {

        @Override
        public PatchPosition deserialize(JsonParser parser, DeserializationContext context)
                throws IOException {
            JsonNode node = parser.getCodec().readTree(parser);
            if (!node.isIntegralNumber() || !node.canConvertToInt()) {
                throw MismatchedInputException.from(parser, PatchPosition.class, "位置必须为 0–3 的整数");
            }
            return new PatchPosition(node.intValue());
        }

        @Override
        public PatchPosition getNullValue(DeserializationContext context) {
            return new PatchPosition(null);
        }

        @Override
        public Object getAbsentValue(DeserializationContext context) {
            // 记录/创建器属性缺省时 Jackson 调用 getAbsentValue，不能与显式 null 混为一谈。
            return null;
        }
    }
}

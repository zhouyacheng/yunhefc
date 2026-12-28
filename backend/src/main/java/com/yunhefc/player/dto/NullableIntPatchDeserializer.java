package com.yunhefc.player.dto;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;

import java.io.IOException;

/**
 * PATCH 可空整数字段三态反序列化：字段缺省返回 null；显式 JSON null 返回空值包装；整数包装，范围由应用层校验。
 */
abstract class NullableIntPatchDeserializer<T> extends JsonDeserializer<T> {

    private final Class<T> type;
    private final String message;

    protected NullableIntPatchDeserializer(Class<T> type, String message) {
        this.type = type;
        this.message = message;
    }

    protected abstract T wrap(Integer value);

    @Override
    public T deserialize(JsonParser parser, DeserializationContext context) throws IOException {
        JsonNode node = parser.getCodec().readTree(parser);
        if (!node.isIntegralNumber() || !node.canConvertToInt()) {
            throw MismatchedInputException.from(parser, type, message);
        }
        return wrap(node.intValue());
    }

    @Override
    public T getNullValue(DeserializationContext context) {
        return wrap(null);
    }

    @Override
    public Object getAbsentValue(DeserializationContext context) {
        // 记录/创建器属性缺省时 Jackson 调用 getAbsentValue，不能与显式 null 混为一谈。
        return null;
    }
}

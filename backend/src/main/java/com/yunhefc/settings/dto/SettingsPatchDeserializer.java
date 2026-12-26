package com.yunhefc.settings.dto;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import com.yunhefc.contracts.settings.AutoCreateMatchTemplate;
import com.yunhefc.contracts.settings.DashboardChartSettings;
import com.yunhefc.contracts.settings.HomeMenuSettings;
import com.yunhefc.settings.dto.SettingsDtos.AutoCreateMatchTemplatePatch;
import com.yunhefc.settings.dto.SettingsDtos.KeyedBooleanPatch;
import com.yunhefc.settings.dto.SettingsDtos.SettingsPatch;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 整数配置只接受 JSON 整数，布尔开关与图表/菜单显隐只接受 JSON 布尔，文本配置只接受 JSON 字符串；其余一律 40001。
 */
public final class SettingsPatchDeserializer extends JsonDeserializer<SettingsPatch> {

    @Override
    public SettingsPatch deserialize(JsonParser parser, DeserializationContext context) throws IOException {
        JsonNode node = parser.getCodec().readTree(parser);
        if (!node.isObject()) {
            throw MismatchedInputException.from(parser, SettingsPatch.class, "settings 必须为对象");
        }
        return new SettingsPatch(
                integer(node, parser, "maxPlayers"),
                integer(node, parser, "maxGuests"),
                integer(node, parser, "maxWaitlist"),
                bool(node, parser, "autoCreateMatch"),
                bool(node, parser, "autoGrouping"),
                templatePatch(node, parser),
                string(node, parser, "signupDeadlineTime"),
                string(node, parser, "cancelLockTime"),
                keyedBooleans(node, parser, "dashboardCharts", DashboardChartSettings.KEYS),
                keyedBooleans(node, parser, "homeMenus", HomeMenuSettings.KEYS),
                string(node, parser, "miniprogramMinVersion"));
    }

    /** 自动建赛模板 9 个字段均为可选；全部未传或显式为 null 时返回 null。 */
    private static AutoCreateMatchTemplatePatch templatePatch(JsonNode node, JsonParser parser)
            throws MismatchedInputException {
        String title = string(node, parser, AutoCreateMatchTemplate.TITLE_FIELD);
        String venue = string(node, parser, AutoCreateMatchTemplate.VENUE_FIELD);
        String homeTeam = string(node, parser, AutoCreateMatchTemplate.HOME_TEAM_FIELD);
        String awayTeam = string(node, parser, AutoCreateMatchTemplate.AWAY_TEAM_FIELD);
        String format = string(node, parser, AutoCreateMatchTemplate.FORMAT_FIELD);
        Integer type = integer(node, parser, AutoCreateMatchTemplate.TYPE_FIELD);
        Boolean includeGuests = bool(node, parser, AutoCreateMatchTemplate.INCLUDE_GUESTS_FIELD);
        Integer scoreHome = integer(node, parser, AutoCreateMatchTemplate.SCORE_HOME_FIELD);
        Integer scoreAway = integer(node, parser, AutoCreateMatchTemplate.SCORE_AWAY_FIELD);
        if (title == null && venue == null && homeTeam == null && awayTeam == null
                && format == null && type == null && includeGuests == null
                && scoreHome == null && scoreAway == null) {
            return null;
        }
        return new AutoCreateMatchTemplatePatch(title, venue, homeTeam, awayTeam, format,
                type, includeGuests, scoreHome, scoreAway);
    }

    private static KeyedBooleanPatch keyedBooleans(JsonNode node, JsonParser parser,
                                                   String fieldName, List<String> keys)
            throws MismatchedInputException {
        JsonNode value = node.get(fieldName);
        if (value == null) {
            return null;
        }
        if (!value.isObject()) {
            throw MismatchedInputException.from(parser, SettingsPatch.class,
                    "settings." + fieldName + " 必须为对象");
        }
        Map<String, Boolean> flags = new LinkedHashMap<>();
        for (String key : keys) {
            JsonNode field = value.get(key);
            if (field != null) {
                flags.put(key, requireBoolean(field, parser, fieldName + "." + key));
            }
        }
        return new KeyedBooleanPatch(flags);
    }

    /** 顶层字符串沿用「显式 null 视为未传」的 PATCH 口径；格式与顺序由服务端合并后校验。 */
    private static String string(JsonNode node, JsonParser parser, String field)
            throws MismatchedInputException {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isTextual()) {
            throw MismatchedInputException.from(parser, SettingsPatch.class,
                    "settings." + field + " 必须为字符串");
        }
        return value.textValue();
    }

    /** 顶层开关沿用「显式 null 视为未传」的 PATCH 口径。 */
    private static Boolean bool(JsonNode node, JsonParser parser, String field)
            throws MismatchedInputException {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        return requireBoolean(value, parser, field);
    }

    private static Boolean requireBoolean(JsonNode value, JsonParser parser, String path)
            throws MismatchedInputException {
        if (!value.isBoolean()) {
            throw MismatchedInputException.from(parser, SettingsPatch.class,
                    "settings." + path + " 必须为布尔值");
        }
        return value.booleanValue();
    }

    private static Integer integer(JsonNode node, JsonParser parser, String field) throws MismatchedInputException {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isIntegralNumber() || !value.canConvertToInt()) {
            throw MismatchedInputException.from(parser, SettingsPatch.class,
                    "settings." + field + " 必须为整数");
        }
        return value.intValue();
    }
}

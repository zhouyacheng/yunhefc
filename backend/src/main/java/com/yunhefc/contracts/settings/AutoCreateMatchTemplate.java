package com.yunhefc.contracts.settings;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;

/**
 * 每周自动创建周赛的字段模板；构造即校验格式与范围。
 */
public record AutoCreateMatchTemplate(
        @JsonProperty(TITLE_FIELD) String title,
        @JsonProperty(VENUE_FIELD) String venue,
        @JsonProperty(HOME_TEAM_FIELD) String homeTeam,
        @JsonProperty(AWAY_TEAM_FIELD) String awayTeam,
        @JsonProperty(FORMAT_FIELD) String format,
        @JsonProperty(TYPE_FIELD) AutoCreateMatchType type,
        @JsonProperty(INCLUDE_GUESTS_FIELD) boolean includeGuests,
        @JsonProperty(SCORE_HOME_FIELD) int scoreHome,
        @JsonProperty(SCORE_AWAY_FIELD) int scoreAway) {

    public static final String TITLE_FIELD = "autoCreateMatchTitle";
    public static final String VENUE_FIELD = "autoCreateMatchVenue";
    public static final String HOME_TEAM_FIELD = "autoCreateMatchHomeTeam";
    public static final String AWAY_TEAM_FIELD = "autoCreateMatchAwayTeam";
    public static final String FORMAT_FIELD = "autoCreateMatchFormat";
    public static final String TYPE_FIELD = "autoCreateMatchType";
    public static final String INCLUDE_GUESTS_FIELD = "autoCreateMatchIncludeGuests";
    public static final String SCORE_HOME_FIELD = "autoCreateMatchScoreHome";
    public static final String SCORE_AWAY_FIELD = "autoCreateMatchScoreAway";

    public static final int TITLE_MAX_LENGTH = 128;
    public static final int VENUE_MAX_LENGTH = 128;
    public static final int TEAM_MAX_LENGTH = 64;
    public static final int FORMAT_MAX_LENGTH = 16;
    public static final int MAX_SCORE = 255;

    public static final AutoCreateMatchTemplate DEFAULT = new AutoCreateMatchTemplate(
            "橙队VS兰队", "聚龙足球场", "橙队", "兰队", "8人制",
            AutoCreateMatchType.INTERNAL, true, 0, 0);

    public AutoCreateMatchTemplate {
        title = requiredText(title, TITLE_MAX_LENGTH, "比赛名称");
        venue = requiredText(venue, VENUE_MAX_LENGTH, "场地");
        homeTeam = requiredText(homeTeam, TEAM_MAX_LENGTH, "主队名称");
        awayTeam = requiredText(awayTeam, TEAM_MAX_LENGTH, "客队名称");
        format = requiredText(format, FORMAT_MAX_LENGTH, "赛制");
        if (type == null) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED,
                    "自动建赛比赛类型仅支持队内赛或训练赛");
        }
        requireScore(scoreHome, "主队比分");
        requireScore(scoreAway, "客队比分");
    }

    private static String requiredText(String value, int maxLength, String label) {
        String stripped = value == null ? "" : value.strip();
        if (stripped.isEmpty()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, label + "不能为空");
        }
        if (stripped.length() > maxLength) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED,
                    label + "不能超过 " + maxLength + " 个字符");
        }
        return stripped;
    }

    private static void requireScore(int value, String label) {
        if (value < 0 || value > MAX_SCORE) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED,
                    label + "必须在 0-" + MAX_SCORE + " 之间");
        }
    }
}

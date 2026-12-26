package com.yunhefc.settings.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.audit.application.AuditRecorder;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.common.security.CurrentUser;
import com.yunhefc.contracts.security.AuthPrincipal;
import com.yunhefc.contracts.settings.AutoCreateMatchTemplate;
import com.yunhefc.contracts.settings.AutoCreateMatchType;
import com.yunhefc.contracts.settings.DashboardChartSettings;
import com.yunhefc.contracts.settings.HomeMenuSettings;
import com.yunhefc.contracts.settings.MatchDeadlineSettings;
import com.yunhefc.settings.dto.SettingsDtos.AutoCreateMatchTemplatePatch;
import com.yunhefc.settings.dto.SettingsDtos.MiniprogramVersionSetting;
import com.yunhefc.settings.dto.SettingsDtos.SettingsPatch;
import com.yunhefc.settings.dto.SettingsDtos.SettingsView;
import com.yunhefc.settings.infrastructure.SystemSettingMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class SettingsApplicationService {

    private static final String MAX_PLAYERS_KEY = SettingsKeys.MAX_PLAYERS;
    private static final String MAX_GUESTS_KEY = SettingsKeys.MAX_GUESTS;
    private static final String MAX_WAITLIST_KEY = SettingsKeys.MAX_WAITLIST;
    private static final String AUTO_CREATE_MATCH_KEY = SettingsKeys.AUTO_CREATE_MATCH;
    private static final String AUTO_CREATE_TEMPLATE_KEY = SettingsKeys.AUTO_CREATE_TEMPLATE;
    private static final String AUTO_GROUPING_KEY = SettingsKeys.AUTO_GROUPING;
    private static final String MATCH_DEADLINE_TIMES_KEY = SettingsKeys.MATCH_DEADLINE_TIMES;
    private static final String DASHBOARD_CHARTS_KEY = SettingsKeys.DASHBOARD_CHARTS;
    private static final String HOME_MENUS_KEY = SettingsKeys.HOME_MENUS;
    private static final String MINIPROGRAM_VERSION_KEY = SettingsKeys.MINIPROGRAM_VERSION;

    private static final List<String> KEYS = List.of(
            MAX_PLAYERS_KEY, MAX_GUESTS_KEY, MAX_WAITLIST_KEY, AUTO_CREATE_MATCH_KEY,
            AUTO_GROUPING_KEY, AUTO_CREATE_TEMPLATE_KEY, MATCH_DEADLINE_TIMES_KEY, DASHBOARD_CHARTS_KEY,
            HOME_MENUS_KEY, MINIPROGRAM_VERSION_KEY);

    private final SystemSettingMapper systemSettingMapper;
    private final ObjectMapper objectMapper;
    private final AuditRecorder auditRecorder;

    @Transactional(readOnly = true)
    public SettingsView get() {
        return load(CurrentUser.principal().teamId());
    }

    @Transactional
    public SettingsView update(SettingsPatch patch) {
        AuthPrincipal actor = CurrentUser.principal();
        SettingsView before = load(actor.teamId());
        SettingsView after = merge(before, patch);
        validate(after);
        LocalDateTime now = ShanghaiTime.now();
        systemSettingMapper.upsertBatch(actor.teamId(), toValues(after), SettingsKeys.TYPE_NUMBER,
                actor.userId(), now);
        systemSettingMapper.upsertBatch(actor.teamId(),
                Map.of(AUTO_CREATE_MATCH_KEY, Boolean.toString(after.autoCreateMatch()),
                        AUTO_GROUPING_KEY, Boolean.toString(after.autoGrouping())),
                SettingsKeys.TYPE_BOOLEAN, actor.userId(), now);
        if (patch.autoCreateMatchTemplate() != null) {
            systemSettingMapper.upsertBatch(actor.teamId(),
                    Map.of(AUTO_CREATE_TEMPLATE_KEY, json(after.autoCreateTemplate())),
                    SettingsKeys.TYPE_JSON, actor.userId(), now);
        }
        if (patch.signupDeadlineTime() != null || patch.cancelLockTime() != null) {
            systemSettingMapper.upsertBatch(actor.teamId(),
                    Map.of(MATCH_DEADLINE_TIMES_KEY, json(new MatchDeadlineSettings(
                            after.signupDeadlineTime(), after.cancelLockTime()))),
                    SettingsKeys.TYPE_JSON, actor.userId(), now);
        }
        systemSettingMapper.upsertBatch(actor.teamId(),
                Map.of(DASHBOARD_CHARTS_KEY, json(after.dashboardCharts())),
                SettingsKeys.TYPE_JSON, actor.userId(), now);
        systemSettingMapper.upsertBatch(actor.teamId(),
                Map.of(HOME_MENUS_KEY, json(after.homeMenus())),
                SettingsKeys.TYPE_JSON, actor.userId(), now);
        if (patch.miniprogramMinVersion() != null) {
            systemSettingMapper.upsertBatch(actor.teamId(),
                    Map.of(MINIPROGRAM_VERSION_KEY,
                            json(new MiniprogramVersionSetting(after.miniprogramMinVersion()))),
                    SettingsKeys.TYPE_JSON, actor.userId(), now);
        }
        // 审计与配置写入同一事务；before/after 均为合并后的完整配置。
        auditRecorder.recordCurrent("SETTINGS_UPDATE", "SETTINGS", actor.teamId(), before, after);
        return after;
    }

    private SettingsView load(Long teamId) {
        Map<String, String> values = SettingRows.load(systemSettingMapper, teamId, KEYS);
        MatchDeadlineSettings deadlineTimes = SettingValue.matchDeadlineTimes(objectMapper,
                values.get(MATCH_DEADLINE_TIMES_KEY), MatchDeadlineSettings.DEFAULT,
                "key=" + MATCH_DEADLINE_TIMES_KEY);
        AutoCreateMatchTemplate template = SettingValue.autoCreateMatchTemplate(objectMapper,
                values.get(AUTO_CREATE_TEMPLATE_KEY), SettingDefaults.AUTO_CREATE_MATCH_TEMPLATE,
                "key=" + AUTO_CREATE_TEMPLATE_KEY);
        return new SettingsView(
                SettingValue.integer(objectMapper, values.get(MAX_PLAYERS_KEY),
                        SettingDefaults.MAX_PLAYERS, "key=" + MAX_PLAYERS_KEY),
                SettingValue.integer(objectMapper, values.get(MAX_GUESTS_KEY),
                        SettingDefaults.MAX_GUESTS, "key=" + MAX_GUESTS_KEY),
                SettingValue.integer(objectMapper, values.get(MAX_WAITLIST_KEY),
                        SettingDefaults.MAX_WAITLIST, "key=" + MAX_WAITLIST_KEY),
                SettingValue.bool(objectMapper, values.get(AUTO_CREATE_MATCH_KEY),
                        SettingDefaults.AUTO_CREATE_MATCH, "key=" + AUTO_CREATE_MATCH_KEY),
                SettingValue.bool(objectMapper, values.get(AUTO_GROUPING_KEY),
                        SettingDefaults.AUTO_GROUPING, "key=" + AUTO_GROUPING_KEY),
                template,
                template.type().label(),
                deadlineTimes.signupDeadlineTime(),
                deadlineTimes.cancelLockTime(),
                SettingValue.dashboardCharts(objectMapper, values.get(DASHBOARD_CHARTS_KEY),
                        SettingDefaults.DASHBOARD_CHARTS, "key=" + DASHBOARD_CHARTS_KEY),
                SettingValue.homeMenus(objectMapper, values.get(HOME_MENUS_KEY),
                        SettingDefaults.HOME_MENUS, "key=" + HOME_MENUS_KEY),
                SettingValue.miniprogramMinVersion(objectMapper,
                        values.get(MINIPROGRAM_VERSION_KEY),
                        SettingDefaults.MINIPROGRAM_MIN_VERSION, "key=" + MINIPROGRAM_VERSION_KEY));
    }

    private SettingsView merge(SettingsView before, SettingsPatch patch) {
        AutoCreateMatchTemplate template = mergeTemplate(before.autoCreateTemplate(),
                patch.autoCreateMatchTemplate());
        return new SettingsView(
                patch.maxPlayers() == null ? before.maxPlayers() : patch.maxPlayers(),
                patch.maxGuests() == null ? before.maxGuests() : patch.maxGuests(),
                patch.maxWaitlist() == null ? before.maxWaitlist() : patch.maxWaitlist(),
                patch.autoCreateMatch() == null ? before.autoCreateMatch() : patch.autoCreateMatch(),
                patch.autoGrouping() == null ? before.autoGrouping() : patch.autoGrouping(),
                template,
                template.type().label(),
                patch.signupDeadlineTime() == null
                        ? before.signupDeadlineTime() : patch.signupDeadlineTime(),
                patch.cancelLockTime() == null
                        ? before.cancelLockTime() : patch.cancelLockTime(),
                patch.dashboardCharts() == null
                        ? before.dashboardCharts()
                        : new DashboardChartSettings(
                                patch.dashboardCharts().merge(before.dashboardCharts().values())),
                patch.homeMenus() == null
                        ? before.homeMenus()
                        : new HomeMenuSettings(
                                patch.homeMenus().merge(before.homeMenus().values())),
                patch.miniprogramMinVersion() == null
                        ? before.miniprogramMinVersion() : patch.miniprogramMinVersion());
    }

    /** 自动建赛模板子集合并；显式 null 保留原值，文本去空白与校验由构造器完成。 */
    private AutoCreateMatchTemplate mergeTemplate(AutoCreateMatchTemplate before,
                                                  AutoCreateMatchTemplatePatch patch) {
        if (patch == null) {
            return before;
        }
        return new AutoCreateMatchTemplate(
                patch.title() == null ? before.title() : patch.title(),
                patch.venue() == null ? before.venue() : patch.venue(),
                patch.homeTeam() == null ? before.homeTeam() : patch.homeTeam(),
                patch.awayTeam() == null ? before.awayTeam() : patch.awayTeam(),
                patch.format() == null ? before.format() : patch.format(),
                patch.type() == null ? before.type() : type(patch.type()),
                patch.includeGuests() == null ? before.includeGuests() : patch.includeGuests(),
                patch.scoreHome() == null ? before.scoreHome() : patch.scoreHome(),
                patch.scoreAway() == null ? before.scoreAway() : patch.scoreAway());
    }

    private void validate(SettingsView settings) {
        requireRange(settings.maxPlayers(), 1, 99, "报名默认人数");
        requireRange(settings.maxGuests(), 0, 99, "外挂默认上限");
        requireRange(settings.maxWaitlist(), 0, 99, "候补默认上限");
        new MatchDeadlineSettings(settings.signupDeadlineTime(), settings.cancelLockTime());
        if (!MiniprogramVersionRules.isValid(settings.miniprogramMinVersion())) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED,
                    "小程序最低版本必须为 x.y.z 格式（如 1.2.0），留空表示不限制");
        }
    }

    private AutoCreateMatchType type(int code) {
        try {
            return AutoCreateMatchType.of(code);
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED,
                    "自动建赛比赛类型仅支持队内赛或训练赛", ex);
        }
    }

    private void requireRange(int value, int min, int max, String label) {
        if (value < min || value > max) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED,
                    label + "必须在 " + min + "-" + max + " 之间");
        }
    }

    private String json(Object value) {
        return objectMapper.valueToTree(value).toString();
    }

    private Map<String, Object> toValues(SettingsView settings) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put(MAX_PLAYERS_KEY, settings.maxPlayers());
        values.put(MAX_GUESTS_KEY, settings.maxGuests());
        values.put(MAX_WAITLIST_KEY, settings.maxWaitlist());
        return values;
    }
}

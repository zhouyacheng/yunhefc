package com.yunhefc.settings.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yunhefc.settings.domain.SystemSetting;
import com.yunhefc.settings.infrastructure.SystemSettingMapper;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * system_setting 键值批量读取；写入侧与读取侧共用，避免单键/批量查询口径漂移。
 */
final class SettingRows {

    private SettingRows() {
    }

    static Map<String, String> load(SystemSettingMapper mapper, Long teamId, Collection<String> keys) {
        return mapper.selectList(new LambdaQueryWrapper<SystemSetting>()
                        .eq(SystemSetting::getTeamId, teamId)
                        .in(SystemSetting::getSettingKey, keys))
                .stream()
                .collect(Collectors.toMap(SystemSetting::getSettingKey, SystemSetting::getSettingValue,
                        (first, second) -> first));
    }

    static String loadValue(SystemSettingMapper mapper, Long teamId, String key) {
        return load(mapper, teamId, List.of(key)).get(key);
    }
}

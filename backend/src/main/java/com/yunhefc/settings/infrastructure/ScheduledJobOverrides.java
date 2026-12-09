package com.yunhefc.settings.infrastructure;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.settings.application.ScheduledJobOverrideStore;
import com.yunhefc.settings.domain.SystemSetting;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 内置任务覆盖配置：cron 与启停持久化到 system_setting 键 job.schedule.<jobName>（P-209）。
 */
@Component
@RequiredArgsConstructor
public class ScheduledJobOverrides implements ScheduledJobOverrideStore {

    static final String KEY_PREFIX = "job.schedule.";
    private static final String TYPE_JSON = "JSON";
    private static final Logger log = LoggerFactory.getLogger(ScheduledJobOverrides.class);

    private final SystemSettingMapper systemSettingMapper;
    private final ObjectMapper objectMapper;

    @Override
    public Map<String, JobOverride> loadAll(Long teamId) {
        List<SystemSetting> settings = systemSettingMapper.selectList(new LambdaQueryWrapper<SystemSetting>()
                .eq(SystemSetting::getTeamId, teamId)
                .likeRight(SystemSetting::getSettingKey, KEY_PREFIX));
        Map<String, JobOverride> result = new HashMap<>();
        for (SystemSetting setting : settings) {
            String jobName = setting.getSettingKey().substring(KEY_PREFIX.length());
            try {
                result.put(jobName, objectMapper.readValue(setting.getSettingValue(), JobOverride.class));
            } catch (JsonProcessingException ex) {
                log.warn("忽略无法解析的定时任务覆盖配置，teamId={}, key={}", teamId,
                        setting.getSettingKey(), ex);
            }
        }
        return result;
    }

    @Override
    public void save(Long teamId, String jobName, String cron, boolean enabled, Long updatedBy) {
        String value;
        try {
            value = objectMapper.writeValueAsString(new JobOverride(cron, enabled));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("无法序列化定时任务覆盖配置", ex);
        }
        systemSettingMapper.upsertBatch(teamId, Map.of(KEY_PREFIX + jobName, value), TYPE_JSON,
                updatedBy, ShanghaiTime.now());
    }
}

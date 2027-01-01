package com.yunhefc.settings.application;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * 内置 Quartz 任务清单（P-209）。任务类型由代码注册，后台只管理调度，不新增或删除任务定义。
 */
@Component
public class ScheduledJobCatalog {

    public static final String GROUP = "yunhefc";

    /**
     * cronEditable=false 的任务使用固定间隔触发器（如 Outbox 事件分发），只支持启用/停用。
     * id 为稳定的审计目标编号（1–13），不随展示顺序调整。
     */
    public record JobDefinition(long id, String jobName, String title, String description,
                                boolean cronEditable) {
    }

    private static final List<JobDefinition> JOBS = List.of(
            new JobDefinition(1, "matchAutoStatusJob", "比赛状态自动流转", "每分钟推进比赛报名、开赛、结束等状态。", true),
            new JobDefinition(2, "attendanceAbsenceJob", "缺勤判定", "每 10 分钟判定结束 6 小时后仍未签到的报名球员。", true),
            new JobDefinition(3, "inviteExpiryJob", "邀请过期", "每日将到期邀请置为已过期。", true),
            new JobDefinition(4, "outboxRelayJob", "Outbox 事件分发", "按固定间隔投递审计与通知事件；只支持启用/停用。", false),
            new JobDefinition(5, "statsRollupJob", "统计汇总刷新", "每分钟重算球员统计与排行榜缓存。", true),
            new JobDefinition(6, "dataRetentionJob", "数据保留清理", "每日清理过期通知、邀请、Outbox 等数据。", true),
            new JobDefinition(7, "auditExportJob", "审计年度导出", "每年将上一自然年审计日志导出到 OSS。", true),
            new JobDefinition(8, "fixedGroupDraftJob", "固定小组草稿生成", "每季度前一个月 15 日生成下一自然季度草稿。", true),
            new JobDefinition(9, "voteAutoCloseJob", "投票截止自动终态", "每分钟关闭已到截止时间的投票。", true),
            new JobDefinition(10, "matchAutoCreateJob", "自动创建周赛", "每周一 09:00 创建本周六的队内赛。", true),
            new JobDefinition(11, "cooperationStatsJob", "相互配合统计刷新", "每 5 分钟重算相互配合统计并刷新统计表与缓存。", true),
            new JobDefinition(12, "groupingAutoJob", "自动分组", "每周六 12:00 按球员星级均衡为已锁定且未开赛的队内赛/训练赛自动生成并保存分组。", true),
            new JobDefinition(13, "activityAutoStatusJob", "活动状态自动流转", "每日 0 点按报名截止与结束时间推进活动状态。", true));

    public List<JobDefinition> jobs() {
        return JOBS;
    }

    public Optional<JobDefinition> find(String jobName) {
        return JOBS.stream().filter(job -> job.jobName().equals(jobName)).findFirst();
    }
}

package com.yunhefc.fixedgroup.application;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 季度草稿生成入口：Quartz 定时任务与 FGR-04 手动触发共用（P-191）。
 *
 * <p>定时任务不覆盖已有周期，名单不足 2 组时跳过；手动生成的确认与状态门在
 * {@link FixedGroupApplicationService#generate(String, Boolean)} 中处理。
 */
@Service
@RequiredArgsConstructor
public class FixedGroupDraftApplicationService {

    private final FixedGroupApplicationService applicationService;

    /**
     * @param quarter 目标季度；为空表示按当前日期推导下一自然季度
     */
    public void generateDraft(String quarter) {
        applicationService.generateScheduled(quarter);
    }
}

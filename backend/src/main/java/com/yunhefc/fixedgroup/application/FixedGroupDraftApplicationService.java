package com.yunhefc.fixedgroup.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 季度草稿生成入口：Quartz 定时任务与 FGR-04 手动触发共用。
 *
 * <p>本票只建立调度与共享入口（P-191 实施票 02）；窗口统计与分组生成在实施票 03/04 接入。
 */
@Service
public class FixedGroupDraftApplicationService {

    private static final Logger log = LoggerFactory.getLogger(FixedGroupDraftApplicationService.class);

    /**
     * @param quarter 目标季度；为空表示按统计日推导下一自然季度
     */
    public void generateDraft(String quarter) {
        log.debug("季度固定小组草稿生成入口触发，quarter={}", quarter);
    }
}

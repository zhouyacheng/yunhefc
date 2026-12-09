package com.yunhefc.settings.controller;

import com.yunhefc.common.api.ApiResponse;
import com.yunhefc.common.idempotency.Idempotent;
import com.yunhefc.settings.application.ScheduledJobApplicationService;
import com.yunhefc.settings.dto.ScheduledJobDtos.ScheduledJob;
import com.yunhefc.settings.dto.ScheduledJobDtos.ScheduledJobList;
import com.yunhefc.settings.dto.ScheduledJobDtos.ScheduledJobUpdateRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理后台定时任务（05 §3.12 JOB-01/JOB-02）。
 */
@RestController
@RequestMapping("/api/v1/b/jobs")
@RequiredArgsConstructor
public class ScheduledJobController {

    private final ScheduledJobApplicationService scheduledJobApplicationService;

    @GetMapping
    @PreAuthorize("hasAuthority('job:manage:any')")
    public ApiResponse<ScheduledJobList> list() {
        return ApiResponse.ok(new ScheduledJobList(scheduledJobApplicationService.list()));
    }

    @PatchMapping("/{jobName}")
    @PreAuthorize("hasAuthority('job:manage:any')")
    @Idempotent("JOB-02")
    public ApiResponse<ScheduledJob> update(@PathVariable String jobName,
                                            @Valid @RequestBody ScheduledJobUpdateRequest request) {
        return ApiResponse.ok(scheduledJobApplicationService.update(jobName, request));
    }
}

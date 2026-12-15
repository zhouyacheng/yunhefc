package com.yunhefc.stats.controller;

import com.yunhefc.common.api.ApiResponse;
import com.yunhefc.common.api.PageResponse;
import com.yunhefc.common.idempotency.Idempotent;
import com.yunhefc.stats.application.StatsImportAdminApplicationService;
import com.yunhefc.stats.application.StatsImportQueryService;
import com.yunhefc.stats.dto.StatsImportDtos.StatsImportAdminSummary;
import com.yunhefc.stats.dto.StatsImportDtos.StatsImportCreateRequest;
import com.yunhefc.stats.dto.StatsImportDtos.StatsImportDeleteResult;
import com.yunhefc.stats.dto.StatsImportDtos.StatsImportUpdateRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * B 端历史排行榜导入数据管理（STA-04~07）：statsimports 分区准入，全部接口走 stats:manage:any。
 */
@RestController
@RequestMapping("/api/v1/b/stats-imports")
@RequiredArgsConstructor
public class StatsImportAdminController {

    private final StatsImportAdminApplicationService adminService;
    private final StatsImportQueryService queryService;

    @GetMapping
    @PreAuthorize("hasAuthority(T(com.yunhefc.common.security.StatsPermissions).MANAGE_ANY)")
    public ApiResponse<PageResponse<StatsImportAdminSummary>> list(
            @RequestParam(required = false) String season,
            @RequestParam(required = false) String source,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long pageSize) {
        return ApiResponse.ok(queryService.adminPage(season, source, keyword, page, pageSize));
    }

    @PostMapping
    @PreAuthorize("hasAuthority(T(com.yunhefc.common.security.StatsPermissions).MANAGE_ANY)")
    @Idempotent("STA-05")
    public ApiResponse<StatsImportAdminSummary> create(
            @Valid @RequestBody StatsImportCreateRequest request) {
        return ApiResponse.ok(adminService.create(request));
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasAuthority(T(com.yunhefc.common.security.StatsPermissions).MANAGE_ANY)")
    @Idempotent("STA-06")
    public ApiResponse<StatsImportAdminSummary> update(
            @PathVariable Long id, @Valid @RequestBody StatsImportUpdateRequest request) {
        return ApiResponse.ok(adminService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority(T(com.yunhefc.common.security.StatsPermissions).MANAGE_ANY)")
    @Idempotent("STA-07")
    public ApiResponse<StatsImportDeleteResult> delete(@PathVariable Long id) {
        return ApiResponse.ok(adminService.delete(id));
    }
}

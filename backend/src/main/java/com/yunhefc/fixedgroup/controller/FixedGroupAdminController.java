package com.yunhefc.fixedgroup.controller;

import com.yunhefc.common.api.ApiResponse;
import com.yunhefc.common.api.PageResponse;
import com.yunhefc.common.idempotency.Idempotent;
import com.yunhefc.fixedgroup.application.FixedGroupAdminApplicationService;
import com.yunhefc.fixedgroup.application.FixedGroupQueryService;
import com.yunhefc.fixedgroup.dto.FixedGroupDtos.FixedGroupAdjustRequest;
import com.yunhefc.fixedgroup.dto.FixedGroupDtos.FixedGroupCycleDetailView;
import com.yunhefc.fixedgroup.dto.FixedGroupDtos.FixedGroupCycleSummaryView;
import com.yunhefc.fixedgroup.dto.FixedGroupDtos.FixedGroupGenerateRequest;
import com.yunhefc.fixedgroup.dto.FixedGroupDtos.FixedGroupPairingsView;
import com.yunhefc.fixedgroup.dto.FixedGroupDtos.FixedGroupSwapRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * B 端季度固定小组（FGR-02~08）：读走 fixedgroup:view:any，写走 fixedgroup:manage:any；
 * 不硬编码 ADMIN（05 §5.1）。
 */
@RestController
@RequestMapping("/api/v1/b/fixed-groups")
@RequiredArgsConstructor
public class FixedGroupAdminController {

    private final FixedGroupQueryService queryService;
    private final FixedGroupAdminApplicationService adminService;

    @GetMapping("/cycles")
    @PreAuthorize("hasAuthority('fixedgroup:view:any')")
    public ApiResponse<PageResponse<FixedGroupCycleSummaryView>> cycles(
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String quarter,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long pageSize) {
        return ApiResponse.ok(queryService.cycles(status, quarter, page, pageSize));
    }

    @GetMapping("/cycles/{id}")
    @PreAuthorize("hasAuthority('fixedgroup:view:any')")
    public ApiResponse<FixedGroupCycleDetailView> detail(@PathVariable Long id) {
        return ApiResponse.ok(queryService.detail(id));
    }

    @GetMapping("/cycles/{id}/pairings")
    @PreAuthorize("hasAuthority('fixedgroup:view:any')")
    public ApiResponse<FixedGroupPairingsView> pairings(@PathVariable Long id) {
        return ApiResponse.ok(queryService.pairings(id));
    }

    @PostMapping("/cycles/generate")
    @PreAuthorize("hasAuthority('fixedgroup:manage:any')")
    @Idempotent("FGR-04")
    public ApiResponse<FixedGroupCycleDetailView> generate(
            @Valid @RequestBody(required = false) FixedGroupGenerateRequest request) {
        return ApiResponse.ok(adminService.generate(request));
    }

    @PatchMapping("/cycles/{id}")
    @PreAuthorize("hasAuthority('fixedgroup:manage:any')")
    @Idempotent("FGR-05")
    public ApiResponse<FixedGroupCycleDetailView> adjust(
            @PathVariable Long id, @Valid @RequestBody FixedGroupAdjustRequest request) {
        return ApiResponse.ok(adminService.adjust(id, request));
    }

    @PostMapping("/cycles/{id}/publish")
    @PreAuthorize("hasAuthority('fixedgroup:manage:any')")
    @Idempotent("FGR-06")
    public ApiResponse<FixedGroupCycleDetailView> publish(@PathVariable Long id) {
        return ApiResponse.ok(adminService.publish(id));
    }

    @PostMapping("/cycles/{id}/swaps")
    @PreAuthorize("hasAuthority('fixedgroup:manage:any')")
    @Idempotent("FGR-07")
    public ApiResponse<FixedGroupCycleDetailView> swap(
            @PathVariable Long id, @Valid @RequestBody FixedGroupSwapRequest request) {
        return ApiResponse.ok(adminService.swap(id, request));
    }
}

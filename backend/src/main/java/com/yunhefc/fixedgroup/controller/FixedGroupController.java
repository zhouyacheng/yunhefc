package com.yunhefc.fixedgroup.controller;

import com.yunhefc.common.api.ApiResponse;
import com.yunhefc.fixedgroup.application.FixedGroupQueryService;
import com.yunhefc.fixedgroup.dto.FixedGroupDtos.FixedGroupPublicView;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * C 端季度固定小组（FGR-01）：仅正式球员与管理员；待审核由 PendingAccountFilter 拦截，外挂无权限码 403。
 */
@RestController
@RequestMapping("/api/v1/c/fixed-groups")
@RequiredArgsConstructor
public class FixedGroupController {

    private final FixedGroupQueryService queryService;

    @GetMapping("/current")
    @PreAuthorize("hasAuthority('fixedgroup:view:any')")
    public ApiResponse<FixedGroupPublicView> current() {
        return ApiResponse.ok(queryService.current());
    }
}

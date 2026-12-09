package com.yunhefc.query.controller;

import com.yunhefc.common.api.ApiResponse;
import com.yunhefc.common.security.DashboardPermissions;
import com.yunhefc.query.application.TeamDashboardApplicationService;
import com.yunhefc.query.dto.TeamDashboardDtos.TeamDashboardView;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * M21 球队看板（05 §3.22 DBD-01）：仅持 dashboard:view:any 的正式球员与管理员可读。
 */
@RestController
@RequestMapping("/api/v1/c/team/dashboard")
@RequiredArgsConstructor
public class TeamDashboardController {

    private final TeamDashboardApplicationService teamDashboardService;

    @GetMapping
    @PreAuthorize("hasAuthority('" + DashboardPermissions.VIEW_ANY + "')")
    public ApiResponse<TeamDashboardView> dashboard() {
        return ApiResponse.ok(teamDashboardService.dashboard());
    }
}

package com.yunhefc.query.controller;

import com.yunhefc.common.api.ApiResponse;
import com.yunhefc.query.application.CooperationApplicationService;
import com.yunhefc.query.dto.CooperationDtos.CooperationView;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 相互配合（助攻）统计（05 §3.24 COOP-01）：公开只读，免登录。
 */
@RestController
@RequestMapping("/api/v1/c/team/cooperation")
@RequiredArgsConstructor
public class CooperationController {

    private final CooperationApplicationService cooperationService;

    @GetMapping
    public ApiResponse<CooperationView> cooperation() {
        return ApiResponse.ok(cooperationService.cooperation());
    }
}

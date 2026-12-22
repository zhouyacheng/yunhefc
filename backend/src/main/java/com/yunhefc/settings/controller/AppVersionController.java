package com.yunhefc.settings.controller;

import com.yunhefc.common.api.ApiResponse;
import com.yunhefc.settings.application.AppVersionQueryService;
import com.yunhefc.settings.dto.SettingsDtos.AppVersionResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * C 端公开读取小程序最低可用版本（SET-04）：免登录，空字符串表示不限制（05 §3.12）。
 */
@RestController
@RequestMapping("/api/v1/c/app")
@RequiredArgsConstructor
public class AppVersionController {

    private final AppVersionQueryService appVersionQueryService;

    @GetMapping("/version")
    public ApiResponse<AppVersionResponse> version() {
        return ApiResponse.ok(new AppVersionResponse(appVersionQueryService.minVersion()));
    }
}

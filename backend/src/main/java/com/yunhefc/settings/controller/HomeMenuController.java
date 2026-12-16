package com.yunhefc.settings.controller;

import com.yunhefc.common.api.ApiResponse;
import com.yunhefc.settings.application.HomeMenuQueryService;
import com.yunhefc.settings.dto.SettingsDtos.HomeMenusResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * C 端公开首页菜单显隐（SET-03）：免登录，返回当前球队 8 个首页入口开关（05 §3.12）。
 */
@RestController
@RequestMapping("/api/v1/c/home")
@RequiredArgsConstructor
public class HomeMenuController {

    private final HomeMenuQueryService homeMenuQueryService;

    @GetMapping("/menus")
    public ApiResponse<HomeMenusResponse> menus() {
        return ApiResponse.ok(new HomeMenusResponse(homeMenuQueryService.current()));
    }
}

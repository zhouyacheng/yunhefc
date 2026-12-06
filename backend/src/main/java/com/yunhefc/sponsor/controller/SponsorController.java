package com.yunhefc.sponsor.controller;

import com.yunhefc.common.api.ApiResponse;
import com.yunhefc.sponsor.application.SponsorQueryService;
import com.yunhefc.sponsor.dto.SponsorDtos.SponsorPublicList;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * C 端公开赞助墙（SPA-01）：免登录，仅返回非空等级分组（05 §3.20）。
 */
@RestController
@RequestMapping("/api/v1/c/sponsors")
@RequiredArgsConstructor
public class SponsorController {

    private final SponsorQueryService queryService;

    @GetMapping
    public ApiResponse<SponsorPublicList> list() {
        return ApiResponse.ok(queryService.publicGroups());
    }
}

package com.yunhefc.auth.controller;

import com.yunhefc.auth.application.AccountLifecycleApplicationService;
import com.yunhefc.common.api.ApiResponse;
import com.yunhefc.common.idempotency.Idempotent;
import com.yunhefc.player.dto.PlayerDtos.PlayerAdminView;
import com.yunhefc.player.dto.PlayerDtos.PlayerConvertRequest;
import com.yunhefc.player.dto.PlayerDtos.PlayerCreateRequest;
import com.yunhefc.player.dto.PlayerDtos.PlayerDemoteRequest;
import com.yunhefc.player.dto.PlayerDtos.PlayerDisableRequest;
import com.yunhefc.player.dto.PlayerDtos.PlayerRestoreRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * M02 球员页的账号生命周期动作；编排由 auth 应用服务承担（Auth → Player）。
 */
@RestController
@RequestMapping("/api/v1/b/players")
@RequiredArgsConstructor
public class PlayerAccountAdminController {

    private final AccountLifecycleApplicationService accountLifecycleService;

    @PostMapping
    @PreAuthorize("hasAuthority('player:edit:any')")
    @Idempotent("PLR-11")
    public ApiResponse<PlayerAdminView> create(@Valid @RequestBody PlayerCreateRequest request) {
        return ApiResponse.ok(accountLifecycleService.create(request));
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('user:approve:any')")
    @Idempotent("PLR-07")
    public ApiResponse<PlayerAdminView> approve(@PathVariable Long id) {
        return ApiResponse.ok(accountLifecycleService.approve(id));
    }

    @PostMapping("/{id}/convert")
    @PreAuthorize("hasAuthority('player:edit:any')")
    @Idempotent("PLR-08")
    public ApiResponse<PlayerAdminView> convert(@PathVariable Long id,
                                                @Valid @RequestBody PlayerConvertRequest request) {
        return ApiResponse.ok(accountLifecycleService.convert(id, request.jersey()));
    }

    @PostMapping("/{id}/demote")
    @PreAuthorize("hasAuthority('player:edit:any')")
    @Idempotent("PLR-13")
    public ApiResponse<PlayerAdminView> demote(@PathVariable Long id,
                                               @Valid @RequestBody PlayerDemoteRequest request) {
        return ApiResponse.ok(accountLifecycleService.demote(id, request.reason()));
    }

    @PostMapping("/{id}/disable")
    @PreAuthorize("hasAuthority('player:edit:any')")
    @Idempotent("PLR-09")
    public ApiResponse<PlayerAdminView> disable(@PathVariable Long id,
                                                @Valid @RequestBody PlayerDisableRequest request) {
        return ApiResponse.ok(accountLifecycleService.disable(id, request.reason()));
    }

    @PostMapping("/{id}/restore")
    @PreAuthorize("hasAuthority('player:edit:any')")
    @Idempotent("PLR-12")
    public ApiResponse<PlayerAdminView> restore(@PathVariable Long id,
                                                @Valid @RequestBody PlayerRestoreRequest request) {
        return ApiResponse.ok(accountLifecycleService.restore(id, request));
    }
}

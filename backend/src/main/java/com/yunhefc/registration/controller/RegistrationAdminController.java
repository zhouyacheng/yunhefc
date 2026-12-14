package com.yunhefc.registration.controller;

import com.yunhefc.common.api.ApiResponse;
import com.yunhefc.common.idempotency.Idempotent;
import com.yunhefc.registration.application.RegistrationAdminApplicationService;
import com.yunhefc.registration.dto.RegistrationDtos.RegistrationCreateRequest;
import com.yunhefc.registration.dto.RegistrationDtos.RegistrationResponse;
import com.yunhefc.registration.dto.RegistrationDtos.RemovalResult;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/b")
@RequiredArgsConstructor
public class RegistrationAdminController {

    private final RegistrationAdminApplicationService registrationAdminApplicationService;

    @DeleteMapping("/registrations/{id}")
    @PreAuthorize("hasAuthority('registration:remove:any')")
    @Idempotent("REG-07")
    public ApiResponse<RemovalResult> remove(@PathVariable Long id) {
        return ApiResponse.ok(registrationAdminApplicationService.remove(id));
    }

    // 复用移除权限作为管理员报名写操作门禁（05 §5.1 登记为 REG-07/08 共用）。
    @PostMapping("/matches/{matchId}/registrations")
    @PreAuthorize("hasAuthority('registration:remove:any')")
    @Idempotent("REG-08")
    public ApiResponse<RegistrationResponse> add(
            @PathVariable Long matchId,
            @Valid @RequestBody RegistrationCreateRequest request) {
        return ApiResponse.ok(new RegistrationResponse(
                registrationAdminApplicationService.add(matchId, request)));
    }
}

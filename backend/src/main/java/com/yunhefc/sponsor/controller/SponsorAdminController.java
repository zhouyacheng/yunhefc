package com.yunhefc.sponsor.controller;

import com.yunhefc.common.api.ApiResponse;
import com.yunhefc.common.idempotency.Idempotent;
import com.yunhefc.sponsor.application.SponsorAdminApplicationService;
import com.yunhefc.sponsor.application.SponsorQueryService;
import com.yunhefc.sponsor.dto.SponsorDtos.SponsorAdminList;
import com.yunhefc.sponsor.dto.SponsorDtos.SponsorAdminSummary;
import com.yunhefc.sponsor.dto.SponsorDtos.SponsorCreateRequest;
import com.yunhefc.sponsor.dto.SponsorDtos.SponsorDeleteResult;
import com.yunhefc.sponsor.dto.SponsorDtos.SponsorImageView;
import com.yunhefc.sponsor.dto.SponsorDtos.SponsorMoveRequest;
import com.yunhefc.sponsor.dto.SponsorDtos.SponsorUpdateRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * B 端赞助管理（SPA-02~07）：分区准入与全部写接口走 sponsor:manage:any，不硬编码 ADMIN（05 §5.1）。
 */
@RestController
@RequestMapping("/api/v1/b/sponsors")
@RequiredArgsConstructor
public class SponsorAdminController {

    private final SponsorAdminApplicationService adminService;
    private final SponsorQueryService queryService;

    @GetMapping
    @PreAuthorize("hasAuthority(T(com.yunhefc.common.security.SponsorPermissions).MANAGE_ANY)")
    public ApiResponse<SponsorAdminList> list() {
        return ApiResponse.ok(queryService.adminList());
    }

    @PostMapping
    @PreAuthorize("hasAuthority(T(com.yunhefc.common.security.SponsorPermissions).MANAGE_ANY)")
    @Idempotent("SPA-03")
    public ApiResponse<SponsorAdminSummary> create(@Valid @RequestBody SponsorCreateRequest request) {
        return ApiResponse.ok(adminService.create(request));
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasAuthority(T(com.yunhefc.common.security.SponsorPermissions).MANAGE_ANY)")
    @Idempotent("SPA-04")
    public ApiResponse<SponsorAdminSummary> update(@PathVariable Long id,
                                                   @Valid @RequestBody SponsorUpdateRequest request) {
        return ApiResponse.ok(adminService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority(T(com.yunhefc.common.security.SponsorPermissions).MANAGE_ANY)")
    @Idempotent("SPA-05")
    public ApiResponse<SponsorDeleteResult> delete(@PathVariable Long id) {
        return ApiResponse.ok(adminService.delete(id));
    }

    /** SPA-06 multipart 上传：不用 Idempotency-Key（05 §2.6，前端防重）。 */
    @PostMapping(path = "/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority(T(com.yunhefc.common.security.SponsorPermissions).MANAGE_ANY)")
    public ApiResponse<SponsorImageView> uploadImage(@RequestPart("file") MultipartFile file) {
        return ApiResponse.ok(adminService.uploadImage(file));
    }

    @PatchMapping("/{id}/move")
    @PreAuthorize("hasAuthority(T(com.yunhefc.common.security.SponsorPermissions).MANAGE_ANY)")
    @Idempotent("SPA-07")
    public ApiResponse<SponsorAdminSummary> move(@PathVariable Long id,
                                                 @Valid @RequestBody SponsorMoveRequest request) {
        return ApiResponse.ok(adminService.move(id, request));
    }
}

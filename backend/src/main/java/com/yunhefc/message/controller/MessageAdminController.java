package com.yunhefc.message.controller;

import com.yunhefc.common.api.ApiResponse;
import com.yunhefc.common.api.PageResponse;
import com.yunhefc.common.idempotency.Idempotent;
import com.yunhefc.message.application.MessageAdminApplicationService;
import com.yunhefc.message.application.MessageQueryService;
import com.yunhefc.message.dto.MessageDtos.MessageAdminSummary;
import com.yunhefc.message.dto.MessageDtos.MessageCreateRequest;
import com.yunhefc.message.dto.MessageDtos.MessageDeleteResult;
import com.yunhefc.message.dto.MessageDtos.MessageUpdateRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * B 端公共消息管理（MSC-02~05）：messages 分区准入，全部写接口走 message:manage:any。
 */
@RestController
@RequestMapping("/api/v1/b/messages")
@RequiredArgsConstructor
public class MessageAdminController {

    private final MessageAdminApplicationService adminService;
    private final MessageQueryService queryService;

    @GetMapping
    @PreAuthorize("hasAuthority(T(com.yunhefc.common.security.MessagePermissions).MANAGE_ANY)")
    public ApiResponse<PageResponse<MessageAdminSummary>> list(
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long pageSize) {
        return ApiResponse.ok(queryService.adminPage(status, keyword, page, pageSize));
    }

    @PostMapping
    @PreAuthorize("hasAuthority(T(com.yunhefc.common.security.MessagePermissions).MANAGE_ANY)")
    @Idempotent("MSC-03")
    public ApiResponse<MessageAdminSummary> create(@Valid @RequestBody MessageCreateRequest request) {
        return ApiResponse.ok(adminService.create(request));
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasAuthority(T(com.yunhefc.common.security.MessagePermissions).MANAGE_ANY)")
    @Idempotent("MSC-04")
    public ApiResponse<MessageAdminSummary> update(@PathVariable Long id,
                                                   @Valid @RequestBody MessageUpdateRequest request) {
        return ApiResponse.ok(adminService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority(T(com.yunhefc.common.security.MessagePermissions).MANAGE_ANY)")
    @Idempotent("MSC-05")
    public ApiResponse<MessageDeleteResult> delete(@PathVariable Long id) {
        return ApiResponse.ok(adminService.delete(id));
    }
}

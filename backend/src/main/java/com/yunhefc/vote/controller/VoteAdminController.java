package com.yunhefc.vote.controller;

import com.yunhefc.common.api.ApiResponse;
import com.yunhefc.common.api.PageResponse;
import com.yunhefc.common.idempotency.Idempotent;
import com.yunhefc.vote.application.VoteAdminApplicationService;
import com.yunhefc.vote.application.VoteQueryService;
import com.yunhefc.vote.dto.VoteDtos.VoteAdminSummary;
import com.yunhefc.vote.dto.VoteDtos.VoteBallotRow;
import com.yunhefc.vote.dto.VoteDtos.VoteCancelRequest;
import com.yunhefc.vote.dto.VoteDtos.VoteCreateRequest;
import com.yunhefc.vote.dto.VoteDtos.VoteDeadlineRequest;
import com.yunhefc.vote.dto.VoteDtos.VoteDeleteRequest;
import com.yunhefc.vote.dto.VoteDtos.VoteDeleteResult;
import com.yunhefc.vote.dto.VoteDtos.VoteDetail;
import com.yunhefc.vote.dto.VoteDtos.VoteImageView;
import com.yunhefc.vote.dto.VoteDtos.VoteTextUpdateRequest;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * B 端投票管理（VOT-05~12）：只读列表走 vote:view:any，发起/文字修正/选项图走 vote:create:any，
 * 改截止/取消/删除/实名明细走 vote:manage:any；不硬编码 ADMIN（05 §5.1）。
 */
@RestController
@RequestMapping("/api/v1/b/votes")
@RequiredArgsConstructor
public class VoteAdminController {

    private final VoteAdminApplicationService adminService;
    private final VoteQueryService queryService;

    @GetMapping
    @PreAuthorize("hasAuthority('vote:view:any')")
    public ApiResponse<PageResponse<VoteAdminSummary>> list(
            @RequestParam(required = false) Integer status,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long pageSize) {
        return ApiResponse.ok(queryService.adminList(status, page, pageSize));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('vote:create:any')")
    @Idempotent("VOT-06")
    public ApiResponse<VoteDetail> create(@Valid @RequestBody VoteCreateRequest request) {
        return ApiResponse.ok(adminService.create(request));
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasAuthority('vote:create:any')")
    @Idempotent("VOT-07")
    public ApiResponse<VoteDetail> updateText(@PathVariable Long id,
                                              @Valid @RequestBody VoteTextUpdateRequest request) {
        return ApiResponse.ok(adminService.updateText(id, request));
    }

    @PatchMapping("/{id}/deadline")
    @PreAuthorize("hasAuthority('vote:manage:any')")
    @Idempotent("VOT-08")
    public ApiResponse<VoteDetail> updateDeadline(@PathVariable Long id,
                                                  @Valid @RequestBody VoteDeadlineRequest request) {
        return ApiResponse.ok(adminService.updateDeadline(id, request));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('vote:manage:any')")
    @Idempotent("VOT-09")
    public ApiResponse<VoteDetail> cancel(@PathVariable Long id,
                                          @Valid @RequestBody VoteCancelRequest request) {
        return ApiResponse.ok(adminService.cancel(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('vote:manage:any')")
    @Idempotent("VOT-10")
    public ApiResponse<VoteDeleteResult> delete(@PathVariable Long id,
                                                @Valid @RequestBody VoteDeleteRequest request) {
        return ApiResponse.ok(adminService.delete(id, request));
    }

    @GetMapping("/{id}/ballots")
    @PreAuthorize("hasAuthority('vote:manage:any')")
    public ApiResponse<PageResponse<VoteBallotRow>> ballots(
            @PathVariable Long id,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long pageSize) {
        return ApiResponse.ok(queryService.ballots(id, page, pageSize));
    }

    /** VOT-12 multipart 上传：不用 Idempotency-Key（05 §2.6，前端防重）。 */
    @PostMapping(path = "/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('vote:create:any')")
    public ApiResponse<VoteImageView> uploadImage(@RequestPart("file") MultipartFile file) {
        return ApiResponse.ok(adminService.uploadImage(file));
    }
}

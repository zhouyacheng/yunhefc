package com.yunhefc.vote.controller;

import com.yunhefc.common.api.ApiResponse;
import com.yunhefc.common.api.PageResponse;
import com.yunhefc.vote.application.VoteBallotApplicationService;
import com.yunhefc.vote.application.VoteQueryService;
import com.yunhefc.vote.dto.VoteDtos.BallotRequest;
import com.yunhefc.vote.dto.VoteDtos.BallotWithdrawResult;
import com.yunhefc.vote.dto.VoteDtos.VoteDetail;
import com.yunhefc.vote.dto.VoteDtos.VoteListQuery;
import com.yunhefc.vote.dto.VoteDtos.VoteSummary;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * C 端投票（VOT-01~04）：vote:view:any；未登录 401，待审核/外挂 403（无权限码）。
 */
@RestController
@RequestMapping("/api/v1/c/votes")
@RequiredArgsConstructor
public class VoteController {

    private final VoteQueryService queryService;
    private final VoteBallotApplicationService ballotService;

    @GetMapping
    @PreAuthorize("hasAuthority('vote:view:any')")
    public ApiResponse<PageResponse<VoteSummary>> list(
            @RequestParam(defaultValue = "0") Integer scope,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String month,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long pageSize) {
        return ApiResponse.ok(queryService.list(
                new VoteListQuery(scope, status, month, startDate, endDate), page, pageSize));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('vote:view:any')")
    public ApiResponse<VoteDetail> detail(@PathVariable Long id) {
        return ApiResponse.ok(queryService.detail(id));
    }

    /** VOT-03 投票/改票：目标状态幂等，不用 Idempotency-Key（05 §2.6）。 */
    @PutMapping("/{id}/ballot")
    @PreAuthorize("hasAuthority('vote:view:any')")
    public ApiResponse<VoteDetail> ballot(@PathVariable Long id,
                                          @Valid @RequestBody BallotRequest request) {
        return ApiResponse.ok(ballotService.ballot(id, request));
    }

    @DeleteMapping("/{id}/ballot")
    @PreAuthorize("hasAuthority('vote:view:any')")
    public ApiResponse<BallotWithdrawResult> withdraw(@PathVariable Long id) {
        return ApiResponse.ok(ballotService.withdraw(id));
    }
}

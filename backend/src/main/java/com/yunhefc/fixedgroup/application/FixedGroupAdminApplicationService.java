package com.yunhefc.fixedgroup.application;

import com.yunhefc.fixedgroup.domain.FixedGroupAssignment;
import com.yunhefc.fixedgroup.dto.FixedGroupDtos.FixedGroupAdjustRequest;
import com.yunhefc.fixedgroup.dto.FixedGroupDtos.FixedGroupCycleDetailView;
import com.yunhefc.fixedgroup.dto.FixedGroupDtos.FixedGroupGenerateRequest;
import com.yunhefc.fixedgroup.dto.FixedGroupDtos.FixedGroupGroupAssignment;
import com.yunhefc.fixedgroup.dto.FixedGroupDtos.FixedGroupSwapRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 季度固定小组写接口（FGR-04~07）：把请求映射成领域入参，响应复用读侧映射。
 */
@Service
@RequiredArgsConstructor
public class FixedGroupAdminApplicationService {

    private final FixedGroupApplicationService applicationService;
    private final FixedGroupQueryService queryService;

    @Transactional
    public FixedGroupCycleDetailView generate(FixedGroupGenerateRequest request) {
        String quarter = request == null ? null : request.quarter();
        Boolean confirm = request == null ? null : request.confirm();
        return queryService.toDetailView(applicationService.generate(quarter, confirm));
    }

    @Transactional
    public FixedGroupCycleDetailView adjust(Long cycleId, FixedGroupAdjustRequest request) {
        List<FixedGroupAssignment> groups = request.groups().stream()
                .map(FixedGroupAdminApplicationService::assignment)
                .toList();
        return queryService.toDetailView(applicationService.adjust(
                cycleId, groups, request.pool(), request.expectedFingerprint()));
    }

    @Transactional
    public FixedGroupCycleDetailView publish(Long cycleId) {
        return queryService.toDetailView(applicationService.publish(cycleId));
    }

    @Transactional
    public FixedGroupCycleDetailView swap(Long cycleId, FixedGroupSwapRequest request) {
        return queryService.toDetailView(applicationService.swap(
                cycleId, request.outGroupNo(), request.outPlayerId(),
                request.inGroupNo(), request.inPlayerId()));
    }

    private static FixedGroupAssignment assignment(FixedGroupGroupAssignment group) {
        return new FixedGroupAssignment(group.groupNo(), group.playerIds());
    }
}

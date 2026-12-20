package com.yunhefc.sponsor.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.common.security.CurrentUser;
import com.yunhefc.contracts.player.PlayerReadPort;
import com.yunhefc.contracts.security.AuthPrincipal;
import com.yunhefc.contracts.team.TeamReadPort;
import com.yunhefc.infra.storage.ImageUrlSigner;
import com.yunhefc.sponsor.domain.Sponsor;
import com.yunhefc.sponsor.domain.SponsorTier;
import com.yunhefc.sponsor.dto.SponsorDtos.SponsorAdminList;
import com.yunhefc.sponsor.dto.SponsorDtos.SponsorAdminSummary;
import com.yunhefc.sponsor.dto.SponsorDtos.SponsorPublic;
import com.yunhefc.sponsor.dto.SponsorDtos.SponsorPublicList;
import com.yunhefc.sponsor.dto.SponsorDtos.SponsorTierGroup;
import com.yunhefc.sponsor.infrastructure.SponsorMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 赞助读侧（SPA-01/02）：公开列表按等级分组、只返回非空分组；管理列表全量平铺（05 §3.20）。
 */
@Service
@RequiredArgsConstructor
public class SponsorQueryService {

    private final SponsorMapper sponsorMapper;
    private final ImageUrlSigner imageUrlSigner;
    private final TeamReadPort teamReadPort;
    private final PlayerReadPort playerReadPort;

    @Transactional(readOnly = true)
    public SponsorPublicList publicGroups() {
        List<Sponsor> sponsors = listByTeam(teamReadPort.currentTeamId());
        List<SponsorTierGroup> groups = new ArrayList<>();
        for (SponsorTier tier : SponsorTier.values()) {
            List<SponsorPublic> items = sponsors.stream()
                    .filter(sponsor -> sponsor.getTier() == tier)
                    .map(this::toPublic)
                    .toList();
            if (!items.isEmpty()) {
                groups.add(new SponsorTierGroup(tier.code(), tier.label(), items));
            }
        }
        return new SponsorPublicList(groups);
    }

    @Transactional(readOnly = true)
    public SponsorAdminList adminList() {
        AuthPrincipal principal = CurrentUser.principal();
        List<Sponsor> sponsors = listByTeam(principal.teamId());
        Map<Long, String> creatorNames = playerReadPort.findNamesByUserIds(principal.teamId(),
                sponsors.stream().map(Sponsor::getCreatedBy).toList());
        List<SponsorAdminSummary> items = sponsors.stream()
                .map(sponsor -> toAdmin(sponsor, creatorNames.get(sponsor.getCreatedBy())))
                .toList();
        return new SponsorAdminList(items);
    }

    @Transactional(readOnly = true)
    public SponsorAdminSummary adminSummary(Long sponsorId) {
        AuthPrincipal principal = CurrentUser.principal();
        Sponsor sponsor = require(principal.teamId(), sponsorId);
        return toAdmin(sponsor,
                playerReadPort.findNameByUserId(principal.teamId(), sponsor.getCreatedBy()).orElse(null));
    }

    private List<Sponsor> listByTeam(Long teamId) {
        return sponsorMapper.selectList(new LambdaQueryWrapper<Sponsor>()
                .eq(Sponsor::getTeamId, teamId)
                .orderByAsc(Sponsor::getTier, Sponsor::getSortOrder, Sponsor::getId));
    }

    private Sponsor require(Long teamId, Long sponsorId) {
        Sponsor sponsor = sponsorMapper.selectOne(new LambdaQueryWrapper<Sponsor>()
                .eq(Sponsor::getId, sponsorId)
                .eq(Sponsor::getTeamId, teamId));
        if (sponsor == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "赞助商不存在");
        }
        return sponsor;
    }

    private SponsorPublic toPublic(Sponsor sponsor) {
        return new SponsorPublic(
                sponsor.getId(),
                sponsor.getName(),
                sponsor.getTier().code(),
                sponsor.getTier().label(),
                imageUrlSigner.signLongLived(sponsor.getLogoObjectKey()),
                sponsor.getDescription());
    }

    private SponsorAdminSummary toAdmin(Sponsor sponsor, String createdByName) {
        return new SponsorAdminSummary(
                sponsor.getId(),
                sponsor.getName(),
                sponsor.getTier().code(),
                sponsor.getTier().label(),
                imageUrlSigner.signLongLived(sponsor.getLogoObjectKey()),
                sponsor.getDescription(),
                sponsor.getSortOrder(),
                sponsor.getCreatedBy(),
                createdByName,
                sponsor.getCreatedAt(),
                sponsor.getUpdatedAt());
    }
}

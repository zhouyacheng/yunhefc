package com.yunhefc.sponsor.application;

import com.yunhefc.audit.application.AuditRecorder;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.common.security.CurrentUser;
import com.yunhefc.contracts.security.AuthPrincipal;
import com.yunhefc.infra.storage.ImagePolicy;
import com.yunhefc.infra.storage.ImageStore;
import com.yunhefc.infra.storage.ObjectRemoval;
import com.yunhefc.infra.storage.OssGateway;
import com.yunhefc.infra.storage.StoredImage;
import com.yunhefc.sponsor.domain.Sponsor;
import com.yunhefc.sponsor.domain.SponsorRules;
import com.yunhefc.sponsor.domain.SponsorTier;
import com.yunhefc.sponsor.dto.SponsorDtos.SponsorAdminSummary;
import com.yunhefc.sponsor.dto.SponsorDtos.SponsorCreateRequest;
import com.yunhefc.sponsor.dto.SponsorDtos.SponsorDeleteResult;
import com.yunhefc.sponsor.dto.SponsorDtos.SponsorImageView;
import com.yunhefc.sponsor.dto.SponsorDtos.SponsorMoveRequest;
import com.yunhefc.sponsor.dto.SponsorDtos.SponsorUpdateRequest;
import com.yunhefc.sponsor.infrastructure.SponsorMapper;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * B 端赞助维护（SPA-03~07）：名称/等级/简介/Logo、组内上移下移；写审计、不发通知（05 §3.20、P-187）。
 * 远程 OSS 校验在事务外完成，事务内只做「锁行 → 校验绑定 → 落库 → 审计」。
 */
@Service
@RequiredArgsConstructor
public class SponsorAdminApplicationService {

    private static final Logger log = LoggerFactory.getLogger(SponsorAdminApplicationService.class);
    static final ImagePolicy LOGO_POLICY =
            new ImagePolicy("sponsor", SponsorRules.LOGO_MAX_BYTES, "Logo 不能超过 5MB");

    private final SponsorMapper sponsorMapper;
    private final SponsorQueryService queryService;
    private final ImageStore imageStore;
    private final OssGateway ossGateway;
    private final ObjectRemoval objectRemoval;
    private final AuditRecorder auditRecorder;
    private final TransactionTemplate transactionTemplate;

    public SponsorAdminSummary create(SponsorCreateRequest request) {
        AuthPrincipal principal = CurrentUser.principal();
        String name = SponsorRules.requireName(request.name());
        SponsorTier tier = SponsorRules.requireTier(request.tier());
        String description = SponsorRules.normalizeDescription(request.description());
        String logoKey = requireOwnedLogo(request.logoObjectKey(), principal.userId());

        Long sponsorId = transactionTemplate.execute(status -> {
            requireLogoUnbound(principal.teamId(), logoKey, 0L);
            sponsorMapper.selectTierForUpdate(principal.teamId(), tier.code());
            Sponsor sponsor = new Sponsor();
            sponsor.setTeamId(principal.teamId());
            sponsor.setName(name);
            sponsor.setTier(tier);
            sponsor.setLogoObjectKey(logoKey);
            sponsor.setDescription(description);
            sponsor.setSortOrder(sponsorMapper.nextSortOrder(principal.teamId(), tier.code()));
            sponsor.setCreatedBy(principal.userId());
            sponsor.setUpdatedBy(principal.userId());
            sponsorMapper.insert(sponsor);
            auditRecorder.recordCurrent("SPONSOR_CREATE", "SPONSOR", sponsor.getId(),
                    null, SponsorAuditSnapshot.of(sponsor));
            return sponsor.getId();
        });
        log.info("sponsor created, sponsorId={}, teamId={}, tier={}", sponsorId, principal.teamId(), tier.code());
        return queryService.adminSummary(sponsorId);
    }

    public SponsorAdminSummary update(Long sponsorId, SponsorUpdateRequest request) {
        request.rejectUnknownFields();
        if (!request.hasName() && !request.hasTier() && !request.hasDescription()
                && !request.hasLogoObjectKey()) {
            throw SponsorRules.validationError("body", "没有可修改的字段");
        }
        AuthPrincipal principal = CurrentUser.principal();
        String newLogoKey = request.hasLogoObjectKey()
                ? requireOwnedLogo(request.getLogoObjectKey(), principal.userId()) : null;

        String oldLogoKey = transactionTemplate.execute(status -> {
            Sponsor sponsor = requireForUpdate(principal.teamId(), sponsorId);
            Map<String, Object> before = SponsorAuditSnapshot.of(sponsor);

            if (request.hasName()) {
                sponsor.setName(SponsorRules.requireName(request.getName()));
            }
            if (request.hasDescription()) {
                sponsor.setDescription(SponsorRules.normalizeDescription(request.getDescription()));
            }
            if (request.hasTier()) {
                SponsorTier tier = SponsorRules.requireTier(request.getTier());
                if (tier != sponsor.getTier()) {
                    sponsorMapper.selectTierForUpdate(principal.teamId(), tier.code());
                    sponsor.setTier(tier);
                    sponsor.setSortOrder(sponsorMapper.nextSortOrder(principal.teamId(), tier.code()));
                }
            }
            String previousLogo = sponsor.getLogoObjectKey();
            if (request.hasLogoObjectKey() && !newLogoKey.equals(previousLogo)) {
                requireLogoUnbound(principal.teamId(), newLogoKey, sponsorId);
                sponsor.setLogoObjectKey(newLogoKey);
            }
            sponsor.setUpdatedBy(principal.userId());
            sponsorMapper.updateById(sponsor);
            auditRecorder.recordCurrent("SPONSOR_UPDATE", "SPONSOR", sponsorId,
                    before, SponsorAuditSnapshot.of(sponsor));
            return request.hasLogoObjectKey() && !newLogoKey.equals(previousLogo) ? previousLogo : null;
        });
        if (oldLogoKey != null) {
            objectRemoval.deleteAfterCommit(List.of(oldLogoKey));
        }
        return queryService.adminSummary(sponsorId);
    }

    public SponsorDeleteResult delete(Long sponsorId) {
        AuthPrincipal principal = CurrentUser.principal();
        String logoKey = transactionTemplate.execute(status -> {
            Sponsor sponsor = requireForUpdate(principal.teamId(), sponsorId);
            sponsor.setUpdatedBy(principal.userId());
            sponsorMapper.updateById(sponsor);
            sponsorMapper.deleteById(sponsor.getId());
            auditRecorder.recordCurrent("SPONSOR_DELETE", "SPONSOR", sponsorId,
                    SponsorAuditSnapshot.of(sponsor), SponsorAuditSnapshot.deleted(sponsor));
            return sponsor.getLogoObjectKey();
        });
        if (logoKey != null) {
            objectRemoval.deleteAfterCommit(List.of(logoKey));
        }
        return new SponsorDeleteResult(true);
    }

    @Transactional
    public SponsorAdminSummary move(Long sponsorId, SponsorMoveRequest request) {
        String direction = SponsorRules.requireDirection(request.direction());
        AuthPrincipal principal = CurrentUser.principal();
        Sponsor sponsor = sponsorMapper.selectOne(com.baomidou.mybatisplus.core.toolkit.Wrappers
                .<Sponsor>lambdaQuery()
                .eq(Sponsor::getId, sponsorId)
                .eq(Sponsor::getTeamId, principal.teamId()));
        if (sponsor == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "赞助商不存在");
        }
        List<Sponsor> peers = sponsorMapper.selectTierForUpdate(
                principal.teamId(), sponsor.getTier().code());
        int index = indexOf(peers, sponsorId);
        if (index < 0) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "赞助商不存在");
        }
        int target = SponsorRules.DIRECTION_UP.equals(direction) ? index - 1 : index + 1;
        if (target < 0 || target >= peers.size()) {
            return queryService.adminSummary(sponsorId);
        }

        Sponsor moved = peers.get(index);
        Map<String, Object> before = SponsorAuditSnapshot.of(moved);
        List<Sponsor> reordered = new ArrayList<>(peers);
        reordered.remove(index);
        reordered.add(target, moved);
        for (int i = 0; i < reordered.size(); i++) {
            Sponsor item = reordered.get(i);
            if (item.getSortOrder() != i) {
                item.setSortOrder(i);
                item.setUpdatedBy(principal.userId());
                sponsorMapper.updateById(item);
            }
        }
        auditRecorder.recordCurrent("SPONSOR_MOVE", "SPONSOR", sponsorId,
                before, SponsorAuditSnapshot.of(moved));
        return queryService.adminSummary(sponsorId);
    }

    public SponsorImageView uploadImage(MultipartFile file) {
        AuthPrincipal principal = CurrentUser.principal();
        StoredImage stored = imageStore.store(file, LOGO_POLICY, principal.userId());
        return new SponsorImageView(stored.objectKey(), stored.signedUrl());
    }

    private Sponsor requireForUpdate(Long teamId, Long sponsorId) {
        Sponsor sponsor = sponsorMapper.selectByIdForUpdate(sponsorId, teamId);
        if (sponsor == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "赞助商不存在");
        }
        return sponsor;
    }

    private String requireOwnedLogo(String objectKey, long userId) {
        SponsorRules.requireLogoObjectKey(objectKey);
        if (!ImageStore.issuedTo(objectKey, LOGO_POLICY, userId)) {
            throw SponsorRules.validationError("logoObjectKey", "Logo 对象键不合法");
        }
        if (!ossGateway.exists(objectKey)) {
            throw SponsorRules.validationError("logoObjectKey", "Logo 对象不存在");
        }
        return objectKey;
    }

    private void requireLogoUnbound(Long teamId, String logoObjectKey, Long excludeId) {
        if (sponsorMapper.countBoundLogo(teamId, logoObjectKey, excludeId) > 0) {
            throw SponsorRules.validationError("logoObjectKey", "Logo 已被其他赞助商使用");
        }
    }

    private int indexOf(List<Sponsor> sponsors, Long sponsorId) {
        for (int i = 0; i < sponsors.size(); i++) {
            if (sponsors.get(i).getId().equals(sponsorId)) {
                return i;
            }
        }
        return -1;
    }
}

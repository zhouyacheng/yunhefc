package com.yunhefc.vote.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.yunhefc.common.api.PageResponse;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.common.security.CurrentUser;
import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.contracts.messaging.EventTypes;
import com.yunhefc.contracts.messaging.VoteCancelledEvent;
import com.yunhefc.contracts.messaging.VoteCreatedEvent;
import com.yunhefc.contracts.security.AuthPrincipal;
import com.yunhefc.infra.outbox.OutboxService;
import com.yunhefc.infra.storage.ImagePolicy;
import com.yunhefc.infra.storage.ImageStore;
import com.yunhefc.infra.storage.OssGateway;
import com.yunhefc.infra.storage.StoredImage;
import com.yunhefc.vote.domain.Vote;
import com.yunhefc.vote.domain.VoteOption;
import com.yunhefc.vote.domain.VoteRules;
import com.yunhefc.vote.domain.VoteSelection;
import com.yunhefc.vote.domain.VoteStatus;
import com.yunhefc.vote.dto.VoteDtos.VoteAdminSummary;
import com.yunhefc.vote.dto.VoteDtos.VoteBallotRow;
import com.yunhefc.vote.dto.VoteDtos.VoteCancelRequest;
import com.yunhefc.vote.dto.VoteDtos.VoteCreateRequest;
import com.yunhefc.vote.dto.VoteDtos.VoteDeadlineRequest;
import com.yunhefc.vote.dto.VoteDtos.VoteDeleteRequest;
import com.yunhefc.vote.dto.VoteDtos.VoteDeleteResult;
import com.yunhefc.vote.dto.VoteDtos.VoteDetail;
import com.yunhefc.vote.dto.VoteDtos.VoteImageView;
import com.yunhefc.vote.dto.VoteDtos.VoteOptionInput;
import com.yunhefc.vote.dto.VoteDtos.VoteOptionLabel;
import com.yunhefc.vote.dto.VoteDtos.VoteTextUpdateRequest;
import com.yunhefc.vote.infrastructure.VoteMapper;
import com.yunhefc.vote.infrastructure.VoteObjectDeletion;
import com.yunhefc.vote.infrastructure.VoteOptionMapper;
import com.yunhefc.vote.infrastructure.VoteSelectionMapper;
import com.yunhefc.audit.application.AuditRecorder;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * B 端投票（VOT-05~12）：创建即进行中并广播通知 15；终态写一律 40921；
 * 编辑/改截止/取消/删除走 version 乐观锁 40901（05 §3.19、P-175）。
 */
@Service
@RequiredArgsConstructor
public class VoteAdminApplicationService {

    private static final Logger log = LoggerFactory.getLogger(VoteAdminApplicationService.class);
    private static final ImagePolicy VOTE_IMAGE_POLICY =
            new ImagePolicy("vote", 5_242_880L, "选项图不能超过 5MB");

    private final VoteMapper voteMapper;
    private final VoteOptionMapper optionMapper;
    private final VoteSelectionMapper selectionMapper;
    private final VoteQueryService queryService;
    private final VoteObjectDeletion objectDeletion;
    private final AuditRecorder auditRecorder;
    private final OutboxService outboxService;
    private final ImageStore imageStore;
    private final OssGateway ossGateway;

    @Transactional(readOnly = true)
    public PageResponse<VoteAdminSummary> list(Integer status, long page, long pageSize) {
        return queryService.adminList(status, page, pageSize);
    }

    @Transactional(readOnly = true)
    public PageResponse<VoteBallotRow> ballots(Long voteId, long page, long pageSize) {
        return queryService.ballots(voteId, page, pageSize);
    }

    @Transactional
    public VoteDetail create(VoteCreateRequest request) {
        AuthPrincipal principal = CurrentUser.principal();
        LocalDateTime now = ShanghaiTime.now();
        String title = VoteRules.requireTitle(request.title());
        String description = VoteRules.normalizeDescription(request.description());
        VoteRules.requireDeadlineFuture(request.deadlineAt(), now);
        List<VoteOptionInput> inputs = request.options();
        VoteRules.requireOptionCount(inputs.size());

        Vote vote = new Vote();
        vote.setTeamId(principal.teamId());
        vote.setTitle(title);
        vote.setDescription(description);
        vote.setMaxChoices(VoteRules.requireMaxChoices(request.maxChoices(), inputs.size()));
        vote.setDeadlineAt(request.deadlineAt());
        vote.setStatus(VoteStatus.ONGOING);
        vote.setVersion(0);
        vote.setCreatedBy(principal.userId());
        voteMapper.insert(vote);

        List<VoteOption> options = new ArrayList<>(inputs.size());
        for (int i = 0; i < inputs.size(); i++) {
            requireImageBinding(inputs.get(i).imageObjectKey(), principal.userId());
            VoteOption option = new VoteOption();
            option.setVoteId(vote.getId());
            option.setLabel(VoteRules.requireOptionLabel(inputs.get(i).label()));
            option.setImageObjectKey(inputs.get(i).imageObjectKey());
            option.setSortNo(i);
            optionMapper.insert(option);
            options.add(option);
        }

        auditRecorder.recordCurrent("VOTE_CREATE", "VOTE", vote.getId(),
                null, VoteAuditSnapshot.of(vote, options));
        outboxService.append(vote.getTeamId(), "VOTE", vote.getId(),
                EventTypes.VOTE_CREATED,
                new VoteCreatedEvent(vote.getId(), vote.getTitle(), vote.getDeadlineAt()));
        log.info("vote created, voteId={}, teamId={}, options={}",
                vote.getId(), vote.getTeamId(), options.size());
        return queryService.detailOf(voteMapper.selectById(vote.getId()));
    }

    @Transactional
    public VoteDetail updateText(Long voteId, VoteTextUpdateRequest request) {
        request.rejectUnknownFields();
        AuthPrincipal principal = CurrentUser.principal();
        Vote vote = lockVote(principal.teamId(), voteId);
        VoteRules.requireOpen(vote, ShanghaiTime.now());
        requireVersion(vote, request.getVersion());

        Map<String, Object> before = VoteAuditSnapshot.of(vote, queryService.optionsByVote(voteId));
        String title = request.hasTitle() ? VoteRules.requireTitle(request.getTitle()) : vote.getTitle();
        String description = request.hasDescription()
                ? VoteRules.normalizeDescription(request.getDescription()) : vote.getDescription();
        renameOptions(voteId, request.getOptions());

        int updated = voteMapper.update(null, new LambdaUpdateWrapper<Vote>()
                .eq(Vote::getId, voteId)
                .eq(Vote::getTeamId, principal.teamId())
                .eq(Vote::getVersion, request.getVersion())
                .set(Vote::getTitle, title)
                .set(Vote::getDescription, description)
                .set(Vote::getVersion, request.getVersion() + 1));
        Vote saved = reloadAfterWrite(updated, principal.teamId(), voteId);
        auditRecorder.recordCurrent("VOTE_UPDATE", "VOTE", voteId,
                before, VoteAuditSnapshot.of(saved, queryService.optionsByVote(voteId)));
        log.info("vote text updated, voteId={}", voteId);
        return queryService.detailOf(saved);
    }

    @Transactional
    public VoteDetail updateDeadline(Long voteId, VoteDeadlineRequest request) {
        AuthPrincipal principal = CurrentUser.principal();
        Vote vote = lockVote(principal.teamId(), voteId);
        VoteRules.requireOpen(vote, ShanghaiTime.now());
        // 新值晚于当前：可提前可推后（05 VOT-08）；不合法 40001。
        VoteRules.requireDeadlineFuture(request.deadlineAt(), ShanghaiTime.now());
        requireVersion(vote, request.version());

        Map<String, Object> before = VoteAuditSnapshot.of(vote, queryService.optionsByVote(voteId));
        int updated = voteMapper.update(null, new LambdaUpdateWrapper<Vote>()
                .eq(Vote::getId, voteId)
                .eq(Vote::getTeamId, principal.teamId())
                .eq(Vote::getVersion, request.version())
                .set(Vote::getDeadlineAt, request.deadlineAt())
                .set(Vote::getVersion, request.version() + 1));
        Vote saved = reloadAfterWrite(updated, principal.teamId(), voteId);
        auditRecorder.recordCurrent("VOTE_DEADLINE", "VOTE", voteId,
                before, VoteAuditSnapshot.of(saved, queryService.optionsByVote(voteId)));
        log.info("vote deadline updated, voteId={}, to={}", voteId, request.deadlineAt());
        return queryService.detailOf(saved);
    }

    @Transactional
    public VoteDetail cancel(Long voteId, VoteCancelRequest request) {
        AuthPrincipal principal = CurrentUser.principal();
        Vote vote = lockVote(principal.teamId(), voteId);
        VoteRules.requireOpen(vote, ShanghaiTime.now());
        requireVersion(vote, request.version());

        Map<String, Object> before = VoteAuditSnapshot.of(vote, queryService.optionsByVote(voteId));
        int updated = voteMapper.update(null, new LambdaUpdateWrapper<Vote>()
                .eq(Vote::getId, voteId)
                .eq(Vote::getTeamId, principal.teamId())
                .eq(Vote::getVersion, request.version())
                .eq(Vote::getStatus, VoteStatus.ONGOING)
                .set(Vote::getStatus, VoteStatus.CANCELLED)
                .set(Vote::getVersion, request.version() + 1));
        Vote saved = reloadAfterWrite(updated, principal.teamId(), voteId);
        auditRecorder.recordCurrent("VOTE_CANCEL", "VOTE", voteId,
                before, VoteAuditSnapshot.of(saved, queryService.optionsByVote(voteId)));
        outboxService.append(saved.getTeamId(), "VOTE", voteId, EventTypes.VOTE_CANCELLED,
                new VoteCancelledEvent(voteId, saved.getTitle()));
        log.info("vote cancelled, voteId={}, teamId={}", voteId, saved.getTeamId());
        return queryService.detailOf(saved);
    }

    /** 任意状态可伪删除（含终态，05 VOT-10）；同事务级联选项与选择，选项图提交后 best-effort 删除。 */
    @Transactional
    public VoteDeleteResult delete(Long voteId, VoteDeleteRequest request) {
        AuthPrincipal principal = CurrentUser.principal();
        Vote vote = lockVote(principal.teamId(), voteId);
        requireVersion(vote, request.version());
        List<VoteOption> options = queryService.optionsByVote(voteId);

        int updated = voteMapper.update(null, new LambdaUpdateWrapper<Vote>()
                .eq(Vote::getId, voteId)
                .eq(Vote::getTeamId, principal.teamId())
                .eq(Vote::getVersion, request.version())
                .set(Vote::getIsDeleted, 1)
                .set(Vote::getVersion, request.version() + 1));
        if (updated == 0) {
            throw versionConflict(vote.getVersion());
        }
        optionMapper.delete(new LambdaQueryWrapper<VoteOption>().eq(VoteOption::getVoteId, voteId));
        selectionMapper.delete(new LambdaQueryWrapper<VoteSelection>()
                .eq(VoteSelection::getVoteId, voteId));
        objectDeletion.deleteAll(options.stream()
                .map(VoteOption::getImageObjectKey)
                .filter(Objects::nonNull)
                .toList());
        auditRecorder.recordCurrent("VOTE_DELETE", "VOTE", voteId,
                VoteAuditSnapshot.of(vote, options), VoteAuditSnapshot.deleted(vote, options));
        log.info("vote deleted, voteId={}, teamId={}, options={}", voteId, principal.teamId(), options.size());
        return new VoteDeleteResult(true);
    }

    /** VOT-12：上传后由 VOT-06/07 以 imageObjectKey 绑定；发布后不可换/补/删。 */
    public VoteImageView uploadImage(MultipartFile file) {
        AuthPrincipal principal = CurrentUser.principal();
        StoredImage stored = imageStore.store(file, VOTE_IMAGE_POLICY, principal.userId());
        return new VoteImageView(stored.objectKey(), stored.signedUrl());
    }

    /**
     * 选项按 id 全量给出、只改 label：增删/漏项 40001；imageObjectKey 不接受修改（05 VOT-07）。
     */
    private void renameOptions(Long voteId, List<VoteOptionLabel> inputs) {
        Map<Long, VoteOption> current = new LinkedHashMap<>();
        queryService.optionsByVote(voteId).forEach(option -> current.put(option.getId(), option));
        Set<Long> given = new HashSet<>();
        for (VoteOptionLabel input : inputs) {
            if (input.id() == null || !current.containsKey(input.id()) || !given.add(input.id())) {
                throw VoteRules.validationError("options", "选项须按现有 id 全量给出，不可增删或重复");
            }
        }
        if (given.size() != current.size()) {
            throw VoteRules.validationError("options", "选项须按现有 id 全量给出，不可漏项");
        }
        for (VoteOptionLabel input : inputs) {
            String label = VoteRules.requireOptionLabel(input.label());
            if (!label.equals(current.get(input.id()).getLabel())) {
                optionMapper.update(null, new LambdaUpdateWrapper<VoteOption>()
                        .eq(VoteOption::getId, input.id())
                        .eq(VoteOption::getVoteId, voteId)
                        .set(VoteOption::getLabel, label));
            }
        }
    }

    /** 对象键须为本用户经 VOT-12 上传、存在于 OSS 且未绑定任何投票的 vote/** 对象。 */
    private void requireImageBinding(String objectKey, Long userId) {
        if (objectKey == null || objectKey.isBlank()) {
            return;
        }
        VoteRules.requireImageObjectKey(objectKey, userId);
        if (!ossGateway.exists(objectKey)) {
            throw VoteRules.validationError("imageObjectKey", "选项图不存在或已失效");
        }
        if (optionMapper.selectCount(new LambdaQueryWrapper<VoteOption>()
                .eq(VoteOption::getImageObjectKey, objectKey)) > 0) {
            throw VoteRules.validationError("imageObjectKey", "选项图已绑定其他投票");
        }
    }

    private Vote lockVote(Long teamId, Long voteId) {
        Vote vote = voteMapper.selectByIdForUpdate(voteId, teamId);
        if (vote == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "投票不存在");
        }
        return vote;
    }

    private void requireVersion(Vote vote, Integer version) {
        if (version == null || !version.equals(vote.getVersion())) {
            throw versionConflict(vote.getVersion());
        }
    }

    /** 条件更新 0 行只可能是版本冲突（行已锁定），重读返回当前版本供前端刷新。 */
    private Vote reloadAfterWrite(int updated, Long teamId, Long voteId) {
        Vote current = voteMapper.selectByIdForUpdate(voteId, teamId);
        if (current == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "投票不存在");
        }
        if (updated == 0) {
            throw versionConflict(current.getVersion());
        }
        return current;
    }

    private BusinessException versionConflict(int currentVersion) {
        return new BusinessException(ErrorCode.VERSION_CONFLICT, "投票已被他人修改，请刷新后重试",
                Map.of("currentVersion", currentVersion));
    }
}

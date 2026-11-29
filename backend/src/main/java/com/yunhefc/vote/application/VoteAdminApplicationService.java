package com.yunhefc.vote.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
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
import com.yunhefc.infra.storage.ObjectRemoval;
import com.yunhefc.infra.storage.OssGateway;
import com.yunhefc.infra.storage.StoredImage;
import com.yunhefc.vote.domain.Vote;
import com.yunhefc.vote.domain.VoteOption;
import com.yunhefc.vote.domain.VoteRules;
import com.yunhefc.vote.domain.VoteSelection;
import com.yunhefc.vote.domain.VoteStatus;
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
import com.yunhefc.vote.infrastructure.VoteOptionMapper;
import com.yunhefc.vote.infrastructure.VoteSelectionMapper;
import com.yunhefc.audit.application.AuditRecorder;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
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
    private final ObjectRemoval objectRemoval;
    private final AuditRecorder auditRecorder;
    private final OutboxService outboxService;
    private final ImageStore imageStore;
    private final OssGateway ossGateway;
    private final TransactionTemplate transactionTemplate;

    /**
     * 校验（含 OSS 存在性等远程读）在事务外完成；事务内只做「批量查重 → 落库 →
     * 审计/Outbox 同事务」（java-rules §6 不在事务内做远程调用）。
     */
    public VoteDetail create(VoteCreateRequest request) {
        AuthPrincipal principal = CurrentUser.principal();
        LocalDateTime now = ShanghaiTime.now();
        String title = VoteRules.requireTitle(request.title());
        String description = VoteRules.normalizeDescription(request.description());
        VoteRules.requireDeadlineFuture(request.deadlineAt(), now);
        List<VoteOptionInput> inputs = request.options();
        VoteRules.requireOptionCount(inputs.size());
        int maxChoices = VoteRules.requireMaxChoices(request.maxChoices(), inputs.size());
        List<String> labels = inputs.stream()
                .map(input -> VoteRules.requireOptionLabel(input.label()))
                .toList();
        List<String> imageKeys = requireImageKeys(inputs, principal.userId());

        Long voteId = transactionTemplate.execute(status -> {
            requireKeysUnbound(imageKeys);
            Vote vote = new Vote();
            vote.setTeamId(principal.teamId());
            vote.setTitle(title);
            vote.setDescription(description);
            vote.setMaxChoices(maxChoices);
            vote.setDeadlineAt(request.deadlineAt());
            vote.setStatus(VoteStatus.ONGOING);
            vote.setVersion(0);
            vote.setCreatedBy(principal.userId());
            voteMapper.insert(vote);

            List<VoteOption> options = new ArrayList<>(inputs.size());
            for (int i = 0; i < inputs.size(); i++) {
                VoteOption option = new VoteOption();
                option.setVoteId(vote.getId());
                option.setLabel(labels.get(i));
                option.setImageObjectKey(blankToNull(inputs.get(i).imageObjectKey()));
                option.setSortNo(i);
                optionMapper.insert(option);
                options.add(option);
            }
            auditRecorder.recordCurrent("VOTE_CREATE", "VOTE", vote.getId(),
                    null, VoteAuditSnapshot.of(vote, options));
            outboxService.append(vote.getTeamId(), "VOTE", vote.getId(),
                    EventTypes.VOTE_CREATED,
                    new VoteCreatedEvent(vote.getId(), vote.getTitle(), vote.getDeadlineAt()));
            return vote.getId();
        });
        log.info("vote created, voteId={}, teamId={}, options={}", voteId, principal.teamId(), inputs.size());
        return queryService.detail(voteId);
    }

    @Transactional
    public VoteDetail updateText(Long voteId, VoteTextUpdateRequest request) {
        request.rejectUnknownFields();
        AuthPrincipal principal = CurrentUser.principal();
        Vote vote = lockOpenVote(principal, voteId, request.getVersion());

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
        return queryService.detailOf(saved, principal);
    }

    @Transactional
    public VoteDetail updateDeadline(Long voteId, VoteDeadlineRequest request) {
        AuthPrincipal principal = CurrentUser.principal();
        Vote vote = lockOpenVote(principal, voteId, request.version());
        // 新值晚于当前：可提前可推后（05 VOT-08）；不合法 40001。
        VoteRules.requireDeadlineFuture(request.deadlineAt(), ShanghaiTime.now());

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
        return queryService.detailOf(saved, principal);
    }

    @Transactional
    public VoteDetail cancel(Long voteId, VoteCancelRequest request) {
        AuthPrincipal principal = CurrentUser.principal();
        Vote vote = lockOpenVote(principal, voteId, request.version());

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
        return queryService.detailOf(saved, principal);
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
        objectRemoval.deleteAll(options.stream()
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

    /**
     * 事务外校验：格式/属主/OSS 存在性；同一请求内重复对象键一并拒绝
     * （04 §5.38 每选项至多 1 图——否则两选项可绑同一张图穿透「未绑定」检查）。
     */
    private List<String> requireImageKeys(List<VoteOptionInput> inputs, Long userId) {
        List<String> keys = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (VoteOptionInput input : inputs) {
            String key = blankToNull(input.imageObjectKey());
            if (key == null) {
                continue;
            }
            // VOT-06/07 绑定键：必须为本用户经 VOT-12 上传（键布局判定收在 ImageStore）。
            if (!ImageStore.issuedTo(key, VOTE_IMAGE_POLICY.prefix(), userId)) {
                throw VoteRules.validationError("imageObjectKey", "选项图对象键不合法");
            }
            if (!seen.add(key)) {
                throw VoteRules.validationError("imageObjectKey", "同一对象键不能绑定多个选项");
            }
            if (!ossGateway.exists(key)) {
                throw VoteRules.validationError("imageObjectKey", "选项图不存在或已失效");
            }
            keys.add(key);
        }
        return keys;
    }

    /** 事务内「未绑定投票」复核：单条 IN 批量查询（05 VOT-06）。 */
    private void requireKeysUnbound(List<String> keys) {
        if (keys.isEmpty()) {
            return;
        }
        if (optionMapper.selectCount(new LambdaQueryWrapper<VoteOption>()
                .in(VoteOption::getImageObjectKey, keys)) > 0) {
            throw VoteRules.validationError("imageObjectKey", "选项图已绑定其他投票");
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    /** 写前奏同形收敛：锁行 → 仅进行中（终态/过期 40921）→ 版本匹配（40901）。 */
    private Vote lockOpenVote(AuthPrincipal principal, Long voteId, Integer version) {
        Vote vote = lockVote(principal.teamId(), voteId);
        VoteRules.requireOpen(vote, ShanghaiTime.now());
        requireVersion(vote, version);
        return vote;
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

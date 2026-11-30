package com.yunhefc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.equalTo;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.infra.storage.ImageStore;
import com.yunhefc.infra.storage.InMemoryOssGateway;
import com.yunhefc.vote.application.VoteAutoCloseApplicationService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * 投票域全链路（VOT-01~12，05 §3.19、04 §8.1、需求 §6.18）：
 * 创建→投票→改票→撤票→再投→过截止 40921→自动终态→取消→删除；
 * C/B 权限矩阵、分级可见、目标状态幂等与并发同人双提交、通知 15/16 经 Outbox。
 */
class VoteIT extends ActivityITSupport {

    private static final String PASSWORD = "Passw0rd!";

    @Autowired
    private VoteAutoCloseApplicationService autoCloseService;

    @Autowired
    private InMemoryOssGateway ossGateway;

    @Test
    void fullLifecycleCastChangeWithdrawRevote() throws Exception {
        Cookie admin = bAdmin("13900006001");
        Cookie player = cPlayer("13900006002", "投票球员");

        MvcResult created = createVote(admin, voteJson("球衣配色选型", 2))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("球衣配色选型"))
                .andExpect(jsonPath("$.data.description").value("选一件作为春季队服"))
                .andExpect(jsonPath("$.data.status").value(0))
                .andExpect(jsonPath("$.data.statusLabel").value("ONGOING"))
                .andExpect(jsonPath("$.data.maxChoices").value(2))
                .andExpect(jsonPath("$.data.optionCount").value(3))
                .andExpect(jsonPath("$.data.votedCount").value(0))
                .andExpect(jsonPath("$.data.eligibleCount").value(1))
                .andExpect(jsonPath("$.data.closed").value(false))
                .andExpect(jsonPath("$.data.myChoiceOptionIds").isEmpty())
                .andExpect(jsonPath("$.data.version").value(0))
                .andExpect(jsonPath("$.data.options.length()").value(3))
                .andReturn();
        Long voteId = jsonLong(created, "$.data.id");
        List<Long> optionIds = optionsOf(created);

        // 创建即进行中：Outbox 落 VOTE_CREATED（通知 15 由处理器广播）与审计。
        assertThat(outboxCount("VOTE_CREATED", voteId)).isEqualTo(1);
        assertThat(outboxActionCount("VOTE_CREATE", voteId)).isEqualTo(1);
        // 不通知创建人：请求内不产生 notification 行（异步链路测试见 VoteNotificationIT）。

        // 列表默认 scope=0：进行中按 deadline 升序；balloted=false。
        mockMvc.perform(get("/api/v1/c/votes").cookie(player))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(voteId))
                .andExpect(jsonPath("$.data.items[0].balloted").value(false))
                .andExpect(jsonPath("$.data.items[0].ballotState").value(0))
                .andExpect(jsonPath("$.data.items[0].ballotStateLabel").value("NOT_VOTED"))
                .andExpect(jsonPath("$.data.items[0].votedCount").value(0))
                .andExpect(jsonPath("$.data.items[0].description").doesNotExist())
                .andExpect(jsonPath("$.data.items[0].options").doesNotExist());

        // B 端列表行附改文字取数源（P-177）：description 与 options 的 id/label/imageUrl，不含票数。
        mockMvc.perform(get("/api/v1/b/votes").cookie(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].description").value("选一件作为春季队服"))
                .andExpect(jsonPath("$.data.items[0].options.length()").value(3))
                .andExpect(jsonPath("$.data.items[0].options[0].id").value(optionIds.get(0)))
                .andExpect(jsonPath("$.data.items[0].options[0].label").value("甲"))
                .andExpect(jsonPath("$.data.items[0].options[0].imageUrl").doesNotExist())
                .andExpect(jsonPath("$.data.items[0].options[0].votes").doesNotExist());

        // 投票（VOT-03）：不要求 Idempotency-Key。
        mockMvc.perform(put("/api/v1/c/votes/" + voteId + "/ballot")
                        .cookie(player).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"optionIds\":[" + optionIds.get(0) + "," + optionIds.get(1) + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.votedCount").value(1))
                .andExpect(jsonPath("$.data.myChoiceOptionIds.length()").value(2))
                .andExpect(jsonPath("$.data.options[0].votes").value(1))
                // share 分母为已投人数（原型口径）：多选下各选项占比可合计超 100。
                .andExpect(jsonPath("$.data.options[0].share").value(100.0))
                .andExpect(jsonPath("$.data.options[2].votes").value(0))
                .andExpect(jsonPath("$.data.options[2].share").value(0.0));

        mockMvc.perform(get("/api/v1/c/votes").cookie(player))
                .andExpect(jsonPath("$.data.items[0].balloted").value(true))
                .andExpect(jsonPath("$.data.items[0].ballotState").value(1))
                .andExpect(jsonPath("$.data.items[0].ballotStateLabel").value("VOTED"))
                .andExpect(jsonPath("$.data.items[0].votedCount").value(1));

        // 改票：整批替换。
        mockMvc.perform(put("/api/v1/c/votes/" + voteId + "/ballot")
                        .cookie(player).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"optionIds\":[" + optionIds.get(2) + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.votedCount").value(1))
                .andExpect(jsonPath("$.data.options[0].votes").value(0))
                .andExpect(jsonPath("$.data.options[2].votes").value(1));

        // 撤票（VOT-04）：重复撤幂等。
        mockMvc.perform(delete("/api/v1/c/votes/" + voteId + "/ballot")
                        .cookie(player).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.withdrawn").value(true));
        mockMvc.perform(delete("/api/v1/c/votes/" + voteId + "/ballot")
                        .cookie(player).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.withdrawn").value(true));
        assertThat(selectionCount(voteId, 0)).isZero();
        // 已撤与未投区分（P-176 三态）。
        mockMvc.perform(get("/api/v1/c/votes").cookie(player))
                .andExpect(jsonPath("$.data.items[0].balloted").value(false))
                .andExpect(jsonPath("$.data.items[0].ballotState").value(2))
                .andExpect(jsonPath("$.data.items[0].ballotStateLabel").value("REVOKED"));

        // 再投：UK 行复用翻位；物理行 = 历史选过的选项数，改票不留额外史行。
        mockMvc.perform(put("/api/v1/c/votes/" + voteId + "/ballot")
                        .cookie(player).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"optionIds\":[" + optionIds.get(0) + "]}"))
                .andExpect(status().isOk());
        assertThat(selectionCount(voteId, 0)).isEqualTo(1); // 有效行 1（is_deleted=0）
        assertThat(selectionCount(voteId, null)).isEqualTo(3); // 恰为 3 个选项行复用

        // 取消（VOT-09）：终态只读留痕 + 通知 16。
        mockMvc.perform(post("/api/v1/b/votes/" + voteId + "/cancel")
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(2))
                .andExpect(jsonPath("$.data.statusLabel").value("CANCELLED"))
                .andExpect(jsonPath("$.data.closed").value(true))
                .andExpect(jsonPath("$.data.version").value(1));
        assertThat(outboxCount("VOTE_CANCELLED", voteId)).isEqualTo(1);
    }

    @Test
    void expiredDeadlineRejectsWritesWith40921BeforeAutoClose() throws Exception {
        Cookie player = cPlayer("13900006010", "迟到球员");
        Cookie admin = bAdmin("13900006011");
        Long voteId = insertExpiredOngoingVote("过期未落库");
        Long optionId = insertOption(voteId, "选项一", 0);

        // 读侧兜底：status 仍为 0 但已过 deadline → 一律 40921（05 §3.19）。
        mockMvc.perform(put("/api/v1/c/votes/" + voteId + "/ballot")
                        .cookie(player).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"optionIds\":[" + optionId + "]}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40921));
        mockMvc.perform(delete("/api/v1/c/votes/" + voteId + "/ballot")
                        .cookie(player).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40921));
        mockMvc.perform(patch("/api/v1/b/votes/" + voteId)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(textJson("新标题", "新描述", voteId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40921));
        mockMvc.perform(patch("/api/v1/b/votes/" + voteId + "/deadline")
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deadlineAt\":\"" + futureAt(9, 20) + "\",\"version\":0}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40921));
        mockMvc.perform(post("/api/v1/b/votes/" + voteId + "/cancel")
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":0}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40921));

        // 列表口径：过期票不在 scope=0，出现在 scope=1，closed=true。
        mockMvc.perform(get("/api/v1/c/votes").param("scope", "0").cookie(player))
                .andExpect(jsonPath("$.data.total").value(0));
        mockMvc.perform(get("/api/v1/c/votes").param("scope", "1").cookie(player))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].closed").value(true));

        // 定时任务落库后状态=1；取消/投票依旧 40921，删除仍允许（任意状态可伪删除）。
        assertThat(autoCloseService.closeExpired()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT status FROM vote WHERE id = ?",
                Integer.class, voteId)).isEqualTo(1);
        mockMvc.perform(put("/api/v1/c/votes/" + voteId + "/ballot")
                        .cookie(player).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"optionIds\":[" + optionId + "]}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40921));
        mockMvc.perform(delete("/api/v1/b/votes/" + voteId)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deleted").value(true));
    }

    @Test
    void createRejectsValidationMatrix() throws Exception {
        Cookie admin = bAdmin("13900006020");

        createVote(admin, """
                {"title":"选项太少","deadlineAt":"%s","maxChoices":1,
                 "options":[{"label":"甲"}]}
                """.formatted(futureAt(3, 20)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        StringBuilder eleven = new StringBuilder();
        for (int i = 0; i < 11; i++) {
            eleven.append(i == 0 ? "" : ",").append("{\"label\":\"选项").append(i).append("\"}");
        }
        createVote(admin, """
                {"title":"选项太多","deadlineAt":"%s","maxChoices":1,"options":[%s]}
                """.formatted(futureAt(3, 20), eleven))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        createVote(admin, """
                {"title":"  ","deadlineAt":"%s","maxChoices":1,
                 "options":[{"label":"甲"},{"label":"乙"}]}
                """.formatted(futureAt(3, 20)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        createVote(admin, """
                {"title":"标题超64字%s","deadlineAt":"%s","maxChoices":1,
                 "options":[{"label":"甲"},{"label":"乙"}]}
                """.formatted("字".repeat(61), futureAt(3, 20)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        createVote(admin, """
                {"title":"描述超长","description":"%s","deadlineAt":"%s","maxChoices":1,
                 "options":[{"label":"甲"},{"label":"乙"}]}
                """.formatted("文".repeat(501), futureAt(3, 20)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        createVote(admin, """
                {"title":"截止过去","deadlineAt":"%s","maxChoices":1,
                 "options":[{"label":"甲"},{"label":"乙"}]}
                """.formatted(pastAt(1, 10)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        // maxChoices 超出 1–选项数。
        createVote(admin, """
                {"title":"上限超选项","deadlineAt":"%s","maxChoices":3,
                 "options":[{"label":"甲"},{"label":"乙"}]}
                """.formatted(futureAt(3, 20)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        // 选项 label 空白。
        createVote(admin, """
                {"title":"空选项","deadlineAt":"%s","maxChoices":1,
                 "options":[{"label":"  "},{"label":"乙"}]}
                """.formatted(futureAt(3, 20)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    void ballotRejectsInvalidSelections() throws Exception {
        Cookie admin = bAdmin("13900006030");
        Cookie player = cPlayer("13900006031", "乱投球员");
        MvcResult created = createVote(admin, voteJson("队内评选", 2))
                .andExpect(status().isOk()).andReturn();
        Long voteId = jsonLong(created, "$.data.id");
        List<Long> optionIds = optionsOf(created);
        Long otherOptionId = insertOption(insertVote("他人投票", ShanghaiTime.now().plusDays(2)), "隔壁", 0);

        mockMvc.perform(put("/api/v1/c/votes/" + voteId + "/ballot")
                        .cookie(player).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"optionIds\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(put("/api/v1/c/votes/" + voteId + "/ballot")
                        .cookie(player).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"optionIds\":[" + optionIds.get(0) + ","
                                + optionIds.get(1) + "," + optionIds.get(2) + "]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(put("/api/v1/c/votes/" + voteId + "/ballot")
                        .cookie(player).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"optionIds\":[" + otherOptionId + "]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(put("/api/v1/c/votes/" + voteId + "/ballot")
                        .cookie(player).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"optionIds\":[" + optionIds.get(0) + ","
                                + optionIds.get(0) + "]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    void permissionMatrixEnforcesVoteCodes() throws Exception {
        // 未登录 401。
        mockMvc.perform(get("/api/v1/c/votes"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/b/votes"))
                .andExpect(status().isUnauthorized());

        Cookie player = cPlayer("13900006040", "正式球员");
        Cookie guest = cGuest("13900006041");
        Cookie pending = cPending("13900006042");

        // 待审核与外挂 403（无 vote:view:any）。
        mockMvc.perform(get("/api/v1/c/votes").cookie(guest))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));
        mockMvc.perform(get("/api/v1/c/votes").cookie(pending))
                .andExpect(status().isForbidden());

        // 正式球员：C 端可浏览；B 端只读列表可访问（VOT-05）。
        mockMvc.perform(get("/api/v1/c/votes").cookie(player))
                .andExpect(status().isOk());
        Cookie playerB = bLoginExisting("13900006040");
        mockMvc.perform(get("/api/v1/b/votes").cookie(playerB))
                .andExpect(status().isOk());

        // 发起/管理需要 create/manage：正式球员 403（不硬编码 ADMIN）。
        createVote(playerB, voteJson("球员发起", 1))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));
        mockMvc.perform(get("/api/v1/b/votes/1/ballots").cookie(playerB))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));

        Cookie admin = bAdmin("13900006043");
        createVote(admin, voteJson("管理员发起", 1))
                .andExpect(status().isOk());
    }

    @Test
    void gradedVisibilityHidesVotersFromBallots() throws Exception {
        Cookie admin = bAdmin("13900006050");
        Cookie voterOne = cPlayer("13900006051", "实名甲");
        Cookie voterTwo = cPlayer("13900006052", "实名乙");
        MvcResult created = createVote(admin, voteJson("装备选型", 1))
                .andExpect(status().isOk()).andReturn();
        Long voteId = jsonLong(created, "$.data.id");
        List<Long> optionIds = optionsOf(created);

        castBallot(voterOne, voteId, List.of(optionIds.get(0)));
        castBallot(voterTwo, voteId, List.of(optionIds.get(1)));

        // C 端任何对象不返回投票人身份：详情/列表正文不含投票人姓名。
        MvcResult detail = mockMvc.perform(get("/api/v1/c/votes/" + voteId).cookie(voterOne))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.votedCount").value(2))
                .andExpect(jsonPath("$.data.options[0].votes").value(1))
                .andReturn();
        String body = detail.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(body).doesNotContain("实名甲").doesNotContain("实名乙");
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM outbox_event WHERE event_type = 'VOTE_CREATED'",
                Integer.class)).isEqualTo(1);

        // 仅 vote:manage:any 可查实名明细（VOT-11），任意状态可查。
        mockMvc.perform(get("/api/v1/b/votes/" + voteId + "/ballots").cookie(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.items[0].userName").value(anyOf(equalTo("实名甲"), equalTo("实名乙"))))
                .andExpect(jsonPath("$.data.items[0].choiceLabels.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].lastVotedAt").isNotEmpty());
    }

    @Test
    void ballotDetailMarksDisabledVotersAsPlaceholder() throws Exception {
        Cookie admin = bAdmin("13900006060");
        Long voterId = createPlayerUser("13900006061", "注销球员", 9, 1);
        MvcResult created = createVote(admin, voteJson("退役球衣", 1))
                .andExpect(status().isOk()).andReturn();
        Long voteId = jsonLong(created, "$.data.id");
        Long optionId = optionsOf(created).get(0);

        jdbc.update("INSERT INTO vote_selection (vote_id, option_id, user_id) VALUES (?, ?, ?)",
                voteId, optionId, voterId);
        jdbc.update("UPDATE app_user SET status = 2 WHERE id = ?", voterId);

        mockMvc.perform(get("/api/v1/b/votes/" + voteId + "/ballots").cookie(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].userName").value("已注销"))
                .andExpect(jsonPath("$.data.items[0].choiceLabels[0]").isNotEmpty());
    }

    @Test
    void optimisticLockAndTextUpdates() throws Exception {
        Cookie admin = bAdmin("13900006070");
        MvcResult created = createVote(admin, voteJson("错别字修正", 2))
                .andExpect(status().isOk()).andReturn();
        Long voteId = jsonLong(created, "$.data.id");
        List<Long> optionIds = optionsOf(created);

        // 陈旧版本 → 40901。
        mockMvc.perform(patch("/api/v1/b/votes/" + voteId)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"冲突标题","options":[{"id":%d,"label":"甲"},{"id":%d,"label":"乙"},
                                 {"id":%d,"label":"丙"}],"version":9}
                                """.formatted(optionIds.get(0), optionIds.get(1), optionIds.get(2))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40901))
                .andExpect(jsonPath("$.data.currentVersion").value(0));

        // 选项漏项 → 40001（按 id 全量给出）。
        mockMvc.perform(patch("/api/v1/b/votes/" + voteId)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"options":[{"id":%d,"label":"甲"},{"id":%d,"label":"乙"}],"version":0}
                                """.formatted(optionIds.get(0), optionIds.get(1))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        // 正常改文字：标题、描述清空、错别字修正；version+1。
        mockMvc.perform(patch("/api/v1/b/votes/" + voteId)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(textJson("球衣配色 终稿", "", voteId)
                                .replace("甲", "深绿").replace("乙", "琥珀").replace("丙", "白色")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("球衣配色 终稿"))
                .andExpect(jsonPath("$.data.description").value(""))
                .andExpect(jsonPath("$.data.options[0].label").value("深绿"))
                .andExpect(jsonPath("$.data.version").value(1));
        assertThat(outboxActionCount("VOTE_UPDATE", voteId)).isEqualTo(1);

        // 改截止：推后与提前均可，新值须晚于当前。
        mockMvc.perform(patch("/api/v1/b/votes/" + voteId + "/deadline")
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deadlineAt\":\"" + pastAt(1, 10) + "\",\"version\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(patch("/api/v1/b/votes/" + voteId + "/deadline")
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deadlineAt\":\"" + futureAt(9, 20) + "\",\"version\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(2));
        assertThat(outboxActionCount("VOTE_DEADLINE", voteId)).isEqualTo(1);
    }

    @Test
    void optionImagesFlowThroughUploadBindAndReadonlyAfterPublish() throws Exception {
        Cookie admin = bAdmin("13900006080");

        MvcResult uploaded = mockMvc.perform(multipart("/api/v1/b/votes/images")
                        .file(new MockMultipartFile("file", "kit", "image/jpeg",
                                com.yunhefc.AvatarFixtures.JPEG))
                        .cookie(admin).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.signedUrl").isNotEmpty())
                .andReturn();
        String key = JsonPath.read(uploaded.getResponse().getContentAsString(), "$.data.objectKey");
        assertThat(ImageStore.issuedUnder(key, "vote")).isTrue();
        assertThat(ossGateway.exists(key)).isTrue();

        // 非图片 41501；超 5 MiB 40001。
        mockMvc.perform(multipart("/api/v1/b/votes/images")
                        .file(new MockMultipartFile("file", "bad", "image/jpeg",
                                "not an image".getBytes(StandardCharsets.UTF_8)))
                        .cookie(admin).with(csrf()))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value(41501));
        mockMvc.perform(multipart("/api/v1/b/votes/images")
                        .file(new MockMultipartFile("file", "big", "image/jpeg",
                                jpegOfSize(5_242_881L)))
                        .cookie(admin).with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        // 创建绑定后详情返回签名原图 URL（无缩略图体系）。
        MvcResult created = createVote(admin, """
                {"title":"队服图选","deadlineAt":"%s","maxChoices":1,
                 "options":[{"label":"深绿","imageObjectKey":"%s"},{"label":"琥珀"}]}
                """.formatted(futureAt(3, 20), key))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.options[0].imageUrl").isNotEmpty())
                .andExpect(jsonPath("$.data.options[1].imageUrl").doesNotExist())
                .andReturn();
        Long voteId = jsonLong(created, "$.data.id");

        // 他人对象键与非上传键被拒（40001）。
        createVote(admin, """
                {"title":"伪造图键","deadlineAt":"%s","maxChoices":1,
                 "options":[{"label":"甲","imageObjectKey":"vote/99999/01SZ3M8TQGVWYH4KNPA6REBD9F.jpg"},
                            {"label":"乙","imageObjectKey":"vote/1/x.jpg"}]}
                """.formatted(futureAt(3, 20)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        // 同一对象键重复绑定第二个投票 → 40001（未绑定投票校验）。
        createVote(admin, """
                {"title":"重复绑图","deadlineAt":"%s","maxChoices":1,
                 "options":[{"label":"甲","imageObjectKey":"%s"},{"label":"乙"}]}
                """.formatted(futureAt(3, 20), key))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        // 同一请求内两个选项绑同一对象键 → 40001（04 §5.38 每选项至多 1 图）。
        createVote(admin, """
                {"title":"批内重复键","deadlineAt":"%s","maxChoices":1,
                 "options":[{"label":"甲","imageObjectKey":"%s"},{"label":"乙","imageObjectKey":"%s"}]}
                """.formatted(futureAt(3, 20), key, key))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        // VOT-07 不接受 imageObjectKey 修改：重发原样文字不动图。
        List<Long> optionIds = optionsOf(created);
        mockMvc.perform(patch("/api/v1/b/votes/" + voteId)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"options":[{"id":%d,"label":"深绿队服"},{"id":%d,"label":"琥珀队服"}],
                                 "version":0}
                                """.formatted(optionIds.get(0), optionIds.get(1))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.options[0].imageUrl").isNotEmpty());
        assertThat(jdbc.queryForObject(
                "SELECT image_object_key FROM vote_option WHERE id = ?", String.class, optionIds.get(0)))
                .isEqualTo(key);
    }

    @Test
    void deleteCascadesOptionsSelectionsAndOptionImages() throws Exception {
        Cookie admin = bAdmin("13900006090");
        Cookie player = cPlayer("13900006091", "删前投票");
        MvcResult uploaded = mockMvc.perform(multipart("/api/v1/b/votes/images")
                        .file(new MockMultipartFile("file", "kit", "image/jpeg",
                                com.yunhefc.AvatarFixtures.JPEG))
                        .cookie(admin).with(csrf()))
                .andExpect(status().isOk()).andReturn();
        String key = JsonPath.read(uploaded.getResponse().getContentAsString(), "$.data.objectKey");

        MvcResult created = createVote(admin, """
                {"title":"删除级联","deadlineAt":"%s","maxChoices":1,
                 "options":[{"label":"甲","imageObjectKey":"%s"},{"label":"乙"}]}
                """.formatted(futureAt(3, 20), key))
                .andExpect(status().isOk()).andReturn();
        Long voteId = jsonLong(created, "$.data.id");
        castBallot(player, voteId, List.of(optionsOf(created).get(1)));

        mockMvc.perform(delete("/api/v1/b/votes/" + voteId)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deleted").value(true));

        assertThat(jdbc.queryForObject("SELECT is_deleted FROM vote WHERE id = ?",
                Integer.class, voteId)).isEqualTo(1);
        assertThat(optionCount(voteId, 0)).isZero();
        assertThat(selectionCount(voteId, 0)).isZero();
        // 提交后 best-effort 删除选项图。
        assertThat(ossGateway.exists(key)).isFalse();

        // 删除后 C 详情 40401，B 列表不再出现。
        mockMvc.perform(get("/api/v1/c/votes/" + voteId).cookie(player))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));
        mockMvc.perform(get("/api/v1/b/votes").cookie(admin))
                .andExpect(jsonPath("$.data.total").value(0));
        assertThat(outboxActionCount("VOTE_DELETE", voteId)).isEqualTo(1);
    }

    @Test
    void listScopesOrderingAndPaging() throws Exception {
        Cookie admin = bAdmin("13900006100");
        Cookie player = cPlayer("13900006101", "翻页球员");
        Long far = jsonLong(createVote(admin, voteJson("排序-远", 1))
                .andExpect(status().isOk()).andReturn(), "$.data.id");
        Long near = jsonLong(createVote(admin, voteJson("排序-近", 1))
                .andExpect(status().isOk()).andReturn(), "$.data.id");
        // 进行中的两张改为固定 deadline，既验证升序也验证月份/自定义时间筛选（P-178）。
        jdbc.update("UPDATE vote SET deadline_at = ? WHERE id = ?",
                LocalDateTime.of(2099, 3, 25, 20, 0), far);
        jdbc.update("UPDATE vote SET deadline_at = ? WHERE id = ?",
                LocalDateTime.of(2099, 3, 5, 20, 0), near);
        Long cancelled = jsonLong(createVote(admin, voteJson("排序-取消", 1))
                .andExpect(status().isOk()).andReturn(), "$.data.id");
        mockMvc.perform(post("/api/v1/b/votes/" + cancelled + "/cancel")
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":0}"))
                .andExpect(status().isOk());
        // 进行中但已过截止：读侧按有效状态归入「已结束」。
        Long overdue = jsonLong(createVote(admin, voteJson("排序-过期", 1))
                .andExpect(status().isOk()).andReturn(), "$.data.id");
        jdbc.update("UPDATE vote SET deadline_at = ? WHERE id = ?",
                ShanghaiTime.now().minusDays(1), overdue);

        mockMvc.perform(get("/api/v1/c/votes").cookie(player))
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(jsonPath("$.data.items[0].id").value(near))
                .andExpect(jsonPath("$.data.items[1].id").value(far))
                .andExpect(jsonPath("$.data.items[0].createdAt").exists());
        mockMvc.perform(get("/api/v1/c/votes").param("scope", "1").cookie(player))
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.items[0].id").value(overdue))
                .andExpect(jsonPath("$.data.items[1].id").value(cancelled))
                .andExpect(jsonPath("$.data.items[0].closed").value(true));
        mockMvc.perform(get("/api/v1/c/votes").param("scope", "2").cookie(player))
                .andExpect(jsonPath("$.data.total").value(4));

        // P-178：状态按有效状态筛选，与范围取交集。
        mockMvc.perform(get("/api/v1/c/votes").param("scope", "2").param("status", "0")
                        .cookie(player))
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.items[0].id").value(near));
        mockMvc.perform(get("/api/v1/c/votes").param("scope", "2").param("status", "1")
                        .cookie(player))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(overdue));
        mockMvc.perform(get("/api/v1/c/votes").param("scope", "2").param("status", "2")
                        .cookie(player))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(cancelled));
        mockMvc.perform(get("/api/v1/c/votes").param("scope", "1").param("status", "1")
                        .cookie(player))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(overdue));

        // P-178：月份与自定义时间按截止时间过滤。
        mockMvc.perform(get("/api/v1/c/votes").param("scope", "2").param("month", "2099-03")
                        .cookie(player))
                .andExpect(jsonPath("$.data.total").value(2));
        mockMvc.perform(get("/api/v1/c/votes").param("scope", "2").param("month", "2099-04")
                        .cookie(player))
                .andExpect(jsonPath("$.data.total").value(0));
        mockMvc.perform(get("/api/v1/c/votes").param("scope", "2")
                        .param("startDate", "2099-03-01").param("endDate", "2099-03-10")
                        .cookie(player))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(near));

        mockMvc.perform(get("/api/v1/c/votes").param("scope", "9").cookie(player))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(get("/api/v1/c/votes").param("status", "9").cookie(player))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(get("/api/v1/c/votes").param("month", "2026-13").cookie(player))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(get("/api/v1/c/votes").param("startDate", "2099-03-01").cookie(player))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(get("/api/v1/c/votes").param("pageSize", "7").cookie(player))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        // B 端状态筛选：已取消仍在（只读留痕），创建时间倒序。
        mockMvc.perform(get("/api/v1/b/votes").param("status", "2").cookie(admin))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(cancelled))
                .andExpect(jsonPath("$.data.items[0].createdByName").doesNotExist());
    }

    @Test
    void concurrentSameUserDoubleSubmitIsIdempotent() throws Exception {
        Cookie admin = bAdmin("13900006110");
        Cookie player = cPlayer("13900006111", "并发球员");
        MvcResult created = createVote(admin, voteJson("并发双提交", 2))
                .andExpect(status().isOk()).andReturn();
        Long voteId = jsonLong(created, "$.data.id");
        List<Long> optionIds = optionsOf(created);
        String body = "{\"optionIds\":[" + optionIds.get(0) + "," + optionIds.get(1) + "]}";

        CyclicBarrier barrier = new CyclicBarrier(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Integer>> futures = List.of(
                    pool.submit(() -> {
                        barrier.await(5, TimeUnit.SECONDS);
                        return mockMvc.perform(put("/api/v1/c/votes/" + voteId + "/ballot")
                                        .cookie(player).with(csrf())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(body))
                                .andReturn().getResponse().getStatus();
                    }),
                    pool.submit(() -> {
                        barrier.await(5, TimeUnit.SECONDS);
                        return mockMvc.perform(put("/api/v1/c/votes/" + voteId + "/ballot")
                                        .cookie(player).with(csrf())
                                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                        .andReturn().getResponse().getStatus();
                    }));
            assertThat(futures.get(0).get(20, TimeUnit.SECONDS)).isEqualTo(200);
            assertThat(futures.get(1).get(20, TimeUnit.SECONDS)).isEqualTo(200);
        } finally {
            pool.shutdownNow();
        }
        // UK 行复用 + 目标状态幂等：物理行恰为 2，票数 1/1，已投 1。
        assertThat(selectionCount(voteId, null)).isEqualTo(2);
        mockMvc.perform(get("/api/v1/c/votes/" + voteId).cookie(player))
                .andExpect(jsonPath("$.data.votedCount").value(1))
                .andExpect(jsonPath("$.data.options[0].votes").value(1))
                .andExpect(jsonPath("$.data.options[1].votes").value(1));
    }

    @Test
    void createReplaysByIdempotencyKey() throws Exception {
        Cookie admin = bAdmin("13900006120");
        String key = idemKey();
        String body = voteJson("幂等发起", 1);

        MvcResult first = mockMvc.perform(post("/api/v1/b/votes")
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andReturn();
        MvcResult replay = mockMvc.perform(post("/api/v1/b/votes")
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andReturn();
        assertThat(jsonLong(replay, "$.data.id")).isEqualTo(jsonLong(first, "$.data.id"));
        // 重放不再追加通知事件。
        assertThat(outboxCount("VOTE_CREATED", jsonLong(first, "$.data.id"))).isEqualTo(1);

        mockMvc.perform(post("/api/v1/b/votes")
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON).content(voteJson("同键不同体", 1)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40906));
    }

    @Test
    void terminalCancelRejectsRecancelAndReopen() throws Exception {
        Cookie admin = bAdmin("13900006130");
        Long voteId = jsonLong(createVote(admin, voteJson("取消终态", 1))
                .andExpect(status().isOk()).andReturn(), "$.data.id");

        mockMvc.perform(post("/api/v1/b/votes/" + voteId + "/cancel")
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":0}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/b/votes/" + voteId + "/cancel")
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40921));

        // 已取消不可重开：无重开接口，文字/截止均 40921。
        mockMvc.perform(patch("/api/v1/b/votes/" + voteId + "/deadline")
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deadlineAt\":\"" + futureAt(5, 20) + "\",\"version\":1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40921));

        // 实名明细任意状态可查。
        mockMvc.perform(get("/api/v1/b/votes/" + voteId + "/ballots").cookie(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));
    }

    // ---------- 夹具 ----------

    private Cookie cPlayer(String phone, String name) throws Exception {
        createPlayerUser(phone, name, Integer.parseInt(phone.substring(phone.length() - 3)), 1);
        return cLogin(phone, PASSWORD);
    }

    private Cookie cGuest(String phone) throws Exception {
        Long userId = insertUser(phone, "GUEST");
        insertPlayer(userId, "外挂用户", 21, 0);
        return cLogin(phone, PASSWORD);
    }

    private Cookie cPending(String phone) throws Exception {
        jdbc.update("INSERT INTO app_user (phone, status) VALUES (?, 0)", phone);
        Long userId = userId(phone);
        jdbc.update("INSERT INTO user_role (user_id, role_id) VALUES (?, ?)",
                userId, roleId("PLAYER"));
        return cLogin(phone, PASSWORD);
    }

    private Cookie bAdmin(String phone) throws Exception {
        return bAdminLogin(phone);
    }

    private ResultActions createVote(Cookie admin, String body) throws Exception {
        return mockMvc.perform(post("/api/v1/b/votes")
                .cookie(admin)
                .with(csrf())
                .header("Idempotency-Key", idemKey())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private void castBallot(Cookie player, Long voteId, List<Long> optionIds) throws Exception {
        mockMvc.perform(put("/api/v1/c/votes/" + voteId + "/ballot")
                        .cookie(player).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"optionIds\":" + optionIds.stream()
                                .map(String::valueOf).collect(java.util.stream.Collectors.joining(
                                        ",", "[", "]")) + "}"))
                .andExpect(status().isOk());
    }

    private String voteJson(String title, int maxChoices) {
        return """
                {"title":"%s","description":"选一件作为春季队服","deadlineAt":"%s","maxChoices":%d,
                 "options":[{"label":"甲"},{"label":"乙"},{"label":"丙"}]}
                """.formatted(title, futureAt(3, 20), maxChoices);
    }

    /** 与 voteJson 的选项文字对齐：按 sort_no 依次回填 甲/乙/丙，供 replace 改字。 */
    private static final String[] OPTION_LABELS = {"甲", "乙", "丙"};

    private String textJson(String title, String description, Long voteId) {
        List<Long> ids = jdbc.queryForList(
                "SELECT id FROM vote_option WHERE vote_id = ? ORDER BY sort_no", Long.class, voteId);
        StringBuilder options = new StringBuilder();
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) {
                options.append(',');
            }
            options.append("{\"id\":").append(ids.get(i))
                    .append(",\"label\":\"").append(OPTION_LABELS[i]).append("\"}");
        }
        return """
                {"title":"%s","description":"%s","options":[%s],"version":0}
                """.formatted(title, description, options);
    }

    private List<Long> optionsOf(MvcResult result) throws Exception {
        List<Number> raw = JsonPath.read(result.getResponse().getContentAsString(),
                "$.data.options[*].id");
        return raw.stream().map(Number::longValue).toList();
    }

    private Long jsonLong(MvcResult result, String path) throws Exception {
        return JsonPath.<Number>read(result.getResponse().getContentAsString(), path).longValue();
    }

    private int outboxCount(String eventType, Long voteId) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM outbox_event
                WHERE event_type = ? AND aggregate_type = 'VOTE' AND aggregate_id = ?
                """, Integer.class, eventType, voteId);
    }

    private int outboxActionCount(String action, Long voteId) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED'
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = ?
                  AND aggregate_id = ?
                """, Integer.class, action, voteId);
    }

    private int selectionCount(Long voteId, Integer isDeleted) {
        return isDeleted == null
                ? jdbc.queryForObject("SELECT COUNT(*) FROM vote_selection WHERE vote_id = ?",
                        Integer.class, voteId)
                : jdbc.queryForObject("""
                        SELECT COUNT(*) FROM vote_selection
                        WHERE vote_id = ? AND is_deleted = ?
                        """, Integer.class, voteId, isDeleted);
    }

    private int optionCount(Long voteId, Integer isDeleted) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM vote_option WHERE vote_id = ? AND is_deleted = ?
                """, Integer.class, voteId, isDeleted);
    }

    private byte[] jpegOfSize(long size) {
        int n = (int) size;
        byte[] bytes = new byte[n];
        System.arraycopy(com.yunhefc.AvatarFixtures.JPEG, 0, bytes, 0,
                com.yunhefc.AvatarFixtures.JPEG.length);
        bytes[n - 2] = (byte) 0xFF;
        bytes[n - 1] = (byte) 0xD9;
        return bytes;
    }

    private Long insertVote(String title, LocalDateTime deadlineAt) {
        jdbc.update("""
                INSERT INTO vote (team_id, title, description, max_choices, deadline_at,
                    status, created_by, version)
                VALUES (1, ?, '', 1, ?, 0, 1, 0)
                """, title, deadlineAt);
        return jdbc.queryForObject("SELECT id FROM vote WHERE title = ?", Long.class, title);
    }

    private Long insertExpiredOngoingVote(String title) {
        return insertVote(title, ShanghaiTime.now().minusSeconds(60));
    }

    private Long insertOption(Long voteId, String label, int sortNo) {
        jdbc.update("""
                INSERT INTO vote_option (vote_id, label, sort_no) VALUES (?, ?, ?)
                """, voteId, label, sortNo);
        return jdbc.queryForObject(
                "SELECT id FROM vote_option WHERE vote_id = ? AND sort_no = ?",
                Long.class, voteId, sortNo);
    }
}

package com.yunhefc;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.message.domain.MessageRules;
import com.yunhefc.message.domain.MessageStatus;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 公共消息领域规则（04 §8.1 message 行）：标题/正文边界、新建状态、发布/下架流转。
 */
class MessageRulesTest {

    @Test
    void normalizesTitleAndContent() {
        assertThat(MessageRules.requireTitle("  本周比赛调整  ")).isEqualTo("本周比赛调整");
        assertThat(MessageRules.requireContent("  请留意报名截止时间  ")).isEqualTo("请留意报名截止时间");
        assertThat(MessageRules.normalizeKeyword("  比赛  ")).isEqualTo("比赛");
        assertThat(MessageRules.normalizeKeyword(null)).isEmpty();
    }

    @Test
    void rejectsBlankAndOverlongFields() {
        assertValidation(() -> MessageRules.requireTitle("   "), "消息标题不能为空");
        assertValidation(() -> MessageRules.requireTitle("标".repeat(129)), "128");
        assertValidation(() -> MessageRules.requireContent(""), "消息正文不能为空");
        assertValidation(() -> MessageRules.requireContent("正".repeat(2001)), "2000");
        assertValidation(() -> MessageRules.normalizeKeyword("关".repeat(101)), "100");
    }

    @Test
    void createOnlyAllowsDraftOrPublished() {
        assertThat(MessageRules.requireCreateStatus(0)).isEqualTo(MessageStatus.DRAFT);
        assertThat(MessageRules.requireCreateStatus(1)).isEqualTo(MessageStatus.PUBLISHED);
        assertValidation(() -> MessageRules.requireCreateStatus(2), "草稿或直接发布");
        assertValidation(() -> MessageRules.requireCreateStatus(9), "消息状态仅支持");
        assertValidation(() -> MessageRules.requireCreateStatus(null), "消息状态不能为空");
    }

    @Test
    void publishAndOfflineTransitions() {
        MessageRules.requireTransition(MessageStatus.DRAFT, MessageStatus.PUBLISHED);
        MessageRules.requireTransition(MessageStatus.OFFLINE, MessageStatus.PUBLISHED);
        MessageRules.requireTransition(MessageStatus.PUBLISHED, MessageStatus.PUBLISHED);
        MessageRules.requireTransition(MessageStatus.PUBLISHED, MessageStatus.OFFLINE);
        MessageRules.requireTransition(MessageStatus.DRAFT, MessageStatus.DRAFT);

        assertThatThrownBy(() -> MessageRules.requireTransition(
                MessageStatus.DRAFT, MessageStatus.OFFLINE))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("只有已发布消息才能下架");
        assertThatThrownBy(() -> MessageRules.requireTransition(
                MessageStatus.OFFLINE, MessageStatus.OFFLINE))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("只有已发布消息才能下架");
        assertThatThrownBy(() -> MessageRules.requireTransition(
                MessageStatus.PUBLISHED, MessageStatus.DRAFT))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不能回退为草稿");
    }

    private static void assertValidation(ThrowingCallable callable, String detail) {
        assertThatThrownBy(callable).isInstanceOfSatisfying(BusinessException.class, ex -> {
            assertThat(ex.errorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
            assertThat(String.valueOf(ex.data())).contains(detail);
        });
    }
}

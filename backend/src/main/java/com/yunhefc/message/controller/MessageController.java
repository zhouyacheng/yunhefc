package com.yunhefc.message.controller;

import com.yunhefc.common.api.ApiResponse;
import com.yunhefc.message.application.MessageQueryService;
import com.yunhefc.message.dto.MessageDtos.MessagePublicList;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * C 端公共消息（MSC-01）：仅登录可读，返回已发布最多 10 条供首页公告条展示。
 */
@RestController
@RequestMapping("/api/v1/c/messages")
@RequiredArgsConstructor
public class MessageController {

    private final MessageQueryService queryService;

    @GetMapping
    public ApiResponse<MessagePublicList> list() {
        return ApiResponse.ok(queryService.listPublic());
    }
}

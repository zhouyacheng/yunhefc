package com.yunhefc.message.application;

import com.yunhefc.message.dto.MessageDtos.MessagePublicList;

import java.util.Optional;

/**
 * C 端公共消息缓存端口（MSC-01）：application 定义，infrastructure 实现。
 */
public interface MessagePublicCachePort {

    /** 球队当前缓存版本；缺失时初始化新版本，缓存不可用返回空。 */
    Optional<MessagePublicCacheVersion> currentVersion(Long teamId);

    /** 仅当缓存条目的版本与给定版本一致且载荷完整时命中。 */
    Optional<MessagePublicList> read(MessagePublicCacheVersion version);

    /** 版本仍为当前版本时写入并设置过期时间；版本已变化则丢弃旧快照。 */
    void write(MessagePublicCacheVersion version, MessagePublicList list);

    /** 替换为新版本并清除数据，使并发写入的旧快照无法命中；版本写入失败时清除版本标识。 */
    void evict(Long teamId);
}

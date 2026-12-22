package com.yunhefc.query.application;

import java.util.Optional;

/**
 * 分享封面缓存端口：application 定义，infrastructure 实现；缓存故障按未命中降级为实时渲染。
 */
public interface ShareCoverCachePort {

    Optional<byte[]> read(ShareCoverKey key);

    void write(ShareCoverKey key, byte[] png);
}

package com.yunhefc.query.application;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * 分享封面（SHR-01/SHR-02）：先读 Redis 缓存，命中直接返回 PNG（不查库、不渲染）；
 * 未命中经只读数据服务取数、渲染并回写缓存。缓存读写异常按 fail-open 降级，不影响封面返回。
 */
@Service
@RequiredArgsConstructor
public class ShareCoverApplicationService {

    private static final Logger log = LoggerFactory.getLogger(ShareCoverApplicationService.class);

    private final ShareCoverDataService dataService;
    private final ShareCoverImageRenderer renderer;
    private final ShareCoverCachePort cachePort;

    public byte[] matchCover(Long matchId, String ratio) {
        return cover(ShareCoverKind.MATCH, matchId, ratio);
    }

    public byte[] activityCover(Long activityId, String ratio) {
        return cover(ShareCoverKind.ACTIVITY, activityId, ratio);
    }

    private byte[] cover(ShareCoverKind kind, Long resourceId, String ratio) {
        ShareCoverRatio resolved = ShareCoverRatio.parse(ratio);
        ShareCoverKey key = new ShareCoverKey(kind, resourceId, resolved);
        Optional<byte[]> cached = readCache(key);
        if (cached.isPresent()) {
            return cached.get();
        }
        byte[] png = render(kind, resourceId, resolved);
        writeCache(key, png);
        return png;
    }

    private byte[] render(ShareCoverKind kind, Long resourceId, ShareCoverRatio ratio) {
        return switch (kind) {
            case MATCH -> renderer.render(dataService.matchContent(resourceId),
                    ShareCoverPalette.MATCH, ratio);
            case ACTIVITY -> renderer.render(dataService.activityContent(resourceId),
                    ShareCoverPalette.ACTIVITY, ratio);
        };
    }

    private Optional<byte[]> readCache(ShareCoverKey key) {
        try {
            return cachePort.read(key);
        } catch (RuntimeException ex) {
            log.warn("share cover cache read failed, target={}", key.suffix(), ex);
            return Optional.empty();
        }
    }

    private void writeCache(ShareCoverKey key, byte[] png) {
        try {
            cachePort.write(key, png);
        } catch (RuntimeException ex) {
            log.warn("share cover cache write failed, target={}", key.suffix(), ex);
        }
    }
}

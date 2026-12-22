package com.yunhefc.query.controller;

import com.yunhefc.query.application.ShareCoverApplicationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

/**
 * 分享封面（05 §3.25 SHR-01/SHR-02）：公开只读，直接返回 PNG 图片字节（非统一 envelope 的显式例外）。
 */
@RestController
@RequestMapping("/api/v1/c")
@RequiredArgsConstructor
public class ShareCoverController {

    private static final CacheControl COVER_CACHE = CacheControl.maxAge(Duration.ofMinutes(5)).cachePublic();

    private final ShareCoverApplicationService shareCoverService;

    @GetMapping("/matches/{matchId}/share-cover")
    public ResponseEntity<byte[]> matchCover(@PathVariable Long matchId,
                                             @RequestParam(required = false) String ratio) {
        return png(shareCoverService.matchCover(matchId, ratio));
    }

    @GetMapping("/activities/{activityId}/share-cover")
    public ResponseEntity<byte[]> activityCover(@PathVariable Long activityId,
                                                @RequestParam(required = false) String ratio) {
        return png(shareCoverService.activityCover(activityId, ratio));
    }

    private static ResponseEntity<byte[]> png(byte[] body) {
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .cacheControl(COVER_CACHE)
                .body(body);
    }
}

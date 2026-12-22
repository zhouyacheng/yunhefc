package com.yunhefc.query.application;

/**
 * 分享封面文案内容；版式由渲染器统一绘制，领域只提供文案。
 */
public record ShareCoverContent(
        String headerLabel,
        String title,
        String dateText,
        String timeRangeText,
        String placeText,
        String quotaText,
        String extraText,
        String hint) {
}

package com.yunhefc.query.application;

import java.awt.Color;

/**
 * 分享封面色板：比赛沿用冷色绿强调，活动使用深绿基底 + 暖琥珀/金色强调。
 */
public record ShareCoverPalette(
        Color backgroundFrom,
        Color backgroundMid,
        Color backgroundTo,
        Color glowCenter,
        Color glowEdge,
        Color ringStrong,
        Color ringSoft,
        Color divider,
        Color pillFill,
        Color pillBorder,
        Color pillText,
        Color brand,
        Color title,
        Color metaDate,
        Color metaText,
        Color metaQuota,
        Color metaExtra,
        Color footerDot,
        Color footerText) {

    public static final ShareCoverPalette MATCH = new ShareCoverPalette(
            hex("#0b1220"), hex("#111c33"), hex("#0f2a24"),
            rgba(22, 163, 74, 0.45), rgba(22, 163, 74, 0.0),
            rgba(255, 255, 255, 0.12), rgba(255, 255, 255, 0.08),
            rgba(255, 255, 255, 0.08),
            rgba(22, 163, 74, 0.18), rgba(134, 239, 172, 0.45), hex("#dcfce7"),
            hex("#f5c451"), hex("#ffffff"),
            hex("#e2e8f0"), hex("#cbd5e1"), hex("#94a3b8"), hex("#64748b"),
            hex("#16a34a"), hex("#94a3b8"));

    public static final ShareCoverPalette ACTIVITY = new ShareCoverPalette(
            hex("#0c1712"), hex("#173327"), hex("#4a2f14"),
            rgba(245, 196, 81, 0.48), rgba(245, 196, 81, 0.0),
            rgba(255, 245, 230, 0.10), rgba(255, 245, 230, 0.07),
            rgba(255, 245, 230, 0.07),
            rgba(245, 196, 81, 0.16), rgba(253, 230, 138, 0.45), hex("#fde68a"),
            hex("#f5c451"), hex("#fbbf24"),
            hex("#f3ead7"), hex("#e8dcc4"), hex("#cdbfa5"), hex("#a89b84"),
            hex("#f5c451"), hex("#cdbfa5"));

    private static Color hex(String value) {
        return Color.decode(value);
    }

    private static Color rgba(int red, int green, int blue, double alpha) {
        return new Color(red, green, blue, (int) Math.round(alpha * 255));
    }
}

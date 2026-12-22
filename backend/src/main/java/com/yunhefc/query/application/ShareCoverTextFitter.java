package com.yunhefc.query.application;

import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.util.ArrayList;
import java.util.List;

/**
 * 分享封面文本排版：宽度测量、单行超宽截断与最多 maxLines 行折行（按码点切分，避免拆代理对）。
 */
final class ShareCoverTextFitter {

    private ShareCoverTextFitter() {
    }

    static float textWidth(Font font, FontRenderContext frc, String text) {
        return (float) font.getStringBounds(text, frc).getWidth();
    }

    static String fitText(Font font, FontRenderContext frc, String text, float maxWidth) {
        if (textWidth(font, frc, text) <= maxWidth) {
            return text;
        }
        String left = text;
        while (!left.isEmpty() && textWidth(font, frc, left + "…") > maxWidth) {
            left = left.substring(0, left.offsetByCodePoints(left.length(), -1));
        }
        return left + "…";
    }

    static List<String> wrapText(Font font, FontRenderContext frc, String text,
                                 float maxWidth, int maxLines) {
        List<String> lines = new ArrayList<>();
        if (maxLines <= 0) {
            return lines;
        }
        String rest = text == null ? "" : text;
        while (!rest.isEmpty() && lines.size() < maxLines) {
            if (textWidth(font, frc, rest) <= maxWidth) {
                lines.add(rest);
                rest = "";
                break;
            }
            int codePoints = rest.codePointCount(0, rest.length());
            int cut = codePoints;
            while (cut > 1
                    && textWidth(font, frc, rest.substring(0, rest.offsetByCodePoints(0, cut))) > maxWidth) {
                cut--;
            }
            int end = rest.offsetByCodePoints(0, cut);
            lines.add(rest.substring(0, end));
            rest = rest.substring(end);
        }
        if (!rest.isEmpty() && !lines.isEmpty()) {
            int last = lines.size() - 1;
            lines.set(last, fitText(font, frc, lines.get(last) + rest, maxWidth));
        }
        return lines;
    }
}

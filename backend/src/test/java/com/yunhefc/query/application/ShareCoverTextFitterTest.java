package com.yunhefc.query.application;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ShareCoverTextFitterTest {

    private static final Font FONT = loadFont();
    private static final FontRenderContext FRC =
            new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB).createGraphics().getFontRenderContext();

    private static Font loadFont() {
        try (InputStream in = ShareCoverTextFitterTest.class
                .getResourceAsStream("/fonts/NotoSansSC-Regular.otf")) {
            if (in == null) {
                throw new IllegalStateException("测试字体缺失");
            }
            return Font.createFont(Font.TRUETYPE_FONT, in).deriveFont(32f);
        } catch (Exception ex) {
            throw new IllegalStateException("测试字体加载失败", ex);
        }
    }

    @Test
    void fitTextKeepsShortTextAndTruncatesWithEllipsisWithinWidth() {
        assertThat(ShareCoverTextFitter.fitText(FONT, FRC, "橙队VS兰队", 420f))
                .isEqualTo("橙队VS兰队");

        String longText = "橙队VS兰队".repeat(10);
        String fitted = ShareCoverTextFitter.fitText(FONT, FRC, longText, 420f);

        assertThat(fitted).endsWith("…").isNotEqualTo(longText);
        assertThat(ShareCoverTextFitter.textWidth(FONT, FRC, fitted)).isLessThanOrEqualTo(420f);
    }

    @Test
    void wrapTextReturnsSingleLineWhenItFits() {
        assertThat(ShareCoverTextFitter.wrapText(FONT, FRC, "橙队VS兰队", 420f, 2))
                .containsExactly("橙队VS兰队");
    }

    @Test
    void wrapTextWrapsToMaxLinesAndTruncatesOverflow() {
        String longTitle = "橙队VS兰队".repeat(10);

        List<String> lines = ShareCoverTextFitter.wrapText(FONT, FRC, longTitle, 420f, 2);

        assertThat(lines).hasSize(2);
        assertThat(lines.get(1)).endsWith("…");
        assertThat(String.join("", lines)).isNotEqualTo(longTitle);
        assertThat(lines).allSatisfy(line ->
                assertThat(ShareCoverTextFitter.textWidth(FONT, FRC, line)).isLessThanOrEqualTo(420f));
    }

    @Test
    void wrapTextWithZeroMaxLinesReturnsEmpty() {
        assertThat(ShareCoverTextFitter.wrapText(FONT, FRC, "橙队VS兰队", 420f, 0)).isEmpty();
    }
}

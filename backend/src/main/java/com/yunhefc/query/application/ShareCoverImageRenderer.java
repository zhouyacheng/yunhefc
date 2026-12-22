package com.yunhefc.query.application;

import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;

/**
 * 分享封面 PNG 渲染：按小程序 Canvas 同一版式绘制比赛/活动邀请卡片（5:4 500×400、1:1 500×500）。
 * 中文字体随包携带（Noto Sans SC 子集，OFL 许可），不依赖运行环境字体。
 */
@Component
public class ShareCoverImageRenderer {

    private static final String FONT_RESOURCE = "/fonts/NotoSansSC-Regular.otf";
    private static final Font BASE_FONT = loadFont();
    private static final float MAX_TEXT_WIDTH = 420f;

    /** 版式纵向坐标：5:4 与 Vant/P-140 Canvas 一致，1:1 适度拉开行距。 */
    private record Layout(
            int titleFirstBaseline,
            int titleLineHeight,
            int dateBaseline,
            int timeBaseline,
            int placeBaseline,
            int quotaBaseline,
            int extraBaseline,
            float footerDotY,
            int footerBaseline,
            float ringCenterY) {

        static Layout of(ShareCoverRatio ratio) {
            return switch (ratio) {
                case FIVE_BY_FOUR -> new Layout(126, 42, 222, 250, 280, 308, 330, 365f, 370, 410f);
                case SQUARE -> new Layout(156, 42, 268, 298, 330, 360, 384, 462f, 467, 510f);
            };
        }
    }

    private static Font loadFont() {
        try (InputStream in = ShareCoverImageRenderer.class.getResourceAsStream(FONT_RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("分享封面字体缺失: " + FONT_RESOURCE);
            }
            return Font.createFont(Font.TRUETYPE_FONT, in);
        } catch (FontFormatException | IOException ex) {
            throw new IllegalStateException("分享封面字体加载失败", ex);
        }
    }

    public byte[] render(ShareCoverContent content, ShareCoverPalette palette, ShareCoverRatio ratio) {
        int width = ratio.width();
        int height = ratio.height();
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,
                    RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            Layout layout = Layout.of(ratio);
            drawBackground(g, palette, width, height, layout);
            FontRenderContext frc = g.getFontRenderContext();
            drawHeader(g, frc, content.headerLabel(), palette);
            drawTitle(g, frc, content.title(), palette, layout);
            drawMeta(g, frc, content, palette, layout);
            drawFooter(g, content.hint(), palette, layout);
        } finally {
            g.dispose();
        }
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new UncheckedIOException("分享封面导出失败", ex);
        }
    }

    private static void drawBackground(Graphics2D g, ShareCoverPalette palette,
                                       int width, int height, Layout layout) {
        g.setPaint(new LinearGradientPaint(0f, 0f, width, height,
                new float[]{0f, 0.58f, 1f},
                new Color[]{palette.backgroundFrom(), palette.backgroundMid(), palette.backgroundTo()}));
        g.fillRect(0, 0, width, height);

        g.setPaint(new RadialGradientPaint(new Point2D.Float(440f, -40f), 260f,
                new float[]{0f, 1f},
                new Color[]{palette.glowCenter(), palette.glowEdge()}));
        g.fillRect(0, 0, width, height);

        float cy = layout.ringCenterY();
        g.setStroke(new BasicStroke(2f));
        g.setColor(palette.ringStrong());
        g.draw(new Ellipse2D.Float(430f - 170f, cy - 170f, 340f, 340f));
        g.setColor(palette.ringSoft());
        g.draw(new Ellipse2D.Float(430f - 105f, cy - 105f, 210f, 210f));
        g.setColor(palette.divider());
        g.setStroke(new BasicStroke(1f));
        g.draw(new Line2D.Float(290f, -20f, 290f, height + 20f));
    }

    private static void drawHeader(Graphics2D g, FontRenderContext frc,
                                   String label, ShareCoverPalette palette) {
        RoundRectangle2D pill = new RoundRectangle2D.Float(40f, 32f, 96f, 30f, 30f, 30f);
        g.setColor(palette.pillFill());
        g.fill(pill);
        g.setColor(palette.pillBorder());
        g.setStroke(new BasicStroke(1f));
        g.draw(pill);
        Font labelFont = BASE_FONT.deriveFont(14f);
        drawText(g, labelFont, label, 54f, middleBaseline(g, labelFont, 47f), palette.pillText());

        Font brandFont = BASE_FONT.deriveFont(15f);
        float brandWidth = ShareCoverTextFitter.textWidth(brandFont, frc, "云河FC");
        drawEmphasizedText(g, brandFont, "云河FC", 460f - brandWidth,
                middleBaseline(g, brandFont, 48f), palette.brand(), 0.5f);
    }

    private static void drawTitle(Graphics2D g, FontRenderContext frc, String title,
                                  ShareCoverPalette palette, Layout layout) {
        Font titleFont = BASE_FONT.deriveFont(32f);
        List<String> lines = ShareCoverTextFitter.wrapText(titleFont, frc, title, MAX_TEXT_WIDTH, 2);
        for (int i = 0; i < lines.size(); i++) {
            drawEmphasizedText(g, titleFont, lines.get(i), 40f,
                    layout.titleFirstBaseline() + (float) i * layout.titleLineHeight(),
                    palette.title(), 1.2f);
        }
    }

    private static void drawMeta(Graphics2D g, FontRenderContext frc, ShareCoverContent content,
                                 ShareCoverPalette palette, Layout layout) {
        Font dateFont = BASE_FONT.deriveFont(22f);
        drawEmphasizedText(g, dateFont, content.dateText(), 40f, layout.dateBaseline(),
                palette.metaDate(), 0.6f);

        Font metaFont = BASE_FONT.deriveFont(18f);
        drawText(g, metaFont, content.timeRangeText(), 40f, layout.timeBaseline(), palette.metaText());
        drawText(g, metaFont,
                ShareCoverTextFitter.fitText(metaFont, frc, content.placeText(), MAX_TEXT_WIDTH),
                40f, layout.placeBaseline(), palette.metaText());

        Font quotaFont = BASE_FONT.deriveFont(14f);
        drawText(g, quotaFont,
                ShareCoverTextFitter.fitText(quotaFont, frc, content.quotaText(), MAX_TEXT_WIDTH),
                40f, layout.quotaBaseline(), palette.metaQuota());
        if (content.extraText() != null) {
            Font extraFont = BASE_FONT.deriveFont(12f);
            drawText(g, extraFont, content.extraText(), 40f, layout.extraBaseline(),
                    palette.metaExtra());
        }
    }

    private static void drawFooter(Graphics2D g, String hint, ShareCoverPalette palette, Layout layout) {
        g.setColor(palette.footerDot());
        g.fill(new Ellipse2D.Float(40f, layout.footerDotY() - 4f, 8f, 8f));
        drawText(g, BASE_FONT.deriveFont(14f), hint, 58f, layout.footerBaseline(), palette.footerText());
    }

    private static float middleBaseline(Graphics2D g, Font font, float centerY) {
        FontMetrics metrics = g.getFontMetrics(font);
        return centerY + (metrics.getAscent() - metrics.getDescent()) / 2f;
    }

    private static void drawText(Graphics2D g, Font font, String text, float x, float baseline, Color color) {
        g.setFont(font);
        g.setColor(color);
        g.drawString(text, x, baseline);
    }

    /** 无独立粗体字重：填充 + 同色描边模拟加粗。 */
    private static void drawEmphasizedText(Graphics2D g, Font font, String text, float x, float baseline,
                                           Color color, float boldness) {
        GlyphVector glyphs = font.createGlyphVector(g.getFontRenderContext(), text);
        Shape outline = glyphs.getOutline(x, baseline);
        g.setColor(color);
        g.fill(outline);
        g.setStroke(new BasicStroke(boldness, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(outline);
    }
}

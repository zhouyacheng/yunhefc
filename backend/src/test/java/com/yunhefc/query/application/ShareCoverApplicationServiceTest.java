package com.yunhefc.query.application;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.contracts.activity.ActivityShareCoverSnapshot;
import com.yunhefc.contracts.match.MatchShareCoverSnapshot;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ShareCoverApplicationServiceTest {

    private final ShareCoverImageRenderer renderer = new ShareCoverImageRenderer();

    @Test
    void ratioParserDefaultsOnlyWhenMissingAndRejectsUnknownOrBlankValues() {
        assertThat(ShareCoverRatio.parse(null)).isEqualTo(ShareCoverRatio.FIVE_BY_FOUR);
        assertThat(ShareCoverRatio.parse("5x4")).isEqualTo(ShareCoverRatio.FIVE_BY_FOUR);
        assertThat(ShareCoverRatio.parse("1x1")).isEqualTo(ShareCoverRatio.SQUARE);
        for (String invalid : new String[]{"", " ", "4x3", "5X4"}) {
            assertThatThrownBy(() -> ShareCoverRatio.parse(invalid))
                    .isInstanceOf(BusinessException.class)
                    .extracting(ex -> ((BusinessException) ex).errorCode())
                    .isEqualTo(ErrorCode.VALIDATION_FAILED);
        }
    }

    @Test
    void matchContentMirrorsInviteCoverFacts() {
        ShareCoverContent content = ShareCoverDataService.matchContentOf(match(0));

        assertThat(content.headerLabel()).isEqualTo("比赛邀请");
        assertThat(content.title()).isEqualTo("橙队VS兰队");
        assertThat(content.dateText()).isEqualTo("2026/12/20 周日");
        assertThat(content.timeRangeText()).isEqualTo("11:00–13:00");
        assertThat(content.placeText()).isEqualTo("场地 · 聚龙足球场");
        assertThat(content.quotaText()).isEqualTo("名额 22 / 30 · 报名截止 2026/12/20 00:00");
        assertThat(content.extraText()).isNull();
        assertThat(content.hint()).isEqualTo("查看比赛详情，报名或加入候补");
    }

    @Test
    void matchHintChangesForFinishedAndCancelledMatches() {
        assertThat(ShareCoverDataService.matchContentOf(match(4)).hint()).isEqualTo("查看比赛详情与赛果");
        assertThat(ShareCoverDataService.matchContentOf(match(3)).hint()).isEqualTo("查看比赛详情与赛果");
        assertThat(ShareCoverDataService.matchContentOf(match(2)).hint()).isEqualTo("查看比赛详情");
        assertThat(ShareCoverDataService.matchContentOf(match(6)).hint()).isEqualTo("查看比赛详情");
    }

    @Test
    void matchContentFallsBackWhenFieldsMissing() {
        MatchShareCoverSnapshot sparse = new MatchShareCoverSnapshot(
                1L, " ", null, null, null, null, 0, null, null);

        ShareCoverContent content = ShareCoverDataService.matchContentOf(sparse);

        assertThat(content.title()).isEqualTo("比赛邀请");
        assertThat(content.dateText()).isEqualTo("—");
        assertThat(content.timeRangeText()).isEqualTo("—");
        assertThat(content.placeText()).isEqualTo("场地 · 待定");
        assertThat(content.quotaText()).isEqualTo("名额 0 / — · 报名截止 —");
        assertThat(content.hint()).isEqualTo("查看比赛详情");
    }

    @Test
    void activityContentFormatsCostAndSignupHint() {
        ShareCoverContent open = ShareCoverDataService.activityContentOf(activity(true, new BigDecimal("50")));

        assertThat(open.headerLabel()).isEqualTo("活动邀请");
        assertThat(open.title()).isEqualTo("周末聚餐");
        assertThat(open.dateText()).isEqualTo("2026/11/28 周六");
        assertThat(open.timeRangeText()).isEqualTo("18:00–21:00");
        assertThat(open.placeText()).isEqualTo("地点 · 队内餐厅");
        assertThat(open.quotaText()).isEqualTo("已报名 12 / 50 人 · 报名截止 2026/11/27 20:00");
        assertThat(open.extraText()).isEqualTo("人均 ¥50.00");
        assertThat(open.hint()).isEqualTo("查看活动详情，报名参加");

        ShareCoverContent closed = ShareCoverDataService.activityContentOf(activity(false, null));
        assertThat(closed.extraText()).isNull();
        assertThat(closed.hint()).isEqualTo("查看活动详情");
    }

    @Test
    void timeRangeShowsMonthDayWhenCrossingMidnight() {
        LocalDateTime start = LocalDateTime.of(2026, 12, 4, 22, 0);
        LocalDateTime end = LocalDateTime.of(2026, 12, 5, 2, 0);
        assertThat(ShareCoverDataService.formatTimeRange(start, end)).isEqualTo("22:00–12/05 02:00");
        assertThat(ShareCoverDataService.formatTimeRange(start, null)).isEqualTo("22:00");
    }

    @Test
    void rendererOutputsDecodablePngForBothRatios() throws Exception {
        ShareCoverContent content = ShareCoverDataService.matchContentOf(match());
        byte[] fiveByFour = renderer.render(content, ShareCoverPalette.MATCH, ShareCoverRatio.FIVE_BY_FOUR);
        byte[] square = renderer.render(content, ShareCoverPalette.MATCH, ShareCoverRatio.SQUARE);

        assertPng(fiveByFour, 500, 400);
        assertPng(square, 500, 500);
    }

    @Test
    void cacheHitReturnsStoredPngWithoutLoadingOrRendering() {
        ShareCoverDataService dataService = mock(ShareCoverDataService.class);
        ShareCoverCachePort cachePort = mock(ShareCoverCachePort.class);
        byte[] cached = new byte[]{1, 2, 3};
        when(cachePort.read(new ShareCoverKey(
                ShareCoverKind.MATCH, 1005L, ShareCoverRatio.FIVE_BY_FOUR)))
                .thenReturn(Optional.of(cached));
        ShareCoverApplicationService service =
                new ShareCoverApplicationService(dataService, renderer, cachePort);

        assertThat(service.matchCover(1005L, "5x4")).isSameAs(cached);
        verifyNoInteractions(dataService);
        verify(cachePort, never()).write(any(), any());
    }

    @Test
    void cacheMissRendersAndWritesBack() throws Exception {
        ShareCoverDataService dataService = mock(ShareCoverDataService.class);
        ShareCoverCachePort cachePort = mock(ShareCoverCachePort.class);
        when(cachePort.read(new ShareCoverKey(
                ShareCoverKind.ACTIVITY, 7L, ShareCoverRatio.SQUARE)))
                .thenReturn(Optional.empty());
        when(dataService.activityContent(7L))
                .thenReturn(ShareCoverDataService.activityContentOf(activity(true, new BigDecimal("50"))));
        ShareCoverApplicationService service =
                new ShareCoverApplicationService(dataService, renderer, cachePort);

        byte[] png = service.activityCover(7L, "1x1");

        assertPng(png, 500, 500);
        verify(cachePort).write(eq(new ShareCoverKey(ShareCoverKind.ACTIVITY, 7L, ShareCoverRatio.SQUARE)), eq(png));
    }

    @Test
    void cacheReadAndWriteFailuresFallBackToLiveRender() throws Exception {
        ShareCoverDataService dataService = mock(ShareCoverDataService.class);
        ShareCoverCachePort cachePort = mock(ShareCoverCachePort.class);
        when(cachePort.read(any()))
                .thenThrow(new IllegalStateException("redis down"));
        doThrow(new IllegalStateException("redis down"))
                .when(cachePort).write(any(), any());
        when(dataService.matchContent(1005L)).thenReturn(ShareCoverDataService.matchContentOf(match()));
        ShareCoverApplicationService service =
                new ShareCoverApplicationService(dataService, renderer, cachePort);

        byte[] png = service.matchCover(1005L, null);

        assertPng(png, 500, 400);
    }

    private static void assertPng(byte[] bytes, int width, int height) throws Exception {
        assertThat(bytes).startsWith((byte) 0x89, (byte) 'P', (byte) 'N', (byte) 'G');
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
        assertThat(image).isNotNull();
        assertThat(image.getWidth()).isEqualTo(width);
        assertThat(image.getHeight()).isEqualTo(height);
        long distinctColors = java.util.stream.IntStream.range(0, height)
                .flatMap(y -> java.util.stream.IntStream.range(0, width)
                        .map(x -> image.getRGB(x, y)))
                .distinct()
                .count();
        assertThat(distinctColors).isGreaterThan(100);
    }

    private static MatchShareCoverSnapshot match() {
        return match(0);
    }

    private static MatchShareCoverSnapshot match(int status) {
        return new MatchShareCoverSnapshot(
                1005L,
                "橙队VS兰队",
                LocalDateTime.of(2026, 12, 20, 11, 0),
                LocalDateTime.of(2026, 12, 20, 13, 0),
                "聚龙足球场",
                LocalDateTime.of(2026, 12, 20, 0, 0),
                22,
                30,
                status);
    }

    private static ActivityShareCoverSnapshot activity(boolean signupOpen, BigDecimal cost) {
        return new ActivityShareCoverSnapshot(
                7L,
                "周末聚餐",
                LocalDateTime.of(2026, 11, 28, 18, 0),
                LocalDateTime.of(2026, 11, 28, 21, 0),
                "队内餐厅",
                LocalDateTime.of(2026, 11, 27, 20, 0),
                12,
                50,
                cost,
                signupOpen);
    }
}

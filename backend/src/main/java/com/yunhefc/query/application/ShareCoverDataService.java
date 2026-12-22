package com.yunhefc.query.application;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.contracts.activity.ActivityShareCoverPort;
import com.yunhefc.contracts.activity.ActivityShareCoverSnapshot;
import com.yunhefc.contracts.match.MatchShareCoverPort;
import com.yunhefc.contracts.match.MatchShareCoverSnapshot;
import com.yunhefc.contracts.team.TeamReadPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * 分享封面只读取数（SHR-01/SHR-02）：在只读事务内经各域只读端口读取比赛/活动信息并拼装封面文案；
 * 缓存读写与 PNG 渲染留在事务外（与 P-244 读模型同口径）。
 */
@Service
@RequiredArgsConstructor
public class ShareCoverDataService {

    private static final String[] WEEKDAYS = {"周一", "周二", "周三", "周四", "周五", "周六", "周日"};
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy/MM/dd", Locale.ROOT);
    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm", Locale.ROOT);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
    private static final DateTimeFormatter MONTH_DAY = DateTimeFormatter.ofPattern("MM/dd", Locale.ROOT);

    private final TeamReadPort teamReadPort;
    private final MatchShareCoverPort matchShareCoverPort;
    private final ActivityShareCoverPort activityShareCoverPort;

    @Transactional(readOnly = true)
    public ShareCoverContent matchContent(Long matchId) {
        MatchShareCoverSnapshot match = matchShareCoverPort
                .findForCover(teamReadPort.currentTeamId(), matchId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "比赛不存在"));
        return matchContentOf(match);
    }

    @Transactional(readOnly = true)
    public ShareCoverContent activityContent(Long activityId) {
        ActivityShareCoverSnapshot activity = activityShareCoverPort
                .findForCover(teamReadPort.currentTeamId(), activityId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "活动不存在"));
        return activityContentOf(activity);
    }

    static ShareCoverContent matchContentOf(MatchShareCoverSnapshot match) {
        String capacity = match.capacity() == null ? "—" : String.valueOf(match.capacity());
        String hint;
        if (match.signupOpen()) {
            hint = "查看比赛详情，报名或加入候补";
        } else if (match.inProgressOrFinished()) {
            hint = "查看比赛详情与赛果";
        } else {
            hint = "查看比赛详情";
        }
        return new ShareCoverContent(
                "比赛邀请",
                blankTo(match.title(), "比赛邀请"),
                formatDate(match.startAt()),
                formatTimeRange(match.startAt(), match.endAt()),
                "场地 · " + blankTo(match.venue(), "待定"),
                "名额 " + match.confirmedCount() + " / " + capacity
                        + " · 报名截止 " + formatDateTime(match.signupDeadline()),
                null,
                hint);
    }

    static ShareCoverContent activityContentOf(ActivityShareCoverSnapshot activity) {
        String capacity = activity.capacity() == null ? "—" : String.valueOf(activity.capacity());
        String cost = activity.costPerPerson() == null
                ? null
                : "人均 ¥" + activity.costPerPerson().setScale(2, RoundingMode.HALF_UP).toPlainString();
        return new ShareCoverContent(
                "活动邀请",
                blankTo(activity.title(), "活动邀请"),
                formatDate(activity.startAt()),
                formatTimeRange(activity.startAt(), activity.endAt()),
                "地点 · " + blankTo(activity.location(), "待定"),
                "已报名 " + activity.signupCount() + " / " + capacity
                        + " 人 · 报名截止 " + formatDateTime(activity.signupDeadline()),
                cost,
                activity.signupOpen() ? "查看活动详情，报名参加" : "查看活动详情");
    }

    private static String blankTo(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    static String formatDate(LocalDateTime time) {
        if (time == null) {
            return "—";
        }
        return DATE.format(time) + " " + WEEKDAYS[time.getDayOfWeek().getValue() - 1];
    }

    static String formatDateTime(LocalDateTime time) {
        return time == null ? "—" : DATE_TIME.format(time);
    }

    static String formatTimeRange(LocalDateTime start, LocalDateTime end) {
        if (start == null) {
            return "—";
        }
        String startTime = TIME.format(start);
        if (end == null) {
            return startTime;
        }
        String endTime = TIME.format(end);
        if (start.toLocalDate().equals(end.toLocalDate())) {
            return startTime + "–" + endTime;
        }
        return startTime + "–" + MONTH_DAY.format(end) + " " + endTime;
    }
}

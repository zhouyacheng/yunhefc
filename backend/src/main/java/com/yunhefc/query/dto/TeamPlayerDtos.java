package com.yunhefc.query.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class TeamPlayerDtos {

    private TeamPlayerDtos() {
    }

    public record TeamPlayersView(List<TeamPlayerView> items, long total) {
    }

    /**
     * PLR-10 个人比赛数据：公开球员身份与所选赛季逐场记录，不分页。
     */
    public record PlayerMatchesView(
            PlayerIdentityView player,
            String season,
            List<PlayerMatchView> items) {
    }

    public record PlayerIdentityView(
            Long id,
            String name,
            Integer jersey,
            Integer position,
            String positionLabel,
            Integer secondaryPosition,
            String secondaryPositionLabel,
            Integer thirdPosition,
            String thirdPositionLabel,
            String region,
            String remark,
            String avatarUrl,
            BigDecimal skill) {
    }

    public record PlayerMatchView(
            Long matchId,
            LocalDateTime startAt,
            String season,
            Integer seasonMatchNo,
            Integer totalMatchNo,
            String homeTeamName,
            String awayTeamName,
            Integer scoreHome,
            Integer scoreAway,
            int goals,
            int assists) {
    }

    public record TeamPlayerView(
            Long id,
            String name,
            Integer jersey,
            Integer position,
            String positionLabel,
            Integer secondaryPosition,
            String secondaryPositionLabel,
            Integer thirdPosition,
            String thirdPositionLabel,
            String region,
            String remark,
            String avatarUrl,
            BigDecimal skill,
            Integer type,
            String typeLabel,
            int appearances,
            int matchCount) {
    }
}

package com.yunhefc.query.dto;

import java.math.BigDecimal;
import java.util.List;

public final class TeamPlayerDtos {

    private TeamPlayerDtos() {
    }

    public record TeamPlayersView(List<TeamPlayerView> items, long total) {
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
            int appearances) {
    }
}

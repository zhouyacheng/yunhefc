package com.yunhefc.query.application;

import com.yunhefc.contracts.player.PlayerPublicSnapshot;
import com.yunhefc.contracts.player.Position;
import com.yunhefc.infra.storage.ImageUrlSigner;
import com.yunhefc.query.dto.TeamPlayerDtos.PlayerIdentityView;
import com.yunhefc.query.dto.TeamPlayerDtos.TeamPlayerView;

import java.math.BigDecimal;

/**
 * 球员公开视图的共享字段映射：位置 code 与 label 只在此时计算。
 */
final class PlayerViewFields {

    private PlayerViewFields() {
    }

    record Positions(
            Integer position,
            String positionLabel,
            Integer secondaryPosition,
            String secondaryPositionLabel,
            Integer thirdPosition,
            String thirdPositionLabel) {
    }

    record Profile(
            Long id,
            String name,
            Integer jersey,
            Positions positions,
            String region,
            String remark,
            String avatarUrl,
            BigDecimal skill) {
    }

    static Positions positions(PlayerPublicSnapshot player) {
        Position primary = Position.of(player.position());
        return new Positions(
                primary.code(),
                primary.label(),
                player.secondaryPosition(),
                Position.labelOf(player.secondaryPosition()),
                player.thirdPosition(),
                Position.labelOf(player.thirdPosition()));
    }

    static Profile profile(PlayerPublicSnapshot player, ImageUrlSigner imageUrlSigner) {
        return new Profile(
                player.id(),
                player.name(),
                player.jersey(),
                positions(player),
                player.region(),
                player.remark(),
                imageUrlSigner.signAvatar(player.avatarUrl()),
                player.skill());
    }

    static PlayerIdentityView identity(Profile profile) {
        Positions positions = profile.positions();
        return new PlayerIdentityView(
                profile.id(),
                profile.name(),
                profile.jersey(),
                positions.position(),
                positions.positionLabel(),
                positions.secondaryPosition(),
                positions.secondaryPositionLabel(),
                positions.thirdPosition(),
                positions.thirdPositionLabel(),
                profile.region(),
                profile.remark(),
                profile.avatarUrl(),
                profile.skill());
    }

    static TeamPlayerView teamPlayer(
            Profile profile, Integer type, String typeLabel, int appearances, int matchCount) {
        Positions positions = profile.positions();
        return new TeamPlayerView(
                profile.id(),
                profile.name(),
                profile.jersey(),
                positions.position(),
                positions.positionLabel(),
                positions.secondaryPosition(),
                positions.secondaryPositionLabel(),
                positions.thirdPosition(),
                positions.thirdPositionLabel(),
                profile.region(),
                profile.remark(),
                profile.avatarUrl(),
                profile.skill(),
                type,
                typeLabel,
                appearances,
                matchCount);
    }
}

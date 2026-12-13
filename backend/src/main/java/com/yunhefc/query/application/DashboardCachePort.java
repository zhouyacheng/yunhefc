package com.yunhefc.query.application;

import com.yunhefc.query.dto.TeamDashboardDtos.DashboardDataView;

import java.util.Optional;

/**
 * 球队看板缓存端口：application 定义，infrastructure 实现。
 */
public interface DashboardCachePort {

    Optional<DashboardDataView> read(Long teamId);

    void write(Long teamId, DashboardDataView data);
}

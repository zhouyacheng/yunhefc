package com.yunhefc.contracts.settings;

/**
 * 球队看板图表显隐的只读端口；配置项缺失时返回全部展示。
 */
public interface DashboardChartSettingsPort {

    DashboardChartSettings load(Long teamId);
}

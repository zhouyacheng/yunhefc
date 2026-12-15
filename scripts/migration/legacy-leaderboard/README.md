# 旧系统排行榜迁移

只迁移 2024-01-01 至 2026-11-22 的出场、进球、助攻到新系统排行榜。2024/2025 进入历史累计，2026 进入当前赛季并与已有数据相加。不迁移比赛、球员和其他统计。

起止日期、球队和 source 只在 `00_params.sql` 中维护；每条命令先加载它，再执行对应脚本：

```bash
cat 00_params.sql 02_preflight_old.sql | mysql ... football_manager
```

## 前置

- 在隔离实例恢复旧库，只执行只读 SQL，不启动旧 Node 服务。
- 新库已执行 V40；目标环境写入已获人工确认。
- 新系统在旧数据区间内没有任何未删除比赛，否则立即停止，不能按数字直接相减。

## 步骤（每条都在加载 `00_params.sql` 后执行）

1. 旧库预检：`02_preflight_old.sql`。同名比赛、重复报名、孤立行、无效球员、空日期任一有结果都先人工处理。
2. 旧库提取：`01_extract_old.sql` 导出 `old_stats.csv`（`legacy_player_id,legacy_name,season,appearances,goals,assists`）。
3. 新库导出球员：`05_export_new_players.sql` 导出 `new_players.csv`。
4. 人工生成 `mapping.csv`，列为 `legacy_player_id,player_id,decision,reason`。`decision=include` 必须填正式且账号 ACTIVE 的 `player_id`；不迁移的球员写 `decision=exclude` 并填原因。未列出的旧球员会直接报错，不会静默丢弃。
5. 新库预检：`03_overlap_new.sql`。有结果就停止。
6. 生成并审阅（只生成文件，不连接数据库）：

   ```bash
   python3 build_import_sql.py --stats old_stats.csv --mapping mapping.csv \
     --players new_players.csv --team-id 1 \
     --sql-out import.sql --report-out migration-report.csv
   ```

   `migration-report.csv` 是逐球员逐赛季的迁移与排除清单；目标球员不存在、非正式或账号非 ACTIVE 会中止生成。
7. 人工审阅 `import.sql` 与报告后执行：`cat 00_params.sql import.sql | mysql ... yunhefc`。脚本先删除同 source 旧行再整批写入，缩小批次或改映射不会留残行。
8. 核对：当前赛季 = 新系统汇总 + 2026 导入；历史累计 = 2024 + 2025 导入；生涯 = 当前 + 历史；其他统计页面不变；等待两轮汇总任务后数字仍不变。
9. 回滚：加载 `00_params.sql` 后执行 `04_rollback.sql`。

数据、映射和报告放 `.scratch/legacy-stats-migration/`，不提交。

#!/usr/bin/env python3
"""校验旧库统计、人工映射与新库球员清单，生成整批替换 SQL 和迁移报告。"""
import argparse
import csv
import re
import sys
from collections import defaultdict
from pathlib import Path


def read_rows(path):
    with open(path, newline="", encoding="utf-8") as f:
        return list(csv.DictReader(f))


def source_from_params():
    text = Path(__file__).with_name("00_params.sql").read_text(encoding="utf-8")
    match = re.search(r"SET @source = '([^']+)'", text)
    if not match:
        sys.exit("00_params.sql 缺少 @source")
    return match.group(1)


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--stats", required=True)
    p.add_argument("--mapping", required=True)
    p.add_argument("--players", required=True)
    p.add_argument("--team-id", required=True, type=int)
    p.add_argument("--sql-out", required=True)
    p.add_argument("--report-out", required=True)
    a = p.parse_args()
    source = source_from_params()

    players = {}
    for row in read_rows(a.players):
        players[int(row["id"])] = row

    mapping = {}
    for row in read_rows(a.mapping):
        old = int(row["legacy_player_id"])
        if old in mapping:
            sys.exit(f"映射重复: {old}")
        decision = (row.get("decision") or "").strip().lower()
        raw_new = (row.get("player_id") or "").strip()
        if not decision:
            decision = "include" if raw_new else ""
        if decision not in {"include", "exclude"}:
            sys.exit(f"映射 {old} 的 decision 必须为 include 或 exclude")
        if decision == "include" and not raw_new:
            sys.exit(f"映射 {old} 选择 include 但缺少 player_id")
        if decision == "exclude" and raw_new:
            sys.exit(f"映射 {old} 选择 exclude 时不得填写 player_id")
        mapping[old] = {
            "decision": decision,
            "player_id": int(raw_new) if raw_new else None,
            "reason": (row.get("reason") or "").strip(),
        }

    for old, item in mapping.items():
        if item["decision"] != "include":
            continue
        player = players.get(item["player_id"])
        if not player:
            sys.exit(f"映射 {old} 的目标球员不存在: {item['player_id']}")
        if int(player["team_id"]) != a.team_id:
            sys.exit(f"映射 {old} 的目标球员不属于球队 {a.team_id}")
        if int(player["type"]) != 1 or int(player["is_deleted"]) != 0 \
                or int(player["account_status"]) != 1:
            sys.exit(f"映射 {old} 的目标球员不是正式且账号 ACTIVE: {item['player_id']}")

    totals = defaultdict(lambda: [0, 0, 0])
    report = []
    missing = set()
    for row in read_rows(a.stats):
        old = int(row["legacy_player_id"])
        season = row["season"]
        if season not in {"HIST", "2026"}:
            sys.exit(f"赛季越界: {old} {season}")
        values = [int(row[k]) for k in ("appearances", "goals", "assists")]
        if any(v < 0 for v in values):
            sys.exit(f"负数指标: {old} {season}")
        item = mapping.get(old)
        if not item:
            missing.add(old)
            continue
        entry = {"legacy_player_id": old, "legacy_name": row["legacy_name"],
                 "season": season, **dict(zip(("appearances", "goals", "assists"), values)),
                 "decision": item["decision"], "player_id": item["player_id"] or "",
                 "reason": item["reason"]}
        report.append(entry)
        if item["decision"] == "include":
            key = (item["player_id"], season)
            totals[key] = [x + y for x, y in zip(totals[key], values)]

    if missing:
        sys.exit("映射文件缺少以下旧球员（排除也要显式写 exclude）: "
                 + ",".join(map(str, sorted(missing))))

    with open(a.report_out, "w", newline="", encoding="utf-8") as f:
        writer = csv.DictWriter(f, fieldnames=list(report[0].keys()) if report else
                                ["legacy_player_id", "decision", "reason"])
        writer.writeheader()
        writer.writerows(report)

    with open(a.sql_out, "w", encoding="utf-8") as f:
        f.write("-- 需先加载 00_params.sql；整批替换同 source，不再保留上次映射的残留行。\n")
        f.write("START TRANSACTION;\n")
        f.write("DELETE FROM player_stats_import WHERE team_id = @team_id AND source = @source;\n")
        for (player_id, season), (appearances, goals, assists) in sorted(totals.items()):
            legacy_ids = ",".join(str(old) for old, item in sorted(mapping.items())
                                  if item["decision"] == "include" and item["player_id"] == player_id)
            f.write(
                "INSERT INTO player_stats_import (team_id, player_id, season, source, "
                "legacy_player_id, appearances, goals, assists) VALUES "
                f"(@team_id, {player_id}, '{season}', '{source}', '{legacy_ids}', "
                f"{appearances}, {goals}, {assists});\n")
        f.write("COMMIT;\n")


if __name__ == "__main__":
    main()

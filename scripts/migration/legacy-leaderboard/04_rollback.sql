DELETE FROM player_stats_import
WHERE team_id = @team_id AND source = 'legacy_leaderboard_2024_2026';

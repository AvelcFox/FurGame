package com.puffspark.furgame.bed;

import com.puffspark.furgame.adapter.ServerAdapter;
import com.puffspark.furgame.team.TeamData;
import com.puffspark.furgame.team.TeamManager;

import java.util.UUID;

/**
 * Tracks vanilla beds for each team and handles bed destruction logic.
 */
public class BedManager {
    private final TeamManager teamManager;
    private final ServerAdapter adapter;
    private com.puffspark.furgame.stats.MatchStatsManager statsManager;

    public BedManager(TeamManager teamManager, ServerAdapter adapter) {
        this.teamManager = teamManager;
        this.adapter = adapter;
    }

    public void setStatsManager(com.puffspark.furgame.stats.MatchStatsManager statsManager) {
        this.statsManager = statsManager;
    }

    public boolean isBedAlive(String teamId) {
        TeamData team = teamManager.getTeam(teamId);
        return team != null && team.isBedAlive();
    }

    /**
     * Called when a team's bed is destroyed.
     * Living players continue playing; respawn is revoked upon subsequent deaths.
     */
    public boolean destroyBed(String teamId, UUID breakerId) {
        TeamData team = teamManager.getTeam(teamId);
        if (team == null || !team.isBedAlive()) {
            return false;
        }

        team.setBedAlive(false);

        String teamName = team.getDisplayName();
        String breakerName = (breakerId != null && adapter != null) ? adapter.getPlayerName(breakerId) : null;
        if (breakerName == null || breakerName.isBlank()) {
            breakerName = "Противник";
        }

        // Broadcast localized title and sound (classic bedwars dragon growl + thunder)
        adapter.broadcastTitle("§c§lКРОВАТЬ РАЗБИТА!", "§fКоманда §e" + teamName + " §fпотеряла кровать", 10, 70, 20);
        adapter.broadcastMessage("§c🛏 §fИгрок §e" + breakerName + " §cразрушил кровать команды §e" + teamName + "§7! Возрождение отключено.");
        adapter.playSound("entity.ender_dragon.growl", 1.2f, 1.1f);
        adapter.playSound("entity.lightning_bolt.thunder", 1.4f, 0.9f);

        // Record in match stats if available
        com.puffspark.furgame.stats.MatchStatsManager stats = this.statsManager;
        if (stats == null && com.puffspark.furgame.FurGameServer.getInstance() != null) {
            stats = com.puffspark.furgame.FurGameServer.getInstance().getStatsManager();
        }
        if (stats != null && breakerId != null) {
            TeamData breakerTeam = teamManager != null ? teamManager.getPlayerTeam(breakerId) : null;
            stats.recordBedBreak(breakerId, breakerName, breakerTeam != null ? breakerTeam.getId() : null);
        }

        return true;
    }

    public void reset() {
        for (TeamData team : teamManager.getAllTeams()) {
            team.setBedAlive(true);
        }
    }

    private static final String[] TEAM_COLORS = {
        "red", "blue", "green", "yellow",
        "gold", "dark_purple", "aqua", "light_purple"
    };

    /**
     * Physically spawns and places the vanilla bed blocks for all teams in the game world.
     */
    public void spawnAllBeds(String gameWorld) {
        if (teamManager == null) return;
        for (TeamData team : teamManager.getAllTeams()) {
            int idx = team.getIndex();
            String color = (idx >= 0 && idx < TEAM_COLORS.length) ? TEAM_COLORS[idx] : "red";
            var pos = team.getBedPosition();
            adapter.placeTeamBed(gameWorld, (int) Math.floor(pos.x()), 65, (int) Math.floor(pos.z()), color);
        }
    }
}

package com.puffspark.furgame.team;

import com.puffspark.furgame.config.FurGameConfig;
import com.puffspark.furgame.config.TeamConfig;
import com.puffspark.furgame.territory.TerritoryBoundary;
import com.puffspark.furgame.territory.Vec2d;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages 8 teams, player assignments, roster validation, and elimination state.
 */
public class TeamManager {
    public static final int TEAM_COUNT = 8;
    public static final int PLAYERS_PER_TEAM = 4;

    private final Map<String, TeamData> teams = new LinkedHashMap<>();
    private final Map<UUID, String> playerToTeam = new ConcurrentHashMap<>();

    public TeamManager(FurGameConfig config, TerritoryBoundary boundary) {
        initializeTeams(config, boundary);
    }

    private void initializeTeams(FurGameConfig config, TerritoryBoundary boundary) {
        teams.clear();
        playerToTeam.clear();

        for (int i = 0; i < TEAM_COUNT; i++) {
            String teamId = "team_" + (i + 1);
            Vec2d basePos;
            Vec2d bedPos;

            double bedY = 65.0;
            // Check if specific coordinates are in config
            TeamConfig tc = config != null ? config.getTeamConfig(teamId) : null;
            if (tc != null) {
                basePos = new Vec2d(tc.getSpawnX(), tc.getSpawnZ());
                bedPos = new Vec2d(tc.getBedX(), tc.getBedZ());
                bedY = tc.getBedY();
            } else {
                // Default based on boundary bisector and base radius
                basePos = boundary.getBasePosition(i, 130.0);
                bedPos = new Vec2d(basePos.x() + 1.0, basePos.z() + 1.0);
            }

            String displayName = (tc != null) ? tc.getName() : null;
            String color = (tc != null) ? tc.getColor() : null;
            TeamData data = new TeamData(teamId, i, basePos, bedPos, bedY, displayName, color);
            if (tc != null) {
                data.setSpawnY(tc.getSpawnY());
                data.setSpawnYaw(tc.getSpawnYaw());
                data.setSpawnPitch(tc.getSpawnPitch());
                if (tc.hasCustomShop()) {
                    data.setShop(tc.getShopX(), tc.getShopY(), tc.getShopZ(), tc.getShopYaw() != null ? tc.getShopYaw() : 0.0f);
                }
            }
            teams.put(teamId, data);
        }
    }

    public synchronized boolean updateTeamSpawn(String teamId, double x, double y, double z, float yaw, float pitch) {
        FurGameConfig config = com.puffspark.furgame.FurGameServer.getInstance() != null ? com.puffspark.furgame.FurGameServer.getInstance().getConfig() : null;
        return updateTeamSpawn(teamId, x, y, z, yaw, pitch, config);
    }

    public synchronized boolean updateTeamSpawn(String teamId, double x, double y, double z, float yaw, float pitch, FurGameConfig config) {
        TeamData team = teams.get(teamId);
        if (team == null) return false;
        team.setSpawn(x, y, z, yaw, pitch);
        if (config != null) {
            TeamConfig tc = config.getTeamConfig(teamId);
            if (tc != null) {
                tc.setSpawnX(x);
                tc.setSpawnY(y);
                tc.setSpawnZ(z);
                tc.setSpawnYaw(yaw);
                tc.setSpawnPitch(pitch);
            }
        }
        return true;
    }

    public synchronized boolean updateTeamBed(String teamId, double x, double y, double z) {
        FurGameConfig config = com.puffspark.furgame.FurGameServer.getInstance() != null ? com.puffspark.furgame.FurGameServer.getInstance().getConfig() : null;
        return updateTeamBed(teamId, x, y, z, config);
    }

    public synchronized boolean updateTeamBed(String teamId, double x, double y, double z, FurGameConfig config) {
        TeamData team = teams.get(teamId);
        if (team == null) return false;
        team.setBed(x, y, z);
        if (config != null) {
            TeamConfig tc = config.getTeamConfig(teamId);
            if (tc != null) {
                tc.setBedX((int) Math.floor(x));
                tc.setBedY((int) Math.floor(y));
                tc.setBedZ((int) Math.floor(z));
            }
        }
        return true;
    }

    public synchronized boolean updateTeamShop(String teamId, double x, double y, double z, float yaw) {
        FurGameConfig config = com.puffspark.furgame.FurGameServer.getInstance() != null ? com.puffspark.furgame.FurGameServer.getInstance().getConfig() : null;
        return updateTeamShop(teamId, x, y, z, yaw, config);
    }

    public synchronized boolean updateTeamShop(String teamId, double x, double y, double z, float yaw, FurGameConfig config) {
        TeamData team = teams.get(teamId);
        if (team == null) return false;
        team.setShop(x, y, z, yaw);
        if (config != null) {
            TeamConfig tc = config.getTeamConfig(teamId);
            if (tc != null) {
                tc.setShopX(x);
                tc.setShopY(y);
                tc.setShopZ(z);
                tc.setShopYaw(yaw);
            }
        }
        return true;
    }

    public TeamData getTeam(String teamId) {
        return teams.get(teamId);
    }

    public TeamData getTeamByIndex(int index) {
        for (TeamData team : teams.values()) {
            if (team.getIndex() == index) {
                return team;
            }
        }
        return null;
    }

    public Collection<TeamData> getAllTeams() {
        return Collections.unmodifiableCollection(teams.values());
    }

    public String getPlayerTeamId(UUID playerId) {
        return playerToTeam.get(playerId);
    }

    public TeamData getPlayerTeam(UUID playerId) {
        String teamId = playerToTeam.get(playerId);
        return teamId != null ? teams.get(teamId) : null;
    }

    public synchronized boolean assignPlayer(UUID playerId, String teamId) {
        TeamData targetTeam = teams.get(teamId);
        if (targetTeam == null) return false;

        // If player already in another team, leave first
        String currentTeamId = playerToTeam.get(playerId);
        if (currentTeamId != null) {
            TeamData currentTeam = teams.get(currentTeamId);
            if (currentTeam != null) {
                currentTeam.removePlayer(playerId);
            }
            playerToTeam.remove(playerId);
        }

        if (targetTeam.addPlayer(playerId)) {
            playerToTeam.put(playerId, teamId);
            return true;
        }
        return false;
    }

    public synchronized boolean removePlayer(UUID playerId) {
        String teamId = playerToTeam.remove(playerId);
        if (teamId != null) {
            TeamData team = teams.get(teamId);
            if (team != null) {
                return team.removePlayer(playerId);
            }
        }
        return false;
    }

    public synchronized boolean joinTeam(String teamId, UUID playerId) {
        return assignPlayer(playerId, teamId);
    }

    public synchronized boolean leaveTeam(UUID playerId) {
        return removePlayer(playerId);
    }

    public int getActiveTeamsCount() {
        int count = 0;
        for (TeamData team : teams.values()) {
            if (!team.isEliminated()) {
                count++;
            }
        }
        return count;
    }

    public List<TeamData> getActiveTeams() {
        List<TeamData> active = new ArrayList<>();
        for (TeamData team : teams.values()) {
            if (!team.isEliminated()) {
                active.add(team);
            }
        }
        return active;
    }

    public boolean areTeammates(UUID player1, UUID player2) {
        if (player1 == null || player2 == null) return false;
        if (player1.equals(player2)) return true;
        String t1 = getPlayerTeamId(player1);
        String t2 = getPlayerTeamId(player2);
        return t1 != null && t1.equals(t2);
    }

    public void resetMatchState() {
        for (TeamData team : teams.values()) {
            team.reset();
        }
    }
}

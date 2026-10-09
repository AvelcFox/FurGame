package com.puffspark.furgame.config;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Root configuration model for FurGame.
 * Fully decoupled from runtime state.
 */
public class FurGameConfig {
    private WorldBorderConfig worldBorder = new WorldBorderConfig(0.0, 0.0, 380.0);
    private double baseDistance = 200.0;
    private PhaseConfig phases = new PhaseConfig(10, 2700, 30);
    private LobbyConfig lobby = new LobbyConfig("furgame:lobby", 0.5, 65.0, 0.5, 0.0f, 0.0f);
    private String gameDimension = "minecraft:overworld";
    private boolean disableTrialChambers = true;
    private boolean autoGenerateBeds = false;
    private boolean autoSpawnShopkeepers = false;
    private boolean tacticalItemsEnabled = true;
    private boolean topCompassEnabled = false;
    private boolean disableNether = true;
    private boolean disablePotions = true;
    private boolean racesEnabled = true;
    private Map<String, String> playerRaces = new HashMap<>();
    public enum InventoryKeepMode {
        KEEP_ALL,
        BEDWARS,
        FULL_DROP
    }

    private InventoryKeepMode inventoryKeepMode = InventoryKeepMode.KEEP_ALL;
    private int maxPlayersPerTeam = 4;
    private int totalTeams = 8;
    private List<TeamConfig> teams = new ArrayList<>();

    public FurGameConfig() {
        populateDefaultTeams();
    }

    public static FurGameConfig createDefault() {
        FurGameConfig config = new FurGameConfig();
        return config;
    }

    private void populateDefaultTeams() {
        teams.clear();
        String[] teamNames = {
            "Красные", "Синие", "Зелёные", "Жёлтые",
            "Оранжевые", "Фиолетовые", "Голубые", "Розовые"
        };
        String[] teamColors = {
            "red", "blue", "green", "yellow",
            "gold", "dark_purple", "aqua", "light_purple"
        };

        for (int i = 0; i < totalTeams; i++) {
            double angleDeg = i * 45.0;
            double angleRad = Math.toRadians(angleDeg);
            double x = Math.round(baseDistance * Math.cos(angleRad));
            double z = Math.round(baseDistance * Math.sin(angleRad));
            // Spawn point at base
            double spawnX = x + 0.5;
            double spawnY = 65.0;
            double spawnZ = z + 0.5;
            // Bed coordinates next to spawn
            int bedX = (int) Math.floor(x);
            int bedY = 65;
            int bedZ = (int) Math.floor(z);

            // Facing towards center (0, 0)
            float yaw = (float) Math.toDegrees(Math.atan2(-x, z));

            TeamConfig teamConfig = new TeamConfig(
                "team_" + (i + 1),
                teamNames[i],
                teamColors[i],
                i,
                angleDeg,
                spawnX,
                spawnY,
                spawnZ,
                yaw,
                0.0f,
                bedX,
                bedY,
                bedZ
            );
            teams.add(teamConfig);
        }
    }

    public WorldBorderConfig getWorldBorder() {
        return worldBorder;
    }

    public void setWorldBorder(WorldBorderConfig worldBorder) {
        this.worldBorder = worldBorder;
    }

    public double getBaseDistance() {
        return baseDistance;
    }

    public void setBaseDistance(double baseDistance) {
        this.baseDistance = baseDistance;
    }

    public PhaseConfig getPhases() {
        return phases;
    }

    public void setPhases(PhaseConfig phases) {
        this.phases = phases;
    }

    public LobbyConfig getLobby() {
        return lobby;
    }

    public void setLobby(LobbyConfig lobby) {
        this.lobby = lobby;
    }

    public String getGameDimension() {
        return gameDimension;
    }

    public void setGameDimension(String gameDimension) {
        this.gameDimension = gameDimension;
    }

    public boolean isDisableTrialChambers() {
        return disableTrialChambers;
    }

    public void setDisableTrialChambers(boolean disableTrialChambers) {
        this.disableTrialChambers = disableTrialChambers;
    }

    public boolean isAutoGenerateBeds() {
        return autoGenerateBeds;
    }

    public void setAutoGenerateBeds(boolean autoGenerateBeds) {
        this.autoGenerateBeds = autoGenerateBeds;
    }

    public boolean isDisableNether() {
        return disableNether;
    }

    public void setDisableNether(boolean disableNether) {
        this.disableNether = disableNether;
    }

    public boolean isDisablePotions() {
        return disablePotions;
    }

    public void setDisablePotions(boolean disablePotions) {
        this.disablePotions = disablePotions;
    }

    public boolean isRacesEnabled() {
        return racesEnabled;
    }

    public void setRacesEnabled(boolean racesEnabled) {
        this.racesEnabled = racesEnabled;
    }

    public Map<String, String> getPlayerRaces() {
        return playerRaces;
    }

    public void setPlayerRaces(Map<String, String> playerRaces) {
        this.playerRaces = playerRaces;
    }

    public int getMaxPlayersPerTeam() {
        return maxPlayersPerTeam;
    }

    public void setMaxPlayersPerTeam(int maxPlayersPerTeam) {
        this.maxPlayersPerTeam = maxPlayersPerTeam;
    }

    public int getTotalTeams() {
        return totalTeams;
    }

    public void setTotalTeams(int totalTeams) {
        this.totalTeams = totalTeams;
    }

    public List<TeamConfig> getTeams() {
        return teams;
    }

    public void setTeams(List<TeamConfig> teams) {
        this.teams = teams;
    }

    public TeamConfig getTeamConfig(String teamId) {
        for (TeamConfig team : teams) {
            if (team.getId().equalsIgnoreCase(teamId)) {
                return team;
            }
        }
        return null;
    }

    public TeamConfig getTeamConfigBySector(int sectorIndex) {
        for (TeamConfig team : teams) {
            if (team.getSectorIndex() == sectorIndex) {
                return team;
            }
        }
        return null;
    }

    public InventoryKeepMode getInventoryKeepMode() {
        return inventoryKeepMode != null ? inventoryKeepMode : InventoryKeepMode.KEEP_ALL;
    }

    public void setInventoryKeepMode(InventoryKeepMode inventoryKeepMode) {
        this.inventoryKeepMode = inventoryKeepMode;
    }

    public boolean isAutoSpawnShopkeepers() {
        return autoSpawnShopkeepers;
    }

    public void setAutoSpawnShopkeepers(boolean autoSpawnShopkeepers) {
        this.autoSpawnShopkeepers = autoSpawnShopkeepers;
    }

    public boolean isTacticalItemsEnabled() {
        return tacticalItemsEnabled;
    }

    public void setTacticalItemsEnabled(boolean tacticalItemsEnabled) {
        this.tacticalItemsEnabled = tacticalItemsEnabled;
    }

    public boolean isTopCompassEnabled() {
        return topCompassEnabled;
    }

    public void setTopCompassEnabled(boolean topCompassEnabled) {
        this.topCompassEnabled = topCompassEnabled;
    }
}

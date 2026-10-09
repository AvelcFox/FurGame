package com.puffspark.furgame.config;

/**
 * Phase duration configurations.
 */
public class PhaseConfig {
    private long startingDurationSeconds = 10;
    private long preparationDurationSeconds = 2700; // 45 minutes
    private long finishedDurationSeconds = 30;

    public PhaseConfig() {}

    public PhaseConfig(long startingDurationSeconds, long preparationDurationSeconds, long finishedDurationSeconds) {
        this.startingDurationSeconds = startingDurationSeconds;
        this.preparationDurationSeconds = preparationDurationSeconds;
        this.finishedDurationSeconds = finishedDurationSeconds;
    }

    public long getStartingDurationSeconds() {
        return startingDurationSeconds;
    }

    public void setStartingDurationSeconds(long startingDurationSeconds) {
        this.startingDurationSeconds = startingDurationSeconds;
    }

    public long getPreparationDurationSeconds() {
        return preparationDurationSeconds;
    }

    public void setPreparationDurationSeconds(long preparationDurationSeconds) {
        this.preparationDurationSeconds = preparationDurationSeconds;
    }

    public long getFinishedDurationSeconds() {
        return finishedDurationSeconds;
    }

    public void setFinishedDurationSeconds(long finishedDurationSeconds) {
        this.finishedDurationSeconds = finishedDurationSeconds;
    }
}

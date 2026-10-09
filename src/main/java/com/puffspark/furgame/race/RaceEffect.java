package com.puffspark.furgame.race;

/**
 * Represents a status effect applied as part of a furry race's passive/active perks.
 */
public record RaceEffect(String effectId, int amplifier, String displayDescription) {
    public RaceEffect(String effectId, int amplifier) {
        this(effectId, amplifier, "");
    }
}

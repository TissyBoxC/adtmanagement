package io.github.tissyboxc.adtmanagement.template;

public record EnvironmentRule(
        boolean lockTime,
        long fixedTime,
        boolean lockWeather,
        boolean raining,
        boolean thundering
) {
    public EnvironmentRule {
        fixedTime = Math.floorMod(fixedTime, 24000L);
    }

    public static EnvironmentRule natural() {
        return new EnvironmentRule(false, 6000L, false, false, false);
    }
}

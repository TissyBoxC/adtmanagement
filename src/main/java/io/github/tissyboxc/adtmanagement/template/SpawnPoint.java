package io.github.tissyboxc.adtmanagement.template;

public record SpawnPoint(
        boolean enabled,
        int x,
        int y,
        int z,
        float yaw
) {
    public static SpawnPoint automatic() {
        return new SpawnPoint(false, 0, 100, 0, 0.0F);
    }
}

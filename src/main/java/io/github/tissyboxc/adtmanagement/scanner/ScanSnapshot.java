package io.github.tissyboxc.adtmanagement.scanner;

import java.util.List;
import java.util.Objects;

public record ScanSnapshot(
        int schemaVersion,
        String scanId,
        String startedAt,
        String completedAt,
        String minecraftVersion,
        String neoforgeVersion,
        ScanFilter filter,
        List<ModDescriptor> mods,
        List<RegistryEntryData> entries,
        List<String> warnings
) {
    public static final int CURRENT_SCHEMA = 1;

    public ScanSnapshot {
        if (schemaVersion <= 0) {
            throw new IllegalArgumentException("schemaVersion must be positive");
        }
        Objects.requireNonNull(scanId, "scanId");
        Objects.requireNonNull(startedAt, "startedAt");
        Objects.requireNonNull(completedAt, "completedAt");
        Objects.requireNonNull(minecraftVersion, "minecraftVersion");
        Objects.requireNonNull(neoforgeVersion, "neoforgeVersion");
        Objects.requireNonNull(filter, "filter");
        mods = List.copyOf(mods);
        entries = List.copyOf(entries);
        warnings = List.copyOf(warnings);
    }
}

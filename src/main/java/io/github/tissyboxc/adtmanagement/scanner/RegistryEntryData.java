package io.github.tissyboxc.adtmanagement.scanner;

import java.util.List;
import java.util.Objects;

/**
 * One immutable registry entry snapshot. No live Registry object is retained.
 */
public record RegistryEntryData(
        String registryId,
        String category,
        String categoryLabel,
        String id,
        String namespace,
        String path,
        String translationKey,
        List<String> tags,
        String valueClass
) {
    public RegistryEntryData {
        Objects.requireNonNull(registryId, "registryId");
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(categoryLabel, "categoryLabel");
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(namespace, "namespace");
        Objects.requireNonNull(path, "path");
        translationKey = translationKey == null ? "" : translationKey;
        tags = tags == null ? List.of() : List.copyOf(tags);
        valueClass = valueClass == null ? "" : valueClass;
    }

    public String sortKey() {
        return category + '\u0000' + id;
    }
}

package io.github.tissyboxc.adtmanagement.scanner;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Compact, serializable scan index used by commands and the GUI.
 */
public record ScanSummary(
        int schemaVersion,
        String scanId,
        String startedAt,
        String completedAt,
        String outputPath,
        String minecraftVersion,
        String neoforgeVersion,
        boolean filtered,
        String filterDescription,
        int totalEntries,
        int registryCount,
        int modCount,
        int namespaceCount,
        int unattributedEntryCount,
        int warningCount,
        Map<String, Integer> registryCounts,
        Map<String, Integer> categoryCounts,
        Map<String, Integer> modCounts,
        Map<String, Integer> namespaceCounts,
        Map<String, Integer> unattributedNamespaceCounts,
        List<String> notes
) {
    public ScanSummary {
        registryCounts = copy(registryCounts);
        categoryCounts = copy(categoryCounts);
        modCounts = copy(modCounts);
        namespaceCounts = copy(namespaceCounts);
        unattributedNamespaceCounts = copy(unattributedNamespaceCounts);
        notes = notes == null ? List.of() : List.copyOf(notes);
    }

    private static Map<String, Integer> copy(Map<String, Integer> values) {
        return values == null
                ? Map.of()
                : Collections.unmodifiableMap(new TreeMap<>(values));
    }
}

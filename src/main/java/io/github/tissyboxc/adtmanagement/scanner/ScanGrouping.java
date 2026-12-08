package io.github.tissyboxc.adtmanagement.scanner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Pure grouping/statistics logic, intentionally independent of Minecraft so it
 * can be unit tested without bootstrapping registries.
 */
public final class ScanGrouping {
    private ScanGrouping() {
    }

    public static Map<String, Map<String, List<RegistryEntryData>>> byNamespaceThenCategory(
            List<RegistryEntryData> entries
    ) {
        Map<String, Map<String, List<RegistryEntryData>>> byNamespace = new TreeMap<>();
        for (RegistryEntryData entry : entries) {
            byNamespace.computeIfAbsent(entry.namespace(), ignored -> new TreeMap<>())
                    .computeIfAbsent(entry.category(), ignored -> new ArrayList<>())
                    .add(entry);
        }
        return freeze(byNamespace);
    }

    /**
     * Groups entries by resolved mod owner, falling back to a single
     * {@code unattributed} bucket for namespaces that match no loaded mod.
     */
    public static Map<String, Map<String, List<RegistryEntryData>>> byModThenCategory(
            List<RegistryEntryData> entries,
            NamespaceOwnership ownership
    ) {
        Map<String, Map<String, List<RegistryEntryData>>> byOwner = new TreeMap<>();
        for (RegistryEntryData entry : entries) {
            String ownerId = ownership.ownerOf(entry.namespace())
                    .map(ModDescriptor::id)
                    .orElse(NamespaceOwnership.UNATTRIBUTED);
            byOwner.computeIfAbsent(ownerId, ignored -> new TreeMap<>())
                    .computeIfAbsent(entry.category(), ignored -> new ArrayList<>())
                    .add(entry);
        }
        return freeze(byOwner);
    }

    private static Map<String, Map<String, List<RegistryEntryData>>> freeze(
            Map<String, Map<String, List<RegistryEntryData>>> grouped
    ) {
        grouped.replaceAll((namespace, categories) -> {
            categories.replaceAll((category, values) -> {
                values.sort((left, right) -> left.id().compareTo(right.id()));
                return List.copyOf(values);
            });
            return Collections.unmodifiableMap(new TreeMap<>(categories));
        });
        return Collections.unmodifiableMap(new LinkedHashMap<>(grouped));
    }

    public static Map<String, List<RegistryEntryData>> byCategory(List<RegistryEntryData> entries) {
        Map<String, List<RegistryEntryData>> byCategory = new TreeMap<>();
        for (RegistryEntryData entry : entries) {
            byCategory.computeIfAbsent(entry.category(), ignored -> new ArrayList<>()).add(entry);
        }
        byCategory.replaceAll((category, values) -> {
            values.sort((left, right) -> left.id().compareTo(right.id()));
            return List.copyOf(values);
        });
        return Collections.unmodifiableMap(byCategory);
    }

    public static Map<String, Integer> modCounts(
            List<RegistryEntryData> entries,
            NamespaceOwnership ownership
    ) {
        return ownership.modCounts(entries);
    }

    public static Map<String, Integer> namespaceCounts(List<RegistryEntryData> entries) {
        Map<String, Integer> counts = new TreeMap<>();
        for (RegistryEntryData entry : entries) {
            counts.merge(entry.namespace(), 1, Integer::sum);
        }
        return Collections.unmodifiableMap(counts);
    }

    public static Map<String, Integer> registryCounts(List<RegistryEntryData> entries) {
        Map<String, Integer> counts = new TreeMap<>();
        for (RegistryEntryData entry : entries) {
            counts.merge(entry.registryId(), 1, Integer::sum);
        }
        return Collections.unmodifiableMap(counts);
    }

    public static Map<String, Integer> categoryCounts(List<RegistryEntryData> entries) {
        Map<String, Integer> counts = new TreeMap<>();
        for (RegistryEntryData entry : entries) {
            counts.merge(entry.category(), 1, Integer::sum);
        }
        return Collections.unmodifiableMap(counts);
    }

    public static TreeSet<String> namespaces(List<RegistryEntryData> entries) {
        TreeSet<String> namespaces = new TreeSet<>();
        for (RegistryEntryData entry : entries) {
            namespaces.add(entry.namespace());
        }
        return namespaces;
    }
}

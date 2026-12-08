package io.github.tissyboxc.adtmanagement.scanner;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Resolves a resource namespace to the loaded mod that most likely owns it.
 *
 * <p>In practice a mod uses its mod id as its resource namespace. The Minecraft
 * registry API does not expose the originating pack/mod for an individual entry,
 * so this class performs namespace-level attribution only. Platform namespaces
 * are attributed explicitly, and namespaces that match no loaded mod are
 * treated as unattributed (typically datapack or runtime-registered data).
 */
public final class NamespaceOwnership {
    public static final String UNATTRIBUTED = "unattributed";
    public static final ModDescriptor UNATTRIBUTED_DESCRIPTOR =
            new ModDescriptor(UNATTRIBUTED, "Unattributed entries", "", "unattributed");

    private static final Map<String, String> PLATFORM_NAMESPACES = platformNamespaces();

    private final Map<String, ModDescriptor> ownersByNamespace;
    private final Map<String, ModDescriptor> descriptorsByOwner;

    private NamespaceOwnership(Map<String, ModDescriptor> ownersByNamespace) {
        this.ownersByNamespace = Map.copyOf(ownersByNamespace);
        Map<String, ModDescriptor> descriptors = new TreeMap<>();
        for (ModDescriptor descriptor : ownersByNamespace.values()) {
            descriptors.putIfAbsent(descriptor.id(), descriptor);
        }
        this.descriptorsByOwner = Collections.unmodifiableMap(descriptors);
    }

    public static NamespaceOwnership fromMods(List<ModDescriptor> mods) {
        Map<String, ModDescriptor> byNamespace = new TreeMap<>();
        for (ModDescriptor mod : mods) {
            byNamespace.put(normalize(mod.id()), mod);
        }
        for (Map.Entry<String, String> platform : PLATFORM_NAMESPACES.entrySet()) {
            byNamespace.computeIfAbsent(platform.getKey(),
                    namespace -> new ModDescriptor(namespace, platform.getValue(), "", "platform"));
        }
        return new NamespaceOwnership(byNamespace);
    }

    public Optional<ModDescriptor> ownerOf(String namespace) {
        return Optional.ofNullable(ownersByNamespace.get(normalize(namespace)));
    }

    public boolean isAttributed(String namespace) {
        return ownerOf(namespace).isPresent();
    }

    public ModDescriptor ownerOrDefault(String namespace) {
        return ownerOf(namespace).orElse(UNATTRIBUTED_DESCRIPTOR);
    }

    public Optional<ModDescriptor> descriptorForOwner(String ownerId) {
        return Optional.ofNullable(descriptorsByOwner.get(ownerId));
    }

    public Set<String> knownOwnerIds() {
        return descriptorsByOwner.keySet();
    }

    public TreeSet<String> unattributedNamespaces(List<RegistryEntryData> entries) {
        TreeSet<String> namespaces = new TreeSet<>();
        for (RegistryEntryData entry : entries) {
            if (!isAttributed(entry.namespace())) {
                namespaces.add(entry.namespace());
            }
        }
        return namespaces;
    }

    public Map<String, Integer> modCounts(List<RegistryEntryData> entries) {
        Map<String, Integer> counts = new TreeMap<>();
        for (RegistryEntryData entry : entries) {
            ownerOf(entry.namespace()).ifPresent(owner -> counts.merge(owner.id(), 1, Integer::sum));
        }
        return Collections.unmodifiableMap(counts);
    }

    public Map<String, Integer> unattributedNamespaceCounts(List<RegistryEntryData> entries) {
        Map<String, Integer> counts = new TreeMap<>();
        for (RegistryEntryData entry : entries) {
            if (!isAttributed(entry.namespace())) {
                counts.merge(entry.namespace(), 1, Integer::sum);
            }
        }
        return Collections.unmodifiableMap(counts);
    }

    public int unattributedEntryCount(List<RegistryEntryData> entries) {
        int count = 0;
        for (RegistryEntryData entry : entries) {
            if (!isAttributed(entry.namespace())) {
                count++;
            }
        }
        return count;
    }

    private static Map<String, String> platformNamespaces() {
        Map<String, String> platforms = new LinkedHashMap<>();
        platforms.put("minecraft", "Minecraft");
        platforms.put("neoforge", "NeoForge");
        platforms.put("brigadier", "Brigadier (platform command argument types)");
        platforms.put("realms", "Minecraft Realms");
        platforms.put("java", "Java platform data");
        return Collections.unmodifiableMap(platforms);
    }

    private static String normalize(String namespace) {
        return namespace == null ? "" : namespace.toLowerCase(Locale.ROOT);
    }
}

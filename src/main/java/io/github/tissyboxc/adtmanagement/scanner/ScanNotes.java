package io.github.tissyboxc.adtmanagement.scanner;

import java.util.List;

/**
 * Stable, user-visible explanations of scanner coverage and attribution limits.
 */
public final class ScanNotes {
    public static final String DATAPACK_ATTRIBUTION =
            "Mod attribution is namespace-based. A namespace is assigned to a loaded mod only when it "
                    + "equals the mod id; platform namespaces (minecraft, neoforge, brigadier, realms, java) "
                    + "are assigned explicitly. The Minecraft registry API does not expose the source pack or "
                    + "mod of an individual entry, so datapack or mod content that reuses another namespace "
                    + "(especially minecraft) cannot be separated and is reported under that namespace's owner. "
                    + "Namespaces that match no loaded mod are exported to unattributed/.";

    public static final String RELOADABLE_COVERAGE =
            "Reloadable server data is covered from MinecraftServer.reloadableRegistries().get() for loot "
                    + "tables, predicates and item modifiers, and from the live ReloadableServerResources "
                    + "managers for recipes and advancements. Function tags, structure templates and other "
                    + "non-registry resource files are outside registry scanning.";

    public static final String NAMESPACE_VIEW =
            "The namespaces/ tree is the raw namespace view and is intentionally retained for datapack "
                    + "troubleshooting. The mods/ tree is the attributed mod view.";

    private ScanNotes() {
    }

    public static List<String> standard() {
        return List.of(DATAPACK_ATTRIBUTION, RELOADABLE_COVERAGE, NAMESPACE_VIEW);
    }
}

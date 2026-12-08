package io.github.tissyboxc.adtmanagement.scanner;

import com.google.common.html.HtmlEscapers;
import com.google.common.escape.Escaper;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import io.github.tissyboxc.adtmanagement.util.Hashes;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.slf4j.Logger;

/**
 * Materializes a registry snapshot into a self-contained folder. All JSON is
 * produced by Gson; files are written to a temporary directory and moved into
 * place only after every artifact has been flushed.
 */
public final class ScanWriter {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private final Logger logger;

    public ScanWriter(Logger logger) {
        this.logger = logger;
    }

    public static String newScanId(Instant instant) {
        String stamp = instant.toString()
                .replace("-", "")
                .replace(":", "")
                .replace(".", "")
                .replace("T", "-")
                .replace("Z", "");
        return stamp + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    public ScanSummary write(ScanSnapshot snapshot, Path worldScanRoot, Path configScanRoot) throws IOException {
        Files.createDirectories(worldScanRoot);
        Files.createDirectories(configScanRoot);

        Path temporary = worldScanRoot.resolve(".tmp-" + snapshot.scanId());
        Path destination = worldScanRoot.resolve(snapshot.scanId());
        deleteRecursively(temporary);
        Files.createDirectories(temporary);

        try {
            writePayload(snapshot, temporary, destination, worldScanRoot, configScanRoot);
            moveDirectory(temporary, destination);
        } catch (IOException error) {
            try {
                deleteRecursively(temporary);
            } catch (IOException cleanupError) {
                error.addSuppressed(cleanupError);
            }
            throw error;
        }

        ScanSummary summary = summarize(snapshot, destination.toAbsolutePath().toString());
        updateLatestPointers(summary, destination, worldScanRoot, configScanRoot);
        logger.info("Registry scan {} wrote {} entries across {} mods / {} namespaces to {}",
                snapshot.scanId(), snapshot.entries().size(), summary.modCount(), summary.namespaceCount(),
                destination.toAbsolutePath());
        return summary;
    }

    public static ScanSummary summarize(ScanSnapshot snapshot, String outputPath) {
        return summarize(snapshot, outputPath, NamespaceOwnership.fromMods(snapshot.mods()));
    }

    public static ScanSummary summarize(
            ScanSnapshot snapshot,
            String outputPath,
            NamespaceOwnership ownership
    ) {
        Map<String, Integer> registryCounts = ScanGrouping.registryCounts(snapshot.entries());
        Map<String, Integer> categoryCounts = ScanGrouping.categoryCounts(snapshot.entries());
        Map<String, Integer> modCounts = ScanGrouping.modCounts(snapshot.entries(), ownership);
        Map<String, Integer> namespaceCounts = ScanGrouping.namespaceCounts(snapshot.entries());
        Map<String, Integer> unattributedNamespaceCounts =
                ownership.unattributedNamespaceCounts(snapshot.entries());
        return new ScanSummary(
                ScanSnapshot.CURRENT_SCHEMA,
                snapshot.scanId(),
                snapshot.startedAt(),
                snapshot.completedAt(),
                outputPath,
                snapshot.minecraftVersion(),
                snapshot.neoforgeVersion(),
                snapshot.filter().isFiltered(),
                snapshot.filter().describe(),
                snapshot.entries().size(),
                registryCounts.size(),
                modCounts.size(),
                namespaceCounts.size(),
                ownership.unattributedEntryCount(snapshot.entries()),
                snapshot.warnings().size(),
                registryCounts,
                categoryCounts,
                modCounts,
                namespaceCounts,
                unattributedNamespaceCounts,
                ScanNotes.standard()
        );
    }

    private void writePayload(
            ScanSnapshot snapshot,
            Path root,
            Path finalDestination,
            Path worldScanRoot,
            Path configScanRoot
    ) throws IOException {
        String finalPath = finalDestination.toAbsolutePath().normalize().toString();
        NamespaceOwnership ownership = NamespaceOwnership.fromMods(snapshot.mods());
        Map<String, Map<String, List<RegistryEntryData>>> byMod =
                ScanGrouping.byModThenCategory(snapshot.entries(), ownership);
        Map<String, Map<String, List<RegistryEntryData>>> byNamespace =
                ScanGrouping.byNamespaceThenCategory(snapshot.entries());
        ScanSummary summary = summarize(snapshot, finalPath, ownership);

        writeSummary(snapshot, summary, root.resolve("summary.txt"), ownership);

        Map<String, ModDescriptor> modsView = new TreeMap<>();
        for (ModDescriptor mod : snapshot.mods()) {
            modsView.put(mod.id(), mod);
        }
        for (String ownerId : byMod.keySet()) {
            if (NamespaceOwnership.UNATTRIBUTED.equals(ownerId)) {
                continue;
            }
            modsView.computeIfAbsent(ownerId,
                    id -> ownership.descriptorForOwner(id)
                            .orElse(new ModDescriptor(id, id, "", "namespace-owner")));
        }

        Path modsRoot = root.resolve("mods");
        for (Map.Entry<String, ModDescriptor> modEntry : modsView.entrySet()) {
            String ownerId = modEntry.getKey();
            ModDescriptor descriptor = modEntry.getValue();
            Path modRoot = modsRoot.resolve(ScanCategories.safeFileSegment(ownerId));
            Files.createDirectories(modRoot);
            Map<String, List<RegistryEntryData>> categories =
                    byMod.getOrDefault(ownerId, Map.of());
            writeModOverview(modRoot.resolve("OVERVIEW.txt"), descriptor, categories);
            for (Map.Entry<String, List<RegistryEntryData>> categoryEntry : categories.entrySet()) {
                writeEntriesFile(
                        modRoot.resolve(ScanCategories.safeFileSegment(categoryEntry.getKey()) + ".txt"),
                        "mod=" + ownerId + ", category=" + categoryEntry.getKey(),
                        categoryEntry.getValue()
                );
            }
        }

        Map<String, List<RegistryEntryData>> unattributedCategories =
                byMod.get(NamespaceOwnership.UNATTRIBUTED);
        if (unattributedCategories != null && !unattributedCategories.isEmpty()) {
            Path unattributedRoot = root.resolve(NamespaceOwnership.UNATTRIBUTED);
            Files.createDirectories(unattributedRoot);
            writeUnattributedOverview(
                    unattributedRoot.resolve("OVERVIEW.txt"),
                    ownership,
                    snapshot.entries(),
                    unattributedCategories
            );
            for (Map.Entry<String, List<RegistryEntryData>> categoryEntry
                    : unattributedCategories.entrySet()) {
                writeEntriesFile(
                        unattributedRoot.resolve(
                                ScanCategories.safeFileSegment(categoryEntry.getKey()) + ".txt"),
                        "owner=unattributed, category=" + categoryEntry.getKey(),
                        categoryEntry.getValue()
                );
            }
        }

        Path namespacesRoot = root.resolve("namespaces");
        for (Map.Entry<String, Map<String, List<RegistryEntryData>>> namespaceEntry
                : byNamespace.entrySet()) {
            String namespace = namespaceEntry.getKey();
            Path namespaceRoot = namespacesRoot.resolve(ScanCategories.safeFileSegment(namespace));
            Files.createDirectories(namespaceRoot);
            writeNamespaceOverview(
                    namespaceRoot.resolve("OVERVIEW.txt"),
                    namespace,
                    ownership,
                    namespaceEntry.getValue()
            );
            for (Map.Entry<String, List<RegistryEntryData>> categoryEntry
                    : namespaceEntry.getValue().entrySet()) {
                writeEntriesFile(
                        namespaceRoot.resolve(
                                ScanCategories.safeFileSegment(categoryEntry.getKey()) + ".txt"),
                        "namespace=" + namespace + ", category=" + categoryEntry.getKey(),
                        categoryEntry.getValue()
                );
            }
        }

        Path registryRoot = root.resolve("registry");
        Files.createDirectories(registryRoot);
        for (Map.Entry<String, List<RegistryEntryData>> entry
                : ScanGrouping.byCategory(snapshot.entries()).entrySet()) {
            writeEntriesFile(
                    registryRoot.resolve(ScanCategories.safeFileSegment(entry.getKey()) + ".txt"),
                    "category=" + entry.getKey(),
                    entry.getValue()
            );
        }

        writeReport(snapshot, summary, root.resolve("report.html"), ownership, modsView);

        // index.json must exist before describeFiles() so manifest.files is complete.
        writeJson(root.resolve("index.json"), summary);
        List<ManifestFile> files = describeFiles(root);
        ScanManifest manifest = new ScanManifest(
                ScanSnapshot.CURRENT_SCHEMA,
                snapshot.scanId(),
                snapshot.startedAt(),
                snapshot.completedAt(),
                new Environment(snapshot.minecraftVersion(), snapshot.neoforgeVersion()),
                snapshot.filter(),
                snapshot.mods(),
                summary,
                files,
                snapshot.warnings(),
                ScanNotes.standard()
        );
        writeJson(root.resolve("manifest.json"), manifest);
    }

    private void writeSummary(
            ScanSnapshot snapshot,
            ScanSummary summary,
            Path target,
            NamespaceOwnership ownership
    ) throws IOException {
        Map<String, ModDescriptor> modDescriptors = new TreeMap<>();
        for (ModDescriptor mod : snapshot.mods()) {
            modDescriptors.put(mod.id(), mod);
        }
        for (String ownerId : summary.modCounts().keySet()) {
            modDescriptors.computeIfAbsent(ownerId,
                    id -> ownership.descriptorForOwner(id)
                            .orElse(new ModDescriptor(id, id, "", "namespace-owner")));
        }
        try (BufferedWriter writer = Files.newBufferedWriter(target, StandardCharsets.UTF_8)) {
            line(writer, "ADT MANAGEMENT - UNIVERSAL REGISTRY SCAN");
            line(writer, "=====================================");
            line(writer, "Scan ID        : " + snapshot.scanId());
            line(writer, "Started        : " + snapshot.startedAt());
            line(writer, "Completed      : " + snapshot.completedAt());
            line(writer, "Minecraft      : " + snapshot.minecraftVersion());
            line(writer, "NeoForge       : " + snapshot.neoforgeVersion());
            line(writer, "Filter         : " + snapshot.filter().describe());
            line(writer, "Loaded mods    : " + snapshot.mods().size());
            line(writer, "Mods (owners)  : " + summary.modCount());
            line(writer, "Namespaces     : " + summary.namespaceCount());
            line(writer, "Unattributed   : " + summary.unattributedEntryCount() + " entries in "
                    + summary.unattributedNamespaceCounts().size() + " namespace(s)");
            line(writer, "Registries     : " + summary.registryCount());
            line(writer, "Entries        : " + summary.totalEntries());
            line(writer, "Warnings       : " + summary.warningCount());
            line(writer, "");
            line(writer, "REGISTRIES / CATEGORIES (entry counts)");
            line(writer, "-------------------------------------");
            for (Map.Entry<String, Integer> entry : summary.categoryCounts().entrySet()) {
                line(writer, String.format(Locale.ROOT, "%-48s %10d", entry.getKey(), entry.getValue()));
            }
            line(writer, "");
            line(writer, "RAW REGISTRY IDS (entry counts)");
            line(writer, "-------------------------------------");
            for (Map.Entry<String, Integer> entry : summary.registryCounts().entrySet()) {
                line(writer, String.format(Locale.ROOT, "%-72s %10d", entry.getKey(), entry.getValue()));
            }
            line(writer, "");
            line(writer, "MODS (ATTRIBUTED OWNERS; ENTRY COUNTS)");
            line(writer, "-------------------------------------");
            for (Map.Entry<String, ModDescriptor> entry : modDescriptors.entrySet()) {
                ModDescriptor mod = entry.getValue();
                line(writer, String.format(Locale.ROOT, "%-32s %-12s %-8d %s",
                        mod.id(),
                        mod.version().isBlank() ? "-" : mod.version(),
                        summary.modCounts().getOrDefault(mod.id(), 0),
                        mod.name()));
            }
            line(writer, "");
            line(writer, "NAMESPACES (RAW VIEW; ENTRY COUNTS)");
            line(writer, "-------------------------------------");
            for (Map.Entry<String, Integer> entry : summary.namespaceCounts().entrySet()) {
                String owner = ownership.ownerOf(entry.getKey())
                        .map(ModDescriptor::id)
                        .orElse(NamespaceOwnership.UNATTRIBUTED);
                line(writer, String.format(Locale.ROOT, "%-32s %10d  owner=%s",
                        entry.getKey(), entry.getValue(), owner));
            }
            if (!summary.unattributedNamespaceCounts().isEmpty()) {
                line(writer, "");
                line(writer, "UNATTRIBUTED NAMESPACES");
                line(writer, "-------------------------------------");
                for (Map.Entry<String, Integer> entry
                        : summary.unattributedNamespaceCounts().entrySet()) {
                    line(writer, String.format(Locale.ROOT, "%-32s %10d", entry.getKey(), entry.getValue()));
                }
            }
            line(writer, "");
            line(writer, "FILES");
            line(writer, "-------------------------------------");
            line(writer, "summary.txt             this overview");
            line(writer, "manifest.json           machine-readable full snapshot");
            line(writer, "index.json              compact scan index");
            line(writer, "registry/<category>.txt all entries by category");
            line(writer, "mods/<modid>/           attributed mod entries and OVERVIEW.txt");
            line(writer, "namespaces/<namespace>/ raw namespace entries and OVERVIEW.txt");
            line(writer, "unattributed/           entries whose namespace matches no loaded mod");
            line(writer, "report.html             browser-readable overview");
            line(writer, "");
            line(writer, "NOTES / DATA LIMITATIONS");
            line(writer, "-------------------------------------");
            for (String note : summary.notes()) {
                line(writer, "- " + note);
            }
            line(writer, "");
            line(writer, "ALL SCANNED ENTRIES (" + summary.totalEntries() + ")");
            line(writer, "-------------------------------------");
            for (RegistryEntryData entry : snapshot.entries()) {
                line(writer, entry.registryId() + "\t" + entry.id());
            }
            if (!snapshot.warnings().isEmpty()) {
                line(writer, "");
                line(writer, "WARNINGS");
                line(writer, "-------------------------------------");
                for (String warning : snapshot.warnings()) {
                    line(writer, "- " + warning);
                }
            }
        }
    }

    private void writeModOverview(
            Path target,
            ModDescriptor mod,
            Map<String, List<RegistryEntryData>> categories
    ) throws IOException {
        try (BufferedWriter writer = Files.newBufferedWriter(target, StandardCharsets.UTF_8)) {
            line(writer, "ADT MANAGEMENT - MOD REGISTRY SCAN");
            line(writer, "=================================");
            line(writer, "Mod ID      : " + mod.id());
            line(writer, "Name        : " + mod.name());
            line(writer, "Version     : " + (mod.version().isBlank() ? "-" : mod.version()));
            line(writer, "Source      : " + mod.source());
            line(writer, "");
            int total = 0;
            for (List<RegistryEntryData> entries : categories.values()) {
                total += entries.size();
            }
            line(writer, "Total entries: " + total);
            line(writer, "");
            line(writer, "CATEGORIES");
            line(writer, "---------------------------------");
            for (Map.Entry<String, List<RegistryEntryData>> entry : categories.entrySet()) {
                String label = entry.getValue().isEmpty()
                        ? entry.getKey()
                        : entry.getValue().getFirst().categoryLabel();
                line(writer, String.format(Locale.ROOT, "%-40s %8d  (%s)",
                        entry.getKey(), entry.getValue().size(), label));
            }
            if (categories.isEmpty()) {
                line(writer, "(this namespace has no scanned registry entries)");
            }
        }
    }

    private void writeNamespaceOverview(
            Path target,
            String namespace,
            NamespaceOwnership ownership,
            Map<String, List<RegistryEntryData>> categories
    ) throws IOException {
        java.util.Optional<ModDescriptor> owner = ownership.ownerOf(namespace);
        try (BufferedWriter writer = Files.newBufferedWriter(target, StandardCharsets.UTF_8)) {
            line(writer, "ADT MANAGEMENT - NAMESPACE REGISTRY SCAN");
            line(writer, "=====================================");
            line(writer, "Namespace   : " + namespace);
            line(writer, "Owner       : " + owner.map(ModDescriptor::id)
                    .orElse(NamespaceOwnership.UNATTRIBUTED));
            if (owner.isPresent()) {
                line(writer, "Name        : " + owner.get().name());
                line(writer, "Version     : " + (owner.get().version().isBlank() ? "-" : owner.get().version()));
                line(writer, "Source      : " + owner.get().source());
            } else {
                line(writer, "Reason      : This namespace does not match any loaded mod id. The registry API");
                line(writer, "              does not expose per-entry origin, so this may be datapack data or");
                line(writer, "              runtime-registered content.");
            }
            line(writer, "");
            int total = 0;
            for (List<RegistryEntryData> entries : categories.values()) {
                total += entries.size();
            }
            line(writer, "Total entries: " + total);
            line(writer, "");
            line(writer, "CATEGORIES");
            line(writer, "---------------------------------");
            for (Map.Entry<String, List<RegistryEntryData>> entry : categories.entrySet()) {
                String label = entry.getValue().isEmpty()
                        ? entry.getKey()
                        : entry.getValue().getFirst().categoryLabel();
                line(writer, String.format(Locale.ROOT, "%-40s %8d  (%s)",
                        entry.getKey(), entry.getValue().size(), label));
            }
            if (categories.isEmpty()) {
                line(writer, "(this namespace has no scanned registry entries)");
            }
        }
    }

    private void writeUnattributedOverview(
            Path target,
            NamespaceOwnership ownership,
            List<RegistryEntryData> allEntries,
            Map<String, List<RegistryEntryData>> categories
    ) throws IOException {
        Map<String, Integer> namespaceCounts = ownership.unattributedNamespaceCounts(allEntries);
        try (BufferedWriter writer = Files.newBufferedWriter(target, StandardCharsets.UTF_8)) {
            line(writer, "ADT MANAGEMENT - UNATTRIBUTED REGISTRY ENTRIES");
            line(writer, "=============================================");
            line(writer, "Bucket      : " + NamespaceOwnership.UNATTRIBUTED);
            line(writer, "Reason      : One or more resource namespaces do not match any loaded mod id.");
            line(writer, "              The Minecraft registry API does not expose the source pack or mod");
            line(writer, "              of an individual entry. This bucket may therefore contain datapack");
            line(writer, "              content, runtime-registered content, or a mod that did not use its");
            line(writer, "              mod id as its resource namespace.");
            line(writer, "");
            line(writer, "UNATTRIBUTED NAMESPACES");
            line(writer, "---------------------------------------------");
            for (Map.Entry<String, Integer> entry : namespaceCounts.entrySet()) {
                line(writer, String.format(Locale.ROOT, "%-40s %8d", entry.getKey(), entry.getValue()));
            }
            line(writer, "");
            int total = 0;
            for (List<RegistryEntryData> entries : categories.values()) {
                total += entries.size();
            }
            line(writer, "Total entries: " + total);
            line(writer, "Use namespaces/<namespace>/ for the raw per-namespace view.");
        }
    }

    private void writeEntriesFile(Path target, String context, List<RegistryEntryData> entries)
            throws IOException {
        try (BufferedWriter writer = Files.newBufferedWriter(target, StandardCharsets.UTF_8)) {
            line(writer, "ADT MANAGEMENT - REGISTRY ENTRIES");
            line(writer, "Context : " + context);
            line(writer, "Entries : " + entries.size());
            line(writer, "Format  : resource_id<TAB>translation_key<TAB>tags<TAB>value_class");
            line(writer, "");
            for (RegistryEntryData entry : entries) {
                writer.write(entry.id());
                writer.write('\t');
                writer.write(entry.translationKey().isBlank() ? "-" : entry.translationKey());
                writer.write('\t');
                writer.write(entry.tags().isEmpty() ? "-" : String.join(",", entry.tags()));
                writer.write('\t');
                writer.write(entry.valueClass().isBlank() ? "-" : entry.valueClass());
                writer.write('\n');
            }
        }
    }

    private void writeReport(
            ScanSnapshot snapshot,
            ScanSummary summary,
            Path target,
            NamespaceOwnership ownership,
            Map<String, ModDescriptor> modsView
    ) throws IOException {
        Escaper base = HtmlEscapers.htmlEscaper();
        try (BufferedWriter writer = Files.newBufferedWriter(target, StandardCharsets.UTF_8)) {
            line(writer, "<!doctype html>");
            line(writer, "<html lang=\"en\"><head><meta charset=\"utf-8\">");
            line(writer, "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">");
            line(writer, "<title>ADT Management registry scan</title>");
            line(writer, "<style>");
            line(writer, ":root{color-scheme:dark;--bg:#0e1116;--panel:#161b22;--line:#30363d;--text:#e6edf3;--muted:#8b949e;--accent:#59a7ff}"
                    + "body{margin:0;background:var(--bg);color:var(--text);font:14px ui-sans-serif,system-ui,sans-serif}"
                    + "main{max-width:1180px;margin:0 auto;padding:32px}h1{font-size:26px;margin:0 0 4px}"
                    + ".muted{color:var(--muted)}.cards{display:grid;grid-template-columns:repeat(auto-fit,minmax(180px,1fr));gap:12px;margin:24px 0}"
                    + ".card,section{background:var(--panel);border:1px solid var(--line);border-radius:14px;padding:18px}"
                    + ".card b{display:block;font-size:28px;color:var(--accent)}table{width:100%;border-collapse:collapse}"
                    + "th,td{text-align:left;padding:8px 6px;border-bottom:1px solid var(--line)}th{color:var(--muted);font-weight:600}"
                    + "code{color:#9ae6b4}section{margin:18px 0}.grid{display:grid;grid-template-columns:1fr 1fr;gap:18px}"
                    + "@media(max-width:760px){.grid{grid-template-columns:1fr}}");
            line(writer, "</style></head><body><main>");
            line(writer, "<h1>ADT Management · Universal Registry Scan</h1>");
            line(writer, "<div class=\"muted\">Built from every registered built-in and dynamic registry.</div>");
            line(writer, "<div class=\"cards\">");
            card(writer, "Entries", summary.totalEntries());
            card(writer, "Registries", summary.registryCount());
            card(writer, "Mods", summary.modCount());
            card(writer, "Namespaces", summary.namespaceCount());
            card(writer, "Unattributed", summary.unattributedEntryCount());
            card(writer, "Warnings", summary.warningCount());
            line(writer, "</div>");
            line(writer, "<section><h2>Scan</h2><table>");
            row(writer, "Scan ID", summary.scanId());
            row(writer, "Started (UTC)", summary.startedAt());
            row(writer, "Completed (UTC)", summary.completedAt());
            row(writer, "Minecraft", summary.minecraftVersion());
            row(writer, "NeoForge", summary.neoforgeVersion());
            row(writer, "Filter", summary.filterDescription());
            line(writer, "</table></section>");
            line(writer, "<div class=\"grid\"><section><h2>Categories</h2><table>");
            line(writer, "<tr><th>Category</th><th>Entries</th></tr>");
            for (Map.Entry<String, Integer> entry : summary.categoryCounts().entrySet()) {
                line(writer, "<tr><td><code>" + base.escape(entry.getKey()) + "</code></td><td>"
                        + entry.getValue() + "</td></tr>");
            }
            line(writer, "</table></section><section><h2>Mods (attributed owners)</h2><table>");
            line(writer, "<tr><th>Mod ID</th><th>Name</th><th>Entries</th></tr>");
            for (Map.Entry<String, ModDescriptor> entry : modsView.entrySet()) {
                line(writer, "<tr><td><code>" + base.escape(entry.getKey()) + "</code></td><td>"
                        + base.escape(entry.getValue().name()) + "</td><td>"
                        + summary.modCounts().getOrDefault(entry.getKey(), 0) + "</td></tr>");
            }
            line(writer, "</table></section></div>");
            line(writer, "<section><h2>Namespaces (raw view)</h2><table>");
            line(writer, "<tr><th>Namespace</th><th>Owner</th><th>Entries</th></tr>");
            for (Map.Entry<String, Integer> entry : summary.namespaceCounts().entrySet()) {
                String owner = ownership.ownerOf(entry.getKey())
                        .map(ModDescriptor::id)
                        .orElse(NamespaceOwnership.UNATTRIBUTED);
                line(writer, "<tr><td><code>" + base.escape(entry.getKey()) + "</code></td><td>"
                        + base.escape(owner) + "</td><td>" + entry.getValue() + "</td></tr>");
            }
            line(writer, "</table></section>");
            line(writer, "<section><h2>Artifacts</h2><p>Full entries: "
                    + "<code>manifest.json</code>, <code>registry/</code>, <code>mods/</code>, "
                    + "<code>namespaces/</code>, <code>unattributed/</code>.</p></section>");
            if (!summary.notes().isEmpty()) {
                line(writer, "<section><h2>Notes / data limitations</h2><ul>");
                for (String note : summary.notes()) {
                    line(writer, "<li>" + base.escape(note) + "</li>");
                }
                line(writer, "</ul></section>");
            }
            if (!snapshot.warnings().isEmpty()) {
                line(writer, "<section><h2>Warnings</h2><ul>");
                for (String warning : snapshot.warnings()) {
                    line(writer, "<li>" + base.escape(warning) + "</li>");
                }
                line(writer, "</ul></section>");
            }
            line(writer, "</main></body></html>");
        }
    }

    private void updateLatestPointers(
            ScanSummary summary,
            Path destination,
            Path worldScanRoot,
            Path configScanRoot
    ) throws IOException {
        writeJson(worldScanRoot.resolve("latest.json"), summary);
        Files.writeString(
                configScanRoot.resolve("latest.txt"),
                destination.toAbsolutePath() + System.lineSeparator(),
                StandardCharsets.UTF_8
        );
    }

    private static void card(BufferedWriter writer, String label, int value) throws IOException {
        line(writer, "<div class=\"card\"><span class=\"muted\">" + HtmlEscapers.htmlEscaper().escape(label)
                + "</span><b>" + value + "</b></div>");
    }

    private static void row(BufferedWriter writer, String key, String value) throws IOException {
        line(writer, "<tr><th>" + HtmlEscapers.htmlEscaper().escape(key) + "</th><td>"
                + HtmlEscapers.htmlEscaper().escape(value) + "</td></tr>");
    }

    private static List<ManifestFile> describeFiles(Path root) throws IOException {
        List<ManifestFile> files = new ArrayList<>();
        try (var stream = Files.walk(root)) {
            stream.filter(Files::isRegularFile)
                    .filter(path -> !path.getFileName().toString().equals("manifest.json"))
                    .sorted(Comparator.comparing(path -> root.relativize(path).toString()))
                    .forEach(path -> {
                        try {
                            files.add(new ManifestFile(
                                    root.relativize(path).toString().replace('\\', '/'),
                                    Files.size(path),
                                    Hashes.sha256(path)
                            ));
                        } catch (IOException error) {
                            throw new UncheckedIo(error);
                        }
                    });
        } catch (UncheckedIo error) {
            throw error.io;
        }
        return files;
    }

    private static void writeJson(Path target, Object value) throws IOException {
        Files.createDirectories(target.getParent());
        Path temporary = target.resolveSibling(target.getFileName() + ".tmp");
        Files.writeString(temporary, GSON.toJson(value), StandardCharsets.UTF_8);
        try {
            Files.move(temporary, target,
                    StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException ignored) {
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void moveDirectory(Path source, Path target) throws IOException {
        Files.createDirectories(target.getParent());
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException ignored) {
            Files.move(source, target);
        }
    }

    private static void deleteRecursively(Path root) throws IOException {
        if (!Files.exists(root)) {
            return;
        }
        try (var stream = Files.walk(root)) {
            List<Path> paths = stream.sorted(Comparator.reverseOrder()).toList();
            for (Path path : paths) {
                Files.deleteIfExists(path);
            }
        }
    }

    private static void line(BufferedWriter writer, String value) throws IOException {
        writer.write(value);
        writer.write('\n');
    }

    public record Environment(String minecraft, String neoforge) {
    }

    public record ManifestFile(String path, long size, String sha256) {
    }

    public record ScanManifest(
            int schemaVersion,
            String scanId,
            String startedAt,
            String completedAt,
            Environment environment,
            ScanFilter filter,
            List<ModDescriptor> mods,
            ScanSummary summary,
            List<ManifestFile> files,
            List<String> warnings,
            List<String> notes
    ) {
        public ScanManifest {
            mods = List.copyOf(mods);
            files = List.copyOf(files);
            warnings = List.copyOf(warnings);
            notes = notes == null ? List.of() : List.copyOf(notes);
        }
    }

    private static final class UncheckedIo extends RuntimeException {
        private final IOException io;

        private UncheckedIo(IOException io) {
            this.io = io;
        }
    }
}

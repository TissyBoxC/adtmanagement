package io.github.tissyboxc.adtmanagement.scanner;

import java.util.regex.Pattern;

/**
 * Optional scan filter. The default instance is a complete, unfiltered scan.
 */
public record ScanFilter(String namespace, String category) {
    private static final Pattern NAMESPACE_PATTERN = Pattern.compile("[a-z0-9_.-]{1,128}");
    private static final Pattern CATEGORY_PATTERN = Pattern.compile("[a-z0-9_.-]{1,160}");

    public static final ScanFilter ALL = new ScanFilter(null, null);

    public ScanFilter {
        namespace = normalize(namespace);
        category = normalize(category);
        if (namespace != null && !NAMESPACE_PATTERN.matcher(namespace).matches()) {
            throw new IllegalArgumentException("Invalid namespace filter: " + namespace);
        }
        if (category != null && !CATEGORY_PATTERN.matcher(category).matches()) {
            throw new IllegalArgumentException("Invalid category filter: " + category);
        }
    }

    public boolean isFiltered() {
        return namespace != null || category != null;
    }

    public boolean matches(RegistryEntryData entry) {
        return (namespace == null || namespace.equals(entry.namespace()))
                && (category == null || category.equals(entry.category()));
    }

    public String describe() {
        if (!isFiltered()) {
            return "none (full scan)";
        }
        return "namespace=" + (namespace == null ? "*" : namespace)
                + ", category=" + (category == null ? "*" : category);
    }

    private static String normalize(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}

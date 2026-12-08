package io.github.tissyboxc.adtmanagement.util;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Namespaced resource-id validation shared by JSON import, commands and GUI.
 */
public final class Ids {
    private static final Pattern NAMESPACE = Pattern.compile("[a-z0-9_.-]+");
    private static final Pattern PATH = Pattern.compile("[a-z0-9_./-]+");
    private static final Pattern FILE_SEGMENT = Pattern.compile("[a-z0-9][a-z0-9_.-]{0,127}");

    private Ids() {
    }

    public static Optional<String> validate(String value) {
        if (value == null || value.isBlank()) {
            return Optional.of("id must not be blank");
        }
        int colon = value.indexOf(':');
        if (colon < 1 || colon != value.lastIndexOf(':')) {
            return Optional.of("id must be namespace:path");
        }
        String namespace = value.substring(0, colon);
        String path = value.substring(colon + 1);
        if (!NAMESPACE.matcher(namespace).matches()) {
            return Optional.of("invalid namespace: " + namespace);
        }
        if (!PATH.matcher(path).matches()) {
            return Optional.of("invalid path: " + path);
        }
        if (path.contains("..") || path.startsWith("/") || path.endsWith("/")) {
            return Optional.of("unsafe path: " + path);
        }
        return Optional.empty();
    }

    public static boolean isValid(String value) {
        return validate(value).isEmpty();
    }

    public static String namespace(String value) {
        requireValid(value);
        return value.substring(0, value.indexOf(':'));
    }

    public static String path(String value) {
        requireValid(value);
        return value.substring(value.indexOf(':') + 1);
    }

    public static String normalize(String namespace, String path) {
        String id = namespace + ":" + path;
        requireValid(id);
        return id;
    }

    public static boolean isValidFileSegment(String value) {
        return value != null && FILE_SEGMENT.matcher(value).matches();
    }

    public static void requireValid(String value) {
        validate(value).ifPresent(message -> {
            throw new IllegalArgumentException(message);
        });
    }
}

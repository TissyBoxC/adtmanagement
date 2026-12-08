package io.github.tissyboxc.adtmanagement.scanner;

import java.util.Objects;

public record ModDescriptor(String id, String name, String version, String source) {
    public ModDescriptor {
        Objects.requireNonNull(id, "id");
        name = name == null || name.isBlank() ? id : name;
        version = version == null ? "" : version;
        source = source == null ? "mod" : source;
    }
}

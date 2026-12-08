package io.github.tissyboxc.adtmanagement.core;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Small, typed service locator shared by commands, networking and GUI.
 * Services are registered once, normally during module initialisation.
 */
public final class AdtServices {
    private final ConcurrentMap<Class<?>, Object> services = new ConcurrentHashMap<>();

    public <T> void register(Class<T> type, T implementation) {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(implementation, "implementation");
        if (!type.isInstance(implementation)) {
            throw new IllegalArgumentException(implementation.getClass().getName() + " is not a " + type.getName());
        }
        Object previous = services.putIfAbsent(type, implementation);
        if (previous != null) {
            throw new IllegalStateException("Service already registered: " + type.getName());
        }
    }

    public <T> Optional<T> get(Class<T> type) {
        Object value = services.get(type);
        return value == null ? Optional.empty() : Optional.of(type.cast(value));
    }

    public <T> T require(Class<T> type) {
        return get(type).orElseThrow(() -> new IllegalStateException("Service not registered: " + type.getName()));
    }

    public boolean contains(Class<?> type) {
        return services.containsKey(type);
    }

    public int size() {
        return services.size();
    }
}

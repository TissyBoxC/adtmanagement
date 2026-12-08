package io.github.tissyboxc.adtmanagement.core;

import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Explicit success/failure result used at command, GUI and service boundaries.
 */
public sealed interface AdtResult<T> permits AdtResult.Success, AdtResult.Failure {
    record Success<T>(T value) implements AdtResult<T> {
        public Success {
            Objects.requireNonNull(value, "value");
        }
    }

    record Failure<T>(String code, String message) implements AdtResult<T> {
        public Failure {
            Objects.requireNonNull(code, "code");
            Objects.requireNonNull(message, "message");
        }
    }

    static <T> AdtResult<T> success(T value) {
        return new Success<>(value);
    }

    static <T> AdtResult<T> failure(String code, String message) {
        return new Failure<>(code, message);
    }

    static <T> AdtResult<T> failure(String code, String message, Supplier<T> unused) {
        return new Failure<>(code, message);
    }

    default boolean isSuccess() {
        return this instanceof Success<T>;
    }

    default boolean isFailure() {
        return this instanceof Failure<T>;
    }

    default T value() {
        return switch (this) {
            case Success<T> success -> success.value();
            case Failure<T> failure -> throw new IllegalStateException(failure.code() + ": " + failure.message());
        };
    }

    default String errorCode() {
        return this instanceof Failure<T> failure ? failure.code() : "";
    }

    default String errorMessage() {
        return this instanceof Failure<T> failure ? failure.message() : "";
    }

    default <R> AdtResult<R> map(Function<? super T, ? extends R> mapper) {
        if (this instanceof Success<T> success) {
            return success(Objects.requireNonNull(mapper.apply(success.value()), "mapped value"));
        }
        Failure<T> failure = (Failure<T>) this;
        return failure(failure.code(), failure.message());
    }
}

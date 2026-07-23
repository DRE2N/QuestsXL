package de.erethon.questsxl.runtime;

import java.util.Objects;
import java.util.function.Function;

public record RuntimeStateSpec<S>(
        String key,
        RuntimeStateLifetime lifetime,
        Function<RuntimeStateContext, S> initializer,
        RuntimeStateCodec<S> codec
) {
    public RuntimeStateSpec {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(lifetime, "lifetime");
        Objects.requireNonNull(initializer, "initializer");
        if (lifetime == RuntimeStateLifetime.PERSISTED_ACTIVATION) {
            Objects.requireNonNull(codec, "Persisted state requires a codec");
        }
    }

    public static <S> RuntimeStateSpec<S> invocation(String key, Function<RuntimeStateContext, S> initializer) {
        return new RuntimeStateSpec<>(key, RuntimeStateLifetime.INVOCATION, initializer, null);
    }

    public static <S> RuntimeStateSpec<S> activation(String key, Function<RuntimeStateContext, S> initializer) {
        return new RuntimeStateSpec<>(key, RuntimeStateLifetime.ACTIVATION, initializer, null);
    }

    public static <S> RuntimeStateSpec<S> persisted(String key, Function<RuntimeStateContext, S> initializer,
                                                     RuntimeStateCodec<S> codec) {
        return new RuntimeStateSpec<>(key, RuntimeStateLifetime.PERSISTED_ACTIVATION, initializer, codec);
    }
}

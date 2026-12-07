package vb;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/** Реестр создаётся при старте Gateway и используется в точке сборки приложения. */
final class ServiceContainer {
    private final Map<Class<?>, Supplier<?>> factories = new HashMap<>();
    private final Map<Class<?>, Object> instances = new HashMap<>();

    <T> void register(Class<T> type, Supplier<? extends T> factory) {
        if (factories.putIfAbsent(type, factory) != null)
            throw new IllegalStateException("Повторная регистрация " + type.getName());
    }
    <T> T resolve(Class<T> type) {
        if (!instances.containsKey(type)) {
            var factory = factories.get(type);
            if (factory == null) throw new IllegalStateException("Не зарегистрирован " + type.getName());
            instances.put(type, Objects.requireNonNull(factory.get()));
        }
        return type.cast(instances.get(type));
    }
}

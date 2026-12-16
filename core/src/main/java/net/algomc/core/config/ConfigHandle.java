package net.algomc.core.config;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class ConfigHandle<T> {
    private final String name;
    private final Class<T> type;
    private final Supplier<T> defaults;
    private final List<Consumer<T>> listeners = new ArrayList<>();
    private volatile T value;

    ConfigHandle(String name, Class<T> type, Supplier<T> defaults) {
        this.name = name;
        this.type = type;
        this.defaults = defaults;
    }

    public String name() { return name; }
    Class<T> type() { return type; }
    Supplier<T> defaults() { return defaults; }

    public T get() { return value; }
    T getOrNull() { return value; }

    void set(T newValue) {
        this.value = newValue;
        for (Consumer<T> l : listeners) {
            l.accept(newValue);
        }
    }

    /** Runs now and after every reload. */
    public void onLoad(Consumer<T> listener) {
        listeners.add(listener);
        if (value != null) {
            listener.accept(value);
        }
    }
}

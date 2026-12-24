package dev.abyssloader.util;

import java.util.HashMap;
import java.util.Map;

/** Type-safe map between classes and instances (ported from Rift's utils). */
public class InstanceMap {
    private final Map<Class<?>, Object> uncheckedMap = new HashMap<>();

    public <T> void put(Class<T> key, T value) {
        uncheckedMap.put(key, value);
    }

    public void castAndPut(Class<?> key, Object value) {
        uncheckedMap.put(key, key.cast(value));
    }

    @SuppressWarnings("unchecked")
    public <T> T get(Class<T> key) {
        return (T) uncheckedMap.get(key);
    }

    @SuppressWarnings("unchecked")
    public <T> T remove(Class<T> key) {
        return (T) uncheckedMap.remove(key);
    }

    public void clear() {
        uncheckedMap.clear();
    }

    public boolean containsKey(Class<?> key) {
        return uncheckedMap.containsKey(key);
    }

    public boolean containsValue(Object value) {
        return uncheckedMap.containsValue(value);
    }
}

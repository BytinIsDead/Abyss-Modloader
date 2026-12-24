package dev.abyssloader.util;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Type-safe map between listener interfaces and their instances. */
public class InstanceListMap {
    private final Map<Class<?>, List<?>> map = new HashMap<>();

    @SuppressWarnings("unchecked")
    public <T> List<T> get(Class<T> key) {
        return (List<T>) map.get(key);
    }

    public <T> void put(Class<T> key, List<T> value) {
        map.put(key, value);
    }

    public boolean containsKey(Class<?> key) {
        return map.containsKey(key);
    }

    public void clear() {
        map.clear();
    }

    public <T> List<T> computeIfAbsent(Class<T> key) {
        List<T> existing = get(key);
        if (existing == null) {
            existing = new ArrayList<>();
            put(key, existing);
        }
        return existing;
    }
}

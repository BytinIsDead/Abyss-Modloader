package dev.abyssloader.mod;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.abyssloader.Side;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Shared parsing helpers that normalise TOML and JSON into plain Java maps. */
final class ModParseUtil {
    private ModParseUtil() {}

    static Map<String, Object> toPlain(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof UnmodifiableConfig) {
            Map<String, Object> result = new LinkedHashMap<>();
            for (Map.Entry<String, Object> entry : ((UnmodifiableConfig) value).valueMap().entrySet()) {
                result.put(entry.getKey(), plainValue(entry.getValue()));
            }
            return result;
        }
        if (value instanceof Map) {
            Map<String, Object> result = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                result.put(String.valueOf(entry.getKey()), plainValue(entry.getValue()));
            }
            return result;
        }
        return null;
    }

    private static Object plainValue(Object value) {
        if (value instanceof UnmodifiableConfig) {
            return toPlain(value);
        }
        if (value instanceof Map) {
            return toPlain(value);
        }
        if (value instanceof List) {
            List<Object> list = new ArrayList<>();
            for (Object item : (List<?>) value) {
                list.add(plainValue(item));
            }
            return list;
        }
        return value;
    }

    static Map<String, Object> jsonToPlain(JsonElement element) {
        if (element == null || element.isJsonNull()) {
            return null;
        }
        Object value = jsonValue(element);
        if (value instanceof Map) {
            @SuppressWarnings("unchecked")
            Map<String, Object> map = (Map<String, Object>) value;
            return map;
        }
        return null;
    }

    private static Object jsonValue(JsonElement element) {
        if (element == null || element.isJsonNull()) {
            return null;
        }
        if (element instanceof JsonObject) {
            Map<String, Object> map = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> entry : ((JsonObject) element).entrySet()) {
                map.put(entry.getKey(), jsonValue(entry.getValue()));
            }
            return map;
        }
        if (element instanceof JsonArray) {
            List<Object> list = new ArrayList<>();
            for (JsonElement item : (JsonArray) element) {
                list.add(jsonValue(item));
            }
            return list;
        }
        if (element instanceof JsonPrimitive) {
            JsonPrimitive primitive = (JsonPrimitive) element;
            if (primitive.isBoolean()) {
                return primitive.getAsBoolean();
            }
            if (primitive.isNumber()) {
                return primitive.getAsNumber();
            }
            return primitive.getAsString();
        }
        return null;
    }

    static Object first(Map<String, Object> map, String... keys) {
        if (map == null) {
            return null;
        }
        for (String key : keys) {
            if (map.containsKey(key) && map.get(key) != null) {
                return map.get(key);
            }
        }
        return null;
    }

    static String asString(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof String) {
            return (String) value;
        }
        if (value instanceof CharSequence || value instanceof Number || value instanceof Boolean) {
            return value.toString();
        }
        return null;
    }

    static String string(Map<String, Object> map, String... keys) {
        return asString(first(map, keys));
    }

    static int intValue(Object value, int fallback) {
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        if (value instanceof String) {
            try {
                return Integer.parseInt(((String) value).trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> asMap(Object value) {
        if (value instanceof Map) {
            return (Map<String, Object>) value;
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    static List<Object> asList(Object value) {
        if (value instanceof List) {
            return (List<Object>) value;
        }
        return Collections.singletonList(value);
    }

    static List<String> stringList(Object value) {
        List<String> result = new ArrayList<>();
        if (value == null) {
            return result;
        }
        if (value instanceof List) {
            for (Object item : (List<?>) value) {
                String string = asString(item);
                if (string != null && !string.isBlank()) {
                    result.add(string.trim());
                }
            }
        } else {
            String string = asString(value);
            if (string != null && !string.isBlank()) {
                result.add(string.trim());
            }
        }
        return result;
    }

    static Side side(Object value, Side fallback) {
        String string = asString(value);
        if (string == null || string.isBlank()) {
            return fallback;
        }
        try {
            return Side.fromName(string);
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }

    static void parseDepends(Object raw, Map<String, String> target) {
        if (raw == null) {
            return;
        }
        if (raw instanceof Map) {
            for (Map.Entry<String, Object> entry : asMap(raw).entrySet()) {
                String id = entry.getKey();
                String constraint = "";
                if (entry.getValue() instanceof Map) {
                    Map<String, Object> spec = asMap(entry.getValue());
                    constraint = string(spec, "versions", "version");
                    if (constraint == null) {
                        constraint = "";
                    }
                } else {
                    String plain = asString(entry.getValue());
                    if (plain != null) {
                        constraint = plain;
                    }
                }
                if (id != null && !id.isBlank()) {
                    target.put(id.trim(), constraint);
                }
            }
            return;
        }
        for (Object item : asList(raw)) {
            if (item instanceof String) {
                String id = ((String) item).trim();
                if (!id.isEmpty()) {
                    target.put(id, "");
                }
            } else if (item instanceof Map) {
                Map<String, Object> spec = asMap(item);
                String id = string(spec, "id");
                if (id != null && !id.isBlank()) {
                    String constraint = string(spec, "versions", "version");
                    target.put(id.trim(), constraint == null ? "" : constraint);
                }
            }
        }
    }
}

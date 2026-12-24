package org.dimdev.riftloader;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSerializer;
import com.google.gson.annotations.SerializedName;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Legacy Rift {@code ModInfo} DTO for {@code riftmod.json} compatibility.
 * New code uses {@link dev.abyssloader.mod.ModInfo}.
 *
 * @deprecated use {@link dev.abyssloader.mod.ModInfo}
 */
@Deprecated
public class ModInfo {
    private static final Gson PLAIN_GSON = new Gson();

    public static final Gson GSON = new GsonBuilder()
            .registerTypeAdapter(Listener.class, (JsonSerializer<Listener>) (listener, type, context) -> {
                if (listener.priority == 0 && listener.side == Side.BOTH) {
                    return new JsonPrimitive(listener.className);
                }
                return PLAIN_GSON.toJsonTree(listener);
            })
            .registerTypeAdapter(Listener.class, (JsonDeserializer<Listener>) (json, type, context) -> {
                if (json.isJsonPrimitive() && json.getAsJsonPrimitive().isString()) {
                    return new Listener(json.getAsString());
                }
                return PLAIN_GSON.fromJson(json, type);
            })
            .create();

    public static class Listener {
        @SerializedName("class")
        public String className;
        public int priority = 0;
        public Side side = Side.BOTH;

        public Listener(String className) {
            this.className = className;
        }
    }

    // transient: Gson must not reflect into java.io.File internals on Java 17.
    public transient File source;
    public String id;
    public String name;
    public List<String> authors = new ArrayList<>();
    public List<Listener> listeners = new ArrayList<>();

    public static ModInfo fromAbyss(dev.abyssloader.mod.ModInfo mod) {
        ModInfo legacy = new ModInfo();
        legacy.source = mod.source;
        legacy.id = mod.id;
        legacy.name = mod.displayName();
        legacy.authors.addAll(mod.authors);
        for (dev.abyssloader.mod.ModInfo.Listener listener : mod.listeners) {
            Listener copy = new Listener(listener.className);
            copy.priority = listener.priority;
            copy.side = Side.fromAbyss(listener.side);
            legacy.listeners.add(copy);
        }
        return legacy;
    }
}

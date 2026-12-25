package org.dimdev.riftloader;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSerializer;
import com.google.gson.JsonSyntaxException;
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
                if (json == null || json.isJsonNull()) {
                    throw new JsonSyntaxException("Listener must be a class name string or an object");
                }
                if (json.isJsonPrimitive() && json.getAsJsonPrimitive().isString()) {
                    String className = json.getAsString();
                    if (className == null || className.isBlank()) {
                        throw new JsonSyntaxException("Listener class name must not be empty");
                    }
                    return new Listener(className.trim());
                }
                if (!json.isJsonObject()) {
                    throw new JsonSyntaxException("Listener must be a class name string or an object");
                }
                Listener listener = PLAIN_GSON.fromJson(json, Listener.class);
                if (listener.className == null || listener.className.isBlank()) {
                    throw new JsonSyntaxException("Listener object is missing a non-empty 'class' field");
                }
                listener.className = listener.className.trim();
                // Gson bypasses field initializers, so an omitted side arrives as null.
                if (listener.side == null) {
                    listener.side = Side.BOTH;
                }
                return listener;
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

package dev.abyssloader.mod;

import dev.abyssloader.Side;
import dev.abyssloader.util.IoUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Unified mod description. This is the evolution of Rift's
 * {@code org.dimdev.riftloader.ModInfo}: it keeps the original Rift fields
 * ({@code id}, {@code name}, {@code authors}, {@code listeners}, {@code source})
 * and adds the data needed for native TOML mods and Quilt mod compatibility.
 */
public class ModInfo {
    public static class Listener {
        public String className;
        public int priority = 0;
        public Side side = Side.BOTH;

        public Listener(String className) {
            this.className = className;
        }

        public Listener(String className, int priority, Side side) {
            this.className = className;
            this.priority = priority;
            this.side = side == null ? Side.BOTH : side;
        }
    }

    /** Jar or directory currently used on the classpath (may be a cache jar). */
    public File source;
    /** Original jar before runtime remapping, or the same file if not remapped. */
    public File originalSource;
    public ModFormat format;

    public String id;
    public String name;
    public String version = "0.0.0";
    public String group;
    public String description = "";
    public String license;
    public List<String> authors = new ArrayList<>();
    public Side environment = Side.BOTH;

    /** Deprecated Rift-style listener declarations. */
    public List<Listener> listeners = new ArrayList<>();
    /** Mixin configuration resource paths. */
    public List<String> mixins = new ArrayList<>();
    /** Access widener resource paths. */
    public List<String> accessWideners = new ArrayList<>();
    /** Quilt entrypoints: "main", "client", "server" -> class names. */
    public Map<String, List<String>> entrypoints = new LinkedHashMap<>();
    /** Mod id -> optional version constraint. */
    public Map<String, String> depends = new LinkedHashMap<>();
    /** Nested jar paths declared by quilt_loader.jars. */
    public List<String> nestedJarPaths = new ArrayList<>();
    /** Quilt's intermediate_mappings field, e.g. net.fabricmc:intermediary. */
    public String intermediateMappings;

    public boolean nested;
    public boolean onClasspath;
    public boolean remapped;
    public String remapNamespace;

    public String displayName() {
        return name != null && !name.isBlank() ? name : id;
    }

    public boolean isQuilt() {
        return format == ModFormat.QUILT_JSON;
    }

    /** Returns main entrypoints plus the entrypoints for the given side. */
    public List<String> entrypointsFor(Side side) {
        Set<String> result = new LinkedHashSet<>();
        addAll(result, entrypoints.get("main"));
        if (side == null || side == Side.BOTH) {
            addAll(result, entrypoints.get("client"));
            addAll(result, entrypoints.get("server"));
        } else {
            addAll(result, entrypoints.get(side.id()));
        }
        return new ArrayList<>(result);
    }

    private static void addAll(Set<String> target, List<String> values) {
        if (values != null) {
            for (String value : values) {
                if (value != null && !value.isBlank()) {
                    target.add(value.trim());
                }
            }
        }
    }

    public byte[] readResource(String path) {
        return IoUtils.readResource(source, path);
    }

    @Override
    public String toString() {
        return "ModInfo{" + id + " " + version + " (" + format + ") from " + source + "}";
    }
}

package dev.abyssloader.mod;

import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.abyssloader.Side;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Backwards-compatible parser for OG Rift's {@code riftmod.json}. Keeps Rift's
 * string-or-object listener syntax and adds optional support for mixin configs,
 * access wideners and dependencies for mods that migrate gradually.
 */
public final class RiftJsonParser {
    private RiftJsonParser() {}

    public static ModInfo parse(InputStream in, File source) {
        try {
            Map<String, Object> root = ModParseUtil.jsonToPlain(
                    JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)));
            if (root == null) {
                throw new IllegalArgumentException("riftmod.json root must be an object");
            }

            ModInfo mod = new ModInfo();
            mod.format = ModFormat.RIFT_JSON;
            mod.source = source;
            mod.originalSource = source;

            mod.id = ModParseUtil.string(root, "id");
            if (mod.id == null || mod.id.isBlank()) {
                throw new IllegalArgumentException("riftmod.json is missing a non-empty 'id' field");
            }
            mod.id = mod.id.trim();
            String name = ModParseUtil.string(root, "name");
            mod.name = name == null || name.isBlank() ? mod.id : name;
            String version = ModParseUtil.string(root, "version");
            mod.version = version == null || version.isBlank() ? "0.0.0" : version;
            String description = ModParseUtil.string(root, "description");
            mod.description = description == null ? "" : description;
            mod.license = ModParseUtil.string(root, "license");
            mod.authors.addAll(ModParseUtil.stringList(root.get("authors")));
            mod.environment = ModParseUtil.side(ModParseUtil.first(root, "side", "environment"), Side.BOTH);

            Object listeners = root.get("listeners");
            if (listeners != null) {
                for (Object item : ModParseUtil.asList(listeners)) {
                    if (item instanceof String) {
                        String className = ((String) item).trim();
                        if (className.isEmpty()) {
                            throw new IllegalArgumentException("Listener class name must not be empty");
                        }
                        mod.listeners.add(new ModInfo.Listener(className));
                    } else if (item instanceof Map) {
                        Map<String, Object> spec = ModParseUtil.asMap(item);
                        String className = ModParseUtil.string(spec, "class", "className");
                        if (className == null || className.isBlank()) {
                            throw new IllegalArgumentException("Listener object is missing a non-empty 'class' field");
                        }
                        int priority = ModParseUtil.intValue(ModParseUtil.first(spec, "priority"), 0);
                        Side side = ModParseUtil.side(ModParseUtil.first(spec, "side"), Side.BOTH);
                        mod.listeners.add(new ModInfo.Listener(className.trim(), priority, side));
                    } else {
                        throw new IllegalArgumentException("Listener entry must be a class name string or an object");
                    }
                }
            }

            mod.mixins.addAll(ModParseUtil.stringList(ModParseUtil.first(root, "mixins", "mixinConfigs")));
            mod.accessWideners.addAll(ModParseUtil.stringList(ModParseUtil.first(root, "accessWideners", "access_wideners")));
            ModParseUtil.parseDepends(root.get("depends"), mod.depends);
            return mod;
        } catch (JsonParseException e) {
            throw new RuntimeException("Could not read riftmod.json in " + source, e);
        } catch (RuntimeException e) {
            throw new RuntimeException("Could not read riftmod.json in " + source + ": " + e.getMessage(), e);
        }
    }
}

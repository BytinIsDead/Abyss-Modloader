package dev.abyssloader.mod;

import com.electronwill.nightconfig.toml.TomlParser;
import dev.abyssloader.Side;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * Parser for Abyss Loader's native {@code abyss.mod.toml} manifest.
 *
 * <pre>{@code
 * id = "example"
 * name = "Example Mod"
 * version = "1.0.0"
 * authors = ["Alice"]
 * side = "both"
 * mixins = ["example.mixins.json"]
 * access_wideners = ["example.accesswidener"]
 *
 * [entrypoints]
 * main = ["com.example.ExampleMod"]
 * client = ["com.example.ExampleClient"]
 *
 * [[listeners]]
 * class = "com.example.ExampleListener"
 * side = "both"
 * }</pre>
 */
public final class AbyssTomlParser {
    private AbyssTomlParser() {}

    public static ModInfo parse(InputStream in, File source) {
        try {
            Object parsed = new TomlParser().parse(new InputStreamReader(in, StandardCharsets.UTF_8));
            Map<String, Object> root = ModParseUtil.toPlain(parsed);
            if (root == null) {
                throw new IllegalArgumentException("abyss.mod.toml root must be a TOML table");
            }

            ModInfo mod = new ModInfo();
            mod.format = ModFormat.ABYSS_TOML;
            mod.source = source;
            mod.originalSource = source;

            mod.id = ModParseUtil.string(root, "id");
            if (mod.id == null || mod.id.isBlank()) {
                throw new IllegalArgumentException("abyss.mod.toml is missing a non-empty 'id' field");
            }
            mod.id = mod.id.trim();
            String name = ModParseUtil.string(root, "name");
            mod.name = name == null || name.isBlank() ? mod.id : name;
            String version = ModParseUtil.string(root, "version");
            mod.version = version == null || version.isBlank() ? "0.0.0" : version;
            mod.group = ModParseUtil.string(root, "group");
            String description = ModParseUtil.string(root, "description");
            mod.description = description == null ? "" : description;
            mod.license = ModParseUtil.string(root, "license");
            mod.authors.addAll(ModParseUtil.stringList(ModParseUtil.first(root, "authors", "author")));
            mod.environment = ModParseUtil.side(ModParseUtil.first(root, "side", "environment"), Side.BOTH);

            mod.mixins.addAll(ModParseUtil.stringList(
                    ModParseUtil.first(root, "mixins", "mixin", "mixinConfigs", "mixin_configs")));
            mod.accessWideners.addAll(ModParseUtil.stringList(
                    ModParseUtil.first(root, "access_wideners", "accessWideners", "access_widener", "accessWidener")));

            parseListeners(root.get("listeners"), mod);
            parseEntrypoints(ModParseUtil.asMap(root.get("entrypoints")), mod);
            ModParseUtil.parseDepends(root.get("depends"), mod.depends);

            return mod;
        } catch (RuntimeException e) {
            throw new RuntimeException("Could not read abyss.mod.toml in " + source + ": " + e.getMessage(), e);
        }
    }

    private static void parseListeners(Object raw, ModInfo mod) {
        if (raw == null) {
            return;
        }
        for (Object item : ModParseUtil.asList(raw)) {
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
                    throw new IllegalArgumentException("Listener entry is missing a non-empty 'class' field");
                }
                int priority = ModParseUtil.intValue(ModParseUtil.first(spec, "priority"), 0);
                Side side = ModParseUtil.side(ModParseUtil.first(spec, "side", "environment"), Side.BOTH);
                mod.listeners.add(new ModInfo.Listener(className.trim(), priority, side));
            } else {
                throw new IllegalArgumentException("Listener entry must be a class name string or an object");
            }
        }
    }

    private static void parseEntrypoints(Map<String, Object> entrypoints, ModInfo mod) {
        if (entrypoints == null) {
            return;
        }
        for (Map.Entry<String, Object> entry : entrypoints.entrySet()) {
            String key = entry.getKey();
            if (!key.equals("main") && !key.equals("client") && !key.equals("server")) {
                continue;
            }
            List<String> values = ModParseUtil.stringList(entry.getValue());
            if (!values.isEmpty()) {
                mod.entrypoints.put(key, values);
            }
        }
    }
}

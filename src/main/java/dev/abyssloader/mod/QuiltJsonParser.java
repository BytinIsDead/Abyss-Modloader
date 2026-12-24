package dev.abyssloader.mod;

import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.abyssloader.Side;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Parser for {@code quilt.mod.json} ({@code schema_version: 1}). Extracts the
 * loader id, entrypoints (main/client/server), mixin configurations and access
 * wideners needed to run Quilt 1.20.1 mods on Abyss Loader.
 */
public final class QuiltJsonParser {
    private QuiltJsonParser() {}

    public static ModInfo parse(InputStream in, File source, Side side) {
        try {
            Map<String, Object> root = ModParseUtil.jsonToPlain(
                    JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)));
            if (root == null) {
                throw new IllegalArgumentException("quilt.mod.json root must be an object");
            }

            Object schema = root.get("schema_version");
            int schemaVersion = ModParseUtil.intValue(schema, -1);
            if (schemaVersion != 1) {
                throw new IllegalArgumentException("Unsupported quilt.mod.json schema_version: " + schema
                        + " (only schema_version 1 is supported)");
            }

            Map<String, Object> loader = ModParseUtil.asMap(root.get("quilt_loader"));
            if (loader == null) {
                throw new IllegalArgumentException("quilt.mod.json is missing 'quilt_loader'");
            }

            ModInfo mod = new ModInfo();
            mod.format = ModFormat.QUILT_JSON;
            mod.source = source;
            mod.originalSource = source;

            mod.id = ModParseUtil.string(loader, "id");
            if (mod.id == null || mod.id.isBlank()) {
                throw new IllegalArgumentException("quilt.mod.json is missing quilt_loader.id");
            }
            mod.id = mod.id.trim();
            String version = ModParseUtil.string(loader, "version");
            mod.version = version == null || version.isBlank() ? "0.0.0" : version;
            mod.group = ModParseUtil.string(loader, "group");
            mod.intermediateMappings = ModParseUtil.string(loader, "intermediate_mappings");

            Map<String, Object> metadata = ModParseUtil.asMap(loader.get("metadata"));
            if (metadata != null) {
                String name = ModParseUtil.string(metadata, "name");
                mod.name = name == null || name.isBlank() ? mod.id : name;
                String description = ModParseUtil.string(metadata, "description");
                mod.description = description == null ? "" : description;
                Object license = metadata.get("license");
                if (license instanceof String) {
                    mod.license = (String) license;
                } else if (license instanceof List) {
                    mod.license = String.join(", ", ModParseUtil.stringList(license));
                }
                extractContributors(metadata.get("contributors"), mod);
            } else {
                mod.name = mod.id;
            }
            if (mod.name == null || mod.name.isBlank()) {
                mod.name = mod.id;
            }

            // The Quilt schema puts `mixin`, `access_widener` and environment at
            // the root, but some loaders/tools nest them under quilt_loader.
            Map<String, Object> mcSection = ModParseUtil.asMap(root.get("minecraft"));
            Object environment = mcSection != null
                    ? ModParseUtil.first(mcSection, "environment")
                    : null;
            if (environment == null) {
                environment = ModParseUtil.first(root, "environment");
            }
            if (environment == null) {
                environment = ModParseUtil.first(loader, "environment");
            }
            mod.environment = ModParseUtil.side(environment, Side.BOTH);

            parseEntrypoints(ModParseUtil.asMap(loader.get("entrypoints")), mod);
            Object mixins = ModParseUtil.first(root, "mixin", "mixins");
            if (mixins == null) {
                mixins = ModParseUtil.first(loader, "mixin", "mixins");
            }
            parseMixins(mixins, mod, side);
            Object wideners = ModParseUtil.first(root, "access_widener", "access_wideners", "accessWidener");
            if (wideners == null) {
                wideners = ModParseUtil.first(loader, "access_widener", "access_wideners", "accessWidener");
            }
            parseAccessWideners(wideners, mod);
            ModParseUtil.parseDepends(loader.get("depends"), mod.depends);
            parseJars(ModParseUtil.first(loader, "jars"), mod);
            return mod;
        } catch (JsonParseException e) {
            throw new RuntimeException("Could not read quilt.mod.json in " + source, e);
        } catch (RuntimeException e) {
            throw new RuntimeException("Could not read quilt.mod.json in " + source + ": " + e.getMessage(), e);
        }
    }

    private static void extractContributors(Object raw, ModInfo mod) {
        if (raw instanceof Map) {
            mod.authors.addAll(ModParseUtil.asMap(raw).keySet());
        } else if (raw != null) {
            mod.authors.addAll(ModParseUtil.stringList(raw));
        }
    }

    private static void parseEntrypoints(Map<String, Object> entrypoints, ModInfo mod) {
        if (entrypoints == null) {
            return;
        }
        for (String key : new String[]{"main", "init", "client", "server"}) {
            Object raw = entrypoints.get(key);
            if (raw == null) {
                continue;
            }
            List<String> values = new ArrayList<>();
            extractEntrypointValues(raw, values);
            if (!values.isEmpty()) {
                // "init" is the legacy Quilt name for the main entrypoint.
                String normalizedKey = key.equals("init") ? "main" : key;
                mod.entrypoints.computeIfAbsent(normalizedKey, ignored -> new ArrayList<>()).addAll(values);
            }
        }
    }

    private static void extractEntrypointValues(Object raw, List<String> out) {
        if (raw instanceof String) {
            String value = ((String) raw).trim();
            if (!value.isEmpty()) {
                out.add(value);
            }
        } else if (raw instanceof Map) {
            Map<String, Object> spec = ModParseUtil.asMap(raw);
            Object value = ModParseUtil.first(spec, "value", "class", "name");
            if (value != null) {
                extractEntrypointValues(value, out);
            }
        } else if (raw instanceof List) {
            for (Object item : (List<?>) raw) {
                extractEntrypointValues(item, out);
            }
        }
    }

    private static void parseMixins(Object raw, ModInfo mod, Side side) {
        if (raw == null) {
            return;
        }
        for (Object item : ModParseUtil.asList(raw)) {
            if (item instanceof String) {
                String config = ((String) item).trim();
                if (!config.isEmpty()) {
                    mod.mixins.add(config);
                }
            } else if (item instanceof Map) {
                Map<String, Object> spec = ModParseUtil.asMap(item);
                String environment = ModParseUtil.string(spec, "environment");
                if (environment != null && side != null && side != Side.BOTH) {
                    Side envSide = ModParseUtil.side(environment, Side.BOTH);
                    if (envSide != Side.BOTH && !envSide.includes(side)) {
                        continue;
                    }
                }
                String config = ModParseUtil.string(spec, "config", "value");
                if (config != null && !config.isBlank()) {
                    mod.mixins.add(config.trim());
                }
            }
        }
    }

    private static void parseAccessWideners(Object raw, ModInfo mod) {
        if (raw == null) {
            return;
        }
        for (Object item : ModParseUtil.asList(raw)) {
            if (item instanceof String) {
                String path = ((String) item).trim();
                if (!path.isEmpty()) {
                    mod.accessWideners.add(path);
                }
            } else if (item instanceof Map) {
                Map<String, Object> spec = ModParseUtil.asMap(item);
                String path = ModParseUtil.string(spec, "value", "path", "config");
                if (path != null && !path.isBlank()) {
                    mod.accessWideners.add(path.trim());
                }
            }
        }
    }

    private static void parseJars(Object raw, ModInfo mod) {
        if (raw == null) {
            return;
        }
        for (Object item : ModParseUtil.asList(raw)) {
            if (item instanceof String) {
                String path = ((String) item).trim();
                if (!path.isEmpty()) {
                    mod.nestedJarPaths.add(path);
                }
            } else if (item instanceof Map) {
                String path = ModParseUtil.string(ModParseUtil.asMap(item), "file", "path");
                if (path != null && !path.isBlank()) {
                    mod.nestedJarPaths.add(path.trim());
                }
            }
        }
    }
}

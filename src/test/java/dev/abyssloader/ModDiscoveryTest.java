package dev.abyssloader;

import dev.abyssloader.mod.DuplicateModException;
import dev.abyssloader.mod.ModDiscoverer;
import dev.abyssloader.mod.ModFormat;
import dev.abyssloader.mod.ModInfo;
import dev.abyssloader.testutil.TestSupport;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModDiscoveryTest {
    @Test
    void discoversTomlRiftAndQuiltModsWithNestedJars() throws IOException {
        Path root = TestSupport.tempDir("discovery");
        Path modsDir = Files.createDirectories(root.resolve("mods"));
        Path cacheDir = root.resolve("cache");

        // Native TOML mod
        Map<String, byte[]> tomlEntries = new LinkedHashMap<>();
        tomlEntries.put("abyss.mod.toml", TestSupport.utf8("""
                id = "tomlmod"
                name = "TOML Mod"
                version = "1.2.3"
                authors = ["Alice", "Bob"]
                side = "client"
                mixins = ["tomlmod.mixins.json"]
                access_wideners = ["tomlmod.accesswidener"]

                [entrypoints]
                main = ["com.example.TomlMain"]
                client = ["com.example.TomlClient"]
                server = ["com.example.TomlServer"]

                [[listeners]]
                class = "com.example.TomlListener"
                priority = 5
                side = "both"
                """));
        tomlEntries.put("com/example/TomlMain.class", TestSupport.generateStringClass("com/example/TomlMain", "x", "x"));
        TestSupport.writeJar(modsDir.resolve("toml.jar"), tomlEntries);

        // Legacy Rift mod with string and object listeners plus a nested Quilt jar
        Map<String, byte[]> nestedEntries = new LinkedHashMap<>();
        nestedEntries.put("quilt.mod.json", TestSupport.utf8("""
                {
                  "schema_version": 1,
                  "quilt_loader": {
                    "group": "com.example",
                    "id": "nestedquilt",
                    "version": "0.5.0",
                    "metadata": {"name": "Nested Quilt", "contributors": {"Carol": "Owner"}},
                    "entrypoints": {"main": ["com.example.NestedMain"]},
                    "depends": [{"id": "minecraft", "versions": ">=1.20.1"}]
                  }
                }
                """));
        nestedEntries.put("com/example/NestedMain.class", TestSupport.generateStringClass("com/example/NestedMain", "x", "x"));
        byte[] nestedJar = new byte[0];
        Path nestedTmp = root.resolve("nested.jar");
        TestSupport.writeJar(nestedTmp, nestedEntries);
        nestedJar = Files.readAllBytes(nestedTmp);

        Map<String, byte[]> riftEntries = new LinkedHashMap<>();
        riftEntries.put("riftmod.json", TestSupport.utf8("""
                {
                  "id": "riftmod",
                  "name": "Rift Mod",
                  "authors": ["Dave"],
                  "listeners": [
                    "com.example.RiftListener",
                    {"class": "com.example.ServerListener", "priority": 2, "side": "server"}
                  ],
                  "mixins": ["riftmod.mixins.json"]
                }
                """));
        riftEntries.put("META-INF/jars/nested.jar", nestedJar);
        TestSupport.writeJar(modsDir.resolve("rift.jar"), riftEntries);

        // Quilt mod using root-level mixin/access_widener and environment fields
        Map<String, byte[]> quiltEntries = new LinkedHashMap<>();
        quiltEntries.put("quilt.mod.json", TestSupport.utf8("""
                {
                  "schema_version": 1,
                  "quilt_loader": {
                    "group": "com.example",
                    "id": "quiltmod",
                    "version": "2.0.0",
                    "intermediate_mappings": "net.fabricmc:intermediary",
                    "metadata": {"name": "Quilt Mod", "license": "MIT"},
                    "entrypoints": {
                      "main": [{"adapter": "default", "value": "com.example.QuiltMain"}],
                      "client": "com.example.QuiltClient",
                      "server": ["com.example.QuiltServer"],
                      "init": ["com.example.QuiltLegacyInit"]
                    },
                    "jars": ["META-INF/jars/extra.jar"]
                  },
                  "minecraft": {"environment": "client"},
                  "mixin": [
                    "quiltmod.mixins.json",
                    {"config": "quiltmod.client.mixins.json", "environment": "client"},
                    {"config": "quiltmod.server.mixins.json", "environment": "server"}
                  ],
                  "access_widener": ["quiltmod.accesswidener"]
                }
                """));
        quiltEntries.put("META-INF/jars/extra.jar", nestedJar);
        TestSupport.writeJar(modsDir.resolve("quilt.jar"), quiltEntries);

        ModDiscoverer discoverer = new ModDiscoverer(modsDir.toFile(), cacheDir.toFile(), Side.CLIENT,
                getClass().getClassLoader(), false);
        List<ModInfo> mods = discoverer.discover();
        Map<String, ModInfo> byId = new LinkedHashMap<>();
        for (ModInfo mod : mods) {
            byId.put(mod.id, mod);
        }

        assertEquals(4, mods.size(), "toml, rift, quilt and nested quilt mods should be discovered");
        ModInfo toml = byId.get("tomlmod");
        assertNotNull(toml);
        assertEquals(ModFormat.ABYSS_TOML, toml.format);
        assertEquals("1.2.3", toml.version);
        assertEquals(Side.CLIENT, toml.environment);
        assertEquals(List.of("Alice", "Bob"), toml.authors);
        assertEquals(List.of("tomlmod.mixins.json"), toml.mixins);
        assertEquals(List.of("tomlmod.accesswidener"), toml.accessWideners);
        assertEquals(List.of("com.example.TomlMain", "com.example.TomlClient"), toml.entrypointsFor(Side.CLIENT));
        assertEquals(1, toml.listeners.size());
        assertEquals(5, toml.listeners.get(0).priority);

        ModInfo rift = byId.get("riftmod");
        assertNotNull(rift);
        assertEquals(ModFormat.RIFT_JSON, rift.format);
        assertEquals(2, rift.listeners.size());
        assertEquals("com.example.RiftListener", rift.listeners.get(0).className);
        assertEquals(Side.SERVER, rift.listeners.get(1).side);
        assertEquals(2, rift.listeners.get(1).priority);
        assertEquals(List.of("riftmod.mixins.json"), rift.mixins);

        ModInfo quilt = byId.get("quiltmod");
        assertNotNull(quilt);
        assertEquals(ModFormat.QUILT_JSON, quilt.format);
        assertEquals("net.fabricmc:intermediary", quilt.intermediateMappings);
        assertEquals(Side.CLIENT, quilt.environment);
        assertEquals("MIT", quilt.license);
        assertTrue(quilt.authors.isEmpty() || quilt.authors.contains("Quilt Mod"));
        // Root-level mixin list: client configs kept, server config skipped on the client.
        assertEquals(List.of("quiltmod.mixins.json", "quiltmod.client.mixins.json"), quilt.mixins);
        assertEquals(List.of("quiltmod.accesswidener"), quilt.accessWideners);
        assertEquals(List.of("com.example.QuiltMain", "com.example.QuiltLegacyInit", "com.example.QuiltClient"),
                quilt.entrypointsFor(Side.CLIENT));
        assertEquals(List.of("com.example.QuiltMain", "com.example.QuiltLegacyInit", "com.example.QuiltServer"),
                quilt.entrypointsFor(Side.SERVER));
        assertTrue(quilt.depends.isEmpty());

        ModInfo nested = byId.get("nestedquilt");
        assertNotNull(nested);
        assertTrue(nested.nested, "nested jar mod should be marked nested");
        assertEquals(ModFormat.QUILT_JSON, nested.format);
        assertTrue(nested.depends.containsKey("minecraft"));
        assertEquals(">=1.20.1", nested.depends.get("minecraft"));
        assertTrue(nested.source.isFile(), "nested jar should be extracted to the cache");
        assertTrue(nested.source.toPath().startsWith(cacheDir.resolve("nested")), "nested jar should live under cache/nested");
        assertFalse(nested.onClasspath);
    }

    @Test
    void listenerObjectDefaultsSideAndRejectsMissingClass() throws IOException {
        Path root = TestSupport.tempDir("listener-defaults");
        Path modsDir = Files.createDirectories(root.resolve("mods"));
        Map<String, byte[]> riftEntries = new LinkedHashMap<>();
        riftEntries.put("riftmod.json", TestSupport.utf8("""
                {
                  "id": "listenerdefaults",
                  "listeners": [
                    {"class": "com.example.NoSide"},
                    {"class": "com.example.WithSide", "priority": 4, "side": "server"}
                  ]
                }
                """));
        TestSupport.writeJar(modsDir.resolve("ok-rift.jar"), riftEntries);
        Map<String, byte[]> tomlEntries = new LinkedHashMap<>();
        tomlEntries.put("abyss.mod.toml", TestSupport.utf8("""
                id = "tomldefaults"

                [[listeners]]
                class = "com.example.TomlNoSide"
                """));
        TestSupport.writeJar(modsDir.resolve("ok-toml.jar"), tomlEntries);

        ModDiscoverer discoverer = new ModDiscoverer(modsDir.toFile(), root.resolve("cache").toFile(), Side.CLIENT,
                getClass().getClassLoader(), false);
        List<ModInfo> mods = discoverer.discover();
        ModInfo mod = mods.stream().filter(candidate -> "listenerdefaults".equals(candidate.id)).findFirst().orElseThrow();
        assertEquals(2, mod.listeners.size());
        assertEquals(Side.BOTH, mod.listeners.get(0).side);
        assertEquals(0, mod.listeners.get(0).priority);
        assertEquals(Side.SERVER, mod.listeners.get(1).side);
        assertEquals(4, mod.listeners.get(1).priority);
        ModInfo toml = mods.stream().filter(candidate -> "tomldefaults".equals(candidate.id)).findFirst().orElseThrow();
        assertEquals(1, toml.listeners.size());
        assertEquals(Side.BOTH, toml.listeners.get(0).side);

        assertModDiscoveryFails("listener-missing-class", "riftmod.json",
                "{\"id\":\"badrift\",\"listeners\":[{\"priority\":1}]}", "class");
        assertModDiscoveryFails("listener-bad-rift-type", "riftmod.json",
                "{\"id\":\"badrift\",\"listeners\":[123]}", "listener");
        assertModDiscoveryFails("listener-bad-rift-string", "riftmod.json",
                "{\"id\":\"badrift\",\"listeners\":[\" \"]}", "empty");
        assertModDiscoveryFails("listener-bad-toml", "abyss.mod.toml",
                "id = \"badabyss\"\n[[listeners]]\npriority = 1\n", "class");
        assertModDiscoveryFails("listener-bad-toml-type", "abyss.mod.toml",
                "id = \"badabyss\"\nlisteners = [123]\n", "listener");
    }

    private static void assertModDiscoveryFails(String prefix, String manifestName, String manifest,
                                                String expectedMessagePart) throws IOException {
        Path root = TestSupport.tempDir(prefix);
        Path modsDir = Files.createDirectories(root.resolve("mods"));
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put(manifestName, TestSupport.utf8(manifest));
        TestSupport.writeJar(modsDir.resolve("bad.jar"), entries);
        ModDiscoverer discoverer = new ModDiscoverer(modsDir.toFile(), root.resolve("cache").toFile(), Side.CLIENT,
                ModDiscoveryTest.class.getClassLoader(), false);
        RuntimeException error = assertThrows(RuntimeException.class, discoverer::discover);
        assertTrue(error.getMessage() != null && error.getMessage().contains(expectedMessagePart), error.getMessage());
    }

    @Test
    void duplicateModIdThrows() throws IOException {
        Path root = TestSupport.tempDir("duplicate");
        Path modsDir = Files.createDirectories(root.resolve("mods"));
        Map<String, byte[]> first = new LinkedHashMap<>();
        first.put("riftmod.json", TestSupport.utf8("{\"id\":\"dup\",\"name\":\"One\"}"));
        TestSupport.writeJar(modsDir.resolve("a.jar"), first);
        Map<String, byte[]> second = new LinkedHashMap<>();
        second.put("abyss.mod.toml", TestSupport.utf8("id = \"dup\"\nname = \"Two\"\n"));
        TestSupport.writeJar(modsDir.resolve("b.jar"), second);

        ModDiscoverer discoverer = new ModDiscoverer(modsDir.toFile(), root.resolve("cache").toFile(), Side.CLIENT,
                getClass().getClassLoader(), false);
        assertThrows(DuplicateModException.class, discoverer::discover);
    }

    @Test
    void rejectsUnsupportedQuiltSchema() throws IOException {
        Path root = TestSupport.tempDir("schema");
        Path modsDir = Files.createDirectories(root.resolve("mods"));
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("quilt.mod.json", TestSupport.utf8("""
                {"schema_version": 2, "quilt_loader": {"id": "bad", "version": "1.0.0"}}
                """));
        TestSupport.writeJar(modsDir.resolve("bad.jar"), entries);

        ModDiscoverer discoverer = new ModDiscoverer(modsDir.toFile(), root.resolve("cache").toFile(), Side.CLIENT,
                getClass().getClassLoader(), false);
        RuntimeException error = assertThrows(RuntimeException.class, discoverer::discover);
        assertTrue(error.getMessage().contains("schema_version"), error.getMessage());
    }
}

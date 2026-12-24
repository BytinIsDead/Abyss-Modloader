package dev.abyssloader;

import dev.abyssloader.mod.ModFormat;
import dev.abyssloader.testutil.TestHooks;
import dev.abyssloader.testutil.TestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AbyssLoaderIntegrationTest {
    @BeforeEach
    void resetHooks() {
        TestHooks.reset();
    }

    @Test
    void loadsTomlRiftAndQuiltModsWithListenersAndEntrypoints() throws IOException {
        Path root = TestSupport.tempDir("integration");
        Path modsDir = Files.createDirectories(root.resolve("mods"));
        Path cacheDir = root.resolve("cache");
        Path configDir = root.resolve("config");
        Path srcDir = root.resolve("src");
        Path classesDir = root.resolve("classes");

        Files.createDirectories(srcDir.resolve("fixture/entry"));
        Files.writeString(srcDir.resolve("fixture/entry/EntryPoint.java"), """
                package fixture.entry;

                import dev.abyssloader.testutil.TestHooks;

                public class EntryPoint {
                    public EntryPoint() {
                        TestHooks.record("entry-ctor");
                    }

                    public void onInitialize() {
                        TestHooks.record("entry-init");
                    }
                }
                """);
        Files.writeString(srcDir.resolve("fixture/entry/ClientEntry.java"), """
                package fixture.entry;

                import dev.abyssloader.testutil.TestHooks;

                public class ClientEntry {
                    public void onInitialize() {
                        TestHooks.record("client-entry");
                    }
                }
                """);
        Files.writeString(srcDir.resolve("fixture/entry/ServerEntry.java"), """
                package fixture.entry;

                import dev.abyssloader.testutil.TestHooks;

                public class ServerEntry {
                    public void onInitialize() {
                        TestHooks.record("server-entry");
                    }
                }
                """);
        Files.writeString(srcDir.resolve("fixture/entry/TomlListener.java"), """
                package fixture.entry;

                import dev.abyssloader.testutil.TestHooks;
                import org.dimdev.riftloader.listener.InitializationListener;

                public class TomlListener implements InitializationListener {
                    @Override
                    public void onInitialization() {
                        TestHooks.record("toml-listener");
                    }
                }
                """);
        Files.writeString(srcDir.resolve("fixture/entry/RiftListener.java"), """
                package fixture.entry;

                import dev.abyssloader.testutil.TestHooks;
                import org.dimdev.riftloader.listener.InitializationListener;

                public class RiftListener implements InitializationListener {
                    @Override
                    public void onInitialization() {
                        TestHooks.record("rift-listener");
                    }
                }
                """);
        Files.writeString(srcDir.resolve("fixture/entry/QuiltEntry.java"), """
                package fixture.entry;

                import dev.abyssloader.testutil.TestHooks;

                public class QuiltEntry {
                    public static void run() {
                        TestHooks.record("quilt-entry");
                    }
                }
                """);
        TestSupport.compileJava(srcDir, classesDir);
        Map<String, byte[]> classFiles = TestSupport.collectClassFiles(classesDir);

        // TOML mod with an InitializationListener and main/client/server entrypoints
        Map<String, byte[]> tomlJar = new LinkedHashMap<>(classFiles);
        tomlJar.put("abyss.mod.toml", TestSupport.utf8("""
                id = "tomlmod"
                name = "TOML Mod"
                version = "1.2.3"
                side = "both"

                [entrypoints]
                main = ["fixture.entry.EntryPoint"]
                client = ["fixture.entry.ClientEntry"]
                server = ["fixture.entry.ServerEntry"]

                [[listeners]]
                class = "fixture.entry.TomlListener"
                side = "both"
                """));
        TestSupport.writeJar(modsDir.resolve("abyss.jar"), tomlJar);

        // Rift mod with a legacy listener using RiftLoader-compatible API
        Map<String, byte[]> riftJar = new LinkedHashMap<>(classFiles);
        riftJar.put("riftmod.json", TestSupport.utf8("""
                {
                  "id": "riftmod",
                  "name": "Rift Mod",
                  "listeners": [
                    "fixture.entry.RiftListener",
                    {"class": "fixture.entry.DoesNotExistOnClient", "side": "server"}
                  ],
                  "mixins": ["riftmod.mixins.json"]
                }
                """));
        TestSupport.writeJar(modsDir.resolve("rift.jar"), riftJar);

        // Quilt mod with static entrypoint method and a client-only entrypoint
        Map<String, byte[]> quiltJar = new LinkedHashMap<>(classFiles);
        quiltJar.put("quilt.mod.json", TestSupport.utf8("""
                {
                  "schema_version": 1,
                  "quilt_loader": {
                    "id": "quiltmod",
                    "version": "0.9.0",
                    "metadata": {"name": "Quilt Mod"},
                    "entrypoints": {
                      "main": ["fixture.entry.QuiltEntry::run", "fixture.entry.EntryPoint"],
                      "server": ["fixture.entry.ServerEntry"]
                    }
                  }
                }
                """));
        TestSupport.writeJar(modsDir.resolve("quilt.jar"), quiltJar);

        LoadContext context = new LoadContext();
        context.side = Side.CLIENT;
        context.modsDir = modsDir.toFile();
        context.cacheDir = cacheDir.toFile();
        context.configDir = configDir.toFile();
        context.remapQuiltMods = false;
        context.includeClasspathMods = false;
        context.enableMixin = false;
        context.parentClassLoader = getClass().getClassLoader();

        AbyssLoader loader = new AbyssLoader();
        loader.load(context);

        assertEquals(3, loader.getMods().size());
        assertEquals(ModFormat.ABYSS_TOML, loader.getMod("tomlmod").format);
        assertEquals(ModFormat.QUILT_JSON, loader.getMod("quiltmod").format);
        assertEquals(ModFormat.RIFT_JSON, loader.getMod("riftmod").format);
        assertTrue(loader.getMixinConfigs().contains("mixins.abyss.core.json"));
        assertTrue(loader.getMixinConfigs().contains("riftmod.mixins.json"));

        List<String> events = List.copyOf(TestHooks.EVENTS);
        assertTrue(events.contains("toml-listener"), "TOML listener should run: " + events);
        assertTrue(events.contains("rift-listener"), "Rift listener should run: " + events);
        assertTrue(events.contains("entry-init"), "Quilt-style onInitialize entrypoint should run: " + events);
        assertTrue(events.contains("entry-ctor"), "entrypoint constructor should run: " + events);
        assertTrue(events.contains("client-entry"), "client entrypoint should run: " + events);
        assertTrue(events.contains("quilt-entry"), "static ::run entrypoint should run: " + events);
        assertTrue(!events.contains("server-entry"), "server entrypoint must not run on the client: " + events);

        // Listeners run before entrypoints.
        int lastListener = Math.max(events.indexOf("toml-listener"), events.indexOf("rift-listener"));
        int firstEntry = events.indexOf("entry-ctor");
        assertTrue(lastListener < firstEntry, "listeners should initialize before entrypoints: " + events);

        // Legacy RiftLoader facade sees the active loader's mods, side and listeners.
        @SuppressWarnings("deprecation")
        org.dimdev.riftloader.RiftLoader legacy = org.dimdev.riftloader.RiftLoader.instance;
        assertEquals(org.dimdev.riftloader.Side.CLIENT, legacy.getSide());
        assertTrue(legacy.getMods().stream().anyMatch(mod -> "tomlmod".equals(mod.id)));
        assertNotNull(legacy.getListeners(org.dimdev.riftloader.listener.InitializationListener.class));
        @SuppressWarnings("deprecation")
        org.dimdev.riftloader.ModInfo legacyMod = org.dimdev.riftloader.ModInfo.GSON.fromJson(
                "{\"id\":\"legacy\",\"listeners\":[\"a.B\",{\"class\":\"c.D\",\"priority\":3,\"side\":\"client\"}]}",
                org.dimdev.riftloader.ModInfo.class);
        assertEquals("legacy", legacyMod.id);
        assertEquals(2, legacyMod.listeners.size());
        assertEquals("a.B", legacyMod.listeners.get(0).className);
        assertEquals("c.D", legacyMod.listeners.get(1).className);
        assertEquals(org.dimdev.riftloader.Side.CLIENT, legacyMod.listeners.get(1).side);
    }

    @Test
    void skipsClientOnlyModsAndTheirFeaturesOnServer() throws IOException {
        Path root = TestSupport.tempDir("environment");
        Path modsDir = Files.createDirectories(root.resolve("mods"));
        Path srcDir = root.resolve("src");
        Path classesDir = root.resolve("classes");
        Files.createDirectories(srcDir.resolve("fixture/entry"));
        Files.writeString(srcDir.resolve("fixture/entry/ClientOnlyEntry.java"), """
                package fixture.entry;

                import dev.abyssloader.testutil.TestHooks;

                public class ClientOnlyEntry {
                    public void onInitialize() {
                        TestHooks.record("client-only-entry");
                    }
                }
                """);
        Files.writeString(srcDir.resolve("fixture/entry/BothEntry.java"), """
                package fixture.entry;

                import dev.abyssloader.testutil.TestHooks;

                public class BothEntry {
                    public void onInitialize() {
                        TestHooks.record("both-entry");
                    }
                }
                """);
        TestSupport.compileJava(srcDir, classesDir);
        Map<String, byte[]> classFiles = TestSupport.collectClassFiles(classesDir);

        Map<String, byte[]> clientJar = new LinkedHashMap<>(classFiles);
        clientJar.put("quilt.mod.json", TestSupport.utf8("""
                {
                  "schema_version": 1,
                  "quilt_loader": {
                    "id": "clientonly",
                    "version": "1.0.0",
                    "entrypoints": {"main": ["fixture.entry.ClientOnlyEntry"]}
                  },
                  "minecraft": {"environment": "client"},
                  "mixin": ["clientonly.mixins.json"]
                }
                """));
        clientJar.put("clientonly.mixins.json", TestSupport.utf8(
                "{\"package\":\"fixture.entry\",\"mixins\":[]}"));
        TestSupport.writeJar(modsDir.resolve("clientonly.jar"), clientJar);

        Map<String, byte[]> bothJar = new LinkedHashMap<>(classFiles);
        bothJar.put("abyss.mod.toml", TestSupport.utf8("""
                id = "bothmod"
                version = "1.0.0"
                side = "both"

                [entrypoints]
                main = ["fixture.entry.BothEntry"]
                """));
        TestSupport.writeJar(modsDir.resolve("both.jar"), bothJar);

        LoadContext context = new LoadContext();
        context.side = Side.SERVER;
        context.modsDir = modsDir.toFile();
        context.cacheDir = root.resolve("cache").toFile();
        context.configDir = root.resolve("config").toFile();
        context.remapQuiltMods = false;
        context.includeClasspathMods = false;
        context.enableMixin = false;
        context.parentClassLoader = getClass().getClassLoader();

        AbyssLoader loader = new AbyssLoader();
        loader.load(context);

        assertEquals(1, loader.getMods().size());
        assertNotNull(loader.getMod("bothmod"));
        assertEquals(null, loader.getMod("clientonly"), "client-only Quilt mod must be skipped on server");
        assertTrue(!loader.getMixinConfigs().contains("clientonly.mixins.json"),
                "mixin configs of a skipped mod must not be added");
        List<String> events = List.copyOf(TestHooks.EVENTS);
        assertTrue(events.contains("both-entry"), "common mod entrypoint should run: " + events);
        assertTrue(!events.contains("client-only-entry"), "client-only mod entrypoint must not run: " + events);
    }

    @Test
    void entrypointFailureIsReported() throws IOException {
        Path root = TestSupport.tempDir("entry-fail");
        Path modsDir = Files.createDirectories(root.resolve("mods"));
        Path srcDir = root.resolve("src");
        Path classesDir = root.resolve("classes");
        Files.createDirectories(srcDir.resolve("fixture/entry"));
        Files.writeString(srcDir.resolve("fixture/entry/BrokenEntry.java"), """
                package fixture.entry;

                public class BrokenEntry {
                    public void onInitialize() {
                        throw new IllegalStateException("boom");
                    }
                }
                """);
        TestSupport.compileJava(srcDir, classesDir);
        Map<String, byte[]> entries = new LinkedHashMap<>(TestSupport.collectClassFiles(classesDir));
        entries.put("quilt.mod.json", TestSupport.utf8("""
                {"schema_version": 1, "quilt_loader": {
                  "id": "broken", "version": "1.0.0",
                  "entrypoints": {"main": ["fixture.entry.BrokenEntry"]}
                }}
                """));
        TestSupport.writeJar(modsDir.resolve("broken.jar"), entries);

        LoadContext context = new LoadContext();
        context.modsDir = modsDir.toFile();
        context.cacheDir = root.resolve("cache").toFile();
        context.configDir = root.resolve("config").toFile();
        context.remapQuiltMods = false;
        context.includeClasspathMods = false;
        context.enableMixin = false;
        context.parentClassLoader = getClass().getClassLoader();

        RuntimeException error = assertThrows(RuntimeException.class, () -> new AbyssLoader().load(context));
        assertTrue(error.getMessage().contains("fixture.entry.BrokenEntry"), error.getMessage());
        assertTrue(error.getCause() instanceof IllegalStateException);
    }
}

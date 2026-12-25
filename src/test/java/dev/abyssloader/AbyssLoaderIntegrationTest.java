package dev.abyssloader;

import com.google.gson.JsonSyntaxException;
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

        @SuppressWarnings("deprecation")
        org.dimdev.riftloader.ModInfo legacyDefaults = org.dimdev.riftloader.ModInfo.GSON.fromJson(
                "{\"id\":\"legacy2\",\"listeners\":[{\"class\":\"e.F\"}]}",
                org.dimdev.riftloader.ModInfo.class);
        assertEquals(org.dimdev.riftloader.Side.BOTH, legacyDefaults.listeners.get(0).side);
        assertEquals(0, legacyDefaults.listeners.get(0).priority);
        assertThrows(JsonSyntaxException.class, () -> org.dimdev.riftloader.ModInfo.GSON.fromJson(
                "{\"id\":\"legacy3\",\"listeners\":[{\"priority\":2}]}",
                org.dimdev.riftloader.ModInfo.class));
    }

    @Test
    void runsListenersByPriorityOnceEach() throws IOException {
        Path root = TestSupport.tempDir("listener-priority");
        Path modsDir = Files.createDirectories(root.resolve("mods"));
        Path srcDir = root.resolve("src");
        Path classesDir = root.resolve("classes");
        Files.createDirectories(srcDir.resolve("fixture/prio"));
        for (String name : List.of("High", "Default", "Tie", "Low", "Duplicate", "ServerOnly")) {
            Files.writeString(srcDir.resolve("fixture/prio/" + name + "Listener.java"), """
                    package fixture.prio;

                    import dev.abyssloader.testutil.TestHooks;
                    import org.dimdev.riftloader.listener.InitializationListener;

                    public class %sListener implements InitializationListener {
                        @Override
                        public void onInitialization() {
                            TestHooks.record("%s");
                        }
                    }
                    """.formatted(name, name.toLowerCase(java.util.Locale.ROOT)));
        }
        TestSupport.compileJava(srcDir, classesDir);
        Map<String, byte[]> classFiles = TestSupport.collectClassFiles(classesDir);

        Map<String, byte[]> firstJar = new LinkedHashMap<>(classFiles);
        firstJar.put("abyss.mod.toml", TestSupport.utf8("""
                id = "amod"
                version = "1.0.0"

                [[listeners]]
                class = "fixture.prio.LowListener"
                priority = -5

                [[listeners]]
                class = "fixture.prio.DefaultListener"
                priority = 0

                [[listeners]]
                class = "fixture.prio.DuplicateListener"
                priority = 1

                [[listeners]]
                class = "fixture.prio.DuplicateListener"
                priority = 50

                [[listeners]]
                class = "fixture.prio.ServerOnlyListener"
                priority = 100
                side = "server"
                """));
        TestSupport.writeJar(modsDir.resolve("a.jar"), firstJar);

        Map<String, byte[]> secondJar = new LinkedHashMap<>(classFiles);
        secondJar.put("abyss.mod.toml", TestSupport.utf8("""
                id = "bmod"
                version = "1.0.0"
                depends = ["amod"]

                [[listeners]]
                class = "fixture.prio.HighListener"
                priority = 10

                [[listeners]]
                class = "fixture.prio.TieListener"
                priority = 0
                """));
        TestSupport.writeJar(modsDir.resolve("b.jar"), secondJar);

        LoadContext context = new LoadContext();
        context.side = Side.CLIENT;
        context.modsDir = modsDir.toFile();
        context.cacheDir = root.resolve("cache").toFile();
        context.configDir = root.resolve("config").toFile();
        context.remapQuiltMods = false;
        context.includeClasspathMods = false;
        context.enableMixin = false;
        context.parentClassLoader = getClass().getClassLoader();

        AbyssLoader loader = new AbyssLoader();
        loader.load(context);

        assertEquals(List.of("duplicate", "high", "default", "tie", "low"), List.copyOf(TestHooks.EVENTS));
    }

    @Test
    void listenerMayAddAnotherListenerDuringInitialization() throws IOException {
        Path root = TestSupport.tempDir("listener-add");
        Path modsDir = Files.createDirectories(root.resolve("mods"));
        Path srcDir = root.resolve("src");
        Path classesDir = root.resolve("classes");
        Files.createDirectories(srcDir.resolve("fixture/add"));
        Files.writeString(srcDir.resolve("fixture/add/AddingListener.java"), """
                package fixture.add;

                import dev.abyssloader.testutil.TestHooks;
                import org.dimdev.riftloader.RiftLoader;
                import org.dimdev.riftloader.listener.InitializationListener;

                public class AddingListener implements InitializationListener {
                    @Override
                    public void onInitialization() {
                        TestHooks.record("adding");
                        RiftLoader.instance.addListener(InitializationListener.class,
                                (InitializationListener) () -> TestHooks.record("late"));
                    }
                }
                """);
        TestSupport.compileJava(srcDir, classesDir);
        Map<String, byte[]> entries = new LinkedHashMap<>(TestSupport.collectClassFiles(classesDir));
        entries.put("abyss.mod.toml", TestSupport.utf8("""
                id = "addmod"
                version = "1.0.0"

                [[listeners]]
                class = "fixture.add.AddingListener"
                """));
        TestSupport.writeJar(modsDir.resolve("add.jar"), entries);

        LoadContext context = new LoadContext();
        context.side = Side.CLIENT;
        context.modsDir = modsDir.toFile();
        context.cacheDir = root.resolve("cache").toFile();
        context.configDir = root.resolve("config").toFile();
        context.remapQuiltMods = false;
        context.includeClasspathMods = false;
        context.enableMixin = false;
        context.parentClassLoader = getClass().getClassLoader();

        new AbyssLoader().load(context);

        assertEquals(List.of("adding", "late"), List.copyOf(TestHooks.EVENTS));
    }

    @Test
    void failedLoadCanBeRetried() throws IOException {
        Path root = TestSupport.tempDir("retry");
        Path badMods = Files.createDirectories(root.resolve("badmods"));
        Map<String, byte[]> bad = new LinkedHashMap<>();
        bad.put("riftmod.json", TestSupport.utf8("{\"id\":\"broken\",\"listeners\":[{\"priority\":1}]}"));
        TestSupport.writeJar(badMods.resolve("broken.jar"), bad);

        Path goodMods = Files.createDirectories(root.resolve("goodmods"));
        Map<String, byte[]> good = new LinkedHashMap<>();
        good.put("abyss.mod.toml", TestSupport.utf8("id = \"good\"\nversion = \"1.0.0\"\n"));
        TestSupport.writeJar(goodMods.resolve("good.jar"), good);

        LoadContext badContext = new LoadContext();
        badContext.side = Side.CLIENT;
        badContext.modsDir = badMods.toFile();
        badContext.cacheDir = root.resolve("cache").toFile();
        badContext.configDir = root.resolve("config").toFile();
        badContext.remapQuiltMods = false;
        badContext.includeClasspathMods = false;
        badContext.enableMixin = false;
        badContext.parentClassLoader = getClass().getClassLoader();

        AbyssLoader loader = new AbyssLoader();
        assertThrows(RuntimeException.class, () -> loader.load(badContext));
        assertTrue(!loader.isLoaded(), "a failed load must not mark the loader as loaded");
        assertTrue(loader.getMods().isEmpty(), "a failed load must not expose partial mods");
        assertTrue(loader.getContext() == null, "a failed load must clear its context");

        LoadContext goodContext = new LoadContext();
        goodContext.side = Side.CLIENT;
        goodContext.modsDir = goodMods.toFile();
        goodContext.cacheDir = root.resolve("cache").toFile();
        goodContext.configDir = root.resolve("config").toFile();
        goodContext.remapQuiltMods = false;
        goodContext.includeClasspathMods = false;
        goodContext.enableMixin = false;
        goodContext.parentClassLoader = getClass().getClassLoader();

        loader.load(goodContext);
        assertTrue(loader.isLoaded());
        assertNotNull(loader.getMod("good"));
        assertEquals(1, loader.getMods().size());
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

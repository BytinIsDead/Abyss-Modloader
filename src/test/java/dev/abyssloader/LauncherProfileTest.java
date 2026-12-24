package dev.abyssloader;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.abyssloader.launch.LauncherProfileGenerator;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LauncherProfileTest {
    private static final String VERSION = "2.0.0";
    private static final String MC = "1.20.1";

    @Test
    void generatesPrismAndVanillaProfiles() throws IOException {
        Path out = Files.createTempDirectory("abyss-profiles-");
        List<Path> generated = LauncherProfileGenerator.generateAll(out.toFile(), VERSION, MC);
        assertEquals(2, generated.size());

        Path prismPath = out.resolve("dev.abyssloader.json");
        assertTrue(Files.isRegularFile(prismPath));
        JsonObject prism = readJson(prismPath);
        assertEquals(1, prism.get("formatVersion").getAsInt());
        assertEquals("Abyss Loader", prism.get("name").getAsString());
        assertEquals("dev.abyssloader", prism.get("uid").getAsString());
        assertEquals(VERSION, prism.get("version").getAsString());
        assertEquals("dev.abyssloader.AbyssLauncher", prism.get("mainClass").getAsString());
        assertFalse(prism.has("libraries"), "Prism components must use +libraries, not libraries");
        assertTrue(prism.has("+libraries"));
        List<String> prismLibs = libraryNames(prism.getAsJsonArray("+libraries"));
        assertEquals("dev.abyssloader:abyss-loader:" + VERSION, prismLibs.get(0));
        assertTrue(prismLibs.stream().anyMatch(name -> name.startsWith("org.ow2.asm:asm:")));
        assertTrue(prismLibs.stream().anyMatch(name -> name.startsWith("net.fabricmc:sponge-mixin:")));
        assertTrue(prismLibs.stream().anyMatch(name -> name.startsWith("net.fabricmc:tiny-remapper:")));
        assertTrue(prismLibs.stream().anyMatch(name -> name.startsWith("net.fabricmc:tiny-mappings-parser:")));
        assertTrue(prismLibs.stream().anyMatch(name -> name.startsWith("net.fabricmc:access-widener:")));
        assertTrue(prismLibs.stream().anyMatch(name -> name.startsWith("com.electronwill.night-config:toml:")));
        JsonArray requires = prism.getAsJsonArray("requires");
        assertEquals(1, requires.size());
        assertEquals("net.minecraft", requires.get(0).getAsJsonObject().get("uid").getAsString());
        assertEquals(MC, requires.get(0).getAsJsonObject().get("equals").getAsString());

        Path vanillaPath = out.resolve("abyss-loader-" + MC + ".json");
        assertTrue(Files.isRegularFile(vanillaPath));
        JsonObject vanilla = readJson(vanillaPath);
        assertEquals("abyss-loader-" + MC, vanilla.get("id").getAsString());
        assertEquals(MC, vanilla.get("inheritsFrom").getAsString());
        assertEquals("dev.abyssloader.AbyssLauncher", vanilla.get("mainClass").getAsString());
        JsonArray gameArgs = vanilla.getAsJsonObject("arguments").getAsJsonArray("game");
        List<String> args = new ArrayList<>();
        for (JsonElement arg : gameArgs) {
            args.add(arg.getAsString());
        }
        assertTrue(args.contains("--side"));
        assertTrue(args.contains("client"));
        List<String> vanillaLibs = libraryNames(vanilla.getAsJsonArray("libraries"));
        assertEquals(prismLibs, vanillaLibs);
        // No custom domain: vanilla gets a url-less local library; Prism gets MMC-hint: local.
        JsonObject loaderLib = vanilla.getAsJsonArray("libraries").get(0).getAsJsonObject();
        assertEquals("dev.abyssloader:abyss-loader:" + VERSION, loaderLib.get("name").getAsString());
        assertFalse(loaderLib.has("url"), "vanilla loader library should not need a remote URL");
        JsonObject prismLoader = prism.getAsJsonArray("+libraries").get(0).getAsJsonObject();
        assertFalse(prismLoader.has("url"), "Prism loader library should not need a remote URL");
        assertEquals("local", prismLoader.get("MMC-hint").getAsString(),
                "Prism needs MMC-hint: local to load a jar from the instance libraries folder");
        for (int i = 1; i < vanilla.getAsJsonArray("libraries").size(); i++) {
            JsonObject lib = vanilla.getAsJsonArray("libraries").get(i).getAsJsonObject();
            assertTrue(lib.has("name"));
            assertTrue(lib.has("url"));
            assertTrue(lib.get("url").getAsString().startsWith("https://"), "dependency url should be absolute");
        }
        for (int i = 1; i < prism.getAsJsonArray("+libraries").size(); i++) {
            JsonObject lib = prism.getAsJsonArray("+libraries").get(i).getAsJsonObject();
            assertTrue(lib.has("url"), "dependency libraries should have a remote URL");
            assertFalse(lib.has("MMC-hint"), "only the local loader jar should have MMC-hint: local");
        }
    }

    @Test
    void optionalLibraryUrlPropertyIsUsedWhenProvided() throws IOException {
        Path out = Files.createTempDirectory("abyss-profiles-url-");
        String previous = System.getProperty(LauncherProfileGenerator.LIBRARY_URL_PROPERTY);
        try {
            System.setProperty(LauncherProfileGenerator.LIBRARY_URL_PROPERTY, "https://example.org/maven");
            LauncherProfileGenerator.generateAll(out.toFile(), VERSION, MC);
        } finally {
            if (previous == null) {
                System.clearProperty(LauncherProfileGenerator.LIBRARY_URL_PROPERTY);
            } else {
                System.setProperty(LauncherProfileGenerator.LIBRARY_URL_PROPERTY, previous);
            }
        }
        JsonObject vanilla = readJson(out.resolve("abyss-loader-" + MC + ".json"));
        JsonObject loaderLib = vanilla.getAsJsonArray("libraries").get(0).getAsJsonObject();
        assertEquals("https://example.org/maven/", loaderLib.get("url").getAsString());
        JsonObject prism = readJson(out.resolve("dev.abyssloader.json"));
        JsonObject prismLoader = prism.getAsJsonArray("+libraries").get(0).getAsJsonObject();
        assertEquals("https://example.org/maven/", prismLoader.get("url").getAsString());
        assertFalse(prismLoader.has("MMC-hint"), "remote loader URL must not use the local hint");
    }

    @Test
    void installsVanillaProfileIntoMinecraftDirectory() throws IOException {
        Path mcDir = Files.createTempDirectory("abyss-mc-");
        Path loaderJar = Files.createTempFile("abyss-loader-", ".jar");
        Files.writeString(loaderJar, "test-loader-jar");
        Path versionJson = LauncherProfileGenerator.installVanillaProfile(mcDir.toFile(), VERSION, MC, loaderJar.toFile());
        assertEquals(mcDir.resolve("versions/abyss-loader-" + MC + "/abyss-loader-" + MC + ".json"), versionJson);
        assertTrue(Files.isRegularFile(versionJson));
        Path copiedJar = mcDir.resolve("libraries/dev/abyssloader/abyss-loader/" + VERSION
                + "/abyss-loader-" + VERSION + ".jar");
        assertTrue(Files.isRegularFile(copiedJar), "installVanillaProfile must copy the loader jar into libraries/");
        assertEquals("test-loader-jar", Files.readString(copiedJar));
        JsonObject installedVersion = readJson(versionJson);
        JsonObject installedLoaderLib = installedVersion.getAsJsonArray("libraries").get(0).getAsJsonObject();
        assertEquals("dev.abyssloader:abyss-loader:" + VERSION, installedLoaderLib.get("name").getAsString());
        assertFalse(installedLoaderLib.has("url"), "installed local loader should not point at a remote host");

        Path profilesPath = mcDir.resolve("launcher_profiles.json");
        assertTrue(Files.isRegularFile(profilesPath));
        JsonObject root = readJson(profilesPath);
        JsonObject profiles = root.getAsJsonObject("profiles");
        assertNotNull(profiles);
        JsonObject profile = profiles.getAsJsonObject("abyss-loader");
        assertNotNull(profile);
        assertEquals("abyss-loader-" + MC, profile.get("lastVersionId").getAsString());
        assertEquals("custom", profile.get("type").getAsString());
        assertTrue(profile.get("name").getAsString().contains("Abyss Loader"));

        // Existing launcher_profiles.json entries must be preserved.
        Path existingDir = Files.createTempDirectory("abyss-mc-existing-");
        Files.writeString(existingDir.resolve("launcher_profiles.json"), """
                {"profiles": {"kept": {"name": "Kept", "lastVersionId": "1.20.1"}}}
                """);
        LauncherProfileGenerator.installVanillaProfile(existingDir.toFile(), VERSION, MC, loaderJar.toFile());
        JsonObject existing = readJson(existingDir.resolve("launcher_profiles.json"))
                .getAsJsonObject("profiles");
        assertTrue(existing.has("kept"));
        assertTrue(existing.has("abyss-loader"));
    }

    private static JsonObject readJson(Path path) throws IOException {
        return JsonParser.parseString(Files.readString(path)).getAsJsonObject();
    }

    private static List<String> libraryNames(JsonArray array) {
        List<String> names = new ArrayList<>();
        for (JsonElement element : array) {
            JsonObject object = element.getAsJsonObject();
            if (object.has("name")) {
                names.add(object.get("name").getAsString());
            } else {
                names.add(object.get("group").getAsString() + ":" + object.get("artifact").getAsString()
                        + ":" + object.get("version").getAsString());
            }
        }
        return names;
    }
}

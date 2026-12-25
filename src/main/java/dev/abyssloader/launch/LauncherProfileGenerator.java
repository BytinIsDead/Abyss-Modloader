package dev.abyssloader.launch;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.abyssloader.AbyssConstants;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Generates Prism Launcher / MultiMC component JSON ({@code dev.abyssloader.json})
 * and a vanilla launcher version profile for Minecraft 1.20.1 and up. The
 * generated files use {@code mcVersion} (1.20.1 by default) as their base version.
 */
public final class LauncherProfileGenerator {
    public static final String UID = "dev.abyssloader";
    public static final String COMPONENT_FILE = UID + ".json";
    public static final String VANILLA_PROFILE_KEY = "abyss-loader";
    public static final String LIBRARY_RESOURCE = "/abyss/launcher/libraries.json";
    /** Optional system property overriding the loader jar's Maven repository URL. */
    public static final String LIBRARY_URL_PROPERTY = "abyss.library.url";

    private LauncherProfileGenerator() {}

    public static final class Library {
        public final String group;
        public final String artifact;
        public final String version;
        public final String url;

        public Library(String group, String artifact, String version, String url) {
            this.group = group;
            this.artifact = artifact;
            this.version = version;
            this.url = normalizeUrl(url);
        }

        public String name() {
            return group + ":" + artifact + ":" + version;
        }

        public boolean hasUrl() {
            return url != null && !url.isBlank();
        }

        private static String normalizeUrl(String url) {
            if (url == null || url.isBlank()) {
                return null;
            }
            String trimmed = url.trim();
            return trimmed.endsWith("/") ? trimmed : trimmed + "/";
        }
    }

    public static void main(String[] args) throws IOException {
        File outDir = new File(args.length > 0 ? args[0] : "build/launcher");
        String version = args.length > 1 ? args[1] : AbyssConstants.version();
        String mcVersion = args.length > 2 ? args[2] : AbyssConstants.minecraftVersion();
        List<Path> generated = generateAll(outDir, version, mcVersion);
        for (Path path : generated) {
            System.out.println("Generated " + path);
        }
    }

    public static List<Path> generateAll(File outDir, String version, String mcVersion) throws IOException {
        List<Path> generated = new ArrayList<>();
        generated.add(generatePrismComponent(outDir, version, mcVersion));
        generated.add(generateVanillaVersion(outDir, version, mcVersion));
        return generated;
    }

    public static String vanillaVersionId(String mcVersion) {
        return "abyss-loader-" + mcVersion;
    }

    /** Prism Launcher / MultiMC component JSON with the {@code +libraries} extension. */
    public static Path generatePrismComponent(File outDir, String version, String mcVersion) throws IOException {
        Files.createDirectories(outDir.toPath());
        JsonObject root = new JsonObject();
        root.addProperty("formatVersion", 1);
        root.addProperty("name", "Abyss Loader");
        root.addProperty("uid", UID);
        root.addProperty("version", version);
        root.addProperty("mainClass", "dev.abyssloader.AbyssLauncher");

        JsonArray libraries = new JsonArray();
        for (Library library : loadLibraries(version)) {
            addPrismLibrary(libraries, library);
        }
        root.add("+libraries", libraries);

        JsonArray requires = new JsonArray();
        JsonObject mcRequirement = new JsonObject();
        mcRequirement.addProperty("uid", "net.minecraft");
        mcRequirement.addProperty("equals", mcVersion);
        requires.add(mcRequirement);
        root.add("requires", requires);

        Path target = outDir.toPath().resolve(COMPONENT_FILE);
        writeJson(target, root);
        return target;
    }

    /** Vanilla launcher version profile inheriting from the requested base Minecraft version. */
    public static Path generateVanillaVersion(File outDir, String version, String mcVersion) throws IOException {
        Files.createDirectories(outDir.toPath());
        Path target = outDir.toPath().resolve(vanillaVersionId(mcVersion) + ".json");
        writeJson(target, buildVanillaVersionJson(version, mcVersion));
        return target;
    }

    public static JsonObject buildVanillaVersionJson(String version, String mcVersion) {
        JsonObject root = new JsonObject();
        root.addProperty("id", vanillaVersionId(mcVersion));
        root.addProperty("inheritsFrom", mcVersion);
        root.addProperty("type", "release");
        String now = Instant.now().toString();
        root.addProperty("time", now);
        root.addProperty("releaseTime", now);
        root.addProperty("mainClass", "dev.abyssloader.AbyssLauncher");

        JsonObject arguments = new JsonObject();
        JsonArray game = new JsonArray();
        game.add("--side");
        game.add("client");
        arguments.add("game", game);
        root.add("arguments", arguments);

        JsonArray libraries = new JsonArray();
        for (Library library : loadLibraries(version)) {
            addVanillaLibrary(libraries, library);
        }
        root.add("libraries", libraries);
        return root;
    }

    /**
     * Installs the vanilla version profile and profile entry into a Minecraft
     * directory ({@code versions/...} + {@code launcher_profiles.json}) and
     * copies the current loader jar into {@code libraries/}.
     */
    public static Path installVanillaProfile(File minecraftDir, String version, String mcVersion) throws IOException {
        return installVanillaProfile(minecraftDir, version, mcVersion, null);
    }

    /**
     * Installs the vanilla profile and copies {@code loaderJar} (or the jar the
     * generator class was loaded from) into {@code libraries/}.
     */
    public static Path installVanillaProfile(File minecraftDir, String version, String mcVersion,
                                             File loaderJar) throws IOException {
        Files.createDirectories(minecraftDir.toPath());
        String versionId = vanillaVersionId(mcVersion);
        Path versionDir = minecraftDir.toPath().resolve("versions").resolve(versionId);
        Files.createDirectories(versionDir);
        Path versionJson = versionDir.resolve(versionId + ".json");
        writeJson(versionJson, buildVanillaVersionJson(version, mcVersion));

        Path profilesPath = minecraftDir.toPath().resolve("launcher_profiles.json");
        JsonObject profilesRoot;
        if (Files.isRegularFile(profilesPath)) {
            try (java.io.Reader reader = Files.newBufferedReader(profilesPath, StandardCharsets.UTF_8)) {
                JsonElement parsed = JsonParser.parseReader(reader);
                profilesRoot = parsed.isJsonObject() ? parsed.getAsJsonObject() : new JsonObject();
            } catch (RuntimeException e) {
                profilesRoot = new JsonObject();
            }
        } else {
            profilesRoot = new JsonObject();
        }
        JsonObject profiles = profilesRoot.has("profiles") && profilesRoot.get("profiles").isJsonObject()
                ? profilesRoot.getAsJsonObject("profiles")
                : new JsonObject();
        JsonObject profile = new JsonObject();
        profile.addProperty("name", "Abyss Loader " + mcVersion);
        profile.addProperty("type", "custom");
        String now = Instant.now().toString();
        profile.addProperty("created", now);
        profile.addProperty("lastUsed", now);
        profile.addProperty("lastVersionId", versionId);
        profiles.add(VANILLA_PROFILE_KEY, profile);
        profilesRoot.add("profiles", profiles);
        writeJson(profilesPath, profilesRoot);

        copyLoaderJar(minecraftDir, version, loaderJar);
        return versionJson;
    }

    private static void copyLoaderJar(File minecraftDir, String version, File loaderJar) throws IOException {
        File source = loaderJar != null ? loaderJar : currentLoaderJar();
        if (source == null || !source.isFile() || !source.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".jar")) {
            throw new IOException("Could not find the Abyss Loader jar to copy into libraries/. "
                    + "Run --install-vanilla from abyss-loader-" + version + ".jar on the classpath, "
                    + "or copy abyss-loader-" + version + ".jar into libraries/dev/abyssloader/abyss-loader/"
                    + version + "/ manually.");
        }
        Path target = minecraftDir.toPath()
                .resolve("libraries/dev/abyssloader/abyss-loader/" + version)
                .resolve("abyss-loader-" + version + ".jar");
        Files.createDirectories(target.getParent());
        Files.copy(source.toPath(), target, StandardCopyOption.REPLACE_EXISTING);
    }

    private static File currentLoaderJar() {
        try {
            if (LauncherProfileGenerator.class.getProtectionDomain() == null
                    || LauncherProfileGenerator.class.getProtectionDomain().getCodeSource() == null
                    || LauncherProfileGenerator.class.getProtectionDomain().getCodeSource().getLocation() == null) {
                return null;
            }
            java.net.URL location = LauncherProfileGenerator.class.getProtectionDomain().getCodeSource().getLocation();
            File source = new File(location.toURI());
            return source.isFile() && source.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".jar")
                    ? source : null;
        } catch (URISyntaxException | RuntimeException e) {
            return null;
        }
    }

    /** Libraries for launcher profiles, read from the Gradle-generated manifest. */
    public static List<Library> loadLibraries(String version) {
        List<Library> libraries = new ArrayList<>();
        try (InputStream in = LauncherProfileGenerator.class.getResourceAsStream(LIBRARY_RESOURCE)) {
            if (in != null) {
                JsonElement parsed = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8));
                if (parsed.isJsonObject() && parsed.getAsJsonObject().has("libraries")) {
                    JsonArray array = parsed.getAsJsonObject().getAsJsonArray("libraries");
                    for (JsonElement element : array) {
                        if (!element.isJsonObject()) {
                            continue;
                        }
                        JsonObject entry = element.getAsJsonObject();
                        String group = getString(entry, "group");
                        String artifact = getString(entry, "artifact");
                        String libVersion = getString(entry, "version");
                        String url = getString(entry, "url");
                        if (group == null || artifact == null || libVersion == null) {
                            String name = getString(entry, "name");
                            if (name != null) {
                                String[] parts = name.split(":");
                                if (parts.length >= 3) {
                                    group = parts[0];
                                    artifact = parts[1];
                                    libVersion = parts[2];
                                }
                            }
                        }
                        if (group != null && artifact != null && libVersion != null) {
                            libraries.add(new Library(group, artifact, libVersion,
                                    loaderUrlOverride(group, artifact, url)));
                        }
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            System.err.println("Could not read " + LIBRARY_RESOURCE + ": " + e);
        }
        if (libraries.isEmpty()) {
            libraries.add(new Library(AbyssConstants.GROUP, "abyss-loader", version,
                    System.getProperty(LIBRARY_URL_PROPERTY)));
        }
        return libraries;
    }

    private static String loaderUrlOverride(String group, String artifact, String url) {
        if (group.equals(AbyssConstants.GROUP) && artifact.equals("abyss-loader")) {
            String override = System.getProperty(LIBRARY_URL_PROPERTY);
            if (override != null && !override.isBlank()) {
                return override;
            }
        }
        return url;
    }

    /**
     * Adds a Prism/MultiMC library entry. Without a remote URL, the loader jar is
     * marked {@code MMC-hint: local} so Prism loads it from the instance's
     * {@code libraries/abyss-loader-<version>.jar} instead of downloading it.
     */
    private static void addPrismLibrary(JsonArray libraries, Library library) {
        JsonObject entry = new JsonObject();
        entry.addProperty("name", library.name());
        if (library.hasUrl()) {
            entry.addProperty("url", library.url);
        } else {
            entry.addProperty("MMC-hint", "local");
        }
        libraries.add(entry);
    }

    /**
     * Adds a vanilla launcher library entry. The loader jar has no url by default
     * (--install-vanilla copies it into the local libraries folder).
     */
    private static void addVanillaLibrary(JsonArray libraries, Library library) {
        JsonObject entry = new JsonObject();
        entry.addProperty("name", library.name());
        if (library.hasUrl()) {
            entry.addProperty("url", library.url);
        }
        libraries.add(entry);
    }

    private static String getString(JsonObject object, String member) {
        return object.has(member) && object.get(member).isJsonPrimitive()
                ? object.get(member).getAsString()
                : null;
    }

    private static void writeJson(Path target, JsonElement json) throws IOException {
        String text = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(json) + "\n";
        Files.write(target, text.getBytes(StandardCharsets.UTF_8));
    }
}

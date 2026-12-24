package dev.abyssloader.mod;

import dev.abyssloader.AbyssConstants;
import dev.abyssloader.Side;
import dev.abyssloader.util.IoUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.JarURLConnection;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

/**
 * Evolved Rift mod scanner. Finds mods on the classpath and in {@code mods/},
 * reads {@code abyss.mod.toml}, {@code riftmod.json} and {@code quilt.mod.json},
 * and extracts nested {@code META-INF/jars/} mods (Quilt Jar-in-Jar).
 */
public class ModDiscoverer {
    private static final Logger LOGGER = LogManager.getLogger("AbyssLoader/Discovery");
    private static final int MAX_NESTED_DEPTH = 3;
    private static final int MAX_NESTED_JARS = 512;

    private final File modsDir;
    private final File cacheDir;
    private final Side side;
    private final ClassLoader classpathLoader;
    private final boolean includeClasspathMods;

    private final Map<String, ModInfo> mods = new LinkedHashMap<>();
    private final Set<String> seenSources = new HashSet<>();
    private final Set<String> scannedNestedHashes = new HashSet<>();
    private int nestedCount;

    public ModDiscoverer(File modsDir, File cacheDir, Side side, ClassLoader classpathLoader, boolean includeClasspathMods) {
        this.modsDir = modsDir;
        this.cacheDir = cacheDir;
        this.side = side;
        this.classpathLoader = classpathLoader == null ? ModDiscoverer.class.getClassLoader() : classpathLoader;
        this.includeClasspathMods = includeClasspathMods;
    }

    public List<ModInfo> discover() {
        if (includeClasspathMods) {
            findClasspathMods();
        }
        findJarMods();
        LOGGER.info("Loaded {} mods", mods.size());
        return new ArrayList<>(mods.values());
    }

    // ------------------------------------------------------------------
    // Classpath mods (development environments and loader self-descriptor)
    // ------------------------------------------------------------------
    private void findClasspathMods() {
        LOGGER.debug("Searching mods on classpath");
        Set<String> seen = new HashSet<>();
        for (ModFormat format : ModFormat.values()) {
            try {
                Enumeration<URL> urls = classpathLoader.getResources(format.manifestName);
                while (urls.hasMoreElements()) {
                    URL url = urls.nextElement();
                    String key = url.toExternalForm();
                    if (!seen.add(key)) {
                        continue;
                    }
                    try {
                        ModInfo mod = loadClasspathMod(url, format);
                        if (mod != null) {
                            mod.onClasspath = true;
                            addMod(mod);
                        }
                    } catch (IOException | URISyntaxException e) {
                        LOGGER.error("Failed to read classpath mod manifest {}", url, e);
                    }
                }
            } catch (IOException e) {
                LOGGER.error("Failed to enumerate classpath manifests for {}", format.manifestName, e);
            }
        }
    }

    private ModInfo loadClasspathMod(URL url, ModFormat format) throws IOException, URISyntaxException {
        String protocol = url.getProtocol();
        if ("jar".equals(protocol)) {
            JarURLConnection connection = (JarURLConnection) url.openConnection();
            connection.setUseCaches(false);
            File jarFile = new File(connection.getJarFileURL().toURI());
            String canonical = jarFile.getCanonicalPath();
            if (!seenSources.add(canonical)) {
                return null;
            }
            try (InputStream in = connection.getInputStream()) {
                return ModParsers.parse(format, in, jarFile, side);
            }
        } else if ("file".equals(protocol)) {
            File manifestFile = new File(url.toURI());
            File source = manifestFile.getParentFile();
            String canonical = source.getCanonicalPath();
            if (!seenSources.add(canonical)) {
                return null;
            }
            try (InputStream in = Files.newInputStream(manifestFile.toPath())) {
                return ModParsers.parse(format, in, source, side);
            }
        } else {
            LOGGER.warn("Unsupported classpath manifest protocol {} for {}", protocol, url);
        }
        return null;
    }

    // ------------------------------------------------------------------
    // ./mods/*.jar and nested META-INF/jars/
    // ------------------------------------------------------------------
    private void findJarMods() {
        LOGGER.info("Searching for mods in {}", modsDir);
        if (!modsDir.exists()) {
            modsDir.mkdirs();
        }
        File[] files = modsDir.listFiles();
        if (files == null) {
            return;
        }
        Arrays.sort(files, Comparator.comparing(File::getName));
        for (File file : files) {
            if (!file.isFile() || !file.getName().endsWith(".jar")) {
                continue;
            }
            scanJar(file, 0, false);
        }
    }

    private void scanJar(File jarFile, int depth, boolean nested) {
        String canonical;
        try {
            canonical = jarFile.getCanonicalPath();
        } catch (IOException e) {
            canonical = jarFile.getAbsolutePath();
        }
        if (!seenSources.add(canonical)) {
            return;
        }

        ModInfo mod = null;
        try {
            mod = ModParsers.parseJar(jarFile.toPath(), side);
            if (mod != null) {
                mod.nested = nested;
                addMod(mod);
            } else {
                LOGGER.debug("Skipping {} since it contains no abyss.mod.toml, quilt.mod.json or riftmod.json", jarFile);
            }
        } catch (ZipException e) {
            LOGGER.error("Could not read file {} as a jar file", jarFile, e);
            return;
        } catch (IOException e) {
            LOGGER.error("Failed to inspect mod jar {}", jarFile, e);
            return;
        }

        if (depth >= MAX_NESTED_DEPTH || nestedCount >= MAX_NESTED_JARS) {
            return;
        }

        Set<String> nestedEntries = new LinkedHashSet<>();
        try (ZipFile zip = new ZipFile(jarFile)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                if (!entry.isDirectory() && name.startsWith("META-INF/jars/") && name.endsWith(".jar")) {
                    nestedEntries.add(name);
                }
            }
            if (mod != null) {
                for (String declared : mod.nestedJarPaths) {
                    String normalized = normalizeEntryName(declared);
                    if (zip.getEntry(normalized) != null) {
                        nestedEntries.add(normalized);
                    }
                }
            }

            for (String entryName : nestedEntries) {
                if (nestedCount >= MAX_NESTED_JARS) {
                    LOGGER.warn("Nested jar limit reached; ignoring remaining nested jars in {}", jarFile);
                    break;
                }
                ZipEntry entry = zip.getEntry(entryName);
                if (entry == null) {
                    continue;
                }
                byte[] bytes;
                try (InputStream in = zip.getInputStream(entry)) {
                    bytes = IoUtils.readAllBytes(in);
                }
                String hash = IoUtils.sha256(bytes);
                if (!scannedNestedHashes.add(hash)) {
                    continue;
                }
                nestedCount++;
                try {
                    Path extracted = extractNestedJar(bytes, hash);
                    scanJar(extracted.toFile(), depth + 1, true);
                } catch (IOException e) {
                    LOGGER.error("Failed to extract nested jar {} from {}", entryName, jarFile, e);
                }
            }
        } catch (IOException e) {
            LOGGER.error("Failed to scan nested jars in {}", jarFile, e);
        }
    }

    private Path extractNestedJar(byte[] bytes, String hash) throws IOException {
        File nestedDir = new File(cacheDir, AbyssConstants.NESTED_JAR_DIR);
        if (!nestedDir.exists()) {
            nestedDir.mkdirs();
        }
        Path target = new File(nestedDir, hash + ".jar").toPath();
        if (!Files.isRegularFile(target) || Files.size(target) == 0) {
            IoUtils.writeAtomically(target, bytes);
        }
        return target;
    }

    private static String normalizeEntryName(String path) {
        String normalized = path.replace('\\', '/');
        if (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }
        return normalized;
    }

    private void addMod(ModInfo mod) {
        if (mod.id == null || mod.id.isBlank()) {
            throw new IllegalArgumentException("Mod manifest is missing an id: " + mod.source);
        }
        ModInfo existing = mods.get(mod.id);
        if (existing != null) {
            if (existing.source != null && mod.source != null
                    && existing.source.equals(mod.source)) {
                return;
            }
            throw new DuplicateModException(mod, existing);
        }
        mods.put(mod.id, mod);
        LOGGER.info("Loaded mod '{}' {} [{}] from {}", mod.id, mod.version, mod.format.manifestName, mod.source);
    }
}

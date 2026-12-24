package dev.abyssloader.remap;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.abyssloader.AbyssConstants;
import dev.abyssloader.mod.ModInfo;
import dev.abyssloader.util.IoUtils;
import net.fabricmc.accesswidener.AccessWidenerReader;
import net.fabricmc.accesswidener.AccessWidenerRemapper;
import net.fabricmc.accesswidener.AccessWidenerWriter;
import net.fabricmc.tinyremapper.InputTag;
import net.fabricmc.tinyremapper.NonClassCopyMode;
import net.fabricmc.tinyremapper.OutputConsumerPath;
import net.fabricmc.tinyremapper.TinyRemapper;
import net.fabricmc.tinyremapper.extension.mixin.MixinExtension;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Runtime remapper for Quilt 1.20.1 mods. Remaps mod classes, Mixin
 * annotations (through Tiny Remapper's {@link MixinExtension}), Mixin refmaps
 * and access wideners from {@code hashed} or {@code intermediary} into the
 * official runtime namespace of Minecraft 1.20.1.
 *
 * <p>Results are cached in {@code .abyss/cache/} under
 * {@code <sha256>-<namespace>-to-official.jar}, so later launches reuse the
 * remapped jar without running Tiny Remapper again.</p>
 */
public class QuiltRemapper {
    private static final Logger LOGGER = LogManager.getLogger("AbyssLoader/Remap");
    private static final Map<String, Object> LOCKS = new ConcurrentHashMap<>();

    private final Path cacheDir;
    private final List<Path> analysisClasspath;
    private final boolean enabled;

    public QuiltRemapper(Path cacheDir, List<Path> analysisClasspath, boolean enabled) {
        this.cacheDir = cacheDir;
        this.analysisClasspath = analysisClasspath == null ? Collections.emptyList() : analysisClasspath;
        this.enabled = enabled;
    }

    public QuiltRemapper(Path cacheDir, List<Path> analysisClasspath) {
        this(cacheDir, analysisClasspath, true);
    }

    /** Remaps a Quilt mod jar in place (updates {@link ModInfo#source}). */
    public ModInfo remapIfNeeded(ModInfo mod) {
        if (!enabled || mod == null || !mod.isQuilt() || mod.source == null || !mod.source.isFile()) {
            return mod;
        }
        String namespace = resolveNamespace(mod);
        if (namespace == null) {
            return mod;
        }
        try {
            Path remapped = remap(mod.source.toPath(), namespace);
            if (mod.originalSource == null) {
                mod.originalSource = mod.source;
            }
            mod.source = remapped.toFile();
            mod.remapped = true;
            mod.remapNamespace = namespace;
            LOGGER.info("Remapped Quilt mod '{}' from {} to official -> {}", mod.id, namespace, remapped);
        } catch (IOException | RuntimeException e) {
            throw new RuntimeException("Failed to remap Quilt mod '" + mod.id + "' from " + namespace + " to official", e);
        }
        return mod;
    }

    /** Determines the source namespace of a Quilt mod. */
    public static String resolveNamespace(ModInfo mod) {
        String declared = null;
        if (mod.intermediateMappings != null) {
            String lower = mod.intermediateMappings.toLowerCase(Locale.ROOT);
            if (lower.contains("intermediary")) {
                declared = MappingData.INTERMEDIARY;
            } else if (lower.contains("hashed")) {
                declared = MappingData.HASHED;
            }
        }
        String detected = detectNamespace(mod.source);
        if (detected != null) {
            if (declared != null && !declared.equals(detected)) {
                LOGGER.warn("Mod '{}' declares {} mappings but its classes reference {} names; using {}",
                        mod.id, declared, detected, detected);
            }
            return detected;
        }
        if (declared != null) {
            return declared;
        }
        // Quilt's default intermediate_mappings value is org.quiltmc:hashed.
        return MappingData.HASHED;
    }

    /** Inspects class constant pools to see which namespace a jar was compiled against. */
    public static String detectNamespace(File jarFile) {
        if (jarFile == null || !jarFile.isFile()) {
            return null;
        }
        byte[] hashedMarker = "net/minecraft/unmapped/".getBytes(StandardCharsets.US_ASCII);
        byte[] intermediaryMarker = "net/minecraft/class_".getBytes(StandardCharsets.US_ASCII);
        try (ZipFile zip = new ZipFile(jarFile)) {
            java.util.Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory() || !entry.getName().endsWith(".class")) {
                    continue;
                }
                if (entry.getSize() > 8 * 1024 * 1024) {
                    continue;
                }
                byte[] bytes;
                try (InputStream in = zip.getInputStream(entry)) {
                    bytes = IoUtils.readAllBytes(in);
                }
                if (contains(bytes, hashedMarker)) {
                    return MappingData.HASHED;
                }
                if (contains(bytes, intermediaryMarker)) {
                    return MappingData.INTERMEDIARY;
                }
            }
        } catch (IOException ignored) {
            return null;
        }
        return null;
    }

    private static boolean contains(byte[] haystack, byte[] needle) {
        outer:
        for (int i = 0; i <= haystack.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }

    public Path cachePathFor(Path inputJar, String namespace) throws IOException {
        String hash = IoUtils.sha256(inputJar);
        return cacheDir.resolve(hash + "-" + namespace + AbyssConstants.REMAP_CACHE_SUFFIX);
    }

    public Path remap(Path inputJar, String namespace) throws IOException {
        String normalized = namespace.toLowerCase(Locale.ROOT);
        if (!normalized.equals(MappingData.HASHED) && !normalized.equals(MappingData.INTERMEDIARY)) {
            throw new IllegalArgumentException("Unsupported remap namespace: " + namespace);
        }
        Files.createDirectories(cacheDir);
        Path cachePath = cachePathFor(inputJar, normalized);
        Object lock = LOCKS.computeIfAbsent(cachePath.toAbsolutePath().toString(), ignored -> new Object());
        synchronized (lock) {
            if (isValidJar(cachePath)) {
                LOGGER.debug("Using cached remapped jar {}", cachePath);
                return cachePath;
            }
            Files.deleteIfExists(cachePath);
            // Tiny Remapper's OutputConsumerPath wants a non-existing archive path.
            Path tinyOut = cacheDir.resolve("abyss-remap-" + java.util.UUID.randomUUID() + ".jar");
            Files.deleteIfExists(tinyOut);
            Path finalTmp = cacheDir.resolve("abyss-remap-" + java.util.UUID.randomUUID() + ".jar.tmp");
            Files.deleteIfExists(finalTmp);
            try {
                runTinyRemapper(inputJar, tinyOut, normalized);
                postProcess(inputJar, tinyOut, finalTmp, normalized);
                try {
                    Files.move(finalTmp, cachePath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                    Files.move(finalTmp, cachePath, StandardCopyOption.REPLACE_EXISTING);
                }
                LOGGER.debug("Cached remapped jar at {}", cachePath);
                return cachePath;
            } finally {
                Files.deleteIfExists(tinyOut);
                Files.deleteIfExists(finalTmp);
            }
        }
    }

    private void runTinyRemapper(Path inputJar, Path outputJar, String namespace) throws IOException {
        MappingData mappings = MappingData.load(namespace);
        TinyRemapper remapper = TinyRemapper.newRemapper()
                .withMappings(mappings.asTinyRemapperProvider())
                .renameInvalidLocals(true)
                .threads(Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors())))
                .extension(new MixinExtension())
                .build();
        try {
            List<Path> classpath = prepareAnalysisClasspath(namespace);
            if (!classpath.isEmpty()) {
                remapper.readClassPath(classpath.toArray(new Path[0]));
            }
            InputTag tag = remapper.createInputTag();
            remapper.readInputs(tag, inputJar);
            try (OutputConsumerPath consumer = new OutputConsumerPath.Builder(outputJar).assumeArchive(true).build()) {
                consumer.addNonClassFiles(inputJar, NonClassCopyMode.FIX_META_INF, remapper);
                remapper.apply(consumer, tag);
            }
        } finally {
            remapper.finish();
        }
    }

    /**
     * Tiny Remapper needs its analysis classpath in the same namespace as the
     * input mod. The runtime game jars are in the official namespace, so build
     * (and cache) source-namespace analysis stubs for each game jar.
     */
    private List<Path> prepareAnalysisClasspath(String namespace) throws IOException {
        Set<Path> classpath = new LinkedHashSet<>();
        for (Path path : analysisClasspath) {
            if (path == null || !Files.exists(path)) {
                continue;
            }
            if (Files.isDirectory(path)) {
                classpath.add(path);
            } else {
                classpath.add(SourceAnalysisClasspath.prepare(path, cacheDir, namespace));
            }
        }
        return new ArrayList<>(classpath);
    }

    private void postProcess(Path originalJar, Path tinyOutputJar, Path finalJar, String namespace) throws IOException {
        MappingData mappings = MappingData.load(namespace);
        Set<String> refmapEntries = new LinkedHashSet<>();
        try (ZipFile original = new ZipFile(originalJar.toFile());
             ZipFile remapped = new ZipFile(tinyOutputJar.toFile())) {
            java.util.Enumeration<? extends ZipEntry> remappedEntries = remapped.entries();
            while (remappedEntries.hasMoreElements()) {
                ZipEntry entry = remappedEntries.nextElement();
                if (!entry.isDirectory() && entry.getName().endsWith(".refmap.json")) {
                    refmapEntries.add(entry.getName());
                }
            }
            collectReferencedRefmaps(original, refmapEntries);
            collectReferencedRefmaps(remapped, refmapEntries);

            RefmapRemapper refmapRemapper;
            try {
                refmapRemapper = RefmapRemapper.forJar(originalJar.toFile(), mappings);
            } catch (IOException e) {
                refmapRemapper = new RefmapRemapper(mappings, Collections.emptyMap());
            }

            Set<String> written = new HashSet<>();
            try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(finalJar))) {
                java.util.Enumeration<? extends ZipEntry> entries = remapped.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry entry = entries.nextElement();
                    String name = entry.getName();
                    if (entry.isDirectory()) {
                        out.putNextEntry(new ZipEntry(name));
                        out.closeEntry();
                        continue;
                    }
                    if (!written.add(name)) {
                        continue;
                    }
                    byte[] data;
                    try (InputStream in = remapped.getInputStream(entry)) {
                        data = IoUtils.readAllBytes(in);
                    }
                    if (refmapEntries.contains(name)) {
                        String json = new String(data, StandardCharsets.UTF_8);
                        String remappedJson = refmapRemapper.remap(json);
                        data = remappedJson.getBytes(StandardCharsets.UTF_8);
                    } else if (name.endsWith(".accesswidener")) {
                        data = remapAccessWidener(data);
                    }
                    ZipEntry outEntry = new ZipEntry(name);
                    outEntry.setTime(entry.getTime());
                    out.putNextEntry(outEntry);
                    out.write(data);
                    out.closeEntry();
                }
            }
        }
    }

    private void collectReferencedRefmaps(ZipFile zip, Set<String> refmapEntries) {
        java.util.Enumeration<? extends ZipEntry> entries = zip.entries();
        while (entries.hasMoreElements()) {
            ZipEntry entry = entries.nextElement();
            String name = entry.getName();
            if (entry.isDirectory() || name.contains("/") || !name.endsWith(".json") || entry.getSize() > 1024 * 1024) {
                continue;
            }
            try (InputStream in = zip.getInputStream(entry)) {
                JsonElement parsed = JsonParser.parseString(IoUtils.readUtf8(in));
                if (!parsed.isJsonObject()) {
                    continue;
                }
                JsonObject object = parsed.getAsJsonObject();
                if (object.has("refmap") && object.get("refmap").isJsonPrimitive()) {
                    String refmap = object.get("refmap").getAsString();
                    if (refmap != null && !refmap.isBlank()) {
                        String normalized = refmap.startsWith("/") ? refmap.substring(1) : refmap;
                        if (zip.getEntry(normalized) != null) {
                            refmapEntries.add(normalized);
                        }
                    }
                }
            } catch (IOException | RuntimeException ignored) {
                // Not JSON or not a mixin config; skip it.
            }
        }
    }

    /** Remaps access wideners in the Quilt/Fabric source namespace to official. */
    private byte[] remapAccessWidener(byte[] data) {
        String namespace = null;
        try {
            AccessWidenerReader.Header header = AccessWidenerReader.readHeader(data);
            namespace = header.getNamespace();
            if (namespace == null || namespace.equalsIgnoreCase(MappingData.OFFICIAL)
                    || namespace.equalsIgnoreCase("named")) {
                return data;
            }
            if (!namespace.equalsIgnoreCase(MappingData.HASHED) && !namespace.equalsIgnoreCase(MappingData.INTERMEDIARY)) {
                return data;
            }
            MappingData mappings = MappingData.load(namespace);
            AccessWidenerWriter writer = new AccessWidenerWriter(header.getVersion());
            AccessWidenerRemapper remapper = new AccessWidenerRemapper(
                    writer, mappings.asAsmRemapper(), namespace, MappingData.OFFICIAL);
            String text = new String(data, StandardCharsets.UTF_8);
            new AccessWidenerReader(remapper).read(new java.io.BufferedReader(new StringReader(text)));
            return writer.write();
        } catch (RuntimeException | IOException e) {
            LOGGER.warn("Failed to remap access widener (namespace {}): {}", namespace, e.toString());
            return data;
        }
    }

    private static boolean isValidJar(Path path) {
        if (!Files.isRegularFile(path)) {
            return false;
        }
        try {
            if (Files.size(path) == 0) {
                return false;
            }
            try (ZipFile zip = new ZipFile(path.toFile())) {
                return zip.size() > 0;
            }
        } catch (IOException e) {
            return false;
        }
    }
}

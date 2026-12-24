package dev.abyssloader.mod;

import dev.abyssloader.Side;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Dispatches manifest parsing to one of the three supported mod formats. */
public final class ModParsers {
    private ModParsers() {}

    /**
     * Reads the highest-priority manifest from a jar:
     * {@code abyss.mod.toml} > {@code quilt.mod.json} > {@code riftmod.json}.
     */
    public static ModInfo parseJar(Path jarPath, Side side) throws IOException {
        try (ZipFile zip = new ZipFile(jarPath.toFile())) {
            for (ModFormat format : ModFormat.values()) {
                ZipEntry entry = zip.getEntry(format.manifestName);
                if (entry != null) {
                    try (InputStream in = zip.getInputStream(entry)) {
                        return parse(format, in, jarPath.toFile(), side);
                    }
                }
            }
        }
        return null;
    }

    /** Reads a manifest from an unpacked directory, if present. */
    public static ModInfo parseDirectory(File directory, Side side) throws IOException {
        for (ModFormat format : ModFormat.values()) {
            File manifest = new File(directory, format.manifestName);
            if (manifest.isFile()) {
                try (InputStream in = Files.newInputStream(manifest.toPath())) {
                    return parse(format, in, directory, side);
                }
            }
        }
        return null;
    }

    public static ModInfo parse(ModFormat format, InputStream in, File source, Side side) {
        switch (format) {
            case ABYSS_TOML:
                return AbyssTomlParser.parse(in, source);
            case RIFT_JSON:
                return RiftJsonParser.parse(in, source);
            case QUILT_JSON:
                return QuiltJsonParser.parse(in, source, side);
            default:
                throw new IllegalArgumentException("Unknown mod format: " + format);
        }
    }
}

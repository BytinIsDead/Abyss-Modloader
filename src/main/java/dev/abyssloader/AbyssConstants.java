package dev.abyssloader;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/**
 * Build-time constants for Abyss Loader. Values are filled in by Gradle's
 * resource processing from {@code abyss-version.properties}.
 */
public final class AbyssConstants {
    public static final String NAME = "Abyss Loader";
    public static final String GROUP = "dev.abyssloader";
    public static final String VERSION_RESOURCE = "/abyss-version.properties";

    public static final String CLIENT_MAIN_CLASS = "net.minecraft.client.main.Main";
    public static final String SERVER_MAIN_CLASS = "net.minecraft.server.Main";

    public static final String MIXIN_SERVICE_PROPERTY = "mixin.service";
    public static final String MIXIN_BOOTSTRAP_SERVICE_PROPERTY = "mixin.bootstrapService";
    public static final String SIDE_PROPERTY = "abyss.side";

    public static final String REMAP_CACHE_SUFFIX = "-to-official.jar";
    public static final String NESTED_JAR_DIR = "nested";

    private static final Properties BUILD_INFO = loadBuildInfo();

    private AbyssConstants() {}

    private static Properties loadBuildInfo() {
        Properties properties = new Properties();
        try (InputStream in = AbyssConstants.class.getResourceAsStream(VERSION_RESOURCE)) {
            if (in != null) {
                properties.load(in);
            }
        } catch (IOException ignored) {
            // Fall back to defaults below.
        }
        return properties;
    }

    public static String version() {
        return BUILD_INFO.getProperty("version", "2.0.0").trim();
    }

    public static String minecraftVersion() {
        return BUILD_INFO.getProperty("minecraft_version", "1.20.1").trim();
    }
}

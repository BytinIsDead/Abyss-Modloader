package dev.abyssloader;

import dev.abyssloader.launch.LaunchOptions;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.List;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LaunchOptionsTest {
    @Test
    void parsesExplicitLoaderOptionsAndKeepsGameArgs() {
        LaunchOptions options = LaunchOptions.parse(new String[]{
                "--side", "server",
                "--modsDir", "custom-mods",
                "--cacheDir", "custom-cache",
                "--gameDir", "game",
                "--no-remap",
                "--no-mixin",
                "--no-classpath-mods",
                "--dryRun",
                "--username", "Steve",
                "--version", "1.20.1"
        }, new Properties());

        assertEquals(Side.SERVER, options.side);
        assertTrue(options.sideExplicit);
        assertEquals(new File("custom-mods"), options.modsDir);
        assertEquals(new File("custom-cache"), options.cacheDir);
        assertEquals(new File("game"), options.gameDir);
        assertEquals(new File("game/config"), options.configDir);
        assertTrue(options.noRemap);
        assertTrue(options.noMixin);
        assertTrue(options.noClasspathMods);
        assertTrue(options.dryRun);
        assertEquals(List.of("--gameDir", "game", "--username", "Steve", "--version", "1.20.1"), options.gameArgs);
        assertEquals("net.minecraft.server.Main", options.resolveMainClass());
    }

    @Test
    void detectsClientSideFromLauncherArgsByDefault() {
        LaunchOptions options = LaunchOptions.parse(new String[]{
                "--username", "Alex", "--uuid", "1234", "--accessToken", "token", "--gameDir", "inst"
        }, new Properties());
        assertEquals(Side.CLIENT, options.side);
        assertFalse(options.sideExplicit);
        assertEquals(new File("inst/mods"), options.modsDir);
        assertEquals(new File("inst/config"), options.configDir);
        assertEquals(new File("inst/.abyss/cache"), options.cacheDir);
        assertTrue(options.gameArgs.contains("--gameDir"));
        assertEquals("net.minecraft.client.main.Main", options.resolveMainClass());
    }

    @Test
    void detectsServerSideFromNogui() {
        LaunchOptions options = LaunchOptions.parse(new String[]{"nogui"}, new Properties());
        assertEquals(Side.SERVER, options.side);
        assertEquals("net.minecraft.server.Main", options.resolveMainClass());
    }

    @Test
    void keepsMinecraftClientServerArgument() {
        LaunchOptions options = LaunchOptions.parse(new String[]{
                "--server", "example.org", "--port", "25565", "--username", "Alex"
        }, new Properties());
        assertEquals(Side.CLIENT, options.side);
        assertTrue(options.gameArgs.contains("--server"));
        assertTrue(options.gameArgs.contains("example.org"));
        assertTrue(options.gameArgs.contains("--port"));
    }

    @Test
    void translatesLegacyRiftTweakers() {
        LaunchOptions server = LaunchOptions.parse(new String[]{
                "--tweakClass", "org.dimdev.riftloader.launch.RiftLoaderServerTweaker", "nogui"
        }, new Properties());
        assertEquals(Side.SERVER, server.side);
        assertEquals("org.dimdev.riftloader.launch.RiftLoaderServerTweaker", server.tweakClass);
        assertFalse(server.gameArgs.contains("--tweakClass"));
        assertEquals(List.of("nogui"), server.gameArgs);

        LaunchOptions client = LaunchOptions.parse(new String[]{
                "--tweakClass", "org.dimdev.riftloader.launch.RiftLoaderClientTweaker", "--username", "Alex"
        }, new Properties());
        assertEquals(Side.CLIENT, client.side);
        assertFalse(client.gameArgs.contains("--tweakClass"));
    }

    @Test
    void usesSidePropertyAsFallback() {
        Properties props = new Properties();
        props.setProperty("abyss.side", "server");
        LaunchOptions options = LaunchOptions.parse(new String[]{"--username", "Alex"}, props);
        assertEquals(Side.SERVER, options.side);
        LaunchOptions overridden = LaunchOptions.parse(new String[]{"--side", "client"}, props);
        assertEquals(Side.CLIENT, overridden.side);
    }

    @Test
    void handlesProfileAndInstallDirectories() {
        LaunchOptions profiles = LaunchOptions.parse(new String[]{"--generate-profiles", "out"}, new Properties());
        assertEquals(new File("out"), profiles.generateProfilesDir);
        assertNull(profiles.installVanillaDir);

        LaunchOptions vanilla = LaunchOptions.parse(new String[]{"--install-vanilla", "mc"}, new Properties());
        assertEquals(new File("mc"), vanilla.installVanillaDir);
        assertNull(vanilla.generateProfilesDir);

        LaunchOptions mainOverride = LaunchOptions.parse(new String[]{
                "--mainClass", "com.example.Main", "--gameJar", "mc.jar", "--side", "client"
        }, new Properties());
        assertEquals("com.example.Main", mainOverride.resolveMainClass());
        assertEquals(new File("mc.jar"), mainOverride.gameJar);

        assertThrows(IllegalArgumentException.class,
                () -> LaunchOptions.parse(new String[]{"--modsDir"}, new Properties()));
    }
}

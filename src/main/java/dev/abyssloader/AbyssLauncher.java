package dev.abyssloader;

import dev.abyssloader.classloader.AbyssClassLoader;
import dev.abyssloader.launch.LaunchOptions;
import dev.abyssloader.launch.LauncherProfileGenerator;
import dev.abyssloader.mod.ModInfo;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

/**
 * Standalone Java 17 main bootstrapper replacing Rift's LaunchWrapper
 * {@code ITweaker} entry. It loads mods through {@link AbyssLoader}, then
 * invokes {@code net.minecraft.client.main.Main} or {@code net.minecraft.server.Main}
 * through the transforming {@link AbyssClassLoader}.
 */
public final class AbyssLauncher {
    private AbyssLauncher() {}

    public static void main(String[] args) throws Throwable {
        if (args.length == 0) {
            printUsage();
            return;
        }
        LaunchOptions options = LaunchOptions.parse(args, System.getProperties());
        if (options.generateProfilesDir != null) {
            List<Path> generated = LauncherProfileGenerator.generateAll(
                    options.generateProfilesDir, AbyssConstants.version(), AbyssConstants.minecraftVersion());
            for (Path path : generated) {
                System.out.println("Generated " + path);
            }
            return;
        }
        if (options.installVanillaDir != null) {
            Path versionJson = LauncherProfileGenerator.installVanillaProfile(
                    options.installVanillaDir, AbyssConstants.version(), AbyssConstants.minecraftVersion());
            System.out.println("Installed vanilla launcher profile: " + versionJson);
            return;
        }
        int exitCode = run(options);
        if (exitCode != 0) {
            System.exit(exitCode);
        }
    }

    public static int run(LaunchOptions options) throws Throwable {
        LoadContext context = options.toLoadContext();
        if (options.gameJar != null && options.gameJar.isFile()) {
            context.gameClasspath.add(options.gameJar);
        } else {
            context.gameClasspath.addAll(detectGameJars(options.side));
        }

        AbyssLoader loader = new AbyssLoader();
        loader.load(context);

        if (options.dryRun) {
            System.out.println("Abyss Loader dry run complete");
            System.out.println("Side: " + loader.getSide().id());
            System.out.println("Mods: " + loader.getMods().size());
            for (ModInfo mod : loader.getMods()) {
                System.out.println(" - " + mod.id + " " + mod.version + " [" + mod.format.manifestName + "]"
                        + (mod.remapped ? " (remapped from " + mod.remapNamespace + ")" : ""));
            }
            System.out.println("Mixin configs: " + loader.getMixinConfigs());
            System.out.println("Main class: " + options.resolveMainClass());
            System.out.println("Game args: " + options.gameArgs);
            return 0;
        }

        String mainClassName = options.resolveMainClass();
        ClassLoader classLoader = loader.getClassLoader();
        Class<?> mainClass;
        try {
            mainClass = Class.forName(mainClassName, true, classLoader);
        } catch (ClassNotFoundException e) {
            throw new ClassNotFoundException("Could not find Minecraft main class '" + mainClassName
                    + "'. Add the Minecraft 1.20.1+ game jar to the classpath or pass --gameJar <path>.", e);
        }
        Method main = mainClass.getMethod("main", String[].class);
        try {
            main.invoke(null, (Object) options.gameArgs.toArray(new String[0]));
        } catch (InvocationTargetException e) {
            throw e.getCause() != null ? e.getCause() : e;
        }
        return 0;
    }

    /** Finds the Minecraft game jar(s) on the JVM classpath by scanning for Main classes. */
    public static List<File> detectGameJars(Side side) {
        String classpath = System.getProperty("java.class.path", "");
        if (classpath.isEmpty()) {
            return Collections.emptyList();
        }
        String[] markers = side == Side.SERVER
                ? new String[]{"net/minecraft/server/Main.class", "net/minecraft/client/main/Main.class"}
                : new String[]{"net/minecraft/client/main/Main.class", "net/minecraft/server/Main.class"};
        String[] entries = classpath.split(Pattern.quote(File.pathSeparator));
        for (String marker : markers) {
            Set<File> found = new LinkedHashSet<>();
            for (String entry : entries) {
                if (entry == null || entry.isEmpty()) {
                    continue;
                }
                File file = new File(entry);
                if (!file.isFile() || !file.getName().toLowerCase(Locale.ROOT).endsWith(".jar")) {
                    continue;
                }
                try (ZipFile zip = new ZipFile(file)) {
                    if (zip.getEntry(marker) != null) {
                        found.add(file.getAbsoluteFile());
                    }
                } catch (IOException ignored) {
                    // Not a readable jar.
                }
            }
            if (!found.isEmpty()) {
                return new ArrayList<>(found);
            }
        }
        return Collections.emptyList();
    }

    public static void printUsage() {
        System.out.println("Abyss Loader " + AbyssConstants.version() + " for Minecraft "
                + AbyssConstants.minecraftVersion() + "+");
        System.out.println("Usage: java -cp <classpath> " + AbyssLauncher.class.getName() + " [abyss options] <minecraft args>");
        System.out.println();
        System.out.println("Abyss Loader options:");
        System.out.println("  --side <client|server>     Force the game side (default: auto-detect, then client)");
        System.out.println("  --client | --server        Force client or server side");
        System.out.println("  --modsDir <dir>            Mod directory (default: <gameDir>/mods)");
        System.out.println("  --configDir <dir>          Config directory (default: <gameDir>/config)");
        System.out.println("  --cacheDir <dir>           Remap cache directory (default: <gameDir>/.abyss/cache)");
        System.out.println("  --gameJar <jar>            Minecraft 1.20.1+ game jar to load");
        System.out.println("  --mainClass <class>        Override the game main class");
        System.out.println("  --no-remap                 Disable Quilt runtime remapping");
        System.out.println("  --no-mixin                 Disable Sponge Mixin");
        System.out.println("  --no-classpath-mods        Ignore mod manifests found on the classpath");
        System.out.println("  --dryRun                   Load mods and print a summary without starting Minecraft");
        System.out.println("  --generate-profiles <dir>  Generate Prism/MultiMC and vanilla launcher profiles and exit");
        System.out.println("  --install-vanilla <dir>    Install the vanilla launcher profile into a Minecraft directory and exit");
        System.out.println();
        System.out.println("Bundled runtime mappings target Minecraft " + AbyssConstants.minecraftVersion()
                + "; remapping newer game versions needs matching mappings.");
    }
}

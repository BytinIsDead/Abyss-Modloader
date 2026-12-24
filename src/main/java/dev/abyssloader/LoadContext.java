package dev.abyssloader;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Configuration for one {@link AbyssLoader} startup: side, directories,
 * remapping/Mixin toggles and optional classpath additions.
 */
public class LoadContext {
    public Side side = Side.CLIENT;
    public File modsDir = new File("mods");
    public File configDir = new File("config");
    public File cacheDir = new File(".abyss/cache");
    public boolean remapQuiltMods = true;
    public boolean enableMixin = true;
    public boolean includeClasspathMods = true;
    public boolean dryRun;
    public File gameJar;
    public String mainClass;
    public ClassLoader parentClassLoader;
    public List<String> extraMixinConfigs = new ArrayList<>();
    public List<File> gameClasspath = new ArrayList<>();
    public List<File> extraClasspath = new ArrayList<>();

    public static LoadContext defaults(Side side) {
        LoadContext context = new LoadContext();
        context.side = side == null ? Side.CLIENT : side;
        return context;
    }

    /** Returns a copy with directories resolved relative to {@code gameDir}. */
    public LoadContext withGameDir(File gameDir) {
        if (gameDir != null) {
            if (modsDir == null) {
                modsDir = new File(gameDir, "mods");
            }
            if (configDir == null) {
                configDir = new File(gameDir, "config");
            }
            if (cacheDir == null) {
                cacheDir = new File(gameDir, ".abyss/cache");
            }
        }
        return this;
    }
}

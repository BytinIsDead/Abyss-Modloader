package dev.abyssloader.launch;

import dev.abyssloader.AbyssConstants;
import dev.abyssloader.LoadContext;
import dev.abyssloader.Side;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

/**
 * Parses Abyss Loader command line options while preserving the Minecraft
 * launcher's arguments for the game's main class.
 */
public class LaunchOptions {
    public Side side = Side.CLIENT;
    public boolean sideExplicit;
    public File modsDir;
    public File cacheDir;
    public File configDir;
    public File gameDir;
    public File gameJar;
    public String mainClass;
    public boolean noRemap;
    public boolean noMixin;
    public boolean noClasspathMods;
    public boolean dryRun;
    public File generateProfilesDir;
    public File installVanillaDir;
    public String tweakClass;
    public final List<String> gameArgs = new ArrayList<>();
    public final List<String> rawArgs = new ArrayList<>();

    public static LaunchOptions parse(String[] args, Properties properties) {
        LaunchOptions options = new LaunchOptions();
        options.rawArgs.addAll(java.util.Arrays.asList(args));

        String propertySide = properties != null ? properties.getProperty(AbyssConstants.SIDE_PROPERTY) : null;
        if (propertySide != null && !propertySide.isBlank()) {
            options.setSide(Side.fromName(propertySide), true);
        }

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (arg == null) {
                continue;
            }
            switch (arg) {
                case "--side":
                    if (i + 1 < args.length) {
                        options.setSide(Side.fromName(args[++i]), true);
                    }
                    break;
                case "--client":
                    options.setSide(Side.CLIENT, true);
                    break;
                case "--server":
                    // Minecraft's client uses "--server <host>"; only treat a
                    // standalone "--server" as the loader's side switch.
                    if (i + 1 < args.length && !args[i + 1].startsWith("-")) {
                        options.gameArgs.add(arg);
                        if (!options.sideExplicit) {
                            options.setSide(Side.CLIENT, false);
                        }
                    } else {
                        options.setSide(Side.SERVER, true);
                    }
                    break;
                case "--modsDir":
                    options.modsDir = new File(options.next(args, ++i, arg));
                    break;
                case "--cacheDir":
                    options.cacheDir = new File(options.next(args, ++i, arg));
                    break;
                case "--configDir":
                    options.configDir = new File(options.next(args, ++i, arg));
                    break;
                case "--gameDir":
                    // Legitimate Minecraft argument: remember it but keep it.
                    if (i + 1 < args.length) {
                        options.gameDir = new File(args[i + 1]);
                    }
                    options.gameArgs.add(arg);
                    if (i + 1 < args.length) {
                        options.gameArgs.add(args[++i]);
                    }
                    break;
                case "--gameJar":
                    options.gameJar = new File(options.next(args, ++i, arg));
                    break;
                case "--mainClass":
                    options.mainClass = options.next(args, ++i, arg);
                    break;
                case "--no-remap":
                    options.noRemap = true;
                    break;
                case "--no-mixin":
                    options.noMixin = true;
                    break;
                case "--no-classpath-mods":
                    options.noClasspathMods = true;
                    break;
                case "--dryRun":
                case "--dry-run":
                    options.dryRun = true;
                    break;
                case "--generate-profiles":
                    options.generateProfilesDir = new File(options.next(args, ++i, arg));
                    break;
                case "--install-vanilla":
                    options.installVanillaDir = new File(options.next(args, ++i, arg));
                    break;
                case "--tweakClass":
                    if (i + 1 < args.length) {
                        options.applyLegacyTweaker(args[++i]);
                    }
                    break;
                default:
                    options.gameArgs.add(arg);
                    break;
            }
        }

        if (!options.sideExplicit && options.tweakClass == null) {
            options.detectSideFromGameArgs();
        }
        options.resolveDirectories();
        return options;
    }

    private String next(String[] args, int index, String option) {
        if (index >= args.length) {
            throw new IllegalArgumentException("Option " + option + " requires a value");
        }
        return args[index];
    }

    private void setSide(Side newSide, boolean explicit) {
        if (newSide == null) {
            return;
        }
        if (explicit || !sideExplicit) {
            this.side = newSide == Side.SERVER ? Side.SERVER : Side.CLIENT;
        }
        if (explicit) {
            this.sideExplicit = true;
        }
    }

    private void applyLegacyTweaker(String className) {
        tweakClass = className;
        String lower = className.toLowerCase(Locale.ROOT);
        if (lower.contains("server")) {
            setSide(Side.SERVER, true);
        } else if (lower.contains("client")) {
            setSide(Side.CLIENT, true);
        }
    }

    private void detectSideFromGameArgs() {
        boolean clientHint = false;
        boolean serverHint = false;
        for (String arg : gameArgs) {
            if (arg == null) {
                continue;
            }
            switch (arg) {
                case "--assetsDir":
                case "--assetIndex":
                case "--accessToken":
                case "--userProperties":
                case "--username":
                case "--uuid":
                case "--versionType":
                case "--demo":
                case "--width":
                case "--height":
                case "--userType":
                case "--clientId":
                case "--xuid":
                    clientHint = true;
                    break;
                case "nogui":
                case "--nogui":
                case "--initSettings":
                case "--port":
                case "--world":
                    serverHint = true;
                    break;
                default:
                    break;
            }
        }
        if (serverHint && !clientHint) {
            side = Side.SERVER;
        } else if (clientHint) {
            side = Side.CLIENT;
        }
        // Default remains CLIENT when no hints are present.
    }

    private void resolveDirectories() {
        File base = gameDir;
        if (modsDir == null) {
            modsDir = base != null ? new File(base, "mods") : new File("mods");
        }
        if (configDir == null) {
            configDir = base != null ? new File(base, "config") : new File("config");
        }
        if (cacheDir == null) {
            cacheDir = base != null ? new File(base, ".abyss/cache") : new File(".abyss/cache");
        }
    }

    public LoadContext toLoadContext() {
        LoadContext context = new LoadContext();
        context.side = side;
        context.modsDir = modsDir;
        context.configDir = configDir;
        context.cacheDir = cacheDir;
        context.remapQuiltMods = !noRemap;
        context.enableMixin = !noMixin;
        context.includeClasspathMods = !noClasspathMods;
        context.dryRun = dryRun;
        context.gameJar = gameJar;
        context.mainClass = mainClass;
        return context;
    }

    public String resolveMainClass() {
        if (mainClass != null && !mainClass.isBlank()) {
            return mainClass;
        }
        return side == Side.SERVER ? AbyssConstants.SERVER_MAIN_CLASS : AbyssConstants.CLIENT_MAIN_CLASS;
    }
}

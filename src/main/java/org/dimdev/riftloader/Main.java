package org.dimdev.riftloader;

import dev.abyssloader.AbyssConstants;
import dev.abyssloader.AbyssLauncher;
import dev.abyssloader.launch.LauncherProfileGenerator;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Legacy Rift installer entry point. The GUI installer is replaced by the
 * command line flags of {@link AbyssLauncher}; this shim forwards to them.
 *
 * @deprecated use {@link AbyssLauncher}
 */
@Deprecated
public class Main {
    public static void main(String... args) throws Throwable {
        if (args.length == 0 || args[0].equals("--install")) {
            File minecraftDir = defaultMinecraftDir();
            Path json = LauncherProfileGenerator.installVanillaProfile(
                    minecraftDir, AbyssConstants.version(), AbyssConstants.minecraftVersion());
            System.out.println("Installed Abyss Loader " + AbyssConstants.version()
                    + " for Minecraft " + AbyssConstants.minecraftVersion() + "+ into " + json);
            return;
        }
        if (args[0].equals("--server")) {
            List<String> forwarded = new ArrayList<>(Arrays.asList(args).subList(1, args.length));
            forwarded.add(0, "server");
            forwarded.add(0, "--side");
            AbyssLauncher.main(forwarded.toArray(new String[0]));
            return;
        }
        AbyssLauncher.main(args);
    }

    public static File defaultMinecraftDir() {
        String osName = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (osName.contains("win")) {
            String appData = System.getenv("APPDATA");
            if (appData != null) {
                return new File(appData, ".minecraft");
            }
        } else if (osName.contains("mac")) {
            return new File(System.getProperty("user.home"), "Library/Application Support/minecraft");
        }
        return new File(System.getProperty("user.home"), ".minecraft");
    }
}

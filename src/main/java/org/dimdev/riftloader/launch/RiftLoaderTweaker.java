package org.dimdev.riftloader.launch;

import dev.abyssloader.AbyssConstants;
import dev.abyssloader.AbyssLoader;
import dev.abyssloader.LoadContext;
import dev.abyssloader.Side;
import dev.abyssloader.classloader.AbyssClassLoader;
import dev.abyssloader.launch.LaunchTweaker;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Legacy Rift tweaker base class evolved into a {@link LaunchTweaker}. It no
 * longer depends on LaunchWrapper; {@link dev.abyssloader.AbyssLauncher} reads
 * {@code --tweakClass} and maps the old tweaker names to sides.
 *
 * @deprecated use {@link dev.abyssloader.launch.LaunchTweaker}
 */
@Deprecated
public abstract class RiftLoaderTweaker implements LaunchTweaker {
    public List<String> args = new ArrayList<>();

    protected void addArg(String name, String value) {
        args.add(name);
        if (value != null) {
            args.add(value);
        }
    }

    public void acceptOptions(List<String> args, File gameDir, File assetsDir, String profile) {
        this.args = new ArrayList<>(args == null ? Collections.emptyList() : args);
        if (profile != null && !args.contains("--version")) {
            addArg("--version", profile);
        }
        if (assetsDir != null && isClient() && !args.contains("--assetsDir")) {
            addArg("--assetsDir", assetsDir.getPath());
        }
    }

    @Override
    public void injectIntoClassLoader(AbyssClassLoader classLoader) {
        if (!AbyssLoader.active().isLoaded()) {
            LoadContext context = LoadContext.defaults(getSide());
            context.parentClassLoader = classLoader != null ? classLoader.getParent() : null;
            AbyssLoader.instance.load(context);
        }
    }

    @Override
    public Side getSide() {
        return isClient() ? Side.CLIENT : Side.SERVER;
    }

    protected boolean isClient() {
        return true;
    }

    @Override
    public String getLaunchTarget() {
        return getSide() == Side.SERVER ? AbyssConstants.SERVER_MAIN_CLASS : AbyssConstants.CLIENT_MAIN_CLASS;
    }

    @Override
    public List<String> getLaunchArguments() {
        return new ArrayList<>(args);
    }
}

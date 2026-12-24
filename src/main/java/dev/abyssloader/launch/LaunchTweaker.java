package dev.abyssloader.launch;

import dev.abyssloader.Side;
import dev.abyssloader.classloader.AbyssClassLoader;

import java.util.Collections;
import java.util.List;

/**
 * Replacement for LaunchWrapper's {@code ITweaker}. Implementations describe
 * the side, launch target and arguments; hooking into the class loader is
 * optional because {@link dev.abyssloader.AbyssLauncher} performs the actual
 * bootstrap.
 */
public interface LaunchTweaker {
    Side getSide();

    default String getLaunchTarget() {
        return getSide() == Side.SERVER
                ? dev.abyssloader.AbyssConstants.SERVER_MAIN_CLASS
                : dev.abyssloader.AbyssConstants.CLIENT_MAIN_CLASS;
    }

    default List<String> getLaunchArguments() {
        return Collections.emptyList();
    }

    default void injectIntoClassLoader(AbyssClassLoader classLoader) {
    }
}

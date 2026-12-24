package org.dimdev.riftloader;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.dimdev.riftloader.listener.InitializationListener;

/**
 * Legacy OptiFine listener from Rift's installer flow. LaunchWrapper-based
 * OptiFineClassTransformer injection is not available on Abyss Loader, so this
 * logs a warning instead of failing.
 *
 * @deprecated OptiFine is not supported by Abyss Loader
 */
@Deprecated
public class OptifineLoader implements InitializationListener {
    private static final Logger LOGGER = LogManager.getLogger("AbyssLoader/OptiFine");

    @Override
    public void onInitialization() {
        LOGGER.warn("OptiFine detected, but OptiFineClassTransformer / LaunchWrapper is not supported by Abyss Loader");
    }
}

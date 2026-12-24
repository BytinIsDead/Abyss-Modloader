package org.dimdev.rift;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.dimdev.riftloader.listener.InitializationListener;

/**
 * Compatibility shim for Rift's core {@code InitializationListener}. The old
 * 1.13 mixin configs ({@code mixins.rift.core.json} / {@code mixins.rift.hooks.json})
 * and their Minecraft-dependent hooks were moved to {@code legacy/rift-1.13}
 * and are no longer registered automatically.
 *
 * @deprecated Abyss Loader boots Mixin itself; this listener only logs.
 */
@Deprecated
public class Rift implements InitializationListener {
    private static final Logger LOGGER = LogManager.getLogger("AbyssLoader/RiftCompat");

    @Override
    public void onInitialization() {
        LOGGER.debug("Rift compatibility listener active (legacy 1.13 hooks are not loaded)");
    }
}

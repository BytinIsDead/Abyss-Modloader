package org.dimdev.riftloader.launch;

import dev.abyssloader.AbyssConstants;

/**
 * Legacy Rift client tweaker shim.
 *
 * @deprecated use {@code --side client}
 */
@Deprecated
public class RiftLoaderClientTweaker extends RiftLoaderTweaker {
    @Override
    protected boolean isClient() {
        return true;
    }

    @Override
    public String getLaunchTarget() {
        return AbyssConstants.CLIENT_MAIN_CLASS;
    }
}

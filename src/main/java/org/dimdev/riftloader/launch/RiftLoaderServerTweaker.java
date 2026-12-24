package org.dimdev.riftloader.launch;

import dev.abyssloader.AbyssConstants;

/**
 * Legacy Rift server tweaker shim.
 *
 * @deprecated use {@code --side server}
 */
@Deprecated
public class RiftLoaderServerTweaker extends RiftLoaderTweaker {
    @Override
    protected boolean isClient() {
        return false;
    }

    @Override
    public String getLaunchTarget() {
        return AbyssConstants.SERVER_MAIN_CLASS;
    }
}

package dev.abyssloader.mixin;

import org.spongepowered.asm.launch.platform.IMixinPlatformServiceAgent;
import org.spongepowered.asm.launch.platform.MixinPlatformAgentDefault;
import org.spongepowered.asm.launch.platform.container.IContainerHandle;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.util.IConsumer;

import java.util.Collection;
import java.util.Collections;

/**
 * Platform agent for the Abyss Mixin service. Its only job is reporting the
 * client/server side name to Mixin; there is no LaunchWrapper or ModLauncher
 * platform to hook into.
 */
public class AbyssMixinPlatformAgent extends MixinPlatformAgentDefault implements IMixinPlatformServiceAgent {
    @Override
    public void init() {
        // No platform init needed.
    }

    @Override
    public String getSideName() {
        return AbyssMixins.sideName();
    }

    @Override
    public Collection<IContainerHandle> getMixinContainers() {
        return Collections.emptyList();
    }

    @Override
    public void wire(MixinEnvironment.Phase phase, IConsumer<MixinEnvironment.Phase> phaseConsumer) {
        // Phase transitions are driven directly by AbyssMixins.
    }

    @Override
    public void unwire() {
        // Nothing to unwind.
    }
}

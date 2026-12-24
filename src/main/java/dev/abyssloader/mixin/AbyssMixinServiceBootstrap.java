package dev.abyssloader.mixin;

import dev.abyssloader.AbyssConstants;
import org.spongepowered.asm.service.IMixinServiceBootstrap;

/** Tells Mixin 0.8.5 which service implementation to use for Abyss Loader. */
public final class AbyssMixinServiceBootstrap implements IMixinServiceBootstrap {
    @Override
    public String getName() {
        return "Abyss";
    }

    @Override
    public String getServiceClassName() {
        return AbyssMixinService.class.getName();
    }

    @Override
    public void bootstrap() {
        System.setProperty(AbyssConstants.MIXIN_SERVICE_PROPERTY, AbyssMixinService.class.getName());
    }
}

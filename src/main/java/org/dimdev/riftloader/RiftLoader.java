package org.dimdev.riftloader;

import dev.abyssloader.AbyssLoader;
import dev.abyssloader.LoadContext;

import java.io.File;
import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Backwards-compatible facade over {@link AbyssLoader}. Existing Rift mods
 * using {@code RiftLoader.instance.addListener(...)} or reading mod metadata
 * continue to work.
 *
 * @deprecated use {@link AbyssLoader}
 */
@Deprecated
public class RiftLoader {
    public static final RiftLoader instance = new RiftLoader();

    public final File modsDir = new File("mods");
    public final File configDir = new File("config");
    public org.dimdev.accesstransform.AccessTransformer accessTransformer;

    private RiftLoader() {}

    private AbyssLoader abyss() {
        return AbyssLoader.active();
    }

    public void load(boolean isClient) {
        AbyssLoader loader = AbyssLoader.instance;
        if (loader.isLoaded()) {
            changeAccessTransformer();
            return;
        }
        LoadContext context = LoadContext.defaults(isClient ? dev.abyssloader.Side.CLIENT : dev.abyssloader.Side.SERVER);
        context.modsDir = modsDir;
        context.configDir = configDir;
        loader.load(context);
        changeAccessTransformer();
    }

    private void changeAccessTransformer() {
        if (accessTransformer == null && abyss().getAccessTransformer() != null) {
            accessTransformer = org.dimdev.accesstransform.AccessTransformer.wrap(abyss().getAccessTransformer());
        }
    }

    public Collection<ModInfo> getMods() {
        List<ModInfo> result = new ArrayList<>();
        for (dev.abyssloader.mod.ModInfo mod : abyss().getMods()) {
            result.add(ModInfo.fromAbyss(mod));
        }
        return result;
    }

    public Side getSide() {
        return Side.fromAbyss(abyss().getSide());
    }

    public <T> List<T> getListeners(Class<T> listenerInterface) {
        return abyss().getListeners(listenerInterface);
    }

    public <T> void loadListeners(Class<T> listenerInterface) {
        abyss().loadListeners(listenerInterface);
    }

    public <T> T newInstance(Class<T> clazz) throws ReflectiveOperationException {
        for (Constructor<?> constructor : clazz.getConstructors()) {
            if (constructor.getParameterCount() == 0) {
                return clazz.cast(constructor.newInstance());
            }
        }
        return abyss().newInstance(clazz);
    }

    public <T> void setInstanceForListenerClass(Class<T> listenerClass, T instance) {
        abyss().setInstanceForListenerClass(listenerClass, instance);
    }

    public <T> void addListener(Class<T> listenerInterface, T listener) {
        abyss().addListener(listenerInterface, listener);
    }
}

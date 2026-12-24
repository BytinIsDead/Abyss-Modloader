package dev.abyssloader.mixin;

import dev.abyssloader.AbyssConstants;
import dev.abyssloader.Side;
import dev.abyssloader.classloader.AbyssClassLoader;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.spongepowered.asm.launch.MixinBootstrap;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;

import java.lang.reflect.Method;
import java.util.List;

/**
 * Owns the Sponge Mixin bootstrap for Abyss Loader. Mixin 0.8.5 is started
 * with the custom {@link AbyssMixinService}, configured with loader and mod
 * configs, and then moved through the INIT and DEFAULT phases so classes
 * loaded afterwards are transformed by {@link AbyssClassLoader}.
 */
public final class AbyssMixins {
    private static final Logger LOGGER = LogManager.getLogger("AbyssLoader/Mixin");

    private static volatile AbyssClassLoader classLoader;
    private static volatile String sideName = "CLIENT";
    private static volatile boolean bootstrapped;
    private static volatile boolean finished;
    private static volatile IMixinTransformer transformer;

    private AbyssMixins() {}

    public static void setClassLoader(AbyssClassLoader loader) {
        classLoader = loader;
    }

    public static AbyssClassLoader getClassLoader() {
        AbyssClassLoader loader = classLoader;
        if (loader != null) {
            return loader;
        }
        ClassLoader context = AbyssMixins.class.getClassLoader();
        if (context instanceof AbyssClassLoader) {
            return (AbyssClassLoader) context;
        }
        throw new IllegalStateException("AbyssClassLoader has not been registered with Mixin yet");
    }

    static void setSideName(String name) {
        sideName = name;
    }

    public static String sideName() {
        return sideName;
    }

    public static boolean isBootstrapped() {
        return bootstrapped;
    }

    public static boolean isFinished() {
        return finished;
    }

    public static IMixinTransformer getTransformer() {
        return transformer;
    }

    static void setTransformer(IMixinTransformer newTransformer) {
        transformer = newTransformer;
        if (newTransformer != null) {
            MixinEnvironment.getDefaultEnvironment().setActiveTransformer(newTransformer);
        }
    }

    /**
     * Boots Mixin with the Abyss service and registers the given configs.
     * Classes are not mixin-transformed until {@link #finish()} is called.
     */
    public static synchronized void init(AbyssClassLoader loader, Side side, List<String> configurations) {
        if (bootstrapped) {
            throw new IllegalStateException("Mixin has already been bootstrapped");
        }
        if (loader == null) {
            throw new IllegalArgumentException("classLoader must not be null");
        }
        classLoader = loader;
        boolean server = side == Side.SERVER;
        sideName = server ? "SERVER" : "CLIENT";

        System.setProperty(AbyssConstants.MIXIN_SERVICE_PROPERTY, AbyssMixinService.class.getName());
        System.setProperty(AbyssConstants.MIXIN_BOOTSTRAP_SERVICE_PROPERTY, AbyssMixinServiceBootstrap.class.getName());

        MixinBootstrap.init();

        MixinEnvironment environment = MixinEnvironment.getDefaultEnvironment();
        environment.setSide(server ? MixinEnvironment.Side.SERVER : MixinEnvironment.Side.CLIENT);
        try {
            MixinEnvironment.setCompatibilityLevel(MixinEnvironment.CompatibilityLevel.JAVA_17);
        } catch (IllegalArgumentException e) {
            LOGGER.debug("Mixin compatibility level not changed: {}", e.getMessage());
        }

        if (configurations != null) {
            for (String configuration : configurations) {
                if (configuration != null && !configuration.isBlank()) {
                    environment.addConfiguration(configuration.trim());
                }
            }
        }

        attach(loader);
        bootstrapped = true;
    }

    /**
     * Attaches an existing Mixin transformer to a class loader. Used when the
     * Mixin subsystem was already bootstrapped in this JVM (for example in
     * tests) or when a second loader is created.
     */
    public static void attach(AbyssClassLoader loader) {
        classLoader = loader;
        loader.setMixinTransformer((internalName, bytes) -> {
            IMixinTransformer active = transformer;
            if (active == null) {
                return bytes;
            }
            // MixinTransformer uses the second argument as the binary class
            // name, so pass the dotted name (like LaunchWrapper/LaunchClassLoader).
            String binaryName = internalName.replace('/', '.');
            byte[] result = active.transformClassBytes(binaryName, binaryName, bytes);
            return result != null ? result : bytes;
        });
        if (finished) {
            loader.setMixinActive(true);
        }
    }

    /** Finishes Mixin init and moves the environment to the DEFAULT phase. */
    public static synchronized void finish() {
        if (!bootstrapped || finished) {
            return;
        }
        try {
            MixinBootstrap.getPlatform().inject();
        } catch (Throwable t) {
            LOGGER.warn("Mixin platform inject() failed: {}", t.toString());
        }
        try {
            Method gotoPhase = MixinEnvironment.class.getDeclaredMethod("gotoPhase", MixinEnvironment.Phase.class);
            gotoPhase.setAccessible(true);
            gotoPhase.invoke(null, MixinEnvironment.Phase.INIT);
            gotoPhase.invoke(null, MixinEnvironment.Phase.DEFAULT);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("Failed to finish Mixin phase transitions", e);
        }
        finished = true;
        AbyssClassLoader loader = classLoader;
        if (loader != null) {
            loader.setMixinActive(true);
        }
        LOGGER.debug("Mixin environment finished at phase {}", MixinEnvironment.getCurrentEnvironment().getPhase());
    }
}

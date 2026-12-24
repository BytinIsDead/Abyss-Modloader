package dev.abyssloader.mixin;

import dev.abyssloader.classloader.AbyssClassLoader;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.launch.platform.container.ContainerHandleVirtual;
import org.spongepowered.asm.launch.platform.container.IContainerHandle;
import org.spongepowered.asm.logging.ILogger;
import org.spongepowered.asm.logging.Level;
import org.spongepowered.asm.logging.LoggerAdapterAbstract;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;
import org.spongepowered.asm.mixin.transformer.IMixinTransformerFactory;
import org.spongepowered.asm.service.IClassBytecodeProvider;
import org.spongepowered.asm.service.IClassProvider;
import org.spongepowered.asm.service.IClassTracker;
import org.spongepowered.asm.service.IMixinAuditTrail;
import org.spongepowered.asm.service.IMixinInternal;
import org.spongepowered.asm.service.ITransformer;
import org.spongepowered.asm.service.ITransformerProvider;
import org.spongepowered.asm.service.MixinServiceAbstract;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.util.Collection;
import java.util.Collections;

/**
 * Sponge Mixin service for Abyss Loader. Sister implementation to Fabric's
 * Knot service: supplies class loading, pre-mixin bytecode and the active
 * transformer to Mixin 0.8.5.
 */
public class AbyssMixinService extends MixinServiceAbstract {
    private final IClassProvider classProvider = new AbyssClassProvider();
    private final IClassBytecodeProvider bytecodeProvider = new AbyssBytecodeProvider();
    private final ITransformerProvider transformerProvider = new AbyssTransformerProvider();
    private final IClassTracker classTracker = new AbyssClassTracker();
    private final ContainerHandleVirtual primaryContainer = new ContainerHandleVirtual(getName());

    @Override
    public String getName() {
        return "Abyss";
    }

    @Override
    public boolean isValid() {
        return true;
    }

    @Override
    public void offer(IMixinInternal internal) {
        super.offer(internal);
        if (internal instanceof IMixinTransformerFactory) {
            IMixinTransformer created = ((IMixinTransformerFactory) internal).createTransformer();
            AbyssMixins.setTransformer(created);
        }
    }

    @Override
    public void init() {
        // Nothing to do: the class loader is already active before Mixin starts.
    }

    @Override
    public void checkEnv(Object bootSource) {
        // No LaunchWrapper environment checks are needed.
    }

    @Override
    public IClassProvider getClassProvider() {
        return classProvider;
    }

    @Override
    public IClassBytecodeProvider getBytecodeProvider() {
        return bytecodeProvider;
    }

    @Override
    public ITransformerProvider getTransformerProvider() {
        return transformerProvider;
    }

    @Override
    public IClassTracker getClassTracker() {
        return classTracker;
    }

    @Override
    public IMixinAuditTrail getAuditTrail() {
        return null;
    }

    @Override
    public Collection<String> getPlatformAgents() {
        return Collections.singletonList(AbyssMixinPlatformAgent.class.getName());
    }

    @Override
    public IContainerHandle getPrimaryContainer() {
        return primaryContainer;
    }

    @Override
    public Collection<IContainerHandle> getMixinContainers() {
        return Collections.emptyList();
    }

    @Override
    public InputStream getResourceAsStream(String name) {
        String resource = name.startsWith("/") ? name.substring(1) : name;
        try {
            return AbyssMixins.getClassLoader().getResourceAsStream(resource);
        } catch (RuntimeException e) {
            return null;
        }
    }

    @Override
    public MixinEnvironment.CompatibilityLevel getMinCompatibilityLevel() {
        return MixinEnvironment.CompatibilityLevel.JAVA_8;
    }

    @Override
    public MixinEnvironment.CompatibilityLevel getMaxCompatibilityLevel() {
        return MixinEnvironment.CompatibilityLevel.JAVA_17;
    }

    @Override
    protected ILogger createLogger(String name) {
        return new Log4jLoggerAdapter(name);
    }

    /** Simple bridge between Mixin's logger and log4j2. */
    private static final class Log4jLoggerAdapter extends LoggerAdapterAbstract {
        private final Logger logger;

        Log4jLoggerAdapter(String name) {
            super(name);
            this.logger = LogManager.getLogger(name.startsWith("mixin") ? "Mixin" : name);
        }

        @Override
        public String getType() {
            return "Abyss Log4j2";
        }

        @Override
        public void log(Level level, String message, Object... args) {
            switch (level) {
                case TRACE:
                    logger.trace(message, args);
                    break;
                case DEBUG:
                    logger.debug(message, args);
                    break;
                case INFO:
                    logger.info(message, args);
                    break;
                case WARN:
                    logger.warn(message, args);
                    break;
                case ERROR:
                case FATAL:
                    logger.error(message, args);
                    break;
                default:
                    logger.info(message, args);
            }
        }

        @Override
        public void log(Level level, String message, Throwable t) {
            switch (level) {
                case TRACE:
                    logger.trace(message, t);
                    break;
                case DEBUG:
                    logger.debug(message, t);
                    break;
                case INFO:
                    logger.info(message, t);
                    break;
                case WARN:
                    logger.warn(message, t);
                    break;
                case ERROR:
                case FATAL:
                    logger.error(message, t);
                    break;
                default:
                    logger.info(message, t);
            }
        }

        @Override
        public void catching(Level level, Throwable t) {
            logger.catching(t);
        }

        @Override
        public <T extends Throwable> T throwing(T t) {
            logger.throwing(t);
            return t;
        }
    }

    private static final class AbyssClassProvider implements IClassProvider {
        @Override
        public URL[] getClassPath() {
            try {
                return AbyssMixins.getClassLoader().getURLs();
            } catch (RuntimeException e) {
                return new URL[0];
            }
        }

        @Override
        public Class<?> findClass(String name) throws ClassNotFoundException {
            return findClass(name, false);
        }

        @Override
        public Class<?> findClass(String name, boolean initialize) throws ClassNotFoundException {
            ClassLoader loader = AbyssMixins.getClassLoader();
            return Class.forName(name, initialize, loader);
        }

        @Override
        public Class<?> findAgentClass(String name, boolean initialize) throws ClassNotFoundException {
            return Class.forName(name, initialize, AbyssMixinService.class.getClassLoader());
        }
    }

    private static final class AbyssBytecodeProvider implements IClassBytecodeProvider {
        @Override
        public ClassNode getClassNode(String name) throws ClassNotFoundException, IOException {
            return getClassNode(name, false);
        }

        @Override
        public ClassNode getClassNode(String name, boolean runTransformers) throws ClassNotFoundException, IOException {
            if (name == null) {
                throw new ClassNotFoundException("null");
            }
            String internalName = name.replace('.', '/');
            byte[] bytes = AbyssMixins.getClassLoader().getPreMixinClassBytes(internalName);
            if (bytes == null) {
                throw new ClassNotFoundException(name);
            }
            ClassNode node = new ClassNode();
            new ClassReader(bytes).accept(node, 0);
            return node;
        }
    }

    private static final class AbyssTransformerProvider implements ITransformerProvider {
        @Override
        public Collection<ITransformer> getTransformers() {
            return Collections.emptyList();
        }

        @Override
        public Collection<ITransformer> getDelegatedTransformers() {
            return Collections.emptyList();
        }

        @Override
        public void addTransformerExclusion(String name) {
            // Abyss applies its own exclusions in AbyssClassLoader.
        }
    }

    private static final class AbyssClassTracker implements IClassTracker {
        @Override
        public void registerInvalidClass(String className) {
            try {
                AbyssMixins.getClassLoader().registerInvalidClass(className);
            } catch (RuntimeException ignored) {
                // Class loader not registered yet.
            }
        }

        @Override
        public boolean isClassLoaded(String className) {
            try {
                AbyssClassLoader loader = AbyssMixins.getClassLoader();
                return loader.isClassLoaded(className);
            } catch (RuntimeException e) {
                return false;
            }
        }

        @Override
        public String getClassRestrictions(String className) {
            return "";
        }
    }
}

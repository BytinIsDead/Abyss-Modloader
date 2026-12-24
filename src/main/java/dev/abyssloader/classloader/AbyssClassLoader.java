package dev.abyssloader.classloader;

import dev.abyssloader.transform.AccessTransformer;
import dev.abyssloader.transform.AccessWidenerTransformer;
import dev.abyssloader.util.IoUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Transforming class loader that replaces LaunchWrapper. It loads mods and
 * Minecraft from its own URLs child-first, applies access transformers and
 * access wideners to the pre-mixin bytes and finally runs the Mixin
 * transformer before defining the class.
 */
public class AbyssClassLoader extends URLClassLoader {
    static {
        ClassLoader.registerAsParallelCapable();
    }

    private static final Logger LOGGER = LogManager.getLogger("AbyssLoader/ClassLoader");

    /** Packages that must always be loaded by the parent class loader. */
    private static final String[] PARENT_FIRST_PREFIXES = {
            "java.", "javax.", "jdk.", "sun.", "com.sun.",
            "dev.abyssloader.", "org.dimdev.",
            "org.spongepowered.", "org.objectweb.asm.",
            "net.fabricmc.", "com.electronwill.",
            "org.apache.logging.", "org.slf4j.",
            "com.google.", "com.mojang.authlib.", "com.mojang.brigadier.",
            "com.mojang.datafixers.", "com.mojang.logging.", "com.mojang.serialization.",
            "io.netty.", "it.unimi.", "org.lwjgl."
    };

    /** Packages that must always be loaded child-first, even if the parent has them. */
    private static final String[] CHILD_FIRST_OVERRIDES = {
            "net.minecraft.", "com.mojang.blaze3d.", "com.mojang.realmsclient."
    };

    private final ConcurrentMap<String, byte[]> premixinCache = new ConcurrentHashMap<>();
    private final Set<String> invalidClasses = ConcurrentHashMap.newKeySet();

    private volatile AccessTransformer accessTransformer;
    private volatile AccessWidenerTransformer accessWidenerTransformer;
    private volatile ClassTransformer mixinTransformer;
    private volatile boolean mixinActive;

    public AbyssClassLoader(URL[] urls, ClassLoader parent) {
        super(urls, parent);
    }

    public void addURL(URL url) {
        super.addURL(url);
    }

    public void setAccessTransformer(AccessTransformer accessTransformer) {
        this.accessTransformer = accessTransformer;
    }

    public void setAccessWidenerTransformer(AccessWidenerTransformer accessWidenerTransformer) {
        this.accessWidenerTransformer = accessWidenerTransformer;
    }

    public void setMixinTransformer(ClassTransformer mixinTransformer) {
        this.mixinTransformer = mixinTransformer;
    }

    public void setMixinActive(boolean mixinActive) {
        this.mixinActive = mixinActive;
    }

    public boolean isMixinActive() {
        return mixinActive;
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        synchronized (getClassLoadingLock(name)) {
            Class<?> clazz = findLoadedClass(name);
            if (clazz == null) {
                if (isParentFirst(name)) {
                    clazz = getParent() != null ? getParent().loadClass(name) : findSystemClass(name);
                } else {
                    try {
                        clazz = findClass(name);
                    } catch (ClassNotFoundException e) {
                        clazz = getParent() != null ? getParent().loadClass(name) : findSystemClass(name);
                    }
                }
            }
            if (resolve) {
                resolveClass(clazz);
            }
            return clazz;
        }
    }

    @Override
    protected Class<?> findClass(String name) throws ClassNotFoundException {
        String internalName = name.replace('.', '/');
        byte[] premixin = premixinCache.get(internalName);
        if (premixin == null) {
            byte[] raw = readOwnResource(internalName + ".class");
            if (raw == null) {
                throw new ClassNotFoundException(name);
            }
            premixin = applyAccessTransforms(internalName, raw);
            byte[] existing = premixinCache.putIfAbsent(internalName, premixin);
            if (existing != null) {
                premixin = existing;
            }
        }

        byte[] bytes = premixin;
        if (mixinActive && mixinTransformer != null) {
            bytes = transformWithMixin(internalName, premixin);
        }

        int lastDot = name.lastIndexOf('.');
        if (lastDot > 0) {
            String packageName = name.substring(0, lastDot);
            if (getDefinedPackage(packageName) == null) {
                try {
                    definePackage(packageName, null, null, null, null, null, null, null);
                } catch (IllegalArgumentException ignored) {
                    // Defined concurrently by another thread.
                }
            }
        }
        return defineClass(name, bytes, 0, bytes.length);
    }

    private byte[] transformWithMixin(String internalName, byte[] bytes) {
        try {
            byte[] transformed = mixinTransformer.transform(internalName, bytes);
            return transformed != null ? transformed : bytes;
        } catch (RuntimeException e) {
            LOGGER.error("Failed to apply Mixin transformation to {}", internalName, e);
            throw e;
        }
    }

    /**
     * Returns the class bytes as they are before Mixin transformation, after
     * access transformers and access wideners have been applied. Used by the
     * Mixin service for target/mixin analysis without triggering class loading.
     */
    public byte[] getPreMixinClassBytes(String className) {
        if (className == null) {
            return null;
        }
        String internalName = className.replace('.', '/');
        byte[] cached = premixinCache.get(internalName);
        if (cached != null) {
            return cached;
        }
        String resourcePath = internalName + ".class";
        byte[] raw = readOwnResource(resourcePath);
        if (raw == null) {
            try {
                URL url = getParent() != null ? getParent().getResource(resourcePath) : getSystemResource(resourcePath);
                if (url != null) {
                    try (InputStream in = url.openStream()) {
                        raw = IoUtils.readAllBytes(in);
                    }
                }
            } catch (IOException ignored) {
                raw = null;
            }
        }
        if (raw == null) {
            return null;
        }
        byte[] premixin = applyAccessTransforms(internalName, raw);
        byte[] existing = premixinCache.putIfAbsent(internalName, premixin);
        return existing != null ? existing : premixin;
    }

    public byte[] getOwnClassBytes(String internalName) {
        return readOwnResource(internalName.replace('.', '/') + ".class");
    }

    public boolean isClassLoaded(String name) {
        String dotted = name.replace('/', '.');
        if (invalidClasses.contains(dotted)) {
            return true;
        }
        return findLoadedClass(dotted) != null;
    }

    public void registerInvalidClass(String name) {
        invalidClasses.add(name.replace('/', '.'));
    }

    public Set<String> getInvalidClasses() {
        return Collections.unmodifiableSet(invalidClasses);
    }

    public List<URL> getClasspathUrls() {
        List<URL> result = new ArrayList<>();
        Collections.addAll(result, getURLs());
        return result;
    }

    private byte[] applyAccessTransforms(String internalName, byte[] bytes) {
        byte[] result = bytes;
        AccessWidenerTransformer widener = accessWidenerTransformer;
        if (widener != null) {
            result = widener.transformClass(internalName, result);
        }
        AccessTransformer transformer = accessTransformer;
        if (transformer != null) {
            result = transformer.transformClass(internalName, result);
        }
        return result;
    }

    private byte[] readOwnResource(String path) {
        URL url = findResource(path);
        if (url == null) {
            return null;
        }
        try (InputStream in = url.openStream()) {
            return IoUtils.readAllBytes(in);
        } catch (IOException e) {
            LOGGER.debug("Failed to read resource {} from own classpath: {}", path, e.toString());
            return null;
        }
    }

    @Override
    public URL getResource(String name) {
        URL own = findResource(name);
        if (own != null) {
            return own;
        }
        return getParent() != null ? getParent().getResource(name) : null;
    }

    @Override
    public Enumeration<URL> getResources(String name) throws IOException {
        LinkedHashSet<URL> resources = new LinkedHashSet<>();
        Enumeration<URL> own = findResources(name);
        while (own.hasMoreElements()) {
            resources.add(own.nextElement());
        }
        if (getParent() != null) {
            Enumeration<URL> parent = getParent().getResources(name);
            while (parent.hasMoreElements()) {
                resources.add(parent.nextElement());
            }
        }
        return Collections.enumeration(resources);
    }

    private static boolean isParentFirst(String className) {
        for (String prefix : CHILD_FIRST_OVERRIDES) {
            if (className.startsWith(prefix)) {
                return false;
            }
        }
        for (String prefix : PARENT_FIRST_PREFIXES) {
            if (className.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }
}

package dev.abyssloader;

import dev.abyssloader.classloader.AbyssClassLoader;
import dev.abyssloader.mixin.AbyssMixins;
import dev.abyssloader.mod.ModDiscoverer;
import dev.abyssloader.mod.ModInfo;
import dev.abyssloader.remap.MappingData;
import dev.abyssloader.remap.QuiltRemapper;
import dev.abyssloader.transform.AccessTransformationSet;
import dev.abyssloader.transform.AccessTransformer;
import dev.abyssloader.transform.AccessWidenerTransformer;
import dev.abyssloader.util.InstanceListMap;
import dev.abyssloader.util.InstanceMap;
import dev.abyssloader.util.IoUtils;
import net.fabricmc.accesswidener.AccessWidener;
import net.fabricmc.accesswidener.AccessWidenerReader;
import net.fabricmc.accesswidener.AccessWidenerRemapper;
import net.fabricmc.accesswidener.AccessWidenerWriter;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.dimdev.riftloader.listener.InitializationListener;
import org.dimdev.riftloader.listener.Instantiator;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.MalformedURLException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Scanner;
import java.util.Set;
import java.util.zip.ZipFile;

/**
 * Evolved {@code org.dimdev.riftloader.RiftLoader}. Coordinates discovery,
 * Quilt runtime remapping, the transforming {@link AbyssClassLoader}, access
 * rules, Mixin boot and listener/entrypoint invocation.
 */
public class AbyssLoader {
    public static final AbyssLoader instance = new AbyssLoader();
    private static volatile AbyssLoader active;
    private static final Logger LOGGER = LogManager.getLogger("AbyssLoader");
    private static final String CORE_MIXIN_CONFIG = "mixins.abyss.core.json";

    private LoadContext context;
    private Side side = Side.CLIENT;
    private boolean loaded;
    private boolean loading;
    private boolean mixinStarted;
    private boolean terminalFailure;

    private File modsDir = new File("mods");
    private File configDir = new File("config");
    private File cacheDir = new File(".abyss/cache");

    private AccessTransformer accessTransformer;
    private AccessWidener accessWidener;
    private AccessWidenerTransformer accessWidenerTransformer;
    private AbyssClassLoader classLoader;
    private QuiltRemapper remapper;

    private final Map<String, ModInfo> modInfoMap = new LinkedHashMap<>();
    private final List<Class<?>> listenerClasses = new ArrayList<>();
    private final InstanceMap listenerInstanceMap = new InstanceMap();
    private final InstanceListMap listeners = new InstanceListMap();
    private final InstanceListMap customListenerInstances = new InstanceListMap();
    private final List<String> mixinConfigs = new ArrayList<>();

    public AbyssLoader() {}

    /** Returns the loader that was loaded most recently (or the singleton before any load). */
    public static AbyssLoader active() {
        AbyssLoader current = active;
        return current != null ? current : instance;
    }

    /** Rift-compatible entry point. */
    public void load(boolean isClient) {
        load(LoadContext.defaults(isClient ? Side.CLIENT : Side.SERVER));
    }

    public synchronized void load(LoadContext loadContext) {
        if (terminalFailure) {
            throw new IllegalStateException("Loader failed after Mixin initialization and cannot be retried");
        }
        if (loaded || loading) {
            throw new IllegalStateException(loading ? "Loading already in progress" : "Already loaded");
        }
        loading = true;
        AbyssLoader previousActive = active;
        active = this;
        try {
            resetState();
            doLoad(loadContext);
            loaded = true;
        } catch (Throwable t) {
            active = previousActive;
            boolean retryUnsafe = mixinStarted;
            resetState();
            // Mixin's bootstrap and registered configurations are global JVM
            // state, so a failure after Mixin started cannot be rolled back.
            terminalFailure = retryUnsafe;
            throw t;
        } finally {
            loading = false;
        }
    }

    /** Clears per-load state so a loader whose pre-Mixin load failed can be retried. */
    private void resetState() {
        context = null;
        side = Side.CLIENT;
        mixinStarted = false;
        modsDir = new File("mods");
        configDir = new File("config");
        cacheDir = new File(".abyss/cache");
        modInfoMap.clear();
        listenerClasses.clear();
        listenerInstanceMap.clear();
        listeners.clear();
        customListenerInstances.clear();
        mixinConfigs.clear();
        accessTransformer = null;
        accessWidener = null;
        accessWidenerTransformer = null;
        classLoader = null;
        remapper = null;
    }

    private void doLoad(LoadContext loadContext) {
        this.context = loadContext != null ? loadContext : LoadContext.defaults(Side.CLIENT);
        this.side = this.context.side == null ? Side.CLIENT : this.context.side;
        this.modsDir = this.context.modsDir != null ? this.context.modsDir : new File("mods");
        this.configDir = this.context.configDir != null ? this.context.configDir : new File("config");
        this.cacheDir = this.context.cacheDir != null ? this.context.cacheDir : new File(".abyss/cache");

        ClassLoader parent = this.context.parentClassLoader != null
                ? this.context.parentClassLoader
                : AbyssLoader.class.getClassLoader();

        LOGGER.info("Abyss Loader {} starting on {} (Minecraft {})",
                AbyssConstants.version(), side.id(), AbyssConstants.minecraftVersion());

        ModDiscoverer discoverer = new ModDiscoverer(
                modsDir, cacheDir, side, parent, this.context.includeClasspathMods);
        List<ModInfo> discovered = discoverer.discover();
        List<ModInfo> sorted = sortMods(discovered);
        List<ModInfo> activeMods = new ArrayList<>();
        for (ModInfo mod : sorted) {
            Side environment = mod.environment == null ? Side.BOTH : mod.environment;
            if (!environment.includes(side)) {
                LOGGER.info("Skipping mod '{}' because it is for side '{}' and this is '{}'",
                        mod.id, environment.id(), side.id());
                continue;
            }
            activeMods.add(mod);
            modInfoMap.put(mod.id, mod);
        }
        sorted = activeMods;

        if (this.context.gameJar == null && this.context.gameClasspath.isEmpty()) {
            // Supports loading through the Rift compatibility shims without AbyssLauncher.
            for (File detected : AbyssLauncher.detectGameJars(side)) {
                if (!this.context.gameClasspath.contains(detected)) {
                    this.context.gameClasspath.add(detected);
                }
            }
        }

        remapQuiltMods(sorted);

        LinkedHashSet<URL> urls = new LinkedHashSet<>();
        addFileUrl(urls, this.context.gameJar);
        for (File file : this.context.gameClasspath) {
            addFileUrl(urls, file);
        }
        for (File file : this.context.extraClasspath) {
            addFileUrl(urls, file);
        }
        for (ModInfo mod : sorted) {
            addFileUrl(urls, mod.source);
        }
        classLoader = new AbyssClassLoader(urls.toArray(new URL[0]), parent);
        AbyssMixins.setClassLoader(classLoader);

        initAccessRules(sorted);

        mixinConfigs.add(CORE_MIXIN_CONFIG);
        for (String extra : this.context.extraMixinConfigs) {
            if (extra != null && !extra.isBlank() && !mixinConfigs.contains(extra.trim())) {
                mixinConfigs.add(extra.trim());
            }
        }
        for (ModInfo mod : sorted) {
            for (String config : mod.mixins) {
                if (config != null && !config.isBlank() && !mixinConfigs.contains(config.trim())) {
                    mixinConfigs.add(config.trim());
                }
            }
        }

        boolean mixinActive = this.context.enableMixin;
        mixinStarted = mixinActive;
        if (mixinActive) {
            try {
                if (!AbyssMixins.isBootstrapped()) {
                    AbyssMixins.init(classLoader, side, mixinConfigs);
                } else {
                    AbyssMixins.attach(classLoader);
                }
            } catch (Throwable t) {
                throw new RuntimeException("Failed to initialize Mixin", t);
            }
        }

        if (mixinActive) {
            try {
                AbyssMixins.finish();
            } catch (Throwable t) {
                throw new RuntimeException("Failed to finish Mixin initialization", t);
            }
        }

        // Lists are initialized after Mixin is active so listener classes and any
        // target classes they load are transformed before first definition.
        initListeners(sorted);

        invokeEntrypoints(sorted);

        LOGGER.info("Abyss Loader initialized with {} mods ({} mixin configs, {} listeners)",
                sorted.size(), mixinConfigs.size(), listenerClasses.size());
    }

    // ------------------------------------------------------------------
    // Mod sorting and remapping
    // ------------------------------------------------------------------
    private List<ModInfo> sortMods(List<ModInfo> mods) {
        Map<String, ModInfo> byId = new LinkedHashMap<>();
        for (ModInfo mod : mods) {
            byId.put(mod.id, mod);
        }
        List<ModInfo> result = new ArrayList<>();
        Set<String> visiting = new LinkedHashSet<>();
        Set<String> visited = new LinkedHashSet<>();
        for (ModInfo mod : mods) {
            visitMod(mod, byId, visiting, visited, result);
        }
        return result;
    }

    private void visitMod(ModInfo mod, Map<String, ModInfo> byId, Set<String> visiting,
                          Set<String> visited, List<ModInfo> result) {
        if (visited.contains(mod.id)) {
            return;
        }
        if (!visiting.add(mod.id)) {
            LOGGER.warn("Circular mod dependency involving '{}'; using discovery order for the cycle", mod.id);
            return;
        }
        for (String dependency : mod.depends.keySet()) {
            ModInfo target = byId.get(dependency);
            if (target != null) {
                visitMod(target, byId, visiting, visited, result);
            }
        }
        visiting.remove(mod.id);
        if (visited.add(mod.id)) {
            result.add(mod);
        }
    }

    private void remapQuiltMods(List<ModInfo> mods) {
        List<Path> analysisClasspath = new ArrayList<>();
        if (context.gameJar != null) {
            analysisClasspath.add(context.gameJar.toPath());
        }
        for (File file : context.gameClasspath) {
            if (file != null) {
                analysisClasspath.add(file.toPath());
            }
        }
        for (File file : context.extraClasspath) {
            if (file != null) {
                analysisClasspath.add(file.toPath());
            }
        }
        remapper = new QuiltRemapper(cacheDir.toPath(), analysisClasspath, context.remapQuiltMods);
        for (ModInfo mod : mods) {
            remapper.remapIfNeeded(mod);
        }
    }

    private static void addFileUrl(Set<URL> urls, File file) {
        if (file == null) {
            return;
        }
        try {
            urls.add(file.toURI().toURL());
        } catch (MalformedURLException e) {
            LOGGER.warn("Could not add {} to the classpath: {}", file, e.toString());
        }
    }

    // ------------------------------------------------------------------
    // Access transformers and access wideners
    // ------------------------------------------------------------------
    private void initAccessRules(List<ModInfo> mods) {
        try {
            AccessTransformationSet transformations = new AccessTransformationSet();
            Enumeration<URL> resources = classLoader.getResources("access_transformations.at");
            while (resources.hasMoreElements()) {
                URL url = resources.nextElement();
                try (InputStream in = url.openStream();
                     Scanner scanner = new Scanner(in, StandardCharsets.UTF_8.name())) {
                    while (scanner.hasNextLine()) {
                        transformations.addMinimumAccessLevel(scanner.nextLine());
                    }
                } catch (IOException e) {
                    LOGGER.warn("Failed to read access transformation file {}: {}", url, e.toString());
                }
            }
            accessTransformer = new AccessTransformer(transformations);
            classLoader.setAccessTransformer(accessTransformer);

            AccessWidener combined = null;
            for (ModInfo mod : mods) {
                for (String path : mod.accessWideners) {
                    byte[] bytes = readModResource(mod, path);
                    if (bytes == null) {
                        LOGGER.warn("Mod '{}' declares access widener '{}' but it was not found", mod.id, path);
                        continue;
                    }
                    bytes = normalizeAccessWidener(mod, path, bytes);
                    if (bytes == null) {
                        continue;
                    }
                    if (combined == null) {
                        combined = new AccessWidener();
                    }
                    try {
                        new AccessWidenerReader(combined).read(bytes);
                    } catch (RuntimeException e) {
                        LOGGER.error("Failed to parse access widener '{}' from mod '{}'", path, mod.id, e);
                    }
                }
            }
            if (combined != null) {
                accessWidener = combined;
                accessWidenerTransformer = new AccessWidenerTransformer(combined);
                classLoader.setAccessWidenerTransformer(accessWidenerTransformer);
                LOGGER.info("Loaded access wideners for {} target classes", combined.getTargets().size());
            }
        } catch (Throwable t) {
            throw new RuntimeException("Failed to initialize access transformers/wideners", t);
        }
    }

    private byte[] readModResource(ModInfo mod, String path) {
        byte[] bytes = IoUtils.readResource(mod.source, path);
        if (bytes != null) {
            return bytes;
        }
        String normalized = path.startsWith("/") ? path.substring(1) : path;
        try (InputStream in = classLoader.getResourceAsStream(normalized)) {
            return in != null ? IoUtils.readAllBytes(in) : null;
        } catch (IOException e) {
            return null;
        }
    }

    /** Converts intermediary/hashed access wideners to official before loading. */
    private byte[] normalizeAccessWidener(ModInfo mod, String path, byte[] bytes) {
        String namespace;
        int version;
        try {
            AccessWidenerReader.Header header = AccessWidenerReader.readHeader(bytes);
            namespace = header.getNamespace();
            version = header.getVersion();
        } catch (RuntimeException e) {
            LOGGER.error("Invalid access widener '{}' in mod '{}'", path, mod.id, e);
            return null;
        }
        if (namespace == null || namespace.equalsIgnoreCase(MappingData.OFFICIAL)
                || namespace.equalsIgnoreCase(AbyssConstants.minecraftVersion())) {
            return bytes;
        }
        String lower = namespace.toLowerCase(Locale.ROOT);
        if (lower.equals(MappingData.HASHED) || lower.equals(MappingData.INTERMEDIARY)) {
            try {
                MappingData mappings = MappingData.load(lower);
                AccessWidenerWriter writer = new AccessWidenerWriter(version);
                AccessWidenerRemapper remapper = new AccessWidenerRemapper(
                        writer, mappings.asAsmRemapper(), lower, MappingData.OFFICIAL);
                String text = new String(bytes, StandardCharsets.UTF_8);
                new AccessWidenerReader(remapper).read(new BufferedReader(new StringReader(text)));
                return writer.write();
            } catch (IOException | RuntimeException e) {
                LOGGER.error("Failed to remap access widener '{}' from {} to official in mod '{}'",
                        path, namespace, mod.id, e);
                return null;
            }
        }
        LOGGER.warn("Skipping access widener '{}' from mod '{}' with unsupported namespace '{}'",
                path, mod.id, namespace);
        return null;
    }

    // ------------------------------------------------------------------
    // Rift listeners and Quilt entrypoints
    // ------------------------------------------------------------------
    private void initListeners(List<ModInfo> mods) {
        // Keep the highest-priority copy of each listener class, then run higher
        // priorities first. The sort is stable, so equal priorities stay in mod
        // and declaration order (matching Chocohead's Rift fix).
        Map<String, ModInfo.Listener> selected = new LinkedHashMap<>();
        for (ModInfo mod : mods) {
            if (mod.listeners == null) {
                continue;
            }
            for (ModInfo.Listener listener : mod.listeners) {
                if (listener == null || listener.className == null || listener.className.isBlank()) {
                    LOGGER.warn("Ignoring a listener with no class name in mod '{}'", mod.id);
                    continue;
                }
                String className = listener.className.trim();
                Side listenerSide = listener.side == null ? Side.BOTH : listener.side;
                if (!listenerSide.includes(side)) {
                    continue;
                }
                ModInfo.Listener previous = selected.get(className);
                if (previous != null) {
                    LOGGER.warn("Listener class '{}' is listed more than once; it will run once", className);
                    if (listener.priority > previous.priority) {
                        selected.put(className, listener);
                    }
                    continue;
                }
                selected.put(className, listener);
            }
        }

        List<ModInfo.Listener> ordered = new ArrayList<>(selected.values());
        ordered.sort((first, second) -> Integer.compare(second.priority, first.priority));
        for (ModInfo.Listener listener : ordered) {
            String className = listener.className.trim();
            try {
                Class<?> listenerClass = Class.forName(className, false, classLoader);
                listenerClasses.add(listenerClass);
            } catch (ClassNotFoundException | LinkageError e) {
                ModInfo owner = findListenerOwner(mods, listener);
                throw new RuntimeException("Failed to find listener class " + className
                        + (owner != null ? " from mod '" + owner.id + "'" : ""), e);
            }
        }

        // Iterate by index over the live list so a listener may call addListener
        // during initialization without a ConcurrentModificationException, and
        // the added listener is initialized in the same pass.
        List<InitializationListener> initializationListeners = getListeners(InitializationListener.class);
        for (int index = 0; index < initializationListeners.size(); index++) {
            InitializationListener listener = initializationListeners.get(index);
            try {
                listener.onInitialization();
            } catch (RuntimeException e) {
                throw new RuntimeException("InitializationListener " + listener.getClass().getName() + " failed", e);
            }
        }
    }

    private static ModInfo findListenerOwner(List<ModInfo> mods, ModInfo.Listener listener) {
        for (ModInfo mod : mods) {
            if (mod.listeners != null && mod.listeners.contains(listener)) {
                return mod;
            }
        }
        return null;
    }

    private void invokeEntrypoints(List<ModInfo> mods) {
        for (ModInfo mod : mods) {
            for (String entrypoint : mod.entrypointsFor(side)) {
                invokeEntrypoint(mod, entrypoint);
            }
        }
    }

    private void invokeEntrypoint(ModInfo mod, String entrypoint) {
        String className = entrypoint;
        String methodName = null;
        int separator = entrypoint.indexOf("::");
        if (separator > 0) {
            className = entrypoint.substring(0, separator).trim();
            methodName = entrypoint.substring(separator + 2).trim();
        }
        try {
            Class<?> entryClass = Class.forName(className, true, classLoader);
            if ("new".equals(methodName)) {
                newInstance(entryClass);
                return;
            }
            if (methodName == null) {
                Object instance = newInstance(entryClass);
                Method initializer = findNoArgPublicMethod(entryClass, "onInitialize");
                if (initializer != null) {
                    initializer.invoke(instance);
                    return;
                }
                if (instance instanceof Runnable) {
                    ((Runnable) instance).run();
                    return;
                }
                throw new IllegalStateException("Entrypoint class " + className
                        + " has no public onInitialize() method and does not implement Runnable");
            }
            Method method = findNoArgPublicMethod(entryClass, methodName);
            if (method == null) {
                throw new IllegalStateException("Entrypoint method " + className + "::" + methodName + " was not found");
            }
            if (Modifier.isStatic(method.getModifiers())) {
                method.invoke(null);
            } else {
                Object instance = newInstance(entryClass);
                method.invoke(instance);
            }
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            throw new RuntimeException("Entrypoint '" + entrypoint + "' of mod '" + mod.id + "' failed", cause);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("Failed to invoke entrypoint '" + entrypoint + "' of mod '" + mod.id + "'", e);
        }
    }

    private static Method findNoArgPublicMethod(Class<?> clazz, String name) {
        try {
            return clazz.getMethod(name);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------
    // Rift-compatible listener API (evolved from RiftLoader)
    // ------------------------------------------------------------------
    public Collection<ModInfo> getMods() {
        return Collections.unmodifiableCollection(modInfoMap.values());
    }

    public ModInfo getMod(String id) {
        return modInfoMap.get(id);
    }

    public Side getSide() {
        return side;
    }

    public boolean isLoaded() {
        return loaded;
    }

    public LoadContext getContext() {
        return context;
    }

    public File getModsDir() {
        return modsDir;
    }

    public File getConfigDir() {
        return configDir;
    }

    public File getCacheDir() {
        return cacheDir;
    }

    public AccessTransformer getAccessTransformer() {
        return accessTransformer;
    }

    public AccessWidener getAccessWidener() {
        return accessWidener;
    }

    public AbyssClassLoader getClassLoader() {
        return classLoader;
    }

    public QuiltRemapper getRemapper() {
        return remapper;
    }

    public List<String> getMixinConfigs() {
        return Collections.unmodifiableList(mixinConfigs);
    }

    public <T> List<T> getListeners(Class<T> listenerInterface) {
        List<T> listenerInstances = listeners.get(listenerInterface);
        if (listenerInstances == null) {
            loadListeners(listenerInterface);
            listenerInstances = listeners.get(listenerInterface);
        }
        return listenerInstances;
    }

    public <T> void loadListeners(Class<T> listenerInterface) {
        List<T> listenerInstances = new ArrayList<>();
        listeners.put(listenerInterface, listenerInstances);

        for (Class<?> listenerClass : listenerClasses) {
            if (!listenerInterface.isAssignableFrom(listenerClass)) {
                continue;
            }
            try {
                Class.forName(listenerClass.getName(), true, listenerClass.getClassLoader());
            } catch (ClassNotFoundException e) {
                throw new IllegalStateException(e);
            }

            T listenerInstance = listenerInterface.cast(listenerInstanceMap.get(listenerClass));
            if (listenerInstance == null) {
                try {
                    listenerInstance = listenerInterface.cast(newInstance(listenerClass));
                    listenerInstanceMap.castAndPut(listenerClass, listenerInstance);
                } catch (ReflectiveOperationException e) {
                    throw new RuntimeException("Failed to create listener instance for " + listenerClass.getName(), e);
                }
            }
            listenerInstances.add(listenerInstance);
        }

        List<T> customInstances = customListenerInstances.get(listenerInterface);
        if (customInstances != null) {
            listenerInstances.addAll(customInstances);
        }
    }

    public <T> T newInstance(Class<T> clazz) throws ReflectiveOperationException {
        for (Constructor<?> constructor : clazz.getConstructors()) {
            if (constructor.getParameterCount() == 0) {
                return clazz.cast(constructor.newInstance());
            }
        }
        for (Instantiator instantiator : getListeners(Instantiator.class)) {
            T instance = instantiator.newInstance(clazz);
            if (instance != null) {
                return instance;
            }
        }
        throw new InstantiationException(
                "Class has no public no-args constructor, and no instantiator handled it either: " + clazz.getName());
    }

    public <T> void setInstanceForListenerClass(Class<T> listenerClass, T instance) {
        listenerInstanceMap.put(listenerClass, instance);
    }

    public <T> void addListener(Class<T> listenerInterface, T listener) {
        List<T> customInstances = customListenerInstances.computeIfAbsent(listenerInterface);
        customInstances.add(listener);
        List<T> loadedInstances = listeners.get(listenerInterface);
        if (loadedInstances != null) {
            loadedInstances.add(listener);
        }
    }
}

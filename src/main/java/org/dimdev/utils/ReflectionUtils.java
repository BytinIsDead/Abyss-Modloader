package org.dimdev.utils;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;

/**
 * Rift reflection helpers, updated for Java 17. On Java 17 the application
 * class loader is no longer a {@link URLClassLoader} (and {@code addURL} is not
 * accessible without {@code --add-opens}), so {@link #addURLToClasspath(URL)}
 * becomes a safe no-op; {@code AbyssLoader} adds URLs directly to
 * {@code AbyssClassLoader}.
 */
public class ReflectionUtils {
    private static final MethodHandle addURLHandle;

    static {
        MethodHandle handle = null;
        try {
            Method method = URLClassLoader.class.getDeclaredMethod("addURL", URL.class);
            method.setAccessible(true);
            handle = MethodHandles.lookup().unreflect(method);
        } catch (ReflectiveOperationException | RuntimeException e) {
            // Java 17+ without --add-opens java.base/java.net: legacy URL hooks are unavailable.
            handle = null;
        }
        addURLHandle = handle;
    }

    public static <T> T makeEnumInstance(Class<T> enumClass, Object... constructorArgs) {
        try {
            Constructor<?> constructor = enumClass.getDeclaredConstructors()[0];
            constructor.setAccessible(true);
            //noinspection unchecked
            return (T) MethodHandles.lookup().unreflectConstructor(constructor).invokeWithArguments(constructorArgs);
        } catch (Throwable t) {
            throw t instanceof RuntimeException ? (RuntimeException) t : new RuntimeException(t);
        }
    }

    /**
     * Legacy Rift helper to add a URL to the system class loader. Kept as a
     * no-op fallback on Java 17 when {@code addURL} is inaccessible.
     */
    public static void addURLToClasspath(URL url) {
        if (addURLHandle == null || url == null) {
            return;
        }
        ClassLoader system = ClassLoader.getSystemClassLoader();
        if (!(system instanceof URLClassLoader)) {
            return;
        }
        try {
            addURLHandle.invoke(system, url);
        } catch (Throwable t) {
            throw t instanceof RuntimeException ? (RuntimeException) t : new RuntimeException(t);
        }
    }
}

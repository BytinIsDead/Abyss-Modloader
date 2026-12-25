package org.dimdev.utils;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Rift reflection helpers, updated for Java 17. On Java 17 the application
 * class loader is no longer a {@link URLClassLoader} (and {@code addURL} is not
 * accessible without {@code --add-opens}), so {@link #addURLToClasspath(URL)}
 * becomes a safe no-op; {@code AbyssLoader} adds URLs directly to
 * {@code AbyssClassLoader}.
 */
public class ReflectionUtils {
    private static final MethodHandle addURLHandle;

    /** Boxed type -> primitive targets in widening order (0 = exact unboxing). */
    private static final Map<Class<?>, List<Class<?>>> PRIMITIVE_WIDENINGS = Map.of(
            Boolean.class, List.of(boolean.class),
            Byte.class, List.of(byte.class, short.class, int.class, long.class, float.class, double.class),
            Short.class, List.of(short.class, int.class, long.class, float.class, double.class),
            Character.class, List.of(char.class, int.class, long.class, float.class, double.class),
            Integer.class, List.of(int.class, long.class, float.class, double.class),
            Long.class, List.of(long.class, float.class, double.class),
            Float.class, List.of(float.class, double.class),
            Double.class, List.of(double.class));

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
        if (enumClass == null) {
            throw new IllegalArgumentException("enumClass must not be null");
        }
        Object[] args = constructorArgs == null ? new Object[0] : constructorArgs;
        Constructor<?> constructor = selectConstructor(enumClass, args);
        if (constructor == null) {
            throw new IllegalArgumentException("No constructor of " + enumClass.getName()
                    + " matches arguments " + Arrays.toString(args));
        }
        try {
            constructor.setAccessible(true);
            //noinspection unchecked
            return (T) MethodHandles.lookup().unreflectConstructor(constructor).invokeWithArguments(args);
        } catch (Throwable t) {
            throw t instanceof RuntimeException ? (RuntimeException) t : new RuntimeException(t);
        }
    }

    /**
     * Selects the declared constructor that best matches the arguments instead
     * of relying on {@link Class#getDeclaredConstructors()} order, which is not
     * specified by the JVM.
     */
    private static Constructor<?> selectConstructor(Class<?> type, Object[] args) {
        Constructor<?>[] constructors = type.getDeclaredConstructors();
        Arrays.sort(constructors, Comparator.comparing(Constructor::toGenericString));
        Constructor<?> best = null;
        int bestScore = -1;
        for (Constructor<?> candidate : constructors) {
            if (candidate.isSynthetic() || candidate.getParameterCount() != args.length) {
                continue;
            }
            int score = compatibilityScore(candidate.getParameterTypes(), args);
            if (score > bestScore) {
                best = candidate;
                bestScore = score;
            }
        }
        return best;
    }

    /** Returns a positive score when all arguments fit, or -1 when they do not. */
    private static int compatibilityScore(Class<?>[] parameterTypes, Object[] args) {
        int score = 0;
        for (int i = 0; i < args.length; i++) {
            Class<?> parameterType = parameterTypes[i];
            Object argument = args[i];
            if (argument == null) {
                if (parameterType.isPrimitive()) {
                    return -1;
                }
                score += 1;
                continue;
            }
            Class<?> argumentType = argument.getClass();
            if (parameterType.equals(argumentType)) {
                score += 8;
            } else if (!parameterType.isPrimitive() && parameterType.isAssignableFrom(argumentType)) {
                score += 1;
            } else if (parameterType.isPrimitive()) {
                int widening = primitiveWideningScore(parameterType, argumentType);
                if (widening < 0) {
                    return -1;
                }
                // Prefer the nearest valid widening, like Java overload resolution.
                score += 8 - widening;
            } else {
                return -1;
            }
        }
        return score;
    }

    /**
     * Returns the number of widening steps from a boxed argument type to a
     * primitive parameter, or -1 when the conversion is not allowed.
     */
    private static int primitiveWideningScore(Class<?> primitive, Class<?> boxed) {
        List<Class<?>> wideningTargets = PRIMITIVE_WIDENINGS.get(boxed);
        return wideningTargets == null ? -1 : wideningTargets.indexOf(primitive);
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

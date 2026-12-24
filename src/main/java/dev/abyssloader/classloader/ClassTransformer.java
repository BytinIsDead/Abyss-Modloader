package dev.abyssloader.classloader;

/**
 * Bytecode transformer applied by {@link AbyssClassLoader} before a class is
 * defined. The class name is the JVM internal name (with {@code /}).
 */
@FunctionalInterface
public interface ClassTransformer {
    byte[] transform(String className, byte[] classBytes);
}

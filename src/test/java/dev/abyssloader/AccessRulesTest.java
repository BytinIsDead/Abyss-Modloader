package dev.abyssloader;

import dev.abyssloader.classloader.AbyssClassLoader;
import dev.abyssloader.testutil.TestSupport;
import dev.abyssloader.transform.AccessTransformationSet;
import dev.abyssloader.transform.AccessTransformer;
import dev.abyssloader.transform.AccessWidenerTransformer;
import net.fabricmc.accesswidener.AccessWidener;
import net.fabricmc.accesswidener.AccessWidenerReader;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AccessRulesTest {
    @Test
    void appliesRiftAccessTransformerRules() throws Exception {
        Path root = TestSupport.tempDir("at");
        Path classes = Files.createDirectories(root.resolve("classes"));
        writeClass(classes, "fixture/access/Target", TestSupport.generateAccessFixtureClass("fixture/access/Target"));

        AccessTransformationSet transformations = new AccessTransformationSet();
        transformations.addMinimumAccessLevel("public method fixture/access/Target secret ()I");
        transformations.addMinimumAccessLevel("public-f field fixture/access/Target hidden I");

        AbyssClassLoader loader = new AbyssClassLoader(
                new URL[]{classes.toUri().toURL()}, getClass().getClassLoader());
        loader.setAccessTransformer(new AccessTransformer(transformations));
        Class<?> target = loader.loadClass("fixture.access.Target");

        Method secret = target.getDeclaredMethod("secret");
        assertTrue(Modifier.isPublic(secret.getModifiers()), "AT should make secret() public");
        Field hidden = target.getDeclaredField("hidden");
        assertTrue(Modifier.isPublic(hidden.getModifiers()), "AT should make hidden public");
        assertFalse(Modifier.isFinal(hidden.getModifiers()), "public-f should remove final");
    }

    @Test
    void appliesAccessWidenerRules() throws Exception {
        Path root = TestSupport.tempDir("aw");
        Path classes = Files.createDirectories(root.resolve("classes"));
        writeClass(classes, "fixture/access/Target", TestSupport.generateAccessFixtureClass("fixture/access/Target"));

        String awText = """
                accessWidener v2 official
                accessible class fixture/access/Target
                accessible method fixture/access/Target secret ()I
                mutable field fixture/access/Target hidden I
                """;
        AccessWidener widener = new AccessWidener();
        new AccessWidenerReader(widener).read(awText.getBytes(StandardCharsets.UTF_8));

        AbyssClassLoader loader = new AbyssClassLoader(
                new URL[]{classes.toUri().toURL()}, getClass().getClassLoader());
        loader.setAccessWidenerTransformer(new AccessWidenerTransformer(widener));
        Class<?> target = loader.loadClass("fixture.access.Target");

        assertTrue(Modifier.isPublic(target.getDeclaredMethod("secret").getModifiers()),
                "AW should make secret() public");
        Field hidden = target.getDeclaredField("hidden");
        assertFalse(Modifier.isFinal(hidden.getModifiers()), "AW mutable should remove final");
        // Access widener v2 does not widen fields to public, only mutable.
        assertFalse(Modifier.isPublic(hidden.getModifiers()));
    }

    @Test
    void legacyAccessTransformShimKeepsTypoAndWorks() throws Exception {
        Path root = TestSupport.tempDir("legacy-at");
        Path classes = Files.createDirectories(root.resolve("classes"));
        writeClass(classes, "fixture/access/Target", TestSupport.generateAccessFixtureClass("fixture/access/Target"));

        @SuppressWarnings("deprecation")
        org.dimdev.accesstransform.AccessTransformationSet legacy =
                new org.dimdev.accesstransform.AccessTransformationSet();
        legacy.addMimimumAccessLevel("public method fixture/access/Target secret ()I");
        @SuppressWarnings("deprecation")
        org.dimdev.accesstransform.AccessTransformer transformer =
                new org.dimdev.accesstransform.AccessTransformer(legacy);
        byte[] raw = Files.readAllBytes(classes.resolve("fixture/access/Target.class"));
        byte[] transformed = transformer.transformClass("fixture/access/Target", raw);
        assertNotNull(transformed);
        assertFalse(java.util.Arrays.equals(raw, transformed), "shim transformer should change class bytes");

        // Also verify parsing through the legacy constructor path with the dev transformer.
        org.dimdev.accesstransform.AccessTransformer wrapped =
                org.dimdev.accesstransform.AccessTransformer.wrap(
                        new AccessTransformer(legacy.toAbyss()));
        assertNotNull(wrapped.transformClass("fixture/access/Target", raw));
    }

    @Test
    void classLoaderPrefersChildExceptExcludedPackages() throws Exception {
        Path root = TestSupport.tempDir("classloader");
        Path childDir = Files.createDirectories(root.resolve("child"));
        Path parentDir = Files.createDirectories(root.resolve("parent"));

        writeClass(childDir, "fixture/Conflict", TestSupport.generateStringClass("fixture/Conflict", "source", "child"));
        writeClass(parentDir, "fixture/Conflict", TestSupport.generateStringClass("fixture/Conflict", "source", "parent"));
        writeClass(parentDir, "fixture/ParentOnly", TestSupport.generateStringClass("fixture/ParentOnly", "source", "parent"));
        writeClass(childDir, "net/minecraft/Dummy", TestSupport.generateStringClass("net/minecraft/Dummy", "source", "child-mc"));
        writeClass(parentDir, "net/minecraft/Dummy", TestSupport.generateStringClass("net/minecraft/Dummy", "source", "parent-mc"));
        writeClass(childDir, "dev/abyssloader/classloader/ProbeExcluded",
                TestSupport.generateStringClass("dev/abyssloader/classloader/ProbeExcluded", "source", "child"));

        try (URLClassLoader parent = new URLClassLoader(new URL[]{parentDir.toUri().toURL()},
                getClass().getClassLoader());
             AbyssClassLoader loader = new AbyssClassLoader(new URL[]{childDir.toUri().toURL()}, parent)) {

            Class<?> conflict = loader.loadClass("fixture.Conflict");
            assertTrue(conflict.getClassLoader() == loader, "non-excluded classes must be loaded child-first");
            assertTrue("child".equals(conflict.getMethod("source").invoke(null)));

            Class<?> parentOnly = loader.loadClass("fixture.ParentOnly");
            assertTrue(parentOnly.getClassLoader() == parent, "parent-only classes must fall back to the parent");

            Class<?> mc = loader.loadClass("net.minecraft.Dummy");
            assertTrue(mc.getClassLoader() == loader, "net.minecraft classes must always be loaded child-first");
            assertTrue("child-mc".equals(mc.getMethod("source").invoke(null)));

            boolean excludedFailed = false;
            try {
                loader.loadClass("dev.abyssloader.classloader.ProbeExcluded");
            } catch (ClassNotFoundException e) {
                excludedFailed = true;
            }
            assertTrue(excludedFailed, "excluded dev.abyssloader.* classes must not be defined by AbyssClassLoader");

            // Pre-mixin bytes are available without loading or defining the class.
            writeClass(childDir, "fixture/PreOnly", TestSupport.generateStringClass("fixture/PreOnly", "source", "pre"));
            byte[] preMixin = loader.getPreMixinClassBytes("fixture/PreOnly");
            assertNotNull(preMixin);
            assertTrue(preMixin.length > 0);
            assertFalse(loader.isClassLoaded("fixture.PreOnly"));
        }
    }

    private static void writeClass(Path dir, String internalName, byte[] bytes) throws IOException {
        Path target = dir.resolve(internalName + ".class");
        Files.createDirectories(target.getParent());
        Files.write(target, bytes);
    }
}

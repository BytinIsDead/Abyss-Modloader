package dev.abyssloader;

import dev.abyssloader.mixin.AbyssMixins;
import dev.abyssloader.testutil.TestSupport;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MixinTransformTest {
    @Test
    void appliesMixinTransformationThroughAbyssLoader() throws Exception {
        Path root = TestSupport.tempDir("mixin");
        Path modsDir = Files.createDirectories(root.resolve("mods"));
        Path cacheDir = root.resolve("cache");
        Path configDir = root.resolve("config");
        Path srcDir = root.resolve("src");
        Path classesDir = root.resolve("classes");

        Files.createDirectories(srcDir.resolve("fixture/target"));
        Files.createDirectories(srcDir.resolve("fixture/mixin"));
        Files.createDirectories(srcDir.resolve("fixture/listener"));
        Files.writeString(srcDir.resolve("fixture/target/Target.java"), """
                package fixture.target;

                public class Target {
                    public String greet() {
                        return "hello";
                    }

                    public int add(int a, int b) {
                        return a + b;
                    }
                }
                """);
        Files.writeString(srcDir.resolve("fixture/mixin/TestMixin.java"), """
                package fixture.mixin;

                import fixture.target.Target;
                import org.spongepowered.asm.mixin.Mixin;
                import org.spongepowered.asm.mixin.injection.At;
                import org.spongepowered.asm.mixin.injection.Inject;
                import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

                @Mixin(Target.class)
                public abstract class TestMixin {
                    @Inject(method = "add", at = @At("HEAD"), cancellable = true)
                    private void abyss$add(int a, int b, CallbackInfoReturnable<Integer> cir) {
                        cir.setReturnValue(a + b + 100);
                    }
                }
                """);
        Files.writeString(srcDir.resolve("fixture/listener/EarlyListener.java"), """
                package fixture.listener;

                import org.dimdev.riftloader.listener.InitializationListener;

                public class EarlyListener implements InitializationListener {
                    @Override
                    public void onInitialization() {
                        try {
                            // Loads the mixin target while listeners initialize.
                            Class.forName("fixture.target.Target");
                        } catch (ClassNotFoundException e) {
                            throw new RuntimeException(e);
                        }
                    }
                }
                """);
        TestSupport.compileJava(srcDir, classesDir);

        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("abyss.mod.toml", TestSupport.utf8("""
                id = "mixintest"
                name = "Mixin Test"
                version = "1.0.0"
                side = "both"
                mixins = ["mixins.abyss.test.json"]

                [[listeners]]
                class = "fixture.listener.EarlyListener"
                side = "both"
                """));
        entries.put("mixins.abyss.test.json", TestSupport.utf8("""
                {
                  "required": true,
                  "minVersion": "0.8.5",
                  "package": "fixture.mixin",
                  "compatibilityLevel": "JAVA_17",
                  "mixins": ["TestMixin"],
                  "injectors": {"defaultRequire": 1}
                }
                """));
        entries.putAll(TestSupport.collectClassFiles(classesDir));
        TestSupport.writeJar(modsDir.resolve("mixintest.jar"), entries);

        LoadContext context = new LoadContext();
        context.side = Side.CLIENT;
        context.modsDir = modsDir.toFile();
        context.cacheDir = cacheDir.toFile();
        context.configDir = configDir.toFile();
        context.remapQuiltMods = false;
        context.includeClasspathMods = false;
        context.enableMixin = true;
        context.parentClassLoader = getClass().getClassLoader();
        // Restrict classpath scanning to this fixture loader; clean up any previous config failure.
        AbyssLoader loader = new AbyssLoader();
        loader.load(context);

        assertTrue(AbyssMixins.isBootstrapped(), "Mixin should be bootstrapped");
        assertTrue(AbyssMixins.isFinished(), "Mixin should be finished before listeners/entrypoints");
        assertEquals(Side.CLIENT, loader.getSide());
        assertNotNull(loader.getMod("mixintest"));
        assertTrue(loader.getMixinConfigs().contains("mixins.abyss.core.json"));
        assertTrue(loader.getMixinConfigs().contains("mixins.abyss.test.json"));

        Class<?> targetClass = Class.forName("fixture.target.Target", true, loader.getClassLoader());
        Object target = targetClass.getConstructor().newInstance();
        Method add = targetClass.getMethod("add", int.class, int.class);
        assertEquals(103, add.invoke(target, 1, 2), "Mixin @Inject should replace the add() return value");
        Method greet = targetClass.getMethod("greet");
        assertEquals("hello", greet.invoke(target));

        // Confirm the class was actually defined by AbyssClassLoader and bytes were transformed.
        assertTrue(targetClass.getClassLoader() == loader.getClassLoader());
        byte[] transformedBytes = loader.getClassLoader().getPreMixinClassBytes("fixture/target/Target");
        assertNotNull(transformedBytes);
    }
}

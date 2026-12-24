package dev.abyssloader;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.abyssloader.mod.ModFormat;
import dev.abyssloader.mod.ModInfo;
import dev.abyssloader.remap.MappingData;
import dev.abyssloader.remap.QuiltRemapper;
import dev.abyssloader.testutil.TestSupport;
import dev.abyssloader.util.IoUtils;
import net.fabricmc.accesswidener.AccessWidener;
import net.fabricmc.accesswidener.AccessWidenerReader;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.StringReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MappingAndRemapTest {
    @Test
    void loadsEmbeddedMappingsAndResolvesMembers() {
        MappingData hashed = MappingData.load("hashed");
        assertEquals("a", hashed.mapClass("net/minecraft/unmapped/C_dphcxtlg"));
        assertEquals("a", hashed.mapMethodReference("net/minecraft/unmapped/C_dphcxtlg", "m_npbofxop"));
        assertEquals("a", hashed.mapFieldReference("net/minecraft/unmapped/C_dphcxtlg", "f_wriyzczu"));
        assertEquals("e", hashed.mapClass("net/minecraft/unmapped/C_vylbhatk"));
        assertEquals("a", hashed.mapMethodReference("net/minecraft/unmapped/C_vylbhatk", "m_pergqlyt"));
        assertEquals("()Le;", hashed.asAsmRemapper().mapDesc("()Lnet/minecraft/unmapped/C_vylbhatk;"));
        assertEquals("a", hashed.asAsmRemapper().mapMethodName(
                "net/minecraft/unmapped/C_dphcxtlg", "m_npbofxop", "(F)Lorg/joml/Quaternionf;"));

        MappingData intermediary = MappingData.load("intermediary");
        assertEquals("a", intermediary.mapClass("net/minecraft/class_7833"));
        assertEquals("of", intermediary.mapMethodReference("net/minecraft/class_7833", "method_46356"));
        assertEquals("a", intermediary.mapFieldReference("net/minecraft/class_7833", "field_40713"));
        assertEquals("(Lorg/joml/Vector3f;)La;",
                intermediary.asAsmRemapper().mapMethodDesc("(Lorg/joml/Vector3f;)Lnet/minecraft/class_7833;"));
        assertTrue(hashed.getClassCount() > 1000);
        assertTrue(intermediary.getClassCount() > 1000);
    }

    @Test
    void remapsHashedQuiltModAndCachesBySha256() throws IOException {
        Path root = TestSupport.tempDir("remap-hashed");
        Path cacheDir = root.resolve("cache");
        Path sourceDir = root.resolve("src");
        Path classesDir = root.resolve("classes");

        Files.createDirectories(sourceDir.resolve("remap"));
        Files.writeString(sourceDir.resolve("remap/HashedMixin.java"), """
                package remap;

                import org.spongepowered.asm.mixin.Mixin;
                import org.spongepowered.asm.mixin.injection.At;
                import org.spongepowered.asm.mixin.injection.Inject;
                import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

                @Mixin(targets = "net.minecraft.unmapped.C_dphcxtlg")
                public class HashedMixin {
                    @Inject(method = "m_npbofxop", at = @At("HEAD"))
                    private void abyss$onMethod(float f, CallbackInfo ci) {
                    }
                }
                """);
        TestSupport.compileJava(sourceDir, classesDir);

        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("quilt.mod.json", TestSupport.utf8("""
                {
                  "schema_version": 1,
                  "quilt_loader": {
                    "group": "dev.abyssloader.test",
                    "id": "remap_test",
                    "version": "1.0.0",
                    "intermediate_mappings": "org.quiltmc:hashed"
                  },
                  "mixin": "remap_test.mixins.json",
                  "access_widener": "remap_test.accesswidener"
                }
                """));
        entries.put("remap_test.mixins.json", TestSupport.utf8("""
                {
                  "required": true,
                  "minVersion": "0.8.5",
                  "package": "remap",
                  "compatibilityLevel": "JAVA_17",
                  "mixins": ["HashedMixin"],
                  "refmap": "remap_test.refmap.json",
                  "injectors": {"defaultRequire": 1}
                }
                """));
        entries.put("remap_test.refmap.json", TestSupport.utf8("""
                {
                  "mappings": {
                    "remap/HashedMixin": {"m_npbofxop": "m_npbofxop"}
                  },
                  "data": {
                    "named:intermediary": {
                      "remap/HashedMixin": {"m_npbofxop": "m_npbofxop"}
                    }
                  }
                }
                """));
        entries.put("remap_test.accesswidener", TestSupport.utf8("""
                accessWidener v2 hashed
                accessible class net/minecraft/unmapped/C_dphcxtlg
                accessible method net/minecraft/unmapped/C_dphcxtlg m_npbofxop (F)Lorg/joml/Quaternionf;
                mutable field net/minecraft/unmapped/C_dphcxtlg f_wriyzczu Lnet/minecraft/unmapped/C_dphcxtlg;
                """));
        entries.put("remap/Fixture.class", TestSupport.generateHashedFixtureClass("remap/Fixture"));
        entries.put("remap/HashedMixin.class", Files.readAllBytes(classesDir.resolve("remap/HashedMixin.class")));

        Path sourceJar = TestSupport.writeJar(root.resolve("mods/remap_test.jar"), entries);

        Path mcStub = root.resolve("mc-hashed-stub.jar");
        Map<String, byte[]> mcEntries = new LinkedHashMap<>();
        // Game jars passed to the remapper are in the official runtime namespace.
        mcEntries.put("a.class", TestSupport.generateStubClass(
                "a", "a", "(F)Lorg/joml/Quaternionf;", "a", "La;"));
        TestSupport.writeJar(mcStub, mcEntries);

        ModInfo mod = quiltMod("remap_test", sourceJar.toFile(), "org.quiltmc:hashed");
        QuiltRemapper remapper = new QuiltRemapper(cacheDir, Collections.singletonList(mcStub), true);
        ModInfo remapped = remapper.remapIfNeeded(mod);

        assertTrue(remapped.remapped);
        assertNotSame(sourceJar.toFile(), remapped.source);
        assertEquals(sourceJar.toFile(), remapped.originalSource);
        assertEquals("hashed", remapped.remapNamespace);

        String sha = IoUtils.sha256(sourceJar);
        Path expectedCache = cacheDir.resolve(sha + "-hashed-to-official.jar");
        assertEquals(expectedCache, remapped.source.toPath());
        assertTrue(Files.isRegularFile(expectedCache));
        Path analysisCache = cacheDir.resolve("game-" + IoUtils.sha256(mcStub) + "-hashed-analysis.jar");
        assertTrue(Files.isRegularFile(analysisCache), "official game jar should be converted to a cached hashed analysis jar");
        ClassNode analysisStub = TestSupport.readClassNode(
                TestSupport.readZipEntry(analysisCache, "net/minecraft/unmapped/C_dphcxtlg.class"));
        assertEquals("m_npbofxop", analysisStub.methods.stream()
                .filter(m -> m.name.equals("m_npbofxop")).findFirst().orElseThrow().name);
        assertTrue(TestSupport.hasZipEntry(analysisCache, "net/minecraft/unmapped/C_dphcxtlg.class"));
        long modified = Files.getLastModifiedTime(expectedCache).toMillis();

        // Second run: cache hit must return the same jar without rewriting it.
        ModInfo second = quiltMod("remap_test", sourceJar.toFile(), "org.quiltmc:hashed");
        ModInfo remappedAgain = remapper.remapIfNeeded(second);
        assertEquals(expectedCache, remappedAgain.source.toPath());
        assertEquals(modified, Files.getLastModifiedTime(expectedCache).toMillis());

        // Verify remapped class references: official class c? -> a, method m_npbofxop -> a.
        ClassNode fixture = TestSupport.readClassNode(TestSupport.readZipEntry(expectedCache, "remap/Fixture.class"));
        FieldNode valueField = fixture.fields.stream().filter(f -> f.name.equals("value")).findFirst().orElseThrow();
        assertEquals("La;", valueField.desc);
        MethodNode call = fixture.methods.stream().filter(m -> m.name.equals("call")).findFirst().orElseThrow();
        assertEquals("(La;)La;", call.desc);
        MethodNode use = fixture.methods.stream().filter(m -> m.name.equals("use")).findFirst().orElseThrow();
        assertEquals("(La;)V", use.desc);
        boolean foundVirtual = false;
        for (AbstractInsnNode insn : use.instructions) {
            if (insn instanceof MethodInsnNode) {
                MethodInsnNode callInsn = (MethodInsnNode) insn;
                assertEquals("a", callInsn.owner);
                assertEquals("a", callInsn.name);
                assertEquals("(F)Lorg/joml/Quaternionf;", callInsn.desc);
                foundVirtual = true;
            }
        }
        assertTrue(foundVirtual, "expected INVOKEVIRTUAL to hashed method");
        MethodNode getValue = fixture.methods.stream().filter(m -> m.name.equals("getValue")).findFirst().orElseThrow();
        boolean foundField = false;
        for (AbstractInsnNode insn : getValue.instructions) {
            if (insn instanceof FieldInsnNode) {
                FieldInsnNode fieldInsn = (FieldInsnNode) insn;
                assertEquals("remap/Fixture", fieldInsn.owner);
                assertEquals("value", fieldInsn.name);
                assertEquals("La;", fieldInsn.desc);
                foundField = true;
            }
        }
        assertTrue(foundField, "expected GETFIELD with remapped descriptor");

        // Mixin annotation remapped by Tiny Remapper's MixinExtension.
        ClassNode mixinNode = TestSupport.readClassNode(TestSupport.readZipEntry(expectedCache, "remap/HashedMixin.class"));
        assertEquals("a", TestSupport.classAnnotation(mixinNode,
                "Lorg/spongepowered/asm/mixin/Mixin;", "targets"));
        assertEquals("a(F)Lorg/joml/Quaternionf;", TestSupport.methodAnnotation(mixinNode, "abyss$onMethod",
                "Lorg/spongepowered/asm/mixin/injection/Inject;", "method"));

        // Refmap values remapped hashed -> official.
        JsonObject refmap = JsonParser.parseString(
                TestSupport.readZipText(expectedCache, "remap_test.refmap.json")).getAsJsonObject();
        assertEquals("a", refmap.getAsJsonObject("mappings").getAsJsonObject("remap/HashedMixin")
                .get("m_npbofxop").getAsString());
        assertEquals("a", refmap.getAsJsonObject("data").getAsJsonObject("named:intermediary")
                .getAsJsonObject("remap/HashedMixin").get("m_npbofxop").getAsString());

        // Access widener rewritten to the official namespace.
        String awText = TestSupport.readZipText(expectedCache, "remap_test.accesswidener");
        String normalizedAw = awText.replace('\t', ' ');
        assertTrue(normalizedAw.contains("accessWidener v2 official"), normalizedAw);
        assertFalse(normalizedAw.contains("unmapped"), normalizedAw);
        assertTrue(normalizedAw.contains("accessible method a a (F)Lorg/joml/Quaternionf;"), normalizedAw);
        assertTrue(normalizedAw.contains("mutable field a a La;"), normalizedAw);
        AccessWidener parsedAw = new AccessWidener();
        new AccessWidenerReader(parsedAw).read(new java.io.BufferedReader(new java.io.StringReader(awText)));
        assertEquals("official", parsedAw.getNamespace());
        assertTrue(parsedAw.getTargets().contains("a"));
    }

    @Test
    void remapsIntermediaryQuiltMod() throws IOException {
        Path root = TestSupport.tempDir("remap-intermediary");
        Path cacheDir = root.resolve("cache");
        Path sourceDir = root.resolve("src");
        Path classesDir = root.resolve("classes");

        Files.createDirectories(sourceDir.resolve("remap"));
        Files.writeString(sourceDir.resolve("remap/IntermediaryMixin.java"), """
                package remap;

                import org.spongepowered.asm.mixin.Mixin;
                import org.spongepowered.asm.mixin.injection.At;
                import org.spongepowered.asm.mixin.injection.Inject;
                import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

                @Mixin(targets = "net.minecraft.class_7833")
                public class IntermediaryMixin {
                    @Inject(method = "method_46356", at = @At("HEAD"))
                    private void abyss$onMethod(CallbackInfo ci) {
                    }
                }
                """);
        TestSupport.compileJava(sourceDir, classesDir);

        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("quilt.mod.json", TestSupport.utf8("""
                {
                  "schema_version": 1,
                  "quilt_loader": {
                    "id": "intermediary_test",
                    "version": "1.0.0",
                    "intermediate_mappings": "net.fabricmc:intermediary"
                  }
                }
                """));
        entries.put("remap_test.refmap.json", TestSupport.utf8("""
                {
                  "mappings": {
                    "remap/IntermediaryMixin": {"method_46356": "method_46356"}
                  }
                }
                """));
        entries.put("remap/Fixture.class", TestSupport.generateIntermediaryFixtureClass("remap/Fixture"));
        entries.put("remap/IntermediaryMixin.class",
                Files.readAllBytes(classesDir.resolve("remap/IntermediaryMixin.class")));

        Path sourceJar = TestSupport.writeJar(root.resolve("mods/intermediary_test.jar"), entries);
        Path mcStub = root.resolve("mc-intermediary-stub.jar");
        Map<String, byte[]> mcEntries = new LinkedHashMap<>();
        // Official runtime names: class_7833 -> a, method_46356 -> of, field_40713 -> a.
        mcEntries.put("a.class", TestSupport.generateStubClass(
                "a", "of", "(Lorg/joml/Vector3f;)La;", "a", "La;"));
        TestSupport.writeJar(mcStub, mcEntries);
        ModInfo mod = quiltMod("intermediary_test", sourceJar.toFile(), "net.fabricmc:intermediary");
        QuiltRemapper remapper = new QuiltRemapper(cacheDir, Collections.singletonList(mcStub), true);
        ModInfo remapped = remapper.remapIfNeeded(mod);
        assertEquals("intermediary", remapped.remapNamespace);
        assertEquals(cacheDir.resolve(IoUtils.sha256(sourceJar) + "-intermediary-to-official.jar"),
                remapped.source.toPath());

        ClassNode fixture = TestSupport.readClassNode(TestSupport.readZipEntry(remapped.source.toPath(), "remap/Fixture.class"));
        FieldNode valueField = fixture.fields.stream().filter(f -> f.name.equals("value")).findFirst().orElseThrow();
        assertEquals("La;", valueField.desc);
        MethodNode call = fixture.methods.stream().filter(m -> m.name.equals("call")).findFirst().orElseThrow();
        assertEquals("(La;)La;", call.desc);
        boolean foundVirtual = false;
        for (AbstractInsnNode insn : call.instructions) {
            if (insn instanceof MethodInsnNode) {
                MethodInsnNode methodInsn = (MethodInsnNode) insn;
                assertEquals("a", methodInsn.owner);
                assertEquals("of", methodInsn.name);
                assertEquals("(Lorg/joml/Vector3f;)La;", methodInsn.desc);
                foundVirtual = true;
            }
        }
        assertTrue(foundVirtual);

        ClassNode mixinNode = TestSupport.readClassNode(
                TestSupport.readZipEntry(remapped.source.toPath(), "remap/IntermediaryMixin.class"));
        assertEquals("a", TestSupport.classAnnotation(mixinNode,
                "Lorg/spongepowered/asm/mixin/Mixin;", "targets"));
        assertEquals("of(Lorg/joml/Vector3f;)La;", TestSupport.methodAnnotation(mixinNode, "abyss$onMethod",
                "Lorg/spongepowered/asm/mixin/injection/Inject;", "method"));
        JsonObject refmap = JsonParser.parseString(
                TestSupport.readZipText(remapped.source.toPath(), "remap_test.refmap.json")).getAsJsonObject();
        assertEquals("of", refmap.getAsJsonObject("mappings").getAsJsonObject("remap/IntermediaryMixin")
                .get("method_46356").getAsString());
    }

    @Test
    void detectsNamespaceFromClassContent() throws IOException {
        Path root = TestSupport.tempDir("detect");
        Map<String, byte[]> hashedEntries = new LinkedHashMap<>();
        hashedEntries.put("quilt.mod.json", TestSupport.utf8("""
                {"schema_version": 1, "quilt_loader": {"id": "detect_hashed", "version": "1.0.0"}}
                """));
        hashedEntries.put("remap/Fixture.class", TestSupport.generateHashedFixtureClass("remap/Fixture"));
        Path hashedJar = TestSupport.writeJar(root.resolve("hashed.jar"), hashedEntries);
        assertEquals("hashed", QuiltRemapper.detectNamespace(hashedJar.toFile()));

        Map<String, byte[]> intermediaryEntries = new LinkedHashMap<>();
        intermediaryEntries.put("quilt.mod.json", TestSupport.utf8("""
                {"schema_version": 1, "quilt_loader": {"id": "detect_intermediary", "version": "1.0.0"}}
                """));
        intermediaryEntries.put("remap/Fixture.class", TestSupport.generateIntermediaryFixtureClass("remap/Fixture"));
        Path intermediaryJar = TestSupport.writeJar(root.resolve("intermediary.jar"), intermediaryEntries);
        assertEquals("intermediary", QuiltRemapper.detectNamespace(intermediaryJar.toFile()));
    }

    private static ModInfo quiltMod(String id, java.io.File source, String intermediateMappings) {
        ModInfo mod = new ModInfo();
        mod.format = ModFormat.QUILT_JSON;
        mod.id = id;
        mod.version = "1.0.0";
        mod.source = source;
        mod.originalSource = source;
        mod.intermediateMappings = intermediateMappings;
        return mod;
    }
}

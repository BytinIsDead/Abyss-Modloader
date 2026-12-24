package dev.abyssloader.testutil;

import com.google.gson.Gson;
import dev.abyssloader.classloader.AbyssClassLoader;
import net.fabricmc.accesswidener.AccessWidener;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.Mixin;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.Manifest;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** Shared test utilities: temp jars, ASM fixtures and runtime javac compilation. */
public final class TestSupport {
    private TestSupport() {}

    public static Path tempDir(String prefix) throws IOException {
        return Files.createTempDirectory("abyss-test-" + prefix + "-");
    }

    public static Path writeJar(Path jarPath, Map<String, byte[]> entries) throws IOException {
        Files.createDirectories(jarPath.toAbsolutePath().getParent());
        Map<String, byte[]> sorted = new LinkedHashMap<>();
        new java.util.TreeMap<>(entries).forEach(sorted::put);
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(jarPath))) {
            for (Map.Entry<String, byte[]> entry : sorted.entrySet()) {
                ZipEntry zipEntry = new ZipEntry(entry.getKey());
                zipEntry.setTime(0L);
                out.putNextEntry(zipEntry);
                out.write(entry.getValue());
                out.closeEntry();
            }
        }
        return jarPath;
    }

    public static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    public static byte[] readZipEntry(Path jar, String name) throws IOException {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            ZipEntry entry = zip.getEntry(name);
            if (entry == null) {
                throw new IOException("Missing entry " + name + " in " + jar);
            }
            try (InputStream in = zip.getInputStream(entry)) {
                return in.readAllBytes();
            }
        }
    }

    public static String readZipText(Path jar, String name) throws IOException {
        return new String(readZipEntry(jar, name), StandardCharsets.UTF_8);
    }

    public static boolean hasZipEntry(Path jar, String name) throws IOException {
        if (!Files.isRegularFile(jar)) {
            return false;
        }
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            return zip.getEntry(name) != null;
        }
    }

    public static ClassNode readClassNode(byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        return node;
    }

    /**
     * Generates a public class with a default constructor and a static
     * {@code String methodName()} returning {@code value}.
     */
    public static byte[] generateStringClass(String internalName, String methodName, String value) {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER, internalName, null, "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        mv.visitInsn(Opcodes.RETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();

        mv = cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, methodName, "()Ljava/lang/String;", null, null);
        mv.visitCode();
        mv.visitLdcInsn(value);
        mv.visitInsn(Opcodes.ARETURN);
        mv.visitMaxs(1, 0);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** Generates a class with a private final field and a private method for access tests. */
    public static byte[] generateAccessFixtureClass(String internalName) {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER, internalName, null, "java/lang/Object", null);
        cw.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL, "hidden", "I", null, null).visitEnd();

        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        mv.visitInsn(Opcodes.RETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();

        mv = cw.visitMethod(Opcodes.ACC_PRIVATE, "secret", "()I", null, null);
        mv.visitCode();
        mv.visitIntInsn(Opcodes.BIPUSH, 42);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** Generates a minimal public class with one method and one field (used as a fake Minecraft class). */
    public static byte[] generateStubClass(String internalName, String methodName, String methodDesc,
                                           String fieldName, String fieldDesc) {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER, internalName, null, "java/lang/Object", null);
        if (fieldName != null) {
            cw.visitField(Opcodes.ACC_PUBLIC, fieldName, fieldDesc, null, null).visitEnd();
        }
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        mv.visitInsn(Opcodes.RETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();

        if (methodName != null) {
            mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, methodDesc, null, null);
            mv.visitCode();
            String returnType = methodDesc.substring(methodDesc.indexOf(')') + 1);
            int argCount = 1;
            for (String part : methodDesc.substring(1, methodDesc.indexOf(')')).split(";")) {
                if (!part.isEmpty()) {
                    argCount++;
                }
            }
            if (returnType.equals("V")) {
                mv.visitInsn(Opcodes.RETURN);
                mv.visitMaxs(0, argCount);
            } else if (returnType.startsWith("L") || returnType.startsWith("[")) {
                mv.visitInsn(Opcodes.ACONST_NULL);
                mv.visitInsn(Opcodes.ARETURN);
                mv.visitMaxs(1, argCount);
            } else if (returnType.equals("F")) {
                mv.visitInsn(Opcodes.FCONST_0);
                mv.visitInsn(Opcodes.FRETURN);
                mv.visitMaxs(1, argCount);
            } else if (returnType.equals("J")) {
                mv.visitInsn(Opcodes.LCONST_0);
                mv.visitInsn(Opcodes.LRETURN);
                mv.visitMaxs(2, argCount);
            } else if (returnType.equals("D")) {
                mv.visitInsn(Opcodes.DCONST_0);
                mv.visitInsn(Opcodes.DRETURN);
                mv.visitMaxs(2, argCount);
            } else {
                mv.visitInsn(Opcodes.ICONST_0);
                mv.visitInsn(Opcodes.IRETURN);
                mv.visitMaxs(1, argCount);
            }
            mv.visitEnd();
        }
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** Generates a class referencing hashed Minecraft 1.20.1 names. */
    public static byte[] generateHashedFixtureClass(String internalName) {
        String hashed = "net/minecraft/unmapped/C_dphcxtlg";
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER, internalName, null, "java/lang/Object", null);
        cw.visitField(Opcodes.ACC_PUBLIC, "value", "L" + hashed + ";", null, null).visitEnd();

        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        mv.visitInsn(Opcodes.RETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();

        mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "call", "(L" + hashed + ";)L" + hashed + ";", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 1);
        mv.visitInsn(Opcodes.ARETURN);
        mv.visitMaxs(1, 2);
        mv.visitEnd();

        mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "use", "(L" + hashed + ";)V", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 1);
        mv.visitInsn(Opcodes.FCONST_1);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, hashed, "m_npbofxop", "(F)Lorg/joml/Quaternionf;", false);
        mv.visitInsn(Opcodes.POP);
        mv.visitInsn(Opcodes.RETURN);
        mv.visitMaxs(2, 2);
        mv.visitEnd();

        mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "getValue", "()L" + hashed + ";", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitFieldInsn(Opcodes.GETFIELD, internalName, "value", "L" + hashed + ";");
        mv.visitInsn(Opcodes.ARETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** Generates a class referencing intermediary Minecraft 1.20.1 names. */
    public static byte[] generateIntermediaryFixtureClass(String internalName) {
        String intermediary = "net/minecraft/class_7833";
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER, internalName, null, "java/lang/Object", null);
        cw.visitField(Opcodes.ACC_PUBLIC, "value", "L" + intermediary + ";", null, null).visitEnd();

        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        mv.visitInsn(Opcodes.RETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();

        mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "call", "(L" + intermediary + ";)L" + intermediary + ";", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 1);
        mv.visitVarInsn(Opcodes.ALOAD, 1);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, intermediary, "method_46356",
                "(Lorg/joml/Vector3f;)L" + intermediary + ";", false);
        mv.visitInsn(Opcodes.ARETURN);
        mv.visitMaxs(2, 2);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** Returns a classpath string for runtime javac that includes test dependencies. */
    public static String runtimeClasspath() {
        Set<String> entries = new LinkedHashSet<>();
        String cp = System.getProperty("java.class.path", "");
        Collections.addAll(entries, cp.split(File.pathSeparator));
        addCodeSource(entries, TestSupport.class);
        addCodeSource(entries, TestHooks.class);
        addCodeSource(entries, Mixin.class);
        addCodeSource(entries, ClassWriter.class);
        addCodeSource(entries, Gson.class);
        addCodeSource(entries, AccessWidener.class);
        addCodeSource(entries, AbyssClassLoader.class);
        return String.join(File.pathSeparator, entries);
    }

    private static void addCodeSource(Set<String> entries, Class<?> type) {
        try {
            if (type.getProtectionDomain() != null && type.getProtectionDomain().getCodeSource() != null
                    && type.getProtectionDomain().getCodeSource().getLocation() != null) {
                entries.add(new File(type.getProtectionDomain().getCodeSource().getLocation().toURI()).getAbsolutePath());
            }
        } catch (URISyntaxException | RuntimeException ignored) {
            // Best effort.
        }
    }

    /** Compiles all .java files under {@code sourceDir} into {@code outputDir} with javac. */
    public static void compileJava(Path sourceDir, Path outputDir, String... extraClasspath) throws IOException {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            throw new IllegalStateException("Tests require a JDK with javac");
        }
        Files.createDirectories(outputDir);
        List<String> args = new ArrayList<>();
        args.add("-proc:none");
        args.add("-classpath");
        String classpath = runtimeClasspath();
        for (String extra : extraClasspath) {
            classpath = classpath + File.pathSeparator + extra;
        }
        args.add(classpath);
        args.add("-d");
        args.add(outputDir.toString());
        try (Stream<Path> files = Files.walk(sourceDir)) {
            files.filter(path -> path.toString().endsWith(".java")).sorted().forEach(path -> args.add(path.toString()));
        }
        ByteArrayOutputStream errors = new ByteArrayOutputStream();
        int result = compiler.run(null, null, errors, args.toArray(new String[0]));
        if (result != 0) {
            throw new IllegalStateException("javac failed:\n" + errors.toString(StandardCharsets.UTF_8));
        }
    }

    public static Map<String, byte[]> collectClassFiles(Path root) throws IOException {
        Map<String, byte[]> result = new LinkedHashMap<>();
        try (Stream<Path> files = Files.walk(root)) {
            files.filter(Files::isRegularFile).forEach(path -> {
                String relative = root.relativize(path).toString().replace(File.separatorChar, '/');
                try {
                    result.put(relative, Files.readAllBytes(path));
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            });
        }
        return result;
    }

    public static String annotationValue(List<AnnotationNode> annotations, String descriptor, String key) {
        if (annotations == null) {
            return null;
        }
        for (AnnotationNode annotation : annotations) {
            if (descriptor.equals(annotation.desc) && annotation.values != null) {
                for (int i = 0; i + 1 < annotation.values.size(); i += 2) {
                    if (key.equals(annotation.values.get(i))) {
                        Object value = annotation.values.get(i + 1);
                        if (value instanceof List && !((List<?>) value).isEmpty()) {
                            return String.valueOf(((List<?>) value).get(0));
                        }
                        return value == null ? null : String.valueOf(value);
                    }
                }
            }
        }
        return null;
    }

    public static String classAnnotation(ClassNode node, String descriptor, String key) {
        String value = annotationValue(node.visibleAnnotations, descriptor, key);
        if (value == null) {
            value = annotationValue(node.invisibleAnnotations, descriptor, key);
        }
        return value;
    }

    public static String methodAnnotation(ClassNode node, String methodName, String descriptor, String key) {
        for (MethodNode method : node.methods) {
            if (!method.name.equals(methodName)) {
                continue;
            }
            String value = annotationValue(method.visibleAnnotations, descriptor, key);
            if (value == null) {
                value = annotationValue(method.invisibleAnnotations, descriptor, key);
            }
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    public static byte[] manifestBytes() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new Manifest().write(out);
        return out.toByteArray();
    }
}

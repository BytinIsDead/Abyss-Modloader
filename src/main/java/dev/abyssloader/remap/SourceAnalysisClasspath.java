package dev.abyssloader.remap;

import dev.abyssloader.util.IoUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.Attribute;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.ModuleVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.RecordComponentVisitor;
import org.objectweb.asm.Type;
import org.objectweb.asm.TypePath;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Builds a cached, code-less analysis classpath in a Quilt source namespace
 * ({@code hashed} or {@code intermediary}) from an official-namespace Minecraft
 * jar. Tiny Remapper resolves member mappings (method calls, field accesses,
 * Mixin injector targets) against the class hierarchy on its analysis
 * classpath, which must use the same namespace as the input mod.
 *
 * <p>The generated stub jar keeps class names, super types, interfaces and
 * member names/descriptors, all translated official -> source namespace. The
 * result is cached in {@code .abyss/cache/} keyed by the game jar SHA-256.</p>
 */
public final class SourceAnalysisClasspath {
    private static final Logger LOGGER = LogManager.getLogger("AbyssLoader/Remap");
    private static final Map<String, Object> LOCKS = new ConcurrentHashMap<>();

    private SourceAnalysisClasspath() {}

    public static Path prepare(Path officialJar, Path cacheDir, String namespace) throws IOException {
        if (officialJar == null || !Files.isRegularFile(officialJar)) {
            return officialJar;
        }
        String hash = IoUtils.sha256(officialJar);
        Path cachePath = cacheDir.resolve("game-" + hash + "-" + namespace + "-analysis.jar");
        Object lock = LOCKS.computeIfAbsent(cachePath.toAbsolutePath().toString(), ignored -> new Object());
        synchronized (lock) {
            if (isValidJar(cachePath)) {
                return cachePath;
            }
            Files.createDirectories(cacheDir);
            Files.deleteIfExists(cachePath);
            Path tmp = cacheDir.resolve("abyss-analysis-" + UUID.randomUUID() + ".jar");
            Files.deleteIfExists(tmp);
            try {
                buildStubJar(officialJar, tmp, MappingData.load(namespace));
                try {
                    Files.move(tmp, cachePath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(tmp, cachePath, StandardCopyOption.REPLACE_EXISTING);
                }
                LOGGER.debug("Prepared {} analysis classpath for {} -> {}", namespace, officialJar, cachePath);
                return cachePath;
            } finally {
                Files.deleteIfExists(tmp);
            }
        }
    }

    private static void buildStubJar(Path officialJar, Path output, MappingData mappings) throws IOException {
        Set<String> written = new HashSet<>();
        try (ZipFile zip = new ZipFile(officialJar.toFile());
             OutputStream fileOut = Files.newOutputStream(output);
             ZipOutputStream out = new ZipOutputStream(fileOut)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory()) {
                    continue;
                }
                String name = entry.getName();
                if (!name.endsWith(".class") || name.startsWith("META-INF/")
                        || name.equals("module-info.class") || name.endsWith("/module-info.class")
                        || name.equals("package-info.class") || name.endsWith("/package-info.class")) {
                    continue;
                }
                byte[] bytes;
                try (InputStream in = zip.getInputStream(entry)) {
                    bytes = IoUtils.readAllBytes(in);
                }
                String mappedName;
                byte[] stub;
                try {
                    ClassReader reader = new ClassReader(bytes);
                    String officialName = reader.getClassName();
                    if (officialName.equals("module-info") || officialName.equals("package-info")
                            || officialName.endsWith("/package-info")) {
                        continue;
                    }
                    mappedName = mappings.mapClassOfficialToSource(officialName);
                    stub = buildStubClass(reader, mappings);
                } catch (RuntimeException e) {
                    LOGGER.debug("Skipping unreadable class {} in {}: {}", name, officialJar, e.toString());
                    continue;
                }
                if (!written.add(mappedName)) {
                    continue;
                }
                ZipEntry outEntry = new ZipEntry(mappedName + ".class");
                outEntry.setTime(0L);
                out.putNextEntry(outEntry);
                out.write(stub);
                out.closeEntry();
            }
        }
    }

    private static byte[] buildStubClass(ClassReader reader, MappingData mappings) {
        String officialOwner = reader.getClassName();
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        ClassVisitor visitor = new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public void visit(int version, int access, String name, String signature,
                              String superName, String[] interfaces) {
                String[] mappedInterfaces = null;
                if (interfaces != null) {
                    mappedInterfaces = new String[interfaces.length];
                    for (int i = 0; i < interfaces.length; i++) {
                        mappedInterfaces[i] = mappings.mapClassOfficialToSource(interfaces[i]);
                    }
                }
                super.visit(version, access, mappings.mapClassOfficialToSource(name), null,
                        superName == null ? null : mappings.mapClassOfficialToSource(superName),
                        mappedInterfaces);
            }

            @Override
            public void visitSource(String source, String debug) {}

            @Override
            public ModuleVisitor visitModule(String name, int access, String version) {
                return null;
            }

            @Override
            public void visitNestHost(String nestHost) {}

            @Override
            public void visitOuterClass(String owner, String name, String descriptor) {}

            @Override
            public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
                return null;
            }

            @Override
            public AnnotationVisitor visitTypeAnnotation(int typeRef, TypePath typePath,
                                                         String descriptor, boolean visible) {
                return null;
            }

            @Override
            public void visitAttribute(Attribute attribute) {}

            @Override
            public void visitNestMember(String nestMember) {}

            @Override
            public void visitInnerClass(String name, String outerName, String innerName, int access) {}

            @Override
            public void visitPermittedSubclass(String permittedSubclass) {}

            @Override
            public RecordComponentVisitor visitRecordComponent(String name, String descriptor, String signature) {
                return null;
            }

            @Override
            public FieldVisitor visitField(int access, String name, String descriptor,
                                           String signature, Object value) {
                String mappedName = mappings.mapFieldOfficialToSource(officialOwner, name, descriptor);
                String mappedDesc = mappings.mapDescriptorOfficialToSource(descriptor);
                return new FieldVisitor(Opcodes.ASM9,
                        super.visitField(access, mappedName, mappedDesc, null, null)) {
                    @Override
                    public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
                        return null;
                    }

                    @Override
                    public AnnotationVisitor visitTypeAnnotation(int typeRef, TypePath typePath,
                                                                 String descriptor, boolean visible) {
                        return null;
                    }

                    @Override
                    public void visitAttribute(Attribute attribute) {}
                };
            }

            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor,
                                             String signature, String[] exceptions) {
                if (name.equals("<init>") || name.equals("<clinit>")) {
                    return null;
                }
                String mappedName = mappings.mapMethodOfficialToSource(officialOwner, name, descriptor);
                String mappedDesc = mappings.mapMethodDescriptorOfficialToSource(descriptor);
                String[] mappedExceptions = null;
                if (exceptions != null) {
                    mappedExceptions = new String[exceptions.length];
                    for (int i = 0; i < exceptions.length; i++) {
                        mappedExceptions[i] = mappings.mapClassOfficialToSource(exceptions[i]);
                    }
                }
                MethodVisitor delegate = super.visitMethod(access, mappedName, mappedDesc, null, mappedExceptions);
                MethodVisitor methodVisitor = new MethodVisitor(Opcodes.ASM9, delegate) {
                    @Override
                    public AnnotationVisitor visitAnnotationDefault() {
                        return null;
                    }

                    @Override
                    public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
                        return null;
                    }

                    @Override
                    public AnnotationVisitor visitTypeAnnotation(int typeRef, TypePath typePath,
                                                                 String descriptor, boolean visible) {
                        return null;
                    }

                    @Override
                    public AnnotationVisitor visitParameterAnnotation(int parameter, String descriptor,
                                                                      boolean visible) {
                        return null;
                    }

                    @Override
                    public void visitAttribute(Attribute attribute) {}
                };
                // Stub only: keep static/visibility flags, emit a minimal valid body when needed.
                if ((access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) == 0) {
                    methodVisitor.visitCode();
                    Type returnType = Type.getReturnType(mappedDesc);
                    switch (returnType.getSort()) {
                        case Type.VOID:
                            methodVisitor.visitInsn(Opcodes.RETURN);
                            break;
                        case Type.BOOLEAN:
                        case Type.BYTE:
                        case Type.CHAR:
                        case Type.SHORT:
                        case Type.INT:
                            methodVisitor.visitInsn(Opcodes.ICONST_0);
                            methodVisitor.visitInsn(Opcodes.IRETURN);
                            break;
                        case Type.FLOAT:
                            methodVisitor.visitInsn(Opcodes.FCONST_0);
                            methodVisitor.visitInsn(Opcodes.FRETURN);
                            break;
                        case Type.LONG:
                            methodVisitor.visitInsn(Opcodes.LCONST_0);
                            methodVisitor.visitInsn(Opcodes.LRETURN);
                            break;
                        case Type.DOUBLE:
                            methodVisitor.visitInsn(Opcodes.DCONST_0);
                            methodVisitor.visitInsn(Opcodes.DRETURN);
                            break;
                        default:
                            methodVisitor.visitInsn(Opcodes.ACONST_NULL);
                            methodVisitor.visitInsn(Opcodes.ARETURN);
                            break;
                    }
                    methodVisitor.visitMaxs(0, 0);
                }
                methodVisitor.visitEnd();
                // Everything was emitted above; skip original annotations/code.
                return null;
            }
        };
        reader.accept(visitor, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return writer.toByteArray();
    }

    private static boolean isValidJar(Path path) {
        if (!Files.isRegularFile(path)) {
            return false;
        }
        try {
            if (Files.size(path) == 0) {
                return false;
            }
            try (ZipFile zip = new ZipFile(path.toFile())) {
                return zip.size() > 0;
            }
        } catch (IOException e) {
            return false;
        }
    }
}

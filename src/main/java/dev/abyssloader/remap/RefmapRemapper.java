package dev.abyssloader.remap;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Rewrites Mixin reference maps from a source namespace (hashed/intermediary)
 * to the official 1.20.1 runtime namespace. Mixin {@code @Mixin} target classes
 * are read from the original mod jar so owner-aware member lookups work even
 * for the few intermediary names that are not globally unique.
 */
public final class RefmapRemapper {
    private final MappingData mappings;
    private final Map<String, Set<String>> mixinTargets;

    public RefmapRemapper(MappingData mappings, Map<String, Set<String>> mixinTargets) {
        this.mappings = mappings;
        this.mixinTargets = mixinTargets;
    }

    /** Builds a remapper by scanning {@code @Mixin} annotations in the source jar. */
    public static RefmapRemapper forJar(File sourceJar, MappingData mappings) throws IOException {
        Map<String, Set<String>> targets = new LinkedHashMap<>();
        try (ZipFile zip = new ZipFile(sourceJar)) {
            java.util.Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory() || !entry.getName().endsWith(".class")) {
                    continue;
                }
                byte[] bytes;
                try (InputStream in = zip.getInputStream(entry)) {
                    bytes = in.readAllBytes();
                }
                scanMixinTargets(bytes, targets);
            }
        }
        return new RefmapRemapper(mappings, targets);
    }

    private static void scanMixinTargets(byte[] classBytes, Map<String, Set<String>> targets) {
        try {
            ClassReader reader = new ClassReader(classBytes);
            String mixinClass = reader.getClassName();
            reader.accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
                    if (!"Lorg/spongepowered/asm/mixin/Mixin;".equals(descriptor)) {
                        return null;
                    }
                    return new AnnotationVisitor(Opcodes.ASM9) {
                        @Override
                        public void visit(String name, Object value) {
                            if ("value".equals(name) && value instanceof Type) {
                                addTarget(targets, mixinClass, ((Type) value).getInternalName());
                            } else if ("targets".equals(name) && value instanceof String) {
                                addTarget(targets, mixinClass, ((String) value).replace('.', '/'));
                            }
                        }

                        @Override
                        public AnnotationVisitor visitArray(String name) {
                            if (!"value".equals(name) && !"targets".equals(name)) {
                                return null;
                            }
                            return new AnnotationVisitor(Opcodes.ASM9) {
                                @Override
                                public void visit(String ignored, Object value) {
                                    if (value instanceof Type) {
                                        addTarget(targets, mixinClass, ((Type) value).getInternalName());
                                    } else if (value instanceof String) {
                                        addTarget(targets, mixinClass, ((String) value).replace('.', '/'));
                                    }
                                }
                            };
                        }
                    };
                }
            }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        } catch (RuntimeException ignored) {
            // Not a class Mixin can use; leave it out of owner-aware resolution.
        }
    }

    private static void addTarget(Map<String, Set<String>> targets, String mixinClass, String target) {
        if (target != null && !target.isEmpty()) {
            targets.computeIfAbsent(mixinClass, ignored -> new LinkedHashSet<>()).add(target);
        }
    }

    public Set<String> targetsFor(String mixinClassInternalName) {
        return mixinTargets.getOrDefault(mixinClassInternalName, Collections.emptySet());
    }

    /** Remaps a Mixin refmap JSON document in place and returns the new JSON text. */
    public String remap(String json) {
        JsonElement parsed;
        try {
            parsed = JsonParser.parseString(json);
        } catch (RuntimeException e) {
            return json;
        }
        if (!parsed.isJsonObject()) {
            return json;
        }
        JsonObject root = parsed.getAsJsonObject();
        if (root.has("mappings") && root.get("mappings").isJsonObject()) {
            remapMappingsSection(root.getAsJsonObject("mappings"));
        }
        if (root.has("data") && root.get("data").isJsonObject()) {
            for (Map.Entry<String, JsonElement> env : root.getAsJsonObject("data").entrySet()) {
                if (env.getValue().isJsonObject()) {
                    remapMappingsSection(env.getValue().getAsJsonObject());
                }
            }
        }
        return root.toString();
    }

    private void remapMappingsSection(JsonObject section) {
        for (Map.Entry<String, JsonElement> mixinEntry : section.entrySet()) {
            String mixinClass = mixinEntry.getKey().replace('.', '/');
            if (!mixinEntry.getValue().isJsonObject()) {
                continue;
            }
            JsonObject members = mixinEntry.getValue().getAsJsonObject();
            for (Map.Entry<String, JsonElement> member : members.entrySet()) {
                if (!member.getValue().isJsonPrimitive()) {
                    continue;
                }
                String value = member.getValue().getAsString();
                String remapped = remapMemberValue(mixinClass, value);
                if (remapped != null && !remapped.isEmpty()) {
                    member.setValue(new com.google.gson.JsonPrimitive(remapped));
                }
            }
        }
    }

    private String remapMemberValue(String mixinClass, String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        if (value.charAt(0) == 'L' && value.indexOf(';') > 1) {
            return remapQualifiedReference(mixinClass, value);
        }
        for (String target : targetsFor(mixinClass)) {
            String method = mappings.mapMethodReference(target, value);
            if (method != null) {
                return method;
            }
            String field = mappings.mapFieldReference(target, value);
            if (field != null) {
                return field;
            }
        }
        String method = mappings.mapMethodReference(null, value);
        if (method != null) {
            return method;
        }
        return mappings.mapFieldReference(null, value);
    }

    private String remapQualifiedReference(String mixinClass, String value) {
        int semicolon = value.indexOf(';');
        String owner = value.substring(1, semicolon);
        String rest = value.substring(semicolon + 1);
        int paren = rest.indexOf('(');
        String memberName = paren >= 0 ? rest.substring(0, paren) : rest;
        String descriptor = paren >= 0 ? rest.substring(paren) : "";

        String mappedMember = null;
        for (String target : targetsFor(mixinClass)) {
            mappedMember = mappings.mapMethodReference(target, memberName);
            if (mappedMember == null) {
                mappedMember = mappings.mapFieldReference(target, memberName);
            }
            if (mappedMember != null) {
                break;
            }
        }
        if (mappedMember == null) {
            mappedMember = mappings.mapMethodReference(owner, memberName);
            if (mappedMember == null) {
                mappedMember = mappings.mapFieldReference(owner, memberName);
            }
        }
        String mappedOwner = mappings.mapClass(owner);
        String mappedDescriptor = descriptor.isEmpty() ? "" : mappings.asAsmRemapper().mapDesc(descriptor);
        String mappedName = mappedMember != null ? mappedMember : memberName;
        return "L" + mappedOwner + ";" + mappedName + mappedDescriptor;
    }
}

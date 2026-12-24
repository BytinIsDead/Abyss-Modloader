package dev.abyssloader.remap;

import dev.abyssloader.AbyssConstants;
import net.fabricmc.mapping.tree.ClassDef;
import net.fabricmc.mapping.tree.FieldDef;
import net.fabricmc.mapping.tree.MethodDef;
import net.fabricmc.mapping.tree.TinyMappingFactory;
import net.fabricmc.mapping.tree.TinyTree;
import net.fabricmc.tinyremapper.IMappingProvider;
import org.objectweb.asm.commons.Remapper;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loads the embedded Tiny v2 mappings for Minecraft 1.20.1 with
 * tiny-mappings-parser and exposes both a {@link TinyTree}-based lookup for
 * Mixin refmap/access-widener remapping and an {@link IMappingProvider} for
 * Tiny Remapper. Mapping direction is always {@code hashed|intermediary -> official}.
 */
public final class MappingData {
    public static final String OFFICIAL = "official";
    public static final String HASHED = "hashed";
    public static final String INTERMEDIARY = "intermediary";

    private static final Map<String, MappingData> CACHE = new ConcurrentHashMap<>();

    public static final class MemberEntry {
        public final String sourceName;
        public final String sourceDesc;
        public final String officialDesc;
        public final String officialName;

        MemberEntry(String sourceName, String sourceDesc, String officialDesc, String officialName) {
            this.sourceName = sourceName;
            this.sourceDesc = sourceDesc;
            this.officialDesc = officialDesc;
            this.officialName = officialName;
        }
    }

    public static final class ClassEntry {
        public final String sourceName;
        public final String officialName;
        public final List<MemberEntry> methods = new ArrayList<>();
        public final List<MemberEntry> fields = new ArrayList<>();
        private final Map<String, String> methodByName = new HashMap<>();
        private final Map<String, String> fieldByName = new HashMap<>();
        private final Set<String> ambiguousMethods = new HashSet<>();
        private final Set<String> ambiguousFields = new HashSet<>();

        ClassEntry(String sourceName, String officialName) {
            this.sourceName = sourceName;
            this.officialName = officialName;
        }

        void addMethod(MemberEntry entry) {
            methods.add(entry);
            if (entry.sourceName.startsWith("<")) {
                return;
            }
            registerName(methodByName, ambiguousMethods, entry.sourceName, entry.officialName);
        }

        void addField(MemberEntry entry) {
            fields.add(entry);
            registerName(fieldByName, ambiguousFields, entry.sourceName, entry.officialName);
        }

        private static void registerName(Map<String, String> map, Set<String> ambiguous, String source, String official) {
            if (ambiguous.contains(source)) {
                return;
            }
            String previous = map.putIfAbsent(source, official);
            if (previous != null && !previous.equals(official)) {
                ambiguous.add(source);
                map.remove(source);
            }
        }

        public String uniqueMethodName(String sourceName) {
            return ambiguousMethods.contains(sourceName) ? null : methodByName.get(sourceName);
        }

        public String uniqueFieldName(String sourceName) {
            return ambiguousFields.contains(sourceName) ? null : fieldByName.get(sourceName);
        }
    }

    private static final class MemberKey {
        final String owner;
        final String name;
        final String desc;

        MemberKey(String owner, String name, String desc) {
            this.owner = owner;
            this.name = name;
            this.desc = desc;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof MemberKey)) {
                return false;
            }
            MemberKey other = (MemberKey) o;
            return Objects.equals(owner, other.owner)
                    && Objects.equals(name, other.name)
                    && Objects.equals(desc, other.desc);
        }

        @Override
        public int hashCode() {
            return Objects.hash(owner, name, desc);
        }
    }

    private final String namespace;
    private final Map<String, ClassEntry> classes = new LinkedHashMap<>();
    private final Map<String, String> classMap = new HashMap<>();
    private final Map<String, String> officialToSourceClass = new HashMap<>();
    private final Map<MemberKey, String> methodsOfficialToSource = new HashMap<>();
    private final Map<MemberKey, String> fieldsOfficialToSource = new HashMap<>();
    private final Map<MemberKey, String> methodsBySourceDesc = new HashMap<>();
    private final Map<MemberKey, String> methodsByOfficialDesc = new HashMap<>();
    private final Map<MemberKey, String> fieldsBySourceDesc = new HashMap<>();
    private final Map<MemberKey, String> fieldsByOfficialDesc = new HashMap<>();
    private final Map<String, String> uniqueMethodNames = new HashMap<>();
    private final Map<String, String> uniqueFieldNames = new HashMap<>();
    private final Set<String> ambiguousMethodNames = new HashSet<>();
    private final Set<String> ambiguousFieldNames = new HashSet<>();
    private final Remapper asmRemapper = createAsmRemapper();
    private final Remapper inverseAsmRemapper = createInverseAsmRemapper();

    private MappingData(String namespace) {
        this.namespace = namespace;
    }

    public static MappingData load(String namespace) {
        if (namespace == null) {
            throw new IllegalArgumentException("namespace must not be null");
        }
        String normalized = namespace.toLowerCase(Locale.ROOT);
        if (!normalized.equals(HASHED) && !normalized.equals(INTERMEDIARY)) {
            throw new IllegalArgumentException("Unsupported source namespace: " + namespace);
        }
        return CACHE.computeIfAbsent(normalized, MappingData::read);
    }

    private static MappingData read(String namespace) {
        String resource = "/abyss/mappings/" + AbyssConstants.minecraftVersion() + "/" + namespace + ".tiny";
        try (InputStream in = MappingData.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("Missing embedded mapping resource " + resource
                        + ". Run the Gradle build so extractAbyssMappings can generate it.");
            }
            TinyTree tree = TinyMappingFactory.loadWithDetection(
                    new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)));
            List<String> namespaces = tree.getMetadata().getNamespaces();
            if (!namespaces.contains(OFFICIAL) || !namespaces.contains(namespace)) {
                throw new IllegalStateException("Mapping resource " + resource + " has unexpected namespaces: " + namespaces);
            }

            MappingData data = new MappingData(namespace);
            for (ClassDef classDef : tree.getClasses()) {
                String sourceClass = classDef.getName(namespace);
                String officialClass = classDef.getName(OFFICIAL);
                if (sourceClass == null || officialClass == null) {
                    continue;
                }
                ClassEntry entry = new ClassEntry(sourceClass, officialClass);
                data.classes.put(sourceClass, entry);
                if (!sourceClass.equals(officialClass)) {
                    data.classMap.put(sourceClass, officialClass);
                    data.officialToSourceClass.put(officialClass, sourceClass);
                }

                for (MethodDef method : classDef.getMethods()) {
                    String srcName = method.getName(namespace);
                    String offName = method.getName(OFFICIAL);
                    if (srcName == null || offName == null) {
                        continue;
                    }
                    String srcDesc = method.getDescriptor(namespace);
                    String offDesc = method.getDescriptor(OFFICIAL);
                    MemberEntry member = new MemberEntry(srcName, srcDesc, offDesc, offName);
                    entry.addMethod(member);
                    if (!srcName.startsWith("<")) {
                        data.methodsBySourceDesc.put(new MemberKey(sourceClass, srcName, srcDesc), offName);
                        data.methodsByOfficialDesc.put(new MemberKey(sourceClass, srcName, offDesc), offName);
                        data.methodsOfficialToSource.put(new MemberKey(officialClass, offName, offDesc), srcName);
                        registerGlobal(data.uniqueMethodNames, data.ambiguousMethodNames, srcName, offName);
                    }
                }
                for (FieldDef field : classDef.getFields()) {
                    String srcName = field.getName(namespace);
                    String offName = field.getName(OFFICIAL);
                    if (srcName == null || offName == null) {
                        continue;
                    }
                    String srcDesc = field.getDescriptor(namespace);
                    String offDesc = field.getDescriptor(OFFICIAL);
                    MemberEntry member = new MemberEntry(srcName, srcDesc, offDesc, offName);
                    entry.addField(member);
                    data.fieldsBySourceDesc.put(new MemberKey(sourceClass, srcName, srcDesc), offName);
                    data.fieldsByOfficialDesc.put(new MemberKey(sourceClass, srcName, offDesc), offName);
                    data.fieldsOfficialToSource.put(new MemberKey(officialClass, offName, offDesc), srcName);
                    registerGlobal(data.uniqueFieldNames, data.ambiguousFieldNames, srcName, offName);
                }
            }
            return data;
        } catch (IOException e) {
            throw new RuntimeException("Failed to load embedded " + namespace + " mappings", e);
        }
    }

    private static void registerGlobal(Map<String, String> map, Set<String> ambiguous, String source, String official) {
        if (ambiguous.contains(source)) {
            return;
        }
        String previous = map.putIfAbsent(source, official);
        if (previous != null && !previous.equals(official)) {
            ambiguous.add(source);
            map.remove(source);
        }
    }

    public String getNamespace() {
        return namespace;
    }

    public int getClassCount() {
        return classes.size();
    }

    public Map<String, ClassEntry> getClasses() {
        return Collections.unmodifiableMap(classes);
    }

    public String mapClass(String internalName) {
        return classMap.getOrDefault(internalName, internalName);
    }

    /** Maps an official (obfuscated) class internal name back to this mapping's source namespace. */
    public String mapClassOfficialToSource(String officialInternalName) {
        return officialToSourceClass.getOrDefault(officialInternalName, officialInternalName);
    }

    public String mapMethodOfficialToSource(String officialOwner, String officialName, String officialDesc) {
        if (officialOwner == null || officialName == null || officialDesc == null) {
            return officialName;
        }
        String mapped = methodsOfficialToSource.get(new MemberKey(officialOwner, officialName, officialDesc));
        return mapped != null ? mapped : officialName;
    }

    public String mapFieldOfficialToSource(String officialOwner, String officialName, String officialDesc) {
        if (officialOwner == null || officialName == null || officialDesc == null) {
            return officialName;
        }
        String mapped = fieldsOfficialToSource.get(new MemberKey(officialOwner, officialName, officialDesc));
        return mapped != null ? mapped : officialName;
    }

    /** Remaps a field descriptor from official to this mapping's source namespace. */
    public String mapDescriptorOfficialToSource(String descriptor) {
        return descriptor == null ? null : inverseAsmRemapper.mapDesc(descriptor);
    }

    /** Remaps a method descriptor from official to this mapping's source namespace. */
    public String mapMethodDescriptorOfficialToSource(String descriptor) {
        return descriptor == null ? null : inverseAsmRemapper.mapMethodDesc(descriptor);
    }

    public String mapMethodReference(String ownerSource, String memberSource) {
        ClassEntry entry = classes.get(ownerSource);
        if (entry != null) {
            String mapped = entry.uniqueMethodName(memberSource);
            if (mapped != null) {
                return mapped;
            }
        }
        if (!ambiguousMethodNames.contains(memberSource)) {
            return uniqueMethodNames.get(memberSource);
        }
        return null;
    }

    public String mapFieldReference(String ownerSource, String memberSource) {
        ClassEntry entry = classes.get(ownerSource);
        if (entry != null) {
            String mapped = entry.uniqueFieldName(memberSource);
            if (mapped != null) {
                return mapped;
            }
        }
        if (!ambiguousFieldNames.contains(memberSource)) {
            return uniqueFieldNames.get(memberSource);
        }
        return null;
    }

    public String lookupMethod(String owner, String name, String descriptor) {
        String mapped = lookupMember(methodsBySourceDesc, methodsByOfficialDesc, owner, name, descriptor);
        if (mapped != null) {
            return mapped;
        }
        ClassEntry entry = classes.get(owner);
        if (entry != null) {
            return entry.uniqueMethodName(name);
        }
        return null;
    }

    public String lookupField(String owner, String name, String descriptor) {
        String mapped = lookupMember(fieldsBySourceDesc, fieldsByOfficialDesc, owner, name, descriptor);
        if (mapped != null) {
            return mapped;
        }
        ClassEntry entry = classes.get(owner);
        if (entry != null) {
            return entry.uniqueFieldName(name);
        }
        return null;
    }

    private String lookupMember(Map<MemberKey, String> bySourceDesc, Map<MemberKey, String> byOfficialDesc,
                                String owner, String name, String descriptor) {
        if (owner == null || name == null) {
            return null;
        }
        if (descriptor != null) {
            String value = bySourceDesc.get(new MemberKey(owner, name, descriptor));
            if (value != null) {
                return value;
            }
            value = byOfficialDesc.get(new MemberKey(owner, name, descriptor));
            if (value != null) {
                return value;
            }
        }
        String mappedOwner = classMap.get(owner);
        if (mappedOwner != null) {
            if (descriptor != null) {
                String value = bySourceDesc.get(new MemberKey(mappedOwner, name, descriptor));
                if (value != null) {
                    return value;
                }
                value = byOfficialDesc.get(new MemberKey(mappedOwner, name, descriptor));
                if (value != null) {
                    return value;
                }
            }
        }
        return null;
    }

    public IMappingProvider asTinyRemapperProvider() {
        return acceptor -> {
            for (ClassEntry entry : classes.values()) {
                if (!entry.sourceName.equals(entry.officialName)) {
                    acceptor.acceptClass(entry.sourceName, entry.officialName);
                }
                for (MemberEntry method : entry.methods) {
                    if (!method.sourceName.startsWith("<") && !method.sourceName.equals(method.officialName)) {
                        acceptor.acceptMethod(
                                new IMappingProvider.Member(entry.sourceName, method.sourceName, method.sourceDesc),
                                method.officialName);
                    }
                }
                for (MemberEntry field : entry.fields) {
                    if (!field.sourceName.equals(field.officialName)) {
                        acceptor.acceptField(
                                new IMappingProvider.Member(entry.sourceName, field.sourceName, field.sourceDesc),
                                field.officialName);
                    }
                }
            }
        };
    }

    /** Tiny Remapper mapping provider in the reverse direction: official -> source namespace. */
    public IMappingProvider asTinyRemapperProviderInverse() {
        return acceptor -> {
            for (ClassEntry entry : classes.values()) {
                if (!entry.sourceName.equals(entry.officialName)) {
                    acceptor.acceptClass(entry.officialName, entry.sourceName);
                }
                for (MemberEntry method : entry.methods) {
                    if (!method.sourceName.startsWith("<") && !method.sourceName.equals(method.officialName)) {
                        acceptor.acceptMethod(
                                new IMappingProvider.Member(entry.officialName, method.officialName, method.officialDesc),
                                method.sourceName);
                    }
                }
                for (MemberEntry field : entry.fields) {
                    if (!field.sourceName.equals(field.officialName)) {
                        acceptor.acceptField(
                                new IMappingProvider.Member(entry.officialName, field.officialName, field.officialDesc),
                                field.sourceName);
                    }
                }
            }
        };
    }

    public Remapper asAsmRemapper() {
        return asmRemapper;
    }

    private Remapper createInverseAsmRemapper() {
        return new Remapper() {
            @Override
            public String map(String internalName) {
                return mapClassOfficialToSource(internalName);
            }
        };
    }

    private Remapper createAsmRemapper() {
        return new Remapper() {
            @Override
            public String map(String internalName) {
                return mapClass(internalName);
            }

            @Override
            public String mapMethodName(String owner, String name, String descriptor) {
                String mapped = lookupMethod(owner, name, descriptor);
                return mapped != null ? mapped : name;
            }

            @Override
            public String mapFieldName(String owner, String name, String descriptor) {
                String mapped = lookupField(owner, name, descriptor);
                return mapped != null ? mapped : name;
            }
        };
    }
}

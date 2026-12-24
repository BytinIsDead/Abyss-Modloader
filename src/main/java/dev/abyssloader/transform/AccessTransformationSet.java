package dev.abyssloader.transform;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Parsed set of Rift access transformer rules. Evolved from Rift's
 * {@code org.dimdev.accesstransform.AccessTransformationSet}.
 */
public class AccessTransformationSet {
    private final Map<ElementReference, AccessLevel> transformations = new HashMap<>();
    private final Set<String> affectedClasses = new HashSet<>();

    public void addMinimumAccessLevel(ElementReference elementReference, AccessLevel accessLevel) {
        transformations.merge(elementReference, accessLevel, AccessLevel::union);
        String affected = elementReference.kind == ElementReference.Kind.CLASS
                ? elementReference.name
                : elementReference.owner;
        if (affected != null) {
            affectedClasses.add(affected);
        }
    }

    /** Parses one line of Rift's {@code access_transformations.at} format. */
    public void addMinimumAccessLevel(String string) {
        if (string == null) {
            return;
        }
        String trimmed = string.trim();
        if (trimmed.isEmpty() || trimmed.startsWith("#")) {
            return;
        }
        String withoutComment = trimmed;
        int hash = withoutComment.indexOf('#');
        if (hash >= 0) {
            withoutComment = withoutComment.substring(0, hash).trim();
        }
        if (withoutComment.isEmpty()) {
            return;
        }
        int indexOfFirstSpace = withoutComment.indexOf(' ');
        if (indexOfFirstSpace < 0) {
            throw new RuntimeException("Invalid access transformation: '" + string + "'");
        }
        String accessLevel = withoutComment.substring(0, indexOfFirstSpace);
        String elementReference = withoutComment.substring(indexOfFirstSpace + 1);
        addMinimumAccessLevel(ElementReference.fromString(elementReference), AccessLevel.fromString(accessLevel));
    }

    public AccessLevel getMinimumAccessLevel(ElementReference elementReference) {
        return transformations.get(elementReference);
    }

    public boolean isClassAffected(String name) {
        return affectedClasses.contains(name);
    }

    public boolean isEmpty() {
        return transformations.isEmpty();
    }

    public Set<String> getAffectedClasses() {
        return java.util.Collections.unmodifiableSet(affectedClasses);
    }
}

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
    private final Set<String> classRuleTargets = new HashSet<>();

    public void addMinimumAccessLevel(ElementReference elementReference, AccessLevel accessLevel) {
        transformations.merge(elementReference, accessLevel, AccessLevel::union);
        String affected = elementReference.kind == ElementReference.Kind.CLASS
                ? elementReference.name
                : elementReference.owner;
        if (affected != null) {
            affectedClasses.add(affected);
        }
        if (elementReference.kind == ElementReference.Kind.CLASS && elementReference.name != null) {
            classRuleTargets.add(elementReference.name);
        }
    }

    /** Parses one line of Rift's {@code access_transformations.at} format. */
    public void addMinimumAccessLevel(String string) {
        if (string == null) {
            return;
        }
        String withoutComment = stripComment(string).trim();
        if (withoutComment.isEmpty()) {
            return;
        }
        int split = firstWhitespaceIndex(withoutComment);
        if (split < 0) {
            throw invalidRule(string, "missing element reference");
        }
        String accessLevel = withoutComment.substring(0, split);
        String elementReference = withoutComment.substring(split + 1).trim();
        if (elementReference.isEmpty()) {
            throw invalidRule(string, "missing element reference");
        }
        try {
            addMinimumAccessLevel(ElementReference.fromString(elementReference), AccessLevel.fromString(accessLevel));
        } catch (RuntimeException e) {
            throw invalidRule(string, e.getMessage() == null ? e.toString() : e.getMessage());
        }
    }

    private static String stripComment(String line) {
        int hash = line.indexOf('#');
        return hash >= 0 ? line.substring(0, hash) : line;
    }

    private static int firstWhitespaceIndex(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (Character.isWhitespace(value.charAt(i))) {
                return i;
            }
        }
        return -1;
    }

    private static IllegalArgumentException invalidRule(String line, String reason) {
        return new IllegalArgumentException("Invalid access transformation '" + line + "': " + reason);
    }

    public AccessLevel getMinimumAccessLevel(ElementReference elementReference) {
        return transformations.get(elementReference);
    }

    public boolean isClassAffected(String name) {
        if (name == null) {
            return false;
        }
        if (affectedClasses.contains(name)) {
            return true;
        }
        // The inner class access flags also live in the enclosing class's
        // InnerClasses attribute, so transform enclosing classes too.
        String nestedPrefix = name + "$";
        for (String target : classRuleTargets) {
            if (target.startsWith(nestedPrefix)) {
                return true;
            }
        }
        return false;
    }

    public boolean isEmpty() {
        return transformations.isEmpty();
    }

    public Set<String> getAffectedClasses() {
        return java.util.Collections.unmodifiableSet(affectedClasses);
    }
}

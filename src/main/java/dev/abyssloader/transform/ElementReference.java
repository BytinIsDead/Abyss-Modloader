package dev.abyssloader.transform;

import java.util.Objects;

/**
 * Reference to a class, method or field in Rift's {@code .at} format.
 * Names are stored in JVM internal form (slashes, no {@code L...;} wrapper).
 */
public class ElementReference {
    public enum Kind {
        CLASS,
        METHOD,
        FIELD
    }

    public final Kind kind;
    public final String owner;
    public final String name;
    public final String desc;

    public ElementReference(Kind kind, String owner, String name, String desc) {
        this.kind = kind;
        this.owner = normalize(owner);
        this.name = name;
        this.desc = desc;
    }

    private static String normalize(String name) {
        return name == null ? null : name.replace('.', '/');
    }

    public static ElementReference fromString(String string) {
        String cleaned = string;
        int hash = cleaned.indexOf('#');
        if (hash >= 0) {
            cleaned = cleaned.substring(0, hash);
        }
        cleaned = cleaned.trim();
        String[] split = cleaned.isEmpty() ? new String[0] : cleaned.split("\\s+");
        if (split.length == 0) {
            throw new RuntimeException("Invalid access transformation: '" + string + "'");
        }

        switch (split[0]) {
            case "class":
                if (split.length != 2) {
                    throw new RuntimeException("Invalid class access transformation: '" + string + "'");
                }
                return new ElementReference(Kind.CLASS, null, normalize(split[1]), null);
            case "method":
                if (split.length != 4) {
                    throw new RuntimeException("Invalid method access transformation: '" + string + "'");
                }
                return new ElementReference(Kind.METHOD, normalize(split[1]), split[2], split[3]);
            case "field":
                if (split.length != 4) {
                    throw new RuntimeException("Invalid field access transformation: '" + string + "'");
                }
                return new ElementReference(Kind.FIELD, normalize(split[1]), split[2], split[3]);
            default:
                throw new RuntimeException("Unknown element type '" + split[0] + "' in access transformation");
        }
    }

    @Override
    public boolean equals(Object obj) {
        return obj instanceof ElementReference
                && ((ElementReference) obj).kind == kind
                && Objects.equals(((ElementReference) obj).owner, owner)
                && Objects.equals(((ElementReference) obj).name, name)
                && Objects.equals(((ElementReference) obj).desc, desc);
    }

    @Override
    public int hashCode() {
        return Objects.hash(kind, owner, name, desc);
    }

    @Override
    public String toString() {
        switch (kind) {
            case CLASS:
                return "class " + name;
            case METHOD:
                return "method " + owner + " " + name + " " + desc;
            default:
                return "field " + owner + " " + name + " " + desc;
        }
    }
}

package org.dimdev.accesstransform;

import java.util.Objects;

/**
 * Legacy Rift element reference DTO.
 *
 * @deprecated use {@link dev.abyssloader.transform.ElementReference}
 */
@Deprecated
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
        this.owner = owner;
        this.name = name;
        this.desc = desc;
    }

    public static ElementReference fromString(String string) {
        String cleaned = string;
        int hash = cleaned.indexOf('#');
        if (hash >= 0) {
            cleaned = cleaned.substring(0, hash).trim();
        }
        String[] split = cleaned.split("\\s+");
        switch (split[0]) {
            case "class":
                return new ElementReference(Kind.CLASS, null, split[1], null);
            case "method":
                return new ElementReference(Kind.METHOD, split[1], split[2], split[3]);
            case "field":
                return new ElementReference(Kind.FIELD, split[1], split[2], split[3]);
            default:
                throw new RuntimeException("Unknown element type '" + split[0] + "'");
        }
    }

    public dev.abyssloader.transform.ElementReference toAbyss() {
        switch (kind) {
            case CLASS:
                return new dev.abyssloader.transform.ElementReference(
                        dev.abyssloader.transform.ElementReference.Kind.CLASS, null, name, null);
            case METHOD:
                return new dev.abyssloader.transform.ElementReference(
                        dev.abyssloader.transform.ElementReference.Kind.METHOD, owner, name, desc);
            default:
                return new dev.abyssloader.transform.ElementReference(
                        dev.abyssloader.transform.ElementReference.Kind.FIELD, owner, name, desc);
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
}

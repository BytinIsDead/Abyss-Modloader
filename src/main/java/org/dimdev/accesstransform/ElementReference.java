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
        dev.abyssloader.transform.ElementReference reference =
                dev.abyssloader.transform.ElementReference.fromString(string);
        return fromAbyss(reference);
    }

    public static ElementReference fromAbyss(dev.abyssloader.transform.ElementReference reference) {
        if (reference == null) {
            return null;
        }
        switch (reference.kind) {
            case CLASS:
                return new ElementReference(Kind.CLASS, null, reference.name, null);
            case METHOD:
                return new ElementReference(Kind.METHOD, reference.owner, reference.name, reference.desc);
            default:
                return new ElementReference(Kind.FIELD, reference.owner, reference.name, reference.desc);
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

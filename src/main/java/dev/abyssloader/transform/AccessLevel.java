package dev.abyssloader.transform;

import java.util.Locale;

/**
 * Minimum access level for an access transformer rule. Evolved from Rift's
 * {@code org.dimdev.accesstransform.AccessLevel}.
 */
public class AccessLevel {
    public enum Visibility {
        PRIVATE,
        DEFAULT,
        PROTECTED,
        PUBLIC
    }

    public final Visibility visibility;
    public final boolean isFinal;

    public AccessLevel(Visibility visibility, boolean isFinal) {
        this.visibility = visibility;
        this.isFinal = isFinal;
    }

    /** Keeps the widest visibility and drops {@code final} if either side does. */
    public static AccessLevel union(AccessLevel first, AccessLevel second) {
        if (first == null) {
            return second;
        } else if (second == null) {
            return first;
        }

        Visibility visibility = first.visibility.ordinal() < second.visibility.ordinal() ? second.visibility : first.visibility;
        boolean isFinal = first.isFinal && second.isFinal;
        return new AccessLevel(visibility, isFinal);
    }

    public static AccessLevel fromString(String string) {
        string = string.trim().toUpperCase(Locale.ROOT);
        boolean isFinal = true;
        if (string.equals("PUBLIC-F") || string.equals("PROTECTED-F") || string.equals("DEFAULT-F")
                || string.equals("PRIVATE-F") || string.endsWith("-F")) {
            isFinal = false;
            string = string.substring(0, string.length() - 2);
        }
        Visibility visibility;
        switch (string) {
            case "PUBLIC":
                visibility = Visibility.PUBLIC;
                break;
            case "PROTECTED":
                visibility = Visibility.PROTECTED;
                break;
            case "PRIVATE":
                visibility = Visibility.PRIVATE;
                break;
            case "DEFAULT":
            case "PACKAGE":
                visibility = Visibility.DEFAULT;
                break;
            default:
                throw new IllegalArgumentException("Unknown access level: " + string);
        }
        return new AccessLevel(visibility, isFinal);
    }

    @Override
    public String toString() {
        return visibility.name().toLowerCase(Locale.ROOT) + (isFinal ? "" : "-f");
    }
}

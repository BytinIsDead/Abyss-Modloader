package org.dimdev.accesstransform;

/**
 * Legacy Rift access level DTO.
 *
 * @deprecated use {@link dev.abyssloader.transform.AccessLevel}
 */
@Deprecated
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

    public static AccessLevel union(AccessLevel first, AccessLevel second) {
        if (first == null) {
            return second;
        } else if (second == null) {
            return first;
        }
        Visibility visibility = first.visibility.ordinal() < second.visibility.ordinal()
                ? second.visibility : first.visibility;
        return new AccessLevel(visibility, first.isFinal && second.isFinal);
    }

    public static AccessLevel fromString(String string) {
        return fromAbyss(dev.abyssloader.transform.AccessLevel.fromString(string));
    }

    public dev.abyssloader.transform.AccessLevel toAbyss() {
        return new dev.abyssloader.transform.AccessLevel(
                dev.abyssloader.transform.AccessLevel.Visibility.valueOf(visibility.name()), isFinal);
    }

    public static AccessLevel fromAbyss(dev.abyssloader.transform.AccessLevel level) {
        if (level == null) {
            return null;
        }
        return new AccessLevel(Visibility.valueOf(level.visibility.name()), level.isFinal);
    }
}

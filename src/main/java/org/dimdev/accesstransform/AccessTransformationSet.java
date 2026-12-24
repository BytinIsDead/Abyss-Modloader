package org.dimdev.accesstransform;

/**
 * Legacy Rift access transformation set. Delegates to
 * {@link dev.abyssloader.transform.AccessTransformationSet} while preserving
 * the original API, including Rift's {@code addMimimumAccessLevel} typo.
 *
 * @deprecated use {@link dev.abyssloader.transform.AccessTransformationSet}
 */
@Deprecated
public class AccessTransformationSet {
    private final dev.abyssloader.transform.AccessTransformationSet delegate;

    public AccessTransformationSet() {
        this(new dev.abyssloader.transform.AccessTransformationSet());
    }

    public AccessTransformationSet(dev.abyssloader.transform.AccessTransformationSet delegate) {
        this.delegate = delegate;
    }

    public void addMimimumAccessLevel(ElementReference elementReference, AccessLevel accessLevel) {
        addMinimumAccessLevel(elementReference, accessLevel);
    }

    public void addMinimumAccessLevel(ElementReference elementReference, AccessLevel accessLevel) {
        delegate.addMinimumAccessLevel(elementReference.toAbyss(), accessLevel.toAbyss());
    }

    public void addMimimumAccessLevel(String string) {
        delegate.addMinimumAccessLevel(string);
    }

    public void addMinimumAccessLevel(String string) {
        delegate.addMinimumAccessLevel(string);
    }

    public AccessLevel getMinimumAccessLevel(ElementReference elementReference) {
        return AccessLevel.fromAbyss(delegate.getMinimumAccessLevel(elementReference.toAbyss()));
    }

    public boolean isClassAffected(String name) {
        return delegate.isClassAffected(name);
    }

    public boolean isEmpty() {
        return delegate.isEmpty();
    }

    public dev.abyssloader.transform.AccessTransformationSet toAbyss() {
        return delegate;
    }
}

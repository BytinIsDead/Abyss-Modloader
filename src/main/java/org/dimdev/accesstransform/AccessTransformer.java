package org.dimdev.accesstransform;

/**
 * Legacy Rift access transformer wrapper.
 *
 * @deprecated use {@link dev.abyssloader.transform.AccessTransformer}
 */
@Deprecated
public class AccessTransformer {
    private final dev.abyssloader.transform.AccessTransformer delegate;

    public AccessTransformer(AccessTransformationSet transformations) {
        this.delegate = new dev.abyssloader.transform.AccessTransformer(transformations.toAbyss());
    }

    private AccessTransformer(dev.abyssloader.transform.AccessTransformer delegate) {
        this.delegate = delegate;
    }

    public static AccessTransformer wrap(dev.abyssloader.transform.AccessTransformer delegate) {
        return delegate == null ? null : new AccessTransformer(delegate);
    }

    public byte[] transformClass(String name, byte[] bytes) {
        return delegate.transformClass(name, bytes);
    }
}

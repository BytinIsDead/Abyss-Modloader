package org.dimdev.riftloader;

import dev.abyssloader.AbyssLoader;
import dev.abyssloader.transform.AccessTransformer;

/**
 * Legacy Rift access transformer entry point. LaunchWrapper's
 * {@code IClassTransformer} is gone, so {@link AbyssClassLoader} calls the
 * underlying {@link AccessTransformer} directly; this shim keeps the old API.
 *
 * @deprecated access transformers are applied by {@code dev.abyssloader.classloader.AbyssClassLoader}
 */
@Deprecated
public class RiftAccessTransformer {
    public byte[] transform(String name, String transformedName, byte[] basicClass) {
        AccessTransformer transformer = AbyssLoader.active().getAccessTransformer();
        if (transformer == null || basicClass == null) {
            return basicClass;
        }
        return transformer.transformClass(name != null ? name : transformedName, basicClass);
    }
}

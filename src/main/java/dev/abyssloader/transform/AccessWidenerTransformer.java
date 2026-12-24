package dev.abyssloader.transform;

import net.fabricmc.accesswidener.AccessWidener;
import net.fabricmc.accesswidener.AccessWidenerClassVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;

/**
 * Applies Fabric/Quilt {@code .accesswidener} rules to class bytes. Rules are
 * expected to use the runtime {@code official} namespace (Quilt mod access
 * wideners are rewritten during runtime remapping).
 */
public class AccessWidenerTransformer {
    private final AccessWidener accessWidener;

    public AccessWidenerTransformer(AccessWidener accessWidener) {
        this.accessWidener = accessWidener;
    }

    public AccessWidener getAccessWidener() {
        return accessWidener;
    }

    public byte[] transformClass(String internalName, byte[] bytes) {
        if (bytes == null || accessWidener == null) {
            return bytes;
        }
        String className = internalName == null ? null : internalName.replace('.', '/');
        // AccessWidener stores target class names in dotted form.
        if (className == null || !accessWidener.getTargets().contains(className.replace('/', '.'))) {
            return bytes;
        }
        ClassReader reader = new ClassReader(bytes);
        ClassWriter writer = new ClassWriter(0);
        ClassVisitor visitor = AccessWidenerClassVisitor.createClassVisitor(Opcodes.ASM9, writer, accessWidener);
        reader.accept(visitor, 0);
        return writer.toByteArray();
    }
}

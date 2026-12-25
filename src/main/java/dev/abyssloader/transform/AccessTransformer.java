package dev.abyssloader.transform;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InnerClassNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Applies Rift-style access transformations to class bytes. Evolved from
 * Rift's {@code org.dimdev.accesstransform.AccessTransformer}.
 */
public class AccessTransformer {
    private final AccessTransformationSet transformations;

    public AccessTransformer(AccessTransformationSet transformations) {
        this.transformations = transformations;
    }

    public AccessTransformationSet getTransformations() {
        return transformations;
    }

    public byte[] transformClass(String name, byte[] bytes) {
        if (bytes == null) {
            return null;
        }
        String internalName = name == null ? null : name.replace('.', '/');
        if (internalName == null || !transformations.isClassAffected(internalName)) {
            return bytes;
        }

        ClassNode clazz = new ClassNode();
        ClassReader reader = new ClassReader(bytes);
        reader.accept(clazz, 0);

        boolean hasOwnInnerClassEntry = false;
        if (clazz.innerClasses != null) {
            for (InnerClassNode innerClass : clazz.innerClasses) {
                if (internalName.equals(innerClass.name)) {
                    hasOwnInnerClassEntry = true;
                    break;
                }
            }
        }

        int newClassAccess = getNewAccessLevel(
                new ElementReference(ElementReference.Kind.CLASS, null, internalName, null), clazz.access);
        clazz.access = sanitizeClassAccess(newClassAccess, hasOwnInnerClassEntry);

        // Nested-class visibility is stored in the InnerClasses attribute, not
        // only in the class's own access flags. Update every matching entry so
        // reflection and Class.getModifiers() see the transformed visibility.
        if (clazz.innerClasses != null) {
            for (InnerClassNode innerClass : clazz.innerClasses) {
                if (innerClass.name == null) {
                    continue;
                }
                innerClass.access = getNewAccessLevel(
                        new ElementReference(ElementReference.Kind.CLASS, null, innerClass.name, null),
                        innerClass.access);
            }
        }

        for (FieldNode field : clazz.fields) {
            field.access = getNewAccessLevel(
                    new ElementReference(ElementReference.Kind.FIELD, internalName, field.name, field.desc),
                    field.access);
        }

        for (MethodNode method : clazz.methods) {
            method.access = getNewAccessLevel(
                    new ElementReference(ElementReference.Kind.METHOD, internalName, method.name, method.desc),
                    method.access);
        }

        ClassWriter writer = new ClassWriter(0);
        clazz.accept(writer);
        return writer.toByteArray();
    }

    /**
     * Top-level classes can only be public or package-private. A rule that asks
     * for protected access on a top-level class is promoted to public (the
     * nearest valid access level that still satisfies the minimum). Nested
     * classes carry their visibility in the InnerClasses attribute instead of
     * their own class access flags.
     */
    private static int sanitizeClassAccess(int access, boolean nested) {
        if ((access & (Opcodes.ACC_PRIVATE | Opcodes.ACC_PROTECTED)) == 0) {
            return access;
        }
        if (!nested && (access & Opcodes.ACC_PROTECTED) != 0) {
            return (access & ~(Opcodes.ACC_PRIVATE | Opcodes.ACC_PROTECTED)) | Opcodes.ACC_PUBLIC;
        }
        return access & ~(Opcodes.ACC_PRIVATE | Opcodes.ACC_PROTECTED);
    }

    private int getNewAccessLevel(ElementReference elementReference, int access) {
        AccessLevel minimumAccessLevel = transformations.getMinimumAccessLevel(elementReference);
        if (minimumAccessLevel == null) {
            return access;
        }

        AccessLevel.Visibility visibility;
        if ((access & Opcodes.ACC_PUBLIC) != 0) {
            visibility = AccessLevel.Visibility.PUBLIC;
            access &= ~Opcodes.ACC_PUBLIC;
        } else if ((access & Opcodes.ACC_PROTECTED) != 0) {
            visibility = AccessLevel.Visibility.PROTECTED;
            access &= ~Opcodes.ACC_PROTECTED;
        } else if ((access & Opcodes.ACC_PRIVATE) != 0) {
            visibility = AccessLevel.Visibility.PRIVATE;
            access &= ~Opcodes.ACC_PRIVATE;
        } else {
            visibility = AccessLevel.Visibility.DEFAULT;
        }
        boolean isFinal = (access & Opcodes.ACC_FINAL) != 0;

        AccessLevel newAccessLevel = AccessLevel.union(minimumAccessLevel, new AccessLevel(visibility, isFinal));
        if (newAccessLevel == null) {
            return access;
        }

        if (isFinal && !newAccessLevel.isFinal) {
            access &= ~Opcodes.ACC_FINAL;
        }

        switch (newAccessLevel.visibility) {
            case PUBLIC:
                return access | Opcodes.ACC_PUBLIC;
            case PROTECTED:
                return access | Opcodes.ACC_PROTECTED;
            case DEFAULT:
                return access;
            case PRIVATE:
                return access | Opcodes.ACC_PRIVATE;
            default:
                throw new RuntimeException("Unknown visibility level '" + newAccessLevel.visibility + "'");
        }
    }
}

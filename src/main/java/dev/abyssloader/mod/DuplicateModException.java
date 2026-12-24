package dev.abyssloader.mod;

/** Thrown when two discovered mods declare the same id. */
public class DuplicateModException extends RuntimeException {
    private final ModInfo mod1;
    private final ModInfo mod2;

    public DuplicateModException(ModInfo mod1, ModInfo mod2) {
        if (!mod1.id.equals(mod2.id)) {
            throw new IllegalArgumentException();
        }
        this.mod1 = mod1;
        this.mod2 = mod2;
    }

    public ModInfo getMod1() {
        return mod1;
    }

    public ModInfo getMod2() {
        return mod2;
    }

    @Override
    public String getMessage() {
        return "Duplicate mod " + mod1.id + ":\n - " + mod1.originalSource + "\n - " + mod2.originalSource;
    }
}

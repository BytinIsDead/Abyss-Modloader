package dev.abyssloader.mod;

/** Mod manifest formats understood by Abyss Loader. */
public enum ModFormat {
    ABYSS_TOML("abyss.mod.toml"),
    QUILT_JSON("quilt.mod.json"),
    RIFT_JSON("riftmod.json");

    public final String manifestName;

    ModFormat(String manifestName) {
        this.manifestName = manifestName;
    }
}

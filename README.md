# Abyss Loader

Abyss Loader is a lightweight mod loader for **Minecraft 1.20.1 and up on Java 17**, built by
modernizing [DimensionalDevelopment/Rift](https://github.com/DimensionalDevelopment/Rift)
in place. It keeps Rift's MIT license, small dependency footprint, `riftmod.json`
manifest support, listener interfaces and compatibility shims, and adds native
**Quilt mod compatibility** (mod discovery, runtime Tiny Remapper remapping with a
SHA-256 cache, Mixin, access wideners and launcher profiles).

## Architecture

| Component | Class | Role |
| --- | --- | --- |
| Bootstrapper | `dev.abyssloader.AbyssLauncher` | Java 17 `main` that replaces LaunchWrapper/`ITweaker`; parses options, runs `AbyssLoader`, then invokes `net.minecraft.client.main.Main` or `net.minecraft.server.Main`. |
| Loader core | `dev.abyssloader.AbyssLoader` | Discovers/sorts mods, remaps Quilt mods, registers Mixin configs, parses Rift access transformers and access wideners, invokes Rift listeners and Quilt entrypoints. |
| Class loading | `dev.abyssloader.classloader.AbyssClassLoader` | Child-first `URLClassLoader` for mods and Minecraft classes. Before `defineClass` it applies access transformers/access wideners, then Sponge Mixin transformation. |
| Mixin | `dev.abyssloader.mixin.*` | `AbyssMixinService`, bootstrap, platform agent and global property service for Mixin 0.8.5 (Sponge Mixin 0.12.5) on Java 17. |
| Mod formats | `dev.abyssloader.mod.*` | Parses `abyss.mod.toml`, `riftmod.json` and `quilt.mod.json` (`schema_version: 1`) from `./mods/*.jar`, including nested `META-INF/jars/*.jar`. |
| Runtime remapping | `dev.abyssloader.remap.*` | Tiny Remapper + MixinExtension remaps Quilt mod classes, Mixin annotations, refmaps and access wideners from Hashed/Intermediary to official names (bundled mappings: 1.20.1), cached in `.abyss/cache/` by SHA-256. |
| Launcher profiles | `dev.abyssloader.launch.LauncherProfileGenerator` | Generates Prism/MultiMC `dev.abyssloader.json` and the vanilla launcher profile for the base version (1.20.1 by default). |
| Rift compatibility | `org.dimdev.riftloader.*`, `org.dimdev.accesstransform.*`, `org.dimdev.rift.Rift` | Shims for `riftmod.json`, `RiftLoader`, `RiftAccessTransformer`, tweaker classes and legacy listener lookup. Listener interfaces that do not use Minecraft 1.13 types stay unchanged; the others are preserved in `legacy/`. |

## Build

Requirements: **JDK 17**. Gradle 8.5 is provided by the wrapper. `gradle.properties` sets
`org.gradle.jvmargs=-Xmx4g` so Unimined's Minecraft remapping fits on an 8 GB machine.

```bash
./gradlew build generateLauncherProfiles
```

Outputs:

- `build/libs/abyss-loader-2.0.0.jar` — loader (Main-Class `dev.abyssloader.AbyssLauncher`)
- `build/launcher/dev.abyssloader.json` — Prism Launcher / MultiMC component JSON
- `build/launcher/abyss-loader-1.20.1.json` — vanilla launcher version profile

The build uses Gradle 8, Unimined 1.3.15 (`side 'COMBINED'`, Mojang official mappings
layered with Fabric Intermediary and Quilt Hashed, `devNamespace 'mojmap'`),
ASM 9.7, Sponge Mixin 0.12.5 + Mixin 0.8.5, Tiny Remapper 0.10.4, Tiny Mappings Parser
0.3.0, Access Widener 2.1.0, NightConfig TOML 3.6.7, Gson 2.10.1 and Guava 31.1-jre.
All dependencies are MIT/Apache-2.0/BSD except NightConfig TOML, which is LGPL-3.0.

Run the tests with `./gradlew test`.

## Running

Put the Abyss Loader jar, its libraries and the Minecraft 1.20.1+ client (or server) jar
on the classpath:

```bash
java -cp "build/libs/abyss-loader-2.0.0.jar:<libraries>:<minecraft.jar>" \
  dev.abyssloader.AbyssLauncher [abyss options] <minecraft args>
```

The game jar is detected from the classpath by looking for
`net/minecraft/client/main/Main.class` or `net/minecraft/server/Main.class`; or pass
`--gameJar <path>`. The side defaults to auto-detection from the Minecraft arguments and
`--tweakClass` (then client); force it with `--side client`, `--side server`, `--client`
or `--server` (a bare `--server`; `--server <host>` is still passed to the client).

| Abyss Loader option | Meaning |
| --- | --- |
| `--side <client\|server>`, `--client`, `--server` | Force the side. |
| `--modsDir <dir>` | Mod directory (default `<gameDir>/mods`, else `./mods`). |
| `--configDir <dir>` | Config directory (default `<gameDir>/config`, else `./config`). |
| `--cacheDir <dir>` | Remap cache directory (default `<gameDir>/.abyss/cache`). |
| `--gameJar <jar>` | Minecraft 1.20.1+ game jar to load. |
| `--mainClass <class>` | Override the game main class. |
| `--no-remap` | Disable Quilt runtime remapping. |
| `--no-mixin` | Disable Sponge Mixin. |
| `--no-classpath-mods` | Ignore mod manifests found on the classpath. |
| `--dryRun`, `--dry-run` | Load mods and print a summary without starting Minecraft. |
| `--generate-profiles <dir>` | Write Prism/MultiMC and vanilla launcher profiles and exit. |
| `--install-vanilla <mcDir>` | Install the vanilla version profile + profile entry into a Minecraft directory, copy the loader jar into `libraries/`, and exit. |

Legacy Rift `--tweakClass` arguments are accepted: the tweaker class is recorded and
`*Client*`/`*Server*` tweaker names select the side; LaunchWrapper itself is not used.

## Launcher profiles

`./gradlew generateLauncherProfiles` writes both files to `build/launcher/`. This build
uses Minecraft 1.20.1 as its base version: the bundled runtime mappings and generated
profiles target 1.20.1. Running the loader on newer Minecraft versions needs matching
mapping data; the bundled 1.20.1 mappings do not cover newer versions.

- **Prism Launcher / MultiMC**: `dev.abyssloader.json` — component with `uid`
  `dev.abyssloader`, `mainClass` `dev.abyssloader.AbyssLauncher`, `requires`
  `net.minecraft` = `1.20.1`, and `+libraries` listing the loader and its dependencies.
- **Vanilla launcher**: `abyss-loader-1.20.1.json` — version profile with
  `inheritsFrom: "1.20.1"`, `mainClass` `dev.abyssloader.AbyssLauncher` and the loader
  libraries.

For the vanilla launcher, run the loader with its runtime libraries on the classpath
(the loader jar is not a fat jar):

```bash
java -cp "build/libs/abyss-loader-2.0.0.jar:<libraries>" \
  dev.abyssloader.AbyssLauncher --install-vanilla <minecraft-dir>
```

This writes `versions/abyss-loader-1.20.1/abyss-loader-1.20.1.json`, adds an
`abyss-loader` profile to `launcher_profiles.json`, and copies the loader jar to
`libraries/dev/abyssloader/abyss-loader/<version>/`.

**No custom domain is needed.** By default the loader library entry has no remote URL:

- `--install-vanilla` copies the loader jar to
  `libraries/dev/abyssloader/abyss-loader/<version>/abyss-loader-<version>.jar` inside
  the Minecraft directory. The vanilla profile entry has no `url`; the launcher uses the
  local jar. If your launcher still tries to download the loader, host the jar on any
  free Maven-compatible repository and pass `-Pabyss_library_url` as shown below.
- The Prism/MultiMC component marks the loader with `"MMC-hint": "local"`. Copy
  `build/libs/abyss-loader-2.0.0.jar` to
  `<Prism or MultiMC instance folder>/libraries/abyss-loader-2.0.0.jar` before starting
  the instance. Prism loads that local file and does not download it.

Dependency URLs still point at the free public Maven repositories: Maven Central,
Fabric, Quilt and Sponge.

If you want launchers to download the loader jar automatically, host it on any free
Maven-compatible repository (for example GitHub Pages or JitPack) and pass its base URL
when generating the profiles:

```bash
./gradlew generateLauncherProfiles -Pabyss_library_url=https://your-host.example/maven/
```

In that case the loader entry gets a normal `url` (and no `MMC-hint: local`). The CLI
accepts the same override as `-Dabyss.library.url=https://your-host.example/maven/`. The
URL is only written into the profile JSON; you do not need to buy a domain.

## Mod manifests

Mods are jars in `./mods/` (or `--modsDir`). Every jar is checked for the three
manifests below; nested jars under `META-INF/jars/` in a mod jar are discovered too.

### `abyss.mod.toml`

```toml
id = "example"
name = "Example Mod"
version = "1.0.0"
group = "com.example"
description = "An Abyss Loader mod"
license = "MIT"
authors = ["Alice"]
side = "both" # client, server or both

mixins = ["example.mixins.json"]
access_wideners = ["example.accesswidener"]

[entrypoints]
main = ["com.example.ExampleMod"]
client = ["com.example.ExampleClient"]
server = ["com.example.ExampleServer"]

[[listeners]]
class = "com.example.ExampleListener"
priority = 0
side = "both"
```

`listeners` also accepts plain strings (`listeners = ["com.example.ExampleListener"]`),
and `mixin`/`access_widener`/`environment` are accepted as aliases for the plural keys.

### `riftmod.json`

OG Rift format: `id`, `name`, `version`, `description`, `license`, `authors`,
`side`/`environment`, string-or-object `listeners` (`class`, optional `priority` and
`side`), plus optional `mixins`, `accessWideners` and `depends`.

### `quilt.mod.json` (`schema_version: 1`)

Reads `quilt_loader.id`, `group`, `version`, `metadata`, `entrypoints` (`main`, `init`,
`client`, `server`), `depends`, `minecraft.environment` (or `environment`),
`mixin` configs, `access_widener` paths and `jars`, with fallbacks for manifests that
nest these under `quilt_loader`. For Quilt mods the loader detects the mapping namespace
declared in `quilt_loader.intermediate_mappings` (Hashed or Intermediary), remaps the
mod classes and Mixin refmaps to official 1.20.1 names using Tiny Remapper, remaps
`@Mixin` targets and `@Inject` method references for those mappings, and stores the
result in `.abyss/cache/<sha256>-<namespace>-to-official.jar`. Tiny Remapper needs an
analysis classpath in the mod's source namespace, so the official 1.20.1 game jars are
converted to code-less analysis stubs and cached as
`.abyss/cache/game-<sha256>-<namespace>-analysis.jar`. Later launches reuse both caches
without remapping. `--no-remap` disables this step.

Mods whose `environment`/`side` is `client` or `server` are loaded only on that side: on
the other side the loader skips the mod and does not add its jars, Mixin configs, access
wideners, listeners or entrypoints.

## Access rules and mixins

- **Rift access transformers**: parsed from mod manifests and applied through
  `dev.abyssloader.transform.AccessTransformer`; legacy `RiftAccessTransformer` calls
  delegate to the active loader.
- **Access wideners**: `.accesswidener` v1 and v2 files declared by Abyss/Quilt mods are
  parsed with `net.fabricmc:access-widener` and applied class-by-class in
  `AbyssClassLoader` (also works for classes in the default package after remapping).
- **Mixin**: `mixin.service` and `mixin.bootstrapService` system properties are set to
  Abyss's Mixin service before `MixinBootstrap.init()`. Mod Mixin configs are added
  through the Mixin environment, then the platform is injected and the environment moves
  to `DEFAULT` before Rift listeners, Quilt entrypoints or any Minecraft class run.
- **Listener order**: higher listener `priority` values run first. Equal priorities keep
  mod and declaration order, and a listener class listed more than once runs once.
- **Nested class rules**: class access rules also update `InnerClasses` entries so
  reflection sees the new visibility on nested classes.

## Rift compatibility and legacy sources

- `org.dimdev.riftloader.RiftLoader`, `ModInfo`, `Side`, `DuplicateModException`,
  `RiftAccessTransformer`, `Main`, `OptifineLoader`, the `launch` tweaker classes,
  `org.dimdev.accesstransform.*` and `org.dimdev.rift.Rift` remain at their original
  paths as shims over `dev.abyssloader.*`, so Rift mods compiled against them link
  without changes.
- The pure Rift listener APIs (`org.dimdev.riftloader.listener.*`, the 15
  `org.dimdev.rift.listener.*` interfaces that do not reference Minecraft 1.13 types, and
  `org.dimdev.utils.*`) stay unchanged, with `ReflectionUtils.addURLToClasspath` made a safe
  no-op on Java 17. The other 24 `org.dimdev.rift.listener.*` interfaces referenced
  Minecraft 1.13 classes (for example `BiomeAdder`, `ArgumentTypeAdder`); they are kept in
  `legacy/rift-1.13/` and are not available on 1.20.1+.
- Rift's 1.13-only Mixin hooks, injected methods, GUI installer, networking and test mod
  are preserved, uncompiled, under [`legacy/rift-1.13/`](legacy/rift-1.13/README.md).
- [`docs/RIFT_CLASS_MAP.md`](docs/RIFT_CLASS_MAP.md) maps all 117 original source files
  and the original resources to their new location or shim.

## License

MIT — see [LICENSE](LICENSE). Original Rift copyright (c) 2018 Dimensional Development;
Abyss Loader modifications preserve the same license.

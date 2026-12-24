# Legacy Rift 1.13 sources (not compiled)

This directory preserves Rift's original Minecraft 1.13 / 1.13.2 code while Abyss Loader
targets Minecraft 1.20.1 on Java 17. The files were moved unchanged with `git mv` so Rift's
history and architecture stay visible; they are **not** part of any Gradle source set. The
original implementations of classes that now have refactored compatibility shims in
`src/main/java/org/dimdev/...` remain available in git history.

Contents:

- `src/main/java` — LaunchWrapper tweakers, the original `RiftLoader`, the 1.13 Mixin hooks and
  injected methods, Minecraft-dependent listeners, networking, resource pack code and utility
  classes that reference 1.13 Minecraft types.
- `src/main/resources` — the 1.13 `mixins.rift.core.json`, `mixins.rift.hooks.json`,
  `access_transformations.at`, `profile.json` and the original `riftmod.json`.
- `src/debug` — Rift's 1.13 test mod (`org.dimdev.testmod`) and its assets.

What stayed in the main source tree:

- Pure listener interfaces under `src/main/java/org/dimdev/rift/listener/**`.
- `org.dimdev.riftloader.listener.{InitializationListener,Instantiator}`.
- `org.dimdev.utils.{InstanceMap,InstanceListMap,ReflectionUtils}` (with a Java 17 safe `addURLToClasspath`).
- Backwards-compatible shims under `org.dimdev.riftloader.*`, `org.dimdev.accesstransform.*`
  and `org.dimdev.rift.Rift` that delegate to the evolved `dev.abyssloader.*` implementation.

See [docs/RIFT_CLASS_MAP.md](../../docs/RIFT_CLASS_MAP.md) for the disposition of every
original file.

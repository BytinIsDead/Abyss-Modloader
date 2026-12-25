# Rift → Abyss Loader Class Map

This map records what happened to every one of the **117 Java files** that existed in
`src/main/java` in the original Rift repository (Minecraft 1.13.x), plus the original
resources. It exists so the refactoring can be reviewed against Rift's architecture:
nothing was silently dropped.

## Summary

| Disposition | Files |
| --- | ---: |
| **Evolved** into `dev.abyssloader.*` with a backwards-compatible shim at the original path | 15 |
| **Kept** in `src/main/java` (pure listener APIs and utilities) | 20 |
| **Moved unchanged** to `legacy/rift-1.13/src/main/java` (not compiled; 1.13/LaunchWrapper/MC-dependent) | 82 |
| **Total original Java files** | **117** |

The moved 1.13-specific sources also include `src/debug` (test mod) and the original
`src/main/resources` files: `access_transformations.at`, `mixins.rift.core.json`,
`mixins.rift.hooks.json`, `profile.json` and `riftmod.json`. They live under
`legacy/rift-1.13/` and are not part of the Gradle source sets.

## Architecture evolution

| Rift (1.13) | Abyss Loader (1.20.1+ / Java 17) |
| --- | --- |
| ForgeGradle + MCP (2018) | Gradle 8 + Unimined 1.3.15, Mojang official mappings layered with Quilt Hashed + Intermediary |
| `LaunchWrapper` / `ITweaker` (`RiftLoaderTweaker`, `RiftMixinTweaker`) | `dev.abyssloader.AbyssLauncher` + `dev.abyssloader.launch.LaunchOptions` (`--tweakClass` is still recognised for old launch scripts) |
| `LaunchClassLoader` + `IClassTransformer` | `dev.abyssloader.classloader.AbyssClassLoader` (child-first `URLClassLoader`, AW/AT then Mixin before `defineClass`) |
| `RiftMixinTweaker` + LaunchWrapper Mixin service | `dev.abyssloader.mixin.AbyssMixins`, `AbyssMixinService`, `AbyssMixinServiceBootstrap`, `AbyssMixinPlatformAgent`, `AbyssGlobalPropertyService` |
| `ModInfo` + `riftmod.json` scanner | `dev.abyssloader.mod.*` (`ModInfo`, `ModDiscoverer`, `ModParsers`, `AbyssTomlParser`, `RiftJsonParser`, `QuiltJsonParser`) with `abyss.mod.toml`, `riftmod.json` and `quilt.mod.json` schema 1 + nested `META-INF/jars/` |
| Rift-only access transformers | `dev.abyssloader.transform.*` (Rift AT syntax) plus Fabric/Quilt `.accesswidener` support |
| (none) | `dev.abyssloader.remap.*` (`MappingData`, `QuiltRemapper`, `RefmapRemapper`) using Tiny Remapper + MixinExtension, Tiny Mappings Parser, SHA-256 cache in `.abyss/cache/` |
| `Main` GUI installer + `profile.json` | `dev.abyssloader.launch.LauncherProfileGenerator` (`dev.abyssloader.json` Prism/MultiMC component + vanilla launcher profile) |

## Original `src/main/java` files

| Original path (`org/dimdev/...`) | Disposition | Current location / notes |
| --- | --- | --- |
| `org/dimdev/accesstransform/AccessLevel.java` | Evolved + shim | Refactored into `dev/abyssloader/transform/AccessLevel.java`; **backwards-compatible shim** at `src/main/java/org/dimdev/accesstransform/AccessLevel.java` |
| `org/dimdev/accesstransform/AccessTransformationSet.java` | Evolved + shim | Refactored into `dev/abyssloader/transform/AccessTransformationSet.java`; **backwards-compatible shim** at `src/main/java/org/dimdev/accesstransform/AccessTransformationSet.java` |
| `org/dimdev/accesstransform/AccessTransformer.java` | Evolved + shim | Refactored into `dev/abyssloader/transform/AccessTransformer.java`; **backwards-compatible shim** at `src/main/java/org/dimdev/accesstransform/AccessTransformer.java` |
| `org/dimdev/accesstransform/ElementReference.java` | Evolved + shim | Refactored into `dev/abyssloader/transform/ElementReference.java`; **backwards-compatible shim** at `src/main/java/org/dimdev/accesstransform/ElementReference.java` |
| `org/dimdev/rift/Rift.java` | Evolved + shim | Refactored into `dev/abyssloader/mixin/AbyssMixins.java (bootstrap)`; **backwards-compatible shim** at `src/main/java/org/dimdev/rift/Rift.java` |
| `org/dimdev/rift/injectedmethods/RiftCPacketCustomPayload.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/injectedmethods/RiftCPacketCustomPayload.java` — not compiled |
| `org/dimdev/rift/injectedmethods/RiftFluid.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/injectedmethods/RiftFluid.java` — not compiled |
| `org/dimdev/rift/listener/ArgumentTypeAdder.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/listener/ArgumentTypeAdder.java` — not compiled |
| `org/dimdev/rift/listener/BiomeAdder.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/listener/BiomeAdder.java` — not compiled |
| `org/dimdev/rift/listener/BlockAdder.java` | Kept | Kept at `src/main/java/org/dimdev/rift/listener/BlockAdder.java` — pure listener interface |
| `org/dimdev/rift/listener/BootstrapListener.java` | Kept | Kept at `src/main/java/org/dimdev/rift/listener/BootstrapListener.java` — pure listener interface |
| `org/dimdev/rift/listener/BurnTimeProvider.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/listener/BurnTimeProvider.java` — not compiled |
| `org/dimdev/rift/listener/ChunkEventListener.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/listener/ChunkEventListener.java` — not compiled |
| `org/dimdev/rift/listener/ChunkGeneratorReplacer.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/listener/ChunkGeneratorReplacer.java` — not compiled |
| `org/dimdev/rift/listener/CommandAdder.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/listener/CommandAdder.java` — not compiled |
| `org/dimdev/rift/listener/CustomPayloadHandler.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/listener/CustomPayloadHandler.java` — not compiled |
| `org/dimdev/rift/listener/DataPackFinderAdder.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/listener/DataPackFinderAdder.java` — not compiled |
| `org/dimdev/rift/listener/DimensionTypeAdder.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/listener/DimensionTypeAdder.java` — not compiled |
| `org/dimdev/rift/listener/DispenserBehaviorAdder.java` | Kept | Kept at `src/main/java/org/dimdev/rift/listener/DispenserBehaviorAdder.java` — pure listener interface |
| `org/dimdev/rift/listener/EnchantmentAdder.java` | Kept | Kept at `src/main/java/org/dimdev/rift/listener/EnchantmentAdder.java` — pure listener interface |
| `org/dimdev/rift/listener/EntityTypeAdder.java` | Kept | Kept at `src/main/java/org/dimdev/rift/listener/EntityTypeAdder.java` — pure listener interface |
| `org/dimdev/rift/listener/FluidAdder.java` | Kept | Kept at `src/main/java/org/dimdev/rift/listener/FluidAdder.java` — pure listener interface |
| `org/dimdev/rift/listener/ItemAdder.java` | Kept | Kept at `src/main/java/org/dimdev/rift/listener/ItemAdder.java` — pure listener interface |
| `org/dimdev/rift/listener/MessageAdder.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/listener/MessageAdder.java` — not compiled |
| `org/dimdev/rift/listener/MinecraftStartListener.java` | Kept | Kept at `src/main/java/org/dimdev/rift/listener/MinecraftStartListener.java` — pure listener interface |
| `org/dimdev/rift/listener/MobEffectAdder.java` | Kept | Kept at `src/main/java/org/dimdev/rift/listener/MobEffectAdder.java` — pure listener interface |
| `org/dimdev/rift/listener/PacketAdder.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/listener/PacketAdder.java` — not compiled |
| `org/dimdev/rift/listener/ParticleTypeAdder.java` | Kept | Kept at `src/main/java/org/dimdev/rift/listener/ParticleTypeAdder.java` — pure listener interface |
| `org/dimdev/rift/listener/RecipeAdder.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/listener/RecipeAdder.java` — not compiled |
| `org/dimdev/rift/listener/RecipeSerializerAdder.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/listener/RecipeSerializerAdder.java` — not compiled |
| `org/dimdev/rift/listener/ResourcePackFinderAdder.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/listener/ResourcePackFinderAdder.java` — not compiled |
| `org/dimdev/rift/listener/ServerTickable.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/listener/ServerTickable.java` — not compiled |
| `org/dimdev/rift/listener/SoundAdder.java` | Kept | Kept at `src/main/java/org/dimdev/rift/listener/SoundAdder.java` — pure listener interface |
| `org/dimdev/rift/listener/StructureAdder.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/listener/StructureAdder.java` — not compiled |
| `org/dimdev/rift/listener/TileEntityTypeAdder.java` | Kept | Kept at `src/main/java/org/dimdev/rift/listener/TileEntityTypeAdder.java` — pure listener interface |
| `org/dimdev/rift/listener/ToolEfficiencyProvider.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/listener/ToolEfficiencyProvider.java` — not compiled |
| `org/dimdev/rift/listener/WorldChanger.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/listener/WorldChanger.java` — not compiled |
| `org/dimdev/rift/listener/client/AmbientMusicTypeProvider.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/listener/client/AmbientMusicTypeProvider.java` — not compiled |
| `org/dimdev/rift/listener/client/ClientTickable.java` | Kept | Kept at `src/main/java/org/dimdev/rift/listener/client/ClientTickable.java` — pure listener interface |
| `org/dimdev/rift/listener/client/EntityRendererAdder.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/listener/client/EntityRendererAdder.java` — not compiled |
| `org/dimdev/rift/listener/client/GameGuiAdder.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/listener/client/GameGuiAdder.java` — not compiled |
| `org/dimdev/rift/listener/client/KeyBindingAdder.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/listener/client/KeyBindingAdder.java` — not compiled |
| `org/dimdev/rift/listener/client/KeybindHandler.java` | Kept | Kept at `src/main/java/org/dimdev/rift/listener/client/KeybindHandler.java` — pure listener interface |
| `org/dimdev/rift/listener/client/OverlayRenderer.java` | Kept | Kept at `src/main/java/org/dimdev/rift/listener/client/OverlayRenderer.java` — pure listener interface |
| `org/dimdev/rift/listener/client/TextureAdder.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/listener/client/TextureAdder.java` — not compiled |
| `org/dimdev/rift/listener/client/TileEntityRendererAdder.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/listener/client/TileEntityRendererAdder.java` — not compiled |
| `org/dimdev/rift/mixin/core/MixinMinecraftServer.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/core/MixinMinecraftServer.java` — not compiled |
| `org/dimdev/rift/mixin/core/MixinVanillaPack.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/core/MixinVanillaPack.java` — not compiled |
| `org/dimdev/rift/mixin/core/client/MixinBlockFluidRenderer.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/core/client/MixinBlockFluidRenderer.java` — not compiled |
| `org/dimdev/rift/mixin/core/client/MixinClientBrandRetriever.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/core/client/MixinClientBrandRetriever.java` — not compiled |
| `org/dimdev/rift/mixin/core/client/MixinLavaFluid.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/core/client/MixinLavaFluid.java` — not compiled |
| `org/dimdev/rift/mixin/core/client/MixinLayerArmorBase.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/core/client/MixinLayerArmorBase.java` — not compiled |
| `org/dimdev/rift/mixin/core/client/MixinWaterFluid.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/core/client/MixinWaterFluid.java` — not compiled |
| `org/dimdev/rift/mixin/hook/MixinAnvilSaveHandler.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/MixinAnvilSaveHandler.java` — not compiled |
| `org/dimdev/rift/mixin/hook/MixinArgumentTypes.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/MixinArgumentTypes.java` — not compiled |
| `org/dimdev/rift/mixin/hook/MixinBiome.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/MixinBiome.java` — not compiled |
| `org/dimdev/rift/mixin/hook/MixinBlock.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/MixinBlock.java` — not compiled |
| `org/dimdev/rift/mixin/hook/MixinBootstrap.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/MixinBootstrap.java` — not compiled |
| `org/dimdev/rift/mixin/hook/MixinCPacketCustomPayload.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/MixinCPacketCustomPayload.java` — not compiled |
| `org/dimdev/rift/mixin/hook/MixinChunk.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/MixinChunk.java` — not compiled |
| `org/dimdev/rift/mixin/hook/MixinCommands.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/MixinCommands.java` — not compiled |
| `org/dimdev/rift/mixin/hook/MixinDimensionType.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/MixinDimensionType.java` — not compiled |
| `org/dimdev/rift/mixin/hook/MixinEnchantment.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/MixinEnchantment.java` — not compiled |
| `org/dimdev/rift/mixin/hook/MixinEntityType.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/MixinEntityType.java` — not compiled |
| `org/dimdev/rift/mixin/hook/MixinEnumConnectionState.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/MixinEnumConnectionState.java` — not compiled |
| `org/dimdev/rift/mixin/hook/MixinFeature.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/MixinFeature.java` — not compiled |
| `org/dimdev/rift/mixin/hook/MixinFluid.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/MixinFluid.java` — not compiled |
| `org/dimdev/rift/mixin/hook/MixinFurnace.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/MixinFurnace.java` — not compiled |
| `org/dimdev/rift/mixin/hook/MixinItem.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/MixinItem.java` — not compiled |
| `org/dimdev/rift/mixin/hook/MixinItemTool.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/MixinItemTool.java` — not compiled |
| `org/dimdev/rift/mixin/hook/MixinMinecraftServer.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/MixinMinecraftServer.java` — not compiled |
| `org/dimdev/rift/mixin/hook/MixinNetHandlerPlayServer.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/MixinNetHandlerPlayServer.java` — not compiled |
| `org/dimdev/rift/mixin/hook/MixinOverworldBiomeProvider.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/MixinOverworldBiomeProvider.java` — not compiled |
| `org/dimdev/rift/mixin/hook/MixinParticleType.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/MixinParticleType.java` — not compiled |
| `org/dimdev/rift/mixin/hook/MixinPotion.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/MixinPotion.java` — not compiled |
| `org/dimdev/rift/mixin/hook/MixinRecipeManager.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/MixinRecipeManager.java` — not compiled |
| `org/dimdev/rift/mixin/hook/MixinRecipeSerializers.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/MixinRecipeSerializers.java` — not compiled |
| `org/dimdev/rift/mixin/hook/MixinSoundEvent.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/MixinSoundEvent.java` — not compiled |
| `org/dimdev/rift/mixin/hook/MixinStructureIO.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/MixinStructureIO.java` — not compiled |
| `org/dimdev/rift/mixin/hook/MixinTileEntityType.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/MixinTileEntityType.java` — not compiled |
| `org/dimdev/rift/mixin/hook/MixinWorldServer.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/MixinWorldServer.java` — not compiled |
| `org/dimdev/rift/mixin/hook/client/MixinEntityPlayerSP.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/client/MixinEntityPlayerSP.java` — not compiled |
| `org/dimdev/rift/mixin/hook/client/MixinGameSettings.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/client/MixinGameSettings.java` — not compiled |
| `org/dimdev/rift/mixin/hook/client/MixinGuiIngame.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/client/MixinGuiIngame.java` — not compiled |
| `org/dimdev/rift/mixin/hook/client/MixinIntegratedServer.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/client/MixinIntegratedServer.java` — not compiled |
| `org/dimdev/rift/mixin/hook/client/MixinMinecraft.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/client/MixinMinecraft.java` — not compiled |
| `org/dimdev/rift/mixin/hook/client/MixinModelBakery.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/client/MixinModelBakery.java` — not compiled |
| `org/dimdev/rift/mixin/hook/client/MixinNetHandlerPlayClient.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/client/MixinNetHandlerPlayClient.java` — not compiled |
| `org/dimdev/rift/mixin/hook/client/MixinRenderManager.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/client/MixinRenderManager.java` — not compiled |
| `org/dimdev/rift/mixin/hook/client/MixinTileEntityRendererDispatcher.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/mixin/hook/client/MixinTileEntityRendererDispatcher.java` — not compiled |
| `org/dimdev/rift/network/ClientMessageContext.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/network/ClientMessageContext.java` — not compiled |
| `org/dimdev/rift/network/Message.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/network/Message.java` — not compiled |
| `org/dimdev/rift/network/MessageContext.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/network/MessageContext.java` — not compiled |
| `org/dimdev/rift/network/MessageRegistrator.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/network/MessageRegistrator.java` — not compiled |
| `org/dimdev/rift/network/ServerMessageContext.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/network/ServerMessageContext.java` — not compiled |
| `org/dimdev/rift/resources/ModPack.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/resources/ModPack.java` — not compiled |
| `org/dimdev/rift/resources/ModPackFinder.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/resources/ModPackFinder.java` — not compiled |
| `org/dimdev/rift/resources/ResourceManager.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/resources/ResourceManager.java` — not compiled |
| `org/dimdev/rift/util/ArmorMaterialImpl.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/util/ArmorMaterialImpl.java` — not compiled |
| `org/dimdev/rift/util/ItemTierImpl.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/util/ItemTierImpl.java` — not compiled |
| `org/dimdev/rift/util/NBTSerializable.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/util/NBTSerializable.java` — not compiled |
| `org/dimdev/rift/util/NBTSerializer.java` | Legacy | Moved unchanged to `legacy/rift-1.13/src/main/java/org/dimdev/rift/util/NBTSerializer.java` — not compiled |
| `org/dimdev/riftloader/DuplicateModException.java` | Evolved + shim | Refactored into `dev/abyssloader/mod/DuplicateModException.java`; **backwards-compatible shim** at `src/main/java/org/dimdev/riftloader/DuplicateModException.java` |
| `org/dimdev/riftloader/Main.java` | Evolved + shim | Refactored into `dev/abyssloader/AbyssLauncher.java; dev/abyssloader/launch/LauncherProfileGenerator.java`; **backwards-compatible shim** at `src/main/java/org/dimdev/riftloader/Main.java` |
| `org/dimdev/riftloader/ModInfo.java` | Evolved + shim | Refactored into `dev/abyssloader/mod/ModInfo.java`; **backwards-compatible shim** at `src/main/java/org/dimdev/riftloader/ModInfo.java` |
| `org/dimdev/riftloader/OptifineLoader.java` | Evolved + shim | Refactored into `none (shim logs a warning; LaunchWrapper OptiFine hook removed)`; **backwards-compatible shim** at `src/main/java/org/dimdev/riftloader/OptifineLoader.java` |
| `org/dimdev/riftloader/RiftAccessTransformer.java` | Evolved + shim | Refactored into `dev/abyssloader/transform/AccessTransformer.java`; **backwards-compatible shim** at `src/main/java/org/dimdev/riftloader/RiftAccessTransformer.java` |
| `org/dimdev/riftloader/RiftLoader.java` | Evolved + shim | Refactored into `dev/abyssloader/AbyssLoader.java`; **backwards-compatible shim** at `src/main/java/org/dimdev/riftloader/RiftLoader.java` |
| `org/dimdev/riftloader/Side.java` | Evolved + shim | Refactored into `dev/abyssloader/Side.java`; **backwards-compatible shim** at `src/main/java/org/dimdev/riftloader/Side.java` |
| `org/dimdev/riftloader/launch/RiftLoaderClientTweaker.java` | Evolved + shim | Refactored into `dev/abyssloader/launch/LaunchOptions.java (side detection)`; **backwards-compatible shim** at `src/main/java/org/dimdev/riftloader/launch/RiftLoaderClientTweaker.java` |
| `org/dimdev/riftloader/launch/RiftLoaderServerTweaker.java` | Evolved + shim | Refactored into `dev/abyssloader/launch/LaunchOptions.java (side detection)`; **backwards-compatible shim** at `src/main/java/org/dimdev/riftloader/launch/RiftLoaderServerTweaker.java` |
| `org/dimdev/riftloader/launch/RiftLoaderTweaker.java` | Evolved + shim | Refactored into `dev/abyssloader/launch/LaunchTweaker.java`; **backwards-compatible shim** at `src/main/java/org/dimdev/riftloader/launch/RiftLoaderTweaker.java` |
| `org/dimdev/riftloader/listener/InitializationListener.java` | Kept | Kept at `src/main/java/org/dimdev/riftloader/listener/InitializationListener.java` — listener API |
| `org/dimdev/riftloader/listener/Instantiator.java` | Kept | Kept at `src/main/java/org/dimdev/riftloader/listener/Instantiator.java` — listener API |
| `org/dimdev/utils/InstanceListMap.java` | Kept | Kept at `src/main/java/org/dimdev/utils/InstanceListMap.java` — type-safe listener map |
| `org/dimdev/utils/InstanceMap.java` | Kept | Kept at `src/main/java/org/dimdev/utils/InstanceMap.java` — type-safe instance map |
| `org/dimdev/utils/ReflectionUtils.java` | Kept | Kept at `src/main/java/org/dimdev/utils/ReflectionUtils.java` — hardened for Java 17 (addURL fallback is a no-op) |

## Original `src/main/resources` files

| Original path | Disposition |
| --- | --- |
| `access_transformations.at` | Moved to `legacy/rift-1.13/src/main/resources/access_transformations.at` (1.13 obfuscated names) |
| `mixins.rift.core.json` | Moved to `legacy/rift-1.13/src/main/resources/` (1.13 hooks) |
| `mixins.rift.hooks.json` | Moved to `legacy/rift-1.13/src/main/resources/` (1.13 hooks) |
| `profile.json` | Moved to `legacy/rift-1.13/src/main/resources/`; replaced by generated launcher profiles |
| `riftmod.json` | Moved to `legacy/rift-1.13/src/main/resources/`; loader self-descriptor is now `abyss.mod.toml` |

## New source files added by Abyss Loader

- `src/main/java/dev/abyssloader/AbyssConstants.java`
- `src/main/java/dev/abyssloader/AbyssLauncher.java`
- `src/main/java/dev/abyssloader/AbyssLoader.java`
- `src/main/java/dev/abyssloader/LoadContext.java`
- `src/main/java/dev/abyssloader/Side.java`
- `src/main/java/dev/abyssloader/classloader/AbyssClassLoader.java`
- `src/main/java/dev/abyssloader/classloader/ClassTransformer.java`
- `src/main/java/dev/abyssloader/launch/LaunchOptions.java`
- `src/main/java/dev/abyssloader/launch/LaunchTweaker.java`
- `src/main/java/dev/abyssloader/launch/LauncherProfileGenerator.java`
- `src/main/java/dev/abyssloader/mixin/AbyssGlobalPropertyService.java`
- `src/main/java/dev/abyssloader/mixin/AbyssMixinPlatformAgent.java`
- `src/main/java/dev/abyssloader/mixin/AbyssMixinService.java`
- `src/main/java/dev/abyssloader/mixin/AbyssMixinServiceBootstrap.java`
- `src/main/java/dev/abyssloader/mixin/AbyssMixins.java`
- `src/main/java/dev/abyssloader/mod/AbyssTomlParser.java`
- `src/main/java/dev/abyssloader/mod/DuplicateModException.java`
- `src/main/java/dev/abyssloader/mod/ModDiscoverer.java`
- `src/main/java/dev/abyssloader/mod/ModFormat.java`
- `src/main/java/dev/abyssloader/mod/ModInfo.java`
- `src/main/java/dev/abyssloader/mod/ModParseUtil.java`
- `src/main/java/dev/abyssloader/mod/ModParsers.java`
- `src/main/java/dev/abyssloader/mod/QuiltJsonParser.java`
- `src/main/java/dev/abyssloader/mod/RiftJsonParser.java`
- `src/main/java/dev/abyssloader/remap/MappingData.java`
- `src/main/java/dev/abyssloader/remap/QuiltRemapper.java`
- `src/main/java/dev/abyssloader/remap/SourceAnalysisClasspath.java`
- `src/main/java/dev/abyssloader/remap/RefmapRemapper.java`
- `src/main/java/dev/abyssloader/transform/AccessLevel.java`
- `src/main/java/dev/abyssloader/transform/AccessTransformationSet.java`
- `src/main/java/dev/abyssloader/transform/AccessTransformer.java`
- `src/main/java/dev/abyssloader/transform/AccessWidenerTransformer.java`
- `src/main/java/dev/abyssloader/transform/ElementReference.java`
- `src/main/java/dev/abyssloader/util/InstanceListMap.java`
- `src/main/java/dev/abyssloader/util/InstanceMap.java`
- `src/main/java/dev/abyssloader/util/IoUtils.java`

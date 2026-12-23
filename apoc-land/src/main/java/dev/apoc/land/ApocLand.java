package dev.apoc.land;

import com.mojang.serialization.MapCodec;
import dev.apoc.land.look.CoverFeature;
import dev.apoc.land.look.GroundFeature;
import dev.apoc.land.look.LandModifier;
import dev.apoc.land.look.Look;
import dev.apoc.land.look.Nowhere;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.conditions.ICondition;
import net.neoforged.neoforge.common.world.BiomeModifier;
import net.neoforged.neoforge.common.world.StructureModifier;
import net.neoforged.neoforge.registries.DataPackRegistryEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * The country between the towns, after the end of the world. It stays the game's own land, with its biomes and their ids,
 * which everybody goes by; what they look like, and what lives and grows there, is this mod's ({@link Look}).
 */
@Mod(ApocLand.MODID)
public final class ApocLand {
    public static final String MODID = "apoc_land";

    private static final DeferredRegister<Feature<?>> FEATURES = DeferredRegister.create(Registries.FEATURE, MODID);
    public static final DeferredHolder<Feature<?>, GroundFeature> GROUND = FEATURES.register("ground", GroundFeature::new);
    public static final DeferredHolder<Feature<?>, CoverFeature> COVER = FEATURES.register("cover", CoverFeature::new);
    private static final DeferredRegister<MapCodec<? extends BiomeModifier>> MODIFIERS = DeferredRegister.create(NeoForgeRegistries.Keys.BIOME_MODIFIER_SERIALIZERS, MODID);
    public static final DeferredHolder<MapCodec<? extends BiomeModifier>, MapCodec<LandModifier>> LAND = MODIFIERS.register("land", () -> LandModifier.CODEC);
    private static final DeferredRegister<MapCodec<? extends StructureModifier>> STRUCTURE_MODIFIERS = DeferredRegister.create(NeoForgeRegistries.Keys.STRUCTURE_MODIFIER_SERIALIZERS, MODID);
    public static final DeferredHolder<MapCodec<? extends StructureModifier>, MapCodec<Nowhere>> NOWHERE = STRUCTURE_MODIFIERS.register("nowhere", () -> Nowhere.CODEC);
    private static final DeferredRegister<MapCodec<? extends ICondition>> CONDITIONS = DeferredRegister.create(NeoForgeRegistries.Keys.CONDITION_CODECS, MODID);
    public static final DeferredHolder<MapCodec<? extends ICondition>, MapCodec<LandCondition>> CONDITION = CONDITIONS.register("land", () -> LandCondition.CODEC);

    public ApocLand(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, LandConfig.SPEC);
        FEATURES.register(modBus);
        MODIFIERS.register(modBus);
        STRUCTURE_MODIFIERS.register(modBus);
        CONDITIONS.register(modBus);
        modBus.addListener((DataPackRegistryEvent.NewRegistry event) -> event.dataPackRegistry(Look.KEY, Look.CODEC));
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}

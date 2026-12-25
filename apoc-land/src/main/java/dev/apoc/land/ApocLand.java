package dev.apoc.land;

import com.mojang.serialization.MapCodec;
import dev.apoc.land.look.CoverFeature;
import dev.apoc.land.look.GroundFeature;
import dev.apoc.land.look.LandModifier;
import dev.apoc.land.look.Look;
import dev.apoc.land.look.Nowhere;
import dev.apoc.land.place.KeepOff;
import dev.apoc.land.place.MastPart;
import dev.apoc.land.place.Place;
import dev.apoc.land.place.PlaceCommand;
import dev.apoc.land.place.PlaceStructure;
import dev.apoc.land.place.Plan;
import dev.apoc.land.place.PowerLines;
import dev.apoc.land.place.PylonStructure;
import dev.apoc.land.place.RailPiece;
import dev.apoc.land.place.Railway;
import dev.apoc.land.place.RailwayStructure;
import dev.apoc.land.place.Rope;
import dev.apoc.land.place.TemplatePart;
import dev.apoc.land.place.TrackPiece;
import dev.apoc.land.place.Way;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.conditions.ICondition;
import net.neoforged.neoforge.common.world.BiomeModifier;
import net.neoforged.neoforge.common.world.StructureModifier;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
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

    private static final DeferredRegister<StructureType<?>> STRUCTURES = DeferredRegister.create(Registries.STRUCTURE_TYPE, MODID);
    public static final DeferredHolder<StructureType<?>, StructureType<PlaceStructure>> PLACE = STRUCTURES.register("place", () -> () -> PlaceStructure.CODEC);
    public static final DeferredHolder<StructureType<?>, StructureType<PylonStructure>> PYLON = STRUCTURES.register("pylon", () -> () -> PylonStructure.CODEC);
    public static final DeferredHolder<StructureType<?>, StructureType<RailwayStructure>> RAILWAY = STRUCTURES.register("railway", () -> () -> RailwayStructure.CODEC);
    private static final DeferredRegister<StructurePieceType> PIECES = DeferredRegister.create(Registries.STRUCTURE_PIECE, MODID);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> TEMPLATE_PART = PIECES.register("template", () -> TemplatePart::new), TRACK_PIECE = PIECES.register("track", () -> TrackPiece::new);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> MAST = PIECES.register("mast", () -> (context, tag) -> new MastPart(tag)), ROPE = PIECES.register("rope", () -> (context, tag) -> new Rope(tag));
    public static final DeferredHolder<StructurePieceType, StructurePieceType> RAILS = PIECES.register("rails", () -> (context, tag) -> new RailPiece(tag));

    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, MODID);

    static {
        // The wind over each sort of land, and what is heard in it now and then.
        for (String name : List.of("air.wild_grass", "air.mist_wood", "air.cedar_hills", "air.dead_wood", "air.cracked_flats", "air.ash_waste", "air.snow_field", "air.snow_wood", "air.high_snow", "drip", "wood", "snowfall", "ice"))
            SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(id(name)));
    }

    public ApocLand(IEventBus modBus, ModContainer container) {
        SOUNDS.register(modBus);
        container.registerConfig(ModConfig.Type.COMMON, LandConfig.SPEC);
        FEATURES.register(modBus);
        MODIFIERS.register(modBus);
        STRUCTURE_MODIFIERS.register(modBus);
        CONDITIONS.register(modBus);
        STRUCTURES.register(modBus);
        PIECES.register(modBus);
        modBus.addListener((DataPackRegistryEvent.NewRegistry event) -> {
            event.dataPackRegistry(Look.KEY, Look.CODEC);
            event.dataPackRegistry(Place.KEY, Place.CODEC);
            event.dataPackRegistry(Way.KEY, Way.CODEC);
        });
        NeoForge.EVENT_BUS.addListener((AddReloadListenerEvent event) -> event.addListener(new KeepOff()));
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent event) -> PlaceCommand.register(event.getDispatcher()));
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload event) -> {
            if (!(event.getLevel() instanceof ServerLevel level)) return;
            Plan.drop(level);
            PowerLines.drop(level);
            Railway.drop(level);
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> {
            Plan.dropAll();
            PowerLines.dropAll();
            Railway.dropAll();
        });
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}

package dev.apoc.land.gametest;

import dev.apoc.land.ApocLand;
import dev.apoc.land.LandCondition;
import dev.apoc.land.LandConfig;
import dev.apoc.land.look.LandModifier;
import dev.apoc.land.look.Look;
import dev.apoc.land.look.Nowhere;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.neoforged.neoforge.common.conditions.ICondition;
import net.neoforged.neoforge.common.world.BiomeModifier;
import net.neoforged.neoforge.common.world.ModifiableBiomeInfo;
import net.neoforged.neoforge.common.world.ModifiableStructureInfo;
import net.neoforged.neoforge.common.world.StructureModifier;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** What the data says of the land, and what became of the game's biomes and structures by it. */
@GameTestHolder(ApocLand.MODID)
@PrefixGameTestTemplate(false)
public final class LandGameTests {
    private static final String EMPTY = "gametest/empty";
    /** What a place feels like by apoc-medical's numbers, in degrees: 30 times the biome's temperature less 6, and by night 5 less; a player's core cools below 10. */
    private static final float SCALE = 30, OFFSET = -6, COMFORT = 10;

    private LandGameTests() {}

    private static Registry<Look> looks(GameTestHelper h) {
        return h.getLevel().registryAccess().registryOrThrow(Look.KEY);
    }

    private static Registry<Biome> biomes(GameTestHelper h) {
        return h.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
    }

    private static List<LandModifier> modifiers(GameTestHelper h) {
        return h.getLevel().registryAccess().registryOrThrow(NeoForgeRegistries.Keys.BIOME_MODIFIERS).stream().filter(LandModifier.class::isInstance).map(LandModifier.class::cast).toList();
    }

    /** No biome is of two looks or changed twice, each that has one is changed, and whatever a look names is there. */
    @GameTest(template = EMPTY)
    public static void everyBiomeIsOfOneLookAtMost(GameTestHelper h) {
        h.assertValueEqual(looks(h).keySet().size(), 6, "how many looks there are");
        int dressed = 0;
        for (Holder<Biome> biome : biomes(h).holders().toList()) {
            long its = looks(h).stream().filter(l -> l.biomes().contains(biome)).count(), changed = modifiers(h).stream().filter(m -> m.biomes().contains(biome)).count();
            h.assertTrue(its <= 1, biome.unwrapKey() + " is of " + its + " looks");
            h.assertValueEqual(changed, its, "how often " + biome.unwrapKey() + " is changed");
            dressed += (int) its;
        }
        h.assertTrue(dressed >= 26, "only " + dressed + " biomes have a look");
        looks(h).entrySet().forEach(e -> {
            Look look = e.getValue();
            String id = e.getKey().location().toString();
            // Plants nobody has are left out by themselves, blocks of the ground and of trees are no data without them.
            look.cover().forEach(c -> c.things().forEach(t -> h.assertTrue(BuiltInRegistries.BLOCK.containsKey(t.block()), id + " has a plant nobody knows: " + t.block())));
            h.assertFalse(look.ground().top().isAir() || look.ground().under().isAir(), id + " has no ground");
            h.assertTrue(look.trees().stream().allMatch(s -> s.lowest() <= s.highest()), id + " has trees lower than their lowest");
        });
        h.succeed();
    }

    /** The biomes are changed as the files say: weather, colours, no animals, none of the game's bright plants, ours instead; all others are as they were. */
    @GameTest(template = EMPTY)
    public static void theBiomesAreChanged(GameTestHelper h) {
        ResourceLocation ground = ApocLand.id("ground"), cover = ApocLand.id("cover");
        TagKey<PlacedFeature> bright = TagKey.create(Registries.PLACED_FEATURE, ApocLand.id("bright"));
        for (LandModifier m : modifiers(h)) for (Holder<Biome> b : m.biomes()) {
            String id = b.unwrapKey().orElseThrow().location().toString();
            Biome biome = b.value();
            LandModifier.Climate climate = m.climate().orElseThrow();
            h.assertTrue(biome.getBaseTemperature() == climate.temperature() && biome.hasPrecipitation() == climate.rain() && biome.getModifiedClimateSettings().downfall() == climate.downfall(), id + " has another weather");
            h.assertValueEqual(biome.getModifiedSpecialEffects().getGrassColorOverride().orElse(-1), m.colours().get("grass"), "the grass of " + id);
            h.assertValueEqual(biome.getModifiedSpecialEffects().getFoliageColorOverride().orElse(-1), m.colours().get("foliage"), "the leaves of " + id);
            h.assertTrue(biome.getModifiedSpecialEffects().getFogColor() == m.colours().get("fog") && biome.getModifiedSpecialEffects().getSkyColor() == m.colours().get("sky")
                    && biome.getModifiedSpecialEffects().getWaterColor() == m.colours().get("water"), id + " has another sky, fog or water");
            h.assertTrue(biome.getMobSettings().getMobs(MobCategory.CREATURE).isEmpty(), "animals in " + id);
            h.assertTrue(biome.getGenerationSettings().features().stream().flatMap(HolderSet::stream).noneMatch(f -> f.is(bright)), "bright plants in " + id);
            h.assertTrue(biome.getGenerationSettings().features().get(GenerationStep.Decoration.LOCAL_MODIFICATIONS.ordinal()).stream().anyMatch(f -> f.is(ground))
                    && biome.getGenerationSettings().features().get(GenerationStep.Decoration.VEGETAL_DECORATION.ordinal()).stream().anyMatch(f -> f.is(cover)), id + " has no ground or cover of ours");
        }
        for (ResourceKey<Biome> key : List.of(Biomes.OCEAN, Biomes.RIVER, Biomes.BEACH, Biomes.SNOWY_PLAINS)) {
            ModifiableBiomeInfo info = biomes(h).getOrThrow(key).modifiableBiomeInfo();
            h.assertValueEqual(info.get(), info.getOriginalBiomeInfo(), key.location().toString());
        }
        h.succeed();
    }

    /** The game makes no chunk where two biomes have two features in one step in different orders: nobody can come between ours and be before them in one biome and after them in another. */
    @GameTest(template = EMPTY)
    public static void oursComeBeforeWhatOthersAdd(GameTestHelper h) {
        LandModifier ours = modifiers(h).getFirst();
        Holder<Biome> biome = ours.biomes().get(0);
        for (BiomeModifier.Phase phase : BiomeModifier.Phase.values()) {
            ModifiableBiomeInfo.BiomeInfo.Builder builder = ModifiableBiomeInfo.BiomeInfo.Builder.copyOf(biome.value().modifiableBiomeInfo().getOriginalBiomeInfo());
            int before = builder.getGenerationSettings().getFeatures(GenerationStep.Decoration.LOCAL_MODIFICATIONS).size();
            ours.modify(biome, phase, builder);
            boolean added = builder.getGenerationSettings().getFeatures(GenerationStep.Decoration.LOCAL_MODIFICATIONS).size() > before;
            h.assertValueEqual(added, phase == BiomeModifier.Phase.BEFORE_EVERYTHING, "whether the ground is added in " + phase);
        }
        h.succeed();
    }

    /** Switched off, no biome and no structure is changed, and data that speaks of the land to other mods is left out. */
    @GameTest(template = EMPTY)
    public static void switchedOffTheLandIsTheGames(GameTestHelper h) {
        Holder<Biome> plains = biomes(h).getHolderOrThrow(Biomes.PLAINS);
        Holder<Structure> village = h.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(BuiltinStructures.VILLAGE_PLAINS);
        ModifiableBiomeInfo.BiomeInfo was = plains.value().modifiableBiomeInfo().getOriginalBiomeInfo();
        h.assertTrue(new LandCondition().test(ICondition.IContext.EMPTY), "switched on, the condition does not hold");
        LandConfig.LAND.set(false);
        try {
            h.assertFalse(new LandCondition().test(ICondition.IContext.EMPTY), "switched off, the condition holds");
            ModifiableBiomeInfo.BiomeInfo.Builder biome = ModifiableBiomeInfo.BiomeInfo.Builder.copyOf(was);
            for (BiomeModifier.Phase phase : BiomeModifier.Phase.values()) modifiers(h).forEach(m -> m.modify(plains, phase, biome));
            ModifiableBiomeInfo.BiomeInfo is = biome.build();
            h.assertTrue(is.climateSettings().equals(was.climateSettings()) && is.effects().getSkyColor() == was.effects().getSkyColor() && is.effects().getGrassColorOverride().equals(was.effects().getGrassColorOverride())
                    && is.mobSpawnSettings().getMobs(MobCategory.CREATURE).unwrap().equals(was.mobSpawnSettings().getMobs(MobCategory.CREATURE).unwrap()), "switched off, plains are changed");
            h.assertValueEqual(is.generationSettings().features().stream().map(s -> s.stream().toList()).toList(), was.generationSettings().features().stream().map(s -> s.stream().toList()).toList(), "what grows on plains");
            ModifiableStructureInfo.StructureInfo.Builder structure = ModifiableStructureInfo.StructureInfo.Builder.copyOf(village.value().modifiableStructureInfo().getOriginalStructureInfo());
            for (StructureModifier.Phase phase : StructureModifier.Phase.values()) nowhere(h).forEach(m -> m.modify(village, phase, structure));
            h.assertTrue(structure.getStructureSettings().getBiomes().size() > 0, "switched off, there are no villages");
        } finally {
            LandConfig.LAND.set(true);
        }
        h.succeed();
    }

    private static List<StructureModifier> nowhere(GameTestHelper h) {
        return h.getLevel().registryAccess().registryOrThrow(NeoForgeRegistries.Keys.STRUCTURE_MODIFIERS).stream().filter(Nowhere.class::isInstance).toList();
    }

    /** What the game builds on the land comes nowhere, and no level looks for a place for it; what is deep under it, in the sea or in the nether does. */
    @GameTest(template = EMPTY)
    public static void nothingOfTheGamesIsBuiltOnTheLand(GameTestHelper h) {
        Registry<Structure> structures = h.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE);
        List<String> left = new ArrayList<>();
        structures.getTag(TagKey.create(Registries.STRUCTURE, ApocLand.id("surface"))).orElseThrow().forEach(s -> {
            if (s.value().biomes().size() > 0) left.add(s.unwrapKey().orElseThrow().location().toString());
        });
        h.assertTrue(left.isEmpty(), "still built: " + left);
        for (ResourceKey<Structure> key : List.of(BuiltinStructures.MINESHAFT, BuiltinStructures.STRONGHOLD, BuiltinStructures.TRIAL_CHAMBERS, BuiltinStructures.ANCIENT_CITY, BuiltinStructures.OCEAN_MONUMENT, BuiltinStructures.SHIPWRECK, BuiltinStructures.RUINED_PORTAL_NETHER))
            h.assertTrue(structures.getOrThrow(key).biomes().size() > 0, key.location() + " is nowhere");
        ServerLevel land = TestLand.level(h.getLevel().getServer(), TestLand.ONE);
        Set<ResourceKey<StructureSet>> sets = new HashSet<>();
        land.getChunkSource().getGeneratorState().possibleStructureSets().forEach(s -> sets.add(s.unwrapKey().orElseThrow()));
        for (ResourceKey<StructureSet> none : List.of(BuiltinStructureSets.VILLAGES, BuiltinStructureSets.PILLAGER_OUTPOSTS, BuiltinStructureSets.DESERT_PYRAMIDS, BuiltinStructureSets.JUNGLE_TEMPLES, BuiltinStructureSets.SWAMP_HUTS,
                BuiltinStructureSets.IGLOOS, BuiltinStructureSets.WOODLAND_MANSIONS, BuiltinStructureSets.RUINED_PORTALS, BuiltinStructureSets.TRAIL_RUINS))
            h.assertFalse(sets.contains(none), "a place is looked for for " + none.location());
        h.assertTrue(sets.contains(BuiltinStructureSets.MINESHAFTS) && sets.stream().anyMatch(s -> s.location().getNamespace().equals("apoc_facility")), "only these are built: " + sets);
        h.succeed();
    }

    /** By day nobody cools down for the land alone, whatever its look, up to twice as high over the sea as its hills are. */
    @GameTest(template = EMPTY)
    public static void noLandIsColdByDay(GameTestHelper h) {
        int high = 160;
        Map<Holder<Biome>, String> cold = new java.util.HashMap<>();
        for (LandModifier m : modifiers(h)) for (Holder<Biome> b : m.biomes()) {
            float t = b.value().getBaseTemperature() - (high - 80 + 8) * 0.05f / 40, felt = SCALE * t + OFFSET;
            if (felt < COMFORT) cold.put(b, b.unwrapKey().orElseThrow().location() + " at y " + high + ": " + felt);
        }
        h.assertTrue(cold.isEmpty(), "cold by day: " + cold.values());
        h.succeed();
    }
}

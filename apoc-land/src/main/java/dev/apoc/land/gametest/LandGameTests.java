package dev.apoc.land.gametest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import dev.apoc.land.ApocLand;
import dev.apoc.land.LandCondition;
import dev.apoc.land.LandConfig;
import dev.apoc.land.look.CoverFeature;
import dev.apoc.land.look.LandModifier;
import dev.apoc.land.look.Look;
import dev.apoc.land.look.Nowhere;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Vec3i;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.placement.MiscOverworldPlacements;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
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
    /** Over a spring stone water stays water in the coldest land, and over what is left of a reactor; over anything else there it freezes, as ever. */
    @GameTest(template = "gametest/empty")
    public static void hotWaterDoesNotFreeze(GameTestHelper h) {
        Biome cold = h.getLevel().registryAccess().registryOrThrow(Registries.BIOME).getOrThrow(Biomes.FROZEN_PEAKS);
        BlockPos floor = new BlockPos(1, 2, 1);
        for (int x = 0; x <= 2; x++) for (int z = 0; z <= 2; z++) for (int y = 2; y <= 4; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        for (int y = 3; y <= 4; y++) h.setBlock(floor.atY(y), Blocks.WATER);
        // The coldest is cold only high up.
        boolean froze = cold.shouldFreeze(h.getLevel(), h.absolutePos(floor.atY(4)), false);
        h.assertTrue(froze, "over stone it does not freeze, so nothing is shown here");
        for (String name : List.of("spring_stone", "fuel_lattice")) {
            h.setBlock(floor, BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("apoc_facility", name)).orElseThrow());
            boolean hot = CoverFeature.hot(h.getLevel(), h.absolutePos(floor.atY(4))), freezes = cold.shouldFreeze(h.getLevel(), h.absolutePos(floor.atY(4)), false);
            h.assertTrue(hot && !freezes, "the water over " + name + " freezes");
        }
        h.succeed();
    }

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

    /** No biome is of two looks or changed twice, each that has one is changed, and whatever a look names is there. (Of the seas see {@link SeaGameTests}.) */
    @GameTest(template = EMPTY)
    public static void everyBiomeIsOfOneLookAtMost(GameTestHelper h) {
        h.assertValueEqual(looks(h).keySet().size(), 13, "how many looks there are");
        Set<ResourceLocation> inner = new HashSet<>();
        looks(h).forEach(l -> l.within().forEach(w -> inner.add(w.look())));
        int dressed = 0;
        for (Holder<Biome> biome : biomes(h).holders().toList()) {
            long its = looks(h).stream().filter(l -> l.biomes().contains(biome)).count(), land = Look.lands(looks(h)).filter(l -> l.biomes().contains(biome)).count(), changed = modifiers(h).stream().filter(m -> m.wind().isPresent() && m.biomes().contains(biome)).count();
            h.assertTrue(its <= 1, biome.unwrapKey() + " is of " + its + " looks");
            h.assertValueEqual(changed, land, "how often " + biome.unwrapKey() + " is changed");
            dressed += (int) land;
        }
        h.assertTrue(dressed >= 34, "only " + dressed + " biomes have a look");
        looks(h).entrySet().forEach(e -> {
            Look look = e.getValue();
            String id = e.getKey().location().toString();
            // Plants nobody has are left out by themselves, blocks of the ground and of trees are no data without them.
            look.cover().forEach(c -> c.things().forEach(t -> h.assertTrue(BuiltInRegistries.BLOCK.containsKey(t.block()), id + " has a plant nobody knows: " + t.block())));
            h.assertTrue(look.land().map(g -> !g.top().isAir() && !g.under().isAir()).orElse(id.endsWith("_sea") || id.endsWith("fog_bank")), id + " has no ground");
            h.assertTrue(look.within().stream().allMatch(w -> looks(h).getOptional(w.look()).filter(l -> l.land().isPresent() == look.land().isPresent()).isPresent()), id + " has a sea in the land, or land in the sea");
            h.assertTrue(look.air().isPresent() && LandGameTests.class.getResource("/assets/" + look.air().get().getNamespace() + "/apoc_fx/atmosphere/" + look.air().get().getPath() + ".json") != null, id + " has no air: " + look.air());
            h.assertTrue(look.trees().stream().allMatch(s -> s.lowest() <= s.highest()), id + " has trees lower than their lowest");
            // One that lies within another has no biome of its own; any other has some.
            h.assertTrue(inner.contains(e.getKey().location()) == (look.biomes().size() == 0), id + " is in no land");
            h.assertTrue(look.pieces().size() <= 3, id + " strews " + look.pieces().size() + " sorts of things");
            look.trees().stream().flatMap(s -> s.parts().stream()).forEach(p -> {
                h.assertTrue(size(h, p.roots()).equals(new Vec3i(5, 3, 5)), id + " has a tree with other roots: " + p);
                Stream.of(p.first().stream(), p.top().stream(), Stream.of(p.trunk())).flatMap(t -> t).forEach(t -> h.assertTrue(size(h, t).equals(new Vec3i(3, 4, 3)), id + " has a tree with another trunk: " + t));
            });
            look.pieces().stream().flatMap(p -> p.templates().stream()).forEach(t -> h.assertTrue(size(h, t).getX() > 0 && Math.max(size(h, t).getX(), size(h, t).getZ()) <= 13, id + " strews what is too large or not there: " + t));
        });
        h.succeed();
    }

    private static Vec3i size(GameTestHelper h, ResourceLocation template) {
        return h.getLevel().getStructureManager().get(template).map(StructureTemplate::getSize).orElse(Vec3i.ZERO);
    }

    /** What the format has for a later batch, and nobody makes anything of yet: a look that says it is refused, and is told of what; without it the same look is read. */
    @GameTest(template = EMPTY)
    public static void whatIsNotMadeYetIsRefused(GameTestHelper h) {
        String stone = "{'Name': 'minecraft:stone'}", growth = "{'things': [{'block': 'minecraft:fern'}]%s}";
        String look = "{'biomes': 'minecraft:plains', 'ground': {'top': " + stone + ", 'under': " + stone + ", 'patches': [{'block': " + stone + ", 'patch': 5, 'chance': 1%s}], 'paths': {'block': " + stone + ", 'apart': 20, 'wide': 2%s}%s},"
                + " 'cover': [" + growth + "], 'trees': [{'shape': 'cedar', 'trunk': " + stone + ", 'every': 5, 'chance': 1, 'lowest': 3, 'highest': 4%s}]%s}";
        // Each with where in that it stands: a patch, the paths, the ground, a plant, a tree, the look.
        Map<String, Integer> later = new LinkedHashMap<>();
        later.put("'where': 'high'", 0);
        later.put("'veins': {'wide': [11, 17], 'over': 0.45, 'line': " + stone + ", 'cross': " + stone + ", 'dig': 1}", 2);
        later.put("'terraces': {'wall': " + stone + ", 'rubble': " + stone + ", 'bed': " + stone + "}", 2);
        later.put("'pools': {'every': 22, 'chance': 0.8, 'bed': " + stone + ", 'shore': " + stone + "}", 2);
        later.put("'where': 'under'", 3);
        later.put("'on': [" + growth.formatted(", 'fill': 0.2") + "]", 4);
        later.put("'heard': [{'sound': 'apoc_land:wood', 'hours': [17.5, 19], 'every': [200, 600]}]", 5);
        DataResult<Look> bare = read(h, look.formatted("", "", "", "", "", ""));
        h.assertTrue(bare.isSuccess(), "a look without any of it is not read: " + bare);
        DataResult<Look> steps = read(h, look.formatted(", 'where': 'steep'", "", "", ", 'at': 'foot'", "", ""));
        h.assertTrue(steps.isSuccess(), "what is on the steps of the land is not read: " + steps);
        DataResult<Look> old = read(h, look.formatted("", ", 'worn': 0.2, 'step': " + stone, "", "", ", 'bare': 0.5, 'room': 4", ", 'within': [{'look': 'apoc_land:cedar_grove', 'wide': 90, 'over': 0.5}], 'pieces': [{'templates': ['apoc_land:pieces/stones_grey_0'], 'every': 24, 'chance': 0.5}]"));
        h.assertTrue(old.isSuccess(), "a look with another in it, with pieces and old trees is not read: " + old);
        // The seas are of nothing but their air.
        h.assertTrue(read(h, "{'biomes': 'minecraft:ocean', 'air': 'apoc_land:grey_sea'}").isSuccess(), "a look with only its air is not read");
        h.assertTrue(read(h, "{'biomes': 'minecraft:ocean', 'cover': [" + growth.formatted("") + "]}").isError(), "something grows in a look without a ground");
        later.forEach((more, where) -> {
            Object[] in = {"", "", "", "", "", ""};
            in[where] = ", " + more;
            DataResult<Look> read = read(h, look.formatted(in));
            h.assertTrue(read.error().map(e -> e.message().contains("nothing is made of this before batch")).orElse(false), "a look with " + more + " is read as if that were made: " + read);
        });
        h.succeed();
    }

    private static DataResult<Look> read(GameTestHelper h, String json) {
        return Look.CODEC.parse(h.getLevel().registryAccess().createSerializationContext(JsonOps.INSTANCE), JsonParser.parseString(json.replace('\'', '"')));
    }

    /** The biomes are changed as the files say: weather, colours, what is heard, no animals, none of the game's bright plants, ours instead; all others are as they were but for the lava. */
    @GameTest(template = EMPTY)
    public static void theBiomesAreChanged(GameTestHelper h) {
        ResourceLocation ground = ApocLand.id("ground"), cover = ApocLand.id("cover");
        TagKey<PlacedFeature> bright = TagKey.create(Registries.PLACED_FEATURE, ApocLand.id("bright"));
        Set<ResourceLocation> heard = new HashSet<>();
        for (LandModifier m : modifiers(h)) if (m.wind().isPresent()) for (Holder<Biome> b : m.biomes()) {
            String id = b.unwrapKey().orElseThrow().location().toString();
            Biome biome = b.value();
            // The snow country is as cold as the game has it.
            LandModifier.Climate climate = m.climate().orElse(null);
            if (climate == null) h.assertTrue(biome.modifiableBiomeInfo().get().climateSettings().equals(biome.modifiableBiomeInfo().getOriginalBiomeInfo().climateSettings()) && biome.coldEnoughToSnow(new BlockPos(0, 64, 0)), id + " is no longer cold");
            else h.assertTrue(biome.getBaseTemperature() == climate.temperature() && biome.hasPrecipitation() == climate.rain() && biome.getModifiedClimateSettings().downfall() == climate.downfall(), id + " has another weather");
            h.assertValueEqual(biome.getModifiedSpecialEffects().getGrassColorOverride().orElse(-1), m.colours().get("grass"), "the grass of " + id);
            h.assertValueEqual(biome.getModifiedSpecialEffects().getFoliageColorOverride().orElse(-1), m.colours().get("foliage"), "the leaves of " + id);
            h.assertTrue(biome.getModifiedSpecialEffects().getFogColor() == m.colours().get("fog") && biome.getModifiedSpecialEffects().getSkyColor() == m.colours().get("sky")
                    && biome.getModifiedSpecialEffects().getWaterColor() == m.colours().get("water"), id + " has another sky, fog or water");
            h.assertTrue(biome.getModifiedSpecialEffects().getAmbientLoopSoundEvent().equals(m.wind()) && biome.getModifiedSpecialEffects().getAmbientAdditionsSettings().equals(m.sound()), id + " sounds otherwise");
            heard.add(m.wind().get().value().getLocation());
            m.sound().ifPresent(s -> heard.add(s.getSoundEvent().value().getLocation()));
            h.assertTrue(biome.getMobSettings().getMobs(MobCategory.CREATURE).isEmpty(), "animals in " + id);
            h.assertTrue(biome.getGenerationSettings().features().stream().flatMap(HolderSet::stream).noneMatch(f -> f.is(bright)), "bright plants in " + id);
            h.assertTrue(biome.getGenerationSettings().features().get(GenerationStep.Decoration.LOCAL_MODIFICATIONS.ordinal()).stream().anyMatch(f -> f.is(ground))
                    && biome.getGenerationSettings().features().get(GenerationStep.Decoration.VEGETAL_DECORATION.ordinal()).stream().anyMatch(f -> f.is(cover)), id + " has no ground or cover of ours");
        }
        everySoundIsThere(h, heard);
        // The frozen seas are the snow country's in this too: no polar bears, of which a sea of nothing but ice would have ten times what the game has.
        for (ResourceKey<Biome> key : List.of(Biomes.FROZEN_OCEAN, Biomes.DEEP_FROZEN_OCEAN, Biomes.FROZEN_RIVER)) {
            h.assertTrue(biomes(h).getHolderOrThrow(key).value().getMobSettings().getMobs(MobCategory.CREATURE).isEmpty(), "animals in " + key.location());
        }
        for (ResourceKey<Biome> key : List.of(Biomes.RIVER, Biomes.BEACH, Biomes.STONY_SHORE)) {
            ModifiableBiomeInfo info = biomes(h).getOrThrow(key).modifiableBiomeInfo();
            ModifiableBiomeInfo.BiomeInfo.Builder was = ModifiableBiomeInfo.BiomeInfo.Builder.copyOf(info.getOriginalBiomeInfo());
            was.getGenerationSettings().getFeatures(GenerationStep.Decoration.LAKES).removeIf(f -> f.is(MiscOverworldPlacements.LAKE_LAVA_SURFACE));
            h.assertTrue(same(info.get(), was.build()), key.location() + " is changed");
        }
        h.succeed();
    }

    /** No pool of lava lies open on the land, on none of it; those deep in the rock are still there. */
    @GameTest(template = EMPTY)
    public static void noLavaLiesOpen(GameTestHelper h) {
        int deep = 0;
        for (Holder<Biome> b : biomes(h).getOrCreateTag(BiomeTags.IS_OVERWORLD)) {
            List<Holder<PlacedFeature>> lakes = b.value().getGenerationSettings().features().get(GenerationStep.Decoration.LAKES.ordinal()).stream().toList();
            h.assertTrue(lakes.stream().noneMatch(f -> f.is(MiscOverworldPlacements.LAKE_LAVA_SURFACE)), "lava lies open in " + b.unwrapKey().orElseThrow().location());
            if (lakes.stream().anyMatch(f -> f.is(MiscOverworldPlacements.LAKE_LAVA_UNDERGROUND))) deep++;
        }
        h.assertTrue(deep > 50, "only " + deep + " biomes have lava in the rock");
        h.succeed();
    }

    /** Each of these sounds is listed, and so is each file it is of. */
    private static void everySoundIsThere(GameTestHelper h, Set<ResourceLocation> heard) {
        JsonObject listed;
        try (Reader in = new InputStreamReader(LandGameTests.class.getResourceAsStream("/assets/apoc_land/sounds.json"), StandardCharsets.UTF_8)) {
            listed = JsonParser.parseReader(in).getAsJsonObject();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        for (ResourceLocation sound : heard) {
            h.assertTrue(sound.getNamespace().equals(ApocLand.MODID) && listed.has(sound.getPath()), "nobody knows how " + sound + " sounds");
            listed.getAsJsonObject(sound.getPath()).getAsJsonArray("sounds").forEach(s -> {
                String file = s.getAsJsonObject().get("name").getAsString().replace(ApocLand.MODID + ":", "/assets/" + ApocLand.MODID + "/sounds/") + ".ogg";
                h.assertTrue(LandGameTests.class.getResource(file) != null, sound + " is of a file that is not there: " + file);
            });
        }
    }

    /**
     * The game makes no chunk where two biomes have two features of one step in different orders. What is added comes in the
     * order of the files' names, ours and other mods' mixed: so all biomes get ours from one and the same file, or somebody's
     * would be before them in one biome and after them in the next. (With apoc-city there: its own test, run with -PcityLand.)
     */
    @GameTest(template = EMPTY)
    public static void oneFileAddsAllThatIsAdded(GameTestHelper h) {
        List<LandModifier> adding = modifiers(h).stream().filter(m -> !m.add().isEmpty()).toList();
        h.assertValueEqual(adding.size(), 1, "how many files add something to the biomes");
        List<Holder<Biome>> dressed = Look.lands(looks(h)).flatMap(l -> l.biomes().stream()).toList();
        h.assertTrue(adding.getFirst().biomes().size() == dressed.size() && dressed.stream().allMatch(adding.getFirst().biomes()::contains), "it is not for all that are land with a look");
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
            h.assertTrue(same(biome.build(), was), "switched off, plains are changed");
            Holder<Biome> frozen = biomes(h).getHolderOrThrow(Biomes.DEEP_FROZEN_OCEAN);
            ModifiableBiomeInfo.BiomeInfo sea = frozen.value().modifiableBiomeInfo().getOriginalBiomeInfo();
            ModifiableBiomeInfo.BiomeInfo.Builder ice = ModifiableBiomeInfo.BiomeInfo.Builder.copyOf(sea);
            for (BiomeModifier.Phase phase : BiomeModifier.Phase.values()) modifiers(h).forEach(m -> m.modify(frozen, phase, ice));
            h.assertTrue(same(ice.build(), sea) && ice.build().effects().getWaterColor() == sea.effects().getWaterColor(), "switched off, the sea freezes over");
            ModifiableStructureInfo.StructureInfo.Builder structure = ModifiableStructureInfo.StructureInfo.Builder.copyOf(village.value().modifiableStructureInfo().getOriginalStructureInfo());
            for (StructureModifier.Phase phase : StructureModifier.Phase.values()) nowhere(h).forEach(m -> m.modify(village, phase, structure));
            h.assertTrue(structure.getStructureSettings().getBiomes().size() > 0, "switched off, there are no villages");
        } finally {
            LandConfig.LAND.set(true);
        }
        h.succeed();
    }

    /** In all that is changed in any, but for the water. */
    static boolean same(ModifiableBiomeInfo.BiomeInfo a, ModifiableBiomeInfo.BiomeInfo b) {
        return a.climateSettings().equals(b.climateSettings()) && a.effects().getSkyColor() == b.effects().getSkyColor() && a.effects().getFogColor() == b.effects().getFogColor()
                && a.effects().getGrassColorOverride().equals(b.effects().getGrassColorOverride()) && a.effects().getFoliageColorOverride().equals(b.effects().getFoliageColorOverride())
                && a.effects().getAmbientLoopSoundEvent().equals(b.effects().getAmbientLoopSoundEvent()) && a.effects().getAmbientAdditionsSettings().equals(b.effects().getAmbientAdditionsSettings())
                && a.mobSpawnSettings().getMobs(MobCategory.CREATURE).unwrap().equals(b.mobSpawnSettings().getMobs(MobCategory.CREATURE).unwrap()) && features(a).equals(features(b));
    }

    /** By step; that there is one more at the end with nothing in it is no difference. */
    private static List<List<Holder<PlacedFeature>>> features(ModifiableBiomeInfo.BiomeInfo of) {
        List<List<Holder<PlacedFeature>>> steps = new ArrayList<>(of.generationSettings().features().stream().map(s -> s.stream().toList()).toList());
        while (!steps.isEmpty() && steps.getLast().isEmpty()) steps.removeLast();
        return steps;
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

    /** By day nobody cools down for the land alone, whatever its look but in the snow, up to twice as high over the sea as its hills are. */
    @GameTest(template = EMPTY)
    public static void noLandIsColdByDay(GameTestHelper h) {
        int high = 160;
        Map<Holder<Biome>, String> cold = new HashMap<>();
        for (LandModifier m : modifiers(h)) if (m.climate().isPresent() && m.wind().isPresent()) for (Holder<Biome> b : m.biomes()) {
            float t = b.value().getBaseTemperature() - (high - 80 + 8) * 0.05f / 40, felt = SCALE * t + OFFSET;
            if (felt < COMFORT) cold.put(b, b.unwrapKey().orElseThrow().location() + " at y " + high + ": " + felt);
        }
        h.assertTrue(cold.isEmpty(), "cold by day: " + cold.values());
        h.succeed();
    }
}

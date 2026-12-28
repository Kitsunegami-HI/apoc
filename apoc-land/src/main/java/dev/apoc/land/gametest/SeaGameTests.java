package dev.apoc.land.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.land.ApocLand;
import dev.apoc.land.look.LandAir;
import dev.apoc.land.look.LandModifier;
import dev.apoc.land.look.Look;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.placement.MiscOverworldPlacements;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.world.ModifiableBiomeInfo;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.slf4j.Logger;

/** The seas: they are the game's own but for their sky, their water, and the ice that lies over the two frozen ones from end to end. */
@GameTestHolder(ApocLand.MODID)
@PrefixGameTestTemplate(false)
public final class SeaGameTests {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String EMPTY = "gametest/empty";
    private static final List<ResourceKey<Biome>> FROZEN = List.of(Biomes.FROZEN_OCEAN, Biomes.DEEP_FROZEN_OCEAN);
    /** The highest block of the sea. */
    private static final int TOP = 62;

    private SeaGameTests() {}

    /** Each of the game's nine oceans is of one of the two seas, and has another sky, fog and water, the frozen ones another weather and no polar bears. What the world makes there and what else lives in it is the game's, but for the lava. */
    @GameTest(template = EMPTY)
    public static void theSeasAreTheGamesButForTheirSky(GameTestHelper h) {
        Registry<Biome> biomes = h.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
        List<LandModifier> modifiers = h.getLevel().registryAccess().registryOrThrow(NeoForgeRegistries.Keys.BIOME_MODIFIERS).stream().filter(LandModifier.class::isInstance).map(LandModifier.class::cast).toList();
        Look open = look(h, "grey_sea"), ice = look(h, "ice_sea");
        int seas = 0;
        for (Holder<Biome> sea : biomes.getOrCreateTag(BiomeTags.IS_OCEAN)) {
            seas++;
            String id = sea.unwrapKey().orElseThrow().location().toString();
            boolean frozen = FROZEN.stream().anyMatch(sea::is);
            h.assertTrue((frozen ? ice : open).biomes().contains(sea) && !(frozen ? open : ice).biomes().contains(sea), id + " is of another sea");
            List<LandModifier> its = modifiers.stream().filter(m -> !m.colours().isEmpty() && m.biomes().contains(sea)).toList();
            h.assertTrue(its.size() == 1, id + " is coloured " + its.size() + " times");
            ModifiableBiomeInfo info = sea.value().modifiableBiomeInfo();
            ModifiableBiomeInfo.BiomeInfo is = info.get();
            Map<String, Integer> colours = its.getFirst().colours();
            h.assertTrue(is.effects().getSkyColor() == colours.get("sky") && is.effects().getFogColor() == colours.get("fog") && is.effects().getWaterColor() == colours.get("water") && is.effects().getWaterFogColor() == colours.get("water_fog"), id + " has another sky, fog or water");
            ModifiableBiomeInfo.BiomeInfo.Builder was = ModifiableBiomeInfo.BiomeInfo.Builder.copyOf(info.getOriginalBiomeInfo());
            was.getGenerationSettings().getFeatures(GenerationStep.Decoration.LAKES).removeIf(f -> f.is(MiscOverworldPlacements.LAKE_LAVA_SURFACE));
            was.getSpecialEffects().skyColor(colours.get("sky")).fogColor(colours.get("fog"));
            if (frozen) {
                was.getClimateSettings().setTemperature(0);
                was.getClimateSettings().setTemperatureModifier(Biome.TemperatureModifier.NONE);
                was.getMobSpawnSettings().getSpawner(MobCategory.CREATURE).clear();
            }
            ModifiableBiomeInfo.BiomeInfo wanted = was.build();
            h.assertTrue(LandGameTests.same(is, wanted), id + " is changed in something else");
            for (MobCategory sort : MobCategory.values()) h.assertTrue(is.mobSpawnSettings().getMobs(sort).unwrap().equals(wanted.mobSpawnSettings().getMobs(sort).unwrap()), id + " has other creatures of the sort " + sort);
        }
        h.assertValueEqual(seas, 9, "how many oceans there are");
        h.succeed();
    }

    /** The frozen seas are as cold where the game has its warm patches, and the deep one as the shallow: it snows, never rains, and feels like the snow country, by apoc-medical's 30 times that less 6 degrees. */
    @GameTest(template = EMPTY)
    public static void theFrozenSeasAreColdAllOver(GameTestHelper h) {
        Registry<Biome> biomes = h.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
        List<BlockPos> warm = IntStream.range(0, 4000).mapToObj(i -> new BlockPos(i % 64 * 40, TOP, i / 64 * 40)).filter(p -> Biome.TemperatureModifier.FROZEN.modifyTemperature(p, 0) > 0.15f).toList();
        h.assertTrue(warm.size() > 1000, "only " + warm.size() + " of 4000 places are warm in the game's own sea");
        for (ResourceKey<Biome> sea : FROZEN) for (BlockPos p : warm) {
            Biome biome = biomes.getOrThrow(sea);
            h.assertTrue(biome.coldEnoughToSnow(p) && biome.getPrecipitationAt(p) == Biome.Precipitation.SNOW, sea.location() + " is warm at " + p.toShortString());
            float felt = 30 * biome.getModifiedClimateSettings().temperatureModifier().modifyTemperature(p, biome.getBaseTemperature()) - 6;
            h.assertTrue(felt == -6, sea.location() + " feels like " + felt + " degrees at " + p.toShortString());
        }
        h.succeed();
    }

    /** A hole broken into the ice closes from its edge in, as the game's own does. By a lamp it stays open, and the ice there melts. */
    @GameTest(template = EMPTY)
    public static void aHoleFreezesOverFromItsEdge(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
            h.setBlock(new BlockPos(x, 2, z), x == 0 || x == 4 || z == 0 || z == 4 ? Blocks.ICE : Blocks.WATER);
        }
        BlockPos edge = h.absolutePos(new BlockPos(1, 2, 2)), middle = h.absolutePos(new BlockPos(2, 2, 2)), ice = h.absolutePos(new BlockPos(0, 2, 2));
        List<Biome> seas = FROZEN.stream().map(level.registryAccess().registryOrThrow(Registries.BIOME)::getOrThrow).toList();
        for (Biome sea : seas) {
            h.assertTrue(sea.shouldFreeze(level, edge), "at its edge the hole stays open");
            h.assertFalse(sea.shouldFreeze(level, middle), "it freezes over in its middle, with open water all round");
        }
        h.setBlock(new BlockPos(0, 3, 2), Blocks.LANTERN);
        h.succeedWhen(() -> {
            h.assertTrue(level.getBrightness(LightLayer.BLOCK, edge) >= 10, "the lamp does not light the hole yet");
            for (Biome sea : seas) h.assertFalse(sea.shouldFreeze(level, edge), "by a lamp it freezes over");
            level.getBlockState(ice).randomTick(level, ice, level.random);
            h.assertTrue(level.getBlockState(ice).is(Blocks.WATER), "by a lamp the ice does not melt");
        });
    }

    /**
     * Both frozen seas as they are made: one block of ice wherever there is sky over the water for a hundred blocks, so that one walks from end to end; and right under it water to swim in, not a block of it
     * darker than as deep in the open sea. Only by an iceberg there may be a small pool: the game carves one into the next chunk after that is frozen. It freezes over like any hole. (What a wreck
     * holds of water that lies so high never does: it is a block of the wreck's.)
     */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void theFrozenSeasAreOneSheet(GameTestHelper h) {
        ServerLevel level = TestLand.level(h.getLevel().getServer(), TestLand.ONE);
        List<Integer> open = light(level, made(level, b -> b.is(BiomeTags.IS_OCEAN) && FROZEN.stream().noneMatch(b::is)), s -> s.is(Blocks.WATER));
        List<String> wrong = new ArrayList<>();
        for (ResourceKey<Biome> sea : FROZEN) {
            ChunkPos middle = made(level, b -> b.is(sea));
            int ice = 0, berg = 0;
            List<BlockPos> holes = new ArrayList<>(), thick = new ArrayList<>();
            for (BlockPos p : BlockPos.betweenClosed(new ChunkPos(middle.x - 3, middle.z - 3).getBlockAt(0, TOP, 0), new ChunkPos(middle.x + 3, middle.z + 3).getBlockAt(15, TOP, 15))) {
                BlockState top = level.getBlockState(p);
                if (level.getHeight(Heightmap.Types.MOTION_BLOCKING, p.getX(), p.getZ()) - 1 != TOP) {
                    berg++;
                    continue;
                }
                if (top.is(Blocks.WATER)) {
                    holes.add(p.immutable());
                    if (!level.getBiome(p.above()).value().shouldFreeze(level, p, false)) wrong.add(sea.location() + " stays open at " + p.toShortString() + ": " + top);
                }
                if (!top.is(Blocks.ICE)) continue;
                ice++;
                if (level.getBlockState(p.below()).is(Blocks.ICE)) thick.add(p.immutable());
            }
            List<Integer> light = light(level, middle, s -> s.is(Blocks.ICE));
            LOG.info("{} at chunk {}: {} columns of ice, {} of icebergs, {} open; the light of the sky from the ice down {}, in the open sea {}", sea.location().getPath(), middle, ice, berg, holes.size(), light, open);
            if (ice < 4000) wrong.add(sea.location() + " has only " + ice + " columns of ice");
            if (holes.size() * 200 > ice) wrong.add(sea.location() + " is open at " + few(holes));
            if (!thick.isEmpty()) wrong.add(sea.location() + " has more than one block of ice at " + few(thick));
            int deep = Math.min(light.size(), open.size());
            if (deep < 8 || !light.subList(0, deep).equals(open.subList(0, deep))) wrong.add("under the ice of " + sea.location() + " the light is " + light + ", in the open sea " + open);
        }
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /** Somewhere in such a sea, with the chunks round it. */
    private static ChunkPos made(ServerLevel level, Predicate<Holder<Biome>> sea) {
        ChunkPos middle = TestLand.nearest(level, sea, 64).orElseThrow();
        ChunkPos.rangeClosed(middle, 4).forEach(c -> level.getChunk(c.x, c.z));
        return middle;
    }

    /** The light of the sky from the top of the sea down to its bed, where that is deepest and everything on it for fifteen blocks round is {@code flat}: nothing takes light from it at a side. */
    private static List<Integer> light(ServerLevel level, ChunkPos middle, Predicate<BlockState> flat) {
        List<Integer> best = List.of();
        for (BlockPos p : BlockPos.betweenClosed(new ChunkPos(middle.x - 2, middle.z - 2).getBlockAt(0, TOP, 0), new ChunkPos(middle.x + 2, middle.z + 2).getBlockAt(15, TOP, 15))) {
            if (p.getX() % 4 != 0 || p.getZ() % 4 != 0 || BlockPos.betweenClosedStream(p.offset(-15, 0, -15), p.offset(15, 0, 15)).anyMatch(q -> level.getHeight(Heightmap.Types.MOTION_BLOCKING, q.getX(), q.getZ()) - 1 != TOP || !flat.test(level.getBlockState(q)))) continue;
            List<Integer> its = new ArrayList<>(List.of(level.getBrightness(LightLayer.SKY, p)));
            // Kelp and grass are in the water as well.
            for (BlockPos at = p.below(); level.getFluidState(at).is(FluidTags.WATER); at = at.below()) its.add(level.getBrightness(LightLayer.SKY, at));
            if (its.size() > best.size()) best = its;
        }
        return best;
    }

    /** In the middle of each sea there is its own air and no other, and none of the land's ground; a bank of fog lies in the open one, all of it from its middle on, and out of it less and less. */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void eachSeaHasItsOwnAir(GameTestHelper h) {
        ServerLevel level = TestLand.level(h.getLevel().getServer(), TestLand.ONE);
        for (String name : List.of("grey_sea", "ice_sea")) {
            BlockPos at = TestLand.whole(level, name, 64).orElseThrow().getMiddleBlockPosition(TOP + 1);
            Map<ResourceLocation, Float> airs = LandAir.airs(level, at);
            h.assertTrue(airs.keySet().equals(Set.of(ApocLand.id(name))) && Math.abs(airs.get(ApocLand.id(name)) - 1) < 0.01f, "in the middle of " + name + " the air is " + airs);
            h.assertTrue(new Look.Here(level).at(at.getX(), at.getY(), at.getZ()) == null, "in the middle of " + name + " there is ground of the land's");
        }
        ResourceLocation fog = ApocLand.id("fog_bank"), sea = ApocLand.id("grey_sea");
        BlockPos from = TestLand.middle(level, "fog_bank", 24).getMiddleBlockPosition(TOP + 1);
        List<Float> out = new ArrayList<>();
        for (int x = 0; x < 600 && (out.isEmpty() || out.getLast() > 0); x += 4) {
            Map<ResourceLocation, Float> airs = LandAir.airs(level, from.east(x));
            float its = airs.getOrDefault(fog, 0f), both = its + airs.getOrDefault(sea, 0f);
            h.assertTrue(both < 1.01f && (its == 0 || its > 0.01f), "on the way out of the fog the air is " + airs);
            out.add(its);
        }
        h.assertTrue(out.getFirst() > 0.95f && out.getLast() == 0 && out.stream().distinct().count() > 4, "on the way out of the fog there is so much of it: " + out);
        h.succeed();
    }

    /** From one block in ten to one in six of the open sea lies in fog. */
    @GameTest(template = EMPTY)
    public static void fogLiesOnSomeOfTheSea(GameTestHelper h) {
        Registry<Look> looks = h.getLevel().registryAccess().registryOrThrow(Look.KEY);
        Look sea = look(h, "grey_sea"), fog = look(h, "fog_bank");
        int in = 0, all = 0;
        for (int x = -20000; x < 20000; x += 90) for (int z = -20000; z < 20000; z += 90) {
            all++;
            if (sea.in(looks, 42, x, z) == fog) in++;
        }
        double share = (double) in / all;
        LOG.info("Of the open sea {} lies in fog", share);
        h.assertTrue(share > 0.1 && share < 1 / 6.0, "of the open sea " + share + " lies in fog");
        h.succeed();
    }

    private static Look look(GameTestHelper h, String name) {
        return h.getLevel().registryAccess().registryOrThrow(Look.KEY).getOptional(ApocLand.id(name)).orElseThrow();
    }

    private static List<String> few(List<BlockPos> at) {
        return Stream.concat(at.stream().limit(6).map(Vec3i::toShortString), Stream.of("in all " + at.size())).toList();
    }
}

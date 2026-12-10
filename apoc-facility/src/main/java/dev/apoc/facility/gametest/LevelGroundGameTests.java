package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.worldgen.LevelGroundStructure;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Where buildings are put ({@link LevelGroundStructure}), on the land of the ordinary world, though none is built. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class LevelGroundGameTests {
    private LevelGroundGameTests() {}

    /** A strongpoint, the widest, is put on dry ground that hardly slopes, or nowhere: both happen. */
    @GameTest(template = "gametest/empty", batch = "sites", timeoutTicks = 400)
    public static void buildingsStandOnLevelGround(GameTestHelper h) {
        RegistryAccess registries = h.getLevel().registryAccess();
        ChunkGenerator land = registries.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().overworld().orElseThrow().generator();
        Structure structure = registries.registryOrThrow(Registries.STRUCTURE).get(ApocFacility.id("strongpoint"));
        h.assertTrue(structure instanceof LevelGroundStructure, "a strongpoint does not look for level ground");
        LevelHeightAccessor heights = LevelHeightAccessor.create(-64, 384);
        RandomState random = RandomState.create(((NoiseBasedChunkGenerator) land).generatorSettings().value(), registries.lookupOrThrow(Registries.NOISE), 7);
        int stand = 0, none = 0;
        for (int x = -30; x <= 30; x += 20) {
            for (int z = -30; z <= 30; z += 20) {
                StructureStart start = structure.generate(registries, land, land.getBiomeSource(), random, h.getLevel().getStructureManager(), 7, new ChunkPos(x, z), 0,
                        heights, biome -> true);
                if (!start.isValid()) {
                    none++;
                    continue;
                }
                stand++;
                BoundingBox box = start.getPieces().getFirst().getBoundingBox();
                h.assertTrue(Math.abs(box.minX() - x * 16) <= 64 && Math.abs(box.minZ() - z * 16) <= 64, "it went too far off: " + box);
                int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
                for (int bx : new int[] {box.minX(), box.maxX()}) {
                    for (int bz : new int[] {box.minZ(), box.maxZ()}) {
                        int top = land.getBaseHeight(bx, bz, Heightmap.Types.WORLD_SURFACE_WG, heights, random);
                        low = Math.min(low, top);
                        high = Math.max(high, top);
                        h.assertTrue(land.getBaseHeight(bx, bz, Heightmap.Types.OCEAN_FLOOR_WG, heights, random) == top, "it stands in water: " + box);
                    }
                }
                h.assertTrue(high - low <= 9, "the ground under it goes from " + low + " to " + high + ": " + box);
            }
        }
        h.assertTrue(stand > 0 && none > 0, stand + " stand, and there is no place for " + none);
        h.succeed();
    }
}

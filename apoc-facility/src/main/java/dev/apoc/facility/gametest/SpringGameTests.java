package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.land.LandBlocks;
import dev.apoc.facility.spring.SpringStoneBlock;
import dev.apoc.facility.spring.Springs;
import dev.apoc.lib.event.ClimateEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Hot springs ({@link Springs}): which water is hot, and whom it warms. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class SpringGameTests {
    private static final String EMPTY = "gametest/empty", BATCH = "springs";

    private SpringGameTests() {}

    /** A shaft of glass at (2, 2) with so much water in it on {@code floor}, and nothing over it. */
    private static void shaft(GameTestHelper h, Block floor, int high) {
        for (int y = 1; y <= 13; y++) for (int x = 1; x <= 3; x++) for (int z = 1; z <= 3; z++)
            h.setBlock(new BlockPos(x, y, z), x == 2 && z == 2 ? y == 1 ? floor : y <= 1 + high ? Blocks.WATER : Blocks.AIR : Blocks.GLASS);
    }

    private static boolean hot(GameTestHelper h, int y) {
        return SpringStoneBlock.hot(h.getLevel(), h.absolutePos(new BlockPos(2, y, 2)));
    }

    /** Eight blocks of water over a spring stone are hot, the ninth is not; nor is any that something lies under, nor over another floor. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void theWaterOverASpringIsHot(GameTestHelper h) {
        shaft(h, LandBlocks.SPRING_STONE.get(), 10);
        for (int y = 2; y <= 11; y++) h.assertTrue(hot(h, y) == (y <= 1 + SpringStoneBlock.HIGH), "the water " + (y - 1) + " over it is " + (hot(h, y) ? "" : "not ") + "hot");
        h.assertTrue(!hot(h, 12) && SpringStoneBlock.surface(h.getLevel(), h.absolutePos(new BlockPos(2, 1, 2))) == null, "deep water steams, or air is hot");
        shaft(h, LandBlocks.SPRING_STONE.get(), 3);
        h.assertValueEqual(SpringStoneBlock.surface(h.getLevel(), h.absolutePos(new BlockPos(2, 1, 2))), h.absolutePos(new BlockPos(2, 5, 2)), "where it steams");
        h.setBlock(new BlockPos(2, 3, 2), Blocks.STONE);
        h.assertTrue(hot(h, 2) && !hot(h, 4), "a stone in it keeps nothing off");
        h.setBlock(new BlockPos(2, 3, 2), Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.WATERLOGGED, true));
        h.assertTrue(hot(h, 4), "a slab in the water is no water");
        shaft(h, Blocks.STONE, 3);
        h.assertTrue(!hot(h, 2) && !hot(h, 4), "water on stone is hot");
        shaft(h, LandBlocks.SPRING_STONE.get(), 0);
        h.assertTrue(SpringStoneBlock.surface(h.getLevel(), h.absolutePos(new BlockPos(2, 1, 2))) == null, "a dry one steams");
        h.succeed();
    }

    /** Who is in it feels so much warmer; who stands beside it, or in cold water, does not. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void whoIsInItIsWarm(GameTestHelper h) {
        shaft(h, LandBlocks.SPRING_STONE.get(), 2);
        LivingEntity pig = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 2));
        h.runAfterDelay(5, () -> {
            h.assertTrue(pig.isInWater() && Springs.soaks(pig), "it is not in the water");
            float warm = NeoForge.EVENT_BUS.post(new ClimateEvent(pig, pig.blockPosition())).terms().stream().filter(t -> t.id().equals(Springs.HOT_WATER)).findFirst().orElseThrow().celsius();
            h.assertTrue(warm == FacilityConfig.springWarmth() && warm >= 40, "it feels " + warm + " warmer");
            shaft(h, Blocks.STONE, 2);
            h.assertTrue(!Springs.soaks(pig), "cold water warms it");
            shaft(h, LandBlocks.SPRING_STONE.get(), 0);
            pig.teleportTo(h.absoluteVec(new Vec3(2.5, 2, 2.5)).x, h.absoluteVec(new Vec3(2.5, 2, 2.5)).y, h.absoluteVec(new Vec3(2.5, 2, 2.5)).z);
        });
        h.runAfterDelay(12, () -> {
            h.assertTrue(!Springs.soaks(pig) && NeoForge.EVENT_BUS.post(new ClimateEvent(pig, pig.blockPosition())).terms().stream().noneMatch(t -> t.id().equals(Springs.HOT_WATER)), "without water it warms");
            h.succeed();
        });
    }
}

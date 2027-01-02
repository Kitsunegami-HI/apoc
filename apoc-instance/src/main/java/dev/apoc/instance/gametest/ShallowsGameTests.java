package dev.apoc.instance.gametest;

import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.world.Shallows;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.pathfinder.Path;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The {@link Shallows}: water to whoever looks at it, ground to whoever walks there. */
@GameTestHolder(ApocInstance.MODID)
@PrefixGameTestTemplate(false)
public final class ShallowsGameTests {
    private static final String WATER = "gametest/shallows";

    private ShallowsGameTests() {}

    /** A shader pack is told of water, drawn up to the top of its block; nothing is in it, and no spring or bucket comes of it. */
    @GameTest(template = WATER)
    public static void toTheEyeItIsWaterAndToTheFeetThereIsNone(GameTestHelper h) {
        BlockPos at = h.absolutePos(new BlockPos(1, 1, 1));
        FluidState fluid = h.getLevel().getFluidState(at);
        h.assertTrue(!fluid.isEmpty() && fluid.getOwnHeight() == 1 && fluid.createLegacyBlock().is(Blocks.WATER), "what is drawn is " + fluid.createLegacyBlock() + ", so high: " + fluid.getOwnHeight());
        h.assertTrue(fluid.getHeight(h.getLevel(), at) == 0 && !fluid.is(FluidTags.WATER), "something can be in it");
        BlockState bed = h.getLevel().getBlockState(at);
        h.assertTrue(bed.isFaceSturdy(h.getLevel(), at, net.minecraft.core.Direction.UP), "nothing can stand on it");
        Zombie one = h.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(1, 3, 1));
        ItemEntity thing = h.spawnItem(Items.APPLE, 2, 3, 2);
        h.runAfterDelay(30, () -> {
            double floor = at.getY() + 14 / 16.0;
            h.assertTrue(one.onGround() && Math.abs(one.getY() - floor) < 1e-3 && !one.isInWater() && !one.isInFluidType(), "it stands at " + one.getY() + ", in water: " + one.isInWater());
            h.assertTrue(Math.abs(thing.getY() - floor) < 1e-3 && !thing.isInWater(), "what was dropped lies at " + thing.getY());
            h.succeed();
        });
    }

    /** A mob finds its way through them and up onto a whole block, a platform's edge, and goes it. */
    @GameTest(template = WATER, timeoutTicks = 200)
    public static void theyGoThroughItAndUpOntoAPlatform(GameTestHelper h) {
        BlockPos up = new BlockPos(4, 3, 1);
        Zombie one = h.spawn(EntityType.ZOMBIE, new BlockPos(0, 2, 1));
        one.goalSelector.removeAllGoals(goal -> true);
        one.targetSelector.removeAllGoals(goal -> true);
        h.runAfterDelay(10, () -> {
            Path path = one.getNavigation().createPath(h.absolutePos(up), 0);
            h.assertTrue(path != null && path.canReach(), "no way up: " + path);
            one.getNavigation().moveTo(path, 1);
        });
        h.succeedWhen(() -> h.assertTrue(one.getY() >= h.absolutePos(up).getY() && one.onGround(), "it is at " + one.position()));
    }
}

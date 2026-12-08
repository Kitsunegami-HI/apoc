package dev.apoc.fx.gametest;

import dev.apoc.fx.ApocFx;
import dev.apoc.fx.CameraShots;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Server-side checks of apoc-fx. Run with {@code ./gradlew :apoc-fx:runGameTestServer}. */
@GameTestHolder(ApocFx.MODID)
@PrefixGameTestTemplate(false)
public final class FxGameTests {
    private static final String EMPTY = "gametest/empty";

    /** A camera spot found with reach stops just short of the first block, not inside it. */
    @GameTest(template = EMPTY)
    public static void reachStopsBeforeBlocks(GameTestHelper h) {
        h.setBlock(new BlockPos(2, 1, 1), Blocks.STONE);
        Vec3 from = h.absoluteVec(new Vec3(0.5, 1.5, 1.5));
        Vec3 to = h.absoluteVec(new Vec3(2.9, 1.5, 1.5));
        Vec3 spot = CameraShots.reach(h.getLevel(), from, to);
        Vec3 wall = h.absoluteVec(new Vec3(2, 1.5, 1.5));
        h.assertTrue(spot.x < wall.x, "the spot " + spot + " is inside or past the wall at x=" + wall.x);
        h.assertTrue(spot.x > wall.x - 0.6, "the spot " + spot + " stops too far before the wall at x=" + wall.x);
        h.assertTrue(h.getLevel().getBlockState(BlockPos.containing(spot)).isAir(), "the spot is in a block");

        Vec3 open = CameraShots.reach(h.getLevel(), from, h.absoluteVec(new Vec3(0.5, 2.5, 0.5)));
        h.assertTrue(open.equals(h.absoluteVec(new Vec3(0.5, 2.5, 0.5))), "with nothing in the way the spot should be the target");
        h.succeed();
    }

    /** A spot above an entity comes down under a ceiling. */
    @GameTest(template = EMPTY)
    public static void aboveStaysUnderCeilings(GameTestHelper h) {
        ArmorStand stand = h.spawn(EntityType.ARMOR_STAND, new Vec3(1.5, 0, 1.5));
        h.setBlock(new BlockPos(1, 2, 1), Blocks.STONE);
        Vec3 spot = CameraShots.above(stand, 10);
        double ceiling = h.absolutePos(new BlockPos(1, 2, 1)).getY();
        h.assertTrue(spot.y < ceiling, "the spot " + spot + " went through the ceiling at y=" + ceiling);
        h.succeed();
    }
}

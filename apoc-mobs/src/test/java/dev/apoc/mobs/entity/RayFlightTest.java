package dev.apoc.mobs.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class RayFlightTest {
    @Test
    void eachRayBuildsUpFromItsOwnFirstTrip() {
        for (boolean pair : new boolean[] {false, true}) {
            int[] loads = {pair ? 2 : 1, 3, 5, 8, 8};
            for (int i = 0; i < loads.length; i++) assertEquals(loads[i], RayFlight.loadSize(i, pair));
        }
    }

    @Test
    void turnsWideThenComesToRestOverTheMark() {
        Vec3 at = Vec3.ZERO, mark = new Vec3(0, 0, -18);
        float yaw = 0;
        for (int i = 0; i < 300; i++) {
            RayFlight.Step step = RayFlight.steer(at, yaw, mark, false);
            assertTrue(Math.abs(Mth.degreesDifference(yaw, step.yaw())) <= 4.001);
            assertTrue(step.motion().length() <= 0.351);
            at = at.add(step.motion());
            yaw = step.yaw();
            if (i == 10) assertTrue(at.z > 3);
        }
        assertEquals(0, at.distanceTo(mark), 0.01);
    }

    @Test
    void fliesSlowerWithOneInItsHands() {
        Vec3 ahead = new Vec3(0, 0, 32);
        assertEquals(0.35, RayFlight.steer(Vec3.ZERO, 0, ahead, false).motion().length(), 0.001);
        assertEquals(0.27, RayFlight.steer(Vec3.ZERO, 0, ahead, true).motion().length(), 0.001);
    }

    @Test
    void takesTheNearestColumnEvenIfItIsARoof() {
        BlockPos player = new BlockPos(18, 3, -27);
        var roof = RayFlight.drop(player, 0, (x, z) -> x == 18 && z == -27 ? 9 : 3, d -> true);
        assertEquals(Vec3.atBottomCenterOf(player.above(6)), roof.ground());
        var yard = RayFlight.drop(player, 0, (x, z) -> x == 20 && z == -26 || x == 15 ? 3 : Double.NaN, d -> true);
        assertEquals(Vec3.atBottomCenterOf(player.offset(2, 0, 1)), yard.ground());
    }

    @Test
    void looksTenBlocksInACircle() {
        var edge = RayFlight.drop(BlockPos.ZERO, 0, (x, z) -> x >= 6 && z >= 8 ? 4 : Double.NaN, d -> true);
        assertEquals(new Vec3(6.5, 4, 8.5), edge.ground());
        assertNull(RayFlight.drop(BlockPos.ZERO, 0, (x, z) -> x >= 7 && z >= 8 ? 4 : Double.NaN, d -> true));
    }

    @Test
    void turnsBeforeMovingToAnotherColumn() {
        var turned = RayFlight.drop(BlockPos.ZERO, 30, (x, z) -> 0, d -> d.yaw() == 90 || d.ground().x > 1);
        assertEquals(new Vec3(0.5, 0, 0.5), turned.ground());
        assertEquals(90, turned.yaw());
        var moved = RayFlight.drop(BlockPos.ZERO, 30, (x, z) -> 0, d -> d.ground().x > 1);
        assertEquals(new Vec3(1.5, 0, 0.5), moved.ground());
        assertEquals(30, moved.yaw());
    }
}

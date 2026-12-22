package dev.apoc.companion.gametest;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.lib.event.PickupEvent;
import dev.apoc.lib.service.CraftCabin;
import dev.apoc.lib.service.PickupQuery;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * She and the ark's ferry together (design doc: 渡舟): it stands on a pad, whichever way it faces; her player goes in, and
 * those of his who follow him come in by its doors and sit down. In {@link CompatTests}' group, with apoc-ark.
 */
@PrefixGameTestTemplate(false)
public final class FerryGameTests {
    /** The pad's middle block in the field, a block up: stones a block high, as a pad is. */
    private static final int X = 20, Z = 20;

    private FerryGameTests() {}

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = Squaddies.FIELD, batch = "ferry_north", timeoutTicks = 900)
    public static void theyComeAboard(GameTestHelper h) {
        comeAboard(h, Direction.NORTH);
    }

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = Squaddies.FIELD, batch = "ferry_east", timeoutTicks = 900)
    public static void theyComeAboardEast(GameTestHelper h) {
        comeAboard(h, Direction.EAST);
    }

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = Squaddies.FIELD, batch = "ferry_south", timeoutTicks = 900)
    public static void theyComeAboardSouth(GameTestHelper h) {
        comeAboard(h, Direction.SOUTH);
    }

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = Squaddies.FIELD, batch = "ferry_west", timeoutTicks = 900)
    public static void theyComeAboardWest(GameTestHelper h) {
        comeAboard(h, Direction.WEST);
    }

    /**
     * Three of his about the pad: one beside the ferry, one behind it, one before its nose. He is in it: they come in, never
     * more than a step a tick until they sit down, and sit. He goes out by the ramp: they come out after him. He is in it
     * again, and it takes him: they sit in it with him.
     */
    private static void comeAboard(GameTestHelper h, Direction facing) {
        RecruitGameTests.noHires(h);
        BlockPos beacon = h.absolutePos(new BlockPos(X, 0, Z));
        for (BlockPos p : BlockPos.betweenClosed(beacon.offset(-9, 0, -9), beacon.offset(9, 0, 9))) h.getLevel().setBlock(p, Blocks.STONE.defaultBlockState(), 2);
        Vec3 middle = Vec3.atBottomCenterOf(beacon.above()), left = Vec3.atLowerCornerOf(facing.getCounterClockWise().getNormal()),
                stern = Vec3.atLowerCornerOf(facing.getOpposite().getNormal());
        ServerPlayer owner = Squaddies.player(h, X + 0.5, Z + 0.5, facing.toYRot());
        PickupQuery.Pad pad = new PickupQuery.Pad(beacon, 3);
        CompanionEntity[] his = {Squaddies.companion(h, 1, 1, null, "kotoba", WeaponClass.RIFLE), Squaddies.companion(h, 1, 2, null, "nekoyashiki", WeaponClass.RIFLE),
                Squaddies.companion(h, 1, 3, null, null, WeaponClass.RIFLE)};
        Vec3[] from = {middle.add(left.scale(5)), middle.add(stern.scale(8)), middle.add(stern.scale(-8)).add(left)};
        Vec3[] last = new Vec3[3];
        double[] most = {0};
        CraftCabin cabin = CraftCabin.get();
        put(owner, middle.add(left.scale(-6)));
        for (int i = 0; i < 3; i++) {
            his[i].moveTo(from[i]);
            Recruiting.join(his[i], owner.getUUID());
        }
        h.onEachTick(() -> {
            for (int i = 0; i < 3; i++) {
                if (last[i] != null && !his[i].isPassenger()) most[0] = Math.max(most[0], his[i].position().subtract(last[i]).horizontalDistance());
                last[i] = his[i].isPassenger() ? null : his[i].position();
            }
        });
        // It faces the way he who called it does.
        NeoForge.EVENT_BUS.post(new PickupEvent.Called(h.getLevel(), pad, owner, 0, 900));
        Runnable seated = () -> {
            for (CompanionEntity her : his) {
                h.assertTrue(cabin.placedWith(owner, her), "she does not sit in the ferry, but is at " + off(her, middle, left, stern) + "; " + her.body().describe());
                h.assertTrue(her.getVehicle().shouldRiderSit(), "she stands with room on the benches");
            }
        };
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> put(owner, middle.add(0, 1, 0)))
                .thenWaitUntil(seated)
                .thenIdle(40)
                .thenExecute(() -> {
                    seated.run();
                    put(owner, middle.add(stern.scale(9)));
                })
                .thenWaitUntil(() -> {
                    for (CompanionEntity her : his) {
                        Vec3 off = off(her, middle, left, stern);
                        h.assertTrue(!her.isPassenger() && her.distanceTo(owner) < 7 && Math.abs(off.y) < 0.1, "she has not come out after him, but is at " + off + "; " + her.body().describe());
                    }
                })
                .thenExecute(() -> put(owner, middle.add(0, 1, 0)))
                .thenWaitUntil(seated)
                .thenExecute(() -> {
                    h.assertTrue(most[0] < 1, "one of them went " + most[0] + " blocks in a tick");
                    NeoForge.EVENT_BUS.post(new PickupEvent.Leaving(h.getLevel(), pad, List.of(owner)));
                    h.assertTrue(cabin.takenAlong(owner), "it does not take him along");
                    for (CompanionEntity her : his) h.assertTrue(cabin.takenAlong(her), "it does not take her along");
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    for (CompanionEntity her : his) h.assertTrue(cabin.takenAlong(her), "she got up as it took her along");
                    NeoForge.EVENT_BUS.post(new PickupEvent.Departed(h.getLevel(), pad, List.of(owner)));
                    RecruitGameTests.noHires(h);
                    Squaddies.leave(owner);
                    Squaddies.discard(his);
                })
                .thenSucceed();
    }

    private static void put(ServerPlayer player, Vec3 at) {
        player.teleportTo(at.x, at.y, at.z);
    }

    /** Where she is from the middle of the pad: left, up, stern. */
    private static Vec3 off(CompanionEntity her, Vec3 middle, Vec3 left, Vec3 stern) {
        Vec3 off = her.position().subtract(middle);
        return new Vec3(off.dot(left), off.y, off.dot(stern));
    }
}

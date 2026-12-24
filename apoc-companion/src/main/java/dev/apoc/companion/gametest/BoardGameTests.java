package dev.apoc.companion.gametest;

import static dev.apoc.companion.gametest.Squaddies.FIELD;
import static dev.apoc.companion.gametest.Squaddies.companion;
import static dev.apoc.companion.gametest.Squaddies.discard;
import static dev.apoc.companion.gametest.Squaddies.job;
import static dev.apoc.companion.gametest.Squaddies.leave;
import static dev.apoc.companion.gametest.Squaddies.player;
import static dev.apoc.companion.gametest.Squaddies.sky;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.hub.Duty;
import dev.apoc.companion.squad.Squads;
import dev.apoc.companion.squad.WheelEntry;
import dev.apoc.lib.service.CraftCabin;
import java.util.Arrays;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Aboard a craft after her player ({@link dev.apoc.companion.body.BoardGoal}), a box with places standing in for the
 * ark's ferry ({@link TestCabin}); with the ferry itself, {@link FerryGameTests}.
 */
@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class BoardGameTests {
    private BoardGameTests() {}

    /** A cabin 5 blocks square round {@code x, z} of the test, with a place at each of {@code places} (x and z of the test). */
    private static TestCabin.Cabin cabin(GameTestHelper h, double x, double z, double[]... places) {
        Vec3[] at = new Vec3[places.length];
        for (int i = 0; i < at.length; i++) at[i] = h.absoluteVec(new Vec3(places[i][0], 0, places[i][1]));
        return new TestCabin.Cabin(h.getLevel(), AABB.ofSize(h.absoluteVec(new Vec3(x, 0, z)), 5, 4, 5), at);
    }

    private static void put(GameTestHelper h, ServerPlayer player, double x, double z) {
        Vec3 at = h.absoluteVec(new Vec3(x, 0, z));
        player.teleportTo(at.x, at.y, at.z);
    }

    /**
     * He goes aboard: the two of his who follow him come in and take the two places, the third, with none left, keeps her
     * place about him on her feet; a stranger's stays where hers is. He goes out: they get up and are with him again.
     */
    @GameTest(template = FIELD, batch = "board_follow", timeoutTicks = 900)
    public static void theyComeAboardAndOut(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 10.5, 0), stranger = player(h, 26.5, 10.5, 0);
        CompanionEntity one = companion(h, 19.5, 7.5, owner, "kotoba", WeaponClass.RIFLE), two = companion(h, 21.5, 7.5, owner, "nekoyashiki", WeaponClass.RIFLE),
                three = companion(h, 20.5, 6.5, owner, null, WeaponClass.RIFLE), theirs = companion(h, 26.5, 7.5, stranger, "kotoba", WeaponClass.RIFLE);
        TestCabin.Cabin cabin = cabin(h, 20.5, 22.5, new double[] {18.5, 22.5}, new double[] {22.5, 22.5});
        CraftCabin seats = CraftCabin.get();
        CompanionEntity[] his = {one, two, three};
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> put(h, owner, 20.5, 22.5))
                .thenWaitUntil(() -> h.assertTrue(Arrays.stream(his).filter(seats::placed).count() == 2, "not two of them have taken a place"))
                .thenIdle(60)
                .thenExecute(() -> {
                    h.assertTrue(Arrays.stream(his).filter(seats::placed).count() == 2, "they did not keep their places");
                    for (CompanionEntity her : his) {
                        h.assertTrue(job(her).kind() == Job.Kind.FORMATION && her.distanceTo(owner) < 7, "one of them is not with him: " + her.body().describe());
                    }
                    h.assertFalse(seats.placed(theirs), "a stranger's companion sits with him");
                    put(h, owner, 20.5, 32.5);
                })
                .thenWaitUntil(() -> {
                    for (CompanionEntity her : his) h.assertTrue(!her.isPassenger() && her.distanceTo(owner) < 7, "one of them is not with him again: " + her.body().describe());
                })
                .thenExecute(() -> {
                    cabin.gone();
                    leave(owner, stranger);
                    discard(one, two, three, theirs);
                })
                .thenSucceed();
    }

    /** An order has her up from her place and at it, and following him again she is back in it. */
    @GameTest(template = FIELD, batch = "board_order", timeoutTicks = 900)
    public static void anOrderHasHerUp(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 22.5, 0);
        CompanionEntity her = companion(h, 20.5, 14.5, owner, "kotoba", WeaponClass.RIFLE);
        TestCabin.Cabin cabin = cabin(h, 20.5, 22.5, new double[] {18.5, 22.5});
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(CraftCabin.get().placed(her), "she does not come aboard: " + her.body().describe()))
                .thenIdle(20)
                .thenExecute(() -> Squads.wheel(owner, sky(), WheelEntry.HOLD_HERE))
                .thenWaitUntil(() -> h.assertTrue(job(her).kind() == Job.Kind.HOLD && !her.isPassenger(), "told to hold, she keeps her place: " + her.body().describe()))
                .thenIdle(40)
                .thenExecute(() -> {
                    h.assertFalse(her.isPassenger(), "holding, she took her place again");
                    Squads.ping(owner, sky());
                })
                .thenWaitUntil(() -> h.assertTrue(CraftCabin.get().placed(her), "told to follow, she does not take her place: " + her.body().describe()))
                .thenExecute(() -> {
                    cabin.gone();
                    leave(owner);
                    discard(her);
                })
                .thenSucceed();
    }

    /** In downtime (日常模式), he standing still, she takes her place aboard and keeps it; out again, she sits down by him. */
    @GameTest(template = FIELD, batch = "board_relaxed", timeoutTicks = 900)
    public static void atEaseSheKeepsHerPlace(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 22.5, 0);
        CompanionEntity her = companion(h, 20.5, 16.5, owner, "kotoba", WeaponClass.RIFLE);
        TestCabin.Cabin cabin = cabin(h, 20.5, 22.5, new double[] {18.5, 22.5});
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    Squads.wheel(owner, sky(), WheelEntry.DOWNTIME);
                    h.assertTrue(Squads.orders(owner).downtime().relaxed(), "they are not at ease");
                })
                .thenWaitUntil(() -> h.assertTrue(CraftCabin.get().placed(her), "she does not come aboard: " + her.body().describe()))
                .thenExecuteFor(60, () -> h.assertTrue(CraftCabin.get().placed(her) && job(her).kind() == Job.Kind.FORMATION, "she got up: " + her.body().describe()))
                .thenExecute(() -> put(h, owner, 20.5, 32.5))
                .thenWaitUntil(() -> h.assertTrue(!her.isPassenger() && job(her).kind() == Job.Kind.SOCIAL, "out again, she is not at ease: " + her.body().describe()))
                .thenExecute(() -> {
                    cabin.gone();
                    Squads.forget(owner.getUUID());
                    leave(owner);
                    discard(her);
                })
                .thenSucceed();
    }

    /** Taken along, she stays in her place whatever is ordered, free for nothing, though he is somewhere else by then. */
    @GameTest(template = FIELD, batch = "board_taken", timeoutTicks = 600)
    public static void takenAlongSheKeepsHerPlace(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 22.5, 0);
        CompanionEntity her = companion(h, 20.5, 16.5, owner, "kotoba", WeaponClass.RIFLE);
        TestCabin.Cabin cabin = cabin(h, 20.5, 22.5, new double[] {18.5, 22.5});
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(CraftCabin.get().placed(her), "she does not come aboard: " + her.body().describe()))
                .thenExecute(() -> {
                    h.assertTrue(Duty.free(her), "seated, she is not free to act");
                    cabin.leaving = true;
                    h.assertFalse(Duty.free(her), "taken along, she is free to act");
                    Squads.wheel(owner, sky(), WheelEntry.HOLD_HERE);
                })
                .thenIdle(20)
                .thenExecute(() -> put(h, owner, 20.5, 32.5))
                .thenExecuteFor(40, () -> h.assertTrue(CraftCabin.get().placed(her), "she got up as she was taken along"))
                .thenExecute(() -> cabin.leaving = false)
                .thenWaitUntil(() -> h.assertFalse(her.isPassenger(), "there, she does not get up"))
                .thenExecute(() -> {
                    cabin.gone();
                    leave(owner);
                    discard(her);
                })
                .thenSucceed();
    }
}

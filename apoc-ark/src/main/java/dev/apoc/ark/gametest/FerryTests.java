package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ferry.Ferries;
import dev.apoc.ark.ferry.Ferry;
import dev.apoc.ark.ferry.FerryFlight;
import dev.apoc.ark.ferry.FerryHull;
import dev.apoc.ark.ferry.FerrySeat;
import dev.apoc.lib.event.PickupEvent;
import dev.apoc.lib.service.PickupCraft;
import dev.apoc.lib.service.PickupQuery;
import dev.apoc.lib.tag.ApocTags;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The ferry that comes for a pickup (#222). apoc-raid, which posts the pickups, is not here: the tests post them. */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class FerryTests {
    private static final String ROOM = "gametest/room";
    private static final int ARRIVES_IN = 40, LEAVES_IN = 80;

    private FerryTests() {}

    private static PickupQuery.Pad pad(GameTestHelper h) {
        return new PickupQuery.Pad(h.absolutePos(new BlockPos(4, 0, 4)), 3);
    }

    private static void call(GameTestHelper h) {
        NeoForge.EVENT_BUS.post(new PickupEvent.Called(h.getLevel(), pad(h), TestPlayers.join(h.getLevel(), p -> {}), ARRIVES_IN, LEAVES_IN));
    }

    private static List<Ferry> ferries(GameTestHelper h) {
        return h.getLevel().getEntities(Ferries.FERRY.get(), new AABB(pad(h).beacon()).inflate(1), e -> true);
    }

    private static Ferry ferry(GameTestHelper h) {
        List<Ferry> all = ferries(h);
        h.assertTrue(all.size() == 1, "ferries at the pad: " + all.size());
        return all.getFirst();
    }

    /** The ferry and its pieces. */
    private static List<Entity> parts(Ferry ferry) {
        List<Entity> all = new ArrayList<>(hull(ferry));
        all.add(ferry);
        return all;
    }

    private static List<FerryHull> hull(Ferry ferry) {
        return ferry.level().getEntitiesOfClass(FerryHull.class, AABB.ofSize(ferry.position(), 12, 12, 12), piece -> piece.partOf(ferry));
    }

    private static FerryFlight.Pose pose(GameTestHelper h) {
        return ferry(h).flight().at(h.getLevel().getGameTime());
    }

    /** Called, it comes down from the sky, is down when the pickup is, and flies off once that has left. */
    @GameTest(template = ROOM, timeoutTicks = 400)
    public static void comesForAPickupAndLeavesWithIt(GameTestHelper h) {
        h.startSequence()
                .thenExecute(() -> call(h))
                .thenExecuteAfter(2, () -> {
                    h.assertTrue(pose(h).up() > FerryFlight.HEIGHT * 0.7, "it starts only " + pose(h).up() + " blocks up");
                    BlockPos at = ferry(h).blockPosition();
                    h.assertTrue(at.equals(pad(h).beacon().above()), "it is at " + at + ", not in the pad's layer");
                })
                .thenExecuteAfter(ARRIVES_IN - 4, () -> h.assertTrue(pose(h).up() > 0 && pose(h).doors() == 0, "it is down early"))
                .thenExecuteAfter(LEAVES_IN - ARRIVES_IN, () -> {
                    h.assertTrue(Math.abs(pose(h).up()) < 0.3 && pose(h).doors() == 1, "it does not stand there with its doors open: " + pose(h));
                    NeoForge.EVENT_BUS.post(new PickupEvent.Departed(h.getLevel(), pad(h), List.of()));
                })
                .thenExecuteAfter(FerryFlight.SHUTTING + FerryFlight.CLIMBING / 2, () -> h.assertTrue(pose(h).up() > 5 && pose(h).turned() == 0, "it does not fly on: " + pose(h)))
                .thenExecuteAfter(FerryFlight.CLIMBING / 2 + 2, () -> h.assertTrue(ferries(h).isEmpty(), "it is still there"))
                .thenSucceed();
    }

    /** Aboard is who is in its cabin while it stands: not under it, on its ramp, on its steps, on its roof or beside it. */
    @GameTest(template = ROOM, timeoutTicks = 400)
    public static void whoIsInItsCabinIsAboard(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h.getLevel(), p -> {});
        h.startSequence()
                .thenExecute(() -> call(h))
                .thenExecuteAfter(ARRIVES_IN / 2, () -> h.assertFalse(aboard(h, player, 0, 1, 0), "someone is aboard before it is down"))
                .thenExecuteAfter(ARRIVES_IN / 2 + 2, () -> {
                    h.assertTrue(aboard(h, player, 0, 1, 0) && aboard(h, player, 1, 1, -1.5) && aboard(h, player, -1, 1.5, -0.5), "someone in the cabin is not aboard");
                    h.assertTrue(aboard(h, player, 0, 1, 2.8), "someone by the pilots is not aboard");
                    h.assertFalse(aboard(h, player, 0, 0, 0), "someone under it is aboard");
                    h.assertFalse(aboard(h, player, 0, 0.75, -2.2), "someone on its ramp is aboard");
                    h.assertFalse(aboard(h, player, 1.75, 0.5, 1.3), "someone on its step is aboard");
                    h.assertFalse(aboard(h, player, 0, 3.4, 0), "someone on its roof is aboard");
                    h.assertFalse(aboard(h, player, 3, 1, 0), "someone beside it is aboard");
                    NeoForge.EVENT_BUS.post(new PickupEvent.Departed(h.getLevel(), pad(h), List.of()));
                })
                .thenExecuteAfter(FerryFlight.SHUTTING + 2, () -> h.assertFalse(aboard(h, player, 0, 1, 0), "someone is aboard once it is off"))
                .thenSucceed();
    }

    /**
     * Leaving from a pickup, it flies off with those aboard: they sit, nothing hurts them, and whoever leaves their seat is
     * aboard no more. With nobody aboard it is off as it always was.
     */
    @GameTest(template = ROOM, timeoutTicks = 400)
    public static void fliesOffWithThoseAboard(GameTestHelper h) {
        ServerPlayer stays = TestPlayers.join(h.getLevel(), p -> {}), steps = TestPlayers.join(h.getLevel(), p -> {});
        DamageSource bite = h.getLevel().damageSources().generic();
        h.startSequence()
                .thenExecute(() -> call(h))
                .thenExecuteAfter(ARRIVES_IN + 2, () -> {
                    PickupEvent.Leaving empty = NeoForge.EVENT_BUS.post(new PickupEvent.Leaving(h.getLevel(), pad(h), List.of()));
                    h.assertTrue(empty.takes() == 0 && ferry(h).flight().leaves() == FerryFlight.STAYS, "empty, it takes its time");
                    h.assertTrue(aboard(h, stays, 0, 1, 0) && aboard(h, steps, 0, 1, 1), "they are not aboard");
                    h.assertFalse(stays.isInvulnerableTo(bite), "nothing hurts someone who stands in it");
                    PickupEvent.Leaving leaving = NeoForge.EVENT_BUS.post(new PickupEvent.Leaving(h.getLevel(), pad(h), List.of(stays, steps)));
                    h.assertTrue(leaving.takes() > FerryFlight.SHUTTING && leaving.takes() < FerryFlight.SHUTTING + FerryFlight.CLIMBING, "it is off after " + leaving.takes());
                    h.assertTrue(stays.getVehicle() instanceof FerrySeat && steps.getVehicle() instanceof FerrySeat, "they do not sit");
                    h.assertTrue(stays.getVehicle().getType().is(ApocTags.Entities.CARRIES_DOWNED), "the downed could not");
                    h.assertTrue(stays.isInvulnerableTo(bite) && !stays.isInvulnerableTo(h.getLevel().damageSources().genericKill()), "something hurts someone it flies off, or nothing can");
                    steps.stopRiding();
                    h.assertTrue(PickupCraft.get().aboard(pad(h), stays) && !PickupCraft.get().aboard(pad(h), steps), "not just the one in their seat is aboard");
                })
                .thenExecuteAfter(FerryFlight.SHUTTING + 20, () -> {
                    h.assertTrue(pose(h).up() > 0.5 && pose(h).doors() == 0, "it does not fly off: " + pose(h));
                    h.assertTrue(PickupCraft.get().aboard(pad(h), stays), "they have fallen out");
                    NeoForge.EVENT_BUS.post(new PickupEvent.Departed(h.getLevel(), pad(h), List.of(stays)));
                })
                .thenWaitUntil(() -> h.assertTrue(ferries(h).isEmpty(), "it is still there"))
                // Nobody took them home.
                .thenExecuteAfter(2, () -> h.assertTrue(stays.getVehicle() == null, "someone still sits in a ferry that is gone"))
                .thenSucceed();
    }

    /**
     * Nobody crouches their way out of their seat as it flies off: not one who crouched as they sat down, nor one whose
     * client goes on saying they crouch (toggled on, it outlasts the controls being locked). Vanilla gets a crouching rider
     * off on their next tick. The server still has them crouch as their client says (off their seat, it would not say so
     * again), but they do not sit hunched.
     */
    @GameTest(template = ROOM, timeoutTicks = 400)
    public static void aCrouchDoesNotGetThemOut(GameTestHelper h) {
        ServerPlayer held = TestPlayers.join(h.getLevel(), p -> {}), toggled = TestPlayers.join(h.getLevel(), p -> {});
        h.startSequence()
                .thenExecute(() -> call(h))
                .thenExecuteAfter(ARRIVES_IN + 2, () -> {
                    h.assertTrue(aboard(h, held, 0, 1, 0) && aboard(h, toggled, 0, 1, 1), "they are not aboard");
                    held.setShiftKeyDown(true);
                    NeoForge.EVENT_BUS.post(new PickupEvent.Leaving(h.getLevel(), pad(h), List.of(held, toggled)));
                    h.assertTrue(held.getVehicle() instanceof FerrySeat && toggled.getVehicle() instanceof FerrySeat, "they do not sit");
                    // What a client that sits sends each tick.
                    toggled.setPlayerInput(0, 0, false, true);
                })
                .thenIdle(1)
                .thenExecute(() -> toggled.setPlayerInput(0, 0, false, true))
                .thenExecuteAfter(1, () -> {
                    h.assertTrue(held.getVehicle() instanceof FerrySeat, "a crouch held as they sat got them out");
                    h.assertTrue(toggled.getVehicle() instanceof FerrySeat, "a crouch sent as they sit got them out");
                    h.assertTrue(held.isShiftKeyDown() && toggled.isShiftKeyDown(), "the server no longer has them crouch, as their clients do");
                    // Where the server picks a player's pose: their connection's tick, which test players' do not have.
                    held.doTick();
                    toggled.doTick();
                    h.assertTrue(held.getPose() == Pose.STANDING && toggled.getPose() == Pose.STANDING, "they sit hunched: " + held.getPose() + ", " + toggled.getPose());
                    h.assertTrue(held.getVehicle() instanceof FerrySeat && toggled.getVehicle() instanceof FerrySeat, "their tick got them out");
                    h.assertTrue(PickupCraft.get().aboard(pad(h), held) && PickupCraft.get().aboard(pad(h), toggled), "they are not aboard");
                    NeoForge.EVENT_BUS.post(new PickupEvent.Departed(h.getLevel(), pad(h), List.of(held, toggled)));
                })
                .thenWaitUntil(() -> h.assertTrue(ferries(h).isEmpty(), "it is still there"))
                .thenSucceed();
    }

    /** Whether {@code player} is aboard the ferry there, put so far from the middle of the pad: to its left, up, towards its nose. */
    private static boolean aboard(GameTestHelper h, ServerPlayer player, double left, double up, double ahead) {
        Direction facing = ferry(h).getDirection();
        Vec3 at = Vec3.atBottomCenterOf(pad(h).beacon().above()).add(Vec3.atLowerCornerOf(facing.getCounterClockWise().getNormal()).scale(left))
                .add(0, up, 0).add(Vec3.atLowerCornerOf(facing.getNormal()).scale(ahead));
        player.moveTo(at.x, at.y, at.z);
        return PickupCraft.get().aboard(pad(h), player);
    }

    /** Called off on its way, it turns round and is gone; called again meanwhile, the next comes all the same, and is called off in its turn. */
    @GameTest(template = ROOM, timeoutTicks = 400)
    public static void turnsBackWhenCalledOff(GameTestHelper h) {
        h.startSequence()
                .thenExecute(() -> call(h))
                .thenExecuteAfter(ARRIVES_IN / 2, () -> NeoForge.EVENT_BUS.post(new PickupEvent.Cancelled(h.getLevel(), pad(h))))
                .thenExecuteAfter(FerryFlight.CLIMBING / 2, () -> {
                    h.assertTrue(pose(h).turned() > 90 && pose(h).up() > 5, "it does not turn back: " + pose(h));
                    call(h);
                })
                .thenExecuteAfter(2, () -> {
                    h.assertTrue(ferries(h).size() == 2, "ferries at the pad: " + ferries(h).size());
                    FerryFlight next = Ferries.visiting(GlobalPos.of(h.getLevel().dimension(), pad(h).beacon())).orElseThrow();
                    h.assertTrue(next.leaves() == FerryFlight.STAYS, "the one called second is called off too");
                    NeoForge.EVENT_BUS.post(new PickupEvent.Cancelled(h.getLevel(), pad(h)));
                })
                .thenExecuteAfter(FerryFlight.CLIMBING / 2, () -> h.assertTrue(ferries(h).size() == 1, "the one called off first is still there"))
                .thenWaitUntil(() -> h.assertTrue(ferries(h).isEmpty(), "it is still there"))
                .thenSucceed();
    }

    /** It is not saved; it goes with its chunk and comes back with it, further on in the same flight. */
    @GameTest(template = ROOM)
    public static void goesAndComesBackWithItsChunk(GameTestHelper h) {
        AtomicReference<Ferry> first = new AtomicReference<>();
        h.startSequence()
                .thenExecute(() -> call(h))
                .thenExecuteAfter(2, () -> {
                    first.set(ferry(h));
                    h.assertFalse(first.get().save(new CompoundTag()), "it would be saved");
                    // As the server does with the entities of a chunk it unloads.
                    first.get().setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                })
                .thenExecuteAfter(2, () -> {
                    Ferry now = ferry(h);
                    h.assertTrue(now != first.get() && now.flight().equals(first.get().flight()), "it did not come back as it was");
                    h.assertTrue(hull(now).size() == FerryHull.COUNT, "pieces of it: " + hull(now).size());
                    for (FerryHull piece : hull(now)) h.assertFalse(piece.save(new CompoundTag()), "a piece of it would be saved");
                    NeoForge.EVENT_BUS.post(new PickupEvent.Cancelled(h.getLevel(), pad(h)));
                })
                .thenSucceed();
    }

    /** It is not to be hurt, ridden, clicked, built against or shot at, nor are its pieces. */
    @GameTest(template = ROOM)
    public static void nothingHarmsIt(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        h.startSequence()
                .thenExecute(() -> call(h))
                .thenExecuteAfter(2, () -> {
                    Ferry ferry = ferry(h);
                    ServerPlayer player = TestPlayers.join(level, p -> {});
                    player.setGameMode(GameType.CREATIVE);
                    h.assertFalse(ferry.hurt(level.damageSources().genericKill(), 1000) || player.startRiding(ferry), "it can be hurt or ridden");
                    level.explode(null, ferry.getX(), ferry.getY() + 1, ferry.getZ(), 3, Level.ExplosionInteraction.NONE);
                    h.assertTrue(ferry.isAlive(), "it was destroyed");
                    for (Entity part : parts(ferry)) {
                        h.assertFalse(part.isPickable() || part.isPushable() || part.blocksBuilding || part.canBeHitByProjectile(), part + " is in the way");
                    }
                    NeoForge.EVENT_BUS.post(new PickupEvent.Cancelled(level, pad(h)));
                })
                .thenSucceed();
    }
}

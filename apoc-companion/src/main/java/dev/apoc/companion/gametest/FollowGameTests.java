package dev.apoc.companion.gametest;

import static dev.apoc.companion.gametest.Squaddies.FIELD;
import static dev.apoc.companion.gametest.Squaddies.SOUTH;
import static dev.apoc.companion.gametest.Squaddies.companion;
import static dev.apoc.companion.gametest.Squaddies.discard;
import static dev.apoc.companion.gametest.Squaddies.job;
import static dev.apoc.companion.gametest.Squaddies.leader;
import static dev.apoc.companion.gametest.Squaddies.leave;
import static dev.apoc.companion.gametest.Squaddies.now;
import static dev.apoc.companion.gametest.Squaddies.player;
import static dev.apoc.companion.gametest.Squaddies.step;
import static dev.apoc.companion.gametest.Squaddies.wall;

import com.mojang.logging.LogUtils;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.body.Spots;
import dev.apoc.companion.brain.Formation;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.Leader;
import dev.apoc.companion.brain.LineOfFire;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.brain.WeaponClass;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/**
 * How she follows, measured against a player moved at a player's own speeds (blocks a second: walking 4.317, sprinting
 * 5.612): she walks at his walking pace, does not outrun him when he sprints, and, while he stands looking about with a
 * gun in hand, keeps her spot instead of circling him. Each test keeps a trace of her, tick by tick: where she is going,
 * why she last picked it, her job and her speed; {@code -PfollowTrace} on the GameTest server logs it.
 */
@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class FollowGameTests {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean TRACE = Boolean.getBoolean("apoc.companion.followTrace");
    /** A player's speeds (blocks a tick): walking, sprinting, sprinting with a jump at each landing (vanilla's, on level ground, with no effects). */
    static final double WALKING = 0.21585, SPRINTING = 0.28061, SPRINT_JUMPING = 0.355;
    private static final Vec3 SOUTH_EAST = new Vec3(1, 0, 1).normalize();

    private FollowGameTests() {}

    @GameTest(template = FIELD, batch = "follow_rejoin", timeoutTicks = 16)
    public static void separatedFollowersRejoinOnDistinctSafeGround(GameTestHelper h) {
        ServerPlayer owner = player(h, 37.5, 37.5, 135);
        CompanionEntity a = companion(h, 1.5, 1.5, owner, "kotoba", WeaponClass.RIFLE);
        CompanionEntity b = companion(h, 2.5, 1.5, owner, "senryou", WeaponClass.RIFLE);
        CompanionEntity near = companion(h, 8.5, 8.5, owner, "kotoba", WeaponClass.RIFLE);
        h.startSequence().thenWaitUntil(() -> {
            h.assertTrue(a.distanceTo(owner) < 10 && b.distanceTo(owner) < 10, "both should rejoin");
        }).thenExecute(() -> {
            try {
                for (CompanionEntity c : List.of(a, b)) {
                    h.assertTrue(c.distanceTo(owner) < 10 && c.distanceTo(owner) > 1, "a follower failed to rejoin");
                    h.assertTrue(c.level().noCollision(c, c.getBoundingBox()), "arrival intersects a block");
                }
                h.assertTrue(!a.getBoundingBox().intersects(b.getBoundingBox()), "overlapping arrivals");
                h.assertTrue(near.distanceTo(owner) > 25, "under 48 blocks she should run");
            } finally {
                leave(owner);
                discard(a, b, near);
            }
        }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "follow_enclosed")
    public static void noRejoinThroughWalls(GameTestHelper h) {
        ServerPlayer owner = player(h, 37.5, 37.5, 135);
        CompanionEntity her = companion(h, 1.5, 1.5, owner, "kotoba", WeaponClass.RIFLE);
        wall(h, 36, 36, 38, 36, 4);
        wall(h, 36, 38, 38, 38, 4);
        wall(h, 36, 37, 36, 37, 4);
        wall(h, 38, 37, 38, 37, 4);
        h.startSequence().thenIdle(15).thenExecute(() -> {
            try {
                h.assertTrue(job(her).kind() == Job.Kind.FORMATION, "expected a follower");
                h.assertTrue(her.distanceTo(owner) > 35, "teleported through a wall with no visible landing");
            } finally {
                leave(owner);
                discard(her);
            }
        }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "follow_post")
    public static void postedGuardsStayBehind(GameTestHelper h) {
        ServerPlayer owner = player(h, 4.5, 4.5, 0);
        CompanionEntity her = companion(h, 1.5, 1.5, owner, "kotoba", WeaponClass.RIFLE);
        h.startSequence().thenIdle(10).thenExecute(() ->
                dev.apoc.companion.squad.Squads.wheel(owner, Squaddies.sky(), dev.apoc.companion.squad.WheelEntry.HOLD_HERE))
                .thenIdle(24).thenExecute(() -> {
                    Vec3 far = h.absoluteVec(new Vec3(38.5, 0, 38.5));
                    owner.teleportTo(far.x, far.y, far.z);
                }).thenIdle(14).thenExecute(() -> {
                    try {
                        h.assertTrue(her.distanceTo(owner) >= 48 && job(her).kind() == Job.Kind.HOLD, "a posted guard teleported");
                    } finally {
                        leave(owner);
                        discard(her);
                    }
                }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "follow_lost_contact", timeoutTicks = 250)
    public static void movingAwayFromOldReportsResumesFormation(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 22.5, 0);
        CompanionEntity her = companion(h, 19.5, 21.5, owner, "kotoba", WeaponClass.RIFLE);
        var enemy = CombatGameTests.standing(h, 20.5, 31.5);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(job(her) != null && job(her).kind() == Job.Kind.FIGHT,
                        "must have seen the contact"))
                .thenExecute(() -> wall(h, 0, 28, 39, 28, 4))
                .thenExecuteFor(60, () -> step(owner, Squaddies.NORTH, SPRINTING))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(SquadBrains.of(her).fighting(), "the report should still be remembered");
                        h.assertTrue(job(her).kind() == Job.Kind.FORMATION, "left behind after the owner moved away");
                    } finally {
                        leave(owner);
                        discard(her, enemy);
                    }
                }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "follow_contact")
    public static void activeFightPreventsRejoin(GameTestHelper h) {
        ServerPlayer owner = player(h, 4.5, 4.5, 0);
        CompanionEntity her = companion(h, 1.5, 1.5, owner, "kotoba", WeaponClass.RIFLE);
        var enemy = CombatGameTests.standing(h, 3.5, 9.5);
        h.startSequence().thenIdle(45).thenExecute(() -> {
            h.assertTrue(SquadBrains.of(her) != null && SquadBrains.of(her).fighting(), "test needs a known contact");
            Vec3 far = h.absoluteVec(new Vec3(38.5, 0, 38.5));
            owner.teleportTo(far.x, far.y, far.z);
            Vec3 here = h.absoluteVec(new Vec3(1.5, 0, 1.5));
            her.teleportTo(here.x, here.y, here.z);
        }).thenIdle(12).thenExecute(() -> {
            try {
                h.assertTrue(SquadBrains.of(her).fighting() && her.distanceTo(owner) > 35, "teleported out of a fight");
            } finally {
                leave(owner);
                discard(her, enemy);
            }
        }).thenSucceed();
    }

    /**
     * He went over a wide water and stands on the far shore, further off than she aims for his place at once and nearer than
     * she is taken to him: his trail is all water, and she swims for him all the same.
     */
    @GameTest(template = FIELD, batch = "follow_water", timeoutTicks = 1000)
    public static void sheComesAfterHimOverWater(GameTestHelper h) {
        CombatGameTests.clean(h);
        Squaddies.fill(h, 0, 0, 0, 39, 0, 5, Blocks.STONE_BRICKS);
        Squaddies.fill(h, 0, 0, 6, 39, 0, 33, Blocks.WATER);
        Squaddies.fill(h, 0, 0, 34, 39, 0, 39, Blocks.STONE_BRICKS);
        wall(h, -1, -1, -1, 40, 2);
        wall(h, 40, -1, 40, 40, 2);
        ServerPlayer owner = player(h, 20.5, 3.5, 0);
        CompanionEntity her = companion(h, 20.5, 1.5, owner, "kotoba", WeaponClass.RIFLE);
        for (net.minecraft.world.entity.Entity e : List.of(owner, her)) e.teleportTo(e.getX(), e.getY() + 1, e.getZ());
        her.setNoAi(true);
        h.startSequence()
                .thenIdle(10)
                .thenExecuteFor(96, () -> step(owner, SOUTH, SPRINT_JUMPING))
                .thenExecute(() -> {
                    h.assertTrue(her.distanceTo(owner) > 32 && her.distanceTo(owner) < 48, "he is " + her.distanceTo(owner) + " off");
                    her.setNoAi(false);
                })
                .thenWaitUntil(() -> h.assertTrue(her.distanceTo(owner) < 12, "still " + her.distanceTo(owner) + " from him: " + her.body().describe()))
                .thenExecute(() -> {
                    leave(owner);
                    discard(her);
                    CombatGameTests.clean(h);
                })
                .thenSucceed();
    }

    /**
     * Her gun is empty and she is loading it when he walks off from an enemy no one sees any more: she loads it, and then goes
     * after him, instead of breaking off and following him with an empty gun.
     */
    @GameTest(template = FIELD, batch = "follow_reload", timeoutTicks = 400)
    public static void aReloadIsDoneBeforeSheLeavesAContact(GameTestHelper h) {
        CombatGameTests.clean(h);
        ServerPlayer owner = player(h, 20.5, 26.5, 0);
        CompanionEntity her = companion(h, 19.5, 25.5, owner, "kotoba", WeaponClass.RIFLE);
        // From the start: a gun put in her hand while she loads another is loaded as that one's reload ends.
        her.setItemSlot(EquipmentSlot.MAINHAND, TestMagazine.slow(WeaponClass.RIFLE, 100));
        var enemy = CombatGameTests.standing(h, 20.5, 36.5);
        int[] with = {-1};
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(job(her) != null && job(her).kind() == Job.Kind.FIGHT, "she has not seen the contact"))
                .thenWaitUntil(() -> h.assertTrue(her.body().fight().reloadingNow(), "she does not load her empty gun"))
                .thenExecute(() -> wall(h, 0, 32, 39, 32, 4))
                .thenExecuteFor(125, () -> {
                    step(owner, Squaddies.NORTH, WALKING);
                    if (with[0] >= 0 || job(her).kind() != Job.Kind.FORMATION) return;
                    with[0] = TestMagazine.rounds(her.getMainHandItem());
                    h.assertTrue(SquadBrains.of(her).fighting(), "the contact is forgotten");
                })
                .thenExecute(() -> {
                    h.assertTrue(with[0] == TestMagazine.SIZE, with[0] < 0 ? "she did not go after him" : "she went after him with " + with[0] + " rounds");
                    leave(owner);
                    discard(her, enemy);
                    CombatGameTests.clean(h);
                })
                .thenSucceed();
    }

    /**
     * He stands on a block of a building she has no way up to: after a few tries she lets it be and stays where she is, and
     * goes with him at once as he comes down and walks on.
     */
    @GameTest(template = FIELD, batch = "follow_up_there", timeoutTicks = 500)
    public static void aPlaceShesNoWayToIsLeftTillHeGoesOn(GameTestHelper h) {
        CombatGameTests.clean(h);
        Squaddies.fill(h, 13, 0, 14, 27, 3, 28, Blocks.STONE_BRICKS);
        ServerPlayer owner = player(h, 20.5, 20.5, 0);
        owner.teleportTo(owner.getX(), owner.getY() + 4, owner.getZ());
        CompanionEntity her = companion(h, 20.5, 10.5, owner, "kotoba", WeaponClass.RIFLE);
        int[] walked = {0};
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(job(her) != null && job(her).kind() == Job.Kind.STAY, "she has not let it be: " + her.body().describe()))
                .thenExecute(() -> {
                    Vec3 down = h.absoluteVec(new Vec3(20.5, 0, 7.5));
                    owner.teleportTo(down.x, down.y, down.z);
                })
                .thenExecuteFor(80, () -> {
                    step(owner, Squaddies.EAST, WALKING);
                    if (++walked[0] > 20) h.assertTrue(job(her).kind() == Job.Kind.FORMATION, "he walks and she stays, after " + walked[0] + " ticks");
                })
                .thenExecute(() -> {
                    h.assertTrue(her.distanceTo(owner) < 8, "she is " + her.distanceTo(owner) + " behind him");
                    leave(owner);
                    discard(her);
                    CombatGameTests.clean(h);
                })
                .thenSucceed();
    }

    /**
     * Two of them with empty guns, one loading and the other waiting her turn (no more than half at once): they go after him
     * once both have loaded, not in between.
     */
    @GameTest(template = FIELD, batch = "follow_reload_turn", timeoutTicks = 500)
    public static void theOneWaitingHerTurnLoadsTooBeforeTheyGo(GameTestHelper h) {
        CombatGameTests.clean(h);
        ServerPlayer owner = player(h, 20.5, 26.5, 0);
        CompanionEntity waits = companion(h, 21.5, 25.5, owner, "gametest/assault", WeaponClass.RIFLE);
        CompanionEntity loads = companion(h, 19.5, 25.5, owner, "kotoba", WeaponClass.RIFLE);
        waits.setItemSlot(EquipmentSlot.MAINHAND, TestMagazine.loaded(WeaponClass.RIFLE));
        loads.setItemSlot(EquipmentSlot.MAINHAND, TestMagazine.slow(WeaponClass.RIFLE, 60));
        var enemy = CombatGameTests.standing(h, 20.5, 36.5);
        int[] with = {-1, -1};
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(loads.body().fight().reloadingNow() && job(waits) != null && job(waits).kind() == Job.Kind.FIGHT, "no fight, or no reload"))
                .thenExecute(() -> {
                    wall(h, 0, 32, 39, 32, 4);
                    waits.setItemSlot(EquipmentSlot.MAINHAND, TestMagazine.slow(WeaponClass.RIFLE, 60));
                })
                .thenExecuteFor(145, () -> {
                    step(owner, Squaddies.NORTH, WALKING);
                    if (with[0] >= 0 || job(loads).kind() != Job.Kind.FORMATION && job(waits).kind() != Job.Kind.FORMATION) return;
                    with[0] = TestMagazine.rounds(loads.getMainHandItem());
                    with[1] = TestMagazine.rounds(waits.getMainHandItem());
                    h.assertTrue(SquadBrains.of(loads).fighting(), "the contact is forgotten");
                })
                .thenExecute(() -> {
                    h.assertTrue(with[0] == TestMagazine.SIZE && with[1] == TestMagazine.SIZE, with[0] < 0 ? "they did not go after him" : "they went after him with " + with[0] + " and " + with[1] + " rounds");
                    leave(owner);
                    discard(loads, waits, enemy);
                    CombatGameTests.clean(h);
                })
                .thenSucceed();
    }

    /** While a contact is remembered nobody is taken to him, though she follows him already: only on foot. */
    @GameTest(template = FIELD, batch = "follow_stale", timeoutTicks = 300)
    public static void aRememberedContactKeepsHerOnFoot(GameTestHelper h) {
        CombatGameTests.clean(h);
        Vec3 away = new Vec3(-1, 0, -1).normalize();
        ServerPlayer owner = player(h, 18.5, 20.5, 0);
        CompanionEntity her = companion(h, 17.5, 19.5, owner, "kotoba", WeaponClass.RIFLE);
        var enemy = CombatGameTests.standing(h, 18.5, 29.5);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(job(her) != null && job(her).kind() == Job.Kind.FIGHT, "she has not seen the contact"))
                .thenExecute(() -> {
                    wall(h, 17, 28, 19, 28, 4);
                    wall(h, 17, 31, 19, 31, 4);
                    wall(h, 17, 29, 17, 30, 4);
                    wall(h, 19, 29, 19, 30, 4);
                })
                .thenExecuteFor(78, () -> step(owner, away, SPRINTING))
                .thenExecute(() -> {
                    h.assertTrue(job(her).kind() == Job.Kind.FORMATION, "she does not follow him: " + job(her).kind());
                    Vec3 far = h.absoluteVec(new Vec3(39.2, 0, 39.2));
                    her.teleportTo(far.x, far.y, far.z);
                    h.assertTrue(her.distanceTo(owner) >= 48.5, "only " + her.distanceTo(owner) + " off");
                })
                .thenExecuteFor(12, () -> {
                    step(owner, away, SPRINTING);
                    if (job(her).kind() == Job.Kind.FORMATION) h.assertTrue(SquadBrains.of(her).fighting(), "the contact is forgotten");
                    h.assertTrue(her.distanceTo(owner) > 35, "she was taken to him");
                })
                .thenExecute(() -> {
                    leave(owner);
                    discard(her, enemy);
                    CombatGameTests.clean(h);
                })
                .thenSucceed();
    }

    /**
     * He walks south, stops, stands a second (she goes from the spot ahead she was making for to her own), and, a gun in
     * hand but not aiming, turns his view through 360 degrees in 10 seconds: she changes where she means to stand at most
     * twice (the halt's stages may move her once), goes no more than a few blocks all told, and never goes round him.
     */
    @GameTest(template = FIELD, batch = "follow_look", timeoutTicks = 400)
    public static void lookingAboutSheKeepsHerSpot(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 10.5, 0);
        owner.setItemSlot(EquipmentSlot.MAINHAND, TestWeapons.of(WeaponClass.RIFLE));
        CompanionEntity her = companion(h, 20.5, 7.5, owner, null, WeaponClass.RIFLE);
        Trace trace = new Trace("looking about", h, owner, her);
        h.onEachTick(trace::tick);
        h.startSequence()
                .thenIdle(10)
                .thenExecuteFor(40, () -> step(owner, SOUTH, WALKING))
                .thenIdle(20)
                .thenExecute(trace::start)
                .thenExecuteFor(200, () -> turn(owner, 1.8F))
                .thenExecute(() -> {
                    try {
                        trace.stop();
                        h.assertTrue(trace.changes <= 2, "she changed spot " + trace.changes + " times as he looked about; " + trace);
                        h.assertTrue(trace.path <= 6, "she went " + fmt(trace.path) + " blocks as he looked about; " + trace);
                        h.assertTrue(Math.abs(trace.swept) <= 120, "she went " + fmt(trace.swept) + " degrees round him; " + trace);
                    } finally {
                        leave(owner);
                        discard(her);
                    }
                })
                .thenSucceed();
    }

    /** He walks across the field; she follows at his pace, within 15% of it over every half second: not by fits and starts. */
    @GameTest(template = FIELD, batch = "follow_walk", timeoutTicks = 400)
    public static void sheWalksAtHisPace(GameTestHelper h) {
        ServerPlayer owner = player(h, 5.5, 5.5, -45);
        CompanionEntity her = companion(h, 3.5, 3.5, owner, null, WeaponClass.RIFLE);
        Trace trace = new Trace("walking", h, owner, her);
        h.onEachTick(trace::tick);
        h.startSequence()
                .thenIdle(10)
                .thenExecuteFor(60, () -> step(owner, SOUTH_EAST, WALKING))
                .thenExecute(trace::start)
                .thenExecuteFor(80, () -> step(owner, SOUTH_EAST, WALKING))
                .thenExecute(() -> {
                    try {
                        trace.stop();
                        double his = WALKING * 20, mean = trace.meanSpeed(), most = trace.mostSpeed(), least = trace.leastSpeed();
                        h.assertTrue(Math.abs(mean / his - 1) <= 0.15, "he walks at " + fmt(his) + " blocks a second and she at " + fmt(mean) + "; " + trace);
                        h.assertTrue(most <= his * 1.15, "he walks at " + fmt(his) + " and she went as fast as " + fmt(most) + "; " + trace);
                        h.assertTrue(least >= his * 0.85, "he walks at " + fmt(his) + " and she slowed to " + fmt(least) + "; " + trace);
                    } finally {
                        leave(owner);
                        discard(her);
                    }
                })
                .thenSucceed();
    }

    /**
     * He sprints across the field, she starting well behind her place: she runs, but never more than a block a second
     * faster than he does.
     */
    @GameTest(template = FIELD, batch = "follow_sprint", timeoutTicks = 400)
    public static void sheDoesNotOutrunHim(GameTestHelper h) {
        ServerPlayer owner = player(h, 9.5, 9.5, -45);
        CompanionEntity her = companion(h, 2.5, 2.5, owner, null, WeaponClass.RIFLE);
        Trace trace = new Trace("sprinting", h, owner, her);
        h.onEachTick(trace::tick);
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    owner.setSprinting(true);
                    trace.start();
                })
                .thenExecuteFor(100, () -> step(owner, SOUTH_EAST, SPRINTING))
                .thenExecute(() -> {
                    try {
                        trace.stop();
                        double his = SPRINTING * 20, most = trace.mostSpeed(), mean = trace.meanSpeed();
                        h.assertTrue(most <= his + 1, "he sprints at " + fmt(his) + " blocks a second and she went as fast as " + fmt(most) + "; " + trace);
                        h.assertTrue(mean >= his * 0.8, "he sprints at " + fmt(his) + " and she kept only " + fmt(mean) + "; " + trace);
                    } finally {
                        owner.setSprinting(false);
                        leave(owner);
                        discard(her);
                    }
                })
                .thenSucceed();
    }

    /**
     * He sprints and jumps across the field (about 7.1 blocks a second, faster than her run at his sprint), she starting
     * behind: she runs as fast as he goes, a little more, and is no further behind him at the end.
     */
    @GameTest(template = FIELD, batch = "follow_sprint_jump", timeoutTicks = 400)
    public static void sheKeepsUpAsHeSprintJumps(GameTestHelper h) {
        ServerPlayer owner = player(h, 7.5, 7.5, -45);
        // This geometry assumes the close formation slot.
        CompanionEntity her = companion(h, 2.5, 2.5, owner, "kotoba", WeaponClass.RIFLE);
        double[] behind = {0};
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    owner.setSprinting(true);
                    behind[0] = Math.hypot(owner.getX() - her.getX(), owner.getZ() - her.getZ());
                })
                .thenExecuteFor(80, () -> step(owner, SOUTH_EAST, SPRINT_JUMPING))
                .thenExecute(() -> {
                    try {
                        double now = Math.hypot(owner.getX() - her.getX(), owner.getZ() - her.getZ());
                        h.assertTrue(now <= behind[0] + 1, "he went " + fmt(SPRINT_JUMPING * 20) + " blocks a second for 4 seconds and she fell from "
                                + fmt(behind[0]) + " to " + fmt(now) + " blocks behind");
                    } finally {
                        owner.setSprinting(false);
                        leave(owner);
                        discard(her);
                    }
                })
                .thenSucceed();
    }

    /**
     * His line of fire, a gun in his hand but not aiming, is one to keep out of as he walks (looking a little about as he
     * goes, so his look never rests), and when his look rests two seconds; not while he stands and looks about. Walking,
     * she is out of it within a second of being put 5 blocks before him, and his swaying look catches her again for half
     * a second at most.
     */
    @GameTest(template = FIELD, batch = "follow_lof", timeoutTicks = 400)
    public static void hisLineOfFireCountsWhenHeWalksOrRestsHisLook(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        owner.setItemSlot(EquipmentSlot.MAINHAND, TestWeapons.of(WeaponClass.RIFLE));
        CompanionEntity her = companion(h, 20.5, 3.5, owner, null, WeaponClass.RIFLE);
        long[] put = {-1}, out = {-1};
        int[] backIn = {0};
        h.onEachTick(() -> {
            if (put[0] < 0 || her.isRemoved()) return;
            boolean in = LineOfFire.in(owner.getEyePosition(), owner.getLookAngle(), her.getBoundingBox());
            if (!in && out[0] < 0) out[0] = now(h);
            if (in && out[0] >= 0) backIn[0]++;
        });
        Runnable walk = () -> {
            step(owner, SOUTH, WALKING);
            float sway = 15 * net.minecraft.util.Mth.sin((float) now(h) / 40F * net.minecraft.util.Mth.TWO_PI);
            owner.setYRot(sway);
            owner.setYHeadRot(sway);
        };
        h.startSequence()
                .thenIdle(10)
                .thenExecuteFor(30, walk)
                .thenExecute(() -> {
                    inHisLine(owner, her);
                    h.assertTrue(Spots.inLineOfFire(her, SquadBrains.of(her), false) == owner, "walking with a gun in hand, his line of fire does not count");
                    put[0] = now(h);
                })
                .thenExecuteFor(60, walk)
                .thenExecute(() -> {
                    h.assertTrue(out[0] >= 0 && out[0] - put[0] <= 20, "he walks with a gun in hand and she was still before it "
                            + (out[0] < 0 ? "after 60" : out[0] - put[0]) + " ticks on; " + her.body().describe());
                    h.assertTrue(backIn[0] <= 10, "she went back before his gun, " + backIn[0] + " ticks");
                    put[0] = -1;
                })
                .thenExecuteFor(60, () -> turn(owner, 1.8F))
                .thenExecute(() -> {
                    inHisLine(owner, her);
                    h.assertTrue(Spots.inLineOfFire(her, SquadBrains.of(her), false) == null, "looking about where he stands, his line of fire counts");
                })
                .thenIdle(45)
                .thenExecute(() -> {
                    try {
                        inHisLine(owner, her);
                        h.assertTrue(Spots.inLineOfFire(her, SquadBrains.of(her), false) == owner, "his look rested two seconds, and his line of fire does not count");
                    } finally {
                        leave(owner);
                        discard(her);
                    }
                })
                .thenSucceed();
    }

    /** Puts {@code her} 5 blocks out along where {@code p} looks, on his ground. */
    private static void inHisLine(ServerPlayer p, CompanionEntity her) {
        Vec3 at = p.getEyePosition().add(p.getLookAngle().scale(5));
        her.teleportTo(at.x, p.getY(), at.z);
        her.getNavigation().stop();
    }

    /** Where she stands is hers until another is clearly better: a spot near as good is not taken for it, a much better one is. */
    @GameTest(template = FIELD, batch = "follow_keep", timeoutTicks = 100)
    public static void sheKeepsHerSpotUntilOneIsClearlyBetter(GameTestHelper h) {
        CompanionEntity her = companion(h, 20.5, 16.5, null, null, WeaponClass.NONE);
        her.setNoAi(true);
        h.runAfterDelay(5, () -> {
            try {
                Vec3 anchor = h.absoluteVec(new Vec3(20.9, 0, 20.5));
                BlockPos best = h.absolutePos(new BlockPos(20, 0, 20)), near = h.absolutePos(new BlockPos(21, 0, 20)),
                        far = h.absolutePos(new BlockPos(22, 0, 20));
                BlockPos none = Spots.pick(her, null, anchor, 1.5, false, 0, false);
                h.assertTrue(best.equals(none), "with no spot of hers, not the nearest: " + none + " for " + best);
                BlockPos kept = Spots.pick(her, null, anchor, 1.5, false, 0, false, near);
                h.assertTrue(near.equals(kept), "her spot, as good but for a few tenths, was given up for " + kept);
                BlockPos moved = Spots.pick(her, null, anchor, 1.5, false, 0, false, far);
                h.assertTrue(best.equals(moved), "her spot, a block and a half further off, was kept: " + moved);
            } finally {
                discard(her);
            }
            h.succeed();
        });
    }

    /**
     * He walks past a wall close on his right, then on into open ground: the wide flank goes to his left by the wall, and
     * stays there after (the open ground is as wide either side); she does not cross behind him and back.
     */
    @GameTest(template = FIELD, batch = "follow_side", timeoutTicks = 400)
    public static void theWideSideDoesNotFlipBack(GameTestHelper h) {
        // Going south, his right hand is to the west: a wall 4 blocks west of his way, 10 long.
        wall(h, 16, 10, 16, 19, 3);
        ServerPlayer owner = player(h, 20.5, 4.5, 0);
        CompanionEntity her = companion(h, 20.5, 1.5, owner, null, WeaponClass.RIFLE);
        boolean[] was = {true};
        int[] sides = {0};
        h.onEachTick(() -> {
            Leader l = leader(owner);
            if (l == null) return;
            if (l.wideOnRight() != was[0]) sides[0]++;
            was[0] = l.wideOnRight();
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecuteFor(140, () -> step(owner, SOUTH, WALKING))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(sides[0] <= 1, "the wide flank changed sides " + sides[0] + " times");
                    } finally {
                        leave(owner);
                        discard(her);
                    }
                })
                .thenSucceed();
    }

    /** Turns {@code p}'s view by {@code degrees}, level. */
    static void turn(ServerPlayer p, float degrees) {
        float yaw = p.getYRot() + degrees;
        p.setYRot(yaw);
        p.setYHeadRot(yaw);
        p.setXRot(0);
    }

    static String fmt(double d) {
        return String.format(Locale.ROOT, "%.2f", d);
    }

    /**
     * Her, read each tick while it runs: how often where she is going changes, how far she goes, how far round him, her
     * speed over each half second; and, with {@code -PfollowTrace}, a line a tick in the log.
     */
    static final class Trace {
        /** Speeds are read over this many ticks. */
        static final int WINDOW = 10;
        final String name;
        final GameTestHelper h;
        final ServerPlayer him;
        final CompanionEntity her;
        boolean on;
        int changes, ticks;
        double path, swept;
        final List<Vec3> at = new ArrayList<>();
        private @Nullable BlockPos going;
        private @Nullable Vec3 last;
        private double bearing = Double.NaN;
        private String jobWas = "";

        Trace(String name, GameTestHelper h, ServerPlayer him, CompanionEntity her) {
            this.name = name;
            this.h = h;
            this.him = him;
            this.her = her;
        }

        void start() {
            on = true;
            going = her.body().target();
            last = her.position();
            at.add(last);
        }

        void stop() {
            on = false;
            LOG.info("[follow] {}: {}", name, this);
        }

        void tick() {
            if (her.isRemoved()) return;
            Vec3 now = her.position();
            Job j = job(her);
            Leader l = leader(him);
            String jobNow = j == null ? "none" : j.kind() + " " + j.key() + " " + j.halt();
            double v = last == null ? 0 : Math.hypot(now.x - last.x, now.z - last.z) * 20;
            BlockPos target = her.body().target();
            if (on) {
                ticks++;
                if (target != null && going != null && !target.equals(going)) changes++;
                if (target != null) going = target;
                path += Math.hypot(now.x - last.x, now.z - last.z);
                double b = Math.toDegrees(Math.atan2(now.z - him.getZ(), now.x - him.getX()));
                if (!Double.isNaN(bearing)) swept += Formation.wrap((float) (b - bearing));
                bearing = b;
                at.add(now);
            }
            if (TRACE) {
                LOG.info("[follow] {} t={} {} his yaw {} pace {} | her ({}, {}) {} b/s mod {} | {}{} anchor {} | to {} ({}) | {}", name, now(h), on ? "*" : " ",
                        fmt(net.minecraft.util.Mth.wrapDegrees(him.getYRot())), l == null ? "-" : fmt(l.paceNow() * 20), fmt(rel(now).x), fmt(rel(now).z), fmt(v),
                        fmt(her.getMoveControl().getSpeedModifier()), jobNow, jobNow.equals(jobWas) ? "" : " (new)",
                        j == null ? "-" : fmt(rel(j.anchor()).x) + "," + fmt(rel(j.anchor()).z), target == null ? "-" : h.relativePos(target).toShortString(),
                        her.body().why(), her.stance());
            }
            jobWas = jobNow;
            last = now;
        }

        private Vec3 rel(Vec3 v) {
            return h.relativeVec(v);
        }

        /** Her speed over each {@link #WINDOW} ticks (blocks a second). */
        List<Double> speeds() {
            List<Double> out = new ArrayList<>();
            for (int i = WINDOW; i < at.size(); i += WINDOW) {
                Vec3 a = at.get(i - WINDOW), b = at.get(i);
                out.add(Math.hypot(b.x - a.x, b.z - a.z) * 20 / WINDOW);
            }
            return out;
        }

        double meanSpeed() {
            return at.size() < 2 ? 0 : path * 20 / (at.size() - 1);
        }

        double mostSpeed() {
            return speeds().stream().mapToDouble(Double::doubleValue).max().orElse(0);
        }

        double leastSpeed() {
            return speeds().stream().mapToDouble(Double::doubleValue).min().orElse(0);
        }

        @Override
        public String toString() {
            List<String> s = new ArrayList<>();
            for (double d : speeds()) s.add(fmt(d));
            return ticks + " ticks: " + changes + " changes of where she went, " + fmt(path) + " blocks, " + fmt(swept) + " degrees round him, speeds " + s
                    + ", " + her.body().describe();
        }
    }
}

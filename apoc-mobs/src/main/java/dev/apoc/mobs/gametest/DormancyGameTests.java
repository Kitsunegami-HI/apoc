package dev.apoc.mobs.gametest;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.ai.Targets;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Dormancy and waking, and the downed as the last choice of target (design doc, mobs: perception). Each test that moves
 * things or has players runs in its own batch.
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class DormancyGameTests {
    private DormancyGameTests() {}

    /**
     * Spawned the usual way it is born dormant: against a wall if there is one, back to it; otherwise lying flat. A
     * horde's spawn (an event) comes awake.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "dormant-born")
    public static void bornDormant(GameTestHelper h) {
        Infected open = spawned(h, new Vec3(3.5, 0, 3.5), MobSpawnType.NATURAL);
        h.assertTrue(open.dormancy() == Infected.LYING && open.isLying(), "in the open it is " + open.dormancy() + ", not lying");
        h.setBlock(new BlockPos(13, 0, 4), Blocks.STONE);
        h.setBlock(new BlockPos(13, 1, 4), Blocks.STONE);
        Infected walled = spawned(h, new Vec3(12.5, 0, 4.5), MobSpawnType.SPAWN_EGG);
        h.assertTrue(walled.dormancy() == Infected.LEANING, "beside a wall it is " + walled.dormancy() + ", not leaning");
        // Its back to the wall (east): it faces west, yaw 90.
        h.assertTrue(Math.abs(Mth.wrapDegrees(walled.getYRot() - 90)) < 1, "leaning, it faces " + walled.getYRot());
        Infected horde = spawned(h, new Vec3(8.5, 0, 12.5), MobSpawnType.EVENT);
        h.assertFalse(horde.isDormant(), "a horde's spawn came dormant");
        h.runAfterDelay(2, () -> {
            h.assertTrue(open.getPose() == Pose.SWIMMING && open.getBbHeight() < 1, "lying dormant it stands " + open.getBbHeight() + " tall");
            h.succeed();
        });
    }

    /** Dormant, it pays no heed to prey a few blocks off and does not move. */
    @GameTest(template = MobsGameTests.ARENA, batch = "dormant-still", timeoutTicks = 100)
    public static void dormantItKeepsStill(GameTestHelper h) {
        Infected s = spawned(h, new Vec3(8.5, 0, 8.5), MobSpawnType.NATURAL);
        Vec3 at = s.position();
        Villager prey = h.spawn(EntityType.VILLAGER, new Vec3(8.5, 0, 12.5));
        prey.setNoAi(true);
        h.runAtTickTime(60, () -> {
            h.assertTrue(s.isDormant(), "it woke with only a villager near");
            h.assertTrue(s.getTarget() == null, "dormant, it took a target: " + s.getTarget());
            h.assertTrue(s.position().distanceTo(at) < 0.1, "dormant, it moved");
            h.succeed();
        });
    }

    /** A noise wakes it, and it goes to look. */
    @GameTest(template = MobsGameTests.ARENA, batch = "dormant-noise")
    public static void aNoiseWakesIt(GameTestHelper h) {
        Infected s = spawned(h, new Vec3(4.5, 0, 4.5), MobSpawnType.NATURAL);
        NoiseEvent.post(h.getLevel(), h.absoluteVec(new Vec3(12.5, 0, 12.5)), 16, ResourceLocation.fromNamespaceAndPath("apoc_mobs", "test"), null);
        h.assertFalse(s.isDormant(), "a noise 11 blocks off with a range of 16 did not wake it");
        h.assertTrue(s.lead() != null, "woken by a noise, it does not go to look");
        h.succeed();
    }

    /** Being hit wakes it. */
    @GameTest(template = MobsGameTests.ARENA, batch = "dormant-hurt")
    public static void aBlowWakesIt(GameTestHelper h) {
        Infected s = spawned(h, new Vec3(4.5, 0, 4.5), MobSpawnType.NATURAL);
        h.assertTrue(s.hurt(h.getLevel().damageSources().generic(), 1), "the blow did not land");
        h.assertFalse(s.isDormant(), "a blow did not wake it");
        // A killing blow does not: playing dead, it dies as it lay.
        Infected other = spawned(h, new Vec3(8.5, 0, 8.5), MobSpawnType.NATURAL);
        h.assertTrue(other.hurt(h.getLevel().damageSources().generic(), 1000), "the killing blow did not land");
        h.assertTrue(other.isDeadOrDying() && other.dormancy() == Infected.LYING, "killed, it got up: " + other.dormancy());
        h.succeed();
    }

    /** A player near wakes it; one who creeps can come closer (eight blocks against two: {@link AmbushGameTests#howNearOneCreeps}). */
    @GameTest(template = MobsGameTests.ARENA, batch = "dormant-player", timeoutTicks = 120)
    public static void aPlayerNearWakesIt(GameTestHelper h) {
        Infected s = spawned(h, new Vec3(8.5, 0, 8.5), MobSpawnType.NATURAL);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 2.5));
        p.setShiftKeyDown(true);
        h.runAtTickTime(30, () -> {
            if (!s.isDormant()) {
                TestPlayers.leave(p);
                h.fail("a player creeping six blocks off woke it");
            }
            p.setShiftKeyDown(false);
        });
        h.runAtTickTime(60, () -> {
            TestPlayers.leave(p);
            h.assertFalse(s.isDormant(), "a player walking six blocks off did not wake it");
            h.succeed();
        });
    }

    /**
     * One of {@code #apoc_mobs:wakes_the_dormant} near wakes it as a player does (a maid; here an allay stands in, by the
     * tag's GameTest part): ten blocks off it sleeps on, six blocks off it wakes.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "dormant-waker", timeoutTicks = 120)
    public static void aMaidNearWakesIt(GameTestHelper h) {
        Infected s = spawned(h, new Vec3(2.5, 0, 8.5), MobSpawnType.NATURAL);
        Allay maid = h.spawn(EntityType.ALLAY, new Vec3(12.5, 0, 8.5));
        maid.setNoAi(true);
        h.runAtTickTime(30, () -> {
            h.assertTrue(s.isDormant(), "one ten blocks off woke it");
            Vec3 nearer = h.absoluteVec(new Vec3(8.5, 0, 8.5));
            maid.teleportTo(nearer.x, nearer.y, nearer.z);
        });
        h.runAtTickTime(60, () -> {
            h.assertFalse(s.isDormant(), "one six blocks off did not wake it");
            h.succeed();
        });
    }

    /** Dormancy is saved with it. */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void dormancyIsSaved(GameTestHelper h) {
        Infected s = spawned(h, new Vec3(0.5, 0, 0.5), MobSpawnType.NATURAL);
        CompoundTag saved = s.saveWithoutId(new CompoundTag());
        Infected copy = InfectedTypes.SHAMBLER.get().create(h.getLevel());
        copy.load(saved);
        h.assertTrue(copy.dormancy() == s.dormancy() && copy.isDormant(), "the copy is " + copy.dormancy() + ", not " + s.dormancy());
        h.succeed();
    }

    /**
     * The downed are the last choice: with someone else in reach it goes for them, and it leaves a downed target for
     * them; alone, the downed one is still fair game.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "downed", timeoutTicks = 400)
    public static void theDownedComeLast(GameTestHelper h) {
        Infected s = rooted(h, new Vec3(8.5, 0, 8.5));
        ServerPlayer down = TestPlayers.fighter(h, new Vec3(8.5, 0, 5.5));
        ServerPlayer up = TestPlayers.fighter(h, new Vec3(8.5, 0, 15.5));
        List<Predicate<LivingEntity>> was = new ArrayList<>();
        // First it hunts the nearer player, standing; then that player goes down.
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(s.getTarget() == down, "it did not take the nearer standing player first: " + s.getTarget()))
                .thenExecute(() -> was.add(Targets.setDownedForTests(e -> e == down)))
                .thenIdle(30)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(s.getTarget() == up, "it kept at the downed player with another in reach: " + s.getTarget());
                        TestPlayers.leave(up);
                        h.assertTrue(Targets.best(s) == down, "alone, the downed player is not fair game: " + Targets.best(s));
                    } finally {
                        Targets.setDownedForTests(was.getFirst());
                        TestPlayers.leave(down);
                        TestPlayers.leave(up);
                    }
                })
                .thenSucceed();
    }

    /** A player out of sight for three seconds is given up: hiding behind a wall ends the hunt until heard or seen. */
    @GameTest(template = MobsGameTests.ARENA, batch = "unseen", timeoutTicks = 400)
    public static void aHiddenPlayerIsGivenUp(GameTestHelper h) {
        Infected s = rooted(h, new Vec3(8.5, 0, 3.5));
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 13.5));
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(s.getTarget() == p, "it did not take the player in sight: " + s.getTarget()))
                .thenExecute(() -> {
                    for (int x = -6; x <= 22; x++) for (int y = 0; y < 4; y++) h.setBlock(new BlockPos(x, y, 9), Blocks.STONE);
                })
                .thenIdle(100)
                .thenExecute(() -> {
                    TestPlayers.leave(p);
                    h.assertTrue(s.getTarget() == null, "five seconds behind a wall and it still hunts " + s.getTarget());
                })
                .thenSucceed();
    }

    /** An awake shambler that stays where it is: when it looks for prey is chance, what it sees when it does is not. */
    private static Infected rooted(GameTestHelper h, Vec3 at) {
        Infected s = h.spawn(InfectedTypes.SHAMBLER.get(), at);
        s.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        return s;
    }

    /** A shambler spawned at {@code at} by {@code type}'s rules: finalized, so dormant unless an event. */
    static Infected spawned(GameTestHelper h, Vec3 at, MobSpawnType type) {
        Infected s = h.spawn(InfectedTypes.SHAMBLER.get(), at);
        s.finalizeSpawn(h.getLevel(), h.getLevel().getCurrentDifficultyAt(s.blockPosition()), type, null);
        return s;
    }
}

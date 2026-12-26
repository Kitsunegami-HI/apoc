package dev.apoc.mobs.gametest;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.service.DifficultyQuery;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.ai.Breaking;
import dev.apoc.mobs.anatomy.Anatomies;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.threat.Ability;
import dev.apoc.mobs.threat.Threat;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The threat level and the abilities it unlocks (design doc, mobs: T0 breaks doors and hears, T20 breaches and herds,
 * T35 leaps). The ones where things move run in batches of their own, so no other test's noise or bodies get in the way.
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class ThreatGameTests {
    /** The walls run past the cleared ground on both sides, so the only way through is through. */
    private static final int WALL_FROM = -6, WALL_TO = 22, WALL_BLOCKS = (WALL_TO - WALL_FROM + 1) * 3;

    private ThreatGameTests() {}

    /** Added without spawn rules in a new world (T about 0), it draws the T0 abilities and nothing above. */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void aNewWorldGivesTheT0Abilities(GameTestHelper h) {
        Infected s = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(0.5, 1, 0.5));
        h.runAfterDelay(1, () -> {
            h.assertTrue(s.threat() < 1, "the test site is at T " + s.threat());
            h.assertTrue(s.abilities().equals(Set.of(Ability.BREAK_DOORS, Ability.HEAR)), "drew " + s.abilities());
            h.assertFalse(s.canLeap(), "a T0 shambler leaps");
            h.assertTrue(s.getMaxHealth() < 30.5F, "near T0 its health grew to " + s.getMaxHealth());
            h.succeed();
        });
    }

    /** At T 60 it has every ability of M1's ladder, and more health and damage; its core stays as it was. */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void threatScalesTheBodyNotTheCore(GameTestHelper h) {
        Infected s = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(0.5, 1, 0.5));
        s.draw(60, true);
        h.assertTrue(s.abilities().containsAll(Set.of(Ability.BREAK_DOORS, Ability.HEAR, Ability.BREACH, Ability.HERD, Ability.LEAP)),
                "T 60 drew only " + s.abilities());
        float health = (float) (30 * (1 + 60 * MobsConfig.healthPerLevel()));
        h.assertTrue(Math.abs(s.getMaxHealth() - health) < 1e-3 && Math.abs(s.getHealth() - health) < 1e-3,
                "T 60 health is " + s.getHealth() + "/" + s.getMaxHealth() + ", not " + health);
        h.assertTrue(s.getAttributeValue(Attributes.ATTACK_DAMAGE) > 3, "T 60 did not raise its damage");
        h.assertTrue(Anatomies.state(s).core(Anatomies.of(s.getType())) == 16, "T 60 hardened the core");
        h.assertTrue(s.canLeap(), "a T 60 shambler does not leap");
        // Saved and loaded, it keeps all of it.
        CompoundTag saved = s.saveWithoutId(new CompoundTag());
        Infected copy = InfectedTypes.SHAMBLER.get().create(h.getLevel());
        copy.load(saved);
        h.assertTrue(copy.threat() == 60 && copy.abilities().equals(s.abilities()), "the copy has " + copy.threat() + " " + copy.abilities());
        h.assertTrue(Math.abs(copy.getMaxHealth() - health) < 1e-3, "the copy's health is " + copy.getMaxHealth());
        h.succeed();
    }

    /** The local reckoning answers at the test site, and the runner always leaps. */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void localThreatAndRunners(GameTestHelper h) {
        h.assertTrue(Threat.source() == Threat.Source.LOCAL, "without apoc-raid the threat should be local, is " + Threat.source());
        float t = Threat.at(h.getLevel(), h.absolutePos(BlockPos.ZERO));
        h.assertTrue(t >= 0 && t <= Threat.MAX, "T out of range: " + t);
        Infected r = h.spawn(InfectedTypes.RUNNER.get(), new Vec3(0.5, 1, 0.5));
        h.assertTrue(r.canLeap(), "a runner does not leap");
        h.succeed();
    }

    /** A noise sends one that hears to look; one without the ability stays put. */
    @GameTest(template = MobsGameTests.ARENA, batch = "hearing", timeoutTicks = 400)
    public static void itGoesToWhatItHears(GameTestHelper h) {
        Infected hears = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(2.5, 0, 2.5));
        Infected deaf = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(2.5, 0, 4.5));
        h.runAfterDelay(2, () -> {
            deaf.abilities().remove(Ability.HEAR);
            deaf.setNoAi(true);
            Vec3 noise = h.absoluteVec(new Vec3(10.5, 0, 10.5));
            NoiseEvent.post(h.getLevel(), noise, 24, ResourceLocation.fromNamespaceAndPath("apoc_mobs", "test"), null);
            h.assertTrue(hears.lead() != null, "it did not hear a noise 11 blocks off with a range of 24");
            h.assertTrue(deaf.lead() == null, "one without hearing heard");
            h.succeedWhen(() -> h.assertTrue(hears.position().distanceTo(noise) < 3, "it has not reached the noise (yet)"));
        });
    }

    /** With the herd ability it goes where the nearest of its kind that is going somewhere is going. */
    @GameTest(template = MobsGameTests.ARENA, batch = "herd", timeoutTicks = 100)
    public static void itFollowsTheHerd(GameTestHelper h) {
        Infected leader = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(4.5, 1, 4.5));
        Infected follower = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 1, 4.5));
        h.runAfterDelay(2, () -> {
            leader.setNoAi(true);
            Vec3 where = h.absoluteVec(new Vec3(4.5, 1, 14.5));
            leader.follow(where);
            follower.abilities().remove(Ability.HEAR);
            follower.abilities().add(Ability.HERD);
            h.succeedWhen(() -> h.assertTrue(where.equals(follower.lead()), "the follower has not taken up the herd's lead"));
        });
    }

    /** Doors at T0: it breaks a closed wooden door between it and its target. */
    @GameTest(template = MobsGameTests.ARENA, batch = "door", timeoutTicks = 500)
    public static void itBreaksADoor(GameTestHelper h) {
        TestPlayers.onlooker(h);
        Breaking.resetBudget();
        BlockPos door = wall(h, Blocks.STONE.defaultBlockState(), true);
        Infected s = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 0, 3.5));
        Villager prey = h.spawn(EntityType.VILLAGER, new Vec3(8.5, 0, 13.5));
        prey.setNoAi(true);
        h.runAfterDelay(2, () -> s.setTarget(prey));
        h.succeedWhen(() -> h.assertBlockNotPresent(Blocks.OAK_DOOR, door));
    }

    /** Glass takes the T20 ability: without it the wall holds; with it, it comes down. */
    @GameTest(template = MobsGameTests.ARENA, batch = "glass", timeoutTicks = 400)
    public static void glassNeedsBreach(GameTestHelper h) {
        TestPlayers.onlooker(h);
        Breaking.resetBudget();
        wall(h, Blocks.GLASS.defaultBlockState(), false);
        Infected s = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 0, 3.5));
        Villager prey = h.spawn(EntityType.VILLAGER, new Vec3(8.5, 0, 13.5));
        prey.setNoAi(true);
        h.runAfterDelay(2, () -> s.setTarget(prey));
        h.runAtTickTime(160, () -> {
            h.assertTrue(glassLeft(h) == WALL_BLOCKS, "it broke glass without the ability to breach");
            s.abilities().add(Ability.BREACH);
            h.succeedWhen(() -> h.assertTrue(glassLeft(h) < WALL_BLOCKS, "it has not breached the glass (yet)"));
        });
    }

    /**
     * The rules before the budget: only the tag, the mobGriefing rule unless the pack turned it off, and then at most
     * four blocks a chunk per ten seconds.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "griefing")
    public static void breakingRulesAndBudget(GameTestHelper h) {
        TestPlayers.onlooker(h);
        Breaking.resetBudget();
        Infected s = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 0, 8.5));
        BlockPos glass = h.absolutePos(new BlockPos(1, 0, 1));
        BlockPos stone = h.absolutePos(new BlockPos(1, 0, 2));
        h.getLevel().setBlockAndUpdate(glass, Blocks.GLASS.defaultBlockState());
        h.getLevel().setBlockAndUpdate(stone, Blocks.STONE.defaultBlockState());
        GameRules.BooleanValue griefing = h.getLevel().getGameRules().getRule(GameRules.RULE_MOBGRIEFING);
        boolean wasGriefing = griefing.get();
        boolean wasObey = MobsConfig.obeyMobGriefing();
        try {
            h.assertTrue(Breaking.allowed(s, glass, Blocks.GLASS.defaultBlockState()), "glass is not breakable");
            h.assertFalse(Breaking.allowed(s, stone, Blocks.STONE.defaultBlockState()), "stone is breakable");
            griefing.set(false, h.getLevel().getServer());
            h.assertFalse(Breaking.allowed(s, glass, Blocks.GLASS.defaultBlockState()), "mobGriefing off, yet allowed");
            MobsConfig.setObeyMobGriefing(false);
            h.assertTrue(Breaking.allowed(s, glass, Blocks.GLASS.defaultBlockState()), "the pack's own budget does not override the rule");
            // Five glass blocks stacked in one chunk: four break, the fifth waits for the window.
            int broke = 0;
            for (int i = 0; i < 5; i++) {
                BlockPos at = h.absolutePos(new BlockPos(3, i, 3));
                h.getLevel().setBlockAndUpdate(at, Blocks.GLASS.defaultBlockState());
                if (Breaking.tryBreak(s, at)) broke++;
            }
            h.assertTrue(broke == MobsConfig.perChunk(), broke + " blocks broke in one chunk within ten seconds");
        } finally {
            griefing.set(wasGriefing, h.getLevel().getServer());
            MobsConfig.setObeyMobGriefing(wasObey);
            Breaking.resetBudget();
        }
        h.succeed();
    }

    /**
     * The rest of the rules: never in a safe zone, never past a protection mod's veto, and at most eight blocks a second
     * on the whole server however many chunks they are spread over.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "griefing-2")
    public static void safeZonesVetoesAndTheServerBudget(GameTestHelper h) {
        TestPlayers.onlooker(h);
        Breaking.resetBudget();
        Infected s = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 0, 8.5));
        BlockPos glass = h.absolutePos(new BlockPos(2, 0, 2));
        BlockState g = Blocks.GLASS.defaultBlockState();
        h.getLevel().setBlockAndUpdate(glass, g);
        int wasPerChunk = MobsConfig.setPerChunkForTests(100);
        try {
            h.assertTrue(Breaking.allowed(s, glass, g), "glass is not breakable to begin with");
            Breaking.setRegionsForTests((level, pos) -> new RegionQuery.Info(0, 0, 1, java.util.Optional.empty(),
                    dev.apoc.lib.region.SurgePhase.CALM, true, 0));
            h.assertFalse(Breaking.allowed(s, glass, g), "it may break in a safe zone");
            Breaking.setRegionsForTests(null);
            TestVeto.protectedPos = glass;
            h.assertFalse(Breaking.allowed(s, glass, g), "it may break past a protection veto");
            TestVeto.protectedPos = null;
            // With the chunk budget out of the way, the server's: eight a second.
            int broke = 0;
            for (int i = 0; i < 10; i++) {
                BlockPos at = h.absolutePos(new BlockPos(4, i, 4));
                h.getLevel().setBlockAndUpdate(at, g);
                if (Breaking.tryBreak(s, at)) broke++;
            }
            h.assertTrue(broke == MobsConfig.perSecond(), broke + " blocks broke in one second, not " + MobsConfig.perSecond());
        } finally {
            Breaking.setRegionsForTests(null);
            TestVeto.protectedPos = null;
            MobsConfig.setPerChunkForTests(wasPerChunk);
            Breaking.resetBudget();
        }
        h.succeed();
    }

    /**
     * Pressed to the far side of a door, close enough to touch were the door not there, its target is still out of reach:
     * it breaks the door rather than standing there.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "door-close", timeoutTicks = 500)
    public static void itBreaksTheDoorItsTargetHidesBehind(GameTestHelper h) {
        TestPlayers.onlooker(h);
        Breaking.resetBudget();
        BlockPos door = wall(h, Blocks.STONE.defaultBlockState(), true);
        Infected s = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 0, 6.5));
        // The closed door's plate is at the far side of its block; the villager stands just past it.
        Villager prey = h.spawn(EntityType.VILLAGER, new Vec3(8.5, 0, 9.4));
        prey.setNoAi(true);
        h.runAfterDelay(2, () -> s.setTarget(prey));
        h.succeedWhen(() -> h.assertBlockNotPresent(Blocks.OAK_DOOR, door));
    }

    /**
     * Breaking a block does not crash the server on the next tick. Every other tick vanilla ticks a mob's goals without
     * asking whether they go on; for a mob with an even id, one of those comes straight after the block breaks.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "door-after", timeoutTicks = 500)
    public static void itOutlivesTheDoorItBreaks(GameTestHelper h) {
        TestPlayers.onlooker(h);
        Breaking.resetBudget();
        BlockPos door = wall(h, Blocks.STONE.defaultBlockState(), true);
        Infected s = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 0, 6.5));
        if (s.getId() % 2 != 0) {
            s.discard();
            s = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 0, 6.5));
        }
        Infected even = s;
        h.assertTrue(even.getId() % 2 == 0, "its id is " + even.getId());
        Villager prey = h.spawn(EntityType.VILLAGER, new Vec3(8.5, 0, 9.4));
        prey.setNoAi(true);
        h.runAfterDelay(2, () -> even.setTarget(prey));
        h.startSequence()
                .thenWaitUntil(() -> h.assertBlockNotPresent(Blocks.OAK_DOOR, door))
                .thenIdle(5)
                .thenExecute(() -> h.assertTrue(even.isAlive(), "it did not outlive the door"))
                .thenSucceed();
    }

    /** Only the players' side is heard: a monster's noise and a noise with no one behind it are not; a player's is. */
    @GameTest(template = MobsGameTests.ARENA, batch = "hearing-side")
    public static void onlyThePlayersSideIsHeard(GameTestHelper h) {
        Infected s = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(2.5, 0, 2.5));
        Zombie zombie = h.spawn(EntityType.ZOMBIE, new Vec3(10.5, 0, 10.5));
        zombie.setNoAi(true);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(12.5, 0, 12.5));
        // In creative, so it is not hunted (a hunter ignores noises), and still on the players' side.
        p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        try {
            h.runAfterDelay(2, () -> {
                Vec3 at = h.absoluteVec(new Vec3(10.5, 0, 10.5));
                h.getLevel().gameEvent(zombie, GameEvent.BLOCK_DESTROY, at);
                h.assertTrue(s.lead() == null, "it heard a zombie break a block");
                h.getLevel().gameEvent(null, GameEvent.BLOCK_DESTROY, at);
                h.assertTrue(s.lead() == null, "it heard a block break with no one behind it");
                h.getLevel().gameEvent(p, GameEvent.BLOCK_DESTROY, at);
                h.assertTrue(s.lead() != null, "it did not hear a player break a block");
                TestPlayers.leave(p);
                h.succeed();
            });
        } catch (RuntimeException e) {
            TestPlayers.leave(p);
            throw e;
        }
    }

    /**
     * A herd lets a lead go together: a lead passed along keeps its end time, and one that ran out is not taken up again
     * from the next one along.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "herd-2", timeoutTicks = 120)
    public static void aHerdLetsALeadGo(GameTestHelper h) {
        Infected leader = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(4.5, 0, 4.5));
        Infected follower = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(6.5, 0, 4.5));
        h.runAfterDelay(2, () -> {
            leader.setNoAi(true);
            follower.setNoAi(true);
            follower.abilities().add(Ability.HERD);
            follower.setNoAi(false);
            leader.follow(h.absoluteVec(new Vec3(4.5, 0, 14.5)), h.getLevel().getGameTime() + 40);
        });
        h.runAtTickTime(30, () -> h.assertTrue(follower.lead() != null, "the follower did not take up the lead"));
        h.runAtTickTime(50, () -> h.assertTrue(follower.lead() == null && leader.lead() == null, "the lead outlived its end"));
        h.runAtTickTime(90, () -> {
            h.assertTrue(follower.lead() == null, "the follower took a stale lead back up");
            h.succeed();
        });
    }

    /** A wall across the arena and past it at z 8, three high; with a closed oak door in the middle if {@code door}. Returns the door. */
    static BlockPos wall(GameTestHelper h, BlockState block, boolean door) {
        for (int x = WALL_FROM; x <= WALL_TO; x++) for (int y = 0; y < 3; y++) h.setBlock(new BlockPos(x, y, 8), block);
        BlockPos at = new BlockPos(8, 0, 8);
        if (door) {
            BlockState d = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
            h.setBlock(at, d.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
            h.setBlock(at.above(), d.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        }
        return at;
    }

    private static int glassLeft(GameTestHelper h) {
        int n = 0;
        for (int x = WALL_FROM; x <= WALL_TO; x++) for (int y = 0; y < 3; y++) if (h.getBlockState(new BlockPos(x, y, 8)).is(Blocks.GLASS)) n++;
        return n;
    }

    /**
     * An infected takes the threat level where it spawns, capped by {@link DifficultyQuery#strengthCap} there (design
     * decision 39), both the director's way (finalized) and added straight. Here the chunk makes the threat 50 or more,
     * and a stand-in for apoc-raid caps it at 30: the infected take 30, an elite draws its abilities at 45. Without
     * apoc-raid the cap is 100, none.
     */
    @GameTest(template = MobsGameTests.EMPTY, batch = "threat-cap")
    public static void theThreatIsCappedWhereItSpawns(GameTestHelper h) {
        Vec3 at = new Vec3(0.5, 1, 0.5);
        BlockPos pos = BlockPos.containing(h.absoluteVec(at));
        LevelChunk chunk = h.getLevel().getChunkAt(pos);
        long was = chunk.getInhabitedTime();
        chunk.setInhabitedTime(50 * 72000L);
        Infected added;
        try {
            float here = Threat.at(h.getLevel(), pos);
            h.assertTrue(here >= 50, "the threat here is " + here);
            h.assertTrue(DifficultyQuery.get().strengthCap(h.getLevel(), pos) == 100 && Threat.forSpawn(h.getLevel(), pos) == here,
                    "without apoc-raid the threat level should not be capped");
            Threat.setDifficultyForTests(capAt(30));
            Infected plain = finalized(h, InfectedTypes.SHAMBLER.get(), at);
            Infected elite = finalized(h, InfectedTypes.SHAMBLER_ELITE.get(), at);
            h.assertTrue(plain.threat() == 30, "capped at 30, it spawned at " + plain.threat());
            h.assertTrue(elite.threat() == 30 && elite.abilityThreat() == 45, "an elite capped at 30 spawned at " + elite.threat()
                    + " and draws at " + elite.abilityThreat());
            double bonus = 1 + 30 * MobsConfig.healthPerLevel();
            h.assertTrue(Math.abs(plain.getMaxHealth() - 30 * bonus) < 1e-3, "capped at 30, its health is " + plain.getMaxHealth());
            // Added straight, it draws on its first tick, capped the same.
            added = h.spawn(InfectedTypes.RUNNER.get(), at);
        } catch (RuntimeException e) {
            Threat.setDifficultyForTests(null);
            chunk.setInhabitedTime(was);
            throw e;
        }
        h.runAfterDelay(2, () -> {
            try {
                h.assertTrue(added.threat() == 30, "added straight, it took " + added.threat());
            } finally {
                Threat.setDifficultyForTests(null);
                chunk.setInhabitedTime(was);
            }
            h.succeed();
        });
    }

    /**
     * The capped threat level is kept: loaded from a save, an elite keeps the level it spawned at, its abilities' and its
     * health, whatever the cap and the threat are now.
     */
    @GameTest(template = MobsGameTests.EMPTY, batch = "threat-cap-save")
    public static void theCappedThreatIsKept(GameTestHelper h) {
        Vec3 at = new Vec3(0.5, 1, 0.5);
        LevelChunk chunk = h.getLevel().getChunkAt(BlockPos.containing(h.absoluteVec(at)));
        long was = chunk.getInhabitedTime();
        chunk.setInhabitedTime(50 * 72000L);
        Threat.setDifficultyForTests(capAt(30));
        Infected elite;
        try {
            elite = finalized(h, InfectedTypes.SHAMBLER_ELITE.get(), at);
        } finally {
            Threat.setDifficultyForTests(capAt(10));
            chunk.setInhabitedTime(was);
        }
        elite.setNoAi(true);
        float max = elite.getMaxHealth();
        Set<Ability> abilities = Set.copyOf(elite.abilities());
        CompoundTag tag = new CompoundTag();
        elite.saveWithoutId(tag);
        Infected copy = InfectedTypes.SHAMBLER_ELITE.get().create(h.getLevel());
        copy.load(tag);
        elite.discard();
        h.getLevel().addFreshEntity(copy);
        h.runAfterDelay(2, () -> {
            try {
                h.assertTrue(copy.threat() == 30 && copy.abilityThreat() == 45, "loaded, it is at " + copy.threat() + ", drawing at "
                        + copy.abilityThreat());
                h.assertTrue(copy.abilities().equals(abilities), "loaded, its abilities changed: " + copy.abilities());
                h.assertTrue(copy.getMaxHealth() == max && copy.getHealth() == max, "loaded, it has " + copy.getHealth() + "/" + copy.getMaxHealth());
            } finally {
                Threat.setDifficultyForTests(null);
            }
            h.succeed();
        });
    }

    /** {@code type} at {@code at}, spawned the director's way (finalized as a natural spawn). */
    private static Infected finalized(GameTestHelper h, EntityType<Infected> type, Vec3 at) {
        Infected e = h.spawn(type, at);
        e.finalizeSpawn(h.getLevel(), h.getLevel().getCurrentDifficultyAt(e.blockPosition()), MobSpawnType.NATURAL, null);
        return e;
    }

    /** A stand-in for apoc-raid's difficulty: nothing eased but the cap on strength, {@code cap} everywhere. */
    private static DifficultyQuery capAt(float cap) {
        return new DifficultyQuery() {
            @Override
            public double of(ServerPlayer player) {
                return 100;
            }

            @Override
            public double near(ServerLevel level, BlockPos pos) {
                return 100;
            }

            @Override
            public double regional(ServerLevel level, BlockPos pos) {
                return 1;
            }

            @Override
            public float strengthCap(ServerLevel level, BlockPos pos) {
                return cap;
            }
        };
    }
}

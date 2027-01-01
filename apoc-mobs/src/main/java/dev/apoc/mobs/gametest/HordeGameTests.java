package dev.apoc.mobs.gametest;

import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.HordeService;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.lib.service.SafehouseQuery;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.ai.Breaking;
import dev.apoc.mobs.ai.GeneratorGoal;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.horde.HordeSea;
import dev.apoc.mobs.horde.Hordes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Hordes: they come up out of sight round whom they are after and go for them, so many at once, and go when called back or
 * left behind. Each test is a batch of its own and has its player outside the arena's walls, on the flat land round it.
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class HordeGameTests {
    /** Outside the arena. */
    static final Vec3 OUTSIDE = new Vec3(8.5, 0, 60.5);

    private HordeGameTests() {}

    /** Six after a player: they come up 24 to 40 blocks off where the player does not look, awake, and close in. */
    @GameTest(template = MobsGameTests.ARENA, batch = "horde-comes", timeoutTicks = 900)
    public static void aHordeComesForThem(GameTestHelper h) {
        stage(h, (stage, p) -> {
            // Exercise the original out-of-sight rule even on a test world with a long road.
            boolean was = MobsConfig.setSeenComingForTests(false);
            stage.after.add(() -> MobsConfig.setSeenComingForTests(was));
            UUID id = request(h, p, 6, List.of(p.getUUID())).orElseThrow();
            Map<Mob, Vec3> from = new HashMap<>();
            h.onEachTick(() -> {
                for (Mob mob : Hordes.of(id)) {
                    if (from.putIfAbsent(mob, mob.position()) != null) continue;
                    double off = mob.position().subtract(p.position()).horizontalDistance();
                    stage.check(off > 23 && off < 42, "one came up " + off + " blocks off");
                    stage.check(p.getViewVector(1).dot(mob.position().subtract(p.position()).normalize()) < 0.55, "one came up before the player's eyes");
                    stage.check(!(mob instanceof Infected infected) || !infected.isDormant(), "one came asleep");
                }
            });
            h.succeedWhen(() -> {
                h.assertTrue(from.size() == 6, from.size() + " came");
                h.assertTrue(from.keySet().stream().allMatch(mob -> mob.distanceTo(p) < 12), "not all have come near");
                stage.over();
            });
        });
    }

    /** Out on a frozen sea, ice from end to end and water under it, they come up on the ice and over it to whom they are after, on it or swimming under it; none starts below. */
    @GameTest(template = MobsGameTests.ARENA, batch = "horde-ice", timeoutTicks = 1200)
    public static void theyComeOverTheIce(GameTestHelper h) {
        stage(h, (stage, p) -> {
            ServerLevel level = h.getLevel();
            // The land there is three blocks thick: two of water with one of ice on them.
            BlockPos middle = p.blockPosition();
            Map<BlockPos, BlockState> was = new HashMap<>();
            for (BlockPos at : BlockPos.betweenClosed(middle.offset(-42, -3, -42), middle.offset(42, -1, 42))) {
                was.put(at.immutable(), level.getBlockState(at));
                level.setBlock(at, at.getY() == middle.getY() - 1 ? Blocks.ICE.defaultBlockState() : Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
            stage.after.add(() -> was.forEach((at, state) -> level.setBlock(at, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE)));
            // Try the old ice spawn first, then the long approach to one swimming under it.
            boolean enabled = MobsConfig.setSeenComingForTests(false);
            stage.after.add(() -> MobsConfig.setSeenComingForTests(enabled));
            Optional<UUID> asked = request(h, p, 6, List.of(p.getUUID()));
            stage.check(asked.isPresent(), "none comes over the ice");
            UUID id = asked.orElseThrow();
            Map<Mob, Vec3> from = new HashMap<>();
            h.onEachTick(() -> {
                for (Mob mob : Hordes.of(id)) if (from.putIfAbsent(mob, mob.position()) == null) stage.check(mob.getBlockY() == middle.getY() && level.getBlockState(mob.blockPosition().below()).is(Blocks.ICE), "one came up at " + mob.position() + ", the ice is at y " + (middle.getY() - 1));
            });
            h.startSequence()
                    .thenWaitUntil(() -> {
                        h.assertTrue(from.size() == 6, from.size() + " came");
                        h.assertTrue(from.keySet().stream().allMatch(mob -> mob.distanceTo(p) < 12), "not all have come near");
                    })
                    .thenExecute(() -> {
                        stage.check(from.keySet().stream().allMatch(mob -> mob.getY() >= middle.getY()), "one went under the ice");
                        Hordes.clear();
                        from.keySet().forEach(Entity::discard);
                        MobsConfig.setSeenComingForTests(enabled);
                        // Under the ice, his eyes too.
                        p.moveTo(p.getX(), p.getY() - 3, p.getZ());
                        stage.check(p.level().getFluidState(p.blockPosition()).is(FluidTags.WATER), "he is not in the water");
                        from.clear();
                        Optional<UUID> next = request(h, p, 3, List.of(p.getUUID()));
                        stage.check(next.isPresent(), "none comes to one under the ice");
                        h.onEachTick(() -> {
                            for (Mob mob : Hordes.of(next.orElseThrow())) if (from.putIfAbsent(mob, mob.position()) == null) stage.check(mob.getBlockY() == middle.getY(), "to one under the ice one came up at " + mob.position());
                        });
                    })
                    .thenWaitUntil(() -> h.assertTrue(from.size() == 3, from.size() + " came to one under the ice"))
                    .thenExecute(stage::over)
                    .thenSucceed();
        });
    }

    /** No more than the config says are here at once; one falls and the next comes, until none is left. */
    @GameTest(template = MobsGameTests.ARENA, batch = "horde-share", timeoutTicks = 900)
    public static void theRestWaitTheirTurn(GameTestHelper h) {
        int was = MobsConfig.setHordeHereForTests(2);
        stage(h, (stage, p) -> {
            stage.after.add(() -> MobsConfig.setHordeHereForTests(was));
            UUID id = request(h, p, 5, List.of(p.getUUID())).orElseThrow();
            List<Mob> all = new ArrayList<>();
            h.onEachTick(() -> {
                List<Mob> here = Hordes.of(id);
                stage.check(here.stream().filter(Entity::isAlive).count() <= 2, here.size() + " are here");
                here.stream().filter(mob -> !all.contains(mob)).forEach(all::add);
                if (here.size() == 2 && h.getTick() % 10 == 0) here.getFirst().kill();
                if (all.size() == 5) here.forEach(Entity::kill);
            });
            h.succeedWhen(() -> {
                h.assertTrue(all.size() == 5 && Hordes.left(id) == null, all.size() + " have come, " + Hordes.left(id) + " are to come");
                stage.over();
            });
        });
    }

    /** Called back: those not fighting are gone at once and no more come; one that fights stays until it is done. */
    @GameTest(template = MobsGameTests.ARENA, batch = "horde-dismissed", timeoutTicks = 900)
    public static void calledBackTheyGo(GameTestHelper h) {
        stage(h, (stage, p) -> {
            UUID id = request(h, p, 40, List.of(p.getUUID())).orElseThrow();
            h.startSequence()
                    .thenWaitUntil(() -> h.assertTrue(Hordes.of(id).size() >= 4, "only " + Hordes.of(id).size()))
                    .thenExecute(() -> {
                        Mob fights = Hordes.of(id).getFirst();
                        fights.setNoAi(true);
                        fights.setTarget(p);
                        stage.check(HordeService.get().dismiss(h.getLevel(), id), "with one fighting the horde was gone");
                        stage.check(Hordes.of(id).equals(List.of(fights)), "there stayed " + Hordes.of(id));
                        List<HordeSea> off = h.getLevel().getEntitiesOfClass(HordeSea.class, p.getBoundingBox().inflate(128));
                        stage.check(off.stream().anyMatch(sea -> !sea.leavers().isEmpty()), "nobody is seen going");
                    })
                    .thenExecuteAfter(20, () -> {
                        stage.check(Hordes.of(id).size() == 1 && Hordes.left(id) == 0, "more came");
                        Hordes.of(id).getFirst().setTarget(null);
                    })
                    .thenExecuteAfter(10, () -> {
                        stage.check(Hordes.left(id) == null && !HordeService.get().dismiss(h.getLevel(), id), "it is still there");
                        stage.over();
                    })
                    .thenSucceed();
        });
    }

    /** Whom it is after goes far off: it breaks up. */
    @GameTest(template = MobsGameTests.ARENA, batch = "horde-left", timeoutTicks = 900)
    public static void leftBehindItBreaksUp(GameTestHelper h) {
        stage(h, (stage, p) -> {
            UUID id = request(h, p, 40, List.of(p.getUUID())).orElseThrow();
            List<Mob> all = new ArrayList<>();
            h.startSequence()
                    .thenWaitUntil(() -> h.assertTrue(Hordes.of(id).size() >= 4, "only " + Hordes.of(id).size()))
                    .thenExecute(() -> {
                        all.addAll(Hordes.of(id));
                        // Beyond even a tail still ninety blocks out on this side.
                        p.moveTo(p.getX(), p.getY(), p.getZ() + 240);
                    })
                    .thenExecuteAfter(10, () -> {
                        stage.check(Hordes.left(id) == null, "it is still there");
                        stage.check(all.stream().allMatch(Entity::isRemoved), "some of it stayed");
                        stage.over();
                    })
                    .thenSucceed();
        });
    }

    /** One that names nobody goes for whoever is near its target; and with nobody there none comes. */
    @GameTest(template = MobsGameTests.ARENA, batch = "horde-whoever", timeoutTicks = 200)
    public static void itIsAfterPeopleNotPlaces(GameTestHelper h) {
        stage(h, (stage, p) -> {
            stage.check(request(h, p, 5, List.of()).isPresent(), "none came for the one standing there");
            BlockPos far = p.blockPosition().offset(0, 0, 90);
            HordeService.Request there = new HordeService.Request(far, 5, 1, Optional.empty(), ApocMobs.id("gametest"));
            stage.check(HordeService.get().request(h.getLevel(), there).isEmpty(), "one came for a place");
            stage.check(HordeService.get().request(h.getLevel(), there, List.of(UUID.randomUUID())).isEmpty(), "one came for somebody who is not here");
            stage.over();
            h.succeed();
        });
    }

    /** None comes up in a safe zone, nor in a safehouse's reach. */
    @GameTest(template = MobsGameTests.ARENA, batch = "horde-safe", timeoutTicks = 200)
    public static void noneComesUpWhereItIsSafe(GameTestHelper h) {
        stage(h, (stage, p) -> {
            stage.after.add(() -> Breaking.setRegionsForTests(null));
            stage.after.add(() -> GeneratorGoal.setSafehousesForTests(null));
            Breaking.setRegionsForTests((level, pos) -> new RegionQuery.Info(0, 0, 1, Optional.empty(), SurgePhase.CALM, true, 0));
            stage.check(request(h, p, 5, List.of(p.getUUID())).isEmpty(), "one came up in a safe zone");
            Breaking.setRegionsForTests(null);
            GeneratorGoal.setSafehousesForTests(new SafehouseQuery() {
                @Override
                public List<Safehouse> active(ServerLevel level) {
                    return List.of(new Safehouse(p.blockPosition(), 48));
                }

                @Override
                public boolean hit(ServerLevel level, BlockPos generator, float damage, @Nullable Entity by) {
                    return false;
                }
            });
            stage.check(request(h, p, 5, List.of(p.getUUID())).isEmpty(), "one came up in a safehouse");
            GeneratorGoal.setSafehousesForTests(null);
            stage.check(request(h, p, 5, List.of(p.getUUID())).isPresent(), "none came with neither there");
            stage.over();
            h.succeed();
        });
    }

    /** None comes while monsters may not spawn, an unknown profile gets the usual horde. */
    @GameTest(template = MobsGameTests.ARENA, batch = "horde-may-not", timeoutTicks = 200)
    public static void noneComesWhereNoneMay(GameTestHelper h) {
        stage(h, (stage, p) -> {
            GameRules.BooleanValue spawning = h.getLevel().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING);
            spawning.set(false, h.getLevel().getServer());
            stage.check(request(h, p, 5, List.of(p.getUUID())).isEmpty(), "one came with doMobSpawning off");
            spawning.set(true, h.getLevel().getServer());
            HordeService.Request odd = new HordeService.Request(p.blockPosition(), 5, 1, Optional.of(ApocMobs.id("nothing")), ApocMobs.id("gametest"));
            stage.check(HordeService.get().request(h.getLevel(), odd, List.of(p.getUUID())).isPresent(), "unknown profile did not fall back");
            stage.check(request(h, p, 5, List.of(p.getUUID())).isPresent(), "none came with all as it should be");
            stage.over();
            h.succeed();
        });
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "horde-leader", timeoutTicks = 200)
    public static void theyFollowUntilTheirLeaderIsClose(GameTestHelper h) {
        follow(h, false);
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "horde-leader-dead", timeoutTicks = 200)
    public static void theyGoOnWithoutTheirLeader(GameTestHelper h) {
        follow(h, true);
    }

    private static void follow(GameTestHelper h, boolean dies) {
        stage(h, (stage, p) -> {
            boolean was = MobsConfig.setSeenComingForTests(false);
            stage.after.add(() -> MobsConfig.setSeenComingForTests(was));
            HordeService.Request request = new HordeService.Request(p.blockPosition(), 1, 1, Optional.of(ApocMobs.id("season_end")), ApocMobs.id("gametest"));
            UUID id = Hordes.SERVICE.request(h.getLevel(), request, List.of(p.getUUID())).orElseThrow();
            Mob leader = Hordes.leader(id);
            stage.check(leader != null && leader.getType() == InfectedTypes.BULWARK.get() && Hordes.left(id) == 1, "the first was counted or missing");
            stage.after.add(leader::discard);
            leader.setNoAi(true);
            Vec3 back = new Vec3(1, 0, 0);
            leader.moveTo(p.position().add(back.scale(32)));
            h.startSequence().thenWaitUntil(() -> h.assertTrue(!Hordes.of(id).isEmpty(), "no follower"))
                    .thenExecute(() -> Hordes.of(id).getFirst().moveTo(p.position().add(back.scale(22))))
                    .thenWaitUntil(() -> {
                        Infected mob = (Infected) Hordes.of(id).getFirst();
                        var nav = mob.getNavigation();
                        h.assertTrue(!nav.isDone() && nav.getPath().getTarget().getX() > leader.getBlockX(), "not walking behind it");
                    }).thenExecute(() -> {
                        Infected mob = (Infected) Hordes.of(id).getFirst();
                        Vec3 to = mob.lead();
                        stage.check(to != null && to.subtract(leader.position()).dot(back) >= 1.99 && to.distanceTo(leader.position()) <= 6, "not behind it");
                        if (dies) leader.kill();
                        else leader.moveTo(p.position().add(back.scale(10)));
                    }).thenExecuteAfter(9, () -> {
                        Infected mob = (Infected) Hordes.of(id).getFirst();
                        var nav = mob.getNavigation();
                        stage.check(p.position().equals(mob.lead()) && !nav.isDone() && nav.getPath().getTarget().equals(p.blockPosition()),
                                "still walking to the leader's old position");
                        Hordes.SERVICE.dismiss(h.getLevel(), id);
                        stage.check(Hordes.left(id) == null && (dies || leader.isAlive()), "recall counted or took the leader");
                        stage.over();
                    }).thenSucceed();
        });
    }

    /** With nobody within 64 blocks none of them breaks anything; with someone there it does. */
    @GameTest(template = MobsGameTests.ARENA, batch = "breaking-nobody", timeoutTicks = 200)
    public static void withNobodyNearNothingIsBroken(GameTestHelper h) {
        Infected s = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 0, 8.5));
        BlockPos door = new BlockPos(8, 0, 5);
        h.setBlock(door, Blocks.OAK_PLANKS);
        BlockPos at = h.absolutePos(door);
        h.assertFalse(Breaking.allowed(s, at, h.getLevel().getBlockState(at)), "it may break with nobody near");
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 14.5));
        boolean may = Breaking.allowed(s, at, h.getLevel().getBlockState(at));
        TestPlayers.leave(p);
        h.assertTrue(may, "it may not with someone near");
        h.succeed();
    }

    static Optional<UUID> request(GameTestHelper h, ServerPlayer p, int size, List<UUID> players) {
        return HordeService.get().request(h.getLevel(), new HordeService.Request(p.blockPosition(), size, 1, Optional.empty(), ApocMobs.id("gametest")), players);
    }

    /** A player outside, the land round them running, and what is to be put right after. */
    static final class Stage {
        final List<Runnable> after = new ArrayList<>();
        final GameTestHelper h;
        /** Lets go of the land. */
        Runnable land = () -> {};

        Stage(GameTestHelper h) {
            this.h = h;
        }

        /** As {@code assertTrue}, but a failure cleans up first. */
        void check(boolean ok, String what) {
            if (ok) return;
            over();
            h.fail(what);
        }

        void over() {
            Hordes.clear();
            after.forEach(Runnable::run);
            after.clear();
            land.run();
            land = () -> {};
        }
    }

    /** Runs {@code test} once the land for some 48 blocks round its player is running. */
    static void stage(GameTestHelper h, BiConsumer<Stage, ServerPlayer> test) {
        stage(h, 4, test);
    }

    static void stage(GameTestHelper h, int radius, BiConsumer<Stage, ServerPlayer> test) {
        Stage stage = new Stage(h);
        // Failed by what is asserted, or timed out, it cleans up too: what it leaves would have the next ones fail.
        h.testInfo.addListener(new GameTestListener() {
            @Override
            public void testStructureLoaded(GameTestInfo test) {}

            @Override
            public void testPassed(GameTestInfo test, GameTestRunner runner) {}

            @Override
            public void testFailed(GameTestInfo test, GameTestRunner runner) {
                // The next one is being put up by then, maybe on this land.
                stage.land = () -> {};
                stage.over();
            }

            @Override
            public void testAddedForRerun(GameTestInfo test, GameTestInfo again, GameTestRunner runner) {}
        });
        ServerLevel level = h.getLevel();
        ServerPlayer p = TestPlayers.fighter(h, OUTSIDE);
        p.setInvulnerable(true);
        ChunkPos middle = new ChunkPos(p.blockPosition());
        List<ChunkPos> forced = ChunkPos.rangeClosed(middle, radius).filter(c -> level.setChunkForced(c.x, c.z, true)).toList();
        // The test server ticks as fast as it can and waits for no land: all of it, and what is round it, before the first of those ticks.
        ChunkPos.rangeClosed(middle, radius + 2).forEach(c -> level.getChunk(c.x, c.z));
        stage.land = () -> forced.forEach(c -> level.setChunkForced(c.x, c.z, false));
        stage.after.add(() -> TestPlayers.leave(p));
        GameRules.BooleanValue spawning = level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING);
        boolean was = spawning.get(); // off on the GameTest server
        spawning.set(true, level.getServer());
        stage.after.add(() -> spawning.set(was, level.getServer()));
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(ChunkPos.rangeClosed(middle, radius - 1).allMatch(c -> level.isPositionEntityTicking(c.getMiddleBlockPosition(0))), "the land is not there yet"))
                .thenExecute(() -> test.accept(stage, p));
    }
}

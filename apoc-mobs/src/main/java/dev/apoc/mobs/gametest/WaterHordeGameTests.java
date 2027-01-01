package dev.apoc.mobs.gametest;

import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.HordeService;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.lib.service.SafehouseQuery;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.ai.Breaking;
import dev.apoc.mobs.ai.GeneratorGoal;
import dev.apoc.mobs.ai.water.OpenWater;
import dev.apoc.mobs.entity.Finned;
import dev.apoc.mobs.entity.Hauler;
import dev.apoc.mobs.entity.Held;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.entity.WaterInfected;
import dev.apoc.mobs.gametest.HordeGameTests.Stage;
import dev.apoc.mobs.horde.HordeWay;
import dev.apoc.mobs.horde.Hordes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Hordes that come out of the water, for whoever is on it. Each test is a batch of its own; it makes a sea of the flat land round
 * its player, as deep as that is thick: three blocks. The top of it is a tenth of a block under where he stood.
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class WaterHordeGameTests {
    /** How far the sea goes from its middle: further than any of them comes from. */
    private static final int WIDE = 44;
    private static final BlockState WATER = Blocks.WATER.defaultBlockState(), PLANKS = Blocks.OAK_PLANKS.defaultBlockState();

    private WaterHordeGameTests() {}

    @GameTest(template = MobsGameTests.ARENA, batch = "water-horde-no-leader", timeoutTicks = 200)
    public static void theHordeComesEvenIfItsLeaderHasNoGround(GameTestHelper h) {
        stage(h, (stage, p) -> {
            sea(stage, p, 3);
            row(stage, p);
            UUID id = asked(stage, request(h, p, 1, "season_end"));
            stage.check(Hordes.leader(id) == null && Hordes.of(id).getFirst() instanceof WaterInfected, "expected only a swimmer");
            stage.over();
            h.succeed();
        });
    }

    /** To one in a boat that lies still they come up from the bed, 24 to 40 blocks off, awake and all under water; and three of them hold her, the others keep to a side each. */
    @GameTest(template = MobsGameTests.ARENA, batch = "water-horde-comes", timeoutTicks = 1200)
    public static void outAtSeaTheyComeFromTheBed(GameTestHelper h) {
        stage(h, (stage, p) -> {
            int bed = p.getBlockY() - 3;
            sea(stage, p, 3);
            Boat boat = row(stage, p);
            UUID id = asked(stage, HordeGameTests.request(h, p, 6, List.of(p.getUUID())));
            stage.check(Hordes.crowd(id) == null && HordeWay.find(h.getLevel(), p.blockPosition(), 0, null).isEmpty(), "walkers came over open water");
            Map<Mob, Vec3> from = new HashMap<>();
            h.onEachTick(() -> {
                for (Mob mob : Hordes.of(id)) {
                    if (from.putIfAbsent(mob, mob.position()) != null) continue;
                    double off = mob.position().subtract(p.position()).horizontalDistance();
                    stage.check(off > 23 && off < 42, "one came up " + off + " blocks off");
                    stage.check(mob instanceof WaterInfected of && !of.isDormant(), "there came " + mob + ", or it sleeps");
                    stage.check(Math.abs(mob.getY() - bed) < 0.3 && mob.getY() + mob.getBbHeight() < bed + 3, "one came up at " + mob.getY() + ", the bed is at " + bed);
                }
            });
            h.startSequence()
                    .thenWaitUntil(() -> {
                        h.assertTrue(from.size() == 6, from.size() + " came");
                        h.assertTrue(from.keySet().stream().allMatch(mob -> mob.getTarget() == p), "not all are at him: " + where(id, p));
                    })
                    .thenExecuteAfter(60, () -> {
                        stage.check(Held.holders(boat) == 3, Held.holders(boat) + " hold her");
                        List<Mob> beside = from.keySet().stream().filter(mob -> ((WaterInfected) mob).holds() == null).toList();
                        stage.check(beside.size() == 3 && beside.stream().allMatch(a -> a.distanceTo(p) < 2 && beside.stream().allMatch(b -> a == b || a.distanceTo(b) > 0.5)), "they do not keep to a side each: " + where(id, p));
                        stage.over();
                    })
                    .thenSucceed();
        });
    }

    /** One who rows on they keep after: every one of them knows where he is, to a few blocks. */
    @GameTest(template = MobsGameTests.ARENA, batch = "water-horde-rows", timeoutTicks = 900)
    public static void whoRowsOnTheyKeepAfter(GameTestHelper h) {
        stage(h, (stage, p) -> {
            sea(stage, p, 3);
            Boat boat = row(stage, p);
            Vec3 middle = boat.position();
            UUID id = asked(stage, HordeGameTests.request(h, p, 8, List.of(p.getUUID())));
            int[] told = {0};
            h.startSequence().thenExecuteFor(200, () -> {
                // To and fro, eight blocks a second.
                double at = h.getTick() % 60 < 30 ? 0.4 : -0.4;
                boat.setPos(boat.position().add(at, 0, 0));
                for (Mob mob : Hordes.of(id)) {
                    Vec3 lead = ((Infected) mob).lead();
                    if (lead == null || mob.getTarget() != null || mob.tickCount < 6) continue;
                    told[0]++;
                    stage.check(lead.distanceTo(p.position()) < 3, "one goes to where he was " + lead.distanceTo(p.position()) + " blocks ago");
                }
            }).thenExecute(() -> {
                stage.check(told[0] > 400 && boat.position().distanceTo(middle) < 20, "there were " + told[0] + " looks at one after him");
                stage.over();
            }).thenSucceed();
        });
    }

    /** As much as there is water round somebody, so many come out of it: all of them at sea, none on land, a third on a quay with it before him, and there the others over land. */
    @GameTest(template = MobsGameTests.ARENA, batch = "water-horde-quay", timeoutTicks = 900)
    public static void onAQuaySomeOfEach(GameTestHelper h) {
        stage(h, (stage, p) -> {
            ServerLevel level = h.getLevel();
            Vec3 at = p.position();
            stage.check(OpenWater.about(level, at) == 0, "on land there is water about: " + OpenWater.about(level, at));
            stage.check(first(h, p, 20, null).stream().noneMatch(WaterInfected.class::isInstance), "on land one of the water came");
            fill(stage, p, off -> off.getX() > 2 && off.getY() < 0 ? WATER : null);
            stage.check(Math.abs(OpenWater.about(level, at) - 3 / 9F) < 1e-6, "on the quay there is water about: " + OpenWater.about(level, at));
            List<Mob> came = first(h, p, 100, null);
            stage.check(came.size() > 94, "on the quay there came " + came.size());
            long wet = came.stream().filter(WaterInfected.class::isInstance).count();
            stage.check(wet >= 12 && wet <= 55, "on the quay " + wet + " of a hundred came out of the water");
            stage.check(came.stream().allMatch(mob -> mob instanceof WaterInfected == mob.getX() > p.getBlockX() + 2.5), "one came from where it does not belong");
            fill(stage, p, off -> off.getY() < 0 ? WATER : null);
            stage.check(OpenWater.about(level, at) == 1, "at sea there is water about: " + OpenWater.about(level, at));
            stage.check(first(h, p, 20, null).stream().allMatch(WaterInfected.class::isInstance), "at sea one came over land");
            stage.over();
            h.succeed();
        });
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "water-horde-walkers", timeoutTicks = 500)
    public static void onlyTheLandShareWalks(GameTestHelper h) {
        stage(h, (stage, p) -> {
            fill(stage, p, off -> off.getX() > 2 && off.getY() < 0 ? WATER : null);
            UUID id = asked(stage, request(h, p, 60, null));
            var crowd = Hordes.crowd(id);
            stage.check(crowd != null && crowd.count() > 0 && crowd.count() < 60, "no split at the quay");
            h.startSequence().thenWaitUntil(() -> h.assertTrue(Hordes.of(id).stream().anyMatch(WaterInfected.class::isInstance), "none from the water"))
                    .thenExecute(() -> {
                        stage.check(crowd.first() == 0 && Hordes.left(id) + Hordes.of(id).size() == 60, "a water arrival took a walker");
                        stage.over();
                    }).thenSucceed();
        });
    }

    /** To one who swims in the open beside the ice they come out of the open water, never from under the ice nor over it. Out on the ice they come over that ({@link HordeGameTests#theyComeOverTheIce}). */
    @GameTest(template = MobsGameTests.ARENA, batch = "water-horde-ice", timeoutTicks = 900)
    public static void besideTheIceTheyComeOutOfTheWater(GameTestHelper h) {
        stage(h, (stage, p) -> {
            ServerLevel level = h.getLevel();
            int top = p.getBlockY() - 1;
            fill(stage, p, off -> off.getY() == -1 && off.getX() < -7 ? Blocks.ICE.defaultBlockState() : off.getY() < 0 ? WATER : null);
            p.moveTo(p.getX(), top - 0.6, p.getZ());
            List<Mob> came = first(h, p, 40, null);
            stage.check(came.size() == 40, "beside the ice there came " + came.size());
            List<Mob> wet = came.stream().filter(WaterInfected.class::isInstance).toList();
            // Of a horde whose side is the ice's, now and then one finds no other spot than there.
            stage.check(wet.size() > 32, "beside the ice " + wet.size() + " of forty came out of the water");
            for (Mob mob : wet) stage.check(level.getBlockState(mob.blockPosition().atY(top)).is(Blocks.WATER), "one came up under the ice, " + mob);
            stage.over();
            h.succeed();
        });
    }

    /** Where there is no spot of the one kind one of the other comes: over land to a pond, out of the sea to a deck as wide as that. And out of water that would not cover them none does. */
    @GameTest(template = MobsGameTests.ARENA, batch = "water-horde-other", timeoutTicks = 900)
    public static void whereThereIsNoneOfTheOneTheOtherComes(GameTestHelper h) {
        stage(h, (stage, p) -> {
            ServerLevel level = h.getLevel();
            fill(stage, p, off -> off.getY() < 0 && Math.max(Math.abs(off.getX()), Math.abs(off.getZ())) < 10 ? WATER : null);
            stage.check(OpenWater.about(level, p.position()) == 1, "in the pond there is water about: " + OpenWater.about(level, p.position()));
            List<Mob> came = first(h, p, 10, null);
            stage.check(came.size() == 10 && came.stream().noneMatch(WaterInfected.class::isInstance), "to a pond there came " + came);
            fill(stage, p, off -> off.getY() < 0 ? Math.max(Math.abs(off.getX()), Math.abs(off.getZ())) < 10 ? PLANKS : WATER : null);
            stage.check(OpenWater.about(level, p.position()) == 0, "on a wide deck there is water about: " + OpenWater.about(level, p.position()));
            came = first(h, p, 10, null);
            stage.check(came.size() == 10 && came.stream().allMatch(WaterInfected.class::isInstance), "to a deck at sea there came " + came);
            fill(stage, p, off -> off.getY() == -3 ? Blocks.DIRT.defaultBlockState() : off.getY() < 0 ? WATER : null);
            stage.check(first(h, p, 10, null).isEmpty(), "one came out of water two blocks deep");
            stage.over();
            h.succeed();
        });
    }

    /** Whoever is out of the water does not see them come, wherever he looks: some come up before his eyes. Whoever is under it does, and there none does. */
    @GameTest(template = MobsGameTests.ARENA, batch = "water-horde-seen", timeoutTicks = 900)
    public static void whoIsUnderWaterSeesThem(GameTestHelper h) {
        stage(h, (stage, p) -> {
            sea(stage, p, 3);
            Vec3 up = p.position(), there = up.add(30, -1, 0);
            double top = up.y;
            stage.check(before(p, first(h, p, 40, null)) > 0, "none came up before the eyes of one over the water");
            stage.check(OpenWater.hides(p, there, top), "from just over the water he sees through it");
            p.moveTo(up.add(0, 60, 0));
            stage.check(!OpenWater.hides(p, there, top), "from high over it he does not see one block down");
            p.moveTo(up.add(0, -3, 0));
            stage.check(p.level().getFluidState(BlockPos.containing(p.getEyePosition())).is(FluidTags.WATER), "his eyes are not under water");
            stage.check(!OpenWater.hides(p, there, top), "under water he does not see one thirty blocks off");
            stage.check(OpenWater.hides(p, there.add(30, 0, 0), top), "under water he sees one sixty blocks off");
            List<Mob> came = first(h, p, 40, null);
            stage.check(came.size() > 20 && before(p, came) == 0, "of " + came.size() + ", " + before(p, came) + " came up before the eyes of one under water");
            stage.over();
            h.succeed();
        });
    }

    /** None comes up in a safe zone, nor in a safehouse's reach, out of the water either; nor near anybody else. */
    @GameTest(template = MobsGameTests.ARENA, batch = "water-horde-safe", timeoutTicks = 900)
    public static void noneComesUpWhereItIsSafe(GameTestHelper h) {
        stage(h, (stage, p) -> {
            sea(stage, p, 3);
            stage.after.add(() -> Breaking.setRegionsForTests(null));
            stage.after.add(() -> GeneratorGoal.setSafehousesForTests(null));
            Breaking.setRegionsForTests((level, pos) -> new RegionQuery.Info(0, 0, 1, Optional.empty(), SurgePhase.CALM, true, 0));
            stage.check(first(h, p, 3, null).isEmpty(), "one came up in a safe zone");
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
            stage.check(first(h, p, 3, null).isEmpty(), "one came up in a safehouse");
            GeneratorGoal.setSafehousesForTests(null);
            stage.check(first(h, p, 3, null).size() == 3, "none came with neither there");
            ServerPlayer other = TestPlayers.fighter(h, HordeGameTests.OUTSIDE.add(30, 0, 0));
            stage.after.add(() -> TestPlayers.leave(other));
            List<Mob> came = first(h, p, 40, null);
            stage.check(came.size() > 20 && came.stream().allMatch(mob -> mob.distanceTo(other) > 23.5), "one of " + came.size() + " came up near somebody else");
            stage.over();
            h.succeed();
        });
    }

    /** Of a make-up that has nothing for the water none comes out of it: none at sea, and to a quay all over land. */
    @GameTest(template = MobsGameTests.ARENA, batch = "water-horde-dry", timeoutTicks = 900)
    public static void whatHasNoneForTheWaterComesOverLand(GameTestHelper h) {
        stage(h, (stage, p) -> {
            sea(stage, p, 3);
            stage.check(first(h, p, 10, "gametest/dry").isEmpty(), "at sea one came of a make-up without any for the water");
            fill(stage, p, off -> off.getY() >= 0 ? null : off.getX() > 2 ? WATER : Blocks.DIRT.defaultBlockState());
            List<Mob> came = first(h, p, 40, "gametest/dry");
            // Of a horde whose side is the sea's, now and then none finds a spot.
            stage.check(came.size() > 20 && came.stream().noneMatch(WaterInfected.class::isInstance), "to a quay there came " + came);
            stage.over();
            h.succeed();
        });
    }

    /** Forty at sea, of whom two would be elites on land: forty come, and none of them is one. */
    @GameTest(template = MobsGameTests.ARENA, batch = "water-horde-elites", timeoutTicks = 900)
    public static void theWaterHasNoElites(GameTestHelper h) {
        stage(h, (stage, p) -> {
            sea(stage, p, 3);
            UUID id = asked(stage, HordeGameTests.request(h, p, 40, List.of(p.getUUID())));
            Set<UUID> came = new HashSet<>();
            h.onEachTick(() -> {
                for (Mob mob : Hordes.of(id)) {
                    stage.check(mob instanceof WaterInfected of && !of.isElite(), "there came " + mob);
                    came.add(mob.getUUID());
                    mob.kill();
                }
            });
            h.succeedWhen(() -> {
                h.assertTrue(came.size() == 40 && Hordes.left(id) == null, came.size() + " have come, " + Hordes.left(id) + " are to come");
                stage.over();
            });
        });
    }

    /** What is for water of some depth comes only out of that: haulers in nine blocks of it, none in three. And one that is told of a boat lying still throws his anchor at her. */
    @GameTest(template = MobsGameTests.ARENA, batch = "water-horde-deep", timeoutTicks = 1200)
    public static void haulersComeWhereItIsDeepEnough(GameTestHelper h) {
        stage(h, (stage, p) -> {
            sea(stage, p, 3);
            List<Mob> came = first(h, p, 20, "gametest/deep");
            stage.check(came.size() == 20 && came.stream().noneMatch(Hauler.class::isInstance), "in three blocks of water there came " + came);
            // Six more of water over that, and a wall round it.
            fill(stage, p, off -> off.getY() > 5 ? null : Math.max(Math.abs(off.getX()), Math.abs(off.getZ())) == WIDE ? Blocks.GLASS.defaultBlockState() : WATER);
            p.moveTo(p.getX(), p.getY() + 6, p.getZ());
            row(stage, p);
            came = first(h, p, 20, "gametest/deep");
            stage.check(came.size() == 20 && came.stream().allMatch(Hauler.class::isInstance), "in nine blocks of water there came " + came);
            UUID id = asked(stage, request(h, p, 1, "gametest/deep"));
            Hauler one = (Hauler) Hordes.of(id).getFirst();
            h.succeedWhen(() -> {
                h.assertTrue(one.anchor() == Hauler.OUT, "he is " + one.distanceTo(p) + " off, his anchor in his hand");
                stage.over();
            });
        });
    }

    /** Onto a platform a block over the water they pull themselves up, and have him who stands there, though he keeps still. */
    @GameTest(template = MobsGameTests.ARENA, batch = "water-horde-platform", timeoutTicks = 1200)
    public static void ontoAPlatform(GameTestHelper h) {
        reaches(h, 2, 0, false);
    }

    /** Onto one two blocks over it they come by its ladder. */
    @GameTest(template = MobsGameTests.ARENA, batch = "water-horde-ladder", timeoutTicks = 1200)
    public static void upALadder(GameTestHelper h) {
        reaches(h, 2, 1, true);
    }

    /** One that comes to the ladder's pole from behind goes round that. */
    @GameTest(template = MobsGameTests.ARENA, batch = "water-horde-pole", timeoutTicks = 500)
    public static void roundThePoleOfALadder(GameTestHelper h) {
        stage(h, (stage, p) -> {
            sea(stage, p, 3);
            platform(stage, p, 2, 1);
            ladder(stage, p, 2, 1);
            // Under the middle of the platform, the pole straight between it and the ladder.
            WaterInfected one = (WaterInfected) h.spawn(InfectedTypes.SUNKEN.get(), HordeGameTests.OUTSIDE.add(-0.5, -3, 0));
            stage.after.add(one::discard);
            p.moveTo(p.getX(), p.getY() + 2, p.getZ());
            h.onEachTick(() -> {
                if (h.getTick() % 5 == 0 && one.getTarget() == null) one.heard(p.position());
            });
            h.succeedWhen(() -> {
                h.assertTrue(!one.isInWater() && one.getY() > p.getY() - 0.1, "it is at " + one.position().subtract(p.position()));
                stage.over();
            });
        });
    }

    /** On a deck so wide that there is no water near him they come up at its brink and over it to him. */
    @GameTest(template = MobsGameTests.ARENA, batch = "water-horde-deck", timeoutTicks = 1200)
    public static void acrossAWideDeck(GameTestHelper h) {
        reaches(h, 11, 0, false);
    }

    /** Three of them come to one who stands in the middle of a platform, {@code half} blocks to its edge, {@code high} blocks over what is a block over the water; and one is at him. */
    private static void reaches(GameTestHelper h, int half, int high, boolean ladder) {
        stage(h, (stage, p) -> {
            sea(stage, p, 3);
            platform(stage, p, half, high);
            if (ladder) ladder(stage, p, half, high);
            p.moveTo(p.getX(), p.getY() + 1 + high, p.getZ());
            UUID id = asked(stage, HordeGameTests.request(h, p, 3, List.of(p.getUUID())));
            h.succeedWhen(() -> {
                h.assertTrue(Hordes.of(id).stream().anyMatch(mob -> mob instanceof WaterInfected of && of.getTarget() == p && of.canStrike(p) && !of.isInWater() && of.getY() > p.getY() - 0.1), "none is at him, " + where(id, p));
                stage.over();
            });
        });
    }

    /** Onto one they have no way up to they do not come: they gather under it, and stay awake there for as long as the horde lasts. Called back, they are gone. */
    @GameTest(template = MobsGameTests.ARENA, batch = "water-horde-gathers", timeoutTicks = 1200)
    public static void theyGatherUnderOneTheyCannotReach(GameTestHelper h) {
        stage(h, (stage, p) -> {
            sea(stage, p, 3);
            platform(stage, p, 2, 1);
            p.moveTo(p.getX(), p.getY() + 2, p.getZ());
            UUID id = asked(stage, request(h, p, 6, "gametest/both"));
            List<Mob> all = new ArrayList<>();
            h.startSequence()
                    .thenWaitUntil(() -> h.assertTrue(Hordes.of(id).size() == 6 && Hordes.of(id).stream().allMatch(mob -> near(mob, p)), "not all have come near: " + where(id, p)))
                    .thenExecute(() -> all.addAll(Hordes.of(id)))
                    // Longer than what they need to go back to sleep.
                    .thenExecuteFor(400, () -> {
                        for (Mob mob : all) stage.check(near(mob, p) && !((Infected) mob).isDormant() && mob.getTarget() == null, "one is " + mob + ", " + mob.position().subtract(p.position()));
                    })
                    .thenExecute(() -> {
                        stage.check(all.stream().filter(Finned.class::isInstance).count() == 2, "there are not two of the finned");
                        stage.check(!HordeService.get().dismiss(h.getLevel(), id) && all.stream().allMatch(Entity::isRemoved), "called back, some stayed");
                        stage.over();
                    })
                    .thenSucceed();
        });
    }

    /** As {@link HordeGameTests#stage}, but they may have him: no blow does him any harm. */
    private static void stage(GameTestHelper h, BiConsumer<Stage, ServerPlayer> test) {
        HordeGameTests.stage(h, (stage, p) -> {
            p.setInvulnerable(false);
            p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, MobEffectInstance.INFINITE_DURATION, 4));
            test.accept(stage, p);
        });
    }

    /** Whether it is about him, as near as one that goes round him in the water. */
    private static boolean near(Mob mob, ServerPlayer p) {
        return mob.position().subtract(p.position()).horizontalDistance() < 13;
    }

    private static String where(UUID id, ServerPlayer p) {
        return Hordes.of(id).stream().map(mob -> mob.getType().toShortString() + " " + mob.position().subtract(p.position())).toList().toString();
    }

    /** How many of {@code came} are before the eyes of {@code p}. */
    private static long before(ServerPlayer p, List<Mob> came) {
        return came.stream().filter(mob -> p.getViewVector(1).dot(mob.getEyePosition().subtract(p.getEyePosition()).normalize()) > 0.55).count();
    }

    /** The first of each of {@code times} hordes, each from a side of its own; they are gone again. Fewer if some found no spot. */
    private static List<Mob> first(GameTestHelper h, ServerPlayer p, int times, @Nullable String of) {
        List<Mob> came = new ArrayList<>();
        for (int i = 0; i < times; i++) {
            request(h, p, 1, of).ifPresent(id -> came.addAll(Hordes.of(id)));
            Hordes.clear();
        }
        return came;
    }

    private static UUID asked(Stage stage, Optional<UUID> id) {
        stage.check(id.isPresent(), "none came");
        return id.orElseThrow();
    }

    private static Optional<UUID> request(GameTestHelper h, ServerPlayer p, int size, @Nullable String of) {
        return HordeService.get().request(h.getLevel(), new HordeService.Request(p.blockPosition(), size, 1, Optional.ofNullable(of).map(ApocMobs::id), ApocMobs.id("gametest")), List.of(p.getUUID()));
    }

    /** He sits in a boat, which lies still where he was. */
    private static Boat row(Stage stage, ServerPlayer p) {
        Boat boat = new Boat(p.level(), p.getX(), p.getY() - 0.4, p.getZ());
        p.level().addFreshEntity(boat);
        p.startRiding(boat, true);
        stage.after.add(boat::discard);
        return boat;
    }

    /** Planks on nothing, in the middle, {@code high} blocks over where he stands. */
    private static void platform(Stage stage, ServerPlayer p, int half, int high) {
        fill(stage, p, off -> off.getY() == high && Math.max(Math.abs(off.getX()), Math.abs(off.getZ())) <= half ? PLANKS : null);
    }

    /** A ladder on a pole at that one's edge, from the bed to its boards. */
    private static void ladder(Stage stage, ServerPlayer p, int half, int high) {
        fill(stage, p, off -> off.getX() == half + 1 && off.getZ() == 0 && off.getY() >= -3 && off.getY() <= high
                ? Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.EAST).setValue(LadderBlock.WATERLOGGED, off.getY() < 0) : null);
        fill(stage, p, off -> off.getX() == half && off.getZ() == 0 && off.getY() >= -3 && off.getY() < high ? PLANKS : null);
    }

    /** Water all round, {@code deep} blocks. */
    private static void sea(Stage stage, ServerPlayer p, int deep) {
        fill(stage, p, off -> off.getY() < 0 && off.getY() >= -deep ? WATER : null);
    }

    /** Puts what {@code what} says at each place round where {@code p} stood at first, by how far off it is; null leaves what is there. All is as it was after the test. */
    private static void fill(Stage stage, ServerPlayer p, Function<BlockPos, BlockState> what) {
        ServerLevel level = p.serverLevel();
        BlockPos middle = BlockPos.containing(stage.h.absoluteVec(HordeGameTests.OUTSIDE));
        Map<BlockPos, BlockState> was = new HashMap<>();
        for (BlockPos off : BlockPos.betweenClosed(-WIDE, -3, -WIDE, WIDE, 6, WIDE)) {
            BlockState put = what.apply(off);
            if (put == null) continue;
            BlockPos at = middle.offset(off);
            was.put(at, level.getBlockState(at));
            level.setBlock(at, put, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        // The last put there is the first to be taken away.
        stage.after.addFirst(() -> was.forEach((at, state) -> level.setBlock(at, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE)));
    }
}

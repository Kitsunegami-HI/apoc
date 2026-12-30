package dev.apoc.mobs.gametest;

import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.HordeService;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.ai.Breaking;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.gametest.HordeGameTests.Stage;
import dev.apoc.mobs.horde.HordeCrowd;
import dev.apoc.mobs.horde.HordeWay;
import dev.apoc.mobs.horde.Hordes;
import dev.apoc.mobs.horde.Walkers;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class HordeCrowdGameTests {
    private HordeCrowdGameTests() {}

    private static UUID ask(Stage stage, ServerPlayer player) {
        HordeService.Request request = new HordeService.Request(player.blockPosition(), 60, 1, Optional.of(ApocMobs.id("gametest/dry")), ApocMobs.id("gametest"));
        UUID id = Hordes.SERVICE.request(stage.h.getLevel(), request, List.of(player.getUUID())).orElseThrow();
        stage.check(Hordes.crowd(id) != null && Hordes.left(id) == 60 && Hordes.of(id).isEmpty(), "not all sixty are still coming");
        return id;
    }

    private static Vec3 head(Stage stage, HordeCrowd crowd) {
        Walkers.Walker one = new Walkers.Walker();
        stage.check(crowd.walker(crowd.first(), 0, one), "no head");
        return new Vec3(one.x, one.y, one.z);
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "horde-road", timeoutTicks = 400)
    public static void roundTheRoofAndOverAStep(GameTestHelper h) {
        HordeGameTests.stage(h, 6, (stage, p) -> {
            ServerLevel level = h.getLevel();
            BlockPos at = p.blockPosition();
            Map<BlockPos, BlockState> was = new HashMap<>();
            stage.after.add(() -> was.forEach((pos, state) -> level.setBlockAndUpdate(pos, state)));
            for (int z = -24; z <= 24; z++) {
                BlockPos step = at.offset(4, 0, z);
                was.put(step, level.getBlockState(step));
                level.setBlockAndUpdate(step, Blocks.STONE.defaultBlockState());
                if (Math.abs(z) > 6) continue;
                for (int y = 0; y < 6; y++) {
                    BlockPos wall = at.offset(15, y, z);
                    was.put(wall, level.getBlockState(wall));
                    level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
                }
            }
            List<Walkers.Point> path = HordeWay.find(level, at, 0, null);
            stage.check(!path.isEmpty() && path.getFirst().x() > at.getX() + 40, "no road from the east");
            stage.check(path.stream().anyMatch(point -> point.y() == at.getY() + 1), "missed the step");
            stage.check(path.stream().allMatch(point -> point.y() <= at.getY() + 1), "over the roof");
            stage.check(path.stream().anyMatch(point -> Math.abs(point.x() - at.getX() - 15.5) <= 1.5 && Math.abs(point.z() - p.getZ()) > 6), "through the wall");
            BlockPos far = at.offset(16000, 0, 0);
            stage.check(!level.hasChunkAt(far) && HordeWay.find(level, far, 0, null).isEmpty() && !level.hasChunkAt(far), "loaded land to walk on");
            stage.over();
            h.succeed();
        });
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "horde-approach", timeoutTicks = 1000)
    public static void theyComeNearAndWait(GameTestHelper h) {
        HordeGameTests.stage(h, 6, (stage, p) -> {
            int was = MobsConfig.setHordeHereForTests(2);
            stage.after.add(() -> MobsConfig.setHordeHereForTests(was));
            UUID id = ask(stage, p);
            HordeCrowd crowd = Hordes.crowd(id);
            Vec3 from = head(stage, crowd);
            TestPlayers.aim(p, from);
            Walkers.Walker waiting = new Walkers.Walker();
            h.startSequence()
                    .thenExecuteAfter(60, () -> {
                        stage.check(head(stage, crowd).distanceTo(p.position()) < from.distanceTo(p.position()) - 3, "not coming closer");
                        p.moveTo(p.getX() + 12, p.getY(), p.getZ());
                        TestPlayers.aim(p, head(stage, crowd));
                    })
                    .thenExecuteAfter(45, () -> {
                        Walkers.Point end = crowd.end();
                        stage.check(p.distanceToSqr(end.x(), end.y(), end.z()) < 2, "still after the old place");
                    })
                    .thenWaitUntil(() -> h.assertTrue(!Hordes.of(id).isEmpty(), "none came"))
                    .thenExecute(() -> stage.check(Hordes.of(id).getFirst().distanceTo(p) <= 30.5, "one appeared too soon"))
                    .thenWaitUntil(() -> h.assertTrue(Hordes.of(id).size() == 2, "not two yet"))
                    .thenExecuteAfter(10, () -> stage.check(crowd.walker(crowd.first(), 0, waiting), "nobody waiting"))
                    .thenExecuteAfter(40, () -> {
                        double along = waiting.along;
                        stage.check(crowd.walker(crowd.first(), 0, waiting) && !waiting.walking && Math.abs(waiting.along - along) < 0.01, "the head did not stop");
                        stage.check(Hordes.of(id).size() == 2 && Hordes.left(id) == 58, "over the limit");
                        Hordes.of(id).getFirst().kill();
                    })
                    .thenWaitUntil(() -> h.assertTrue(Hordes.left(id) == 57, "no replacement"))
                    .thenExecute(() -> {
                        stage.check(Hordes.of(id).size() + Hordes.left(id) + 1 == 60, "one lost or counted twice");
                        Hordes.SERVICE.dismiss(h.getLevel(), id);
                        stage.check(crowd.isRemoved() && Hordes.crowd(id) == null, "still walking");
                        stage.over();
                    }).thenSucceed();
        });
    }

    /** In front of a place where none may come up, 34 blocks across, the head turns real; no shade walks on into it. */
    @GameTest(template = MobsGameTests.ARENA, batch = "horde-refuge", timeoutTicks = 1400)
    public static void noShadeWalksIntoARefuge(GameTestHelper h) {
        HordeGameTests.stage(h, 7, (stage, p) -> {
            Vec3 middle = p.position();
            Breaking.setRegionsForTests((level, pos) -> new RegionQuery.Info(0, 0, 1, Optional.empty(), SurgePhase.CALM,
                    pos.getCenter().subtract(middle).horizontalDistance() < 34, 0));
            stage.after.add(() -> Breaking.setRegionsForTests(null));
            UUID id = ask(stage, p);
            HordeCrowd crowd = Hordes.crowd(id);
            TestPlayers.aim(p, head(stage, crowd));
            Walkers.Walker one = new Walkers.Walker();
            h.onEachTick(() -> {
                if (crowd.isRemoved() || !crowd.walker(crowd.first(), 0, one)) return;
                stage.check(new Vec3(one.x, one.y, one.z).subtract(middle).horizontalDistance() > 32.5, "a shade walked into the refuge");
            });
            h.startSequence().thenWaitUntil(() -> h.assertTrue(Hordes.of(id).size() >= 3, "none turned real"))
                    .thenExecute(stage::over).thenSucceed();
        });
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "horde-alone", timeoutTicks = 400)
    public static void nobodyLeftToFollow(GameTestHelper h) {
        HordeGameTests.stage(h, (stage, p) -> {
            UUID id = ask(stage, p);
            HordeCrowd crowd = Hordes.crowd(id);
            TestPlayers.leave(p);
            h.startSequence().thenExecuteAfter(10, () -> {
                stage.check(Hordes.left(id) == null && crowd.isRemoved(), "still after a player who left");
                stage.over();
            }).thenSucceed();
        });
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "horde-arrow", timeoutTicks = 400)
    public static void theArrowHitsARealOne(GameTestHelper h) {
        HordeGameTests.stage(h, 7, (stage, p) -> {
            UUID id = ask(stage, p);
            HordeCrowd crowd = Hordes.crowd(id);
            Walkers.Walker one = new Walkers.Walker();
            stage.check(crowd.walker(0, 0, one), "no one to shoot");
            Vec3 forward = Vec3.directionFromRotation(0, one.yaw);
            Arrow arrow = new Arrow(EntityType.ARROW, h.getLevel());
            arrow.setPos(new Vec3(one.x, one.y + 1, one.z).add(forward.scale(2)));
            arrow.setDeltaMovement(forward.scale(-2.5));
            h.getLevel().addFreshEntity(arrow);
            stage.after.add(arrow::discard);
            h.startSequence().thenExecuteAfter(5, () -> {
                List<Mob> here = Hordes.of(id);
                stage.check(here.size() == 1 && Hordes.left(id) == 59 && crowd.first() == 1, "the arrow did not bring just one");
                Mob mob = here.getFirst();
                stage.check(mob instanceof Infected && mob.getHealth() < mob.getMaxHealth() && arrow.isRemoved(), "the arrow missed");
                stage.check(Objects.equals(((Infected) mob).strainId(), crowd.look(one.look)), "it changed its look");
                stage.over();
            }).thenSucceed();
        });
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "horde-explosion", timeoutTicks = 600)
    public static void caughtInTheBlast(GameTestHelper h) {
        HordeGameTests.stage(h, 7, (stage, p) -> {
            int was = MobsConfig.setHordeHereForTests(1);
            stage.after.add(() -> MobsConfig.setHordeHereForTests(was));
            UUID id = ask(stage, p);
            HordeCrowd crowd = Hordes.crowd(id);
            h.startSequence().thenExecuteAfter(220, () -> {
                Vec3 at = head(stage, crowd);
                h.getLevel().explode(null, at.x, at.y + 1, at.z, 10, Level.ExplosionInteraction.NONE);
                List<Mob> here = Hordes.of(id);
                stage.check(here.size() == 12 && Hordes.left(id) == 48, "blast brought " + here.size());
                stage.check(here.stream().anyMatch(mob -> mob.getHealth() < mob.getMaxHealth()), "none took damage");
                stage.over();
            }).thenSucceed();
        });
    }
}

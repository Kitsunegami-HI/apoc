package dev.apoc.mobs.gametest;

import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.anatomy.Ash;
import dev.apoc.mobs.bandit.Gunhand;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.entity.Ray;
import dev.apoc.mobs.entity.RayPart;
import dev.apoc.mobs.horde.Hordes;
import dev.apoc.mobs.npc.Marksmanship;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class RayGameTests {
    private static final Vec3 INSIDE = new Vec3(8.5, 0, 4.5);
    private static final Vec3 OUTSIDE = new Vec3(8.5, 0, 13.5);

    private RayGameTests() {}

    private static Ray ray(GameTestHelper h) {
        Ray ray = h.spawn(InfectedTypes.RAY.get(), OUTSIDE.add(0, 8, 0));
        ray.setYRot(180);
        return ray;
    }

    private static Infected waiting(GameTestHelper h, EntityType<Infected> type, Vec3 at) {
        Infected mob = h.spawn(type, at);
        mob.setNoAi(true);
        mob.setOnGround(true);
        return mob;
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "ray-yard", skyAccess = true, timeoutTicks = 500)
    public static void overFourWalls(GameTestHelper h) {
        deliver(h, false);
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "ray-roof", skyAccess = true, timeoutTicks = 500)
    public static void ontoTheRoof(GameTestHelper h) {
        deliver(h, true);
    }

    private static void deliver(GameTestHelper h, boolean roof) {
        for (BlockPos pos : BlockPos.betweenClosed(5, 0, 1, 11, 3, 7)) {
            if (pos.getX() == 5 || pos.getX() == 11 || pos.getZ() == 1 || pos.getZ() == 7 || roof && pos.getY() == 3) {
                h.setBlock(pos.immutable(), Blocks.STONE);
            }
        }
        ServerPlayer p = TestPlayers.fighter(h, INSIDE);
        Infected mob = waiting(h, InfectedTypes.SHAMBLER.get(), OUTSIDE);
        mob.follow(p.position());
        var path = mob.getNavigation().createPath(p, 0);
        h.assertTrue(path != null && !path.canReach(), "there is a way in");
        mob.getNavigation().moveTo(path, 1);
        Infected other = waiting(h, InfectedTypes.RUNNER.get(), OUTSIDE.add(3, 0, 0));
        Ray ray = ray(h);
        ray.setPos(other.position().add(0, 8, 0));
        h.onEachTick(() -> h.assertFalse(other.isPassenger(), "took the nearer one with no blocked path"));
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(mob.getVehicle() == ray, "did not prefer the blocked path"))
                .thenExecute(() -> mob.setNoAi(false))
                .thenWaitUntil(() -> h.assertTrue(!mob.isPassenger(), "still in the air"))
                .thenExecute(() -> {
                    double height = mob.getY() - p.getY() - (roof ? 4 : 0);
                    h.assertTrue(height >= 3 && height <= 5, "let go at " + height);
                })
                .thenWaitUntil(() -> h.assertTrue(mob.justLanded(), "did not crouch"))
                .thenExecute(() -> {
                    Vec3 at = h.relativeVec(mob.position());
                    h.assertTrue(at.distanceTo(INSIDE.add(0, roof ? 4 : 0, 0)) < 1, "landed at " + at);
                    h.assertTrue(mob.getHealth() == mob.getMaxHealth(), "hurt by the fall");
                })
                .thenExecuteAfter(10, () -> {
                    h.assertFalse(mob.justLanded(), "did not get up");
                    ray.discard();
                    mob.discard();
                    other.discard();
                    TestPlayers.leave(p);
                }).thenSucceed();
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "ray-wall", skyAccess = true, timeoutTicks = 350)
    public static void turnsAlongTheWall(GameTestHelper h) {
        byWall(h, false);
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "ray-gap", skyAccess = true, timeoutTicks = 350)
    public static void movesOneColumnWhenNeitherWingFits(GameTestHelper h) {
        byWall(h, true);
    }

    private static void byWall(GameTestHelper h, boolean both) {
        ServerPlayer p = TestPlayers.fighter(h, INSIDE);
        List<BlockPos> wall = new ArrayList<>();
        for (int x : both ? new int[] {7, 9} : new int[] {9}) {
            for (BlockPos pos : BlockPos.betweenClosed(x, 0, 1, x, 9, 8)) wall.add(pos.immutable());
        }
        wall.forEach(pos -> h.setBlock(pos, Blocks.STONE));
        Ray ray = ray(h);
        Infected mob = waiting(h, InfectedTypes.SHAMBLER.get(), OUTSIDE);
        mob.startRiding(ray);
        h.startSequence()
                .thenWaitUntil(() -> h.assertFalse(mob.isPassenger(), "stuck over the wall"))
                .thenExecute(() -> {
                    Vec3 off = mob.position().subtract(p.position());
                    h.assertTrue(Math.abs(off.horizontalDistance() - (both ? 1 : 0)) < 0.1, "wrong column " + off);
                    h.assertTrue(Math.abs(off.y - (both ? 14.25 : 4.25)) < 0.1, "wrong release height " + off);
                    for (RayPart part : ray.getParts()) {
                        h.assertTrue(h.getLevel().noBlockCollision(ray, part.getBoundingBox()), "came down through the wall");
                    }
                    wall.forEach(pos -> h.setBlock(pos, Blocks.AIR));
                    ray.discard();
                    mob.discard();
                    TestPlayers.leave(p);
                }).thenSucceed();
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "ray-slab", skyAccess = true, timeoutTicks = 300)
    public static void dropsAboveTheActualSlabSurface(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, INSIDE);
        h.setBlock(new BlockPos(8, 3, 4), Blocks.STONE_SLAB);
        Ray ray = ray(h);
        Infected mob = waiting(h, InfectedTypes.SHAMBLER.get(), OUTSIDE);
        mob.startRiding(ray);
        h.startSequence()
                .thenWaitUntil(() -> h.assertFalse(mob.isPassenger(), "no drop"))
                .thenExecute(() -> {
                    h.assertTrue(mob.position().distanceTo(p.position().add(0, 3.5 + 4.25, 0)) < 0.1, "missed the slab");
                    mob.setNoAi(false);
                })
                .thenWaitUntil(() -> h.assertTrue(mob.justLanded(), "not on the roof"))
                .thenExecute(() -> {
                    h.assertTrue(Math.abs(mob.getY() - p.getY() - 3.5) < 0.01, "wrong roof height");
                    ray.discard();
                    mob.discard();
                    TestPlayers.leave(p);
                }).thenSucceed();
    }

    private static <T extends Entity> T reload(GameTestHelper h, EntityType<T> type, T original) {
        CompoundTag saved = original.saveWithoutId(new CompoundTag());
        original.discard();
        T copy = type.create(h.getLevel());
        copy.load(saved);
        h.assertTrue(h.getLevel().addFreshEntity(copy), "could not reload");
        return copy;
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "ray-landing", skyAccess = true, timeoutTicks = 300)
    public static void reloadDuringTheFallAndTheCrouch(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, INSIDE);
        Ray ray = ray(h);
        var type = InfectedTypes.SHAMBLER.get();
        Infected[] mob = {h.spawn(type, OUTSIDE)};
        mob[0].startRiding(ray);
        h.startSequence()
                .thenWaitUntil(() -> h.assertFalse(mob[0].isPassenger(), "no drop"))
                .thenExecuteAfter(3, () -> {
                    h.assertTrue(!mob[0].onGround() && mob[0].getDeltaMovement().y < 0, "not falling");
                    mob[0] = reload(h, type, mob[0]);
                })
                .thenWaitUntil(() -> h.assertTrue(mob[0].justLanded(), "did not crouch"))
                .thenExecuteAfter(3, () -> {
                    h.assertTrue(mob[0].getHealth() == mob[0].getMaxHealth(), "hurt by the fall");
                    mob[0] = reload(h, type, mob[0]);
                    h.assertTrue(mob[0].justLanded(), "lost the pose");
                })
                .thenExecuteAfter(6, () -> h.assertTrue(mob[0].justLanded(), "got up early"))
                .thenExecuteAfter(1, () -> {
                    h.assertFalse(mob[0].justLanded(), "started the crouch over");
                    mob[0].discard();
                    ray.discard();
                    TestPlayers.leave(p);
                }).thenSucceed();
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "ray-corner", skyAccess = true, timeoutTicks = 1500)
    public static void putsAsideOneItCannotLift(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, INSIDE);
        Infected trapped = waiting(h, InfectedTypes.SHAMBLER.get(), OUTSIDE);
        Infected next = waiting(h, InfectedTypes.RUNNER.get(), OUTSIDE.add(-5, 0, 0));
        List<BlockPos> walls = BlockPos.betweenClosedStream(7, 0, 12, 9, 5, 14)
                .filter(b -> b.getX() != 8 || b.getZ() != 13).map(BlockPos::immutable).toList();
        walls.forEach(b -> h.setBlock(b, Blocks.STONE));
        // With nobody to fetch it circles 18 blocks off: beyond the arena, where nothing moves unless the land there is kept.
        var level = h.getLevel();
        List<ChunkPos> forced = ChunkPos.rangeClosed(new ChunkPos(p.blockPosition()), 3).filter(c -> level.setChunkForced(c.x, c.z, true)).toList();
        Ray ray = ray(h);
        h.startSequence()
                .thenExecuteAfter(95, () -> h.assertTrue(ray.reaching() && !ray.isVehicle(), "gave up early"))
                .thenWaitUntil(() -> h.assertTrue(next.getVehicle() == ray, "never tried the runner"))
                .thenExecute(() -> {
                    h.assertTrue(ray.tickCount < 400, "took too long to switch");
                    walls.forEach(b -> h.setBlock(b, Blocks.AIR));
                    next.kill();
                })
                .thenWaitUntil(() -> h.assertTrue(trapped.getVehicle() == ray, "never tried again"))
                .thenExecute(() -> {
                    h.assertTrue(ray.tickCount >= 700, "tried again before thirty seconds");
                    forced.forEach(c -> level.setChunkForced(c.x, c.z, false));
                    ray.discard();
                    trapped.discard();
                    TestPlayers.leave(p);
                }).thenSucceed();
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "ray-fuse", skyAccess = true, timeoutTicks = 400)
    public static void leavesTheExplosiveOneBehind(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, INSIDE);
        Infected bomb = waiting(h, InfectedTypes.LUNGER.get(), OUTSIDE);
        Infected runner = waiting(h, InfectedTypes.RUNNER.get(), OUTSIDE.add(3, 0, 0));
        Ray ray = ray(h);
        h.onEachTick(() -> h.assertFalse(bomb.isPassenger(), "picked up a lunger"));
        h.succeedWhen(() -> {
            h.assertTrue(runner.getVehicle() == ray, "no runner");
            ray.discard();
            bomb.discard();
            runner.discard();
            TestPlayers.leave(p);
        });
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "ray-again", skyAccess = true, timeoutTicks = 500)
    public static void goesBackWhenThePassengerDies(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, INSIDE);
        Ray ray = ray(h);
        Infected first = waiting(h, InfectedTypes.SHAMBLER.get(), OUTSIDE);
        Infected next = waiting(h, InfectedTypes.RUNNER.get(), OUTSIDE.add(-3, 0, 0));
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(first.getVehicle() == ray, "did not fetch the first"))
                .thenExecute(() -> {
                    ray.hurt(ray.damageSources().generic(), 12);
                    h.assertTrue(first.isPassenger(), "a trunk hit shook it off");
                    first.hurt(first.damageSources().generic(), 100);
                })
                .thenWaitUntil(() -> h.assertTrue(next.getVehicle() == ray, "did not fetch the next"))
                .thenExecute(() -> {
                    ray.discard();
                    next.discard();
                    TestPlayers.leave(p);
                }).thenSucceed();
    }

    /** Pick the actual box from below as a projectile would. */
    private static void hit(GameTestHelper h, Ray ray, int index, float amount) {
        Vec3 at = ray.getParts()[index].position(), below = at.add(0, -3, 0);
        Arrow arrow = new Arrow(EntityType.ARROW, h.getLevel());
        arrow.setPos(below);
        arrow.setDeltaMovement(0, 4, 0);
        var hit = ProjectileUtil.getEntityHitResult(arrow, below, at, new AABB(below, at).inflate(1), Entity::isPickable, 100);
        h.assertTrue(hit != null && hit.getEntity() instanceof RayPart, "missed the part");
        hit.getEntity().hurt(h.getLevel().damageSources().arrow(arrow, null), amount);
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "ray-aim", skyAccess = true)
    public static void banditsAimInsideTheTrunk(GameTestHelper h) {
        Ray ray = ray(h);
        for (Marksmanship.Part part : Marksmanship.Part.values()) {
            h.assertTrue(ray.getBoundingBox().contains(Gunhand.point(ray, part)), "aim outside the trunk for " + part);
        }
        ray.discard();
        h.succeed();
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "ray-core", skyAccess = true)
    public static void theBellyBreaksAtFourteen(GameTestHelper h) {
        TestPlayers.onlooker(h);
        Ray ray = ray(h);
        hit(h, ray, 0, 6);
        h.assertTrue(ray.getHealth() == 24, "core did not take double");
        ray.invulnerableTime = 0;
        hit(h, ray, 0, 1);
        h.assertTrue(!ray.isAlive() && Ash.crumbling(ray), "core did not crumble");
        h.succeed();
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "ray-wing", skyAccess = true, timeoutTicks = 90)
    public static void aWingCostsItThePassengerThenItsLife(GameTestHelper h) {
        TestPlayers.onlooker(h);
        Ray ray = ray(h);
        Infected mob = waiting(h, InfectedTypes.SHAMBLER.get(), OUTSIDE);
        mob.startRiding(ray);
        ray.positionRider(mob);
        hit(h, ray, 2, 9);
        h.assertTrue(ray.lost(RayPart.LEFT) && ray.getHealth() == 31.5F && !mob.isPassenger(), "wing or passenger still on");
        mob.setPos(h.absoluteVec(OUTSIDE));
        h.startSequence()
                .thenExecuteAfter(39, () -> h.assertTrue(ray.isAlive(), "died before impact"))
                .thenWaitUntil(() -> h.assertTrue(!ray.isAlive(), "did not crash"))
                .thenExecute(() -> {
                    h.assertTrue(ray.tickCount >= 40 && ray.tickCount <= 60, "crashed at " + ray.tickCount);
                    h.assertTrue(ray.onGround() && Ash.crumbling(ray), "died in midair");
                    h.assertTrue(mob.getHealth() == mob.getMaxHealth(), "hurt the one below");
                    mob.discard();
                }).thenSucceed();
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "ray-both", skyAccess = true, timeoutTicks = 90)
    public static void bothWingsCanGoButTheFirstShooterGetsTheKill(GameTestHelper h) {
        ServerPlayer first = TestPlayers.fighter(h, INSIDE);
        ServerPlayer second = TestPlayers.fighter(h, INSIDE.add(2, 0, 0));
        Ray ray = ray(h);
        ray.getParts()[5].hurt(ray.damageSources().arrow(new Arrow(EntityType.ARROW, h.getLevel()), first), 9);
        ray.invulnerableTime = 0;
        ray.getParts()[2].hurt(ray.damageSources().arrow(new Arrow(EntityType.ARROW, h.getLevel()), second), 9);
        h.assertTrue(!ray.getParts()[5].isPickable() && !ray.getParts()[2].isPickable(), "wing still takes hits");
        Ray falling = reload(h, InfectedTypes.RAY.get(), ray);
        h.startSequence()
                .thenExecuteAfter(5, () -> {
                    h.assertTrue(falling.bank() < 0, "turned away from the first break");
                    h.assertTrue(!falling.getParts()[5].isPickable() && !falling.getParts()[2].isPickable(), "wing grew back");
                })
                .thenWaitUntil(() -> h.assertFalse(falling.isAlive(), "did not crash"))
                .thenExecute(() -> {
                    var source = falling.getLastDamageSource();
                    h.assertTrue(source != null && source.is(DamageTypes.FALL) && source.getEntity() == first, "wrong impact source");
                    h.assertTrue(first.getStats().getValue(Stats.CUSTOM, Stats.MOB_KILLS) == 1, "missing kill");
                    h.assertTrue(second.getStats().getValue(Stats.CUSTOM, Stats.MOB_KILLS) == 0, "credited the second shooter");
                    TestPlayers.leave(first);
                    TestPlayers.leave(second);
                }).thenSucceed();
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "ray-tower", skyAccess = true, timeoutTicks = 400)
    public static void climbsBeforeTheTower(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, INSIDE);
        for (int y = 0; y < 16; y++) h.setBlock(new BlockPos(8, y, 10), Blocks.STONE);
        Ray ray = ray(h);
        Infected mob = waiting(h, InfectedTypes.SHAMBLER.get(), OUTSIDE);
        mob.startRiding(ray);
        h.succeedWhen(() -> {
            Vec3 at = h.relativeVec(ray.position());
            h.assertTrue(at.z < 11 && at.z >= 10 && at.y >= 22, "missed clearance at " + at);
            ray.discard();
            mob.discard();
            for (int y = 0; y < 16; y++) h.setBlock(new BlockPos(8, y, 10), Blocks.AIR);
            TestPlayers.leave(p);
        });
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "ray-alone", timeoutTicks = 1650)
    public static void leavesAfterAMinuteEmpty(GameTestHelper h) {
        HordeGameTests.stage(h, (stage, p) -> {
            Ray ray = h.spawn(InfectedTypes.RAY.get(), HordeGameTests.OUTSIDE.add(0, 12, 0));
            stage.after.add(ray::discard);
            h.startSequence()
                    .thenExecuteAfter(1199, () -> stage.check(ray.isAlive() && ray.distanceTo(p) < 40, "left early"))
                    .thenWaitUntil(() -> h.assertTrue(ray.isRemoved(), "did not fly off"))
                    .thenExecute(() -> {
                        stage.check(ray.tickCount >= 1200 && ray.distanceTo(p) >= 64, "gone too soon");
                        stage.over();
                    }).thenSucceed();
        });
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "ray-horde", timeoutTicks = 1700)
    public static void twoComeBesideTheHordeAtSeventy(GameTestHelper h) {
        HordeGameTests.stage(h, (stage, p) -> {
            var level = h.getLevel();
            var chunk = level.getChunkAt(p.blockPosition());
            long day = level.getDayTime(), lived = chunk.getInhabitedTime();
            stage.after.add(() -> level.setDayTime(day));
            stage.after.add(() -> chunk.setInhabitedTime(lived));
            level.setDayTime(100 * 24000L);
            chunk.setInhabitedTime(10 * 72000L);
            boolean walking = MobsConfig.setSeenComingForTests(false);
            stage.after.add(() -> MobsConfig.setSeenComingForTests(walking));
            UUID id = HordeGameTests.request(h, p, 1, List.of(p.getUUID())).orElseThrow();
            // One who stands idle in the light so far off would be taken away by the game before the second ray comes.
            Hordes.of(id).getFirst().setPersistenceRequired();
            Hordes.of(id).getFirst().setNoAi(true);
            List<Ray> came = new ArrayList<>();
            stage.after.add(() -> came.forEach(Entity::discard));
            h.onEachTick(() -> {
                for (Ray ray : level.getEntitiesOfClass(Ray.class, p.getBoundingBox().inflate(80))) {
                    if (came.contains(ray)) continue;
                    came.add(ray);
                    double far = ray.position().subtract(p.position()).horizontalDistance();
                    stage.check(far >= 48 && far <= 64, "came from " + far);
                    ray.discard();
                }
            });
            h.runAfterDelay(310, () -> {
                stage.check(came.isEmpty(), "one came at sixty");
                chunk.setInhabitedTime(20 * 72000L);
            });
            h.runAfterDelay(350, () -> stage.check(came.size() == 1, "no first ray"));
            h.runAfterDelay(900, () -> stage.check(came.size() == 1, "second came early"));
            h.runAfterDelay(1550, () -> {
                stage.check(came.size() == 2, came.size() + " rays came");
                stage.check(Hordes.of(id).size() == 1 && Hordes.left(id) == 0, "the horde counts " + Hordes.of(id).size() + " here, " + Hordes.left(id) + " to come");
                stage.over();
                h.succeed();
            });
        });
    }
}

package dev.apoc.mobs.gametest;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.entity.Clump;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.entity.Ray;
import dev.apoc.mobs.horde.HordeCrowd;
import dev.apoc.mobs.horde.Hordes;
import dev.apoc.mobs.horde.Walkers;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class ClumpGameTests {
    private static final Vec3 YARD = new Vec3(8.5, 0, 4.5);

    private ClumpGameTests() {}

    private static Clump five(GameTestHelper h, Ray ray) {
        Clump clump = h.spawn(InfectedTypes.CLUMP.get(), YARD);
        clump.count(5);
        h.assertTrue(clump.startRiding(ray), "could not mount");
        ray.positionRider(clump);
        return clump;
    }

    private static List<Infected> near(GameTestHelper h, Vec3 at) {
        return h.getLevel().getEntitiesOfClass(Infected.class, AABB.ofSize(at, 10, 5, 10));
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "ray-egg", skyAccess = true)
    public static void aFreshRayHasItsLoad(GameTestHelper h) {
        for (MobSpawnType reason : List.of(MobSpawnType.SPAWN_EGG, MobSpawnType.COMMAND)) {
            Ray ray = InfectedTypes.RAY.get().spawn(h.getLevel(), h.absolutePos(new BlockPos(8, 0, 4)), reason);
            Entity load = ray.getFirstPassenger();
            h.assertTrue(load instanceof Clump c && c.count() == 2 || load instanceof Infected, "wrong first load");
            h.assertTrue(h.getLevel().getEntity(load.getUUID()) == load, "passenger not in the world");
            h.assertTrue(h.getLevel().noBlockCollision(load, load.getBoundingBox()), "buried the load");
            load.discard();
            ray.discard();
        }
        h.succeed();
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "clump-yard", skyAccess = true, timeoutTicks = 400)
    public static void fiveStandInsideTheWalls(GameTestHelper h) {
        for (BlockPos pos : BlockPos.betweenClosed(5, 0, 1, 11, 3, 7)) {
            if (pos.getX() == 5 || pos.getX() == 11 || pos.getZ() == 1 || pos.getZ() == 7) h.setBlock(pos.immutable(), Blocks.STONE);
        }
        ServerPlayer p = TestPlayers.fighter(h, YARD);
        Ray ray = RayGameTests.emptyRay(h);
        Clump clump = five(h, ray);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(clump.isRemoved(), "still wound up"))
                .thenExecute(() -> {
                    List<Infected> five = near(h, p.position());
                    h.assertTrue(five.size() == 5 && five.stream().map(Entity::blockPosition).distinct().count() == 5, "not five places");
                    for (Infected mob : five) {
                        h.assertTrue(mob.distanceTo(p) <= 2 && mob.onGround() && mob.justLanded(), "missed the yard");
                        h.assertTrue(!mob.isDormant() && p.position().equals(mob.lead()), "not after the player");
                        h.assertTrue(mob.getHealth() == mob.getMaxHealth(), "hurt in the fall");
                    }
                })
                .thenExecuteAfter(10, () -> {
                    h.assertTrue(near(h, p.position()).stream().noneMatch(Infected::justLanded), "still crouching");
                    ray.discard();
                    TestPlayers.leave(p);
                }).thenSucceed();
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "clump-roof", skyAccess = true, timeoutTicks = 750)
    public static void thePlayerUnderTheRoofComesBeforeTheLeader(GameTestHelper h) {
        for (BlockPos pos : BlockPos.betweenClosed(5, 3, 1, 11, 3, 7)) h.setBlock(pos.immutable(), Blocks.STONE);
        ServerPlayer p = TestPlayers.fighter(h, YARD);
        Ray ray = RayGameTests.emptyRay(h);
        Clump ball = five(h, ray);
        Vec3 roof = p.position().add(0, 4, 0), behind = p.position().add(30, 0, 0);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(ball.isRemoved(), "no drop"))
                .thenExecute(() -> {
                    ray.discard();
                    List<Infected> five = near(h, roof);
                    h.assertTrue(five.size() == 5, "missed the roof");
                    for (Infected mob : five) {
                        mob.setNoAi(true);
                        mob.followLeader(behind);
                        h.assertTrue(!mob.behindLeader() && p.position().equals(mob.lead()), "turned away during the crouch");
                    }
                    Infected lost = five.getFirst();
                    lost.dropLead();
                    lost.followLeader(behind);
                    h.assertTrue(lost.behindLeader() && behind.equals(lost.lead()), "kept a lost lead");
                })
                .thenExecuteAfter(395, () -> {
                    List<Infected> five = near(h, roof);
                    five.forEach(m -> m.followLeader(behind));
                    h.assertTrue(five.stream().filter(Infected::behindLeader).count() == 1, "gave up before twenty seconds");
                })
                .thenExecuteAfter(6, () -> {
                    List<Infected> five = near(h, roof);
                    five.forEach(m -> m.followLeader(behind));
                    h.assertTrue(five.size() == 5 && five.stream().allMatch(Infected::behindLeader), "still ignoring the leader");
                    five.forEach(Entity::discard);
                    TestPlayers.leave(p);
                }).thenSucceed();
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "clump-shot", skyAccess = true)
    public static void shotOutOfItsHandsTheyTakeTheFall(GameTestHelper h) {
        TestPlayers.onlooker(h);
        Ray ray = RayGameTests.emptyRay(h);
        Clump clump = five(h, ray);
        Vec3 at = clump.getBoundingBox().getCenter(), below = at.add(0, -3, 0);
        Arrow arrow = new Arrow(EntityType.ARROW, h.getLevel());
        arrow.setPos(below);
        var hit = ProjectileUtil.getEntityHitResult(arrow, below, at, new AABB(below, at).inflate(1), Entity::isPickable, 100);
        h.assertTrue(hit != null && hit.getEntity() == clump && clump.getHealth() == 40, "missed the ball");
        clump.hurt(clump.damageSources().arrow(arrow, null), 40);
        List<Infected> five = near(h, at);
        h.assertTrue(!ray.isVehicle() && five.size() == 5, "did not open in midair");
        ray.discard();
        h.startSequence().thenWaitUntil(() -> h.assertTrue(five.stream().allMatch(Entity::onGround), "still falling"))
                .thenExecute(() -> h.assertTrue(five.stream().allMatch(m -> m.getHealth() < m.getMaxHealth()), "landed unhurt"))
                .thenSucceed();
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "clump-falling", skyAccess = true)
    public static void shotOnTheWayDown(GameTestHelper h) {
        TestPlayers.onlooker(h);
        CompoundTag data = new CompoundTag();
        data.putString("id", "apoc_mobs:clump");
        data.putInt("count", 5);
        Clump clump = (Clump) EntityType.loadEntityRecursive(data, h.getLevel(), e -> e);
        clump.moveTo(h.absoluteVec(YARD.add(0, 9, 0)));
        h.getLevel().addFreshEntity(clump);
        h.startSequence().thenExecuteAfter(5, () -> {
            h.assertTrue(clump.getDeltaMovement().y < 0, "not falling");
            clump.hurt(clump.damageSources().arrow(new Arrow(EntityType.ARROW, h.getLevel()), null), 40);
            List<Infected> five = near(h, clump.position());
            h.assertTrue(five.size() == 5 && five.stream().noneMatch(Infected::justLanded), "not five in the air");
            five.forEach(Entity::discard);
        }).thenSucceed();
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "clump-blast", skyAccess = true)
    public static void aBlastReachesThoseInside(GameTestHelper h) {
        Clump clump = h.spawn(InfectedTypes.CLUMP.get(), YARD.add(0, 6, 0));
        clump.hurt(clump.damageSources().explosion(null, null), 44);
        List<Infected> two = near(h, clump.position());
        h.assertTrue(two.size() == 2 && two.stream().allMatch(m -> m.isAlive() && m.getHealth() < m.getMaxHealth()), "wrong blast damage");
        two.forEach(Entity::discard);
        h.succeed();
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "clump-blast-twice", skyAccess = true)
    public static void onlyTheUnabsorbedBlastGoesThrough(GameTestHelper h) {
        Clump clump = h.spawn(InfectedTypes.CLUMP.get(), YARD.add(0, 6, 0));
        clump.hurt(clump.damageSources().generic(), 10);
        h.assertTrue(clump.getHealth() == 30 && clump.invulnerableTime > 10, "no protection");
        clump.hurt(clump.damageSources().explosion(null, null), 44);
        List<Infected> two = near(h, clump.position());
        h.assertTrue(two.size() == 2, "did not open");
        for (Infected mob : two) {
            h.assertTrue(Math.abs(mob.getMaxHealth() - mob.getHealth() - 4) < 0.01, "passed on the first ten twice");
            mob.discard();
        }
        h.succeed();
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "clump-save", skyAccess = true, timeoutTicks = 350)
    public static void reloadCarriedAndFalling(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, YARD);
        Ray ray = RayGameTests.emptyRay(h);
        Clump clump = five(h, ray);
        clump.setHealth(23);
        Ray loaded = RayGameTests.reloadWithLoad(h, ray);
        Clump held = (Clump) loaded.getFirstPassenger();
        h.assertTrue(held != null && held.getUUID().equals(clump.getUUID()) && held.count() == 5, "lost the passenger");
        h.startSequence().thenWaitUntil(() -> h.assertFalse(held.isPassenger(), "no drop"))
                .thenExecuteAfter(3, () -> {
                    Clump falling = RayGameTests.reload(h, InfectedTypes.CLUMP.get(), held);
                    h.assertTrue(falling.getDeltaMovement().y < 0 && falling.getUUID().equals(clump.getUUID()), "not the same fall");
                    h.assertTrue(falling.count() == 5 && falling.getHealth() == 23, "lost count or health");
                })
                .thenWaitUntil(() -> h.assertTrue(near(h, p.position()).size() == 5, "did not open"))
                .thenExecute(() -> {
                    h.assertTrue(near(h, p.position()).stream().allMatch(m -> p.position().equals(m.lead())), "lost the player");
                    loaded.discard();
                    TestPlayers.leave(p);
                }).thenSucceed();
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "clump-water", skyAccess = true)
    public static void opensInWater(GameTestHelper h) {
        TestPlayers.onlooker(h);
        BlockPos pool = new BlockPos(8, 3, 4);
        h.setBlock(pool, Blocks.WATER);
        Clump clump = h.spawn(InfectedTypes.CLUMP.get(), pool);
        clump.count(8);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(clump.isRemoved(), "sank intact"))
                .thenExecute(() -> {
                    List<Infected> eight = near(h, h.absolutePos(pool).getCenter());
                    h.assertTrue(eight.size() == 8, "wrong number");
                    eight.forEach(Entity::discard);
                    h.setBlock(pool, Blocks.AIR);
                }).thenSucceed();
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "clump-last", timeoutTicks = 1300)
    public static void theLastOneKeepsTheHordeAlive(GameTestHelper h) {
        HordeGameTests.stage(h, 6, (stage, p) -> {
            UUID id = escort(stage, p, 2);
            h.startSequence().thenWaitUntil(() -> escort(h, p))
                    .thenExecute(() -> {
                        Ray ray = escort(h, p);
                        stage.after.add(ray::discard);
                        stage.check(ray.getFirstPassenger() instanceof Infected && Hordes.left(id) == 0, "not the last one");
                        stage.check(Hordes.of(id).size() == 1, "passenger counted twice");
                        Hordes.of(id).getFirst().kill();
                    })
                    .thenExecuteAfter(10, () -> stage.check(Hordes.active(id) && Hordes.of(id).isEmpty(), "lost the load"))
                    .thenWaitUntil(() -> h.assertTrue(Hordes.of(id).size() == 1 && Hordes.of(id).getFirst().onGround(), "no drop"))
                    .thenExecute(() -> {
                        stage.check(Hordes.left(id) == 0 && Hordes.of(id).getFirst().distanceTo(p) < 3, "wrong survivor");
                        Hordes.of(id).getFirst().kill();
                    })
                    .thenWaitUntil(() -> h.assertFalse(Hordes.active(id), "horde outlived the last one"))
                    .thenExecute(stage::over).thenSucceed();
        });
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "clump-escort", timeoutTicks = 1100)
    public static void shotDownItsLoadStillCounts(GameTestHelper h) {
        HordeGameTests.stage(h, 6, (stage, p) -> {
            UUID id = escort(stage, p, 20);
            HordeCrowd crowd = Hordes.crowd(id);
            h.startSequence().thenWaitUntil(() -> escort(h, p))
                    .thenExecute(() -> {
                        Ray ray = escort(h, p);
                        stage.after.add(ray::discard);
                        Hordes.of(id).getFirst().setNoAi(true);
                        Entity load = ray.getFirstPassenger();
                        stage.check(load instanceof Clump, "did not bring the clump");
                        int n = ((Clump) load).count();
                        stage.check(n == 2, "did not start small");
                        stage.check(Hordes.of(id).size() == 1 && Hordes.left(id) == 19 - n, "wrong count before drop");
                        stage.check(crowd.left() == 19 - n, "walkers not taken");
                        ray.getParts()[2].hurt(ray.damageSources().arrow(new Arrow(EntityType.ARROW, h.getLevel()), p), 9);
                        stage.check(!ray.isVehicle(), "held on");
                    })
                    .thenExecuteAfter(65, () -> {
                        stage.check(Hordes.of(id).size() + Hordes.left(id) == 20, "lost or duplicated the load");
                        stage.check(Hordes.of(id).stream().allMatch(m -> m.isAlive() && !m.isPassenger()), "still in the air");
                        stage.check(Hordes.of(id).stream().skip(1).allMatch(m -> m.getHealth() < m.getMaxHealth()), "no fall damage");
                        stage.over();
                    }).thenSucceed();
        });
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "ray-return", timeoutTicks = 1650)
    public static void backToTheMiddleForThree(GameTestHelper h) {
        HordeGameTests.stage(h, 6, (stage, p) -> {
            UUID id = escort(stage, p, 20);
            HordeCrowd crowd = Hordes.crowd(id);
            Vec3[] before = new Vec3[crowd.count()];
            h.startSequence().thenWaitUntil(() -> escort(h, p))
                    .thenExecute(() -> {
                        Ray ray = escort(h, p);
                        stage.after.add(ray::discard);
                        Hordes.of(id).getFirst().setNoAi(true);
                        Hordes.of(id).getFirst().setPersistenceRequired();
                        // Keep a second escort out of the count.
                        h.getLevel().getChunkAt(p.blockPosition()).setInhabitedTime(0);
                    })
                    .thenWaitUntil(() -> h.assertTrue(escort(h, p).reaching(), "never swept down"))
                    .thenExecute(() -> {
                        stage.check(Hordes.of(id).size() == 3 && Hordes.left(id) == 17, "wrong count after first drop");
                        Walkers.Walker w = new Walkers.Walker();
                        for (int i = 0; i < before.length; i++) {
                            if (crowd.walker(i, 0, w)) before[i] = new Vec3(w.x, w.y, w.z);
                        }
                    })
                    .thenWaitUntil(() -> h.assertTrue(escort(h, p).getFirstPassenger() instanceof Clump, "no second load"))
                    .thenExecute(() -> {
                        Clump ball = (Clump) escort(h, p).getFirstPassenger();
                        stage.check(ball.count() == 3 && Hordes.left(id) == 14 && crowd.left() == 14, "wrong second load");
                        checkNearest(stage, crowd, before, ball.position());
                    })
                    .thenWaitUntil(() -> h.assertTrue(Hordes.of(id).size() == 6, "second load not here"))
                    .thenExecute(() -> {
                        stage.check(Hordes.left(id) == 14, "count changed on release");
                        stage.over();
                    }).thenSucceed();
        });
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "ray-canopy", timeoutTicks = 1500)
    public static void aCoveredCrowdStillSuppliesTheRay(GameTestHelper h) {
        HordeGameTests.stage(h, 6, (stage, p) -> {
            UUID id = escort(stage, p, 20);
            HordeCrowd crowd = Hordes.crowd(id);
            h.startSequence().thenWaitUntil(() -> escort(h, p))
                    .thenExecute(() -> {
                        Ray ray = escort(h, p);
                        stage.after.add(ray::discard);
                        Hordes.of(id).getFirst().setNoAi(true);
                        Hordes.of(id).getFirst().setPersistenceRequired();
                        h.getLevel().getChunkAt(p.blockPosition()).setInhabitedTime(0);
                    })
                    .thenWaitUntil(() -> h.assertFalse(escort(h, p).isVehicle(), "no first drop"))
                    .thenExecute(() -> cover(stage, crowd))
                    .thenWaitUntil(() -> h.assertTrue(escort(h, p).getFirstPassenger() instanceof Clump, "gave up under cover"))
                    .thenExecute(() -> {
                        Ray ray = escort(h, p);
                        double far = ray.position().subtract(p.position()).horizontalDistance();
                        stage.check(far >= 48 && far <= 56, "did not fly out");
                        stage.check(((Clump) ray.getFirstPassenger()).count() == 3 && Hordes.left(id) == 14 && crowd.left() == 14, "wrong count");
                        stage.over();
                    }).thenSucceed();
        });
    }

    private static void cover(HordeGameTests.Stage stage, HordeCrowd crowd) {
        var level = stage.h.getLevel();
        var was = new HashMap<BlockPos, BlockState>();
        stage.after.add(() -> was.forEach((at, state) -> level.setBlock(at, state, Block.UPDATE_CLIENTS)));
        Walkers.Walker w = new Walkers.Walker();
        for (int i = 0; i < crowd.count(); i++) {
            if (!crowd.walker(i, 0, w)) continue;
            BlockPos at = BlockPos.containing(w.x, w.y + 4, w.z);
            was.putIfAbsent(at, level.getBlockState(at));
            level.setBlock(at, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        stage.check(!was.isEmpty(), "no walkers to cover");
    }

    private static void checkNearest(HordeGameTests.Stage stage, HordeCrowd crowd, Vec3[] before, Vec3 at) {
        Walkers.Walker w = new Walkers.Walker();
        double farthestTaken = 0, nearestLeft = Double.MAX_VALUE;
        int taken = 0;
        for (int i = 0; i < before.length; i++) {
            if (before[i] == null) continue;
            double distance = before[i].distanceTo(at);
            if (crowd.walker(i, 0, w)) nearestLeft = Math.min(nearestLeft, distance);
            else {
                taken++;
                farthestTaken = Math.max(farthestTaken, distance);
            }
        }
        // The nearest to the middle that has room above it; out of sight none is near.
        stage.check(nearestLeft < 5, "not down among the walkers, the next " + nearestLeft + " off");
        stage.check(taken == 3 && farthestTaken <= nearestLeft + 0.01, "took the wrong three");
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "ray-ground", timeoutTicks = 1500)
    public static void theLastTwoLeaveAndRejoinTheirHorde(GameTestHelper h) {
        HordeGameTests.stage(h, 6, (stage, p) -> {
            UUID id = escort(stage, p, 3);
            h.startSequence().thenWaitUntil(() -> escort(h, p))
                    .thenExecute(() -> {
                        Ray ray = escort(h, p);
                        stage.after.add(ray::discard);
                        stage.check(Hordes.left(id) == 0, "more still coming");
                        Hordes.of(id).getFirst().kill();
                    })
                    .thenWaitUntil(() -> h.assertTrue(Hordes.of(id).size() == 2, "no first delivery"))
                    .thenExecute(() -> {
                        int x = 10;
                        for (var mob : Hordes.of(id)) {
                            mob.setNoAi(true);
                            mob.moveTo(p.position().add(x, 0, 0));
                            mob.setOnGround(true);
                            x += 2;
                        }
                    })
                    .thenWaitUntil(() -> h.assertTrue(escort(h, p).getFirstPassenger() instanceof Clump, "not gathered"))
                    .thenExecuteAfter(10, () -> stage.check(Hordes.active(id) && Hordes.of(id).isEmpty(), "counted in both places"))
                    .thenWaitUntil(() -> h.assertTrue(Hordes.of(id).size() == 2, "lost the pair"))
                    .thenExecute(() -> {
                        stage.check(Hordes.of(id).stream().allMatch(m -> m.onGround() && m.distanceTo(p) < 3), "not back on the ground");
                        stage.over();
                    }).thenSucceed();
        });
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "ray-trips", timeoutTicks = 1700)
    public static void eachRayStartsSmallAndRemembersItsTrips(GameTestHelper h) {
        HordeGameTests.stage(h, 6, (stage, p) -> {
            boolean walking = MobsConfig.setSeenComingForTests(false);
            stage.after.add(() -> MobsConfig.setSeenComingForTests(walking));
            UUID id = escort(stage, p, 30);
            Hordes.of(id).getFirst().setNoAi(true);
            Hordes.of(id).getFirst().setPersistenceRequired();
            // Keep earlier arrivals from pushing the target while the ray is away.
            h.onEachTick(() -> Hordes.of(id).forEach(m -> m.setNoAi(true)));
            var sequence = h.startSequence().thenWaitUntil(() -> escort(h, p))
                    .thenExecute(() -> h.getLevel().getChunkAt(p.blockPosition()).setInhabitedTime(0));
            // Skip only the flight home. Let it drop, then fly out and get the next load itself.
            for (int wanted : new int[] {2, 3, 5, 8, 8}) {
                sequence.thenWaitUntil(() -> h.assertTrue(escort(h, p).isVehicle(), "did not bring " + wanted))
                        .thenExecute(() -> {
                            Ray ray = escort(h, p);
                            stage.after.add(ray::discard);
                            stage.check(ray.getFirstPassenger() instanceof Clump ball && ball.count() == wanted, "expected " + wanted);
                            double far = ray.position().subtract(p.position()).horizontalDistance();
                            stage.check(far >= 48 && far <= (wanted == 2 ? 64 : 56), "turned at " + far);
                            ray.moveTo(p.position().add(0, 6, 0));
                            ray.positionRider(ray.getFirstPassenger());
                        })
                        .thenWaitUntil(() -> h.assertFalse(escort(h, p).isVehicle(), "did not release"));
                if (wanted == 3) sequence.thenExecute(() -> {
                    Ray loaded = RayGameTests.reload(h, InfectedTypes.RAY.get(), escort(h, p));
                    stage.after.add(loaded::discard);
                });
            }
            sequence.thenExecute(() -> {
                stage.check(Hordes.left(id) == 3, "wrong number still coming");
                Ray fresh = InfectedTypes.RAY.get().spawn(h.getLevel(), p.blockPosition().above(8), MobSpawnType.COMMAND);
                Entity load = fresh.getFirstPassenger();
                stage.check(load instanceof Infected || load instanceof Clump ball && ball.count() == 2, "shared trips");
                load.discard();
                fresh.discard();
                stage.over();
            }).thenSucceed();
        });
    }

    /** Hold the ground arrivals at one, so every other arrival must have come by air. */
    private static UUID escort(HordeGameTests.Stage stage, ServerPlayer p, int size) {
        var level = stage.h.getLevel();
        var chunk = level.getChunkAt(p.blockPosition());
        long day = level.getDayTime(), lived = chunk.getInhabitedTime();
        int was = MobsConfig.setHordeHereForTests(1);
        stage.after.add(() -> MobsConfig.setHordeHereForTests(was));
        stage.after.add(() -> level.setDayTime(day));
        stage.after.add(() -> chunk.setInhabitedTime(lived));
        level.setDayTime(100 * 24000L);
        chunk.setInhabitedTime(20 * 72000L);
        // Draw a clump even for the horde with only one left.
        Hordes.setSeedForTests(12345);
        stage.after.add(() -> Hordes.setSeedForTests(null));
        UUID id = HordeGameTests.request(stage.h, p, size, List.of(p.getUUID())).orElseThrow();
        stage.check(!MobsConfig.seenComing() || Hordes.crowd(id) != null, "no road");
        return id;
    }

    private static Ray escort(GameTestHelper h, ServerPlayer p) {
        List<Ray> rays = h.getLevel().getEntitiesOfClass(Ray.class, p.getBoundingBox().inflate(80));
        h.assertTrue(!rays.isEmpty(), "no escort");
        return rays.getFirst();
    }
}

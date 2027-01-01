package dev.apoc.mobs.gametest;

import com.mojang.authlib.GameProfile;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.HordeService;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.ai.Breaking;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.gametest.HordeGameTests.Stage;
import dev.apoc.mobs.horde.HordeCrowd;
import dev.apoc.mobs.horde.HordeWay;
import dev.apoc.mobs.horde.HordeSea;
import dev.apoc.mobs.horde.Hordes;
import dev.apoc.mobs.horde.LoadedBlocks;
import dev.apoc.mobs.horde.Walkers;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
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

    @GameTest(template = MobsGameTests.ARENA, batch = "horde-bulwark-road", timeoutTicks = 700)
    public static void theLeaderIsThereBeforeTheFirstWalker(GameTestHelper h) {
        HordeGameTests.stage(h, 6, (stage, p) -> {
            p.setInvulnerable(false);
            HordeService.Request request = new HordeService.Request(p.blockPosition(), 10, 1, Optional.of(ApocMobs.id("season_end")), ApocMobs.id("gametest"));
            UUID id = Hordes.SERVICE.request(h.getLevel(), request, List.of(p.getUUID())).orElseThrow();
            HordeCrowd crowd = Hordes.crowd(id);
            Mob leader = Hordes.leader(id);
            stage.check(crowd != null && leader != null && Hordes.left(id) == 10 && crowd.count() == 10, "missing leader or walkers");
            double from = leader.distanceTo(p);
            stage.check(from < head(stage, crowd).distanceTo(p.position()) && from > 40, "not at the head of the road");
            Walkers way = crowd.way();
            double begun = way.along(leader.position());
            h.startSequence().thenExecuteAfter(60, () -> {
                stage.check(way.along(leader.position()) > begun + 1, "the leader stood still");
            }).thenExecuteAfter(300, () -> {
                // The way winds: how much nearer they are says little.
                double gone = way.along(leader.position()) - begun;
                stage.check(gone > 20, "the leader stopped on the way, " + gone + " along, " + leader.distanceTo(p) + " off");
                stage.check(crowd.isRemoved() || head(stage, crowd).distanceTo(p.position()) > leader.distanceTo(p) + 1, "they have passed their leader");
                stage.over();
            }).thenSucceed();
        });
    }

    /** A leader that gets no further holds them up for a while, not for good. */
    @GameTest(template = MobsGameTests.ARENA, batch = "horde-bulwark-stuck", timeoutTicks = 800)
    public static void theyPassALeaderThatIsStuck(GameTestHelper h) {
        HordeGameTests.stage(h, 6, (stage, p) -> {
            HordeService.Request request = new HordeService.Request(p.blockPosition(), 10, 1, Optional.of(ApocMobs.id("season_end")), ApocMobs.id("gametest"));
            UUID id = Hordes.SERVICE.request(h.getLevel(), request, List.of(p.getUUID())).orElseThrow();
            HordeCrowd crowd = Hordes.crowd(id);
            Mob leader = Hordes.leader(id);
            stage.check(crowd != null && leader != null, "missing leader or walkers");
            leader.setNoAi(true);
            Walkers way = crowd.way();
            double at = way.along(leader.position());
            h.startSequence().thenExecuteAfter(300, () -> stage.check(way.along(head(stage, crowd)) < at, "they did not wait for it"))
                    .thenExecuteAfter(360, () -> {
                        stage.check(way.along(head(stage, crowd)) > at + 5, "they still wait behind it");
                        stage.over();
                    }).thenSucceed();
        });
    }

    /** Refused the first place on the road, the leader takes the next. */
    @GameTest(template = MobsGameTests.ARENA, batch = "horde-bulwark-refused", timeoutTicks = 400)
    public static void theLeaderTakesTheNextPlace(GameTestHelper h) {
        HordeGameTests.stage(h, 6, (stage, p) -> {
            int[] refused = {0};
            Consumer<MobSpawnEvent.PositionCheck> veto = event -> {
                if (event.getEntity().getType() == InfectedTypes.BULWARK.get() && refused[0]++ < 3) event.setResult(MobSpawnEvent.PositionCheck.Result.FAIL);
            };
            NeoForge.EVENT_BUS.addListener(MobSpawnEvent.PositionCheck.class, veto);
            stage.after.add(() -> NeoForge.EVENT_BUS.unregister(veto));
            HordeService.Request request = new HordeService.Request(p.blockPosition(), 10, 1, Optional.of(ApocMobs.id("season_end")), ApocMobs.id("gametest"));
            UUID id = Hordes.SERVICE.request(h.getLevel(), request, List.of(p.getUUID())).orElseThrow();
            stage.check(refused[0] == 4 && Hordes.leader(id) != null, "no leader after " + refused[0] + " places");
            stage.over();
            h.succeed();
        });
    }

    /** A street full of barrels, no two blocks of it free: the leader stands on them. */
    @GameTest(template = MobsGameTests.ARENA, batch = "horde-bulwark-clutter", timeoutTicks = 400)
    public static void theLeaderStandsOnTheClutter(GameTestHelper h) {
        HordeGameTests.stage(h, 6, (stage, p) -> {
            ServerLevel level = h.getLevel();
            Map<BlockPos, BlockState> was = new HashMap<>();
            stage.after.add(() -> was.forEach((pos, state) -> level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE)));
            for (BlockPos at : BlockPos.betweenClosed(p.blockPosition().offset(-94, 0, -94), p.blockPosition().offset(94, 0, 94))) {
                if (Math.floorMod(at.getX(), 2) != 0 || Math.floorMod(at.getZ(), 2) != 0 || at.distSqr(p.blockPosition()) < 400 || !level.getBlockState(at).isAir()) continue;
                was.put(at.immutable(), level.getBlockState(at));
                level.setBlock(at, Blocks.BARREL.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
            HordeService.Request request = new HordeService.Request(p.blockPosition(), 10, 1, Optional.of(ApocMobs.id("season_end")), ApocMobs.id("gametest"));
            UUID id = Hordes.SERVICE.request(level, request, List.of(p.getUUID())).orElseThrow();
            Mob leader = Hordes.leader(id);
            stage.check(leader != null && level.noCollision(leader) && leader.getY() > p.getY() + 0.9, "no leader on the barrels: " + leader);
            stage.over();
            h.succeed();
        });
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
                BlockPos between = at.offset(9, 0, z);
                was.put(between, level.getBlockState(between));
                level.setBlockAndUpdate(between, Blocks.STONE.defaultBlockState());
                if (Math.abs(z) > 6) continue;
                for (int y = 0; y < 6; y++) {
                    BlockPos wall = at.offset(15, y, z);
                    was.put(wall, level.getBlockState(wall));
                    level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
                }
            }
            List<Walkers.Point> path = HordeWay.find(level, at, 0, null);
            stage.check(!path.isEmpty() && path.getFirst().x() > at.getX() + 40, "no road from the east");
            for (int x : List.of(4, 9)) {
                stage.check(path.stream().anyMatch(point -> Math.abs(point.x() - p.getX() - x) < 0.5 && point.y() == at.getY() + 1), "missed step at " + x);
            }
            stage.check(path.stream().allMatch(point -> point.y() <= at.getY() + 1), "over the roof");
            stage.check(path.stream().anyMatch(point -> Math.abs(point.x() - at.getX() - 15.5) <= 1.5 && Math.abs(point.z() - p.getZ()) > 6), "through the wall");
            BlockPos far = at.offset(16000, 0, 0);
            stage.check(!level.hasChunkAt(far) && HordeWay.find(level, far, 0, null).isEmpty() && !level.hasChunkAt(far), "loaded land to walk on");
            stage.over();
            h.succeed();
        });
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "horde-kerb", timeoutTicks = 400)
    public static void aKerbOnOneSideAndAWallOnTheOther(GameTestHelper h) {
        HordeGameTests.stage(h, 6, (stage, p) -> {
            ServerLevel level = h.getLevel();
            BlockPos middle = p.blockPosition().east(40);
            Map<BlockPos, BlockState> was = new HashMap<>();
            stage.after.add(() -> was.forEach((at, state) -> level.setBlockAndUpdate(at, state)));
            for (int x = -4; x <= 4; x++) {
                for (int y = 0; y <= 2; y++) {
                    BlockPos at = middle.offset(x, y, -3);
                    was.put(at, level.getBlockState(at));
                    level.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
                }
                BlockPos at = middle.offset(x, 0, 5);
                was.put(at, level.getBlockState(at));
                level.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
            }
            List<Walkers.Point> path = HordeWay.find(level, p.blockPosition(), 0, null);
            Walkers.Point point = path.stream().filter(q -> BlockPos.containing(q.x(), q.y(), q.z()).equals(middle)).findFirst().orElseThrow();
            stage.check(point.width(-1) == 7 && point.width(1) == 2, "one side cut off the other");
            stage.check(point.floor(-5) == middle.getY() + 1 && point.floor(-6) == middle.getY(), "missed the kerb");
            stage.over();
            h.succeed();
        });
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "horde-glass", timeoutTicks = 400)
    public static void noSpawnOnGlass(GameTestHelper h) {
        HordeGameTests.stage(h, (stage, p) -> {
            ServerLevel level = h.getLevel();
            Map<BlockPos, BlockState> was = new HashMap<>();
            stage.after.add(() -> was.forEach((pos, state) -> level.setBlockAndUpdate(pos, state)));
            BlockPos middle = p.blockPosition().below();
            for (BlockPos at : BlockPos.betweenClosed(middle.offset(-42, 0, -42), middle.offset(42, 0, 42))) {
                was.put(at.immutable(), level.getBlockState(at));
                level.setBlockAndUpdate(at, Blocks.GLASS.defaultBlockState());
            }
            stage.check(!HordeWay.find(level, p.blockPosition(), 0, null).isEmpty(), "no road over glass");
            stage.check(HordeGameTests.request(h, p, 20, List.of(p.getUUID())).isEmpty(), "accepted a horde with nowhere to spawn");
            stage.over();
            h.succeed();
        });
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "horde-unloaded-ray")
    public static void aShotDoesNotLoadLand(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos here = h.absolutePos(BlockPos.ZERO);
        int cx = here.getX() >> 4, cz = here.getZ() >> 4;
        while (level.getChunkSource().getChunkNow(cx, cz) != null) cx++;
        BlockPos far = new BlockPos(cx << 4, level.getMaxBuildHeight() - 1, here.getZ());
        Vec3 start = far.west(2).getCenter();
        var hit = new LoadedBlocks(level).clip(new ClipContext(start, start.add(40, 0, 0), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, new Arrow(EntityType.ARROW, level)));
        h.assertTrue(hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(far)
                && level.getChunkSource().getChunkNow(cx, cz) == null, "shot went into unloaded land");
        h.succeed();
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
                        stage.check(head(stage, crowd).distanceTo(from) > 3 && crowd.way().along(head(stage, crowd)) > crowd.way().along(from), "not coming closer");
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
                        stage.check(Hordes.crowd(id) == null, "still coming");
                        int off = h.getLevel().getEntitiesOfClass(HordeSea.class, p.getBoundingBox().inflate(128)).stream().mapToInt(sea -> sea.leavers().size()).sum();
                        stage.check(off >= 50, "of 57 walkers " + off + " turned to go");
                    })
                    .thenExecuteAfter(6, () -> {
                        stage.check(crowd.isRemoved(), "still walking");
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

    /** The only way in is a straight, one-block-wide bridge. The first rows are in line with the shot. */
    private static UUID bridge(Stage stage, ServerPlayer player) {
        // Where each walks is chance, and with it whom a shot or a blast finds.
        Hordes.setSeedForTests(6);
        stage.after.add(() -> Hordes.setSeedForTests(null));
        ServerLevel level = stage.h.getLevel();
        BlockPos start = player.blockPosition().above(3);
        Map<BlockPos, BlockState> was = new HashMap<>();
        stage.after.add(() -> was.forEach((at, state) -> level.setBlockAndUpdate(at, state)));
        for (int x = 0; x <= 90; x++) {
            BlockPos at = start.east(x);
            was.put(at, level.getBlockState(at));
            level.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
        }
        player.moveTo(Vec3.atBottomCenterOf(start.above()));
        return ask(stage, player);
    }

    private static Arrow shoot(Stage stage, UUID id, double speed, int pierce) {
        Arrow arrow = new Arrow(EntityType.ARROW, stage.h.getLevel());
        if (pierce > 0) {
            CompoundTag tag = arrow.saveWithoutId(new CompoundTag());
            tag.putByte("PierceLevel", (byte) pierce);
            arrow.load(tag);
        }
        arrow.setPos(head(stage, Hordes.crowd(id)).add(-4, 1, 0));
        arrow.setDeltaMovement(speed, 0, 0);
        stage.h.getLevel().addFreshEntity(arrow);
        stage.after.add(arrow::discard);
        return arrow;
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "horde-arrow-two-ticks", timeoutTicks = 400)
    public static void oneArrowOneWalker(GameTestHelper h) {
        HordeGameTests.stage(h, 7, (stage, p) -> {
            UUID id = bridge(stage, p);
            Arrow arrow = shoot(stage, id, 2.5, 0);
            h.startSequence().thenExecuteAfter(5, () -> {
                stage.check(arrow.isRemoved() && Hordes.of(id).size() == 1 && Hordes.left(id) == 59, "the second was behind the first: arrow gone " + arrow.isRemoved() + ", here " + Hordes.of(id) + ", left " + Hordes.left(id));
                stage.over();
            }).thenSucceed();
        });
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "horde-pierce", timeoutTicks = 400)
    public static void aPiercingArrowHitsTwoInOneTick(GameTestHelper h) {
        HordeGameTests.stage(h, 7, (stage, p) -> {
            UUID id = bridge(stage, p);
            shoot(stage, id, 8, 1);
            h.startSequence().thenExecuteAfter(5, () -> {
                List<Mob> here = Hordes.of(id);
                // The foremost may walk beside the arrow's line.
                stage.check(here.size() == 2 && Hordes.left(id) == 58 && here.stream().allMatch(m -> m.getHealth() < m.getMaxHealth()),
                        "the arrow did not pierce two: " + here + ", " + Hordes.left(id) + " left");
                stage.over();
            }).thenSucceed();
        });
    }

    /** Check the individual packets as well as a fresh pairing after vanilla cached the starting state. */
    @GameTest(template = MobsGameTests.ARENA, batch = "horde-sync", timeoutTicks = 400)
    public static void observersGetTheStopAndTheMissingWalker(GameTestHelper h) {
        HordeGameTests.stage(h, 7, (stage, p) -> {
            int was = MobsConfig.setHordeHereForTests(1);
            stage.after.add(() -> MobsConfig.setHordeHereForTests(was));
            UUID id = bridge(stage, p);
            HordeCrowd crowd = Hordes.crowd(id);
            // Keep this observer outside vanilla tracking. Only the crowd can send it changes.
            ServerLevel level = h.getLevel();
            var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "observer"), false);
            ServerPlayer observer = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
            List<ClientboundSetEntityDataPacket> packets = new ArrayList<>();
            new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), observer, cookie) {
                @Override
                public void send(Packet<?> packet) {
                    if (packet instanceof ClientboundSetEntityDataPacket data && data.id() == crowd.getId()) packets.add(data);
                }
            };
            HordeCrowd copy = new HordeCrowd(InfectedTypes.HORDE_CROWD.get(), level);
            copy.getEntityData().assignValues(crowd.getEntityData().getNonDefaultValues());
            crowd.startSeenByPlayer(observer);
            shoot(stage, id, 5, 0);
            h.startSequence().thenExecuteAfter(12, () -> {
                Walkers.Walker one = new Walkers.Walker();
                stage.check(crowd.first() == 1 && crowd.walker(1, 0, one) && !one.walking, "server did not stop");
                for (var data : packets) copy.getEntityData().assignValues(data.packedItems());
                stage.check(copy.first() == 1, "observer missed the shot");
                stage.check(copy.walker(1, 0, one), "observer lost the new head");
                stage.check(!one.walking, "observer missed the stop");
                stage.check(head(stage, copy).distanceTo(head(stage, crowd)) < 0.001, "observer kept walking");
                crowd.stopSeenByPlayer(observer);
                packets.clear();
                crowd.startSeenByPlayer(observer);
                stage.check(packets.stream().anyMatch(data -> data.packedItems().equals(crowd.getEntityData().getNonDefaultValues())),
                        "new observer got stale pairing data");
                crowd.stopSeenByPlayer(observer);
                stage.over();
            }).thenSucceed();
        });
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "horde-resume", timeoutTicks = 400)
    public static void anEmptyRoadStartsAgain(GameTestHelper h) {
        HordeGameTests.stage(h, 7, (stage, p) -> {
            int was = MobsConfig.setHordeHereForTests(1);
            stage.after.add(() -> MobsConfig.setHordeHereForTests(was));
            UUID id = bridge(stage, p);
            HordeCrowd crowd = Hordes.crowd(id);
            shoot(stage, id, 5, 0);
            Walkers.Walker one = new Walkers.Walker();
            h.startSequence().thenExecuteAfter(80, () -> {
                Vec3 at = head(stage, crowd);
                stage.check(crowd.walker(crowd.first(), 0, one) && !one.walking, "not stopped");
                h.getLevel().explode(null, at.x + 4, at.y + 1, at.z, 4, Level.ExplosionInteraction.NONE);
                // One that would stand in another turns real only with the next.
                for (int i = 0; i < 3 && crowd.walker(crowd.first(), 0, one); i++) h.getLevel().explode(null, one.x, one.y + 1, one.z, 4, Level.ExplosionInteraction.NONE);
                stage.check(crowd.first() >= 9 && !crowd.walker(crowd.first(), 0, one), "the road was not emptied: " + crowd.first() + " gone, " + Hordes.of(id).size() + " here");
                Hordes.of(id).forEach(Mob::discard);
            }).thenExecuteAfter(40, () -> {
                stage.check(crowd.walker(crowd.first(), 0, one) && one.walking, "the next row never entered");
                stage.over();
            }).thenSucceed();
        });
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "horde-near-walker", timeoutTicks = 400)
    public static void aWalkerStillInReachKeepsTheHorde(GameTestHelper h) {
        HordeGameTests.stage(h, 7, (stage, p) -> {
            UUID id = bridge(stage, p);
            HordeCrowd crowd = Hordes.crowd(id);
            shoot(stage, id, 5, 0);
            h.startSequence().thenExecuteAfter(6, () -> {
                Mob mob = Hordes.of(id).getFirst();
                mob.setNoAi(true);
                mob.moveTo(p.position().add(88, 0, 0));
                p.moveTo(p.position().add(-52, 0, 0));
                stage.check(mob.distanceTo(p) > 128 && head(stage, crowd).distanceTo(p.position()) < 128, "bad separation");
            }).thenExecuteAfter(10, () -> {
                stage.check(Hordes.crowd(id) == crowd && !crowd.isRemoved(), "near walkers abandoned the player");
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

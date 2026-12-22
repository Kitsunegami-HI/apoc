package dev.apoc.anomaly.gametest;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.field.About;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.anomaly.marker.AnomalyMarkerBlockEntity;
import dev.apoc.anomaly.marker.MarkerBlock;
import dev.apoc.anomaly.marker.MarkerBlockEntity;
import dev.apoc.anomaly.marker.Markers;
import dev.apoc.anomaly.marker.RelicMarkerBlockEntity;
import dev.apoc.anomaly.relic.LyingRelic;
import dev.apoc.anomaly.relic.Relics;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.BuildingQuery;
import dev.apoc.lib.service.RegionQuery;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The markers buildings bring anomalies and relics with. */
@GameTestHolder(ApocAnomaly.MODID)
@PrefixGameTestTemplate(false)
public final class MarkerGameTests {
    private static final String ROOM = "gametest/field", DRAWN = "apoc_anomaly_drawn", TAKEN = "apoc_anomaly_taken";

    /** A building of one block, as apoc-raid would tell of it, and where its time is told. */
    private static final BlockPos HOME = new BlockPos(20_000, 0, 20_000);
    private static @Nullable BlockPos building;

    static {
        BuildingQuery.add((level, pos) -> pos.equals(building) ? Optional.of(new BuildingQuery.Building(ApocAnomaly.id("gametest"), HOME, HOME.asLong(), false)) : Optional.empty());
    }

    @AfterBatch(batch = DRAWN)
    public static void restoreDrawn(ServerLevel level) {
        MarkerBlockEntity.setRegionsForTests(null);
        building = null;
    }

    @AfterBatch(batch = TAKEN)
    public static void restoreTaken(ServerLevel level) {
        MarkerBlockEntity.setRegionsForTests(null);
    }

    /** Puts a marker down as a template does: its state, then its data. */
    private static <T extends MarkerBlockEntity> T put(GameTestHelper h, BlockPos at, BlockState state, String data) {
        return put(h.getLevel(), h.absolutePos(at), state, data);
    }

    private static <T extends MarkerBlockEntity> T put(ServerLevel level, BlockPos p, BlockState state, String data) {
        level.setBlock(p, state, Block.UPDATE_CLIENTS);
        @SuppressWarnings("unchecked") T marker = (T) level.getBlockEntity(p);
        marker.loadWithComponents(parse(data), level.registryAccess());
        return marker;
    }

    private static CompoundTag parse(String data) {
        try {
            return TagParser.parseTag(data);
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new IllegalArgumentException(data, e);
        }
    }

    /** All that a marker's data says of other places turns with the building, all four ways. */
    @GameTest(template = ROOM, timeoutTicks = 40)
    public static void whatAMarkerSaysTurnsWithIt(GameTestHelper h) {
        String data = "{anomaly:\"apoc_anomaly:crusher\",radius:0.5f,at:[1.0d,0.5d,-2.0d],route:[[0.0d,1.0d,-3.0d],[2.0d,1.0d,0.0d]],exit:{at:[0.0d,0.0d,4.0d],turn:90.0f},area:[I;0]}"
                .replace(",area:[I;0]", ",area:[[I;-1,0,-3],[I;1,2,-1]]");
        BlockPos[] at = {new BlockPos(4, 2, 4), new BlockPos(12, 2, 4), new BlockPos(12, 2, 12), new BlockPos(4, 2, 12)};
        AnomalyMarkerBlockEntity[] markers = new AnomalyMarkerBlockEntity[4];
        for (int i = 0; i < 4; i++) markers[i] = put(h, at[i], Markers.ANOMALY.get().defaultBlockState().rotate(h.getLevel(), h.absolutePos(at[i]), Rotation.values()[i]), data);
        h.runAfterDelay(3, () -> {
            for (int i = 0; i < 4; i++) {
                AnomalyEntity one = markers[i].one();
                h.assertTrue(one != null, "nothing came of the marker turned " + Rotation.values()[i]);
                Vec3 from = Vec3.atBottomCenterOf(markers[i].getBlockPos());
                BlockPos ahead = BlockPos.ZERO.offset(0, 0, -1).rotate(Rotation.values()[i]), right = BlockPos.ZERO.offset(1, 0, 0).rotate(Rotation.values()[i]);
                Vec3 a = Vec3.atLowerCornerOf(ahead), r = Vec3.atLowerCornerOf(right);
                h.assertTrue(near(one.position(), from.add(a.scale(2)).add(r).add(0, 0.5, 0)), "turned " + i + " it is at " + one.position().subtract(from));
                h.assertTrue(near(one.placement().route().get(0), from.add(a.scale(3)).add(0, 1, 0)) && near(one.placement().route().get(1), from.add(r.scale(2)).add(0, 1, 0)), "its route turned " + i);
                h.assertTrue(near(one.placement().exit().orElseThrow().at(), from.add(a.scale(-4))) && one.placement().exit().get().turn() == 90, "its exit turned " + i);
                AABB area = one.placement().area().orElseThrow();
                h.assertTrue(near(area.getCenter(), from.add(a.scale(2)).add(0, 1.5, 0)) && Math.abs(area.getXsize() - 3) < 1.0e-6 && Math.abs(area.getYsize() - 3) < 1.0e-6 && Math.abs(area.getZsize() - 3) < 1.0e-6,
                        "its area turned " + i + ": " + area.move(from.scale(-1)));
                h.assertTrue(one.shape().radius() == 0.5f && !one.shouldBeSaved(), "its radius, or it is saved");
            }
            for (BlockPos p : at) h.setBlock(p, Blocks.AIR);
        });
        h.runAfterDelay(6, () -> {
            for (AnomalyMarkerBlockEntity m : markers) h.assertTrue(m.one() == null, "its marker gone, it is still there");
            h.succeed();
        });
    }

    /**
     * A grounded column stands on what is straight below its marker, under leaves but on water, and its top is where its marker
     * has it, whatever is below; and takes whoever is at its foot up there.
     */
    @GameTest(template = ROOM, skyAccess = true, timeoutTicks = 160)
    public static void aGroundedColumnReachesTheGround(GameTestHelper h) {
        ServerPlayer p = TestPlayers.join(h, new Vec3(1.5, 2, 14.5));
        h.setBlock(new BlockPos(4, 4, 4), Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
        h.setBlock(new BlockPos(12, 1, 4), Blocks.WATER);
        h.setBlock(new BlockPos(4, 2, 12), Blocks.STONE);
        String column = "{anomaly:\"apoc_anomaly:inverted_column\",at:[0.0d,0.0d,0.0d],radius:1.2f,height:2.0f,grounded:1b}";
        BlockState state = Markers.ANOMALY.get().defaultBlockState();
        AnomalyMarkerBlockEntity leaves = put(h, new BlockPos(4, 12, 4), state, column), water = put(h, new BlockPos(12, 12, 4), state, column),
                stone = put(h, new BlockPos(4, 12, 12), state, column.replace("height:2.0f,", "")), not = put(h, new BlockPos(12, 12, 12), state, column.replace(",grounded:1b", ""));
        Pig pig = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(12, 2, 4));
        double floor = h.absoluteVec(new Vec3(0, 2, 0)).y;
        h.startSequence()
                .thenExecuteAfter(3, () -> {
                    float own = stone.one().kind().shape().height();
                    h.assertTrue(leaves.one().getY() == floor && leaves.one().bounds().maxY == floor + 12, "under leaves it goes from " + (leaves.one().getY() - floor) + " to " + (leaves.one().bounds().maxY - floor));
                    h.assertTrue(water.one().getY() == floor && water.one().bounds().maxY == floor + 12, "over water it goes from " + (water.one().getY() - floor) + " to " + (water.one().bounds().maxY - floor));
                    h.assertTrue(stone.one().getY() == floor + 1 && stone.one().bounds().maxY == floor + 10 + own, "as high as its kind it goes from " + (stone.one().getY() - floor) + " to " + (stone.one().bounds().maxY - floor));
                    h.assertTrue(not.one().getY() == floor + 10 && not.one().bounds().maxY == floor + 12, "not grounded it goes from " + (not.one().getY() - floor) + " to " + (not.one().bounds().maxY - floor));
                })
                .thenExecuteAfter(80, () -> {
                    h.assertTrue(Math.abs(pig.getY() - floor - 11.5) < 0.1, "at its foot a pig is up by " + (pig.getY() - floor));
                    for (AnomalyMarkerBlockEntity m : List.of(leaves, water, stone, not)) h.getLevel().setBlockAndUpdate(m.getBlockPos(), Blocks.AIR.defaultBlockState());
                    TestPlayers.leave(p);
                })
                .thenSucceed();
    }

    private static boolean near(Vec3 a, Vec3 b) {
        return a.distanceToSqr(b) < 1.0e-6;
    }

    /** What a marker brings is drawn anew once the map has refreshed where the time of its building is told, but not with somebody near. */
    @GameTest(template = ROOM, batch = DRAWN, timeoutTicks = 250)
    public static void drawnAnewEachRefresh(GameTestHelper h) {
        TestPlayers.leaveAll(h.getLevel().getServer());
        AtomicLong epoch = new AtomicLong(5), elsewhere = new AtomicLong(5);
        MarkerBlockEntity.setRegionsForTests((level, pos) -> new RegionQuery.Info(0, 0, 1, Optional.empty(), SurgePhase.CALM, false, (pos.equals(HOME) ? epoch : elsewhere).get()));
        building = h.absolutePos(new BlockPos(8, 2, 8));
        AnomalyMarkerBlockEntity marker = put(h, new BlockPos(8, 2, 8), Markers.ANOMALY.get().defaultBlockState(),
                "{anomaly:[{id:\"apoc_anomaly:crusher\",weight:1}]}");
        AnomalyMarkerBlockEntity never = put(h, new BlockPos(3, 2, 3), Markers.ANOMALY.get().defaultBlockState(), "{anomaly:\"apoc_anomaly:crusher\",chance:0.0f}");
        AnomalyMarkerBlockEntity wrong = put(h, new BlockPos(3, 2, 13), Markers.ANOMALY.get().defaultBlockState(), "{anomaly:\"apoc_anomaly:no_such_thing\"}");
        AtomicReference<AnomalyEntity> first = new AtomicReference<>();
        AtomicReference<ServerPlayer> player = new AtomicReference<>();
        h.startSequence()
                .thenExecuteAfter(3, () -> {
                    first.set(marker.one());
                    h.assertTrue(first.get() != null && never.one() == null && wrong.one() == null, "came: " + marker.one() + ", " + never.one() + ", " + wrong.one());
                })
                .thenExecuteAfter(45, () -> {
                    h.assertTrue(marker.one() == first.get(), "another came with no refresh");
                    elsewhere.set(6);
                })
                .thenExecuteAfter(45, () -> {
                    h.assertTrue(marker.one() == first.get(), "another came with a refresh where it is, not at its building's home");
                    player.set(TestPlayers.join(h, new Vec3(14.5, 2, 14.5)));
                    epoch.set(6);
                })
                .thenExecuteAfter(45, () -> {
                    h.assertTrue(marker.one() == first.get(), "it changes with somebody looking on");
                    TestPlayers.leave(player.get());
                })
                .thenExecuteAfter(45, () -> h.assertTrue(marker.one() != null && marker.one() != first.get() && first.get().isRemoved(), "not drawn anew after a refresh"))
                .thenSucceed();
    }

    /** A relic hangs where its marker is until somebody takes it; then there is none till the map has refreshed, loaded again or not. */
    @GameTest(template = ROOM, batch = TAKEN, timeoutTicks = 200)
    public static void aRelicIsTakenOnce(GameTestHelper h) {
        TestPlayers.leaveAll(h.getLevel().getServer());
        AtomicLong epoch = new AtomicLong(5);
        MarkerBlockEntity.setRegionsForTests((level, pos) -> new RegionQuery.Info(0, 0, 1, Optional.empty(), SurgePhase.CALM, false, epoch.get()));
        BlockPos at = new BlockPos(8, 4, 8);
        RelicMarkerBlockEntity[] marker = {put(h, at, Markers.RELIC.get().defaultBlockState().setValue(MarkerBlock.FACING, Direction.WEST), "{}")};
        ServerPlayer p = TestPlayers.join(h, new Vec3(14.5, 2, 14.5));
        h.startSequence()
                .thenExecuteAfter(3, () -> {
                    LyingRelic one = marker[0].one();
                    h.assertTrue(one != null && Relics.of(one.getItem()) != null && !one.shouldBeSaved(), "there is " + one);
                    // As when its chunk is loaded again.
                    marker[0] = again(h, at, marker[0]);
                })
                .thenExecuteAfter(25, () -> {
                    LyingRelic one = marker[0].one();
                    h.assertTrue(one != null && h.getLevel().getEntitiesOfClass(LyingRelic.class, new AABB(one.blockPosition()).inflate(4)).size() == 1, "loaded again, there is " + one);
                    h.assertTrue(near(one.position(), Vec3.atBottomCenterOf(h.absolutePos(at)).add(0, 0.35, 0)), "it does not hang still: " + one.position());
                    one.playerTouch(p);
                    h.assertTrue(p.getInventory().contains(s -> Relics.of(s) != null) && one.isRemoved(), "it cannot be picked up");
                    marker[0] = again(h, at, marker[0]);
                })
                .thenExecuteAfter(25, () -> {
                    h.assertTrue(marker[0].one() == null, "taken, it is there again");
                    epoch.set(6);
                    TestPlayers.leave(p);
                })
                .thenExecuteAfter(25, () -> {
                    h.assertTrue(marker[0].one() != null, "none after a refresh");
                    h.setBlock(at, Blocks.AIR);
                })
                .thenExecuteAfter(3, () -> h.assertTrue(h.getLevel().getEntitiesOfClass(LyingRelic.class, new AABB(h.absolutePos(at)).inflate(4)).isEmpty(), "its marker gone, it is still there"))
                .thenSucceed();
    }

    /**
     * What markers bring is known of again when its chunk comes back into view, though nothing is loaded for it, and is gone
     * as its chunk is.
     */
    @GameTest(template = "gametest/empty", batch = "apoc_anomaly_out_of_view", timeoutTicks = 600)
    public static void knownOfAgainBackInView(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        // Far from every test: its chunk, and one that keeps it loaded without its being in view.
        ChunkPos there = new ChunkPos(h.absolutePos(BlockPos.ZERO).offset(0, 0, 3200)), by = new ChunkPos(there.x + 4, there.z);
        BlockPos at = there.getBlockAt(8, h.absolutePos(BlockPos.ZERO).getY() + 3, 8), hangs = at.offset(0, 0, 4);
        level.setChunkForced(there.x, there.z, true);
        level.setChunkForced(by.x, by.z, true);
        AtomicReference<AnomalyMarkerBlockEntity> marker = new AtomicReference<>();
        AtomicReference<RelicMarkerBlockEntity> relic = new AtomicReference<>();
        AtomicReference<AnomalyEntity> one = new AtomicReference<>();
        AtomicReference<LyingRelic> lies = new AtomicReference<>();
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(level.isPositionEntityTicking(at), "not loaded"))
                .thenExecute(() -> {
                    marker.set(put(level, at, Markers.ANOMALY.get().defaultBlockState(), "{anomaly:\"apoc_anomaly:crusher\"}"));
                    relic.set(put(level, hangs, Markers.RELIC.get().defaultBlockState(), "{}"));
                })
                .thenWaitUntil(() -> h.assertTrue(marker.get().one() != null && relic.get().one() != null, "nothing came"))
                .thenExecuteAfter(2, () -> {
                    one.set(marker.get().one());
                    lies.set(relic.get().one());
                    h.assertTrue(known(level, one.get(), lies.get()), "not known of");
                    level.setChunkForced(there.x, there.z, false);
                })
                .thenWaitUntil(() -> h.assertTrue(!About.in(level).contains(one.get()), "still in view"))
                .thenExecuteAfter(5, () -> {
                    h.assertTrue(!one.get().isRemoved() && !marker.get().isRemoved(), "its chunk was unloaded, which is another matter");
                    level.setChunkForced(there.x, there.z, true);
                })
                .thenWaitUntil(() -> h.assertTrue(level.isPositionEntityTicking(at), "not back"))
                .thenExecuteAfter(3, () -> {
                    h.assertTrue(marker.get().one() == one.get() && relic.get().one() == lies.get(), "others came");
                    h.assertTrue(known(level, one.get(), lies.get()), "back in view, not known of");
                    level.setChunkForced(there.x, there.z, false);
                    level.setChunkForced(by.x, by.z, false);
                })
                .thenWaitUntil(() -> h.assertTrue(marker.get().isRemoved(), "still loaded"))
                .thenExecute(() -> h.assertTrue(one.get().isRemoved() && lies.get().isRemoved(), "its chunk is unloaded, and it is not gone"))
                .thenSucceed();
    }

    private static boolean known(ServerLevel level, AnomalyEntity one, LyingRelic lies) {
        Relics.look(level.getServer(), false);
        return About.in(level).contains(one) && Relics.sources().stream().anyMatch(s -> s.at() == lies);
    }

    /** The marker at {@code at} taken out and put in again with what it saves. */
    private static RelicMarkerBlockEntity again(GameTestHelper h, BlockPos at, RelicMarkerBlockEntity marker) {
        CompoundTag saved = marker.saveWithFullMetadata(h.getLevel().registryAccess());
        BlockState state = marker.getBlockState();
        h.getLevel().setBlock(h.absolutePos(at), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        return put(h, at, state, saved.toString());
    }
}

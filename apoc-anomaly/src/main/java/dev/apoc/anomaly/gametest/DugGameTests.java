package dev.apoc.anomaly.gametest;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.anomaly.field.Placement;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The structures dug into the ground, as they are built and turned any way: their ways through, where nobody gets on foot, lead somewhere. */
@GameTestHolder(ApocAnomaly.MODID)
@PrefixGameTestTemplate(false)
public final class DugGameTests {
    /** They are larger than a test's room: over it, where there is nothing, and in a batch of their own. */
    private static final String BATCH = "apoc_anomaly_dug";
    private static final int OVER = 60;
    /** A test's server does a tick in under a millisecond, and chunks take a tenth of a second to tick, longer on a busy machine. */
    private static final int TIMEOUT = 12000;

    private DugGameTests() {}

    /** One of them put down. */
    private record Built(ServerLevel level, StructureTemplate template, BlockPos zero, Rotation turn) {
        static Built of(GameTestHelper h, String name, Rotation turn) {
            ResourceLocation id = ApocAnomaly.id(name);
            StructureTemplate template = h.getLevel().getStructureManager().get(id).orElseThrow();
            BlockPos zero = template.getZeroPositionWithTransform(h.absolutePos(new BlockPos(0, OVER, 0)), Mirror.NONE, turn);
            template.placeInWorld(h.getLevel(), zero, zero, new StructurePlaceSettings().setRotation(turn), h.getLevel().getRandom(), Block.UPDATE_CLIENTS);
            Built built = new Built(h.getLevel(), template, zero, turn);
            built.keep(true);
            return built;
        }

        /** Where a place in it, as its script writes them, is in the world. */
        Vec3 at(double x, double y, double z) {
            return StructureTemplate.transform(new Vec3(x, y, z), Mirror.NONE, turn, BlockPos.ZERO).add(Vec3.atLowerCornerOf(zero));
        }

        AABB box() {
            Vec3i size = template.getSize();
            return new AABB(at(0, 0, 0), at(size.getX(), size.getY(), size.getZ())).inflate(1);
        }

        /** It reaches further than the test's own chunks, and an anomaly does nothing where nothing ticks. */
        private void keep(boolean on) {
            ChunkPos.rangeClosed(new ChunkPos(BlockPos.containing(box().getMinPosition())), new ChunkPos(BlockPos.containing(box().getMaxPosition())))
                    .forEach(c -> level.setChunkForced(c.x, c.z, on));
        }

        List<AnomalyEntity> all(String kind) {
            return level.getEntitiesOfClass(AnomalyEntity.class, box(), e -> e.kindId().equals(ApocAnomaly.MODID + ":" + kind));
        }

        /** Chunks take as long as they take to be there and tick, in which a test's server has done many a tick; and none goes on with nobody about. */
        void goesOn(GameTestHelper h, ServerPlayer p, int anomalies) {
            TestPlayers.stays(p);
            List<AnomalyEntity> all = level.getEntitiesOfClass(AnomalyEntity.class, box());
            h.assertTrue(all.size() == anomalies && all.stream().allMatch(AnomalyEntity::watched), all.stream().filter(AnomalyEntity::watched).count() + " of its " + anomalies + " anomalies are going");
        }

        void away() {
            level.getEntitiesOfClass(Entity.class, box(), e -> !(e instanceof ServerPlayer)).forEach(Entity::discard);
            for (BlockPos p : BlockPos.betweenClosedStream(box()).map(BlockPos::immutable).toList()) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            level.getEntitiesOfClass(Entity.class, box(), e -> !(e instanceof ServerPlayer)).forEach(Entity::discard);
            keep(false);
        }
    }

    private static void go(Entity e, Vec3 to) {
        e.moveTo(to.x, to.y, to.z, e.getYRot(), 0);
    }

    /** Whoever walks into each black cloud of it is at its exit, where they stand on something and in nothing, and stays there. */
    private static void clouds(GameTestHelper h, GameTestSequence sequence, ServerPlayer p, Built[] built, String name, int many) {
        List<AnomalyEntity> clouds = new ArrayList<>();
        sequence.thenExecute(() -> {
            clouds.addAll(built[0].all("black_cloud"));
            h.assertTrue(clouds.size() == many, name + " turned " + built[0].turn + " has " + clouds.size() + " black clouds");
        });
        for (int i = 0; i < many; i++) {
            int one = i;
            sequence.thenExecute(() -> go(p, built[0].at(-0.5, 47, -0.5))).thenExecuteAfter(3, () -> go(p, clouds.get(one).position().subtract(0, 1, 0))).thenExecuteAfter(6, () -> {
                Placement.Exit exit = clouds.get(one).placement().exit().orElseThrow();
                String where = name + " turned " + built[0].turn + ", by the cloud at " + clouds.get(one).position().subtract(Vec3.atLowerCornerOf(built[0].zero)) + " one is at " + p.position().subtract(exit.at()) + " from its exit";
                h.assertTrue(p.position().distanceTo(exit.at()) < 0.6, where);
                h.assertTrue(p.level().noCollision(p) && !p.level().noCollision(p, p.getBoundingBox().move(0, -0.6, 0)), where + ", in something or on nothing");
            });
        }
    }

    /** Over the line under the hut one is a loop further up each time; behind the odd door, and from the bottom, a cloud leads on. */
    @GameTest(template = "gametest/empty", batch = BATCH, timeoutTicks = TIMEOUT)
    public static void underTheHutThereIsNoEnd(GameTestHelper h) {
        GameTestSequence sequence = h.startSequence();
        ServerPlayer p = TestPlayers.join(h, new Vec3(0.5, OVER, 0.5));
        Built[] built = new Built[1];
        Rotation[] turns = Rotation.values();
        for (int k = 0; k < turns.length; k++) {
            String name = "corridor_hut_" + k % 2;
            Rotation turn = turns[k];
            double x = k % 2 == 0 ? 20.5 : 3.5;
            sequence.thenExecute(() -> {
                built[0] = Built.of(h, name, turn);
                go(p, built[0].at(x, 13, 11.5));
            }).thenWaitUntil(() -> built[0].goesOn(h, p, 5));
            for (int round = 0; round < 2; round++) {
                sequence.thenExecute(() -> go(p, built[0].at(x, 13, 9.3))).thenExecuteAfter(3, () -> go(p, built[0].at(x, 13, 8.8))).thenExecuteAfter(3, () ->
                        h.assertTrue(p.position().distanceTo(built[0].at(x, 21, 8.8)) < 1.0e-3, name + " turned " + turn + ": over the line one is at " + p.position().subtract(built[0].at(x, 13, 8.8)) + " from where one went"));
            }
            // From further up one walks out.
            sequence.thenExecute(() -> go(p, built[0].at(x, 21, 9.3))).thenExecuteAfter(3, () -> h.assertTrue(p.position().distanceTo(built[0].at(x, 21, 9.3)) < 1.0e-3, "going back up one is taken elsewhere"));
            clouds(h, sequence, p, built, name, 2);
            sequence.thenExecute(() -> built[0].away()).thenIdle(2);
        }
        sequence.thenExecute(() -> TestPlayers.leave(p)).thenSucceed();
    }

    /** Into the well's walled-up rooms, and out of them. */
    @GameTest(template = "gametest/empty", batch = BATCH + "_well", timeoutTicks = TIMEOUT)
    public static void intoTheWellsRoomsAndOut(GameTestHelper h) {
        GameTestSequence sequence = h.startSequence();
        ServerPlayer p = TestPlayers.join(h, new Vec3(0.5, OVER, 0.5));
        Built[] built = new Built[1];
        for (int k = 0; k < 3; k++) {
            String name = "black_well_" + k;
            Rotation turn = Rotation.values()[k + 1];
            sequence.thenExecute(() -> {
                built[0] = Built.of(h, name, turn);
                go(p, built[0].at(-0.5, 47, -0.5));
            }).thenWaitUntil(() -> built[0].goesOn(h, p, 7));
            clouds(h, sequence, p, built, name, 4);
            sequence.thenExecute(() -> built[0].away()).thenIdle(2);
        }
        sequence.thenExecute(() -> TestPlayers.leave(p)).thenSucceed();
    }
}

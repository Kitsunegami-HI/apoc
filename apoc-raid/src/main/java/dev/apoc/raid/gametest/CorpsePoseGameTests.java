package dev.apoc.raid.gametest;

import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.corpse.CorpseEntity;
import dev.apoc.raid.corpse.CorpseLie;
import dev.apoc.raid.corpse.CorpsePose;
import dev.apoc.raid.corpse.Corpses;
import dev.apoc.raid.corpse.MobCorpse;
import dev.apoc.raid.search.SearchMenu;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** How corpses lie (design doc: apoc-raid, corpses): out of the walls, with ground under them, and where they are aimed at. */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class CorpsePoseGameTests {
    private static final String ARENA = "gametest/arena";
    private static final List<CorpsePose> ALL = List.of(CorpsePose.BACK, CorpsePose.FRONT, CorpsePose.CURLED, CorpsePose.SITTING);

    private CorpsePoseGameTests() {}

    private static CorpseLie find(GameTestHelper h, double x, double y, double z, float yaw, List<CorpsePose> wanted) {
        return CorpseLie.find(h.getLevel(), h.absoluteVec(new Vec3(x, y, z)), yaw, wanted);
    }

    private static Vec3 at(GameTestHelper h, CorpseLie lie) {
        return h.relativeVec(lie.at());
    }

    private static void fill(GameTestHelper h, Block block, int x1, int y1, int z1, int x2, int y2, int z2) {
        for (BlockPos pos : BlockPos.betweenClosed(x1, y1, z1, x2, y2, z2)) h.setBlock(pos, block);
    }

    /** The arena is air down to the world's ground: a floor of its own, its top at 1. */
    private static void floor(GameTestHelper h) {
        fill(h, Blocks.STONE, 0, 0, 0, 16, 0, 16);
    }

    /** No block in the pieces of the body, less what may stand out over a carpet or a hand's breadth into a wall. */
    private static void clear(GameTestHelper h, CorpseLie lie) {
        for (CorpsePose.Piece piece : lie.pose().pieces()) {
            AABB box = piece.box(lie.at(), lie.yaw()).deflate(0.06, 0.1, 0.06);
            h.assertTrue(h.getLevel().noBlockCollision(null, box), lie + " lies in a block: " + box);
        }
    }

    /** {@code owner}'s corpse, lying in {@code pose} with a stone on it, as read from a save. */
    private static CorpseEntity corpse(GameTestHelper h, ServerPlayer owner, CorpsePose pose, double x, double y, double z, float yaw) {
        CorpseEntity corpse = new CorpseEntity(Corpses.TYPE.get(), h.getLevel());
        Vec3 at = h.absoluteVec(new Vec3(x, y, z));
        corpse.moveTo(at.x, at.y, at.z, yaw, 0);
        CompoundTag tag = corpse.saveWithoutId(new CompoundTag());
        tag.putUUID("owner", owner.getUUID());
        tag.putString("pose", pose.getSerializedName());
        corpse.load(tag);
        corpse.search().setItem(0, new ItemStack(Items.STONE));
        h.getLevel().addFreshEntity(corpse);
        corpse.tick();
        return corpse;
    }

    /** On open ground it lies where it fell, turned to the nearest of the eight directions. */
    @GameTest(template = ARENA)
    public static void liesWhereItFell(GameTestHelper h) {
        floor(h);
        for (CorpsePose pose : List.of(CorpsePose.BACK, CorpsePose.FRONT, CorpsePose.CURLED)) {
            for (float[] yaw : new float[][] {{20, 0}, {30, 45}, {-100, -90}, {170, 180}}) {
                CorpseLie lie = find(h, 8.3, 1, 8.7, yaw[0], List.of(pose));
                h.assertTrue(lie.pose() == pose && at(h, lie).distanceTo(new Vec3(8.3, 1, 8.7)) < 1e-6, "fell at 8.3, 8.7 and lies " + lie);
                h.assertTrue(Mth.degreesDifferenceAbs(lie.yaw(), yaw[1]) < 1e-3, "faced " + yaw[0] + " and lies " + lie);
            }
        }
        // No wall near to sit against: the next pose it wants.
        CorpseLie lie = find(h, 8.3, 1, 8.7, 0, List.of(CorpsePose.SITTING, CorpsePose.FRONT));
        h.assertTrue(lie.pose() == CorpsePose.FRONT, "with no wall it lies " + lie);
        h.succeed();
    }

    /** In a passage a block wide it lies along it, in the middle, whichever way it faced and wherever in it it fell. */
    @GameTest(template = ARENA)
    public static void liesAlongAPassage(GameTestHelper h) {
        floor(h);
        fill(h, Blocks.STONE, 4, 1, 7, 12, 2, 7);
        fill(h, Blocks.STONE, 4, 1, 9, 12, 2, 9);
        for (CorpsePose pose : List.of(CorpsePose.BACK, CorpsePose.FRONT)) {
            for (double z : new double[] {8.3, 8.5, 8.7}) {
                for (float yaw = -180; yaw < 180; yaw += 15) {
                    CorpseLie lie = find(h, 8.2, 1, z, yaw, List.of(pose));
                    h.assertTrue(lie.pose() == pose && Math.abs(lie.yaw()) == 90, "faced " + yaw + " and lies " + lie);
                    h.assertTrue(Math.abs(at(h, lie).z - 8.5) < 1e-6, "not down the middle: " + at(h, lie));
                    clear(h, lie);
                }
            }
        }
        h.succeed();
    }

    /** At the bottom of a hole a block wide it curls up or sits, within it. */
    @GameTest(template = ARENA)
    public static void foldsUpInAHole(GameTestHelper h) {
        floor(h);
        fill(h, Blocks.STONE, 7, 1, 7, 9, 3, 9);
        fill(h, Blocks.AIR, 8, 1, 8, 8, 3, 8);
        List<CorpsePose> sitting = List.of(CorpsePose.BACK, CorpsePose.SITTING, CorpsePose.FRONT, CorpsePose.CURLED);
        for (float yaw = -180; yaw < 180; yaw += 15) {
            for (double x : new double[] {8.3, 8.6}) {
                CorpseLie curled = find(h, x, 1, 8.4, yaw, ALL);
                h.assertTrue(curled.pose() == CorpsePose.CURLED, "there it lies " + curled);
                clear(h, curled);
                CorpseLie sat = find(h, x, 1, 8.4, yaw, sitting);
                h.assertTrue(sat.pose() == CorpsePose.SITTING, "there it lies " + sat);
                clear(h, sat);
            }
        }
        h.succeed();
    }

    /** It sits with its back to the wall behind it, if that is as high as its back. */
    @GameTest(template = ARENA)
    public static void sitsAgainstAWall(GameTestHelper h) {
        floor(h);
        fill(h, Blocks.STONE, 4, 1, 6, 12, 1, 6);
        CorpseLie lie = find(h, 8.2, 1, 7.6, 10, List.of(CorpsePose.SITTING));
        h.assertTrue(lie.pose() == CorpsePose.SITTING && Math.abs(lie.yaw()) < 1e-3, "with a wall to the north it lies " + lie);
        h.assertTrue(at(h, lie).distanceTo(new Vec3(8.2, 1, 7.44)) < 0.01, "its back is not to the wall: " + at(h, lie));
        clear(h, lie);
        fill(h, Blocks.STONE_SLAB, 4, 1, 6, 12, 1, 6);
        h.assertTrue(find(h, 8.2, 1, 7.6, 10, List.of(CorpsePose.SITTING)).pose() == CorpsePose.CURLED, "it sits against a slab");
        h.succeed();
    }

    /** Fallen at the edge of a drop, its middle past it, it lies along the edge with all of it on the ground. */
    @GameTest(template = ARENA)
    public static void liesAlongAnEdge(GameTestHelper h) {
        floor(h);
        fill(h, Blocks.STONE, 4, 1, 4, 12, 1, 8);
        for (float yaw = -180; yaw < 180; yaw += 15) {
            CorpseLie lie = find(h, 8.5, 2, 9.2, yaw, List.of(CorpsePose.BACK));
            h.assertTrue(lie.pose() == CorpsePose.BACK && Math.abs(lie.yaw()) == 90 && Math.abs(at(h, lie).z - 8.5) < 1e-6,
                    "faced " + yaw + " and lies at " + at(h, lie) + ", " + lie);
        }
        // On a block of its own there is only room to curl up.
        fill(h, Blocks.AIR, 4, 1, 4, 12, 1, 8);
        h.setBlock(new BlockPos(8, 1, 8), Blocks.STONE);
        CorpseLie lie = find(h, 8.9, 2, 8.1, 0, ALL);
        h.assertTrue(lie.pose() == CorpsePose.CURLED && at(h, lie).distanceTo(new Vec3(8.5, 2, 8.5)) < 1e-6, "on a pillar it lies " + lie);
        h.succeed();
    }

    /** On slabs it lies on them, not into the block beside them or out over the lower ground; on stairs it sits down. */
    @GameTest(template = ARENA)
    public static void liesOnSlabsAndStairs(GameTestHelper h) {
        floor(h);
        fill(h, Blocks.STONE_SLAB, 4, 1, 7, 12, 1, 7);
        fill(h, Blocks.STONE, 4, 1, 8, 12, 1, 8);
        for (float yaw = -180; yaw < 180; yaw += 15) {
            CorpseLie lie = find(h, 8.2, 1.5, 7.7, yaw, List.of(CorpsePose.FRONT));
            h.assertTrue(lie.pose() == CorpsePose.FRONT && Math.abs(lie.yaw()) == 90 && Math.abs(at(h, lie).z - 7.5) < 1e-6,
                    "on a slab, faced " + yaw + ", it lies at " + at(h, lie) + ", " + lie);
            clear(h, lie);
        }
        // Up to the north.
        fill(h, Blocks.AIR, 4, 1, 7, 12, 1, 8);
        h.setBlock(new BlockPos(8, 1, 9), Blocks.STONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH));
        h.setBlock(new BlockPos(8, 1, 8), Blocks.STONE);
        h.setBlock(new BlockPos(8, 2, 8), Blocks.STONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH));
        for (double[] fell : new double[][] {{1.5, 9.8}, {2, 9.2}}) {
            CorpseLie lie = find(h, 8.6, fell[0], fell[1], 100, ALL);
            h.assertTrue(lie.pose() == CorpsePose.STAIRS && at(h, lie).distanceTo(new Vec3(8.5, 2, 9.5)) < 1e-6 && Math.abs(lie.yaw()) < 1e-3,
                    "on the stairs it lies at " + at(h, lie) + ", " + lie);
        }
        h.succeed();
    }

    /** Each corpse takes its poses in an order of its own, always the same; each pose comes first for some. */
    @GameTest(template = ARENA)
    public static void posesAreAtRandom(GameTestHelper h) {
        Set<CorpsePose> first = EnumSet.noneOf(CorpsePose.class);
        for (int i = 0; i < 200; i++) {
            UUID id = UUID.randomUUID();
            List<CorpsePose> wanted = CorpsePose.wanted(id);
            h.assertTrue(wanted.equals(CorpsePose.wanted(id)) && EnumSet.copyOf(wanted).equals(EnumSet.copyOf(ALL)), id + " wants " + wanted);
            first.add(wanted.getFirst());
        }
        h.assertTrue(first.equals(EnumSet.copyOf(ALL)), "only these came first: " + first);
        h.succeed();
    }

    /**
     * Those who die lie so: in the passage, out of the walls, at once; dead in the air, once they have come down. It is
     * saved with the corpse.
     */
    @GameTest(template = ARENA, timeoutTicks = 100)
    public static void theDeadLieSo(GameTestHelper h) {
        floor(h);
        fill(h, Blocks.STONE, 4, 1, 7, 12, 2, 7);
        fill(h, Blocks.STONE, 4, 1, 9, 12, 2, 9);
        CorpseEntity down = die(h, 6.3, 1, 8.3), up = die(h, 10.6, 2.5, 8.7);
        CorpseLie there = CorpseLie.find(h.getLevel(), down.position(), down.getYRot(), CorpsePose.wanted(down.getUUID()));
        h.assertTrue(down.pose() == there.pose() && down.position().distanceTo(there.at()) < 1e-6, "it lies " + down.pose() + " at " + down.position() + ", not " + there);
        clear(h, new CorpseLie(down.pose(), down.position(), down.getYRot()));

        CompoundTag saved = down.saveWithoutId(new CompoundTag());
        CorpseEntity loaded = new CorpseEntity(Corpses.TYPE.get(), h.getLevel());
        loaded.load(saved);
        h.assertTrue(loaded.pose() == down.pose() && loaded.getYRot() == down.getYRot() && loaded.position().equals(down.position()),
                "saved " + down.pose() + " facing " + down.getYRot() + ", read " + loaded.pose() + " facing " + loaded.getYRot());
        h.startSequence()
                .thenIdle(40)
                .thenExecute(() -> {
                    CorpseLie lie = new CorpseLie(up.pose(), up.position(), up.getYRot());
                    h.assertTrue(up.onGround() && Math.abs(at(h, lie).y - 1) < 0.01, "it has not come down: " + at(h, lie));
                    CorpsePose wanted = CorpseLie.find(h.getLevel(), up.position(), up.getYRot(), CorpsePose.wanted(up.getUUID())).pose();
                    h.assertTrue(up.pose() == wanted && Math.abs(at(h, lie).z - 8.5) < 0.1, "come down it lies " + lie + ", not " + wanted);
                    clear(h, lie);
                })
                .thenSucceed();
    }

    private static CorpseEntity die(GameTestHelper h, double x, double y, double z) {
        ServerPlayer player = RaidTestPlayers.at(h, x, y, z);
        player.setYRot(130);
        player.getInventory().setItem(0, new ItemStack(Items.STONE));
        player.kill();
        RaidTestPlayers.leave(player);
        return h.getLevel().getEntities(Corpses.TYPE.get(), c -> c.owner().equals(Optional.of(player.getUUID()))).getFirst();
    }

    @GameTest(template = ARENA)
    public static void aBroadBodyLiesAlongTheWallAndCanBeSearchedAtEitherEnd(GameTestHelper h) {
        floor(h);
        fill(h, Blocks.STONE, 4, 1, 10, 12, 3, 10);
        // The raid tests run without the mobs mod.
        MobCorpse body = new MobCorpse(Corpses.MOB.get(), h.getLevel()) {
            { sizeFor(EntityDimensions.scalable(1.8F, 4.2F)); }
        };
        body.moveTo(h.absoluteVec(new Vec3(8.5, 1, 8.5)), 0, 0);
        h.getLevel().addFreshEntity(body);
        h.startSequence().thenExecuteAfter(4, () -> {
            h.assertTrue(body.pose() == CorpsePose.FRONT && Math.abs(body.getYRot()) == 90, "it lies through the wall");
            ServerPlayer player = RaidTestPlayers.at(h, 8.5, 1, 4.5);
            try {
                for (double x : new double[] {-2, 2}) {
                    Entity hit = aimedAt(player, body.position().add(x, 0, 0.8));
                    h.assertTrue(hit != null && hit.is(body), "missed the body at " + x);
                }
            } finally {
                RaidTestPlayers.leave(player);
            }
        }).thenSucceed();
    }

    /** Aimed at anywhere along its body, lying straight or askew, it opens; past its ends it is not there. */
    @GameTest(template = ARENA)
    public static void openedByAnyPartOfIt(GameTestHelper h) {
        floor(h);
        ServerPlayer player = RaidTestPlayers.at(h, 8.5, 1, 4.5);
        try {
            for (float yaw : new float[] {0, 90, 45, -135}) {
                CorpseEntity corpse = corpse(h, player, CorpsePose.BACK, 8.5, 1, 8.5, yaw);
                Vec3 along = Vec3.directionFromRotation(0, yaw), side = new Vec3(along.z, 0, -along.x);
                for (double far = -0.92; far <= 0.92; far += 0.08) {
                    for (double aside : new double[] {-0.44, 0, 0.44}) {
                        Entity aimedAt = aimedAt(player, corpse.position().add(along.scale(far)).add(side.scale(aside)));
                        h.assertTrue(aimedAt != null && aimedAt.is(corpse), "lying " + yaw + ", " + far + " along and " + aside + " aside there is " + aimedAt);
                    }
                }
                for (double far : new double[] {-1.6, 1.6}) {
                    Entity aimedAt = aimedAt(player, corpse.position().add(along.scale(far)));
                    h.assertTrue(aimedAt == null, "lying " + yaw + ", " + far + " along there is " + aimedAt);
                }
                Entity toe = aimedAt(player, corpse.position().add(along.scale(0.9)));
                h.assertTrue(h.getLevel().getEntityOrPart(toe.getId()) == toe, "the server does not know the part aimed at by its id");
                player.interactOn(toe, InteractionHand.MAIN_HAND);
                h.assertTrue(player.containerMenu instanceof SearchMenu menu && menu.target() == corpse, "aimed at its feet, " + player.containerMenu + " opened");
                player.closeContainer();
                h.assertFalse(corpse.isRemoved(), "the corpse is gone");
                corpse.discard();
                h.assertTrue(aimedAt(player, h.absoluteVec(new Vec3(8.5, 1, 8.5))) == null, "the corpse is gone and its parts are not");
            }
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** What one looking straight down from above {@code at} aims at. */
    private static Entity aimedAt(ServerPlayer player, Vec3 at) {
        Vec3 from = at.add(0, 2, 0), to = at.add(0, 0.02, 0);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, from, to, new AABB(from, to).inflate(1), e -> !e.isSpectator() && e.isPickable(), 9);
        return hit == null ? null : hit.getEntity();
    }
}

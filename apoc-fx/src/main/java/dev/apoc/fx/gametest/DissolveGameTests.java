package dev.apoc.fx.gametest;

import dev.apoc.fx.ApocFx;
import dev.apoc.fx.DissolveShape;
import dev.apoc.fx.Dissolving;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The server side of dissolving: what stops, what is taken away and when. */
@GameTestHolder(ApocFx.MODID)
@PrefixGameTestTemplate(false)
public final class DissolveGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final int TICKS = 10;

    /** A mob stops where it is and is taken away when the dissolve ends, not before. */
    @GameTest(template = EMPTY)
    public static void mobIsTakenAwayAtTheEnd(GameTestHelper h) {
        Pig pig = h.spawn(EntityType.PIG, new Vec3(1.5, 1, 1.5));
        h.assertTrue(Dissolving.entity(pig, DissolveShape.noise(), TICKS, Dissolving.EMBER), "the dissolve did not start");
        h.assertTrue(pig.isNoAi(), "a dissolving mob should stand still");
        h.assertTrue(pig.getTags().contains(Dissolving.TAG), "a dissolving entity should carry the tag");
        h.runAfterDelay(TICKS - 3, () -> h.assertFalse(pig.isRemoved(), "taken away before the dissolve ended"));
        h.runAfterDelay(TICKS + 2, () -> {
            h.assertTrue(pig.isRemoved(), "still there after the dissolve ended");
            h.succeed();
        });
    }

    /**
     * A player is never taken away. The mock player's connection has no apoc-fx channel, so this also checks that it
     * is not sent the payload (that would throw).
     */
    @GameTest(template = EMPTY)
    public static void playersStay(GameTestHelper h) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        h.assertTrue(Dissolving.entity(player, DissolveShape.sweep(0, -1, 0), TICKS, Dissolving.EMBER), "the dissolve did not start");
        h.assertFalse(player.getTags().contains(Dissolving.TAG), "a player should not be marked to be dropped");
        h.runAfterDelay(TICKS + 2, () -> {
            h.assertFalse(player.isRemoved(), "a player was taken away");
            h.succeed();
        });
    }

    /** A dissolving item cannot be picked up (nor merged into another stack). */
    @GameTest(template = EMPTY)
    public static void itemsCannotBePickedUp(GameTestHelper h) {
        Vec3 at = h.absoluteVec(new Vec3(1.5, 1, 1.5));
        ItemEntity item = new ItemEntity(h.getLevel(), at.x, at.y, at.z, new ItemStack(Items.DIAMOND));
        h.getLevel().addFreshEntity(item);
        h.assertFalse(item.hasPickUpDelay(), "a fresh item should be ready to pick up");
        Dissolving.entity(item, DissolveShape.noise(), TICKS, Dissolving.EMBER);
        h.assertTrue(item.hasPickUpDelay(), "a dissolving item can still be picked up");
        h.runAfterDelay(TICKS + 2, () -> {
            h.assertTrue(item.isRemoved(), "the item is still there");
            h.succeed();
        });
    }

    @GameTest(template = EMPTY)
    public static void goneEntitiesDoNotStart(GameTestHelper h) {
        Pig pig = h.spawn(EntityType.PIG, new Vec3(1.5, 1, 1.5));
        pig.discard();
        h.assertFalse(Dissolving.entity(pig, DissolveShape.noise(), TICKS, Dissolving.EMBER), "a removed entity started dissolving");
        h.succeed();
    }

    /**
     * A big slime killed while dissolving splits once, when vanilla removes it 20 ticks after death; taking it away at
     * the end of a longer dissolve must not split it again.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void deadSlimeSplitsOnce(GameTestHelper h) {
        Slime slime = h.spawn(EntityType.SLIME, new Vec3(1.5, 1, 1.5));
        slime.setSize(2, true);
        Dissolving.entity(slime, DissolveShape.noise(), 40, Dissolving.EMBER);
        slime.kill();
        h.runAfterDelay(45, () -> {
            AABB area = new AABB(h.absolutePos(BlockPos.ZERO)).inflate(16);
            List<Slime> slimes = h.getLevel().getEntitiesOfClass(Slime.class, area, s -> !s.isRemoved());
            h.assertTrue(slimes.stream().allMatch(s -> s.getSize() == 1), "the big slime is still there: " + slimes);
            h.assertTrue(slimes.size() >= 2 && slimes.size() <= 4, "expected one split (2 to 4 small slimes), found " + slimes.size());
            h.succeed();
        });
    }

    /** Blocks leave the world at once (their ghosts dissolve on the clients); air is skipped and not counted. */
    @GameTest(template = EMPTY)
    public static void blocksGoAtOnce(GameTestHelper h) {
        BlockPos a = new BlockPos(0, 1, 0), b = new BlockPos(1, 1, 0), air = new BlockPos(2, 1, 0);
        h.setBlock(a, Blocks.STONE);
        h.setBlock(b, Blocks.OAK_PLANKS);
        // A mock player near by has no apoc-fx channel: it must not be sent the ghosts (that would throw).
        h.makeMockServerPlayerInLevel();
        int n = Dissolving.blocks(h.getLevel(), List.of(h.absolutePos(a), h.absolutePos(b), h.absolutePos(air)), DissolveShape.noise(), 20,
                Dissolving.EMBER);
        h.assertTrue(n == 2, "expected 2 blocks to go, got " + n);
        h.assertBlockPresent(Blocks.AIR, a);
        h.assertBlockPresent(Blocks.AIR, b);
        h.succeed();
    }

    /** Replaced blocks are swapped at once; one that would not change is skipped. */
    @GameTest(template = EMPTY)
    public static void replaceSwapsAtOnce(GameTestHelper h) {
        BlockPos a = new BlockPos(0, 1, 0), same = new BlockPos(1, 1, 0);
        h.setBlock(a, Blocks.COBBLESTONE);
        h.setBlock(same, Blocks.MOSSY_COBBLESTONE);
        int n = Dissolving.replace(h.getLevel(), List.of(h.absolutePos(a), h.absolutePos(same)),
                List.of(Blocks.MOSSY_COBBLESTONE.defaultBlockState(), Blocks.MOSSY_COBBLESTONE.defaultBlockState()),
                DissolveShape.sweep(1, 0, 0), 20, Dissolving.EMBER);
        h.assertTrue(n == 1, "expected 1 block to change, got " + n);
        h.assertBlockPresent(Blocks.MOSSY_COBBLESTONE, a);
        h.assertBlockPresent(Blocks.MOSSY_COBBLESTONE, same);
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void replaceNeedsOneStatePerBlock(GameTestHelper h) {
        try {
            Dissolving.replace(h.getLevel(), List.of(h.absolutePos(BlockPos.ZERO)), List.of(), DissolveShape.noise(), 20, Dissolving.EMBER);
        } catch (IllegalArgumentException expected) {
            h.succeed();
            return;
        }
        h.fail("lists of different lengths were accepted");
    }

    /** An entity that was dissolving is not added back (its chunk loading again, or a copy into another dimension). */
    @GameTest(template = EMPTY)
    public static void dissolvingEntitiesDoNotComeBack(GameTestHelper h) {
        Pig pig = EntityType.PIG.create(h.getLevel());
        h.assertTrue(pig != null, "no pig");
        Vec3 at = h.absoluteVec(new Vec3(1.5, 1, 1.5));
        pig.moveTo(at.x, at.y, at.z);
        pig.addTag(Dissolving.TAG);
        h.assertFalse(h.getLevel().addFreshEntity(pig), "a dissolving entity joined the level again");
        h.succeed();
    }
}

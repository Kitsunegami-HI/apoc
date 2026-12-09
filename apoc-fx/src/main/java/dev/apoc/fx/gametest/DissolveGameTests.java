package dev.apoc.fx.gametest;

import dev.apoc.fx.ApocFx;
import dev.apoc.fx.DissolveShape;
import dev.apoc.fx.Dissolving;
import dev.apoc.fx.net.FxPayloads;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The server side of dissolving: what stops, what is taken away and when, who is told. */
@GameTestHolder(ApocFx.MODID)
@PrefixGameTestTemplate(false)
public final class DissolveGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final int TICKS = 10;

    /**
     * A mob is frozen (it does not even fall) without the vanilla NoAI flag, which would be copied to whatever it
     * turns into; it is taken away when the dissolve ends, not before.
     */
    @GameTest(template = EMPTY)
    public static void mobIsFrozenThenTakenAway(GameTestHelper h) {
        Pig pig = h.spawn(EntityType.PIG, new Vec3(1.5, 3, 1.5));
        double y = pig.getY();
        h.assertTrue(Dissolving.entity(pig, DissolveShape.noise(), TICKS, Dissolving.EMBER), "the dissolve did not start");
        h.assertFalse(pig.isNoAi(), "the vanilla NoAI flag was set");
        h.assertTrue(pig.getTags().contains(Dissolving.TAG), "a dissolving entity should carry the tag");
        h.runAfterDelay(TICKS - 3, () -> {
            h.assertFalse(pig.isRemoved(), "taken away before the dissolve ended");
            h.assertTrue(pig.getY() == y, "a frozen pig fell from " + y + " to " + pig.getY());
        });
        h.runAfterDelay(TICKS + 2, () -> {
            h.assertTrue(pig.isRemoved(), "still there after the dissolve ended");
            h.assertFalse(Dissolving.dissolving(pig), "still listed as dissolving");
            h.succeed();
        });
    }

    /** A player is neither frozen nor taken away. */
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

    /** A connection without the apoc-fx channel (a mock player's, a vanilla client's) is skipped, not sent to (that throws). */
    @GameTest(template = EMPTY)
    public static void sendingSkipsClientsWithoutTheChannel(GameTestHelper h) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        int sent = FxPayloads.sendTo(List.of(player), new FxPayloads.DissolveEntity(player.getId(), DissolveShape.noise(), TICKS, 0, 0, false));
        h.assertTrue(sent == 0, "sent to a connection without the channel");
        h.succeed();
    }

    /** A dissolving item goes at once, so no player or hopper can pick it up; the clients dissolve what is left of it. */
    @GameTest(template = EMPTY)
    public static void itemsGoAtOnce(GameTestHelper h) {
        Vec3 at = h.absoluteVec(new Vec3(1.5, 1, 1.5));
        ItemEntity item = new ItemEntity(h.getLevel(), at.x, at.y, at.z, new ItemStack(Items.DIAMOND));
        h.getLevel().addFreshEntity(item);
        h.assertTrue(Dissolving.entity(item, DissolveShape.noise(), TICKS, Dissolving.EMBER), "the dissolve did not start");
        h.assertTrue(item.isRemoved(), "the item is still there");
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void goneEntitiesDoNotStart(GameTestHelper h) {
        Pig pig = h.spawn(EntityType.PIG, new Vec3(1.5, 1, 1.5));
        pig.discard();
        h.assertFalse(Dissolving.entity(pig, DissolveShape.noise(), TICKS, Dissolving.EMBER), "a removed entity started dissolving");
        h.succeed();
    }

    /**
     * A big slime killed while dissolving stays frozen (vanilla does not remove it after 20 ticks) and splits once,
     * when it is taken away at the end. The small slimes are ordinary: not frozen, no NoAI, no tag.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void deadSlimeSplitsOnceIntoOrdinarySlimes(GameTestHelper h) {
        Slime slime = h.spawn(EntityType.SLIME, new Vec3(1.5, 1, 1.5));
        slime.setSize(2, true);
        Dissolving.entity(slime, DissolveShape.noise(), 40, Dissolving.EMBER);
        slime.kill();
        h.runAfterDelay(30, () -> h.assertFalse(slime.isRemoved(), "the dead slime was removed before its dissolve ended"));
        h.runAfterDelay(45, () -> {
            AABB area = new AABB(h.absolutePos(BlockPos.ZERO)).inflate(16);
            List<Slime> slimes = h.getLevel().getEntitiesOfClass(Slime.class, area, s -> !s.isRemoved());
            h.assertTrue(slimes.stream().allMatch(s -> s.getSize() == 1), "the big slime is still there: " + slimes);
            h.assertTrue(slimes.size() >= 2 && slimes.size() <= 4, "expected one split (2 to 4 small slimes), found " + slimes.size());
            for (Slime s : slimes) {
                h.assertFalse(s.isNoAi(), "a small slime has NoAI");
                h.assertFalse(s.getTags().contains(Dissolving.TAG), "a small slime carries the dissolving tag");
                h.assertFalse(Dissolving.dissolving(s), "a small slime is frozen");
            }
            h.succeed();
        });
    }

    /** Blocks leave the world at once (their ghosts dissolve on the clients); air is skipped and not counted. */
    @GameTest(template = EMPTY)
    public static void blocksGoAtOnce(GameTestHelper h) {
        BlockPos a = new BlockPos(0, 1, 0), b = new BlockPos(1, 1, 0), air = new BlockPos(2, 1, 0);
        h.setBlock(a, Blocks.STONE);
        h.setBlock(b, Blocks.OAK_PLANKS);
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

    /**
     * A container is emptied before it goes, not broken: nothing it held falls out (a caller that moved its contents
     * elsewhere first must not get them twice).
     */
    @GameTest(template = EMPTY)
    public static void containerContentsDoNotDrop(GameTestHelper h) {
        BlockPos at = new BlockPos(1, 1, 1);
        h.setBlock(at, Blocks.CHEST);
        if (!(h.getBlockEntity(at) instanceof ChestBlockEntity chest)) {
            h.fail("no chest");
            return;
        }
        chest.setItem(0, new ItemStack(Items.DIAMOND, 5));
        int n = Dissolving.blocks(h.getLevel(), List.of(h.absolutePos(at)), DissolveShape.noise(), 20, Dissolving.EMBER);
        h.assertTrue(n == 1, "the chest did not go");
        h.assertBlockPresent(Blocks.AIR, at);
        h.runAfterDelay(2, () -> {
            AABB area = new AABB(h.absolutePos(at)).inflate(4);
            h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class, area).isEmpty(), "the chest's contents fell out");
            h.succeed();
        });
    }

    /** The same position twice is one block; a position in a chunk that is not loaded is skipped without loading it. */
    @GameTest(template = EMPTY)
    public static void repeatedAndUnloadedPositionsAreSkipped(GameTestHelper h) {
        BlockPos a = new BlockPos(1, 1, 1);
        h.setBlock(a, Blocks.STONE);
        BlockPos far = h.absolutePos(a).offset(30_000 * 16, 0, 0);
        int n = Dissolving.blocks(h.getLevel(), List.of(h.absolutePos(a), h.absolutePos(a), far), DissolveShape.noise(), 20, Dissolving.EMBER);
        h.assertTrue(n == 1, "expected 1 block, got " + n);
        h.assertFalse(h.getLevel().isLoaded(far), "a far chunk was loaded");
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void tooManyBlocksAreRefused(GameTestHelper h) {
        List<BlockPos> many = new ArrayList<>();
        for (int i = 0; i <= Dissolving.MAX_BLOCKS; i++) many.add(h.absolutePos(new BlockPos(i % 3, 1, 1)));
        try {
            Dissolving.blocks(h.getLevel(), many, DissolveShape.noise(), 20, Dissolving.EMBER);
        } catch (IllegalArgumentException expected) {
            h.succeed();
            return;
        }
        h.fail("more than " + Dissolving.MAX_BLOCKS + " blocks were accepted");
    }

    /** The ghosts go to players within view distance of the blocks' chunks, not to one far away. */
    @GameTest(template = EMPTY)
    public static void ghostsGoToPlayersWhoSeeTheChunk(GameTestHelper h) {
        ServerPlayer near = h.makeMockServerPlayerInLevel();
        ServerPlayer far = h.makeMockServerPlayerInLevel();
        // The helper leaves mock players at the world spawn: put them where the test needs them.
        Vec3 here = h.absoluteVec(new Vec3(1.5, 1, 1.5));
        near.setPos(here);
        far.setPos(here.add(5000, 0, 0));
        List<ServerPlayer> to = Dissolving.recipients(h.getLevel(), List.of(new ChunkPos(h.absolutePos(new BlockPos(1, 1, 1)))));
        h.assertTrue(to.contains(near), "a player next to the blocks is not sent the ghosts");
        h.assertFalse(to.contains(far), "a player 5000 blocks away is sent the ghosts");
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

    /**
     * An entity that was dissolving is not added back (its chunk loading again, or a copy into another dimension), and
     * what rode it is let go first.
     */
    @GameTest(template = EMPTY)
    public static void dissolvingEntitiesDoNotComeBack(GameTestHelper h) {
        Pig pig = EntityType.PIG.create(h.getLevel());
        Chicken rider = EntityType.CHICKEN.create(h.getLevel());
        h.assertTrue(pig != null && rider != null, "no pig or chicken");
        Vec3 at = h.absoluteVec(new Vec3(1.5, 1, 1.5));
        pig.moveTo(at.x, at.y, at.z);
        rider.moveTo(at.x, at.y, at.z);
        rider.startRiding(pig, true);
        pig.addTag(Dissolving.TAG);
        h.assertFalse(h.getLevel().addFreshEntity(pig), "a dissolving entity joined the level again");
        h.assertTrue(rider.getVehicle() == null, "the rider is still on the dropped entity");
        h.succeed();
    }
}

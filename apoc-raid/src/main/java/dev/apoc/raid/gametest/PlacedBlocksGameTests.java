package dev.apoc.raid.gametest;

import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.director.PlacedBlocks;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Which blocks players built with (#31), through the real placing and breaking paths: a player placing a structural
 * block records it, a torch is not recorded, a door records both halves; breaking it or blowing it up clears it.
 */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class PlacedBlocksGameTests {
    private static final String ARENA = "gametest/arena";

    private PlacedBlocksGameTests() {}

    @GameTest(template = ARENA)
    public static void playersBuildingIsRecorded(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h, new Vec3(8.5, 0, 8.5));
        try {
            BlockPos stone = placeOnTop(h, player, new BlockPos(2, 0, 2), Items.STONE);
            h.assertTrue(PlacedBlocks.isPlaced(level, stone), "a stone a player placed is not recorded");
            BlockPos torch = placeOnTop(h, player, new BlockPos(4, 0, 2), Items.TORCH);
            h.assertTrue(level.getBlockState(torch).is(Blocks.TORCH), "the torch was not placed");
            h.assertFalse(PlacedBlocks.isPlaced(level, torch), "a torch was recorded as a building block");
            BlockPos door = placeOnTop(h, player, new BlockPos(6, 0, 2), Items.OAK_DOOR);
            h.assertTrue(PlacedBlocks.isPlaced(level, door) && PlacedBlocks.isPlaced(level, door.above()),
                    "both halves of a door a player placed are not recorded");
            BlockPos glass = placeOnTop(h, player, new BlockPos(8, 0, 2), Items.GLASS_PANE);
            h.assertTrue(PlacedBlocks.isPlaced(level, glass), "a glass pane (in apoc_raid:building_blocks) is not recorded");
            h.assertFalse(PlacedBlocks.isPlaced(level, h.absolutePos(new BlockPos(10, 1, 2))), "a block nobody placed is recorded");

            h.assertTrue(player.gameMode.destroyBlock(stone), "the player could not break the stone");
            h.assertFalse(PlacedBlocks.marked(level, stone), "a broken block is still recorded");

            BlockPos wool = placeOnTop(h, player, new BlockPos(12, 0, 12), Items.WHITE_WOOL);
            h.assertTrue(PlacedBlocks.isPlaced(level, wool), "wool a player placed is not recorded");
            Vec3 centre = Vec3.atCenterOf(wool);
            level.explode(null, centre.x, centre.y, centre.z, 2, Level.ExplosionInteraction.BLOCK);
            h.assertTrue(level.getBlockState(wool).isAir(), "the explosion left the wool");
            h.assertFalse(PlacedBlocks.marked(level, wool), "a block blown up is still recorded");
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        h.succeed();
    }

    /**
     * Explosions that destroy nothing leave a player's walls recorded: a creeper with mobGriefing off (the pack's rule),
     * and a wind charge's burst.
     */
    @GameTest(template = ARENA, batch = "placed_explosions")
    public static void harmlessExplosionsKeepTheMarks(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h, new Vec3(14.5, 0, 14.5));
        GameRules.BooleanValue griefing = level.getGameRules().getRule(GameRules.RULE_MOBGRIEFING);
        boolean griefingWas = griefing.get();
        Creeper creeper = h.spawn(EntityType.CREEPER, new BlockPos(5, 1, 5));
        List<BlockPos> wall = new ArrayList<>();
        try {
            for (int x = 3; x <= 7; x++) wall.add(placeOnTop(h, player, new BlockPos(x, 0, 3), Items.STONE));
            griefing.set(false, level.getServer());
            Vec3 at = h.absoluteVec(new Vec3(5.5, 1, 4.5));
            level.explode(creeper, at.x, at.y, at.z, 3, Level.ExplosionInteraction.MOB);
            for (BlockPos p : wall) {
                h.assertTrue(level.getBlockState(p).is(Blocks.STONE), "a creeper with mobGriefing off broke the wall");
                h.assertTrue(PlacedBlocks.isPlaced(level, p), "a creeper with mobGriefing off cleared a wall block's record");
            }
            level.explode(player, null, null, at.x, at.y, at.z, 1.2f, false, Level.ExplosionInteraction.TRIGGER,
                    ParticleTypes.GUST_EMITTER_SMALL, ParticleTypes.GUST_EMITTER_LARGE, SoundEvents.WIND_CHARGE_BURST);
            for (BlockPos p : wall) h.assertTrue(PlacedBlocks.isPlaced(level, p), "a wind charge cleared a wall block's record");
        } finally {
            griefing.set(griefingWas, level.getServer());
            creeper.discard();
            level.getServer().getPlayerList().remove(player);
        }
        h.succeed();
    }

    /**
     * A record goes with its block however the block goes, without a break event: removed outright (a zombie breaking a
     * door, fire, falling sand), or replaced by /setblock. What forms there later is the world's. A record left on
     * something not structural does not count.
     */
    @GameTest(template = ARENA)
    public static void recordsGoWithTheirBlocks(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h, new Vec3(14.5, 0, 14.5));
        try {
            BlockPos removed = placeOnTop(h, player, new BlockPos(2, 0, 8), Items.STONE);
            level.removeBlock(removed, false);
            h.assertFalse(PlacedBlocks.marked(level, removed), "a block removed outright is still recorded");
            level.setBlockAndUpdate(removed, Blocks.SAND.defaultBlockState());
            h.assertFalse(PlacedBlocks.isPlaced(level, removed), "sand landing where a player's block was counts as theirs");

            BlockPos replaced = placeOnTop(h, player, new BlockPos(4, 0, 8), Items.STONE);
            CommandSourceStack source = level.getServer().createCommandSourceStack().withLevel(level).withPermission(2).withSuppressedOutput();
            level.getServer().getCommands().performPrefixedCommand(source,
                    "setblock " + replaced.getX() + " " + replaced.getY() + " " + replaced.getZ() + " minecraft:air");
            h.assertTrue(level.getBlockState(replaced).isAir(), "/setblock did not clear the block");
            h.assertFalse(PlacedBlocks.marked(level, replaced), "a block cleared by /setblock is still recorded");

            BlockPos air = h.absolutePos(new BlockPos(6, 1, 8));
            PlacedBlocks.mark(level, air, true);
            h.assertTrue(PlacedBlocks.marked(level, air) && !PlacedBlocks.isPlaced(level, air), "a record on air counts");
            PlacedBlocks.mark(level, air, false);
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        h.succeed();
    }

    /** Places {@code item} on top of a stone set at {@code support}, as the player using it; returns where it went. */
    private static BlockPos placeOnTop(GameTestHelper h, ServerPlayer player, BlockPos support, Item item) {
        h.setBlock(support, Blocks.STONE);
        BlockPos under = h.absolutePos(support);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(under).add(0, 0.5, 0), Direction.UP, under, false);
        InteractionResult result = player.getItemInHand(InteractionHand.MAIN_HAND).useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
        h.assertTrue(result.consumesAction(), "placing " + item + " failed: " + result);
        return under.above();
    }

    @SuppressWarnings("removal")
    private static ServerPlayer playerAt(GameTestHelper h, Vec3 relative) {
        ServerPlayer player = RaidTestPlayers.neutral(h.makeMockServerPlayerInLevel());
        Vec3 at = h.absoluteVec(relative);
        player.moveTo(at.x, at.y, at.z, 0, 0);
        return player;
    }
}

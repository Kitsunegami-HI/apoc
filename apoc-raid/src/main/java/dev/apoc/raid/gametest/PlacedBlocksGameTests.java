package dev.apoc.raid.gametest;

import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.director.PlacedBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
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
            h.assertFalse(PlacedBlocks.isPlaced(level, stone), "a broken block is still recorded");

            BlockPos wool = placeOnTop(h, player, new BlockPos(12, 0, 12), Items.WHITE_WOOL);
            h.assertTrue(PlacedBlocks.isPlaced(level, wool), "wool a player placed is not recorded");
            Vec3 centre = Vec3.atCenterOf(wool);
            level.explode(null, centre.x, centre.y, centre.z, 2, Level.ExplosionInteraction.BLOCK);
            h.assertTrue(level.getBlockState(wool).isAir(), "the explosion left the wool");
            h.assertFalse(PlacedBlocks.isPlaced(level, wool), "a block blown up is still recorded");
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
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        Vec3 at = h.absoluteVec(relative);
        player.moveTo(at.x, at.y, at.z, 0, 0);
        return player;
    }
}

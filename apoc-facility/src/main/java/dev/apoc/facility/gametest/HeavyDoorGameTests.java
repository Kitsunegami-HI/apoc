package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.military.BulkheadDoorBlock;
import dev.apoc.facility.military.HeavyBunkerDoorBlock;
import dev.apoc.facility.military.MilitaryBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The bunker's heavy doors: the 2×3 and 3×3 go up, open and go as a whole or not at all; the 1×2 goes up shut. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class HeavyDoorGameTests {
    private static final String AREA = "gametest/empty_48";

    private HeavyDoorGameTests() {}

    /** Not where one of its cells is taken, has someone in it, or is past the world's border; then, with room, it goes up. */
    @GameTest(template = AREA)
    public static void aBulkheadGoesUpOnlyWhereAllOfItCan(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setYRot(0f); // looking south: the door faces north, its columns run east
        for (int x = 1; x <= 20; x++) h.setBlock(new BlockPos(x, 1, 6), Blocks.STONE);

        // The top right cell is taken.
        h.setBlock(new BlockPos(4, 4, 6), Blocks.STONE);
        place(h, player, MilitaryBlocks.HEAVY_BULKHEAD_DOOR.get(), new BlockPos(2, 1, 6));
        h.assertBlockPresent(Blocks.AIR, new BlockPos(2, 2, 6));
        h.setBlock(new BlockPos(4, 4, 6), Blocks.AIR);

        // Someone stands in the bottom right one.
        ArmorStand stand = h.spawn(EntityType.ARMOR_STAND, new Vec3(4.5, 2, 6.5));
        place(h, player, MilitaryBlocks.HEAVY_BULKHEAD_DOOR.get(), new BlockPos(2, 1, 6));
        h.assertBlockPresent(Blocks.AIR, new BlockPos(2, 2, 6));
        stand.discard();
        place(h, player, MilitaryBlocks.HEAVY_BULKHEAD_DOOR.get(), new BlockPos(2, 1, 6));
        for (int c = 0; c < 3; c++) {
            for (int r = 0; r < 3; r++) h.assertBlockPresent(MilitaryBlocks.HEAVY_BULKHEAD_DOOR.get(), new BlockPos(2 + c, 2 + r, 6));
        }

        // The right column of a 2×3 is past the border. Set and put back at once, so no other test sees it.
        WorldBorder border = h.getLevel().getWorldBorder();
        double centreX = border.getCenterX(), centreZ = border.getCenterZ(), size = border.getSize();
        BlockPos right = h.absolutePos(new BlockPos(9, 2, 6));
        try {
            border.setCenter(right.getX() - 1000, right.getZ());
            border.setSize(2000);
            h.assertFalse(border.isWithinBounds(right) || !border.isWithinBounds(right.west()), "the border is not between the door's columns");
            place(h, player, MilitaryBlocks.HERMETIC_BLAST_DOOR.get(), new BlockPos(8, 1, 6));
        } finally {
            border.setCenter(centreX, centreZ);
            border.setSize(size);
        }
        h.assertBlockPresent(Blocks.AIR, new BlockPos(8, 2, 6));
        place(h, player, MilitaryBlocks.HERMETIC_BLAST_DOOR.get(), new BlockPos(8, 1, 6));
        for (int c = 0; c < 2; c++) {
            for (int r = 0; r < 3; r++) h.assertBlockPresent(MilitaryBlocks.HERMETIC_BLAST_DOOR.get(), new BlockPos(8 + c, 2 + r, 6));
        }
        h.succeed();
    }

    /** A piston pushing one cell breaks the whole door; none is left standing apart. */
    @GameTest(template = AREA)
    public static void aPistonTakesAWholeBulkhead(GameTestHelper h) {
        door(h, MilitaryBlocks.HERMETIC_BLAST_DOOR.get(), new BlockPos(2, 2, 8), 2);
        door(h, MilitaryBlocks.HEAVY_BULKHEAD_DOOR.get(), new BlockPos(10, 2, 8), 3);
        // North of each, pushing south into its bottom left cell, and powered.
        for (int x : new int[] {2, 10}) {
            h.setBlock(new BlockPos(x, 2, 7), Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.SOUTH));
            h.setBlock(new BlockPos(x, 2, 6), Blocks.REDSTONE_BLOCK);
        }
        h.succeedWhen(() -> {
            // Once the pistons are out, where a pushed cell would have gone too.
            for (int x : new int[] {2, 10}) h.assertBlockPresent(Blocks.PISTON_HEAD, new BlockPos(x, 2, 8));
            for (int x = 2; x <= 12; x++) {
                for (int y = 2; y <= 4; y++) {
                    for (int z = 8; z <= 9; z++) {
                        BlockState state = h.getBlockState(new BlockPos(x, y, z));
                        h.assertFalse(state.getBlock() instanceof BulkheadDoorBlock, "a door cell is left at " + x + "," + y + "," + z);
                    }
                }
            }
        });
    }

    /** What is left of a door beside a whole one of the kind opens nothing; the whole one opens alone. */
    @GameTest(template = AREA)
    public static void onlyAWholeBulkheadOpens(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        BulkheadDoorBlock bulkhead = MilitaryBlocks.HEAVY_BULKHEAD_DOOR.get(), hermetic = MilitaryBlocks.HERMETIC_BLAST_DOOR.get();
        door(h, bulkhead, new BlockPos(2, 2, 6), 3);
        // A centre cell to its right: the door it was in would have reached back into this one.
        BlockPos stub = new BlockPos(5, 2, 6);
        h.setBlock(stub, bulkhead.defaultBlockState().setValue(BulkheadDoorBlock.FACING, Direction.NORTH)
                .setValue(BulkheadDoorBlock.ThreeByThree.COL, BulkheadDoorBlock.Col.CENTER));
        use(h, player, stub);
        assertOpen(h, new BlockPos(2, 2, 6), 3, false, "the 3×3 beside what is left of another");
        h.assertFalse(h.getBlockState(stub).getValue(BulkheadDoorBlock.OPEN), "what is left of a 3×3 opened");
        use(h, player, new BlockPos(3, 3, 6));
        assertOpen(h, new BlockPos(2, 2, 6), 3, true, "the 3×3");
        h.assertFalse(h.getBlockState(stub).getValue(BulkheadDoorBlock.OPEN), "what is left of a 3×3 opened with the door beside it");

        door(h, hermetic, new BlockPos(10, 2, 6), 2);
        BlockPos rightHalf = new BlockPos(12, 3, 6);
        h.setBlock(rightHalf, hermetic.defaultBlockState().setValue(BulkheadDoorBlock.FACING, Direction.NORTH)
                .setValue(BulkheadDoorBlock.TwoByThree.HINGE, DoorHingeSide.RIGHT).setValue(BulkheadDoorBlock.ROW, BulkheadDoorBlock.Row.MIDDLE));
        use(h, player, rightHalf);
        assertOpen(h, new BlockPos(10, 2, 6), 2, false, "the 2×3 beside what is left of another");
        use(h, player, new BlockPos(10, 4, 6));
        assertOpen(h, new BlockPos(10, 2, 6), 2, true, "the 2×3");
        h.assertFalse(h.getBlockState(rightHalf).getValue(BulkheadDoorBlock.OPEN), "what is left of a 2×3 opened with the door beside it");
        h.succeed();
    }

    /** By a powered block, the 1×2 still goes up shut and unpowered: it would never shut, as it pays redstone no heed. */
    @GameTest(template = AREA)
    public static void aHeavyDoorGoesUpShutByRedstone(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setYRot(0f);
        h.setBlock(new BlockPos(2, 1, 6), Blocks.STONE);
        h.setBlock(new BlockPos(3, 2, 6), Blocks.REDSTONE_BLOCK);
        h.setBlock(new BlockPos(1, 3, 6), Blocks.REDSTONE_BLOCK);
        place(h, player, MilitaryBlocks.HEAVY_BUNKER_DOOR.get(), new BlockPos(2, 1, 6));
        for (BlockPos p : new BlockPos[] {new BlockPos(2, 2, 6), new BlockPos(2, 3, 6)}) {
            BlockState state = h.getBlockState(p);
            h.assertTrue(state.is(MilitaryBlocks.HEAVY_BUNKER_DOOR.get()) && !state.getValue(HeavyBunkerDoorBlock.OPEN)
                    && !state.getValue(HeavyBunkerDoorBlock.POWERED), "by redstone the heavy door went up as " + state);
        }
        h.succeed();
    }

    /** Puts the door's block on the top of {@code on}, as a player does. */
    private static void place(GameTestHelper h, Player player, Block door, BlockPos on) {
        BlockPos abs = h.absolutePos(on);
        ItemStack stack = new ItemStack(door);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(abs).add(0, 0.5, 0), Direction.UP, abs, false)));
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
    }

    /** A shut door facing north, {@code width} wide and 3 high, its bottom left cell at {@code at}. */
    private static void door(GameTestHelper h, BulkheadDoorBlock door, BlockPos at, int width) {
        for (int c = 0; c < width; c++) {
            for (int r = 0; r < 3; r++) {
                BlockState state = door.defaultBlockState().setValue(BulkheadDoorBlock.FACING, Direction.NORTH)
                        .setValue(BulkheadDoorBlock.ROW, BulkheadDoorBlock.Row.values()[r]);
                state = width == 3 ? state.setValue(BulkheadDoorBlock.ThreeByThree.COL, BulkheadDoorBlock.Col.values()[c])
                        : state.setValue(BulkheadDoorBlock.TwoByThree.HINGE, c == 0 ? DoorHingeSide.LEFT : DoorHingeSide.RIGHT);
                h.setBlock(at.offset(c, r, 0), state);
            }
        }
    }

    private static void assertOpen(GameTestHelper h, BlockPos at, int width, boolean open, String what) {
        for (int c = 0; c < width; c++) {
            for (int r = 0; r < 3; r++) {
                BlockState state = h.getBlockState(at.offset(c, r, 0));
                h.assertTrue(state.getBlock() instanceof BulkheadDoorBlock && state.getValue(BulkheadDoorBlock.OPEN) == open,
                        what + " is " + (open ? "shut" : "open") + " at " + at.offset(c, r, 0) + ": " + state);
            }
        }
    }

    private static void use(GameTestHelper h, Player player, BlockPos at) {
        BlockPos abs = h.absolutePos(at);
        h.getBlockState(at).useWithoutItem(h.getLevel(), player, new BlockHitResult(Vec3.atCenterOf(abs), Direction.NORTH, abs, false));
    }
}
